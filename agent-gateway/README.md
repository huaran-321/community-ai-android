# agent-gateway · 本地智能体旁路网关（扩展实现）

本目录是安卓端课程设计之外的**加分扩展**：在开发机上跑一个本地大模型服务，让 App 里
「村务咨询 / 隐患建议 / 待办摘要」三处由**真正的小模型生成**，而不是后端当前的检索式模板句。

## 1. 定位与边界

- **不替换后端。** 除下面列出的智能体路径外，所有请求原样反代到真实后端
  （默认 http://10.19.233.195:8000，可用 BACKEND 覆盖），业务功能、权限、数据都不经过本网关处理。
- **不改 App 代码。** 只需在登录页「设置 → 服务器地址」里把地址指向本机网关，
  例如 http://10.19.233.34:8100/ 或（USB 调试）http://127.0.0.1:8100/ 配合 adb reverse。
- **契约只增不改。** 响应字段与接口清单第 4 版（v1.8）§15–§19 完全一致，
  额外字段（如 todos/summary 的 brief）向后兼容，旧客户端忽略即可。
  详见 §4「与 v1.8 契约的关系」。

## 2. 架构

```
手机 App ──HTTP──▶ gateway :8100
                    ├─ POST /api/v1/agent/consult/ask          → 本地检索 + Qwen2.5 生成
                    ├─ POST /api/v1/agent/consult/messages/{id}/feedback → 记录反馈
                    ├─ POST /api/v1/agent/patrol/suggest       → 隐患词典命中 + 模型建议
                    ├─ POST /api/v1/agent/patrol/suggestions/{id}/feedback → 记录决策
                    ├─ GET  /api/v1/agent/todos/summary        → 后端透传 + 模型一句话摘要
                    └─ 其它任意路径 ─────────────────────────▶ 反代真实后端
```

推理引擎：Ollama（默认 127.0.0.1:11434），模型 qwen2.5:7b-instruct（Q4_K_M，约 4.7GB）。
检索：本地 `data/kb.json`（知识库条目，字段与 `/api/v1/agent/kb/articles` 对齐），
中文 2-gram + 标题加权打分，取 top3 作为上下文与引用来源。

## 3. 启动

```bash
# 1) 推理引擎（安装一次后常驻）
ollama serve
ollama pull qwen2.5:7b-instruct

# 2) 网关
node agent-gateway/src/gateway.mjs
#   BACKEND=http://10.19.233.195:8000 PORT=8100 MODEL=qwen2.5:7b-instruct node src/gateway.mjs

# 3) 手机连不上时（USB 调试兜底，绕开防火墙与网段问题）
adb reverse tcp:8100 tcp:8100
# 之后 App 地址填 http://127.0.0.1:8100/
```

一键启动脚本（Windows，已在 PowerShell 5.1 实测）：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start.ps1                      # 默认 :8100 -> 默认后端
powershell -ExecutionPolicy Bypass -File scripts\start.ps1 -Port 8100 -Backend http://10.19.233.195:8000
```

脚本做四件事，都是为了不在现场踩坑：① 把 `USERPROFILE`/`OLLAMA_MODELS` 钉到仓库内
`runtime\`（默认家目录不可写）；② 若 Ollama 没起就后台拉起，并轮询 `/api/tags` 最多 40 秒；
③ 用一次 1 token 的 `/api/generate` **预热**模型——装载权重约 20–40 秒，不预热则首个咨询
会撞上 App 的 30 秒读超时（2026-12-08 实测：预热 3.9 秒，首个提问 1.1 秒返回）；
④ 打印 `adb reverse` 与手机侧地址。脚本必须存为 **UTF-8 with BOM**，否则 PowerShell 5.1
按 GBK 解码中文注释会报 `意外的标记 '}'`（本轮已踩过）。

### 3.1 本机实际部署方式（便携包，不写用户目录）

本机没有全局 Ollama，用的是解压版：`runtime/ollama/ollama.exe`（来自
`ollama-windows-amd64.zip`，1,718,318,809 字节；官方 `OllamaSetup.exe` 本机静默安装三次
均 exit=1 且不建目录，故弃用）。Ollama 默认要在 `%USERPROFILE%\.ollama` 建私钥与模型目录，
本机该目录创建被拒（`mkdir C:\Users\21146\.ollama: Access is denied`），所以把家目录与
模型目录都指到工作区：

```bash
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'
USERPROFILE='D:\AAA1\4\agent-gateway\runtime\home' OLLAMA_MODELS='D:\AAA1\4\agent-gateway\runtime\models'   ./runtime/ollama/ollama.exe serve          # 0.40.19，监听 127.0.0.1:11434

