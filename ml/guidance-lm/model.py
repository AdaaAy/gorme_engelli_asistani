"""A small causal Transformer, with no pretrained components."""
from dataclasses import dataclass
import torch
from torch import nn


@dataclass
class Config:
    vocab_size: int
    context: int = 256
    width: int = 128
    heads: int = 4
    layers: int = 4
    dropout: float = 0.1


class GuidanceTransformer(nn.Module):
    def __init__(self, config):
        super().__init__()
        self.config = config
        self.tokens = nn.Embedding(config.vocab_size, config.width)
        self.position = nn.Embedding(config.context, config.width)
        self.blocks = nn.ModuleList([
            nn.TransformerEncoderLayer(config.width, config.heads, 4 * config.width,
                                       dropout=config.dropout, activation="gelu",
                                       batch_first=True, norm_first=True)
            for _ in range(config.layers)
        ])
        self.norm = nn.LayerNorm(config.width)
        self.output = nn.Linear(config.width, config.vocab_size, bias=False)
        self.apply(self.initialize)
        self.output.weight = self.tokens.weight

    @staticmethod
    def initialize(module):
        if isinstance(module, (nn.Linear, nn.Embedding)):
            nn.init.normal_(module.weight, std=0.02)
            if isinstance(module, nn.Linear) and module.bias is not None:
                nn.init.zeros_(module.bias)

    def forward(self, tokens):
        length = tokens.size(1)
        positions = torch.arange(length, device=tokens.device)
        x = self.tokens(tokens) + self.position(positions)
        mask = torch.ones(length, length, dtype=torch.bool, device=tokens.device).triu(1)
        for block in self.blocks:
            x = block(x, src_mask=mask, is_causal=True)
        return self.output(self.norm(x))
