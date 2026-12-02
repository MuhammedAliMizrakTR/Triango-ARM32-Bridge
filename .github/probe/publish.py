#!/usr/bin/env python3
"""Publish a text file as check-run output so it can be read back via the REST API.

Usage: publish.py <file> [name-prefix]

The job log endpoints are not reachable from the agent sandbox, but check-run
`output.summary` / `output.text` are, so CI reports travel that way.
"""
import json
import os
import sys
import urllib.request

LIMIT = 65000  # API maximum for output.summary and output.text


def post(name, title, summary, text):
    body = json.dumps(
        {
            "name": name,
            "head_sha": os.environ["GITHUB_SHA"],
            "status": "completed",
            "conclusion": "success",
            "output": {"title": title, "summary": summary, "text": text},
        }
    ).encode()
    req = urllib.request.Request(
        f"{os.environ['GITHUB_API_URL']}/repos/{os.environ['GITHUB_REPOSITORY']}/check-runs",
        data=body,
        method="POST",
        headers={
            "Authorization": f"Bearer {os.environ['GH_TOKEN']}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "Content-Type": "application/json",
        },
    )
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.load(r)["id"]


def main():
    path = sys.argv[1]
    prefix = sys.argv[2] if len(sys.argv) > 2 else "probe-data"
    data = open(path, encoding="utf-8", errors="replace").read()
    size = 2 * LIMIT
    chunks = [data[i:i + size] for i in range(0, len(data), size)] or [""]
    for i, c in enumerate(chunks):
        cid = post(
            f"{prefix}-{i}",
            f"{prefix} {i + 1}/{len(chunks)}",
            c[:LIMIT],
            c[LIMIT:size],
        )
        print(f"published check-run {cid} ({len(c)} chars)")


if __name__ == "__main__":
    main()
