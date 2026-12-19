#!/usr/bin/env python3
"""Fail early when GitHub's release workflow-permission guard would apply."""
import argparse
import json
import subprocess


def child_tree(entries, name):
    return next((entry["sha"] for entry in entries
                 if entry["path"] == name and entry["type"] == "tree"), None)


def workflow_tree(commit, get):
    root = get("git/commits/" + commit)["tree"]["sha"]
    github = child_tree(get("git/trees/" + root)["tree"], ".github")
    if github is None:
        return None
    return child_tree(get("git/trees/" + github)["tree"], "workflows")


def compatible(source, main, get):
    return source == main or workflow_tree(source, get) == workflow_tree(main, get)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--repository", required=True)
    parser.add_argument("--source", required=True)
    args = parser.parse_args()

    def get(path):
        data = subprocess.check_output(
            ["gh", "api", f"repos/{args.repository}/{path}"], text=True)
        return json.loads(data)

    current = get("git/ref/heads/main")["object"]["sha"]
    if not compatible(args.source, current, get):
        raise SystemExit(
            "Release source differs from main in .github/workflows. "
            "GitHub may require workflow-write permission to create its release. "
            "Use a current-main run; preserve any explicit model request.")
    print("Release source has compatible workflow files.")


if __name__ == "__main__":
    main()
