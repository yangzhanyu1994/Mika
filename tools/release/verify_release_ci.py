#!/usr/bin/env python3
"""Fail closed unless all required jobs passed for this exact main commit."""

import json
import os
import re
import subprocess
import time
from urllib.parse import urlencode

REQUIRED = {"core (JVM)", "app (Android)", "cli (Python)", "relay (Go)", "minified (Android 16)"}


def green(run, jobs, sha):
    if (
        run.get("head_sha") != sha or run.get("head_branch") != "main"
        or run.get("event") != "push" or run.get("status") != "completed"
        or run.get("conclusion") != "success"
    ):
        return False
    return all(
        len(matches := [j for j in jobs if j.get("name") == name]) == 1
        and matches[0].get("status") == "completed"
        and matches[0].get("conclusion") == "success"
        for name in REQUIRED
    )


def api(path):
    return json.loads(subprocess.check_output(["gh", "api", path], text=True, timeout=35))


def main():
    repo = os.environ["GITHUB_REPOSITORY"]
    sha = os.environ["GITHUB_SHA"]
    if not re.fullmatch(r"[0-9a-fA-F]{40}", sha):
        raise SystemExit("Invalid target commit")
    prefix = f"repos/{repo}/actions"
    query = urlencode({"head_sha": sha, "branch": "main", "event": "push", "per_page": 20})
    deadline = time.monotonic() + 600
    while True:
        runs = api(f"{prefix}/workflows/ci.yml/runs?{query}")["workflow_runs"]
        exact = [r for r in runs if r.get("head_sha") == sha and r.get("head_branch") == "main" and r.get("event") == "push"]
        # Use the newest run only, and inspect its current attempt's jobs.
        if exact:
            run = max(exact, key=lambda r: r["id"])
            if run["status"] == "completed":
                jobs = api(f"{prefix}/runs/{run['id']}/attempts/{run['run_attempt']}/jobs?per_page=100")["jobs"]
                if green(run, jobs, sha):
                    print(f"Exact-commit main CI passed: {sha}, run {run['id']}")
                    return
                raise SystemExit(f"Exact-commit main CI did not pass all required jobs: run {run['id']}")
        if time.monotonic() >= deadline:
            raise SystemExit(f"No completed main CI for exact release commit {sha}")
        time.sleep(15)


if __name__ == "__main__":
    main()
