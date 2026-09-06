# -*- coding: utf-8 -*-
"""
MCP Streamable HTTP 客户端流程验证脚本
流程：initialize → notifications/initialized → tools/list → tools/call
同时验证：JSON 与 SSE 两种响应、Mcp-Session-Id 回传、JSON-RPC 错误
用法：先启动 python scripts/mcp_server_mock.py [--sse]，再运行本脚本
"""
import json
import sys
import urllib.error
import urllib.request
from urllib.parse import urlparse

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")

BASE = "http://127.0.0.1:8765"
_counter = 0


def check_loopback_url(url: str) -> None:
    """出站前校验：本测试脚本只允许访问本机回环地址上的 mock 服务器"""
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https"):
        raise ValueError(f"仅允许 http/https 协议，收到: {url}")
    if parsed.hostname not in ("127.0.0.1", "localhost", "::1"):
        raise ValueError(f"测试脚本只允许访问本地回环地址，收到: {url}")


def rpc(method: str, params: dict | None = None, session_id: str | None = None):
    """发一个 JSON-RPC 请求，返回 (session_id, content_type, 解析后的JSON或错误文本)"""
    global _counter
    _counter += 1
    check_loopback_url(BASE)
    body = {"jsonrpc": "2.0", "id": _counter, "method": method}
    if params is not None:
        body["params"] = params
    req = urllib.request.Request(BASE, data=json.dumps(body).encode("utf-8"), method="POST")
    req.add_header("Content-Type", "application/json")
    req.add_header("Accept", "application/json, text/event-stream")
    if session_id:
        req.add_header("Mcp-Session-Id", session_id)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            ctype = resp.headers.get("Content-Type", "")
            sid = resp.headers.get("Mcp-Session-Id")
            raw = resp.read().decode("utf-8")
            return sid, ctype, parse(ctype, raw)
    except urllib.error.HTTPError as e:
        return session_id, e.headers.get("Content-Type", ""), e.read().decode("utf-8", "replace")[:400]


def parse(ctype: str, raw: str):
    if "text/event-stream" in ctype:
        # SSE：取所有 data: 行拼起来解析
        data = "".join(line[5:].strip() for line in raw.splitlines() if line.startswith("data:"))
        return json.loads(data)
    return json.loads(raw)


def show(label: str, sid, ctype, payload):
    if isinstance(payload, dict) and "result" in payload:
        result = payload["result"]
        if "tools" in result:
            tools = result["tools"]
            print(f"  {label}: session={sid!r} type={ctype.split(';')[0]!r}")
            for t in tools:
                print(f"    tool: {t['name']} | schema_keys={list((t.get('inputSchema') or {}).keys())}")
        elif "content" in result:
            print(f"  {label}: session={sid!r} type={ctype.split(';')[0]!r}")
            for c in result["content"]:
                print(f"    content[{c.get('type')}]: {c.get('text')}")
        else:
            print(f"  {label}: session={sid!r} type={ctype.split(';')[0]!r} result={json.dumps(result, ensure_ascii=False)[:200]}")
    else:
        print(f"  {label}: !! {payload}")


def main():
    # 1. initialize
    sid, ctype, payload = rpc("initialize", {
        "protocolVersion": "2025-06-18",
        "capabilities": {},
        "clientInfo": {"name": "Nai2Android-test", "version": "0.1.0"},
    })
    show("initialize", sid, ctype, payload)
    server_version = payload["result"].get("protocolVersion") if isinstance(payload, dict) else "?"
    print(f"  协商协议版本: {server_version}")

    # 2. notifications/initialized —— 通知无 id，服务器应返回 202 空体（此处仅确认不抛错）
    check_loopback_url(BASE)
    req = urllib.request.Request(BASE, data=json.dumps(
        {"jsonrpc": "2.0", "method": "notifications/initialized"}).encode(), method="POST")
    req.add_header("Content-Type", "application/json")
    req.add_header("Accept", "application/json, text/event-stream")
    if sid:
        req.add_header("Mcp-Session-Id", sid)
    with urllib.request.urlopen(req, timeout=15) as resp:
        print(f"  notifications/initialized: HTTP {resp.status}, body={resp.read()!r}")

    # 3. tools/list（带 session id 回传）
    sid2, ctype, payload = rpc("tools/list", session_id=sid)
    show("tools/list", sid2, ctype, payload)

    # 4. tools/call
    sid3, ctype, payload = rpc("tools/call", {
        "name": "get_weather",
        "arguments": {"city": "北京"},
    }, session_id=sid)
    show("tools/call", sid3, ctype, payload)

    # 5. 错误路径：未知方法
    _, _, payload = rpc("unknown_method", session_id=sid)
    print(f"  未知方法: {payload if isinstance(payload, str) else json.dumps(payload, ensure_ascii=False)[:200]}")


if __name__ == "__main__":
    main()
