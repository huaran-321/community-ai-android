import { randomUUID } from "node:crypto";
import { chatJson } from "./llm.mjs";
import { DISCLAIMER, ADVISORY } from "./config.mjs";

// 隐患词表：类型域与 App 端码表一致（FIRE/ELECTRIC/GAS/STRUCTURE/OTHER × LOW/MEDIUM/HIGH/CRITICAL）
const RULES = [
  { term: "灭火器过期", type: "FIRE", level: "HIGH", weight: 0.5 },
  { term: "灭火器压力不足", type: "FIRE", level: "HIGH", weight: 0.5 },
  { term: "灭火器", type: "FIRE", level: "MEDIUM", weight: 0.3 },
  { term: "燃气泄漏", type: "GAS", level: "CRITICAL", weight: 0.6 },
  { term: "燃气", type: "GAS", level: "HIGH", weight: 0.35 },
  { term: "电线裸露", type: "ELECTRIC", level: "HIGH", weight: 0.5 },
  { term: "配电箱破损", type: "ELECTRIC", level: "HIGH", weight: 0.5 },
  { term: "电动车入户充电", type: "FIRE", level: "CRITICAL", weight: 0.6 },
  { term: "电动车", type: "FIRE", level: "HIGH", weight: 0.35 },
  { term: "消防通道被纸箱占用", type: "FIRE", level: "HIGH", weight: 0.5 },
  { term: "消防通道", type: "FIRE", level: "HIGH", weight: 0.4 },
  { term: "安全出口堵塞", type: "FIRE", level: "HIGH", weight: 0.5 },
  { term: "消火栓被遮挡", type: "FIRE", level: "HIGH", weight: 0.45 },
  { term: "楼道堆放杂物", type: "FIRE", level: "MEDIUM", weight: 0.4 },
  { term: "应急灯不亮", type: "ELECTRIC", level: "MEDIUM", weight: 0.4 },
  { term: "墙体开裂", type: "STRUCTURE", level: "HIGH", weight: 0.45 },
  { term: "外墙脱落", type: "STRUCTURE", level: "HIGH", weight: 0.45 },
  { term: "井盖缺失", type: "STRUCTURE", level: "MEDIUM", weight: 0.4 },
  { term: "监控损坏", type: "OTHER", level: "MEDIUM", weight: 0.3 },
];

const TYPES = ["FIRE", "ELECTRIC", "GAS", "STRUCTURE", "OTHER"];
const LEVELS = ["LOW", "MEDIUM", "HIGH", "CRITICAL"];

function ruleHits(text) {
  const hits = [];
  for (const r of RULES) {
    const position = text.indexOf(r.term);
    if (position >= 0) {
      hits.push({ term: r.term, hazard_type: r.type, level_hint: r.level, weight: r.weight, position });
    }
  }
  return hits.sort((a, b) => b.weight - a.weight || a.position - b.position);
}

function pickFromHits(hits) {
  if (!hits.length) return null;
  const type = hits[0].hazard_type;
  const level = hits[0].level_hint;
  const same = hits.filter((h) => h.hazard_type === type);
  const weight = Math.min(0.95, Number((0.55 + same.reduce((s, h) => s + h.weight, 0) * 0.25).toFixed(2)));
  const seenType = new Set([type]);
  const alternatives = [];
  for (const h of hits) {
    if (seenType.has(h.hazard_type)) continue;
    seenType.add(h.hazard_type);
    alternatives.push({
      hazard_type: h.hazard_type,
      hazard_level: h.level_hint,
      reason: "同时命中关键词「" + h.term + "」",
    });
    if (alternatives.length === 2) break;
  }
  return { type, level, weight, alternatives };
}

const SYSTEM = [
  "你是社区安全巡查的隐患归因助手。",
  "给定现场描述，判断隐患类型与等级，输出严格 JSON：",
  '{"hazard_type":"FIRE|ELECTRIC|GAS|STRUCTURE|OTHER","hazard_level":"LOW|MEDIUM|HIGH|CRITICAL","confidence":0.0-1.0,"advice":"一句话处置建议，40字以内"}',
  "类型只能是这五个之一，等级只能是这四个之一，不要输出别的字段。",
].join("");

