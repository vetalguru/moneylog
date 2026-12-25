#!/usr/bin/env python3
"""Merges Go coverage profiles of one package set and gates the total.

    go-coverage.py MIN_PERCENT OUT.out IN.out [IN.out ...]

The profiles come from `go test -covermode=atomic -coverpkg=./...`, one per
test level, so every block is in every profile; the merged count of a
block is the sum. Prints a per-package table (also to the GitHub step
summary) and exits 1 when the total statement coverage is below
MIN_PERCENT.
"""
import collections
import os
import sys


def main() -> int:
    minimum = float(sys.argv[1])
    out, inputs = sys.argv[2], sys.argv[3:]
    mode = None
    counts: dict[str, int] = {}
    stmts: dict[str, int] = {}
    for path in inputs:
        with open(path, encoding="utf-8") as f:
            for i, line in enumerate(f):
                line = line.strip()
                if i == 0:
                    if mode not in (None, line):
                        raise SystemExit(f"{path}: {line}, others have {mode}")
                    mode = line
                    continue
                if not line:
                    continue
                block, n, count = line.rsplit(" ", 2)
                stmts[block] = int(n)
                counts[block] = counts.get(block, 0) + int(count)
    with open(out, "w", encoding="utf-8") as f:
        f.write(f"{mode}\n")
        for block in sorted(counts):
            f.write(f"{block} {stmts[block]} {counts[block]}\n")

    per_pkg: dict[str, list[int]] = collections.defaultdict(lambda: [0, 0])
    for block, n in stmts.items():
        pkg = block.split(":", 1)[0].rsplit("/", 1)[0]
        per_pkg[pkg][1] += n
        if counts[block]:
            per_pkg[pkg][0] += n
    covered = sum(c for c, _ in per_pkg.values())
    total = sum(t for _, t in per_pkg.values())
    percent = 100.0 * covered / total if total else 0.0

    rows = ["| Package | Statements | Covered |", "|---|---:|---:|"]
    for pkg in sorted(per_pkg):
        c, t = per_pkg[pkg]
        rows.append(f"| `{pkg}` | {t} | {100.0 * c / t:.1f}% |")
    rows.append(f"| **total** | **{total}** | **{percent:.1f}%** (minimum {minimum:g}%) |")
    table = "\n".join(rows)
    print(table)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write("### Go coverage (unit + integration)\n\n" + table + "\n")
    if percent < minimum:
        print(f"::error::Go coverage {percent:.1f}% is below {minimum:g}%")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
