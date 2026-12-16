# 后端 v1.8 契约 Mock 服务（Android e2e 联调用）

对齐依据：`D:\21146\下载\接口清单 (3).md`（接口清单 v1.8 = v1.7 + 收款码要素 §7.6 / 水电自动对账 §8.6 / 线下缴费登记 §8.5）。
本服务是该契约的**内存态实现**，供 Android App 在本机模拟器上跑通 6 个模块的读写链路；真实后端不可达时用它替代。

- 零依赖（只用 `node:http` / `node:crypto` / `node:url`），单文件 `server.mjs`，进程重启即恢复种子。
- 时间统一 `ISO8601 带时区`（`2026-11-20T09:30:00+08:00`），金额统一整数分 `*_fen`。
- 统一信封 `{code,message,data,request_id}`；分页 `data={items,total,page,size}`。

## 启动

```bash
cd D:/AAA1/4/tools/mock-server
node server.mjs 8000            # 端口可省略，默认 8000；也可用 PORT 环境变量
curl http://127.0.0.1:8000/healthz
```

Android 模拟器 baseUrl：`http://10.0.2.2:8000/`（真机用局域网 IP）。
健康检查无 `/api/v1` 前缀（`GET /healthz`），其余接口全部在 `/api/v1` 下。

## 自测

```bash
node selftest.mjs               # 默认 8011，被占用自动 +1（8011..8020），不占用 8000
node selftest.mjs 8015          # 指定端口
```

自测会在**随机业务路径**上做真实 HTTP 往返：52 条必需路由全覆盖 + 40101/40301/40903/42201 错误分支、
refresh 一次性轮换、幂等重放、multipart 上传 1x1 PNG 后免鉴权下载并校验字节长度、巡查状态机、联防签到/签退。
v1.8 当前基线：**PASS 275 / FAIL 0**、覆盖 52/52 条必需路由（含新增三处能力的成功与失败分支）。
末行固定打印 `PASS n / FAIL m`，FAIL 非 0 时进程退出码为 1。

## 文件

| 文件 | 说明 |
| --- | --- |
| `server.mjs` | 契约实现（HTTP 服务 + 内存种子 + 路由表） |
| `selftest.mjs` | 端到端自测（覆盖全部路由与关键错误分支） |
| `README.md` | 本文档：账号、种子、路由与权限、与清单的差异 |

## 账号（种子）

PC 端登录 `device=pc`，Android 端 `device=android`（Android 角色用 pc 登录会 40301）。

| 用户名 | 密码 | 角色 | 数据范围 | 备注 |
| --- | --- | --- | --- | --- |
| superadmin | Admin@12345 | SUPER_ADMIN | 全量 | PC，拥有全部权限码 |
| collector01 | Collector@123 | COLLECTOR | areas=["一区"]，items=4 个事项 | 收款 |
| meter01 | Meter@123 | METER_READER + GROUP_ACCOUNTANT | groups=["G03"] | 抄表 + 小组账单管理 |
| resident01 | Resident@123 | RESIDENT | groups=["G03"] | 绑定 3 组 12/15/18/21 号，payer_user_id |
| tenant01 | Tenant@123 | TENANT | 本人 | 沿街商铺 B-07 |
| patrol01 | Patrol@123 | PATROL | areas=["一区"] | 巡查 |
| team01 | Team@123 | TEAM_MEMBER | areas=["三区"] | 联防（三区点位） |
| team02 | Team@123 | TEAM_MEMBER | areas=["一区"] | 仅用于让种子里的 1 条 CHECKED_IN 不挡住 team01 的签到测试 |

权限码由 `ROLE_PERMS` 静态授予，`GET /api/v1/auth/me` 与登录响应都会返回 `permissions` 与 `data_scope{areas,items,groups}`。

## 种子数据

