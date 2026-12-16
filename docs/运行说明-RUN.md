# 运行说明（RUN）

> 面向课程评审与同学：在一台 **Windows 机器上从零跑通**「社区智治」全链路——后端（FastAPI + PostgreSQL + Redis）→ 电脑端（Vue 3）→ 安卓端（Compose）→ 本地智能体网关（Ollama）。命令逐条可复制，末尾有验证清单与踩坑记录。
> 若只关心"演示机上现在怎么把服务拉起来"，看同目录的《部署说明-DEPLOY.md》。

## 1. 环境要求

| 项 | 要求 | 本机实测 |
| --- | --- | --- |
| 操作系统 | Windows 10/11 x64 | Windows 11 |
| Docker | Docker Desktop（WSL2 后端） | 已安装 |
| Python | 3.12 | 3.12.4 |
| Node.js | 24 | v24.21.0 |
| JDK | 17（仅重打包安卓端） | `D:\Android\jdk-17.0.5` |
| Android SDK | platform-tools（adb） | `D:\Android\sdk` |
| 磁盘 | 预留 8 GB（模型 4.68 GB + 镜像） | — |

联网说明：首次安装 Python/npm 依赖需要网络；数据库镜像、Ollama 模型若已随包提供，则**无需联网**。

## 2. 全链路总览

```
浏览器(5173 或 file://)  ─┐
                          ├→ FastAPI :8000 ─→ PostgreSQL :15432 / Redis :16379
手机 App / 模拟器  ───────┘
手机 App ─→ agent-gateway :8100 ─→ Ollama(本地 qwen2.5:7b-instruct) + 反代回 8000
```

顺序固定：**先库，再后端，再客户端，最后网关**。任何一步不通，先跑该步骤的验证命令。

## 3. 第一步：后端

### 3.1 装 Python 依赖

```bash
cd "D:/AAA1/4/backend"
python -m pip install -r requirements.txt
```

关键依赖：`fastapi`、`sqlalchemy`、`psycopg[binary]`、`redis`、`passlib[argon2]`、`minio`、`structlog`、`apscheduler`。想隔离环境可先 `python -m venv .venv` 再激活，非必需。

### 3.2 准备配置

```bash
cp .env.example .env
```

然后把 `.env` 里的 `DATABASE_URL` / `REDIS_URL` 改成第 3.3 节的端口；也可以不改文件，直接用环境变量覆盖（环境变量优先级更高）：

```bash
export DATABASE_URL='postgresql+psycopg://postgres:postgres@127.0.0.1:15432/community'
export REDIS_URL='redis://127.0.0.1:16379/0'
```

> `.env` 不入库、不入包。交付包里只有 `.env.example`，本文出现的口令全部是本机演示值。

### 3.3 起数据库与缓存（Docker）

```bash
docker run -d --name community-pg -p 127.0.0.1:15432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=community -e TZ=Asia/Shanghai postgres:16-alpine
docker run -d --name community-redis -p 127.0.0.1:16379:6379 redis:6-alpine
```

之后每次开机只需 `docker start community-pg community-redis`。之所以不映射 5432/6379：本机 5432 已被另一个 PostgreSQL 18 服务占用，避免和系统服务抢端口。

### 3.4 迁移建表与种子数据

```bash
python -m alembic upgrade head
python -m app.seed
python -m app.seed.demo_data
```

- `app.seed`：角色 10 条、数据字典、隐患词典 83 条、知识库 35 篇、超级管理员账号。
- `app.seed.demo_data`：表计 16、租金计划 12、巡查记录 10、点位 10 等演示业务数据。

### 3.5 启动服务

```bash
python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
```

### 3.6 立刻验证

```bash
curl -s http://127.0.0.1:8000/readyz
```

期望 `{"code":0,..."data":{"status":"ready","database":"ok","redis":"ok"}...}`。接口总览：浏览器打开 `http://127.0.0.1:8000/docs`。

