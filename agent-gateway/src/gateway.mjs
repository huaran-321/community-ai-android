import http from "node:http";
import { config } from "./config.mjs";
import { health as llmHealth, warm as llmWarm } from "./llm.mjs";
import { loadArticles } from "./kb.mjs";
import * as consult from "./consult.mjs";
import * as suggest from "./suggest.mjs";
import * as todos from "./todos.mjs";
import { record, noteFallback, snapshot } from "./metrics.mjs";
import { DASHBOARD_HTML } from "./dashboard.mjs";

const ROUTES = [
  { method: "POST", re: /^\/api\/v1\/agent\/consult\/ask$/, handle: (ctx) => consult.ask(ctx.body) },
  {
    method: "POST",
    re: /^\/api\/v1\/agent\/consult\/messages\/([^/]+)\/feedback$/,
    handle: (ctx, m) => consult.feedback(decodeURIComponent(m[1]), ctx.body),
  },
  { method: "POST", re: /^\/api\/v1\/agent\/patrol\/suggest$/, handle: (ctx) => suggest.suggest(ctx.body) },
  {
    method: "POST",
    re: /^\/api\/v1\/agent\/patrol\/suggestions\/([^/]+)\/feedback$/,
    handle: (ctx, m) => suggest.feedback(decodeURIComponent(m[1]), ctx.body),
  },
  { method: "GET", re: /^\/api\/v1\/agent\/todos\/summary$/, handle: (ctx) => todos.summary(ctx.headers) },
];

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on("data", (c) => {
      size += c.length;
      if (size > config.bodyLimitBytes) {
        reject(new Error("请求体超过 " + config.bodyLimitBytes + " 字节"));
        req.destroy();
        return;
      }
      chunks.push(c);
    });
    req.on("end", () => resolve(Buffer.concat(chunks)));
    req.on("error", reject);
  });
}

/* 答复体里三个可选字段（§19.6）反复被读：engine 打日志、upstream 记降级原因。
   一次取出，避免每处都写一遍 typeof 判断。 */
function metaOf(body) {
  const o = body && typeof body === "object" ? body : {};
  return {
    engine: typeof o.engine === "string" ? o.engine : "",
    upstream: typeof o.upstream === "string" ? o.upstream : "",
  };
}

function pathKeyOf(url) {
  const p = String(url || "").split("?")[0];
  return p.startsWith("/api/v1/agent/") ? "agent" : "rest";
}

function proxy(req, res, rawBody) {
  const startedAt = Date.now();
  const pathKey = pathKeyOf(req.url);
  const target = new URL(config.backend + req.url);
  const headers = { ...req.headers };
  delete headers.host;
  delete headers.connection;
  delete headers["content-length"];
  if (rawBody.length) headers["content-length"] = String(rawBody.length);

  const upstream = http.request(
    {
      protocol: target.protocol,
      hostname: target.hostname,
      port: target.port || 80,
      path: target.pathname + target.search,
      method: req.method,
      headers,
      timeout: config.proxyTimeoutMs,
    },
    (up) => {
      const ms = Date.now() - startedAt;
      res.setHeader("X-Gw-Latency-Ms", String(ms));
      res.setHeader("X-Gw-Route", "proxy");
      record("proxy:" + pathKey, up.statusCode || 502, ms);
      res.writeHead(up.statusCode || 502, up.headers);
      up.pipe(res);
    }
  );
  upstream.on("timeout", () => upstream.destroy(new Error("后端超时")));
  upstream.on("error", (err) => {
    console.error("[proxy] " + req.method + " " + req.url + " 失败：" + err.message);
    if (!res.headersSent) {
      res.writeHead(502, { "Content-Type": "application/json; charset=utf-8" });
    }
    res.end(JSON.stringify({ code: 50200, message: "网关无法连接后端：" + err.message }));
  });
  if (rawBody.length) upstream.write(rawBody);
  upstream.end();
}

function send(res, status, obj) {
  const buf = Buffer.from(JSON.stringify(obj), "utf8");
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": buf.length,
    "X-Agent-Engine": "local-llm-gateway",
  });
  res.end(buf);
}

