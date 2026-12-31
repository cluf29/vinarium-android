#!/usr/bin/env python3
"""Fail the CI job when osv-scanner reports a critical or high finding.

Usage: check-osv-severity.py <osv-results.json>

osv-scanner exits non-zero for any vulnerability, but this project only blocks
CI on CRITICAL/HIGH findings (CVSS >= 7.0, or an unknown severity to stay
conservative). The JSON file is produced by osv-scanner with --format json.
"""

import json
import sys

CVSS_BLOCK_THRESHOLD = 7.0


def main(path: str) -> int:
    try:
        with open(path, encoding="utf-8") as handle:
            data = json.load(handle)
    except (OSError, json.JSONDecodeError) as exc:
        print(f"OSV results unreadable ({path}): {exc}", file=sys.stderr)
        return 1

    blocking = []

    for result in data.get("results", []):
        for entry in result.get("packages", []):
            pkg = entry.get("package", {})
            name = pkg.get("name", "unknown")
            version = pkg.get("version", "unknown")
            groups = entry.get("groups", [])
            if not groups and not entry.get("vulnerabilities"):
                continue
            if not groups:
                blocking.append((name, version, "unknown", "no group"))
                continue
            for group in groups:
                raw_severity = group.get("max_severity")
                try:
                    severity = float(raw_severity)
                except (TypeError, ValueError):
                    severity = None
                if severity is None or severity >= CVSS_BLOCK_THRESHOLD:
                    ids = ", ".join(group.get("ids", [])) or "unknown"
                    blocking.append(
                        (name, version, raw_severity or "unknown", ids)
                    )

    if blocking:
        print(
            f"Blocking OSV findings (critical/high, CVSS >= {CVSS_BLOCK_THRESHOLD}):",
            file=sys.stderr,
        )
        for name, version, severity, ids in blocking:
            print(f"  - {name}:{version} severity={severity} ({ids})", file=sys.stderr)
        return 1

    print("OSV scan: no critical/high vulnerabilities.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "osv-results.json"))
