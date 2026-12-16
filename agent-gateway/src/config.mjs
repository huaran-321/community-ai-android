export const config = {
  port: Number(process.env.PORT || 8100),
  backend: (process.env.BACKEND || "http://10.19.233.195:8000").replace(/\/$/, ""),
  ollama: (process.env.OLLAMA || "http://127.0.0.1:11434").replace(/\/$/, ""),
  model: process.env.MODEL || "qwen2.5:7b-instruct",
  // 接口清单 19.6：生成式答复须在 8 秒内返回，超时必须降级为检索摘录
  llmTimeoutMs: Number(process.env.LLM_TIMEOUT_MS || 8000),
  maxTokens: Number(process.env.LLM_MAX_TOKENS || 320),
  // 7B 模型在 8GB 显存上必须收窄上下文，否则 KV cache 溢出、整模型退回 CPU（4.8 tok/s → 46.4 tok/s 的差别）
  numCtx: Number(process.env.LLM_NUM_CTX || 4096),
  keepAlive: process.env.LLM_KEEP_ALIVE || "30m",
  temperature: Number(process.env.LLM_TEMPERATURE || 0.2),
  topK: Number(process.env.KB_TOPK || 3),
  bodyLimitBytes: 32 * 1024 * 1024,
  // 反代与探活超时：后端离线时不能把手机端请求挂死，也不能让 /__gateway/health 慢到被浏览器判超时
  proxyTimeoutMs: Number(process.env.GW_PROXY_TIMEOUT_MS || 30000),
  healthTimeoutMs: Number(process.env.GW_HEALTH_TIMEOUT_MS || 4000),
  modelProbeTimeoutMs: Number(process.env.GW_MODEL_PROBE_TIMEOUT_MS || 3000),
  warmTimeoutMs: Number(process.env.GW_WARM_TIMEOUT_MS || 180000),
  // 联调开关：给 /api/* 加固定延迟（模拟弱网），以及按请求打印鉴权头与 UA（验证 BASE_URL/请求头）
  latencyMs: Number(process.env.GW_LATENCY_MS || 0),
  logHeaders: process.env.GW_LOG_HEADERS === "1",
  // 运维端点（/__gateway/*）默认只允许本机回环访问；设了 GW_ADMIN_TOKEN 则要求 ?token= 或 X-Gw-Token
  adminToken: process.env.GW_ADMIN_TOKEN || "",
};

export const DISCLAIMER = "本答复由本地部署的小模型依据知识库条目生成，仅供参考；以社区正式口径为准。";
export const ADVISORY = "如涉及收费、审批或争议处理，请联系社区工作人员确认。";
