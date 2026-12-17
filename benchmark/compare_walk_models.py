"""Summarize paired walking replay trials scored by an observer."""

import argparse
import csv
import json
import math
import statistics
from collections import defaultdict
from pathlib import Path


def latency(values):
    values = sorted(values)
    return {
        "n": len(values),
        "median_ms": statistics.median(values) if values else None,
        "p95_ms": values[math.ceil(len(values) * .95) - 1] if values else None,
    }


def summarize(path):
    trials = defaultdict(dict)
    with path.open(encoding="utf-8-sig", newline="") as stream:
        for line, row in enumerate(csv.DictReader(stream), start=2):
            model, scene, repeat = (row[key].strip() for key in ("model", "scene", "repeat"))
            expected = row["expected"].strip()
            result = row["result"].strip()
            wrong = int(row["wrong_warnings"])
            onset = optional_ms(row["onset_to_correct_audio_ms"])
            frame = optional_ms(row["frame_to_correct_audio_ms"])
            correct = result == "correct"
            if (
                not all((model, scene, repeat))
                or expected not in {"obstacle", "control"}
                or result not in {"correct", "no_correct", "error"}
                or wrong < 0
                or (correct and expected != "obstacle")
                or (not correct and (onset is not None or frame is not None))
            ):
                raise ValueError(f"Invalid trial at line {line}")
            trial = (scene, repeat)
            if trial in trials[model]:
                raise ValueError(f"Duplicate trial at line {line}")
            trials[model][trial] = (expected, result, wrong, onset, frame)
    designs = [{trial: data[0] for trial, data in rows.items()} for rows in trials.values()]
    return {
        "paired": len(designs) > 1 and all(design == designs[0] for design in designs),
        "models": {model: summarize_rows(rows.values()) for model, rows in sorted(trials.items())},
    }


def optional_ms(value):
    if not value.strip():
        return None
    duration = int(value)
    if duration < 0:
        raise ValueError("Latency must be nonnegative")
    return duration


def summarize_rows(rows):
    obstacles = [row for row in rows if row[0] == "obstacle"]
    controls = [row for row in rows if row[0] == "control"]
    correct = [row for row in obstacles if row[1] == "correct"]
    misses = len(obstacles) - len(correct)
    return {
        "trials": len(rows),
        "obstacle_opportunities": len(obstacles),
        "correct_opportunities": len(correct),
        "missed_opportunities": misses,
        "miss_rate": misses / len(obstacles) if obstacles else None,
        "wrong_warnings": sum(row[2] for row in rows),
        "control_opportunities": len(controls),
        "control_alarm_opportunities": sum(row[2] > 0 for row in controls),
        "control_without_alarm_or_error": sum(row[1] != "error" and row[2] == 0 for row in controls),
        "error_opportunities": sum(row[1] == "error" for row in rows),
        "onset_to_audio": latency(row[3] for row in correct if row[3] is not None),
        "frame_to_audio": latency(row[4] for row in correct if row[4] is not None),
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trials_csv", type=Path)
    args = parser.parse_args()
    try:
        print(json.dumps(summarize(args.trials_csv), ensure_ascii=False, indent=2))
    except (OSError, ValueError, KeyError) as error:
        parser.exit(1, f"{error}\n")
