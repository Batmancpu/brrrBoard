#!/usr/bin/env python3
"""Compare all five paired synthetic runs without discarding slow samples."""
import csv
import json
from pathlib import Path
import statistics
import sys

root = Path(sys.argv[1])
metrics = ("warm_touch_up_to_test_editor_event", "warm_touch_up_to_ime_dispatch",
           "warm_ime_dispatch_to_test_editor_event")
result = {}
for metric in metrics:
    values = {"baseline": [], "candidate": []}
    for pair in range(1, 6):
        for side in values:
            with (root / f"pair-{pair}" / f"{side}.tsv").open() as stream:
                rows = list(csv.DictReader(stream, delimiter="\t"))
            row, = [r for r in rows if r["operation"] == metric]
            if int(row["count"]) != 400:
                raise SystemExit(f"Unexpected sample count in pair {pair} {side} {metric}")
            values[side].append({p: int(row[p]) for p in ("p50_ms", "p95_ms", "p99_ms")})
    result[metric] = {}
    for percentile in ("p50_ms", "p95_ms", "p99_ms"):
        baseline = [v[percentile] for v in values["baseline"]]
        candidate = [v[percentile] for v in values["candidate"]]
        noise = max(2, max(baseline) - min(baseline))
        # Each pair shares one emulator. Preserve that pairing in addition to
        # the cross-run baseline-range gate, so host variation cannot hide
        # consistent candidate slowdowns.
        deltas = [c - b for b, c in zip(baseline, candidate)]
        paired_regression = sum(d > noise for d in deltas) >= 4 and statistics.median(deltas) > noise
        result[metric][percentile] = {
            "baseline": baseline, "candidate": candidate,
            "baseline_median": statistics.median(baseline),
            "candidate_median": statistics.median(candidate),
            "baseline_range_with_2ms_floor": noise,
            "paired_delta_ms": deltas,
            "paired_regression": paired_regression,
            "review_required": paired_regression or statistics.median(candidate) > statistics.median(baseline) + noise,
        }
out = json.dumps(result, indent=2)
(root / "comparison.json").write_text(out + "\n")
print(out)
if any(v["review_required"] for m in result.values() for v in m.values()):
    raise SystemExit("Repeatable regression exceeds baseline variation. Investigate before release.")
