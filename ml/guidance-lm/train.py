"""Train or evaluate the text-only Guidance Transformer."""
import argparse
import collections
import hashlib
import json
import math
import random
import re
import time
from dataclasses import asdict
from pathlib import Path

import torch
from torch.nn import functional as F
from torch.utils.data import DataLoader
from tokenizers import Tokenizer, models, pre_tokenizers, decoders, trainers
from model import Config, GuidanceTransformer
from prepare import ACTIONS, NAMES

SPECIAL = ["<PAD>", "<BOS>", "<ANSWER>", "<EOS>", "<UNK>"] + [f"<{a}>" for a in ACTIONS]


def read_rows(folder, split):
    return [json.loads(line) for line in (folder / f"{split}.jsonl").read_text(encoding="utf-8").splitlines()]


def file_hash(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def make_tokenizer(rows, vocab_size):
    tokenizer = Tokenizer(models.BPE(unk_token="<UNK>"))
    tokenizer.pre_tokenizer = pre_tokenizers.ByteLevel(add_prefix_space=False)
    tokenizer.decoder = decoders.ByteLevel()
    trainer = trainers.BpeTrainer(vocab_size=vocab_size, special_tokens=SPECIAL,
                                  initial_alphabet=pre_tokenizers.ByteLevel.alphabet())
    tokenizer.train_from_iterator((text for row in rows for text in (row["input"], row["message"])), trainer)
    return tokenizer


def prompt_tokens(tokenizer, row):
    return [tokenizer.token_to_id("<BOS>")] + tokenizer.encode(row["input"]).ids + [tokenizer.token_to_id("<ANSWER>")]


def encode_rows(tokenizer, rows, context):
    results = []
    for row in rows:
        prefix = prompt_tokens(tokenizer, row)
        output = [tokenizer.token_to_id(f"<{row['action']}>")] + tokenizer.encode(row["message"]).ids + [tokenizer.token_to_id("<EOS>")]
        sequence = prefix + output
        if len(sequence) > context:
            raise ValueError(f"Context exceeded for {row['id']}: {len(sequence)}")
        inputs = sequence[:-1]
        targets = [-100] * (len(prefix) - 1) + output
        results.append((inputs, targets))
    return results


def collate(batch):
    length = max(len(x) for x, _ in batch)
    inputs = torch.tensor([x + [0] * (length - len(x)) for x, _ in batch])
    targets = torch.tensor([y + [-100] * (length - len(y)) for _, y in batch])
    return inputs, targets


def loss_for(model, inputs, targets):
    logits = model(inputs)
    return F.cross_entropy(logits.reshape(-1, logits.size(-1)), targets.reshape(-1), ignore_index=-100)


@torch.inference_mode()
def teacher_metrics(model, loader, device, token_map):
    model.eval()
    losses, total_tokens = 0.0, 0
    hits, total = collections.Counter(), collections.Counter()
    for inputs, targets in loader:
        inputs, targets = inputs.to(device), targets.to(device)
        logits = model(inputs)
        loss = F.cross_entropy(logits.flatten(0, 1), targets.flatten(), ignore_index=-100, reduction="sum")
        count = (targets != -100).sum().item()
        losses += loss.item()
        total_tokens += count
        first = (targets != -100).long().argmax(dim=1)
        indexes = torch.arange(targets.size(0), device=device)
        actual = targets[indexes, first].tolist()
        predicted = logits[indexes, first].argmax(dim=1).tolist()
        for a, p in zip(actual, predicted):
            action = token_map[a]
            total[action] += 1
            hits[action] += a == p
    return {"loss": losses / total_tokens, "perplexity": math.exp(min(20, losses / total_tokens)),
            "decision_accuracy": sum(hits.values()) / sum(total.values()),
            "per_action_recall": {a: hits[a] / n for a, n in total.items()}}


def save_checkpoint(path, state):
    temporary = path.with_suffix(".tmp")
    torch.save(state, temporary)
    temporary.replace(path)


def train(args):
    random.seed(args.seed)
    torch.manual_seed(args.seed)
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    args.run.mkdir(parents=True, exist_ok=True)
    train_rows, val_rows = read_rows(args.data, "train"), read_rows(args.data, "val")
    partitions = ["train", "val", "test"]
    if (args.data / "challenge.jsonl").is_file():
        partitions.append("challenge")
    dataset_hash = {s: file_hash(args.data / f"{s}.jsonl") for s in partitions}
    last = args.run / "last.pt"
    tokenizer_path = args.run / "tokenizer.json"
    if args.resume:
        state = torch.load(last, map_location="cpu", weights_only=False)
        if state["dataset_hash"] != dataset_hash or state["tokenizer_hash"] != file_hash(tokenizer_path):
            raise ValueError("Dataset or tokenizer changed; choose a new run folder")
        if (state["seed"], state["batch"], state["lr"]) != (args.seed, args.batch, args.lr):
            raise ValueError("Resume requires the original seed, batch and learning rate")
        tokenizer = Tokenizer.from_file(str(tokenizer_path))
        cfg = Config(**state["config"])
    else:
        if last.exists() or tokenizer_path.exists():
            raise FileExistsError("Choose a new run folder or use --resume")
        tokenizer = make_tokenizer(train_rows, args.vocab)
        tokenizer.save(str(tokenizer_path))
        cfg = Config(vocab_size=tokenizer.get_vocab_size(), context=args.context)
    model = GuidanceTransformer(cfg).to(device)
    optimizer = torch.optim.AdamW(model.parameters(), lr=args.lr)
    start, best, history = 0, float("inf"), []
    if args.resume:
        model.load_state_dict(state["model"])
        optimizer.load_state_dict(state["optimizer"])
        start, best, history = state["epoch"], state["best"], state["history"]
        torch.set_rng_state(state["torch_rng"])
        if device.type == "cuda" and state["cuda_rng"] is not None:
            torch.cuda.set_rng_state_all(state["cuda_rng"])
    train_data = encode_rows(tokenizer, train_rows, cfg.context)
    val_loader = DataLoader(encode_rows(tokenizer, val_rows, cfg.context), batch_size=args.batch, collate_fn=collate)
    actions = {tokenizer.token_to_id(f"<{action}>"): action for action in ACTIONS}
    print(json.dumps({"device": str(device), "torch": torch.__version__, "gpu": torch.cuda.get_device_name() if device.type == "cuda" else None,
                      "parameters": sum(p.numel() for p in model.parameters()), "config": asdict(cfg)}), flush=True)
    if not args.resume:
        print("Random-weight reference:", teacher_metrics(model, val_loader, device, actions), flush=True)
    for epoch in range(start, args.epochs):
        start_time = time.monotonic()
        generator = torch.Generator().manual_seed(args.seed + epoch)
        train_loader = DataLoader(train_data, batch_size=args.batch, shuffle=True, collate_fn=collate, generator=generator)
        model.train()
        losses = []
        for inputs, targets in train_loader:
            optimizer.zero_grad(set_to_none=True)
            loss = loss_for(model, inputs.to(device), targets.to(device))
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            optimizer.step()
            losses.append(loss.item())
        metrics = teacher_metrics(model, val_loader, device, actions)
        record = {"epoch": epoch + 1, "train_loss": sum(losses) / len(losses), "validation": metrics,
                  "seconds": time.monotonic() - start_time}
        history.append(record)
        improved = metrics["loss"] < best
        best = min(best, metrics["loss"])
        checkpoint = {"model": model.state_dict(), "optimizer": optimizer.state_dict(), "config": asdict(cfg),
                      "epoch": epoch + 1, "best": best, "history": history, "dataset_hash": dataset_hash,
                      "tokenizer_hash": file_hash(tokenizer_path), "seed": args.seed, "batch": args.batch, "lr": args.lr,
                      "torch_rng": torch.get_rng_state(), "cuda_rng": torch.cuda.get_rng_state_all() if device.type == "cuda" else None}
        if improved:
            save_checkpoint(args.run / "best.pt", checkpoint)
        save_checkpoint(last, checkpoint)
        (args.run / "history.json").write_text(json.dumps(history, indent=2), encoding="utf-8")
        print(json.dumps(record), flush=True)


@torch.inference_mode()
def generate(model, tokenizer, row, device):
    ids = prompt_tokens(tokenizer, row)
    original_length = len(ids)
    for _ in range(min(64, model.config.context - len(ids))):
        prediction = model(torch.tensor([ids], device=device))[0, -1].argmax().item()
        ids.append(prediction)
        if prediction == tokenizer.token_to_id("<EOS>"):
            break
    generated = ids[original_length:]
    action = tokenizer.id_to_token(generated[0]) if generated else ""
    return action, tokenizer.decode(generated[1:]), tokenizer.token_to_id("<EOS>") in generated


def evaluate(args):
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    state = torch.load(args.run / "best.pt", map_location="cpu", weights_only=False)
    tokenizer_path = args.run / "tokenizer.json"
    evaluation_hash = file_hash(args.data / f"{args.split}.jsonl")
    expected_hash = state["dataset_hash"].get(args.split)
    if args.reference_challenge:
        if args.split != "challenge" or expected_hash is not None:
            raise ValueError("Only a newly introduced challenge partition can be evaluated as an external reference")
        manifest = json.loads((args.data / "manifest.json").read_text(encoding="utf-8"))
        expected_hash = manifest["splits"]["challenge"]["sha256"]
    if file_hash(tokenizer_path) != state["tokenizer_hash"] or evaluation_hash != expected_hash:
        raise ValueError("Evaluation data or tokenizer differs from checkpoint")
    tokenizer = Tokenizer.from_file(str(tokenizer_path))
    model = GuidanceTransformer(Config(**state["config"])).to(device)
    model.load_state_dict(state["model"])
    model.eval()
    rows = read_rows(args.data, args.split)
    if args.limit:
        rows = rows[:args.limit]
    results, counts = [], collections.defaultdict(collections.Counter)
    for row in rows:
        action, message, eos = generate(model, tokenizer, row, device)
        correct = action == f"<{row['action']}>"
        groups = ["all", row["kind"], f"action:{row['action']}"]
        if row.get("category"):
            groups.append(f"category:{row['category']}")
        mentioned = {name for name in NAMES if re.search(r"(?<!\w)" + re.escape(name) + r"(?!\w)", message)}
        for group in groups:
            c = counts[group]
            c["examples"] += 1
            c["correct_action"] += correct
            c["message_exact"] += message == row["message"]
            c["completed"] += eos
            if row.get("mentioned_object"):
                c["object_required"] += 1
                c["object_mentioned"] += row["mentioned_object"] in mentioned
                if row.get("category") == "verified_hazard":
                    c["other_named_object"] += bool(mentioned - {row["mentioned_object"]})
            if "observed_objects" in row:
                c["grounding_checked"] += 1
                c["unobserved_object_mentioned"] += bool(mentioned - set(row["observed_objects"]))
            if row["action"] != "NO_HAZARD_DETECTED":
                c["warning_required"] += 1
                c["no_hazard_on_warning"] += action == "<NO_HAZARD_DETECTED>"
        results.append({"id": row["id"], "kind": row["kind"], "category": row.get("category"), "expected": row["action"],
                        "predicted": action, "message": message, "expected_message": row["message"], "eos": eos})
    report = {group: dict(c) for group, c in counts.items()}
    (args.run / f"evaluation-{args.split}.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    (args.run / f"predictions-{args.split}.jsonl").write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in results), encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["train", "evaluate"])
    parser.add_argument("--data", required=True, type=Path)
    parser.add_argument("--run", required=True, type=Path)
    parser.add_argument("--vocab", type=int, default=2048)
    parser.add_argument("--context", type=int, default=256)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--batch", type=int, default=32)
    parser.add_argument("--lr", type=float, default=0.0005)
    parser.add_argument("--epochs", type=int, default=5)
    parser.add_argument("--resume", action="store_true")
    parser.add_argument("--limit", type=int)
    parser.add_argument("--split", choices=["val", "test", "challenge"], default="test")
    parser.add_argument("--reference-challenge", action="store_true")
    args = parser.parse_args()
    train(args) if args.mode == "train" else evaluate(args)
