#!/usr/bin/env python3
"""Summarize public Actions run/job JSON collected with the GitHub API."""
import argparse
from datetime import datetime
import json
from statistics import median

def timestamp(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00")) if value else None

def duration(start, end):
    a, b = timestamp(start), timestamp(end)
    return round((b - a).total_seconds(), 1) if a and b else None

def summarize(run, jobs):
    finished = [j for j in jobs if j.get("started_at") and j.get("completed_at")]
    starts = [timestamp(j["started_at"]) for j in finished]
    ends = [timestamp(j["completed_at"]) for j in finished]
    return {
        "run": run["id"], "attempt": run.get("run_attempt", 1),
        "conclusion": run.get("conclusion"),
        "queue_seconds": duration(run.get("created_at"), min(starts).isoformat() if starts else None),
        "wall_seconds": round((max(ends) - min(starts)).total_seconds(), 1) if starts else None,
        "runner_seconds": sum(duration(j["started_at"], j["completed_at"]) for j in finished),
        "jobs": [{"name": j["name"], "conclusion": j.get("conclusion"),
                  "seconds": duration(j.get("started_at"), j.get("completed_at")),
                  "steps": [{"name": s["name"], "seconds": duration(s.get("started_at"), s.get("completed_at")),
                             "conclusion": s.get("conclusion")} for s in j.get("steps", [])]}
                 for j in jobs]
    }

def compare(reports):
    values = sorted(r["wall_seconds"] for r in reports
                    if r["conclusion"] == "success" and r["wall_seconds"] is not None)
    return {"successful_runs": len(values), "median_wall_seconds": median(values) if values else None,
            "max_wall_seconds": max(values) if values else None}

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("inputs", nargs="+", help="JSON files containing run and jobs keys")
    args = parser.parse_args()
    reports = [summarize(**json.load(open(path))) for path in args.inputs]
    print(json.dumps({"runs": reports, "comparison": compare(reports)}, indent=2))