function adminAllowed(req, url) {
  if (config.adminToken) {
    const token = req.headers["x-gw-token"] || url.searchParams.get("token");
    return token === config.adminToken;
  }
  const ip = req.socket.remoteAddress || "";
  return ip === "127.0.0.1" || ip === "::1" || ip === "::ffff:127.0.0.1";
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, "http://localhost");
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Headers", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET,POST,PUT,DELETE,OPTIONS");
  if (req.method === "OPTIONS") {
    res.writeHead(204);
    return res.end();
  }

  if (url.pathname.startsWith("/__gateway/") && !adminAllowed(req, url)) {
    return send(res, 403, {
      code: 40300,
      message: "网关运维接口仅限本机访问；远程访问需携带 GW_ADMIN_TOKEN",
    });
  }

  if (url.pathname === "/__gateway/metrics") {
    return send(res, 200, snapshot());
  }

  if (url.pathname === "/__gateway/dashboard") {
    res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
    return res.end(DASHBOARD_HTML);
  }

  if (url.pathname === "/__gateway/health") {
    const llm = await llmHealth();
    let backend = "ok";
    try {
      const r = await fetch(config.backend + "/healthz", { signal: AbortSignal.timeout(config.healthTimeoutMs) });
      backend = r.ok ? "ok" : "http-" + r.status;
    } catch {
      backend = "unreachable";
    }
    return send(res, 200, {
      gateway: "ok",
      port: config.port,
      backend: config.backend,
      backend_status: backend,
      llm,
      kb_articles: loadArticles().length,
    });
  }

  let rawBody = Buffer.alloc(0);
  if (req.method !== "GET" && req.method !== "HEAD") {
    try {
      rawBody = await readBody(req);
    } catch (err) {
      return send(res, 413, { code: 41300, message: err.message });
    }
  }

  let body = null;
  if (rawBody.length) {
    try {
      body = JSON.parse(rawBody.toString("utf8"));
    } catch {
      body = null;
    }
  }

  if (config.latencyMs > 0 && url.pathname.startsWith("/api/")) {
    await new Promise((r) => setTimeout(r, config.latencyMs));
  }
  if (config.logHeaders) {
    console.log("[hdr] " + req.method + " " + url.pathname +
      " auth=" + (req.headers.authorization ? String(req.headers.authorization).slice(0, 16) + "..." : "-") +
      " ua=" + (req.headers["user-agent"] || "-"));
  }

  const ctx = { headers: req.headers, body, query: Object.fromEntries(url.searchParams) };
  for (const route of ROUTES) {
    if (route.method !== req.method) continue;
    const m = route.re.exec(url.pathname);
    if (!m) continue;
    const started = Date.now();
    try {
      const out = await route.handle(ctx, m);
      const ms = Date.now() - started;
      const { engine, upstream } = metaOf(out.body);
      console.log("[local] " + req.method + " " + url.pathname + " " + out.status + " " + ms + "ms" + (engine ? " engine=" + engine : "") + (upstream ? " upstream=" + upstream : ""));
      if (engine === "fallback-retrieval") noteFallback("llm-unavailable");
      res.setHeader("X-Gw-Latency-Ms", String(ms));
      res.setHeader("X-Gw-Route", "local");
      if (engine) res.setHeader("X-Gw-Engine", engine);
      record("local:" + route.method + " " + url.pathname, out.status, ms, engine, upstream);
      // 与后端统一为 {code,message,data} 信封，App 的 ApiClient 只认这个形状
      const payload = out.body && typeof out.body === "object" && !("code" in out.body) && out.status < 400
        ? { code: 0, message: "ok", data: out.body }
        : out.body;
      return send(res, out.status, payload);
    } catch (err) {
      console.error("[local] " + url.pathname + " 异常：" + (err.stack || err));
      return send(res, 500, { code: 50000, message: "网关内部错误：" + (err.message || err) });
    }
  }

  return proxy(req, res, rawBody);
});

server.listen(config.port, "0.0.0.0", () => {
  console.log("agent-gateway listening on http://0.0.0.0:" + config.port);
  console.log("  backend  : " + config.backend);
  console.log("  ollama   : " + config.ollama + "  model " + config.model);
  console.log("  kb       : " + loadArticles().length + " 条");
  llmWarm().then((r) =>
    console.log(r.ok ? "  warm     : 模型已预热 " + r.ms + "ms（长上下文焐热 " + (r.primeMs ?? "-") + "ms）" : "  warm     : 预热失败 " + r.reason + "（请求将降级为检索摘录）")
  );
});
