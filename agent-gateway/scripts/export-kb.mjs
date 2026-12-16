#!/usr/bin/env node
// 从真实后端导出知识库条目到 data/kb.export.json（需 agent:kb:manage，superadmin device=pc 可）
// 用法：node scripts/export-kb.mjs [--replace]
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.join(here, "..");
const BACKEND = (process.env.BACKEND || "http://10.19.233.195:8000").replace(/\/$/, "");
const USER = process.env.KB_USER || "superadmin";
const PASS = process.env.KB_PASS || "Admin@12345";

const login = await fetch(BACKEND + "/api/v1/auth/login", {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ username: USER, password: PASS, device: "pc" }),
});
const lj = await login.json();
const token = lj?.data?.access_token || lj?.data?.token;
if (!token) {
  console.error("登录失败：", login.status, JSON.stringify(lj).slice(0, 300));
  process.exit(1);
}

// 后端 size 上限 100（传 200 会 422「每页条数必须是 <= 100」），已发布条目才是答复来源
const res = await fetch(BACKEND + "/api/v1/agent/kb/articles?page=1&size=100&status=PUBLISHED", {
  headers: { Authorization: "Bearer " + token },
});
const body = await res.json();
const items = body?.data?.items || body?.data || [];
if (!Array.isArray(items) || !items.length) {
  console.error("没有取到条目：", res.status, JSON.stringify(body).slice(0, 300));
  process.exit(1);
}

const articles = items.map((a) => ({
  article_id: a.article_id || a.id,
  article_no: a.article_no || a.no || "",
  title: a.title,
  category: a.category || "OTHER",
  content: a.content || a.summary || "",
  status: a.status || "PUBLISHED",
  updated_at: a.updated_at || a.updatedAt || "",
}));

const out = { version: "v1.9-export", source: "后端 /api/v1/agent/kb/articles 导出 " + new Date().toISOString(), articles };
const target = path.join(root, "data", "kb.export.json");
fs.writeFileSync(target, JSON.stringify(out, null, 2), "utf8");
console.log("已导出 " + articles.length + " 条 → " + target);

if (process.argv.includes("--replace")) {
  const kbPath = path.join(root, "data", "kb.json");
  fs.copyFileSync(target, kbPath);
  console.log("已覆盖 data/kb.json");
}