| 模块 | 条数 | 内容 |
| --- | --- | --- |
| 收款事项 | 5（4 启用 + 1 停用） | 启用：WS-2026-0301 卫生费 12000、YL-2026-04 养老互助金 38000、HY-2026-01 物业服务费 6000、TC-2026-02 停车费 15000（area=一区）；停用：TC-2026-03 临时摊位费 5000（v1.8 新增，用于让 `qr-card` 的 `qr_status=PENDING` 分支可验） |
| 收款账户 | 1 | 社区收款账户 |
| 收款流水 | 2 | collector01，12000 / 15000（2026-11-18 / 11-19），另台账 2 条 |
| 表计 | 4 | W-3-12 / W-3-15（水，304 分/单位）、E-3-18 / E-3-21（电，588 分/单位），initial_reading 287/240/372/300 |
| 抄表 | 4 | 2026-10 已抄并出账（312 / 268 / 405 / 331.5）；2026-11 未抄 → 「待抄表」4 户 |
| 水电账单 | 6 | 2026-09 两条 PENDING_CONFIRM（无订单）、2026-08 CONFIRMED（order PENDING，6080 分）、2026-07 PAID（5776 分，其订单无流水 → 天然一条 HIGH `ORDER_PAID_MISMATCH`）；v1.8 新增 2026-06 CONFIRMED 无订单且无 payer_user_id（HIGH `MISSING_ORDER` + LOW `MISSING_PAYER_ACCOUNT`）、2026-05 CONFIRMED 属 G01 带 PENDING 订单 5000 分（只给有 G01 范围的账号用，用于 `OFFLINE_REGISTER` 小组范围校验）；payer_user_id=resident01（后两条为空），unit_price_fen=304 |
| 租金合同/计划 | 1 / 3 | ZL-001（tenant01，月租 320000 分，沿街商铺 B-07）；2026-10 PENDING 带 order 320000、2026-09 PAID、2026-11 PENDING_CONFIRM |
| 巡查记录 | 3 | MERCHANT_DAILY/FIRE/HIGH OPEN（待整改）、COMPLEX_PERIODIC/SECURITY NORMAL、LICENSE_INSTANT/FACILITY/OTHER CLOSED（含 2 条 actions）；patrol_type 与 category 正交，3 条各不同 |
| 联防点位 | 3 | 一区 / 二区 / 三区（ENABLED） |
| 联防队员/签到/异常 | 2 / 1 / 1 | team02 CHECKED_IN、team02 一条 OPEN 异常 |
| 站内提醒 | 3 | resident01 的 BILL_CONFIRMED（未读，read_at=null）、BILL_OVERDUE（未读）、PAYMENT_SUCCESS（已读，带 read_at） |

## 路由与权限

`—` 表示只要求登录（或按契约免登录）。数据范围一栏写的是除权限码之外的额外过滤。

