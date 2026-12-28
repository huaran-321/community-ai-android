# 社区智治 · 安卓端与本地智能体网关

> 河北师范大学软件工程 期末课程设计（24-S5-204 小组，3 人团队）
> **项目性质**：3 人团队课程设计。本仓库是**本人负责部分**的独立归档：**安卓端 App、本地智能体旁路网关、交付文档与工具脚本**。
> 后端（FastAPI + PostgreSQL 16 + Redis 7 + MinIO）与电脑端后台管理（Vue 3）分别由队友邓仕琛、杨凯完成，本仓库未包含其代码；团队分工与验收证据索引见 [CONTRIBUTORS.md](CONTRIBUTORS.md)。

## 项目概览

- **安卓端**：Kotlin + Jetpack Compose 单 App 多角色，登录后按账号角色动态生成工作台，覆盖 **7 类角色、29 个页面**；接入 47 条业务接口（契约 v1.8 第 4 版，共 142 个接口操作），支持「真实后端 / 本地样例」双数据源切换。
- **智能体网关（agent-gateway）**：零第三方依赖的 Node.js 旁路网关，接管「村务咨询 / 隐患建议 / 待办摘要」三条智能体路径，其余请求原样反代后端；可选接入本地 Ollama `qwen2.5:7b-instruct`，模型不可用或超时 8 秒时自动降级为检索式答案，接口形状不变；提供 `/__gateway/health`、`/__gateway/metrics`、`/__gateway/dashboard` 观测面。
- **质量与规模**：Android 侧 82 个 Kotlin 文件 / 18,327 行（另有 7 个测试文件 386 行）；网关 1,019 行；测试用例 131 条（P0 58/58 通过）；本归档的 Android 构建版本为 0.8.4（versionCode 31）。

## 仓内结构

| 目录 | 内容 |
| --- | --- |
| `android/` | 安卓 App：Kotlin + Jetpack Compose，7 角色 29 页 |
| `agent-gateway/` | 本地智能体旁路网关：咨询 / 隐患建议 / 待办摘要 + 其余接口反代 |
| `docs/` | 接口契约、课程设计报告、测试用例、联调记录、智能体评测、运行说明、答辩材料等 |
| `tools/` | 构建与校验脚本：md→docx、md→pptx、打包、Mock 后端、权限矩阵与智能体评测 |
| `CONTRIBUTORS.md` | 团队分工、各部分运行方式与验收证据索引 |

## 环境

| 项 | 版本 |
| --- | --- |
| JDK | 17 |
| Gradle / AGP / Kotlin | 8.11.1 / 8.9.2 / 2.0.21 |
| Compose BOM | 2024.10.01 |
| compileSdk / targetSdk / minSdk | 35 / 35 / 26 |
| Android SDK | 通过 `android/local.properties` 指定（不入库） |

## 构建与运行

### 1. 安卓端

```bash
cd android
./gradlew assembleRelease          # 产物 android/app/build/outputs/apk/release/
./gradlew testReleaseUnitTest      # 单元测试
```

安装后登录页「设置 → 真实后端」填写后端地址，例如 `http://127.0.0.1:8000/`（真机可用 `adb reverse tcp:8000 tcp:8000`）；演示账号与完整步骤见 [docs/运行说明-RUN.md](docs/运行说明-RUN.md) 与 [android/README.md](android/README.md)。

### 2. 智能体网关（可选）

```powershell
agent-gateway/scripts/start.ps1 -Backend http://127.0.0.1:8000
```

网关默认监听 `:8100`，把安卓端服务器地址改为 `http://127.0.0.1:8100/` 即走本地模型；未安装 Ollama 或模型未预热时会自动降级。详见 [agent-gateway/README.md](agent-gateway/README.md)。

## 文档

- [项目信息-社区智治.md](docs/项目信息-社区智治.md) / [项目信息-社区智治.docx](docs/项目信息-社区智治.docx)
- [课程设计报告-安卓端.md](docs/课程设计报告-安卓端.md) / [课程设计报告-安卓端.docx](docs/课程设计报告-安卓端.docx)
- [测试用例-安卓端.md](docs/测试用例-安卓端.md)
- [联调记录-安卓端.md](docs/联调记录-安卓端.md)
- [智能体评测-可观测性与权限矩阵.md](docs/智能体评测-可观测性与权限矩阵.md)
- [接口清单.md](docs/接口清单.md)
- [运行说明-RUN.md](docs/运行说明-RUN.md)
- [评分标准对照表.md](docs/评分标准对照表.md)
- 答辩材料：[答辩PPT-安卓端.pptx](docs/答辩PPT-安卓端.pptx)、[答辩PPT大纲.md](docs/答辩PPT大纲.md)、[现场演示流程稿.md](docs/现场演示流程稿.md)

## 说明

- 本仓库不含 `.env`、签名 keystore、APK 与 Gradle/构建缓存；`android/keystore`、`android/local.properties` 为本地环境配置，需自行准备。
- 部署说明与团队完整仓库由团队统一维护，本归档仅保留本人负责部分及其所需文档。
- 项目内账号口令、演示数据均为课程演示用途的测试数据。

## 团队分工

| 成员 | 负责部分 | 代码位置 |
| --- | --- | --- |
| 开发者（本人） | 安卓端 App；本地智能体旁路网关；交付文档与工具脚本 | `android/`、`agent-gateway/`、`docs/`、`tools/` |
| 邓仕琛 | 后端服务（FastAPI + PostgreSQL 16 + Redis 7 + MinIO） | 团队仓库 `backend/`（未包含于本仓库） |
| 杨凯 | 电脑端后台管理（Vue 3 + Vite 6） | 团队仓库 `pc-admin/`（未包含于本仓库） |

---

## 相关项目

- [知序 ZhiXu · 个人学习助理 Agent](https://github.com/huaran-321/zhixu) — 个人独立完成，LangGraph + RAG + FastAPI + Vue3
- [AI 数字教师 · Helper 核心服务](https://github.com/huaran-321/ai-digital-teacher-helper) — 3 人团队，本人负责 Helper 核心服务
- [车险出单智能体 · 会话与智能体编排](https://github.com/huaran-321/car-insurance-agent) — 3 人团队，本人负责会话与智能体编排