export async function suggest(req) {
  const description = String(req?.description || "").trim();
  if (!description) return { status: 422, body: { code: 42201, message: "description 不能为空" } };
  if (description.length > 500) return { status: 422, body: { code: 42201, message: "description 不能超过 500 字" } };

  const photoIds = Array.isArray(req?.photo_file_ids) ? req.photo_file_ids.filter((x) => typeof x === "string") : [];
  const dup = [...new Set(photoIds.filter((id, i) => photoIds.indexOf(id) !== i))];
  const hits = ruleHits(description);
  const ruled = pickFromHits(hits);

  let type = ruled?.type ?? null;
  let level = ruled?.level ?? null;
  let confidence = ruled?.weight ?? 0;
  let advice = "";
  let engine = "rule";
  let llmOnly = false;
  let alternatives = ruled?.alternatives ?? [];

  try {
    const { json } = await chatJson(SYSTEM, "现场描述：" + description + (req?.category ? "\n巡查类别：" + req.category : ""), {
      maxTokens: 160,
      timeoutMs: 12000,
    });
    const t = String(json.hazard_type || "").toUpperCase();
    const l = String(json.hazard_level || "").toUpperCase();
    if (TYPES.includes(t) && LEVELS.includes(l)) {
      if (!type) {
        // 规则未命中时模型推断要显式降权，避免把猜测显示成 90% 的结论
        type = t;
        level = l;
        confidence = Math.max(0.35, Math.min(0.6, Number(json.confidence) || 0.5));
        engine = "local-llm";
        llmOnly = true;
      } else if (t !== type) {
        alternatives = [
          { hazard_type: t, hazard_level: l, reason: "模型判断（规则命中为 " + type + "）" },
          ...alternatives,
        ].slice(0, 2);
      }
    }
    if (typeof json.advice === "string" && json.advice.trim()) advice = json.advice.trim().slice(0, 60);
  } catch (err) {
    console.warn("[suggest] llm 不可用，仅规则命中：" + (err.message || err));
  }

  if (!advice) {
    advice = type ? "建议现场取证并通知责任人限期整改。" : "未识别到隐患关键词，请补充现场描述或人工选择类型。";
  }
  if (llmOnly) advice = "规则未命中关键词，以下为模型推断，请人工确认：" + advice;

  return {
    status: 200,
    body: {
      suggestion_id: randomUUID(),
      hazard_type: type,
      hazard_level: level,
      confidence: Number(confidence.toFixed(2)),
      rule_hits: hits.slice(0, 5),
      alternatives,
      photo_check: {
        photo_count: photoIds.length,
        duplicate_file_ids: dup,
        advice: photoIds.length === 0 ? "建议补拍现场照片" : dup.length ? "存在重复照片，建议换角度补拍" : "照片数量充足",
      },
      advice,
      decision: "PENDING",
      final_hazard_type: null,
      final_hazard_level: null,
      advisory: true,
      disclaimer: DISCLAIMER + ADVISORY,
      engine,
    },
  };
}

export function feedback(suggestionId, body) {
  const decision = String(body?.decision || "").toUpperCase();
  if (!["ACCEPTED", "MODIFIED", "REJECTED"].includes(decision)) {
    return { status: 422, body: { code: 42201, message: "decision 只能是 ACCEPTED / MODIFIED / REJECTED" } };
  }
  if (decision === "MODIFIED" && (!body?.final_hazard_type || !body?.final_hazard_level)) {
    return { status: 422, body: { code: 42201, message: "MODIFIED 需要 final_hazard_type 与 final_hazard_level" } };
  }
  return {
    status: 200,
    body: {
      suggestion_id: suggestionId,
      decision,
      final_hazard_type: body?.final_hazard_type || null,
      final_hazard_level: body?.final_hazard_level || null,
      recorded_at: new Date().toISOString(),
    },
  };
}
