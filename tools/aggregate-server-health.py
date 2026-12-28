#!/usr/bin/env python3
"""Aggregate Nuvio server-health master JSONL files into a bundled seed.

Reads one or more `server-health.jsonl` masters (the file the test app
writes to Downloads/Nuvio/, one JSON object per line: a snapshot
header plus one record per server), merges them by server key, and
writes a seed JSONL suitable for `app/src/main/assets/server-health-seed.jsonl`
(loaded by ServerHealthStore.importMasterIfNeeded on first launch).

Privacy/longevity: sample URLs are dropped entirely (debrid URLs expire
and can contain tokens); torrent identity (infohash+file) and all
counters/latencies/timestamps are kept, which is what the ordering
logic needs on day one.

Usage:
    python3 tools/aggregate-server-health.py master1.jsonl [master2.jsonl ...] -o app/src/main/assets/server-health-seed.jsonl
"""

import argparse
import json
import sys


def load_records(paths):
    records = {}
    for path in paths:
        with open(path, "r", encoding="utf-8") as handle:
            for line in handle:
                line = line.strip()
                if not line:
                    continue
                try:
                    item = json.loads(line)
                except json.JSONDecodeError:
                    continue
                if item.get("type") == "snapshot":
                    continue
                key = item.get("k")
                if not key:
                    continue
                rec = records.get(key)
                if rec is None:
                    records[key] = {
                        "k": key,
                        "a": item.get("a", ""),
                        "s": int(item.get("s", 0)),
                        "f": int(item.get("f", 0)),
                        "cf": int(item.get("cf", 0)),
                        "e": float(item.get("e", 0.0)),
                        "la": int(item.get("la", 0)),
                        "ls": int(item.get("ls", 0)),
                        "lv": int(item.get("lv", 0)),
                        "hash": item.get("hash") or None,
                        "idx": item.get("idx"),
                        "_ewma_weight": float(item.get("e", 0.0)) * int(item.get("s", 0)),
                        "_successes_for_ewma": int(item.get("s", 0)),
                    }
                else:
                    rec["s"] += int(item.get("s", 0))
                    rec["f"] += int(item.get("f", 0))
                    rec["_ewma_weight"] += float(item.get("e", 0.0)) * int(item.get("s", 0))
                    rec["_successes_for_ewma"] += int(item.get("s", 0))
                    # Streak + identity fields follow the freshest record.
                    if int(item.get("la", 0)) >= rec["la"]:
                        rec["a"] = item.get("a", rec["a"])
                        rec["cf"] = int(item.get("cf", 0))
                        if item.get("hash"):
                            rec["hash"] = item.get("hash")
                        if item.get("idx") is not None:
                            rec["idx"] = item.get("idx")
                    rec["la"] = max(rec["la"], int(item.get("la", 0)))
                    rec["ls"] = max(rec["ls"], int(item.get("ls", 0)))
                    rec["lv"] = max(rec["lv"], int(item.get("lv", 0)))
    for rec in records.values():
        total_s = rec.pop("_successes_for_ewma")
        weight = rec.pop("_ewma_weight")
        rec["e"] = (weight / total_s) if total_s > 0 else 0.0
    return records


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", nargs="+", help="server-health.jsonl master files")
    parser.add_argument("-o", "--output", required=True, help="seed JSONL to write")
    args = parser.parse_args()

    records = load_records(args.inputs)
    ordered = [records[key] for key in sorted(records)]

    with open(args.output, "w", encoding="utf-8") as out:
        header = {"v": 1, "type": "snapshot", "exportedAt": 0, "seed": True}
        out.write(json.dumps(header) + "\n")
        for rec in ordered:
            out.write(json.dumps(rec, separators=(",", ":")) + "\n")

    dead = sum(1 for r in ordered if r["cf"] >= 4)
    fast = sum(1 for r in ordered if r["s"] > 0 and 0 < r["e"] < 4000)
    print(f"servers={len(ordered)} dead={dead} fast={fast} -> {args.output}", file=sys.stderr)


if __name__ == "__main__":
    main()
