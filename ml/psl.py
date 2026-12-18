"""Public Suffix List lookup, mirroring PublicSuffixList.kt.

registrable("a.b.example.co.uk") -> "example.co.uk"
registrable("phish.pages.dev")   -> "phish.pages.dev"  (pages.dev is a public suffix)
"""
from pathlib import Path

PSL_PATH = Path(__file__).resolve().parent.parent / "app/src/main/assets/model/public_suffix_list.txt"


class PublicSuffixList:
    def __init__(self, path=PSL_PATH):
        self.rules = set()
        self.wildcards = set()
        self.exceptions = set()
        for line in Path(path).read_text(encoding="ascii").splitlines():
            r = line.strip()
            if not r:
                continue
            if r.startswith("!"):
                self.exceptions.add(r[1:])
            elif r.startswith("*."):
                self.wildcards.add(r[2:])
            else:
                self.rules.add(r)

    def suffix_label_count(self, labels):
        """Number of labels in the public suffix of `labels`."""
        best = 1  # implicit "*" rule: the TLD alone is a suffix
        for i in range(len(labels)):
            candidate = ".".join(labels[i:])
            count = len(labels) - i
            if candidate in self.exceptions:
                return count - 1
            if candidate in self.rules:
                best = max(best, count)
            parent = ".".join(labels[i + 1:])
            if i + 1 < len(labels) and parent in self.wildcards:
                best = max(best, count)
        return best

    def registrable(self, host):
        labels = host.split(".")
        n = self.suffix_label_count(labels)
        if n >= len(labels):
            return None  # the host itself is a public suffix
        return ".".join(labels[-(n + 1):])
