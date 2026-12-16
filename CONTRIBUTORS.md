# 项目分工与代码说明（社区智治 · c204）

> 本文件用于说明三部分代码分别由谁完成、各自规模与验收方式，便于评审与后续维护。

## 一、成员与分工

| 成员 | 负责部分 | 代码位置 | 规模 |
|---|---|---|---|
| 邓仕琛 | 后端服务：FastAPI + PostgreSQL 16 + Redis 7 + MinIO，含 RBAC、抄表/账单/租金/巡查/联防/待办/智能体接口与种子数据 | `backend/` | 115 个 .py / 19,025 行，140 条业务路由，40 张表，57 个权限码，10 个 Alembic 迁移 |
| 杨凯 | 电脑端后台管理：Vue 3.5 + Vite 6，登录、账号/角色/字典、账单与租金管理、巡查台账、知识库与隐患词典、审计日志 | `pc-admin/` | 64 个 .vue + 28 个 .js / 20,070 行，37 个页面 |
| 开发者 | 安卓端 App：Kotlin + Jetpack Compose，7 角色 29 页；另含本地智能体旁路网关与全部交付文档 | `android/`、`agent-gateway/`、`docs/`、`tools/` | 82 个 Kotlin 文件 / 18,327 行；网关 1,019 行；文档 19 份（另有 docs/archive 历史 8 份） |

## 二、各部分怎么跑起来

后端（邓仕琛）：见 `docs/部署说明-DEPLOY.md`。要点是 `docker compose up -d` 起 PostgreSQL 16 / Redis 7 / MinIO，`alembic upgrade head` 建表，`python -m app.seed` 造角色与知识库，再 `python -m app.seed.demo_data` 造演示业务数据，最后 `uvicorn app.main:app --host 0.0.0.0 --port 8000`。

电脑端（杨凯）：`cd pc-admin && npm install && npm run dev`；也可直接打开 `dist-single/index.html`（单文件构建，改后端地址即可）。

安卓端（开发者）：`cd android && gradle assembleRelease`，产物 `dist/community-ai-android-0.8.4-release.apk`。安装后登录页「设置 → 真实后端」填后端地址（USB 调试可 `adb reverse tcp:8000 tcp:8000` 后填 `http://127.0.0.1:8000/`）。

智能体网关（开发者，扩展项）：`agent-gateway/scripts/start.ps1 -Backend http://127.0.0.1:8000`，会自动拉起 Ollama、预热 `qwen2.5:7b-instruct` 并监听 8100；安卓端服务器地址改成 `http://127.0.0.1:8100/` 即走本地模型，其余接口原样反代后端。

全链路一键复现见 `docs/运行说明-RUN.md`。

## 三、接口契约的分工边界

- 契约文件：`docs/接口清单.md`（v1.8 第 4 版，2026-12-01 修订，142 个接口操作 = 141 个业务操作 + `/readyz`）。
- 后端实现契约中的全部业务路由；电脑端与安卓端只消费契约，不改后端。
- 安卓侧实际接入 47 条业务接口（编号 1–108 中 52 条标 ✓，追加段 109–141 中 10 条标 ✓），未接入的多为 PC 专用管理接口与文件外链下载。
- 契约变更走 `docs/给后端-*.md` 与 `docs/联调记录-安卓端.md` 记录，验收以真机 + 真实后端为准。

## 四、验收证据索引

| 证据 | 位置 |
|---|---|
| 课程设计报告（含架构、模块、测试、总结） | `docs/课程设计报告-安卓端.docx` |
| 测试用例 131 条与执行结果 | `docs/测试用例-安卓端.md` |
| 智能体评测 / 可观测性 / 权限矩阵 | `docs/智能体评测-可观测性与权限矩阵.md` |
| 评分标准 10 项自查 | `docs/评分标准对照表.md` |
| 联调与排障全过程（40 节） | `docs/联调记录-安卓端.md` |
| 答辩讲稿与分镜 | `docs/答辩PPT-安卓端.pptx`、`docs/答辩PPT大纲.md` |
| 数据库备份 | `dist/db/community.sql` |
| 干净截图（无状态栏/导航栏） | `dist/shots-clean/` |