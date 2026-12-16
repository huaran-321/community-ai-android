// 模型基准：首 token 延迟、生成速度、网关端到端耗时
const OLLAMA = process.env.OLLAMA || "http://127.0.0.1:11434";
const MODEL = process.env.MODEL || "qwen2.5:7b-instruct";
const GW = process.env.GW || "http://127.0.0.1:8100";

const t0 = Date.now();
const r = await fetch(OLLAMA + "/api/chat", {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify({
    model: MODEL,
    stream: false,
    messages: [
      { role: "system", content: "你是社区问答助手，回答控制在 80 字以内。" },
      { role: "user", content: "物业费按什么标准收？" },
    ],
    options: { temperature: 0.2, num_predict: 160 },
  }),
});
const d = await r.json();
const wall = Date.now() - t0;
const genTok = d.eval_count || 0;
const genNs = d.eval_duration || 1;
console.log("== 直连 Ollama ==");
console.log("wall_ms=" + wall + " load_ms=" + Math.round((d.load_duration || 0) / 1e6) + " prompt_tok=" + d.prompt_eval_count);
console.log("gen_tok=" + genTok + " gen_tps=" + (genTok / (genNs / 1e9)).toFixed(1));
console.log("answer=" + (d.message?.content || "").trim().slice(0, 160));

async function gwCall(label, path, body) {
  const s = Date.now();
  const res = await fetch(GW + path, {
    method: body ? "POST" : "GET",
    headers: { "Content-Type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
  });
  const j = await res.json();
  console.log("\n== " + label + " == " + res.status + " " + (Date.now() - s) + "ms");
  return j;
}

const c = await gwCall("网关 consult", "/api/v1/agent/consult/ask", { question: "物业费怎么收，一年多少钱？" });
console.log("engine=" + c.engine + " no_answer=" + c.no_answer + " conf=" + c.confidence + " intent=" + c.intent + " cites=" + c.citations.length);
console.log("answer=" + String(c.answer).slice(0, 240));

const s = await gwCall("网关 suggest", "/api/v1/agent/patrol/suggest", { description: "楼道里灭火器压力不足，消火栓被杂物遮挡" });
console.log("type=" + s.hazard_type + " level=" + s.hazard_level + " conf=" + s.confidence + " engine=" + s.engine);
console.log("advice=" + s.advice);

const q = await gwCall("网关 consult（无命中）", "/api/v1/agent/consult/ask", { question: "火星殖民政策怎么申请" });
console.log("engine=" + q.engine + " no_answer=" + q.no_answer + " conf=" + q.confidence + " cites=" + q.citations.length);
console.log("answer=" + String(q.answer).slice(0, 160));
