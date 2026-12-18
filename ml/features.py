"""Domain feature extraction shared by training and the Android app.

This must stay byte-for-byte identical to DomainFeatures.kt. If you change
anything here, bump FEATURE_VERSION in both files and retrain.
"""
import math

FEATURE_VERSION = 1
NUM_BUCKETS = 1 << 18
NGRAM_SIZES = (3, 4, 5)

FNV_OFFSET = 0x811C9DC5
FNV_PRIME = 0x01000193


def fnv1a32(data: bytes) -> int:
    h = FNV_OFFSET
    for b in data:
        h ^= b
        h = (h * FNV_PRIME) & 0xFFFFFFFF
    return h


def normalize(domain: str) -> str:
    d = domain.strip().lower().rstrip(".")
    if d.startswith("www."):
        d = d[4:]
    return d


def entropy(s: str) -> float:
    if not s:
        return 0.0
    counts = {}
    for c in s:
        counts[c] = counts.get(c, 0) + 1
    n = len(s)
    # Plain loop in first-seen order with ln()/ln(2) so Kotlin gets identical
    # floats (Python's sum() uses compensated addition, which Kotlin doesn't).
    total = 0.0
    for k in counts.values():
        p = k / n
        total += p * math.log(p)
    return -total / math.log(2)


def tokens(domain: str) -> list:
    d = normalize(domain)
    out = []
    padded = "^" + d + "$"
    for n in NGRAM_SIZES:
        for i in range(len(padded) - n + 1):
            out.append("g:" + padded[i:i + n])
    labels = d.split(".")
    out.append("tld:" + labels[-1])
    out.append("nl:" + str(min(len(labels), 6)))
    out.append("len:" + str(min(len(d) // 5, 15)))
    out.append("dig:" + str(min(sum("0" <= c <= "9" for c in d), 8)))
    out.append("hyp:" + str(min(d.count("-"), 5)))
    body = d.replace(".", "")
    out.append("ent:" + str(min(int(entropy(body) * 2), 10)))
    return out


def indices(domain: str) -> list:
    """Sorted, de-duplicated feature indices; each present feature has value 1."""
    return sorted({fnv1a32(t.encode("utf-8")) % NUM_BUCKETS for t in tokens(domain)})