USERPROFILE=... OLLAMA_MODELS=... ./runtime/ollama/ollama.exe pull qwen2.5:7b-instruct
# → blob 4,683,073,952 字节；/api/tags: 7.6B / Q4_K_M / context 32768
```

### 3.2 实测性能（RTX 4070 Laptop 8GB / i9-13900H / 31.6GB）

| 场景 | 耗时 | 说明 |
| --- | --- | --- |
| 直连 Ollama（**默认 num_ctx 32768**） | 71,676 ms | load 32,085 ms、4.8 tok/s，KV cache 撑爆 8GB 显存 → 退回 CPU |
| 直连 Ollama（**num_ctx 4096**） | 5,610 ms | load 5 ms、46.4 tok/s、/api/ps size_vram=4.76 GB 全在显存 |
| 网关 consult「物业费怎么收」（真实 35 条知识库） | 1,219 ms | engine=local-llm，conf 0.68，cites KB-FEE-002 等 |
| 网关 consult「账号怎么开」 | 763 ms | conf 0.95，cites KB-ACCOUNT-001/002/003 |
| 网关 consult 无命中「火星殖民政策怎么申请」 | 2 ms | 不调模型，engine=retrieval，no_answer=true |
| 真机（App 0.8.0 经 adb reverse）村务咨询 | 1,463–1,673 ms | 页面显示置信度 93%、3 条带时间引用、2 条追问 |
| 反代（GET/POST 透传） | < 10 ms | Authorization、query、body、Content-Type 实测原样到达后端 |

**num_ctx 是关键参数。** 默认 32k 上下文在 8 GB 显存上装不下 KV cache，整个模型会退回 CPU（4.8 tok/s），
任何 25 秒超时的请求都必然降级。`src/config.mjs` 默认 `numCtx=4096`（`LLM_NUM_CTX` 可覆盖）、
`keepAlive=30m`；`src/gateway.mjs` 启动时异步 `warm()` 预热（冷装载 33 秒挪到启动阶段，预热命中 525–554 ms），
首个真实请求不再撞超时。

### 3.2.1 知识库来自真实后端

`scripts/export-kb.mjs` 从后端 `/api/v1/agent/kb/articles` 导出并覆盖 `data/kb.json`：

```bash
node scripts/export-kb.mjs --replace        # BACKEND 默认 http://10.19.233.195:8000
```

对齐了三个坑：`size` 上限 100（传 200 报 422「每页条数必须是 <= 100」）、
主键字段是 `id` 而本地 schema 用 `article_id`（脚本做映射）、只导出 `status=PUBLISHED`。
当前导出结果：35 条、正文合计 4,316 字（PROCESS 22 / POLICY 6 / FEE 5 / NOTICE 2）。

## 3.3 离线演示模式（后端不可达时的兜底）

真实后端不开机时，可以「Mock 业务 + 网关智能体 + 本地模型」组成一条完整链路：

```bash
node tools/mock-server/server.mjs 8000                     # v1.8 契约内存态实现（含 auth/login）
PORT=8101 BACKEND=http://127.0.0.1:8000 node src/gateway.mjs
# App 设置里填 http://<PC内网IP>:8101/
```

实测：`resident01 / Resident@123` 登录拿到 token，`GET /api/v1/utility/bills` 经网关反代返回
Mock 账单；`POST /api/v1/agent/consult/ask`「停车费多少钱一个月」→ engine=local-llm、
conf 0.83、cites KB-005/KB-001、answer「停车费每月150元。」。
注意：Mock 未实现 `/agent/todos/*`，此时待办摘要返回全 0 且 `upstream=http-404`，属预期。
一键脚本：`scripts/start-offline.ps1`。

### 3.4 模型常驻与冷启动

start.ps1 会设置 `OLLAMA_KEEP_ALIVE=8h` 并带 `keep_alive=8h` 预热，模型装载后常驻显存（实测：本机首次装载 4.7 GB 约 90 秒，装载后单次咨询 0.2–1.6 秒）。若手工启动 ollama serve，请一并带上该环境变量，否则默认 5 分钟后换出，下一次咨询要重新等装载。

### 3.5 联调开关（默认关闭）

| 环境变量 | 作用 | 用途 |
| --- | --- | --- |
| `GW_LATENCY_MS` | 给所有 `/api/*` 请求加固定延迟 | 模拟弱网，验证加载态与超时（如 3000 = 3 秒） |
| `GW_LOG_HEADERS` | 逐请求打印方法、路径、鉴权头前缀与 UA | 核对 App 的请求头与 BASE_URL 范围 |
| `GW_ADMIN_TOKEN` | 给 `/__gateway/*` 运维端点加口令 | 需要从别的机器看看板时设置；不设则只允许本机回环访问 |

三者只在联调或排障时用环境变量打开，不影响契约，也不参与答辩演示路径。运维端点的默认策略是「只允许 `127.0.0.1` / `::1`」；设了 `GW_ADMIN_TOKEN` 后要求 `?token=…` 或 `X-Gw-Token`，看板会自动带上地址栏里的同一个 token。

另外两个常开参数（可覆盖，默认值已符合接口清单 19.6）：`LLM_TIMEOUT_MS` 默认 8000（19.6 要求 8 秒内返回，超时或报错降级为知识库原文摘录并置 `engine=retrieval`）；`PORT` 默认 8100。19.6 的 engine 只有 retrieval / local-llm / external-llm 三值，降级不另设 `fallback-retrieval`。
## 4. 与 v1.8 契约的关系

接口清单 §19 原文（第 2421 行）：「答复只来自已发布知识库条目，**不调用外部大模型，
不自由生成**」。本网关是**可选实现**：同一套 DTO、同一套权限码、同一套错误码，
只把 answer 的生成方式从「模板句」换成「本地模型 + 检索约束」。

v1.9 草案要写清三件事：
1. `consult/ask` 增加可选能力声明（如响应头 `X-Agent-Engine: local-llm`），字段不变；
2. `todos/summary` 允许附加 `brief`（模型摘要，纯展示）；
3. 生成失败或超时时，网关按契约返回检索式答案（降级而非报错）。

**与 App DTO 对齐的三条硬约束（联调时踩过）。** ①响应必须包 `{code,message,data}` 信封，
否则 App 报「响应缺少 data」；②`advisory` 是布尔位、提示语放 `disclaimer`，传字符串会让
kotlinx 反序列化失败并显示「服务返回的数据格式与约定不一致」；③`suggest` 的 `decision`
不能为 `null`（DTO 非空，未决时给 `PENDING`）。

**模型推断要降权。** 规则未命中时若直接采信模型，"leaktest" 会被判成 GAS/MEDIUM 且置信度 0.8，
看起来像结论。实现里这类结果 confidence 上限 0.6，并在 advice 前加
「规则未命中关键词，以下为模型推断，请人工确认：」。

## 5. 目录

```
agent-gateway/
  src/config.mjs     配置（端口、后端、模型、超时）
  src/llm.mjs        Ollama 调用封装（超时、重试、JSON 输出解析）
  src/kb.mjs         知识库加载与中文检索
  src/consult.mjs    村务咨询
  src/suggest.mjs    隐患建议
  src/todos.mjs      待办摘要
  src/gateway.mjs    HTTP 服务：路由分发 + 反代
  data/kb.json       知识库条目（由后端 kb 导出，或本地自建）
  data/runtime.jsonl 运行日志（反馈、建议决策）
  scripts/start.ps1  一键启动（起 ollama + 预热 + 网关）
  scripts/selftest.mjs 冒烟自测（后端与模型都不需要）
  scripts/bench.mjs  性能取样
  scripts/export-kb.mjs 从真实后端导出知识库
```

运行时与模型文件不入库（见 .gitignore）：`runtime/` 下是 Ollama 安装包与解包目录。

## 6. 自测

    npm --prefix agent-gateway test      # 等价 node agent-gateway/scripts/selftest.mjs
    npm --prefix agent-gateway test 8765 # 指定端口，避免和正在跑的 8100 撞

自测会在指定端口另起一个网关实例，把 `BACKEND` 指到一个空端口，然后断言 13 项：健康检查（含 `backend_status=unreachable`）、咨询 200 且带 `engine`、隐患建议 200 且保留 `rule_hits`、待办汇总降级为 `upstream=unreachable`、空问题返回 42201、未知路径反代返回 502、运维端点可读。**它证明的是「后端和模型都不在时网关仍按契约降级、不 5xx」**——答辩当天后端主机不开机，靠的就是这条路径。


