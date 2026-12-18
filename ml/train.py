"""Train the on-device malicious-domain classifier.

Usage (from the repo root):
    python -m venv .venv && .venv/Scripts/pip install numpy scipy scikit-learn
    .venv/Scripts/python ml/train.py --data ml/data

Downloads its own data into --data if missing:
  malicious: HaGeZi TIF (medium), Phishing Army, OpenPhish community feed
  benign:    Tranco top 1M

Writes:
  app/src/main/assets/model/domain_model.bin   weights + thresholds
  app/src/main/assets/model/trusted_domains.txt top Tranco sites the AI never flags
  app/src/test/resources/model_fixture.tsv     parity fixture for the Kotlin tests
  ml/metrics.json                                evaluation numbers
"""
import argparse
import io
import json
import random
import struct
import sys
import urllib.request
import zipfile
from pathlib import Path

import numpy as np
from scipy.sparse import csr_matrix
from sklearn.linear_model import SGDClassifier
from sklearn.metrics import roc_auc_score

sys.path.insert(0, str(Path(__file__).resolve().parent))
from features import FEATURE_VERSION, NUM_BUCKETS, indices, normalize  # noqa: E402
from psl import PublicSuffixList  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets/model"
FIXTURE = ROOT / "app/src/test/resources/model_fixture.tsv"

SOURCES = {
    "tif.txt": "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/tif.medium-onlydomains.txt",
    "parmy.txt": "https://phishing.army/download/phishing_army_blocklist.txt",
    "openphish.txt": "https://openphish.com/feed.txt",
}
TRANCO_URL = "https://tranco-list.eu/top-1m.csv.zip"

TRUSTED_COUNT = 20_000     # top sites the AI is never allowed to flag
WARN_FPR = 0.01            # alert threshold: 1% of unpopular benign sites
BLOCK_FPR = 0.001          # block threshold: 0.1% of unpopular benign sites


def fetch(data_dir: Path):
    data_dir.mkdir(parents=True, exist_ok=True)
    for name, url in SOURCES.items():
        if not (data_dir / name).exists():
            print("downloading", url)
            (data_dir / name).write_bytes(urllib.request.urlopen(url).read())
    if not (data_dir / "top-1m.csv").exists():
        print("downloading", TRANCO_URL)
        blob = urllib.request.urlopen(TRANCO_URL).read()
        zipfile.ZipFile(io.BytesIO(blob)).extractall(data_dir)


def host_of(line: str):
    line = line.strip()
    if not line or line.startswith("#"):
        return None
    if "//" in line:
        line = line.split("//", 1)[1]
    line = line.split("/", 1)[0].split(":", 1)[0]
    d = normalize(line)
    if "." not in d or d.replace(".", "").isdigit():
        return None
    return d


def load_malicious(data_dir: Path, psl: PublicSuffixList):
    out = set()
    for name in SOURCES:
        for line in (data_dir / name).read_text(encoding="utf-8", errors="ignore").splitlines():
            h = host_of(line)
            r = psl.registrable(h) if h else None
            if r:
                out.add(r)
    return out


def load_tranco(data_dir: Path):
    ranked = []
    for line in (data_dir / "top-1m.csv").read_text(encoding="utf-8").splitlines():
        _, d = line.split(",", 1)
        ranked.append(normalize(d))
    return ranked


def to_matrix(domains):
    rows, cols = [], []
    for r, d in enumerate(domains):
        idx = indices(d)
        rows.extend([r] * len(idx))
        cols.extend(idx)
    data = np.ones(len(cols), dtype=np.float32)
    return csr_matrix((data, (rows, cols)), shape=(len(domains), NUM_BUCKETS))