## 4. 第二步：演示账号与待办数据

种子只建超管。其余演示账号用超管令牌批量创建（area `A-01` / group `G01`）：

```bash
TOKEN=$(curl -s -X POST http://127.0.0.1:8000/api/v1/auth/login -H "Content-Type: application/json" -d '{"username":"superadmin","password":"Admin@12345","device":"pc"}' | python -c "import sys,json;print(json.load(sys.stdin)['data']['access_token'])")

create() {
  curl -s -X POST http://127.0.0.1:8000/api/v1/admin/users \
    -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
    -H "Idempotency-Key: mk-$1-$(date +%s)" \
    -d "{\"username\":\"$1\",\"real_name\":\"$2\",\"initial_password\":\"$3\",\"role_codes\":[\"$4\"],\"area_ids\":[\"A-01\"],\"group_ids\":[\"G01\"],\"status\":\"ACTIVE\"}"
  echo
}
create collector2 "李红"   "Collector2@12345" COLLECTOR
create record     "唐敏"   "Record@12345"     METER_READER
create account    "翠花"   "Account@12345"    GROUP_ACCOUNTANT
create resident   "张伟"   "Resident@12345"   RESIDENT
create tenant     "王芳"   "Tenant@12345"     TENANT
create patrol     "灭建国" "Patrol@12345"     PATROL
create teammate   "张小海" "Teammate@2026"    TEAM_MEMBER
create manager    "赵强"   "Manager@12345"    ADMIN
create kuaiji     "李素芬" "Kuaiji@12345"     ACCOUNTANT
```

电脑端登录页「身份三选一」各有一个可登的账号：超管 `superadmin`、管理员 `manager`、会计 `kuaiji`；页面上的「演示账号 superadmin / manager / kuaiji」点一下就连账号、口令、身份一起填好。缺 `kuaiji` 时会计这一档没有账号可登，点它必然报「账号或密码错误」。`account` 是安卓端的小组会计（GROUP_ACCOUNTANT），用 `device=pc` 登录会被后端按 40301 拒绝，不能拿来顶 PC 会计。

待办不是自动生成的，需要触发一次扫描（管理员令牌）：

```bash
MT=$(curl -s -X POST http://127.0.0.1:8000/api/v1/auth/login -H "Content-Type: application/json" -d '{"username":"manager","password":"Manager@12345","device":"pc"}' | python -c "import sys,json;print(json.load(sys.stdin)['data']['access_token'])")
curl -s -X POST http://127.0.0.1:8000/api/v1/agent/todos/scan -H "Authorization: Bearer $MT"
```

返回 `created/updated/closed/expired/scanned_at`；重复执行同名账号创建会返回 `40901 登录账号已存在`，属正常。待办角标、App 首页待办卡都依赖这次扫描的结果。

## 5. 第三步：电脑端

```bash
cd "D:/AAA1/4/pc-admin"
npm install
npm run dev
```

打开 `http://127.0.0.1:5173`。dev 模式默认走真实后端通道（`http`）。

指向本机后端有两种方式：

1. 改 `vite.config.js` 里 proxy 的 target（`/api` 与 `/healthz` 两处）为 `http://127.0.0.1:8000`，重启 dev。
2. 不改源码，在页面控制台执行：

```js
__govApiMode('http')                    // 走真实后端；('mock') 回到本地模拟数据
__govApiBase('http://127.0.0.1:8000')   // 改后端地址，写入 localStorage
```

构建产物：

```bash
npm run build         # → dist/
npm run build:single  # → dist-single/index.html（单文件内联，可双击打开）
```

单文件默认走 `mock`（现场无后端也能演示），需要连后端时在控制台执行上面两行。

## 6. 第四步：安卓端

安装现成的 release 包（Windows 下 `adb` 要用反斜杠绝对路径，建议套一层 `cmd /c`）：

