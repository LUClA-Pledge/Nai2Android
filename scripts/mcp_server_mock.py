# -*- coding: utf-8 -*-
"""
极简 Streamable HTTP MCP 服务器（仅用于验证协议格式）
实现：initialize / notifications/initialized / tools/list / tools/call
用法：python scripts/mcp_server_mock.py [--sse]   # --sse 时所有响应走 text/event-stream
"""
import json
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer

USE_SSE = "--sse" in sys.argv
PORT = 8765

TOOLS = [
    {
        "name": "get_weather",
        "description": "查询指定城市的当前天气",
        "inputSchema": {
            "type": "object",
            "properties": {
                "city": {"type": "string", "description": "城市名，如 北京"}
            },
            "required": ["city"],
        },
    },
    {
        "name": "search_files",
        "description": "按关键字搜索本地文件",
        "inputSchema": {
            "type": "object",
            "properties": {
                "keyword": {"type": "string", "description": "搜索关键字"}
            },
            "required": ["keyword"],
        },
    },
]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def _respond(self, payload=None, status=200, session_id=None):
        if payload is None:
            body = b""
        elif USE_SSE:
            body = f"event: message\ndata: {json.dumps(payload, ensure_ascii=False)}\n\n".encode("utf-8")
        else:
            body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        if payload is not None:
            self.send_header("Content-Type", "text/event-stream" if USE_SSE else "application/json")
        if session_id:
            self.send_header("Mcp-Session-Id", session_id)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)

    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        try:
            req = json.loads(self.rfile.read(length).decode("utf-8"))
        except Exception:
            self._respond({"jsonrpc": "2.0", "id": None, "error": {"code": -32700, "message": "Parse error"}}, 400)
            return

        method = req.get("method")
        rid = req.get("id")
        sid = self.headers.get("Mcp-Session-Id") or "mock-session-abc123"

        if method == "initialize":
            self._respond({
                "jsonrpc": "2.0", "id": rid,
                "result": {
                    "protocolVersion": "2025-03-26",
                    "capabilities": {"tools": {}},
                    "serverInfo": {"name": "mock-mcp", "version": "1.0.0"},
                },
            }, session_id=sid)
        elif method == "notifications/initialized":
            # 通知：HTTP 202 空响应体
            self.send_response(202)
            self.send_header("Content-Length", "0")
            self.end_headers()
        elif method == "tools/list":
            self._respond({"jsonrpc": "2.0", "id": rid, "result": {"tools": TOOLS}}, session_id=sid)
        elif method == "tools/call":
            params = req.get("params") or {}
            name = params.get("name", "")
            args = params.get("arguments") or {}
            content = [{
                "type": "text",
                "text": f"[mock] 已调用 {name}，参数: {json.dumps(args, ensure_ascii=False)}",
            }]
            self._respond({
                "jsonrpc": "2.0", "id": rid,
                "result": {"content": content, "isError": False},
            }, session_id=sid)
        else:
            self._respond({
                "jsonrpc": "2.0", "id": rid,
                "error": {"code": -32601, "message": f"Method not found: {method}"},
            }, session_id=sid)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    print(f"mock MCP server listening on 127.0.0.1:{PORT} (sse={USE_SSE})", flush=True)
    HTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
