# 智能体评测 / 权限矩阵脚本

两份只读脚本，用于生成交付文档里的量化证据，不参与 App 运行。

## 1. `perm.mjs` —— 权限矩阵

读后端的 `/openapi.json`，挑出所有不带路径参数、无请求体的 GET 接口，用 9 个演示账号各请求一次，统计 200 / 403 / 422 数量。

```bash
node tools/agent-eval/perm.mjs            # 默认打 http://127.0.0.1:8000
```

输出：`tools/agent-eval/perm-matrix.tsv`（接口 × 账号 的明细，可直接贴进表格）。

## 2. `eval-agent.mjs` —— 咨询与隐患建议评测

从 `agent-gateway/data/kb.json` 的 PUBLISHED 条目分层抽样问题，逐条调用 `/api/v1/agent/consult/ask`，统计 Top-1 / Top-3 命中、延迟分位数、域外问题拒答；再跑 15 条隐患描述核对类型与等级。

```bash
node tools/agent-eval/eval-agent.mjs      # 需要网关在 8100、后端在 8000
```

输出：`tools/agent-eval/eval-report.json`。

> 两个脚本都只读数据，不改库；账号口令取自本地演示环境（见 `docs/运行说明-RUN.md` 第 4 节）。