```bash
cmd /c "adb install -r D:\AAA1\4\dist\community-ai-android-0.8.4-release.apk"
```

版本信息：`versionName 0.8.4` / `versionCode 31` / `applicationId com.community.gov` / `minSdk 26`。

打开 App → 登录页右上角「设置」→ 选「真实后端」，按运行环境填地址：

| 运行环境 | 地址 | 说明 |
| --- | --- | --- |
| 真机 + 同一 Wi-Fi/热点（推荐） | `http://<电脑IP>:8100/` | 示例 `http://10.19.233.34:8100/`；不需要数据线，除智能体外的请求由网关反代回 8000 |
| 真机 + 同一 Wi-Fi（网关没起） | `http://<电脑IP>:8000/` | 直连后端，智能体相关功能不可用 |
| 模拟器（AVD） | `http://10.0.2.2:8000/` | 模拟器里 10.0.2.2 = 宿主机 |
| 真机 + USB + 网关 | `adb reverse tcp:8000` + `tcp:8100` 后填 `http://127.0.0.1:8100/` | 没有可用 Wi-Fi 时兜底；拔插数据线或 adb 重启会清空反代 |

查本机当前局域网地址：跑 `tools\run\lan-ip.bat`（或 `ipconfig` 里的 IPv4），换网络后重新填写。手机开热点、电脑连热点时，手机要填**电脑在热点网段的地址**（通常 `192.168.43.x`），不是 `192.168.43.1`。局域网访问需要 Windows 防火墙放行 8000 / 8100；`/__gateway/*` 运维端点只允许回环，手机浏览器打开会 403，属设计如此。

改了代码才需要重新打包：

```bash
cd D:\AAA1\4\android
set JAVA_HOME=D:\Android\jdk-17.0.5
set GRADLE_USER_HOME=D:\AAA1\4\.gradle-home
gradlew.bat assembleRelease
```

产物在 `android/app/build/outputs/apk/release/app-release.apk`。签名配置读 `android/keystore/keystore.properties`，缺文件会得到未签名包。

## 7. 第五步：本地智能体网关（可选）

后端本身不含大模型。AI 咨询、隐患建议、待办摘要由 `agent-gateway` 以旁路方式接管：它只处理 5 个路径，其余全部反代回后端。

一键启动：

```powershell
cd D:\AAA1\4\agent-gateway
powershell -ExecutionPolicy Bypass -File scripts\start.ps1 -Backend http://127.0.0.1:8000 -Port 8100
```

脚本会拉起 Ollama、预热 `qwen2.5:7b-instruct`，并打印手机侧要执行的 `adb reverse` 命令。

> Windows 上想「每个服务一个可见窗口」地演示（后端 / Ollama / 网关 / 电脑端各开一个黑窗，日志实时滚）：双击仓库里的 `tools/run/backend.bat`、`tools/run/ollama.bat`、`tools/run/gateway.bat`、`tools/run/pc-admin.bat` 即可，顺序照此。每个 bat 都用 `set "VAR=..."` 的引号写法，避免 cmd 把行尾空格带进 URL。

> 时间预算：本机首次装载 4.7 GB 模型约 **90 秒**（之后常驻显存，脚本设了 `OLLAMA_KEEP_ALIVE=8h`，预热请求也带 `keep_alive=8h`）。答辩前 5 分钟启动即可；若中途重启 Ollama，第一次咨询会先等装载，容易撞上 App 的 30 秒读超时。

脚本出问题时改手工两条命令——终端 A：

```bash
cd "D:/AAA1/4/agent-gateway"
USERPROFILE='D:\AAA1\4\agent-gateway\runtime\home' OLLAMA_MODELS='D:\AAA1\4\agent-gateway\runtime\models' OLLAMA_KEEP_ALIVE=8h ./runtime/ollama/ollama.exe serve
```

终端 B：

```bash
cd "D:/AAA1/4/agent-gateway"
BACKEND=http://127.0.0.1:8000 node src/gateway.mjs
```

