/* 网关冒烟自测：不依赖后端与模型，验证「后端离线时网关仍可用、降级不报错」。
   用法：node agent-gateway/scripts/selftest.mjs [port]（默认 8765）
   退出码 0 = 全部通过，1 = 有断言失败。 */
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import path from "node:path";

const port = Number(process.argv[2] || 8765);
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const base = "http://127.0.0.1:" + port;

const checks = [];
function check(name, ok, detail) {
  checks.push({ name, ok, detail });
  console.log((ok ? "PASS " : "FAIL ") + name + (detail ? "  " + detail : ""));
}

async function call(method, p, body) {
  const res = await fetch(base + p, {
    method,
    headers: { "Content-Type": "application/json", Authorization: "Bearer selftest" },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let data = null;
  try { data = JSON.parse(text); } catch { data = null; }
  return { status: res.status, data };
}

const child = spawn(process.execPath, [path.join(root, "src", "gateway.mjs")], {
  env: {
    ...process.env,
    PORT: String(port),
    BACKEND: "http://127.0.0.1:9",
    GW_HEALTH_TIMEOUT_MS: "800",
    GW_PROXY_TIMEOUT_MS: "1200",
    GW_LOG_HEADERS: "0",
  },
  stdio: ["ignore", "pipe", "pipe"],
});
let stderr = "";
child.stderr.on("data", (c) => { stderr += String(c); });

async function waitUp(ms) {
  const until = Date.now() + ms;
  while (Date.now() < until) {
    try {
      const r = await fetch(base + "/__gateway/health", { signal: AbortSignal.timeout(1500) });
      if (r.ok) return true;
    } catch { /* 还没起来 */ }
    await new Promise((r) => setTimeout(r, 200));
  }
  return false;
}

try {
  check("网关 2s 内监听端口", await waitUp(2000), base);

  const health = await call("GET", "/__gateway/health");
  check("health 200 且 gateway=ok", health.status === 200 && health.data?.gateway === "ok");
  check("后端离线时 backend_status=unreachable", health.data?.backend_status === "unreachable", String(health.data?.backend_status));
  check("health 带知识库条数 > 0", Number(health.data?.kb_articles) > 0, "kb=" + health.data?.kb_articles);

  const consult = await call("POST", "/api/v1/agent/consult/ask", { question: "水电费怎么缴" });
  check("咨询 200 且 code=0", consult.status === 200 && consult.data?.code === 0, "status=" + consult.status);
  check("咨询有答复文本", typeof consult.data?.data?.answer === "string" && consult.data.data.answer.length > 10);
  check("咨询带 engine 字段", typeof consult.data?.data?.engine === "string", String(consult.data?.data?.engine));

  const suggest = await call("POST", "/api/v1/agent/patrol/suggest", { description: "楼道灭火器过期了" });
  check("隐患建议 200 且给出类型与等级", suggest.status === 200 && !!suggest.data?.data?.hazard_type && !!suggest.data?.data?.hazard_level, [suggest.data?.data?.hazard_type, suggest.data?.data?.hazard_level].join("/"));
  check("隐患建议保留 rule_hits", Array.isArray(suggest.data?.data?.rule_hits) && suggest.data.data.rule_hits.length > 0);

  const todos = await call("GET", "/api/v1/agent/todos/summary");
  check("待办汇总 200 且 upstream=unreachable", todos.status === 200 && todos.data?.data?.upstream === "unreachable", String(todos.data?.data?.upstream));

  const empty = await call("POST", "/api/v1/agent/consult/ask", { question: "" });
  check("空问题 42201 而不是 500", empty.status === 422 && empty.data?.code === 42201, "status=" + empty.status);

  const proxied = await call("GET", "/api/v1/whatever");
  check("未知路径反代、后端离线返回 502", proxied.status === 502 && proxied.data?.code === 50200, "status=" + proxied.status);

  const metrics = await call("GET", "/__gateway/metrics");
  check("运维端点本机可读", metrics.status === 200 && !!metrics.data?.uptime_s);
} catch (err) {
  check("自测脚本本身不抛异常", false, String(err && err.stack));
} finally {
  child.kill();
  await new Promise((r) => setTimeout(r, 300));
}

const failed = checks.filter((c) => !c.ok);
if (failed.length && stderr) console.log("[stderr] " + stderr.split("\n").slice(0, 8).join("\n"));
console.log("");
console.log((checks.length - failed.length) + "/" + checks.length + " 通过");
process.exit(failed.length ? 1 : 0);