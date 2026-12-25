#!/usr/bin/env python3
"""
LifeAlarm Companion Sync Bridge (Zero-dependency Python 3)
Read-only bridge exposing Obsidian `定时提醒.md` as GET /api/alarms JSON for LifeAlarm Android App.

Usage:
  export FNS_MCP_URL="http://127.0.0.1:9000/api/mcp"
  export FNS_AUTH_TOKEN="<your-fns-token>"
  export FNS_VAULT="yyzm"
  export ALARM_BRIDGE_TOKEN="<optional-bearer-token>"
  export ALARM_BRIDGE_PORT="19190"
  python3 sync_bridge.py
"""

from __future__ import annotations

from datetime import datetime, timedelta, timezone
import hashlib
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import os
import re
import urllib.request

CN_TZ = timezone(timedelta(hours=8))
REMINDERS_PATH = "01_Schedule（日程与目标：时间调度中心）/人生管理系统/00_当下与红线/定时提醒.md"
WEEKDAY_MAP = {"一": 0, "二": 1, "三": 2, "四": 3, "五": 4, "六": 5, "日": 6, "天": 6}


def fetch_note_via_mcp(mcp_url: str, auth_token: str, vault: str, note_path: str) -> str:
    payload = {
        "jsonrpc": "2.0",
        "id": 1,
        "method": "tools/call",
        "params": {
            "name": "note_get",
            "arguments": {"path": note_path, "vault": vault},
        },
    }
    req = urllib.request.Request(
        mcp_url,
        data=json.dumps(payload).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            "Accept": "application/json, text/event-stream",
            "Authorization": f"Bearer {auth_token}",
        },
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=10) as resp:
        raw = resp.read().decode("utf-8", errors="replace")
    # Handle SSE or plain JSON responses from fast-note-sync MCP
    for line in raw.splitlines():
        if line.startswith("data:"):
            raw = line[5:].strip()
            break
    data = json.loads(raw)
    content = data.get("result", {}).get("content", [])
    if content and isinstance(content, list):
        return content[0].get("text", "")
    return ""


def next_trigger_for_rule(kind: str, rule: str, now: datetime) -> datetime | None:
    rule = rule.strip()
    m = re.match(r"^(\d{4})-(\d{2})-(\d{2})\s+(\d{2}):(\d{2})$", rule)
    if m:
        dt = datetime(
            int(m.group(1)), int(m.group(2)), int(m.group(3)),
            int(m.group(4)), int(m.group(5)), tzinfo=CN_TZ
        )
        return dt if dt > now - timedelta(minutes=1) else None

    m = re.match(r"^每天\s+(\d{2}):(\d{2})$", rule)
    if m:
        dt = now.replace(hour=int(m.group(1)), minute=int(m.group(2)), second=0, microsecond=0)
        if dt <= now:
            dt += timedelta(days=1)
        return dt

    m = re.match(r"^每周([一二三四五六日天])\s+(\d{2}):(\d{2})$", rule)
    if m:
        target_wd = WEEKDAY_MAP[m.group(1)]
        dt = now.replace(hour=int(m.group(2)), minute=int(m.group(3)), second=0, microsecond=0)
        days_ahead = (target_wd - now.weekday()) % 7
        if days_ahead == 0 and dt <= now:
            days_ahead = 7
        return dt + timedelta(days=days_ahead)

    m = re.match(r"^每月(\d{1,2})日\s+(\d{2}):(\d{2})$", rule)
    if m:
        day = int(m.group(1))
        hour, minute = int(m.group(2)), int(m.group(3))
        year, month = now.year, now.month
        for _ in range(2):
            try:
                dt = datetime(year, month, day, hour, minute, tzinfo=CN_TZ)
                if dt > now:
                    return dt
            except ValueError:
                pass
            month += 1
            if month > 12:
                month = 1
                year += 1
    return None


def parse_reminders_md(md: str, now: datetime) -> list[dict]:
    alarms: list[dict] = []
    for raw in md.splitlines():
        line = raw.strip()
        if not line.startswith("|"):
            continue
        cols = [c.strip() for c in line.strip("|").split("|")]
        if len(cols) < 4:
            continue
        status, kind, rule, title = cols[0], cols[1], cols[2], cols[3]
        if status.lower() in ("[x]", "x") or status == "完成" or set(status) <= {"-"}:
            continue
        dt = next_trigger_for_rule(kind, rule, now)
        if not dt:
            continue
        alarm_id = "fns-" + hashlib.sha1(f"{kind}|{rule}|{title}|{int(dt.timestamp())}".encode()).hexdigest()[:12]
        level = "red" if ("红线" in title or "考试" in title or "考" in title) else "yellow"
        alarms.append({
            "id": alarm_id,
            "title": title,
            "trigger_at": int(dt.timestamp() * 1000),
            "level": level,
            "source": "fns",
            "done": False,
        })
    alarms.sort(key=lambda x: x["trigger_at"])
    return alarms


class Handler(BaseHTTPRequestHandler):
    def do_GET(self) -> None:  # noqa: N802
        if self.path.split("?")[0] != "/api/alarms":
            self.send_response(404)
            self.end_headers()
            return

        expected = os.environ.get("ALARM_BRIDGE_TOKEN", "").strip()
        if expected:
            auth = self.headers.get("Authorization", "")
            if auth != f"Bearer {expected}":
                self.send_response(401)
                self.end_headers()
                return

        mcp_url = os.environ.get("FNS_MCP_URL", "http://127.0.0.1:9000/api/mcp")
        auth_token = os.environ.get("FNS_AUTH_TOKEN", "")
        vault = os.environ.get("FNS_VAULT", "yyzm")
        now = datetime.now(CN_TZ)
        try:
            md = fetch_note_via_mcp(mcp_url, auth_token, vault, REMINDERS_PATH)
            alarms = parse_reminders_md(md, now)
            body = json.dumps({"updated_at": now.isoformat(), "alarms": alarms}, ensure_ascii=False).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        except Exception as exc:
            err = json.dumps({"error": str(exc)}, ensure_ascii=False).encode("utf-8")
            self.send_response(500)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(err)))
            self.end_headers()
            self.wfile.write(err)

    def log_message(self, fmt: str, *args) -> None:
        return


def main() -> None:
    port = int(os.environ.get("ALARM_BRIDGE_PORT", "19190"))
    server = HTTPServer(("127.0.0.1", port), Handler)
    print(f"[LifeAlarm Bridge] listening on http://127.0.0.1:{port}/api/alarms")
    server.serve_forever()


if __name__ == "__main__":
    main()
