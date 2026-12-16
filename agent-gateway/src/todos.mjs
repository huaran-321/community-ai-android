import { createHash } from "node:crypto";
import { chat } from "./llm.mjs";
import { config } from "./config.mjs";

const CACHE_MS = 60_000;
const CACHE_MAX = 32;
// 按调用者令牌分桶：待办统计是账号维度的，全局单例缓存会把 A 的统计返回给 B
const cache = new Map();

async function fetchBackend(path, headers) {
  const res = await fetch(config.backend + path, {
    headers: { Authorization: headers.authorization || headers.Authorization || "" },
    signal: AbortSignal.timeout(8000),
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    /* 非 JSON 交给上层处理 */
  }
  return { status: res.status, json, text };
}

const EMPTY = { pending: 0, processing: 0, done: 0, ignored: 0, expired: 0, high_priority: 0, overdue: 0 };

function briefByRule(s) {
  const parts = [];
  if (s.pending) parts.push(s.pending + " 条待处理");
  if (s.processing) parts.push(s.processing + " 条处理中");
  if (s.high_priority) parts.push(s.high_priority + " 条高优先级");
  if (s.overdue) parts.push(s.overdue + " 条已过期");
  if (!parts.length) return "当前没有待办，工作台保持清爽。";
  return "今天有 " + parts.join("、") + "，建议先处理高优先级与已过期的条目。";
}

function cacheKeyOf(headers) {
  const auth = headers.authorization || headers.Authorization || "";
  if (!auth) return "";
  return createHash("sha256").update(auth).digest("hex").slice(0, 16);
}

function remember(key, body) {
  if (!key) return;
  cache.set(key, { at: Date.now(), body });
  while (cache.size > CACHE_MAX) {
    const oldest = cache.keys().next().value;
    cache.delete(oldest);
  }
}

export async function summary(headers) {
  let base = EMPTY;
  let upstream = "ok";
  const key = cacheKeyOf(headers);
  const entry = key ? cache.get(key) : null;
  const fresh = entry && Date.now() - entry.at < CACHE_MS;

  if (fresh) {
    base = entry.body;
    upstream = "cache";
  } else {
    try {
      const res = await fetchBackend("/api/v1/agent/todos/summary", headers);
      const data = res.json?.data || res.json || {};
      if (res.status === 200 && typeof data === "object") {
        base = { ...EMPTY, ...data };
        remember(key, base);
        upstream = "ok";
      } else {
        upstream = "http-" + res.status;
      }
    } catch (err) {
      upstream = "unreachable";
      console.warn("[todos] 后端不可达：" + (err.message || err));
    }
    if (upstream !== "ok" && entry) base = entry.body;
  }

  let brief = briefByRule(base);
  let engine = "rule";
  const hasWork = base.pending + base.processing + base.high_priority + base.overdue > 0;
  if (hasWork) {
    try {
      const { text } = await chat(
        "你是社区工作台助手。根据待办统计写一句给工作人员看的中文提醒，40 字以内，不要编号，不要重复数字列表。",
        JSON.stringify(base),
        { maxTokens: 80, timeoutMs: 10000 }
      );
      if (text && text.length <= 120) {
        brief = text.trim();
        engine = "local-llm";
      }
    } catch (err) {
      console.warn("[todos] llm 不可用，用规则句：" + (err.message || err));
    }
  }

  return { status: 200, body: { ...base, brief, engine, upstream } };
}
