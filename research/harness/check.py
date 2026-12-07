"""Checks stored logs before they are used: nothing empty, replaced by an error message or failed.

    python research/harness/check.py research/data/<run>

Exits with status 1 if any device folder has a problem.
"""

import argparse
import json
import sys
from collections import Counter
from pathlib import Path

from adb import long_path


def problems(folder):
    meta_file = folder / "meta.json"
    if not meta_file.exists():
        return ["meta.json is missing: the run did not finish"]
    meta = json.loads(meta_file.read_text(encoding="utf-8"))
    if "sdk" not in meta:
        return ["meta.json has no device details: the run did not finish"]
    found = [f"experiment failed: {name}: {error}" for name, error in (meta.get("failures") or {}).items()]
    if any(invocation.get("uncommitted_changes") for invocation in meta.get("invocations", [meta])):
        found.append("made with uncommitted changes to the apps or the harness")
    for path in sorted(folder.glob("*")):
        if path.suffix not in (".csv", ".json", ".txt"):
            continue
        text = path.read_text(encoding="utf-8", errors="replace")
        if not text.strip():
            found.append(f"{path.name} is empty")
        elif text.startswith(("cat: ", "run-as: ")):
            found.append(f"{path.name} holds an error message instead of a log")
        elif path.suffix == ".json":
            try:
                json.loads(text)
            except ValueError:
                found.append(f"{path.name} is not complete JSON")
    return found


def sessions_by_experiment(folder):
    return Counter(path.name.split("_")[0] for path in folder.glob("*.csv") if not path.name.endswith(".overlay.csv"))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("data", type=Path)
    arguments = parser.parse_args()
    folders = sorted(long_path(arguments.data).glob("api*"))
    if not folders:
        raise SystemExit(f"no device folders under {arguments.data}")
    bad = False
    for folder in folders:
        found = problems(folder)
        bad = bad or bool(found)
        counted = ", ".join(f"{name} {count}" for name, count in sorted(sessions_by_experiment(folder).items()))
        print(f"{folder.name}: {'OK' if not found else f'{len(found)} problems'} ({counted})")
        for problem in found:
            print(f"    {problem}")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
