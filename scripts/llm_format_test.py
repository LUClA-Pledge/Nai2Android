# -*- coding: utf-8 -*-
"""
LLM 接口格式自测脚本（OpenAI 兼容 Chat Completions）
逐项验证：models 列表 / 基础对话 / thinking 参数 / 思维链字段 / 工具调用完整循环
用法：python scripts/llm_format_test.py
"""
import json
import os
import sys
import urllib.error
import urllib.request
from urllib.parse import urlparse

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")

BASE = "https://opencode.ai/zen/go/v1"
# 出站目标白名单：API Key 只允许发送给该主机
ALLOWED_HOST = "opencode.ai"
# 密钥从环境变量读取，禁止写入仓库
KEY = os.environ.get("LLM_TEST_API_KEY") or ""
if not KEY:
    sys.exit("缺少 LLM_TEST_API_KEY 环境变量（原硬编码密钥已从仓库移除）")
MODEL = "deepseek-v4-flash"  # 注意：实际模型 ID 带连字符，写 deepseekv4flash 会报 ModelError
BROWSER_UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
              "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")


def check_request_url(url: str) -> None:
    """出站前校验：协议限定 http/https，host 限定白名单，禁止回环/私网地址"""
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https"):
        raise ValueError(f"仅允许 http/https 协议，收到: {url}")
    if parsed.hostname != ALLOWED_HOST:
        raise ValueError(f"API Key 只允许发送给 {ALLOWED_HOST}，收到: {url}")


def call(method: str, path: str, body: dict | None = None):
    """发请求，返回 (http状态, 解析后的内容或原始错误文本)"""
    check_request_url(BASE + path)
    req = urllib.request.Request(BASE + path, method=method)
    req.add_header("Authorization", f"Bearer {KEY}")
    req.add_header("Content-Type", "application/json")
    req.add_header("User-Agent", BROWSER_UA)  # 该网关对非浏览器 UA 返回 Cloudflare 1010
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    try:
        with urllib.request.urlopen(req, data=data, timeout=180) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")[:800]
    except Exception as e:  # 网络类错误
        return 0, f"{type(e).__name__}: {e}"


def section(title: str):
    print("\n" + "=" * 72)
    print("▶ " + title)
    print("=" * 72)


def show_choice(result: dict, label: str = "回复"):
    """打印一条响应里的关键信息"""
    choices = result.get("choices") or []
    if not choices:
        print(f"  ({label}: 无 choices) 原始: {json.dumps(result, ensure_ascii=False)[:400]}")
        return None
    msg = choices[0].get("message") or {}
    finish = choices[0].get("finish_reason")
    reasoning = msg.get("reasoning_content", "")
    content = msg.get("content", "")
    calls = msg.get("tool_calls") or []
    print(f"  {label}: finish_reason={finish!r}")
    if reasoning:
        print(f"  reasoning_content: {reasoning[:200]}")
    if content:
        print(f"  content: {content[:300]}")
    for c in calls:
        fn = c.get("function") or {}
        print(f"  tool_call: id={c.get('id')!r} name={fn.get('name')!r} arguments={fn.get('arguments')!r}")
    return msg