def threshold_at_fpr(benign_scores, fpr):
    return float(np.quantile(benign_scores, 1.0 - fpr))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", default=str(ROOT / "ml/data"))
    ap.add_argument("--seed", type=int, default=7)
    args = ap.parse_args()
    data_dir = Path(args.data)
    random.seed(args.seed)

    fetch(data_dir)
    psl = PublicSuffixList()
    malicious = load_malicious(data_dir, psl)
    tranco = load_tranco(data_dir)
    popular = set(tranco[:50_000])

    # Popular sites that show up on a threat feed are almost always shared
    # infrastructure listed by mistake; drop them so the model doesn't learn
    # that big brands are bad. Likewise drop known-bad domains from "benign".
    malicious -= popular
    benign = [d for d in tranco if d not in malicious]
    malicious = sorted(malicious)
    print(f"malicious={len(malicious)} benign={len(benign)}")

    random.shuffle(malicious)
    test_tail = set(random.sample(benign[100_000:], 50_000))  # unpopular = realistic unknowns
    train_benign = [d for d in benign if d not in test_tail]
    cut = int(len(malicious) * 0.9)
    train_mal, test_mal = malicious[:cut], malicious[cut:]

    x_train = to_matrix(train_benign + train_mal)
    y_train = np.array([0] * len(train_benign) + [1] * len(train_mal))
    # alpha chosen by sweep (1e-7 .. 1e-4): stronger regularization stops the model
    # memorizing individual domains and generalizes better to unseen ones.
    clf = SGDClassifier(loss="log_loss", alpha=1e-5, max_iter=30, tol=None,
                        class_weight="balanced", random_state=args.seed)
    clf.fit(x_train, y_train)

    tail = sorted(test_tail)
    s_benign = clf.decision_function(to_matrix(tail))
    s_mal = clf.decision_function(to_matrix(test_mal))
    warn = threshold_at_fpr(s_benign, WARN_FPR)
    block = threshold_at_fpr(s_benign, BLOCK_FPR)
    auc = roc_auc_score([0] * len(s_benign) + [1] * len(s_mal), np.concatenate([s_benign, s_mal]))
    metrics = {
        "feature_version": FEATURE_VERSION,
        "train_benign": len(train_benign), "train_malicious": len(train_mal),
        "test_benign_unpopular": len(tail), "test_malicious": len(test_mal),
        "auc": round(float(auc), 4),
        "warn": {"benign_flagged": WARN_FPR, "malicious_caught": round(float((s_mal >= warn).mean()), 4)},
        "block": {"benign_flagged": BLOCK_FPR, "malicious_caught": round(float((s_mal >= block).mean()), 4)},
    }
    print(json.dumps(metrics, indent=2))

    weights = clf.coef_[0].astype("<f4")
    bias = float(np.float32(clf.intercept_[0]))  # stored as f32; keep fixture consistent
    ASSETS.mkdir(parents=True, exist_ok=True)
    with open(ASSETS / "domain_model.bin", "wb") as f:
        # magic, feature version, bucket count, bias, warn logit, block logit, weights
        f.write(b"SFDM")
        f.write(struct.pack("<iifff", FEATURE_VERSION, NUM_BUCKETS, bias, warn, block))
        f.write(weights.tobytes())
    (ASSETS / "trusted_domains.txt").write_text("\n".join(tranco[:TRUSTED_COUNT]) + "\n", encoding="ascii", newline="\n")
    (ROOT / "ml/metrics.json").write_text(json.dumps(metrics, indent=2) + "\n")

    # Parity fixture: Kotlin must reproduce these indices and scores exactly.
    FIXTURE.parent.mkdir(parents=True, exist_ok=True)
    sample = random.sample(tail, 150) + random.sample(test_mal, 150) + [
        "www.Example.COM.", "xn--80ak6aa92e.com", "a-b-c-d-e-f.top", "x", "login-verify-account-secure.xyz"]
    with open(FIXTURE, "w", encoding="ascii", newline="\n") as f:
        for d in sample:
            idx = indices(d)
            logit = bias + float(weights[idx].astype(np.float64).sum())
            f.write(f"{d}\t{','.join(map(str, idx))}\t{logit:.6f}\n")


if __name__ == "__main__":
    main()