### 通用 / 鉴权 / 文件

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| GET | `/healthz` | 免登录 | `{status:'ok',time}`，无 `/api/v1` 前缀 |
| GET | `/api/v1/dicts` | 登录 | role(10 项)、user_status、device、enable_status、collection_item_type、payment_channel、billing_biz_type、reading_status、notification_type、contract_status、rent_plan_status、patrol_category、patrol_type(4 项)、hazard_type、hazard_level、patrol_status、team_member_status、checkin_status、team_incident_status |
| POST | `/api/v1/auth/login` | 免登录 | `{username,password,device}`；停用 40102、密码错 40104、PC 角色不符 40301、连错 5 次锁 3 分钟 40103 |
| POST | `/api/v1/auth/refresh` | 免登录 | 一次性轮换；旧 refresh 重放 → 40101 且吊销该用户全部 refresh |
| POST | `/api/v1/auth/logout` | 登录 | access 进黑名单 + 指定 refresh 作废，`message='已登出'` |
| GET | `/api/v1/auth/me` | 登录 | 含 `permissions` 与 `data_scope.areas/items/groups` |
| POST | `/api/v1/auth/password/change` | 登录 | 原密码错 40104；新密码 <8 位或不含数字 42201；成功后旧 access 立即 40101 |
| POST | `/api/v1/admin/files` | `file:upload` | multipart 字段 `file`/`biz_type`/`biz_id`，≤20MB，限 image/*、PDF、xlsx/xls/csv；必带 Idempotency-Key |
| POST | `/api/v1/admin/files/{file_id}/url` | `file:upload` | 返回 `{url,expires_in:300}`，url 自带一次性 token |
| GET | `/api/v1/files/{file_id}/content?token=` | 免登录（凭 token） | 真二进制 + `Content-Disposition: attachment`；token 与 file_id 不匹配/过期 40101 |

> `file:upload` 按 v1.7 §12 授予**全部 10 个角色**（v1.6 缺 `GROUP_ACCOUNTANT`、`RESIDENT`；前者传现场图、后者传缴费凭证，selftest 已覆盖这两个角色真上传）。

### 统一收款

| 方法 | 路径 | 权限码 | 数据范围 |
| --- | --- | --- | --- |
| GET | `/api/v1/collection/items` | `collection:item:read` | COLLECTOR 需同时在 areas 与 items 内 |
| GET | `/api/v1/collection/items/{item_id}` | `collection:item:read` | 同上 |
| GET | `/api/v1/collection/items/{item_id}/qr-card` | `collection:item:read` | 收款码要素（§7.6），见下方「收款码要素」 |
| POST | `/api/v1/payments/confirm` | `payment:confirm`（item）/ `utility:bill:pay`、`rent:bill:pay`（order） | 见下方「收款确认」 |
| GET | `/api/v1/payments` | 登录 + 本人可见性 | COLLECTOR 仅本人收款；RESIDENT/TENANT 仅本人缴费 |
| GET | `/api/v1/payments/{payment_id}` | 同上 | |
| GET | `/api/v1/payments/summary` | `payment:record:read` | `group_by=day|month|item|collector`，缺省当月；非法值 42201 |

### 水电

| 方法 | 路径 | 权限码 | 数据范围 |
| --- | --- | --- | --- |
| GET | `/api/v1/utility/meters` | `utility:meter:read` | 按 data_scope.groups |
| GET | `/api/v1/utility/meters/{meter_id}` | `utility:meter:read` | 同上 |
| POST | `/api/v1/utility/readings` | `utility:reading:create` | 同表同账期重复 40904；本次 < 上次 42201；previous/usage 由服务端算 |
| GET | `/api/v1/utility/readings` | `utility:reading:read` | 按 groups |
| GET | `/api/v1/utility/readings/{reading_id}` | `utility:reading:read` | |
| POST | `/api/v1/utility/bills/generate` | `utility:bill:manage` | 返回 `{period_no,created,skipped[{reading_id,meter_no,reason}]}`；金额 = round(用量×单价)+固定费 |
| GET | `/api/v1/utility/bills` | `utility:bill:read` | RESIDENT 仅本人 payer_user_id；GROUP_ACCOUNTANT 按小组 |
| GET | `/api/v1/utility/bills/{bill_id}` | `utility:bill:read` | 含 `order_id/order_no/order_status` |
| POST | `/api/v1/utility/bills/{bill_id}/confirm` | `utility:bill:confirm` | PENDING_CONFIRM→CONFIRMED + 生成 PENDING 订单 + 给绑定居民写 BILL_CONFIRMED 提醒；重复确认 42201 |
| POST | `/api/v1/utility/bills/confirm` | `utility:bill:confirm` | 批量：`{bill_ids:[…]}` → `{confirmed,failed[]}` |
| POST | `/api/v1/utility/bills/{bill_id}/cancel` | `utility:bill:manage` | 仅 PENDING_CONFIRM/CONFIRMED；已缴或已作废 40904 |
| GET | `/api/v1/utility/summary` | `utility:summary:read` | `{receivable_fen,paid_fen,outstanding_fen,bill_count,paid_count,overdue_count,group_by,groups[]}` |
| GET | `/api/v1/utility/reconciliation` | `utility:summary:read` | 水电自动对账（§8.6），实时计算，见下方「水电自动对账」 |

### 公共租金

| 方法 | 路径 | 权限码 | 数据范围 |
| --- | --- | --- | --- |
| GET | `/api/v1/rent/plans` | `rent:plan:read` | TENANT 仅本人 |
| GET | `/api/v1/rent/plans/{plan_id}` | `rent:plan:read` | 同上 |
| POST | `/api/v1/rent/plans/{plan_id}/confirm` | `rent:plan:confirm` | PENDING_CONFIRM→CONFIRMED 并生成 PENDING 订单 |
| POST | `/api/v1/rent/plans/confirm` | `rent:plan:confirm` | 批量：`{plan_ids:[…]}` |

### 安全巡查

| 方法 | 路径 | 权限码 | 数据范围 |
| --- | --- | --- | --- |
| POST | `/api/v1/patrol/records` | `patrol:record:create` | **patrol_type 必填**（MERCHANT_DAILY/COMPLEX_PERIODIC/LICENSE_INSTANT/FIRE_ARCHIVE），与 category（FIRE/SECURITY/FACILITY/ENVIRONMENT）**正交且都校验**，缺/非法 42201 并回显；area_id 必须在 data_scope.areas；hazard_type/hazard_level 必须成对否则 42201；photo_file_ids ≤9；location ≤128、description ≤500 |
| GET | `/api/v1/patrol/records` | `patrol:record:read` | 非管理员仅「本人 + 本片区」；支持 status/**patrol_type**/category/hazard_type/hazard_level/area_id/date_from/date_to/keyword |
| GET | `/api/v1/patrol/records/{record_id}` | `patrol:record:read` | |
| PUT | `/api/v1/patrol/records/{record_id}` | `patrol:record:update` | 仅 NORMAL/OPEN，否则 42201 |
| POST | `/api/v1/patrol/records/{record_id}/rectify` | `patrol:hazard:rectify` | 仅 OPEN/RECTIFYING → RECTIFYING |
| POST | `/api/v1/patrol/records/{record_id}/close` | `patrol:hazard:rectify` | 仅 RECTIFYING → CLOSED；OPEN 直接 close 返回 42201 |

