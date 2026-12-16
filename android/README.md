# 安卓端 · 社区智治（期末作业 · 移动端）

Kotlin + Jetpack Compose 单 App 多角色：登录后按账号角色动态生成工作台，覆盖 **7 类角色、29 个页面**。
业务数据来自自建后端（FastAPI），支持「真实后端 / 本地样例」双数据源切换；智能体三组（村务咨询、隐患建议、业务待办）走真实接口，可选经本地智能体网关接管。

- 当前版本 **0.8.4（versionCode 31）**，接口契约 **v1.8 第 4 版（142 个接口操作）**，安卓侧接入 47 条业务接口
- 交付 APK：`dist/community-ai-android-0.8.4-release.apk`（12,385,648 字节）
- 设计文档：[课程设计报告](../docs/课程设计报告-安卓端.md)、[测试用例 131 条](../docs/测试用例-安卓端.md)、[联调记录](../docs/联调记录-安卓端.md)

## 环境

| 项 | 版本 |
| --- | --- |
| JDK | 17（本机 `D:\Android\jdk-17.0.5`） |
| Gradle / AGP / Kotlin | 8.11.1 / 8.9.2 / 2.0.21 |
| Compose BOM | 2024.10.01 |
| compileSdk / targetSdk / minSdk | 35 / 35 / 26 |
| Android SDK | `D:\Android\sdk`（`android/local.properties`，不入库） |

## 构建

```bash
cd android
./gradlew assembleRelease          # 产物 app/build/outputs/apk/release/
./gradlew testReleaseUnitTest      # 7 组 38 例单测
```

沙箱或命令行环境若与默认 Gradle 缓存隔离，需把 `GRADLE_USER_HOME` 指到可写目录并加 `--no-daemon`。

## 运行

1. 后端在 `:8000` 起来（见仓库根 README 或 `docs/运行说明-RUN.md`）。
2. 真机 USB：`adb reverse tcp:8000 tcp:8000`；模拟器用默认地址 `http://10.0.2.2:8000/`。
3. 安装：`adb install -r dist/community-ai-android-0.8.4-release.apk`。
4. 登录页「设置 → 真实后端」填地址（真机可填 `http://127.0.0.1:8000/` 配合 adb reverse），保存后登录。
5. 想让智能体走本地模型：把地址改成 `http://127.0.0.1:8100/`（需先起 `agent-gateway`，见其 README）。

演示账号（真实后端，`area A-01 / group G01`）：`collector2`、`record`、`account`、`resident`、`tenant`、`patrol`、`teammate`，口令见根 README 第三节；PC 端另有 `manager` 与 `superadmin`。

## 页面清单（29 页 / 29 条路由）

| 模块 | 页面 | 路由 |
| --- | --- | --- |
| A 统一收款 | A1 我的收款事项 | `collection/items` |
| | A2 收款码出示 | `collection/qr/{itemId}` |
| | A3 收款记录与汇总 | `collection/records` |
| B 水电费 | B1 小组工作台 | `utility/staff` |
| | B2 在线抄表 | `utility/reading` |
| | B3 账单列表 | `utility/bills` |
| | B4 账单明细 | `utility/bill/{id}` |
| | B5 账单确认 | `utility/confirm/{id}` |
| | B6 账单推送 | `utility/push` |
| | B7 我的水电账单 | `utility/mine` |
| | B8 账单详情（居民） | `utility/mine/{id}` |
| | B9 缴费登记 | `utility/pay/{id}` |
| | B10 缴费记录 | `utility/payments` |
| C 公共租金 | C1 待缴租金订单 | `rent/orders` |
| | C2 订单详情 | `rent/order/{id}` |
| | C3 缴费登记 | `rent/pay/{id}` |
| | C4 缴费凭证留档 | `rent/voucher/{id}` |
| D 安全巡查 | D1 巡查类别选择 | `inspection/categories` |
| | D2 新增巡查记录 | `inspection/new/{category}` |
| | D3 我的巡查记录 | `inspection/records?category={category}` |
| | D4 记录详情/编辑 | `inspection/record/{id}` |
| | D5 隐患标注 + 智能建议复核 | `inspection/hazard/{recordId}` |
| E 联防队 | E1 上岗签到 | `patrol/on-duty` |
| | E2 巡查打卡 | `patrol/checkin` |
| | E3 巡查记录上传 | `patrol/new` |
| | E4 下岗签退 | `patrol/off-duty` |
| | E5 我的记录与打卡登记 | `patrol/records` |
| F 智能体 | F1 村务咨询对话 | `agent/chat` |
| | F1-1 溯源条目详情 | `agent/source/{id}` |

## 目录结构

```
app/src/main/java/com/community/gov/
├── MainActivity.kt              单 Activity，Compose 入口
├── navigation/                  AppNavHost（根路由 + 底部导航）、ModuleRoutes
├── app/AppContainer.kt          手工依赖注入；按数据源装配 Fake* 或 Remote* 仓库
├── core/
│   ├── network/                 ApiClient（信封解包、幂等键、40102 单飞刷新、重试）、TokenStore、各模块 Api
│   ├── auth/ session/           登录、角色枚举与切换、会话状态
│   ├── model/  data/            业务模型；仓库接口 + Fake 样例 + remote 实现
│   ├── notify/                  站内提醒轮询（前台 30 秒）
│   └── ui/ theme/ components/   设计 Token 与公共组件
└── feature/
    ├── auth/ home/ profile/     登录、按角色工作台、待办、个人中心
    ├── collection/ utility/     统一收款；水电费员工端 B1–B6 与居民端 B7–B10
    ├── rent/ inspection/        公共租金；安全巡查台账（含隐患智能建议）
    └── patrol/ agent/           联防队；村务咨询与知识库溯源
```

## 关键实现

- **双数据源**：登录页「设置」切换「真实后端 / 本地样例」，重启生效；登录成功即把数据源写为真实后端，避免「会话在线、数据却是样例」的混合态。
- **网络层**（`core/network/ApiClient.kt`）：统一信封解包（`code == 0`）、写请求自动带 `Idempotency-Key`、40101/40102 清令牌并全局回登录页（40301 只提示）、42201 把字段错误拼成中文、502/503/504 指数退避重试。
- **智能体三组**：村务咨询（问答 + 引用溯源 + 有帮助/没帮助反馈）、隐患建议（类型/等级 + 命中词 + 采纳回写）、业务待办（列表、轨迹、领取处理），均走真实接口，字段缺省时不伪造。
- **联调诊断**：`NetStatus` / 断连横幅（可直达连接设置）/ 最近 60 条请求日志（path、状态码、耗时、request_id）。
- **单测**：7 组 38 例（信封解析、金额、角色路由、草稿恢复纯函数、契约版本等）。

## 历史

0.3.0 起逐版推进，0.6.0 按契约重做六模块数据层，0.7.x 接智能体第 3/4 版契约并修现场缺陷，0.8.0 为收尾包（不碰界面，补可测纯函数与角色切换边界保护），0.8.1 修站内提醒的模块名映射，0.8.2 按 2026-12-08 代码审查修掉发布包内明文口令、明文令牌与弱网误清登录态；0.8.3 为答辩演示包（一键登录默认展开、清单人名与后端 `real_name` 对齐、默认地址改 `http://127.0.0.1:8100/` 走本机网关）；0.8.4 补账单的单价与计费周期（详情出「用量 × 单价 = 金额」与单价快照说明，列表行出 × ¥x/单位）。逐版细节见 `docs/课程设计报告-安卓端.md` 第 5 章与 `docs/联调记录-安卓端.md`。