附带的三个入口：

| 用途 | 地址 |
| --- | --- |
| 健康检查 | `http://127.0.0.1:8100/__gateway/health` |
| 指标 | `http://127.0.0.1:8100/__gateway/metrics` |
| 调试看板 | `http://127.0.0.1:8100/__gateway/dashboard` |

## 8. 验证清单

| # | 命令 | 期望 |
| --- | --- | --- |
| 1 | `docker ps --format "{{.Names}} {{.Ports}}"` | 有 `community-pg 127.0.0.1:15432->5432/tcp`、`community-redis 127.0.0.1:16379->6379/tcp` |
| 2 | `docker exec community-pg psql -U postgres -d community -tAc "select version_num from alembic_version;"` | `0011_unique_constraints` |
| 3 | `curl -s http://127.0.0.1:8000/healthz` | `"code":0`，`"status":"ok"` |
| 4 | `curl -s http://127.0.0.1:8000/readyz` | `"database":"ok"` 且 `"redis":"ok"` |
| 5 | `curl -s -o /dev/null -w "%{http_code}" http://127.0.0.1:8000/docs` | `200` |
| 6 | 用 `manager/Manager@12345` 调 `POST /api/v1/auth/login` | `"code":0`，`data.access_token` 以 `eyJ` 开头 |
| 7 | `curl -s -X POST http://127.0.0.1:8000/api/v1/agent/todos/scan -H "Authorization: Bearer $MT"` | `"code":0`，含 `created/updated/closed/expired/scanned_at` |
| 8 | 浏览器 `http://127.0.0.1:5173` | 登录页可打开，连接状态正常 |
| 9 | 手机浏览器 `http://10.19.233.34:8000/healthz` | 与第 3 条相同（证明局域网可达） |
| 10 | App 内登录 `patrol/Patrol@12345` | 进入巡查员工作台 |
| 11 | `curl -s http://127.0.0.1:8100/__gateway/health` | `"gateway":"ok"`、`"backend_status":"ok"`、`"llm":{"loaded":true,...}` |

第 11 条本机实测完整输出：

```json
{"gateway":"ok","port":8100,"backend":"http://127.0.0.1:8000","backend_status":"ok","llm":{"ok":true,"model":"qwen2.5:7b-instruct","loaded":true,"models":["qwen2.5:7b-instruct"]},"kb_articles":35}
```

### 8.1 演示时问什么

照读问句见 [演示问句清单](演示问句清单.md)：电脑端助手分台账 / 村务咨询 / 隐患建议 / 待办四组，安卓端村务咨询 8 句、隐患词典 20 条词条，每句都标了实测回答与置信度。
另附一份「不要照读」的清单——那些会被判为信息不足（反问业务域、或「知识库里没有这条的可靠答案」），属于设计如此，可以当场当「智能体不编造」的证据讲。

### 8.2 改动后跑这六条（回归全量）

| # | 命令（在仓库根执行） | 期望 | 耗时 |
| --- | --- | --- | --- |
| 1 | `cd backend && "D:/python/python.exe" -m pytest -o addopts="" -q` | `98 passed` | 约 3 分钟 |
| 2 | `cd backend && ruff check .` | `All checks passed!` | 1 秒 |
| 3 | `cd tools/mock-server && node selftest.mjs` | `PASS 275 / FAIL 0`、`52/52 条必需路由` | 约 20 秒 |
| 4 | `cd agent-gateway && node scripts/selftest.mjs` | `13/13 通过`（备用端口，不占 8100） | 约 20 秒 |
| 5 | `cd pc-admin && npm run lint && npm run build:single` | eslint 无输出（0 error）、`已同步交付文件：admin-vue.html` | 约 15 秒 |
| 6 | `cd android && ./gradlew :app:assembleRelease :app:lintDebug` | `BUILD SUCCESSFUL`，lint `0 errors` | 约 3 分钟 |