### 联防（team）

| 方法 | 路径 | 权限码 | 数据范围 |
| --- | --- | --- | --- |
| GET | `/api/v1/team/points` | `team:point:read` | 队员只见本片区 ENABLED 点位 |
| GET | `/api/v1/team/points/{point_id}` | `team:point:read` | 他片区 40301 |
| POST | `/api/v1/team/checkins/check-in` | `team:checkin:create` | 未签退再签到 40904；他片区点位 40301 |
| POST | `/api/v1/team/checkins/check-out` | `team:checkin:create` | 无未签退 42201 |
| GET | `/api/v1/team/checkins` | `team:checkin:read` | 队员仅本人 |
| GET | `/api/v1/team/checkins/{checkin_id}` | `team:checkin:read` | |
| POST | `/api/v1/team/incidents` | `team:incident:create` | 返回 `incident_no`（LF…），状态 OPEN |
| GET | `/api/v1/team/incidents` | `team:incident:read` | 队员仅本人上报 |
| GET | `/api/v1/team/incidents/{incident_id}` | `team:incident:read` | |

### 站内提醒

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/v1/notifications` | 登录 | 分页（`page`/`size`）+ `unread_only=true`，按 `user_id` 隔离 |
| GET | `/api/v1/notifications/unread-count` | 登录 | `{count}`（另附带 `unread`/`unread_count`/`total` 别名，安卓端按其中任一解析） |
| PATCH | `/api/v1/notifications/{notification_id}/read` | 登录 | 置 `read_at`（已读再标不改时间），返回该条 DTO |
| POST | `/api/v1/notifications/read-all` | 登录 | 全部未读置 `read_at`，返回 `{updated}` |

单条结构（v1.7 §8.6 已定稿，与清单逐字段一致）：

```json
{ "id": "uuid", "type": "BILL_CONFIRMED", "title": "水电费账单待缴",
  "content": "您有一笔 60.80 元水电费账单已确认，请及时缴纳。",
  "body": "…与 content 完全一致…", "is_read": false,
  "biz_type": "UTILITY_WATER", "biz_id": "账单 uuid", "read_at": null,
  "created_at": "2026-08-16T09:00:00+08:00" }
