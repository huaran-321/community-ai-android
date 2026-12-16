import { randomUUID } from "node:crypto";
import { chat, ensureWarm, resident } from "./llm.mjs";
import { search } from "./kb.mjs";
import { config, DISCLAIMER, ADVISORY } from "./config.mjs";

const conversations = new Map();
const MAX_TURNS = 3;

const NO_ANSWER_TEXT =
  "暂未在知识库找到明确口径。建议补充关键词，或联系社区工作人员确认；紧急情况请先拨打 110/119/120。";

const INTENT_BY_CATEGORY = {
  FEE: "FEE",
  CHARGE: "FEE",
  UTILITY: "UTILITY",
  POLICY: "POLICY",
  PROCEDURE: "PROCEDURE",
  SERVICE: "PROCEDURE",
  GUIDE: "PROCEDURE",
  OTHER: "OTHER",
};

function intentOf(hits) {
  const c = (hits[0]?.article?.category || "OTHER").toUpperCase();
  return INTENT_BY_CATEGORY[c] || "OTHER";
}

function citationsOf(hits) {
  return hits.map((h) => ({
    article_id: h.article.article_id,
    article_no: h.article.article_no,
    title: h.article.title,
    category: h.article.category,
    excerpt: h.excerpt,
    updated_at: h.article.updated_at,
  }));
}

function relatedOf(hits, question) {
  const top = hits[0]?.article;
  if (!top) return [];
  const same = search(question, 12).hits.filter((h) => h.article.article_id !== top.article_id && h.article.category === top.category);
  const pool = [...same, ...search(top.title, 6).hits];
  const seen = new Set([top.article_id]);
  const out = [];
  for (const h of pool) {
    if (seen.has(h.article.article_id)) continue;
    seen.add(h.article.article_id);
    out.push(h.article.title + "？");
    if (out.length === 3) break;
  }
  return out;
}

function contextBlock(hits) {
  return hits
    .map((h, i) => "[" + (i + 1) + "] 《" + h.article.title + "》（分类 " + h.article.category + "）\n" + h.article.content)
    .join("\n\n");
}

const SYSTEM_PROMPT = [
  "你是社区事务问答助手，服务对象是社区居民和社区工作人员。",
  "只能依据【资料】里的内容回答，不得编造资料之外的政策、金额或流程。",
  "如果【资料】不足以回答这个问题，只输出一行：NO_ANSWER",
  "回答用中文普通话，控制在 120 字以内，直接说结论和办理方式，不要罗列资料编号，不要复述问题。",
].join("");

function historyBlock(turns) {
  if (!turns.length) return "";
  return "【此前对话】\n" + turns.map((t) => "问：" + t.q + "\n答：" + t.a).join("\n") + "\n\n";
}

async function modelResident() {
  const list = await resident();
  const base = config.model.split(":")[0] + ":";
  return list.some((n) => n === config.model || n.startsWith(base));
}

export async function ask(req) {
  const question = String(req?.question || "").trim();
  if (!question) {
    return { status: 422, body: { code: 42201, message: "question 不能为空" } };
  }
  const conversationId = String(req?.conversation_id || "") || randomUUID();
  const conv = conversations.get(conversationId) || { turns: [], at: 0 };
  const { hits, confidence } = search(question);
  const noHit = hits.length === 0;

  let answer = "";
  let noAnswer = noHit;
  let engine = "retrieval";

  if (!noHit) {
    const userPrompt = historyBlock(conv.turns) + "【资料】\n" + contextBlock(hits) + "\n\n【问题】" + question;
    if (!(await modelResident())) {
      // 模型被换出后重装要 50–90 秒，等下去必然撞 8 秒闸门：先把补热丢到后台，这次直接给检索原文
      ensureWarm();
      answer = "本地模型正在装载（首次约 1 分钟），本次先用知识库原文：《" + hits[0].article.title + "》" + hits[0].excerpt;
    } else {
      try {
        const { text } = await chat(SYSTEM_PROMPT, userPrompt, { maxTokens: 200 });
        if (/^NO_ANSWER/i.test(text.trim()) || text.trim() === "NO_ANSWER") {
          noAnswer = true;
          answer = NO_ANSWER_TEXT;
        } else {
          answer = text.trim();
          engine = "local-llm";
        }
      } catch (err) {
        // 19.6 的 engine 枚举只有 retrieval / local-llm / external-llm，降级也写 retrieval
        engine = "retrieval";
        answer = "本地模型暂时不可用，以下为知识库原文摘录：《" + hits[0].article.title + "》" + hits[0].excerpt;
        console.warn("[consult] llm 不可用，降级为检索原文：" + (err.message || err));
      }
    }
  } else {
    answer = NO_ANSWER_TEXT;
  }

  const turns = [...conv.turns, { q: question, a: answer }].slice(-MAX_TURNS);
  conversations.set(conversationId, { turns, at: Date.now() });
  if (conversations.size > 500) {
    const oldest = [...conversations.entries()].sort((a, b) => a[1].at - b[1].at).slice(0, 100);
    for (const [k] of oldest) conversations.delete(k);
  }

  return {
    status: 200,
    body: {
      conversation_id: conversationId,
      message_id: randomUUID(),
      answer,
      intent: intentOf(hits),
      // 与后端 A1 修正后的口径一致：no_answer 时不带引用、不带追问、置信度落到底
      confidence: noAnswer ? 0.2 : confidence,
      citations: noAnswer ? [] : citationsOf(hits),
      related_questions: noAnswer ? [] : relatedOf(hits, question).slice(0, 3),
      no_answer: noAnswer,
      // 契约里 advisory 是布尔提示位、disclaimer 是文本；App 的 DTO 也是 Boolean
      advisory: true,
      disclaimer: DISCLAIMER + ADVISORY,
      engine,
    },
  };
}

export function feedback(messageId, body) {
  return {
    status: 200,
    body: {
      message_id: messageId,
      helpful: body?.helpful === true,
      comment: body?.comment || null,
      recorded_at: new Date().toISOString(),
    },
  };
}
