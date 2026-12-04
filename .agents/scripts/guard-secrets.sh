#!/usr/bin/env bash
set -euo pipefail

exec python3 -c '
import json
import os
import re
import sys

try:
    payload = json.load(sys.stdin)
except Exception:
    print(json.dumps({"decision": "allow"}))
    sys.exit(0)

tool_call = payload.get("toolCall") or {}
tool_name = tool_call.get("name", "")
args = tool_call.get("args") or {}

def deny(reason: str) -> None:
    print(json.dumps({"decision": "deny", "reason": reason}))
    sys.exit(0)

PLACEHOLDER_WORDS = ("example", "placeholder", "your_", "dummy", "xxxx", "0000", "change_me")

SECRET_PATTERNS = [
    ("Paystack secret key", re.compile(r"sk_(?:live|test)_[A-Za-z0-9]{20,}")),
    ("Resend API key", re.compile(r"\bre_[A-Za-z0-9]{20,}")),
    ("Private key block", re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----")),
    (
        "Supabase service/JWT token",
        re.compile(r"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9\.[A-Za-z0-9_-]{30,}\.[A-Za-z0-9_-]{20,}"),
    ),
]

if tool_name in ("write_file", "edit_file"):
    path = str(args.get("Path", ""))
    base = os.path.basename(path)

    if base == "guard-secrets.sh":
        print(json.dumps({"decision": "allow"}))
        sys.exit(0)

    if re.match(r"^\.env(\.local|\.production|\.development|\.staging)?$", base):
        deny(f"Blocked writing directly to secret env file {base}. Use .env.example for templates and platform env vars for real secrets.")

    texts = []
    for key in ("Content", "Replacement"):
        val = args.get(key)
        if isinstance(val, str):
            texts.append(val)
    edits = args.get("Edits")
    if isinstance(edits, list):
        for item in edits:
            if isinstance(item, dict) and isinstance(item.get("Replacement"), str):
                texts.append(item["Replacement"])

    for text in texts:
        for line in text.splitlines():
            lower_line = line.lower()
            if any(marker in lower_line for marker in PLACEHOLDER_WORDS):
                continue
            for label, pattern in SECRET_PATTERNS:
                if pattern.search(line):
                    deny(f"Blocked potential {label} in {base}. Store secrets strictly in environment variables, never in repository files.")

elif tool_name == "run_command":
    cmd = str(args.get("CommandLine", ""))
    destructive_patterns = [
        ("force git push", re.compile(r"\bgit\s+push\b[^\n]*(?:--force(?:-with-lease)?|\s-f(?:\s|$))")),
        ("root/home recursive delete", re.compile(r"\brm\s+-[a-zA-Z]*r[a-zA-Z]*f[a-zA-Z]*\s+(?:/|~(?:/|\s|$)|\$HOME(?:/|\s|$))")),
        ("database/schema drop", re.compile(r"(?i)\bDROP\s+(?:DATABASE|SCHEMA\s+public)\b")),
    ]
    for label, pattern in destructive_patterns:
        if pattern.search(cmd):
            deny(f"Blocked destructive command ({label}). Confirm explicitly with the user if ever truly intended.")

print(json.dumps({"decision": "allow"}))
'