```

- `content` 为原始字段，`body` 是其别名，值恒等（兼容 PC 端）；`is_read` 由 `read_at != null` 派生，不单独存储。

## 收款确认（`POST /api/v1/payments/confirm`）语义

- `Idempotency-Key` 头**必填**：缺失 → 42201（`data[0].field = header.Idempotency-Key`）。
  按「路径 + key」在 600 秒内防重，重复提交返回 **40903**（不返回上次结果）。业务校验通过后才登记 key，
  因此改对参数后同一个 key 仍可重试。
- body 二选一：`item_id`（线下扫码收款）或 `order_id`（水电/租金订单缴费），同时传或都不传 → 42201。
- item 分支：`payment:confirm`，金额与事项金额不符 → 42201，返回 201 + `payment_no`（SK…），`channel=MOCK_QR`。
- order 分支（v1.8 扩展）：body 用 `order_id` 代替 `item_id`，另接受
  `channel`（默认 `MOCK_QR`）、`receipt_file_id`、`payer_name`、`paid_at`。
  - 订单须存在且状态为 `PENDING`/`OVERDUE`，否则 42201；`amount_fen` 必须等于
    `payable_fen - paid_fen`，否则 42201（清单 §8.5）。
  - 水电 + `MOCK_QR`（或不传 channel）：`utility:bill:pay` + 本人校验。
  - 水电 + `channel=OFFLINE_REGISTER`：`utility:bill:confirm` + 订单必须关联账单 +
    账单 `group_id` 在 `data_scope.groups` 内，否则 40301；成功后订单与账单同时 PAID（§8.5 线下登记）。
  - 租金：`rent:bill:pay` + 本人校验，**必须** `channel=OFFLINE_REGISTER`（线上扫码不适用租金）。
  - 其他 channel 值 → 42201（取值必须是 MOCK_QR / OFFLINE_REGISTER）。
  - 成功后订单 PAID、账单/计划 PAID、写收款流水与台账、给缴费人推 `PAYMENT_SUCCESS` 提醒。

## v1.8 新增能力

### 收款码要素 `GET /api/v1/collection/items/{item_id}/qr-card`（§7.6）

权限 `collection:item:read`；COLLECTOR 仍按 `data_scope.areas` + `data_scope.items` 双重过滤（越权 40301），事项不存在 40401。

```json
{ "item_id": "…", "code": "YL-2026-04", "name": "养老互助金", "category": "OTHER",
  "area_id": "一区", "status": "ENABLED", "default_amount_fen": 38000,
  "account_name": "社区收款账户", "account_holder": "社区居委会",
  "account_no_tail": "2222", "qr_status": "GENERATED",
  "collector_name": "张收款", "today_count": 1, "today_amount_fen": 38000 }
