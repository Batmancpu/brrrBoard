#!/usr/bin/env python3
"""Fail closed unless every mandatory shared job passed in this exact attempt."""
import argparse
import json

REQUIRED = ("preflight", "verify (true)", "verify (false)",
            "emulator (functional)", "emulator (performance)")

def verify(pages, run_id, attempt, sha, needs):
    if not all(needs.get(name, {}).get("result") == "success"
               for name in ("preflight", "verify", "emulator")):
        raise ValueError("A required dependency did not succeed")
    jobs = [job for page in pages for job in page["jobs"]]
    for name in REQUIRED:
        matches = [job for job in jobs if job.get("name") == name]
        if len(matches) != 1:
            raise ValueError("Missing or ambiguous required job: " + name)
        job = matches[0]
        if (str(job.get("run_id")) != str(run_id) or
                str(job.get("run_attempt")) != str(attempt) or job.get("head_sha") != sha or
                job.get("status") != "completed" or job.get("conclusion") != "success"):
            raise ValueError("Required job did not pass in this attempt: " + name)

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("jobs")
    p.add_argument("needs")
    p.add_argument("run")
    p.add_argument("attempt")
    p.add_argument("sha")
    args = p.parse_args()
    with open(args.jobs) as stream:
        pages = json.load(stream)
    verify(pages, args.run, args.attempt, args.sha, json.loads(args.needs))