def main():
    # ---- 1. 拉取模型列表 ----
    section("1) GET /models —— 拉取模型列表")
    status, result = call("GET", "/models")
    print(f"  HTTP {status}")
    if status == 200:
        ids = [m.get("id") for m in (result.get("data") or [])]
        print(f"  模型数量: {len(ids)}")
        for i in ids:
            print(f"    - {i}")
    else:
        print(f"  失败: {result}")
    print(f"  结论: {'支持拉取模型' if status == 200 else '不支持 /models（需手动添加模型）'}")

    # ---- 2. 基础对话（最小格式） ----
    section("2) POST /chat/completions —— 基础对话（仅 model + messages）")
    status, result = call("POST", "/chat/completions", {
        "model": MODEL,
        "messages": [{"role": "user", "content": "只回复两个字：你好"}],
    })
    print(f"  HTTP {status}")
    if status == 200:
        show_choice(result)
    else:
        print(f"  失败: {result}")

    # ---- 3. thinking 参数（DeepSeek 风格扩展字段是否被接受） ----
    section("3) thinking 参数 —— {type: enabled, reasoning_effort: high} 是否被接受、是否返回思维链")
    status, result = call("POST", "/chat/completions", {
        "model": MODEL,
        "messages": [{"role": "user", "content": "1+1 等于几？简短回答"}],
        "thinking": {"type": "enabled", "reasoning_effort": "high"},
    })
    print(f"  HTTP {status}")
    if status == 200:
        msg = show_choice(result)
        print(f"  结论: 接受 thinking 参数；{'返回了 reasoning_content' if msg and msg.get('reasoning_content') else '未返回 reasoning_content（可能代理剥离了该字段）'}")
    else:
        print(f"  失败: {result}")
        print("  结论: 该供应商不接受 thinking 扩展字段（应关闭 supportsThinking 能力）")

    # ---- 4. thinking disabled ----
    section("4) thinking 关闭 —— {type: disabled}")
    status, result = call("POST", "/chat/completions", {
        "model": MODEL,
        "messages": [{"role": "user", "content": "只回复两个字：好的"}],
        "thinking": {"type": "disabled"},
    })
    print(f"  HTTP {status}")
    if status == 200:
        show_choice(result)
        print("  结论: 接受 thinking disabled")
    else:
        print(f"  失败: {result}")
        print("  结论: 不支持 thinking 参数")

    # ---- 5. 工具调用：第一轮 ----
    section("5) 工具调用第一轮 —— 模型是否按 schema 返回 tool_calls")
    tools = [{
        "type": "function",
        "function": {
            "name": "update_generation_form",
            "description": "修改生图表单字段，只传需要修改的字段",
            "parameters": {
                "type": "object",
                "properties": {
                    "size": {"type": "string", "description": "画幅，如 2K竖图"},
                    "steps": {"type": "integer", "description": "步数 1-28"},
                },
                "required": [],
            },
        },
    }]
    status, result = call("POST", "/chat/completions", {
        "model": MODEL,
        "messages": [{"role": "user", "content": "请把画幅改成 2K竖图，步数设为 24"}],
        "tools": tools,
        "tool_choice": "auto",
    })
    print(f"  HTTP {status}")
    if status != 200:
        print(f"  失败: {result}")
        return
    msg = show_choice(result, "第一轮")
    calls = (msg or {}).get("tool_calls") or []
    if not calls:
        print("  结论: 模型未调用工具（可能不支持工具，或模型直接回答了）")
        return

    # ---- 6. 工具调用：回填 tool 结果，第二轮 ----
    section("6) 工具调用第二轮 —— 回填 tool 消息（带 tool_call_id）后模型给出最终回复")
    first = msg
    messages = [{"role": "user", "content": "请把画幅改成 2K竖图，步数设为 24"}]
    messages.append(first)  # 原样回传带 tool_calls 的 assistant 消息
    for c in calls:
        fn = c.get("function") or {}
        try:
            args = json.loads(fn.get("arguments") or "{}")
        except Exception:
            args = {"_parse_error": fn.get("arguments")}
        messages.append({
            "role": "tool",
            "tool_call_id": c.get("id"),
            "content": json.dumps({"ok": True, "received": args}, ensure_ascii=False),
        })
    status, result = call("POST", "/chat/completions", {
        "model": MODEL,
        "messages": messages,
        "tools": tools,
        "tool_choice": "auto",
    })
    print(f"  HTTP {status}")
    if status == 200:
        msg2 = show_choice(result, "第二轮")
        print(f"  结论: 工具调用完整循环{'可用' if msg2 else '异常'}")
    else:
        print(f"  失败: {result}")


    # ---- 7. usage / 缓存命中 ----
    section("7) usage / 缓存命中 —— 长内容连续两次相同请求，对比 prompt_cache_hit/miss")

    # DeepSeek KVCache：前缀足够长才建缓存，短提示词不会命中
    long_system = (
        "你是一个测试助手。以下是关于图像生成任务的知识库内容，请阅读后记住：\n"
        + "\n".join(
            f"知识条目 {i}：Nai2API 图像生成参数说明，采样器 k_dpmpp_2m_sde 适合通用场景，"
            f"k_euler_ancestral 细节更丰富但速度较慢，步数建议 20-28，scale 建议 4-8，"
            f"CFG 取值范围 0-1，画幅有竖图/横图/方图/2K/4K 等规格，"
            f"negative prompt 建议包含 bad hands, blurry, watermark 等常见质量词。"
            for i in range(120)
        )
    )

    def chat_once(tag: str):
        status, result = call("POST", "/chat/completions", {
            "model": MODEL,
            "messages": [
                {"role": "system", "content": long_system},
                {"role": "user", "content": "请用一句话总结采样器选择建议，不要超过30个字"},
            ],
        })
        usage = (result.get("usage") or {}) if status == 200 else {}
        print(f"  [{tag}] HTTP {status} prompt_tokens={usage.get('prompt_tokens', '?')} "
              f"hit={usage.get('prompt_cache_hit_tokens', '?')} miss={usage.get('prompt_cache_miss_tokens', '?')} "
              f"reasoning={((usage.get('completion_tokens_details') or {}).get('reasoning_tokens', '?'))}")
        return usage

    u1 = chat_once("第一次")
    u2 = chat_once("第二次")
    if u1 and u2:
        h1 = u1.get("prompt_cache_hit_tokens", 0)
        h2 = u2.get("prompt_cache_hit_tokens", 0)
        m1 = u1.get("prompt_cache_miss_tokens", 0)
        m2 = u2.get("prompt_cache_miss_tokens", 0)
        print(f"  第一次: hit={h1} miss={m1} 命中率={h1 * 100 // max(h1 + m1, 1)}%")
        print(f"  第二次: hit={h2} miss={m2} 命中率={h2 * 100 // max(h2 + m2, 1)}%")
        print(f"  结论: {'缓存命中正常（第二次命中数明显增加）' if h2 > h1 else '未观察到缓存命中（网关可能不返回 usage 或未启用 KVCache）'}")
    else:
        print(f"  结论: 网关未返回 usage 字段，App 内统计将显示为 0（需在 App 侧容错）")


if __name__ == "__main__":
    main()
