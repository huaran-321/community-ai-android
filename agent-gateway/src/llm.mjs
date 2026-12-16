import { config } from "./config.mjs";

let warmInFlight = null;

/** Ollama /api/chat 单轮封装：非流式、带超时，失败抛错由调用方降级。 */
export async function chat(system, user, opts = {}) {
  const body = {
    model: opts.model || config.model,
    stream: false,
    messages: [
      { role: "system", content: system },
      { role: "user", content: user },
    ],
    keep_alive: config.keepAlive,
    options: {
      num_ctx: opts.numCtx ?? config.numCtx,
      temperature: opts.temperature ?? config.temperature,
      num_predict: opts.maxTokens ?? config.maxTokens,
      top_p: 0.9,
      repeat_penalty: 1.1,
    },
  };
  if (opts.json) body.format = "json";

  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), opts.timeoutMs ?? config.llmTimeoutMs);
  const started = Date.now();
  try {
    const res = await fetch(config.ollama + "/api/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal: ctrl.signal,
    });
    if (!res.ok) {
      throw new Error("ollama HTTP " + res.status + " " + (await res.text()).slice(0, 160));
    }
    const data = await res.json();
    const text = (data?.message?.content || "").trim();
    if (!text) throw new Error("ollama 返回空内容");
    return { text, ms: Date.now() - started };
  } finally {
    clearTimeout(timer);
  }
}

/** 取 JSON 输出：模型偶尔包一层 ```json 或加解释，这里只做最小清洗。 */
export async function chatJson(system, user, opts = {}) {
  const { text, ms } = await chat(system, user, { ...opts, json: true });
  const cleaned = text
    .replace(/^```(?:json)?/i, "")
    .replace(/```$/, "")
    .trim();
  const start = cleaned.indexOf("{");
  const end = cleaned.lastIndexOf("}");
  const slice = start >= 0 && end > start ? cleaned.slice(start, end + 1) : cleaned;
  return { json: JSON.parse(slice), raw: text, ms };
}

const PRIME_SYSTEM = "你是社区事务问答助手，只能依据【资料】回答，控制在 120 字以内。";
const PRIME_USER =
  "【资料】\n[1] 《水电费怎么缴？》（分类 UTILITY）\n" +
  "居民在移动端「我的水电账单」中打开待缴账单，点击「立即缴费/完成支付」后，系统按当前口径记账并更新账单状态；也可到社区服务大厅现金或扫码缴费，由收费岗在电脑端登记。".repeat(6) +
  "\n\n【问题】水电费怎么缴";

/** 启动预热：先装模型，再用接近真实咨询的长上下文跑一次，把首包/prefill 路径一起焐热。 */
export async function warm() {
  const started = Date.now();
  try {
    const res = await fetch(config.ollama + "/api/generate", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        model: config.model,
        prompt: "你好",
        stream: false,
        keep_alive: config.keepAlive,
        options: { num_ctx: config.numCtx, num_predict: 8 },
      }),
      signal: AbortSignal.timeout(config.warmTimeoutMs),
    });
    if (!res.ok) return { ok: false, reason: "ollama HTTP " + res.status, ms: Date.now() - started };
    await res.json();
    const loadMs = Date.now() - started;
    // 只装模型不够：真实咨询的 prompt 有 1.5–2 千 token，prefill 与首包在装载后仍可能超过 8 秒，必须用长上下文再焐一次
    const t2 = Date.now();
    const prime = await fetch(config.ollama + "/api/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        model: config.model,
        stream: false,
        keep_alive: config.keepAlive,
        messages: [
          { role: "system", content: PRIME_SYSTEM },
          { role: "user", content: PRIME_USER },
        ],
        options: { num_ctx: config.numCtx, num_predict: 4 },
      }),
      signal: AbortSignal.timeout(config.warmTimeoutMs),
    });
    if (!prime.ok) return { ok: true, ms: loadMs, primeMs: Date.now() - t2, primeOk: false };
    await prime.json();
    return { ok: true, ms: loadMs, primeMs: Date.now() - t2, primeOk: true };
  } catch (err) {
    return { ok: false, reason: String(err.message || err), ms: Date.now() - started };
  }
}

/** /api/ps 只列真正驻留内存的模型；/api/tags 列的是已安装。两者含义不同，health 不能混用。 */
export async function resident() {
  try {
    const res = await fetch(config.ollama + "/api/ps", { signal: AbortSignal.timeout(config.modelProbeTimeoutMs) });
    if (!res.ok) return [];
    const data = await res.json();
    return (data?.models || []).map((m) => m.name || m.model).filter(Boolean);
  } catch {
    return [];
  }
}

/** 模型被换出（keep_alive 到期或 ollama 重启）后重装要 50–90 秒，远超 8 秒契约：后台补热，本次请求直接走检索。 */
export function ensureWarm() {
  if (warmInFlight) return warmInFlight;
  warmInFlight = warm().finally(() => {
    warmInFlight = null;
  });
  return warmInFlight;
}

export async function health() {
  try {
    const res = await fetch(config.ollama + "/api/tags", { signal: AbortSignal.timeout(config.modelProbeTimeoutMs) });
    if (!res.ok) return { ok: false, reason: "ollama HTTP " + res.status };
    const data = await res.json();
    const installed = (data?.models || []).map((m) => m.name);
    const running = await resident();
    const has = (list) => list.some((n) => n === config.model || n.startsWith(config.model.split(":")[0] + ":"));
    return { ok: true, model: config.model, loaded: has(running), resident: running, models: installed, installed: has(installed) };
  } catch (err) {
    return { ok: false, reason: String(err.message || err) };
  }
}