```

- `qr_status`：事项 **与** 其收款账户都 `ENABLED` 才是 `GENERATED`，否则 `PENDING`（安卓端两种分支都能验：
  停用事项 `TC-2026-03` 恒为 PENDING）。
- `today_count` / `today_amount_fen`：**当前登录收款人本人**当天的收款流水汇总（按 `paid_at` 的日期部分比对）。

### 水电自动对账 `GET /api/v1/utility/reconciliation`（§8.6）

权限 `utility:summary:read`；返回 `{summary:{checked_count,issue_count,high_count,medium_count,low_count,rule_counts},
items:[…],total,page,size}`，**每次请求实时计算**，不落库。过滤参数：
`period_no`、`biz_type`、`area_id`、`group_id`、`severity`、`page`、`size`（`severity` 非法 42201）。

| 规则 | 级别 | 判定 |
| --- | --- | --- |
| `BILL_AMOUNT_RULE_MISMATCH` | HIGH | `amount_fen ≠ round(usage_value×unit_price_fen)+fixed_fee_fen` |
| `MISSING_ORDER` | HIGH | CONFIRMED/PAID/OVERDUE 账单没有 `order_id` |
| `BILL_ORDER_AMOUNT_MISMATCH` | HIGH | 订单 `payable_fen ≠ bill.amount_fen` |
| `ORDER_PAID_MISMATCH` | HIGH | 订单 `paid_fen` ≠ 该订单收款流水合计 |
| `ORDER_STATUS_MISMATCH` | HIGH | 有流水但订单非 PAID，或订单 PAID 但流水合计 < 应收 |
| `DUPLICATE_ORDER_PAYMENT` | MEDIUM | 同一订单成功流水 > 1 笔 |
| `BILL_STATUS_MISMATCH` | MEDIUM | 账单 PAID 与订单 PAID 不一致 |
| `MISSING_PAYER_ACCOUNT` | LOW | 账单没有 `payer_user_id` |

排序 HIGH→MEDIUM→LOW、同级按 `bill_no`；`rule_counts` 只列非零规则。种子天然产出 1 条 HIGH
（2026-07 账单 PAID 但订单无流水）+ 1 条 LOW（2026-06 账单无 payer_user_id）+ 该 2026-06 账单的 MISSING_ORDER。

## 与清单的差异 / 待后端确认（known_gaps）

1. **站内提醒结构已按 v1.7 §8.6 定稿实现**（`id/type/title/content/body/is_read/biz_type/biz_id/read_at/created_at`，
   `body === content`，`is_read === (read_at != null)`）。仍属假设的只有一处：**`unread-count` 的字段名**
   ——清单只写「未读数量」未给报文，mock 返回 `{count}` 并附带 `unread`/`unread_count`/`total` 别名；
   `read-all` 的 `{updated}` 同样是 mock 推断（清单未定义 `data`）。
2. **`GET /api/v1/dicts` 放宽为「登录即可读」**：清单 §12 把 `admin:dict:read` 给了 SA/ADMIN/ACCOUNTANT，
   但 Android 各角色的「我的」页都会拉字典，严格按权限码会 40301，故此处只校验登录。
3. **`GET /api/v1/payments` 的读权限**：清单只给了 `payment:record:read`（PC/COLLECTOR），
   但居民/承租方需要看自己的缴费记录，mock 对 RESIDENT/TENANT 放行并强制只返回本人数据。
4. **PENDING_CONFIRM 阶段的租金计划没有 `order_id`**：按安卓端注释「确认后才生成待缴订单」，
   mock 在 confirm 时才建单；清单示例里该字段恒有值。若后端实际是「计划生成即建单」，这里需要改。
5. **token 不是真 JWT**：形状是 `eyJ…`.`payload`.`mock`，签名段固定为 `mock`，不做验签；仅用于 mock 生命周期管理。
6. **批量接口响应由 mock 推断**：`POST /utility/bills/confirm`、`POST /rent/plans/confirm` 返回
   `{confirmed,failed[]}`（清单只描述单条）。安卓端暂未调用，属附加能力。
7. **`/utility/summary` 简化**：返回应收/已收/欠费/账单数 + `groups`，未实现按楼栋等多维下钻。
8. **巡查 `patrol_type` 已按 v1.7 转为真校验**：必填 + 四类枚举 + 非法 42201 + 响应回显 + 列表过滤 + `/dicts` 字典，
   与 `category` 正交（v1.6 的「未知字段忽略」行为已作废）。
8.1 **`qr-card` 的 `today_*` 口径是 mock 推断**：清单只说「今日收款笔数/金额」，未写明是否限当前收款人。
   本实现按**当前登录人本人 + 当天**汇总（多人共用事项时各看各的）；`account_no_tail` 取账号后 4 位。
8.2 **对账的 `description`/`suggestion` 文案与 `rule_counts` 只列非零规则**由 mock 按 §8.6 示例形状生成；
   规则集按 §8.6 表格逐条实现，但「哪条规则该给什么级别」若后端另有分级表需要对齐。
8.3 **线下登记的权限组合**：清单要求 `OFFLINE_REGISTER` 走 `utility:bill:confirm`（管理员/小组会计登记现金），
   本 mock 额外要求订单必须已关联账单且账单在 `data_scope.groups` 内（非管理员时），避免跨组登记；租金只接受
   `OFFLINE_REGISTER`（线上扫码对租金无意义），这两点属 mock 的收紧，清单未逐字写明。
9. **未实现**（清单有、但 Android 端本次不调用，且任务范围未要求）：用户/合同/价格/队员等管理类写接口、
   `/ledger/*`、`patrol/stats`、`team/stats`、`/api/v1/agent/*`。
10. 内存态、单进程：重启即回到种子；并发写没有锁（单进程事件循环足够）。

## 契约里容易踩的判定点（已按清单实现）

- `40101/40102/40104` → 401，`40103` → 429（`data.retry_after` 秒），`40301` → 403（**不清令牌**），
  `40401` → 404，`40901/40903/40904` → 409，`42201` → 422（`data=[{field,message}]`），`50000` → 500。
- `Idempotency-Key` 只对 POST/PATCH 生效，GET 不需要。
- `X-Request-ID` 请求头会原样回传（响应头 + 信封 `request_id`），未带则生成 UUID。
- 分页参数 `page`（默认 1）、`size`（默认 20，上限 100）对全部列表接口一致。