沙箱或受限环境里跑第 5 条前先 `export TMP=D:/AAA1/4/pc-admin/.tmpbuild TEMP=$TMP`，否则 esbuild 在清理临时文件时报 `Access is denied`。第 1 条的 python 换成你机器上的解释器（本机是 `D:/python/python.exe`）。
## 9. 排错（均为实际踩过的坑）

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `docker run` 长时间卡住，最后报 `registry-1.docker.io` 超时 | 当前网络访问不了 Docker Hub | 不要重新 pull，用本机已有镜像起容器（`docker images` 里应有 `postgres:16-alpine`、`redis:6-alpine`） |
| 容器起不来，提示 5432/6379 被占用 | 本机 PostgreSQL 18 服务占着 5432 | 固定映射 15432/16379，连接串同步改端口；不要停系统服务 |
| Ollama 报"拒绝访问 `C:\Users\<用户>\.ollama`" | 默认把模型写到用户目录，当前账户无权限 | 把 `USERPROFILE`、`OLLAMA_MODELS` 指到包内 `agent-gateway/runtime`（见第 7 节），别去修用户目录权限 |
| `start.ps1` 报语法错误或中文乱码 | PowerShell 5.1 按 GBK 解码无 BOM 的脚本 | 把脚本另存为 **UTF-8 with BOM**；或改用第 7 节的手工命令 |
| 第一次 AI 对话转很久然后超时 | 模型冷启动，首次要加载 4.68 GB 权重 | 等预热完成再演示；手工启动时先发一次 `num_predict: 1` 的短请求预热 |
| `adb install` 报文件不存在 | bash 里写了 `/d/AAA1/...` 路径，`adb` 只认 Windows 路径 | 用 `cmd /c "adb install -r D:\AAA1\4\dist\community-ai-android-0.8.4-release.apk"` |
| 电脑端能开，但所有接口报"无法连接服务" | 单文件默认走 `mock`；或 dev 端口被挤到 5174（后端 CORS 只放行 5173） | 控制台执行 `__govApiMode('http')` + `__govApiBase(...)`；让出 5173 再 `npm run dev`（`strictPort` 会直接报错，不会偷换端口） |
| 手机连不上后端 | 后端绑了 `127.0.0.1`、不同网段、或防火墙拦入站 | 确认启动带 `--host 0.0.0.0`；先用手机浏览器访问 `http://10.19.233.34:8000/healthz`；再查防火墙是否放行 Python 入站 |

## 10. 收尾

```bash
# 停后端/网关：各自终端 Ctrl+C
docker stop community-redis community-pg
```

数据在容器里，`docker stop` 不会丢；`docker rm` 才会丢，重来一遍走 3.3 / 3.4 即可。

## 11. 清理与归档

- `dist/archive/` 存放 0.7.8–0.8.3 的历史 APK（版本表仍引用文件名，但只有 0.8.4 在 `dist/` 根与运行包里）。
- `android/app/build`、`pc-admin/dist`、`pc-admin/.tmpbuild`、`.npmcache`、`logs/*.log` 都可随时删除：实测 `./gradlew assembleRelease --offline` 2 分 39 秒可重建同尺寸 APK（`JAVA_HOME=D:/Android/jdk-17.0.5/jdk-17.0.5`、`GRADLE_USER_HOME=D:/AAA1/4/.gradle-home`）。
- `.tools/` 只保留被文档引用的 15 个取证脚本与结果，删前用 `grep -rn "\.tools/" docs tools backend agent-gateway README.md` 核对引用。
- `agent-gateway/runtime/`（模型与 Ollama）与 `.gradle-home/`（Gradle 缓存）不要删，删了要重新下载数 GB。
- 宿主重启后 Docker Desktop 不会自启：先开 Docker，再 `docker start community-pg community-redis`，最后重启后端；否则 8000 会监听但 `/healthz` 无响应（lifespan 卡在数据库）。
