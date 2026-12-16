import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { config } from "./config.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));
export const KB_PATH = path.join(here, "..", "data", "kb.json");

const STOP = new Set("的了和是在有为与及等请问怎么如何什么可以哪些我们你们他们这个那个社区小区".split(""));

let cache = { mtime: 0, articles: [] };

export function loadArticles() {
  if (!fs.existsSync(KB_PATH)) return [];
  const st = fs.statSync(KB_PATH);
  if (st.mtimeMs === cache.mtime) return cache.articles;
  const raw = JSON.parse(fs.readFileSync(KB_PATH, "utf8"));
  const list = Array.isArray(raw) ? raw : raw.articles || [];
  const articles = list
    .filter((a) => (a.status || "PUBLISHED").toUpperCase() === "PUBLISHED")
    .map((a) => ({
      article_id: a.article_id || a.id,
      article_no: a.article_no || a.no || "",
      title: a.title || "",
      category: a.category || "OTHER",
      content: a.content || a.summary || "",
      updated_at: a.updated_at || "",
    }))
    .filter((a) => a.article_id && a.title);
  cache = { mtime: st.mtimeMs, articles };
  return articles;
}

/** 中文按字 bigram + 英文/数字按词切，去停用字。 */
export function tokenize(text) {
  const t = String(text || "").toLowerCase().replace(/\s+/g, " ");
  const grams = new Set();
  const cjk = t.replace(/[^\u4e00-\u9fa5]/g, "#");
  for (const seg of cjk.split("#")) {
    for (let i = 0; i + 1 < seg.length; i++) {
      const g = seg.slice(i, i + 2);
      if (!STOP.has(g[0]) || !STOP.has(g[1])) grams.add(g);
    }
    if (seg.length === 1 && !STOP.has(seg)) grams.add(seg);
  }
  for (const w of t.match(/[a-z0-9_:\-]{2,}/g) || []) grams.add(w);
  return [...grams];
}

function countOccurrences(haystack, needle) {
  let n = 0;
  let i = haystack.indexOf(needle);
  while (i >= 0 && n < 6) {
    n++;
    i = haystack.indexOf(needle, i + needle.length);
  }
  return n;
}

export function search(question, topK = config.topK) {
  const articles = loadArticles();
  const grams = tokenize(question);
  if (!articles.length || !grams.length) return { hits: [], grams, total: articles.length };

  const scored = articles.map((a) => {
    const title = a.title.toLowerCase();
    const content = a.content.toLowerCase();
    let score = 0;
    const matched = [];
    for (const g of grams) {
      const inTitle = title.includes(g);
      const c = countOccurrences(content, g);
      if (!inTitle && !c) continue;
      const w = (inTitle ? 3 : 0) + Math.min(c, 3) * 1.5;
      score += w;
      matched.push(g);
    }
    score = score / Math.sqrt(Math.max(60, content.length) / 120);
    return { article: a, score: Number(score.toFixed(3)), matched };
  });

  const hits = scored
    .filter((s) => s.score > 0)
    .sort((x, y) => y.score - x.score)
    .slice(0, topK);

  const top = hits[0]?.score || 0;
  return {
    hits: hits.map((h) => ({ ...h, excerpt: excerptOf(h.article.content, h.matched) })),
    grams,
    total: articles.length,
    // 归一化到 0–0.95：只命中一两个 gram 的弱相关不会冒充高置信度
    confidence: top ? Math.min(0.95, Number((0.35 + Math.min(top, 12) / 12 * 0.6).toFixed(2))) : 0,
  };
}

export function excerptOf(content, grams, radius = 70) {
  if (!content) return "";
  let at = -1;
  for (const g of grams) {
    const i = content.indexOf(g);
    if (i >= 0 && (at < 0 || i < at)) at = i;
  }
  if (at < 0) return content.slice(0, radius * 2);
  const start = Math.max(0, at - radius);
  const end = Math.min(content.length, at + radius);
  return (start > 0 ? "…" : "") + content.slice(start, end) + (end < content.length ? "…" : "");
}
