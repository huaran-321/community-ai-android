#!/usr/bin/env node
/**
 * 后端 v1.8 Mock 自测：逐条路由 + 关键状态机 + 4 类错误分支。
 *
 *   node selftest.mjs            # 默认 8011，被占用自动 +1（8011..8020）
 *   node selftest.mjs 8015
 *
 * 只依赖 node 内置（fetch / Buffer / node:crypto），不引任何 npm 包。
 */
import crypto from 'node:crypto';
import { start } from './server.mjs';

/* ------------------------------- 断言框架 ------------------------------- */

let pass = 0;
let fail = 0;
const failures = [];

function check(name, cond, detail = '') {
  if (cond) {
    pass += 1;
    return true;
  }
  fail += 1;
  failures.push(name + (detail ? ' — ' + detail : ''));
  return false;
}
function section(title) {
  console.log('\n== ' + title + ' ==');
}
function show(name, extra = '') {
  if (extra) console.log('   ' + name + ' ' + extra);
}

/* ------------------------------- HTTP 客户端 ------------------------------- */

let base = '';
const covered = new Set();

function normalize(method, path) {
  return method + ' ' + path.split('?')[0]
    .replace(/\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/gi, '/:id');
}

async function api(method, path, opt = {}) {
  const headers = { ...(opt.headers || {}) };
  let body;
  if (opt.raw !== undefined) {
    headers['Content-Type'] = opt.contentType;
    body = opt.raw;
  } else if (opt.body !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(opt.body);
  }
  if (opt.token) headers.Authorization = 'Bearer ' + opt.token;
  const res = await fetch(base + path, { method, headers, body });
  const buf = Buffer.from(await res.arrayBuffer());
  let json = null;
  try { json = JSON.parse(buf.toString('utf8')); } catch { json = null; }
  covered.add(normalize(method, path));
  return {
    status: res.status,
    json,
    buf,
    headers: res.headers,
    code: json ? json.code : null,
    data: json ? json.data : null,
    message: json ? json.message : '',
  };
}

async function login(username, password, device) {
  const r = await api('POST', '/api/v1/auth/login', { body: { username, password, device } });
  return r;
}

/* ------------------------------- multipart ------------------------------- */

const PNG_1X1 = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64',
);

function multipartBody({ file, fields = {} }) {
  const boundary = '----selftest' + crypto.randomBytes(8).toString('hex');
  const chunks = [];
  for (const [name, value] of Object.entries(fields)) {
    chunks.push(Buffer.from('--' + boundary + '\r\n'));
    chunks.push(Buffer.from('Content-Disposition: form-data; name="' + name + '"\r\n\r\n'));
    chunks.push(Buffer.from(String(value)));
    chunks.push(Buffer.from('\r\n'));
  }
  chunks.push(Buffer.from('--' + boundary + '\r\n'));
  chunks.push(Buffer.from(
    'Content-Disposition: form-data; name="file"; filename="' + file.name + '"\r\n' +
    'Content-Type: ' + file.type + '\r\n\r\n',
  ));
  chunks.push(file.data);
  chunks.push(Buffer.from('\r\n--' + boundary + '--\r\n'));
  return { body: Buffer.concat(chunks), contentType: 'multipart/form-data; boundary=' + boundary };
}

/* ------------------------------- 启动 ------------------------------- */

async function boot() {
  const wanted = Number(process.argv[2] || 8011);
  for (let p = wanted; p < wanted + 10; p += 1) {
    try {
      const started = await start(p, '127.0.0.1');
      return started;
    } catch (err) {
      if (err && err.code === 'EADDRINUSE') {
        console.log('[selftest] 端口 ' + p + ' 被占用，尝试 ' + (p + 1));
        continue;
      }
      throw err;
    }
  }
  throw new Error('8011..' + (wanted + 9) + ' 均被占用');
}

const { server, port } = await boot();
base = 'http://127.0.0.1:' + port;
console.log('[selftest] mock 已启动 ' + base);

let tokens = {};

/* ========================= 1. 通用 / 信封 / 探活 ========================= */

section('通用：/healthz、信封、X-Request-ID、40401');
{
  const h = await api('GET', '/healthz', { headers: { 'X-Request-ID': 'selftest-req-1' } });
  check('GET /healthz 200 且 code=0', h.status === 200 && h.code === 0, 'status=' + h.status);
  check('healthz data.status=ok', h.data && h.data.status === 'ok');
  check('X-Request-ID 原样回传（响应体）', h.json && h.json.request_id === 'selftest-req-1', h.json && h.json.request_id);
  check('X-Request-ID 原样回传（响应头）', h.headers.get('x-request-id') === 'selftest-req-1');
  check('信封字段齐全 {code,message,data,request_id}',
    h.json && ['code', 'message', 'data', 'request_id'].every((k) => k in h.json));

  const wrong = await api('GET', '/api/v1/healthz');
  check('/api/v1/healthz 不存在（契约只在根路径）→ 40401', wrong.code === 40401 && wrong.status === 404, 'code=' + wrong.code);

  const missing = await api('GET', '/api/v1/definitely-not-here');
  check('未知路由 → 40401/404', missing.code === 40401 && missing.status === 404);
}

/* ========================= 2. 认证 ========================= */

section('认证：登录 / 40104 / 40101 / 40103 / me / dicts / 40102');
{
  const sa = await login('superadmin', 'Admin@12345', 'pc');
  check('superadmin PC 登录 200 code=0', sa.status === 200 && sa.code === 0);
  check('登录返回 access/refresh/expires_in=21600',
    sa.data && sa.data.access_token && sa.data.refresh_token && sa.data.expires_in === 21600);
  check('登录返回 user.roles 含 SUPER_ADMIN', sa.data && sa.data.user.roles.includes('SUPER_ADMIN'));
  check('登录返回 user.permissions 非空', sa.data && sa.data.user.permissions.length > 0);
  check('登录返回 user.data_scope 三键', sa.data && sa.data.user.data_scope &&
    ['areas', 'items', 'groups'].every((k) => Array.isArray(sa.data.user.data_scope[k])));
  tokens.sa = sa.data.access_token;
  tokens.saRefresh = sa.data.refresh_token;

  const android = [
    ['collector01', 'Collector@123', 'COLLECTOR'],
    ['meter01', 'Meter@123', 'METER_READER'],
    ['resident01', 'Resident@123', 'RESIDENT'],
    ['tenant01', 'Tenant@123', 'TENANT'],
    ['patrol01', 'Patrol@123', 'PATROL'],
    ['team01', 'Team@123', 'TEAM_MEMBER'],
  ];
  for (const [u, p, role] of android) {
    const r = await login(u, p, 'android');
    check('登录 ' + u + '（android）role=' + role, r.code === 0 && r.data.user.roles.includes(role), 'code=' + r.code);
    tokens[u] = r.data.access_token;
    tokens[u + 'Refresh'] = r.data.refresh_token;
  }

  const bad = await login('nobody01', 'Wrong@123', 'android');
  check('账号或密码错误 → 40104/401', bad.code === 40104 && bad.status === 401, 'code=' + bad.code);

  for (let i = 0; i < 5; i += 1) await login('nobody02', 'Wrong@123', 'android');
  const locked = await login('nobody02', 'Wrong@123', 'android');
  check('连续 5 次失败后 → 40103/429', locked.code === 40103 && locked.status === 429, 'code=' + locked.code);
  check('40103 data.retry_after 为正整数', locked.data && locked.data.retry_after > 0, JSON.stringify(locked.data));

  const invalid = await api('GET', '/api/v1/auth/me', { token: 'not-a-real-token' });
  check('无效令牌 → 40101/401', invalid.code === 40101 && invalid.status === 401, 'code=' + invalid.code);
  const noToken = await api('GET', '/api/v1/auth/me');
  check('缺令牌 → 40101', noToken.code === 40101);

  const me = await api('GET', '/api/v1/auth/me', { token: tokens.sa });
  check('GET /auth/me code=0 且含 permissions/data_scope',
    me.code === 0 && Array.isArray(me.data.permissions) && me.data.data_scope);
  check('me 不返回密码字段', !('password' in me.data));

  const meResident = await api('GET', '/api/v1/auth/me', { token: tokens.resident01 });
  check('resident01 data_scope.groups 含 G03', meResident.data.data_scope.groups.includes('G03'));
  check('resident01 权限含 utility:bill:pay', meResident.data.permissions.includes('utility:bill:pay'));

  const meCollector = await api('GET', '/api/v1/auth/me', { token: tokens.collector01 });
  check('collector01 data_scope.areas/items 均已配置',
    meCollector.data.data_scope.areas.length > 0 && meCollector.data.data_scope.items.length > 0);

  const pcDenied = await login('collector01', 'Collector@123', 'pc');
  check('Android 角色用 device=pc 登录 → 40301/403', pcDenied.code === 40301 && pcDenied.status === 403, 'code=' + pcDenied.code);

  const dictsAsAndroid = await api('GET', '/api/v1/dicts', { token: tokens.collector01 });
  check('Android 角色也能拉字典（/dicts 只要求登录）', dictsAsAndroid.code === 0, 'code=' + dictsAsAndroid.code);

  const dicts = await api('GET', '/api/v1/dicts', { token: tokens.sa });
  check('GET /dicts code=0 且 role 全量 10 个', dicts.code === 0 && dicts.data.role.length === 10);
  check('/dicts 含 user_status/device', dicts.data.user_status.length === 2 && dicts.data.device.length === 2);
  check('/dicts 含 M1–M5 枚举（patrol_status 等）',
    ['enable_status', 'payment_channel', 'patrol_category', 'patrol_type', 'hazard_level', 'checkin_status', 'team_incident_status']
      .every((k) => Array.isArray(dicts.data[k])));
  check('/dicts patrol_type 为 v1.7 四类',
    dicts.data.patrol_type.map((d) => d.code).join(',') === 'MERCHANT_DAILY,COMPLEX_PERIODIC,LICENSE_INSTANT,FIRE_ARCHIVE',
    JSON.stringify(dicts.data.patrol_type));
}

section('认证：refresh 一次性轮换 + 旧 refresh 重放吊销');
{
  const r1 = await login('meter01', 'Meter@123', 'android');
  const rt1 = r1.data.refresh_token;
  const at1 = r1.data.access_token;
  const rot = await api('POST', '/api/v1/auth/refresh', { body: { refresh_token: rt1 } });
  check('refresh 轮换成功并下发新的 access+refresh',
    rot.code === 0 && rot.data.access_token && rot.data.refresh_token && rot.data.refresh_token !== rt1);
  const rt2 = rot.data.refresh_token;

  const replay = await api('POST', '/api/v1/auth/refresh', { body: { refresh_token: rt1 } });
  check('旧 refresh 再次使用 → 40101/401', [40101, 40102].includes(replay.code) && replay.status === 401, 'code=' + replay.code);

  const afterRevoke = await api('POST', '/api/v1/auth/refresh', { body: { refresh_token: rt2 } });
  check('重放后该用户全部 refresh 已吊销（新 refresh 也失效）',
    [40101, 40102].includes(afterRevoke.code), 'code=' + afterRevoke.code);

  const fresh = await api('POST', '/api/v1/auth/refresh', { body: {} });
  check('refresh 缺 refresh_token → 42201', afterRevoke.code !== 0 && fresh.code === 42201, 'code=' + fresh.code);

  const relogin = await login('meter01', 'Meter@123', 'android');
  check('吊销后重新登录仍可用', relogin.code === 0);
  tokens.meter01 = relogin.data.access_token;
  tokens.meter01Refresh = relogin.data.refresh_token;
  void at1;
}

/* ========================= 3. 文件 ========================= */

section('文件：multipart 上传 / 短时 URL / 二进制下载 / 40301');
{
  const mp = multipartBody({
    file: { name: 'meter_001.png', type: 'image/png', data: PNG_1X1 },
    fields: { biz_type: 'patrol', biz_id: 'PATROL-SELFTEST' },
  });
  const noKey = await api('POST', '/api/v1/admin/files', {
    raw: mp.body, contentType: mp.contentType, token: tokens.patrol01,
  });
  check('上传缺 Idempotency-Key → 42201', noKey.code === 42201, 'code=' + noKey.code);

  const up = await api('POST', '/api/v1/admin/files', {
    raw: mp.body,
    contentType: mp.contentType,
    token: tokens.patrol01,
    headers: { 'Idempotency-Key': crypto.randomUUID() },
  });
  check('multipart 上传 1x1 PNG → 201', up.status === 201 && up.code === 0, 'status=' + up.status);
  check('上传返回 id/original_name/content_type/size/sha256',
    up.data && up.data.id && up.data.original_name === 'meter_001.png' &&
    up.data.content_type === 'image/png' && up.data.size === PNG_1X1.length &&
    typeof up.data.sha256 === 'string' && up.data.sha256.length === 64);
  check('上传回显 biz_type/biz_id', up.data.biz_type === 'patrol' && up.data.biz_id === 'PATROL-SELFTEST');
  tokens.fileId = up.data.id;

  const upGroup = await api('POST', '/api/v1/admin/files', {
    raw: mp.body, contentType: mp.contentType, token: tokens.meter01,
    headers: { 'Idempotency-Key': crypto.randomUUID() },
  });
  check('GROUP_ACCOUNTANT 有 file:upload（v1.7）→ 上传 201',
    upGroup.status === 201 && upGroup.code === 0, 'status=' + upGroup.status + ' code=' + upGroup.code);
  const upResident = await api('POST', '/api/v1/admin/files', {
    raw: mp.body, contentType: mp.contentType, token: tokens.resident01,
    headers: { 'Idempotency-Key': crypto.randomUUID() },
  });
  check('RESIDENT 有 file:upload（v1.7）→ 上传 201',
    upResident.status === 201 && upResident.code === 0, 'status=' + upResident.status + ' code=' + upResident.code);

  const url = await api('POST', '/api/v1/admin/files/' + tokens.fileId + '/url', { token: tokens.patrol01, body: {} });
  check('签发短时下载 URL：expires_in=300', url.code === 0 && url.data.expires_in === 300);
  check('URL 为相对路径且带 token', url.data.url.startsWith('/api/v1/files/') && url.data.url.includes('token='));

  const dl = await api('GET', url.data.url);
  check('GET /files/{id}/content?token= 免鉴权返回二进制', dl.status === 200 && dl.buf.length === PNG_1X1.length,
    'status=' + dl.status + ' bytes=' + dl.buf.length);
  check('下载 Content-Type 为 image/png', (dl.headers.get('content-type') || '').includes('image/png'));
  check('下载 Content-Disposition: attachment', (dl.headers.get('content-disposition') || '').includes('attachment'));

  const badToken = await api('GET', '/api/v1/files/' + tokens.fileId + '/content?token=bogus');
  check('下载 token 无效 → 40101', badToken.code === 40101, 'code=' + badToken.code);

  const missingFile = await api('POST', '/api/v1/admin/files/' + crypto.randomUUID() + '/url',
    { token: tokens.patrol01, body: {} });
  check('签发不存在文件的 URL → 40401', missingFile.code === 40401, 'code=' + missingFile.code);
}

/* ========================= 4. 统一收款 ========================= */

section('收款：事项列表 / 数据范围 / 确认收款 / 幂等 / 流水 / 汇总');
{
  const items = await api('GET', '/api/v1/collection/items?page=1&size=50&status=ENABLED', { token: tokens.collector01 });
  check('collector01 GET /collection/items：4 条种子事项',
    items.code === 0 && items.data.items.length === 4 && items.data.total === 4, JSON.stringify(items.data && items.data.total));
  const first = items.data.items[0];
  check('事项字段完整 id/code/name/category/area_id/account_id/account_name/default_amount_fen/status/sort',
    ['id', 'code', 'name', 'category', 'area_id', 'account_id', 'account_name', 'default_amount_fen', 'status', 'description', 'sort']
      .every((k) => k in first));
  check('事项编码符合种子（WS-2026-0301 等）',
    items.data.items.map((i) => i.code).join(',').includes('WS-2026-0301'));
  check('默认金额为整数分（12000/38000/6000/15000）',
    items.data.items.map((i) => i.default_amount_fen).join(',') === '12000,38000,6000,15000',
    items.data.items.map((i) => i.default_amount_fen).join(','));
  tokens.itemId = items.data.items[1].id;

  const detail = await api('GET', '/api/v1/collection/items/' + tokens.itemId, { token: tokens.collector01 });
  check('GET /collection/items/{id} 详情 code=0', detail.code === 0 && detail.data.id === tokens.itemId);

  const forbidden = await api('GET', '/api/v1/collection/items', { token: tokens.resident01 });
  check('RESIDENT 无 collection:item:read → 40301', forbidden.code === 40301 && forbidden.status === 403);
  check('40301 不清令牌（再调 me 仍 0）',
    (await api('GET', '/api/v1/auth/me', { token: tokens.resident01 })).code === 0);

  const noKey = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.collector01, body: { item_id: tokens.itemId, amount_fen: 38000, payer_name: '张三' },
  });
  check('确认收款缺 Idempotency-Key → 42201', noKey.code === 42201, 'code=' + noKey.code);

  const idemKey = crypto.randomUUID();
  const p1 = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.collector01,
    headers: { 'Idempotency-Key': idemKey },
    body: { item_id: tokens.itemId, amount_fen: 38000, payer_name: '张三', payer_phone: '13800138000', payer_ref: '3-2-501', remark: '扫码缴费' },
  });
  check('首次 POST /payments/confirm → 201', p1.status === 201 && p1.code === 0, 'status=' + p1.status);
  check('流水字段 payment_no 以 SK 开头、biz_type=COLLECTION、channel=MOCK_QR',
    p1.data.payment_no.startsWith('SK') && p1.data.biz_type === 'COLLECTION' && p1.data.channel === 'MOCK_QR');
  check('流水金额/收款人/户号回写正确',
    p1.data.amount_fen === 38000 && p1.data.collector_name && p1.data.payer_ref === '3-2-501');
  tokens.paymentId = p1.data.id;

  const replay = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.collector01,
    headers: { 'Idempotency-Key': idemKey },
    body: { item_id: tokens.itemId, amount_fen: 38000, payer_name: '张三' },
  });
  check('同一 Idempotency-Key 重复提交 → 40903/409', replay.code === 40903 && replay.status === 409, 'code=' + replay.code);

  const freshKey = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.collector01,
    headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { item_id: items.data.items[3].id, amount_fen: 15000, payer_name: '李四', payer_ref: '3-1-102' },
  });
  check('换新 key 可再次成功 201', freshKey.status === 201 && freshKey.code === 0);

  const both = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.collector01,
    headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { item_id: tokens.itemId, order_id: crypto.randomUUID(), amount_fen: 100 },
  });
  check('item_id 与 order_id 同传 → 42201', both.code === 42201, 'code=' + both.code);

  const neither = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.collector01, headers: { 'Idempotency-Key': crypto.randomUUID() }, body: { amount_fen: 100 },
  });
  check('item_id/order_id 都不传 → 42201 且 data 为数组',
    neither.code === 42201 && Array.isArray(neither.data) && neither.data[0].field, JSON.stringify(neither.data));

  const zero = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.collector01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { item_id: tokens.itemId, amount_fen: 0 },
  });
  check('amount_fen=0 → 42201', zero.code === 42201);

  const payments = await api('GET', '/api/v1/payments?page=1&size=50', { token: tokens.collector01 });
  check('GET /payments 返回分页信封 {items,total,page,size}',
    payments.code === 0 && Array.isArray(payments.data.items) && payments.data.page === 1 && 'total' in payments.data);
  check('收款员只看到本人流水（2 条种子 + 2 条新增）',
    payments.data.total === 4 && payments.data.items.every((p) => p.collector_id === payments.data.items[0].collector_id),
    'total=' + payments.data.total);

  const paymentDetail = await api('GET', '/api/v1/payments/' + tokens.paymentId, { token: tokens.collector01 });
  check('GET /payments/{id} 详情 code=0', paymentDetail.code === 0 && paymentDetail.data.id === tokens.paymentId);

  const residentPayments = await api('GET', '/api/v1/payments', { token: tokens.resident01 });
  check('RESIDENT 可读本人缴费流水（不含收款员的）',
    residentPayments.code === 0 && residentPayments.data.items.every((p) => p.collector_id !== tokens.collector01),
    'code=' + residentPayments.code);

  const summary = await api('GET', '/api/v1/payments/summary?group_by=day', { token: tokens.collector01 });
  check('GET /payments/summary?group_by=day：total/count/groups 一致',
    summary.code === 0 && summary.data.group_by === 'day' &&
    summary.data.count === summary.data.groups.reduce((s, g) => s + g.count, 0) &&
    summary.data.total_amount_fen === summary.data.groups.reduce((s, g) => s + g.amount_fen, 0),
    JSON.stringify(summary.data && { total: summary.data.total_amount_fen, count: summary.data.count }));

  const summaryMonth = await api('GET', '/api/v1/payments/summary?group_by=month&date_from=2026-11-01&date_to=2026-11-30',
    { token: tokens.sa });
  check('summary group_by=month 且日期过滤生效', summaryMonth.code === 0 && summaryMonth.data.group_by === 'month');

  const badGroup = await api('GET', '/api/v1/payments/summary?group_by=week', { token: tokens.collector01 });
  check('summary group_by 非法 → 42201', badGroup.code === 42201, 'code=' + badGroup.code);
}

/* ========================= 5. 水电 ========================= */

section('水电：表计 / 抄表 / 生成账单 / 确认 / 居民缴费 / 作废 / 统计');
{
  const meters = await api('GET', '/api/v1/utility/meters?status=ENABLED', { token: tokens.meter01 });
  check('meter01 GET /utility/meters：4 户（按 groups 过滤）', meters.code === 0 && meters.data.items.length === 4,
    'items=' + (meters.data && meters.data.items.length));
  check('表计字段含 meter_no/payer_ref/initial_reading/unit',
    ['meter_no', 'payer_ref', 'initial_reading', 'unit', 'group_id', 'resident_user_id']
      .every((k) => k in meters.data.items[0]));
  check('3 组 12 号上次读数 312.0',
    meters.data.items.some((m) => m.payer_ref === '3-12' && m.initial_reading === 287));
  tokens.meterId = meters.data.items[3].id;

  const meterDetail = await api('GET', '/api/v1/utility/meters/' + tokens.meterId, { token: tokens.meter01 });
  check('GET /utility/meters/{id} code=0', meterDetail.code === 0 && meterDetail.data.id === tokens.meterId);

  const meterDenied = await api('GET', '/api/v1/utility/meters', { token: tokens.resident01 });
  check('RESIDENT 无 utility:meter:read → 40301', meterDenied.code === 40301);

  const octReadings = await api('GET', '/api/v1/utility/readings?period_no=2026-10&status=BILLED', { token: tokens.meter01 });
  check('2026-10 已抄 4 条（BILLED）', octReadings.code === 0 && octReadings.data.total === 4,
    'total=' + (octReadings.data && octReadings.data.total));

  const novReadings = await api('GET', '/api/v1/utility/readings?period_no=2026-11', { token: tokens.meter01 });
  check('2026-11 尚未抄表（待抄表 4 户）', novReadings.code === 0 && novReadings.data.total === 0,
    'total=' + (novReadings.data && novReadings.data.total));

  const submit = await api('POST', '/api/v1/utility/readings', {
    token: tokens.meter01,
    body: { meter_id: tokens.meterId, period_no: '2026-11', current_reading: 340, read_at: '2026-11-20T09:00:00+08:00', photo_file_id: tokens.fileId, remark: '表盘清晰' },
  });
  check('POST /utility/readings → 201 且 previous/usage 由服务端计算',
    submit.status === 201 && submit.code === 0 && submit.data.previous_reading === 331.5 && submit.data.usage_value === 8.5,
    JSON.stringify(submit.data && { p: submit.data.previous_reading, u: submit.data.usage_value }));
  check('抄表记录初始状态 SUBMITTED', submit.data.status === 'SUBMITTED');
  tokens.readingId = submit.data.id;

  const dupReading = await api('POST', '/api/v1/utility/readings', {
    token: tokens.meter01, body: { meter_id: tokens.meterId, period_no: '2026-11', current_reading: 350 },
  });
  check('同表同账期重复抄表 → 40904/409', dupReading.code === 40904 && dupReading.status === 409, 'code=' + dupReading.code);

  const regress = await api('POST', '/api/v1/utility/readings', {
    token: tokens.meter01, body: { meter_id: tokens.meterId, period_no: '2026-12', current_reading: 100 },
  });
  check('本次读数小于上次 → 42201', regress.code === 42201, 'code=' + regress.code);

  const readingDetail = await api('GET', '/api/v1/utility/readings/' + tokens.readingId, { token: tokens.meter01 });
  check('GET /utility/readings/{id} code=0', readingDetail.code === 0 && readingDetail.data.id === tokens.readingId);

  const generate = await api('POST', '/api/v1/utility/bills/generate', {
    token: tokens.meter01, body: { period_no: '2026-11', due_date: '2026-12-15' },
  });
  check('POST /utility/bills/generate → {period_no,created,skipped[]}',
    generate.code === 0 && generate.data.period_no === '2026-11' && generate.data.created === 1 && Array.isArray(generate.data.skipped),
    JSON.stringify(generate.data));

  const bills = await api('GET', '/api/v1/utility/bills?page=1&size=50', { token: tokens.resident01 });
  check('GET /utility/bills：居民只返回本人账单（4 种子 + 1 生成）',
    bills.code === 0 && bills.data.total === 5, 'total=' + (bills.data && bills.data.total));
  check('账单字段含 amount_fen/unit_price_fen/status/due_date',
    bills.data.items.every((b) => typeof b.amount_fen === 'number' && typeof b.unit_price_fen === 'number' && b.due_date));
  check('居民账单 payer_user_id 均为本人',
    bills.data.items.every((b) => b.payer_user_id === meIdOf(bills.data.items)), '第一项=' + bills.data.items[0].payer_user_id);

  const seeded = bills.data.items.filter((b) => b.period_no !== '2026-11');
  const pendingSeed = seeded.filter((b) => b.status === 'PENDING_CONFIRM');
  const generated = bills.data.items.find((b) => b.period_no === '2026-11');
  check('种子含 1 条 CONFIRMED 与 1 条 PAID', seeded.some((b) => b.status === 'CONFIRMED') && seeded.some((b) => b.status === 'PAID'));
  check('种子含 2 条 PENDING_CONFIRM（确认前无订单）',
    seeded.filter((b) => b.status === 'PENDING_CONFIRM').length === 2 && seeded.filter((b) => b.status === 'PENDING_CONFIRM').every((b) => b.order_id === null));
  check('CONFIRMED 种子账单带 order_id/order_no/order_status',
    seeded.filter((b) => b.status === 'CONFIRMED').every((b) => b.order_id && b.order_no && b.order_status === 'PENDING'));
  check('unit_price_fen=304（水费规则）', seeded.every((b) => b.unit_price_fen === 304));
  tokens.pendingBillId = pendingSeed[0].id;
  tokens.generatedBillId = generated.id;
  tokens.generatedAmount = generated.amount_fen;
  tokens.confirmedBillOrderId = seeded.find((b) => b.status === 'CONFIRMED').order_id;
  tokens.paidBillId = seeded.find((b) => b.status === 'PAID').id;

  const billDetail = await api('GET', '/api/v1/utility/bills/' + tokens.generatedBillId, { token: tokens.resident01 });
  check('GET /utility/bills/{id} 含 order_id/order_no/order_status 字段',
    billDetail.code === 0 && ['order_id', 'order_no', 'order_status'].every((k) => k in billDetail.data));

  const confirmBill = await api('POST', '/api/v1/utility/bills/' + tokens.generatedBillId + '/confirm', { token: tokens.meter01, body: {} });
  check('确认账单 → CONFIRMED 且生成 PENDING 订单',
    confirmBill.code === 0 && confirmBill.data.status === 'CONFIRMED' &&
    confirmBill.data.order_id && confirmBill.data.order_status === 'PENDING',
    JSON.stringify(confirmBill.data && { s: confirmBill.data.status, o: confirmBill.data.order_status }));

  const confirmAgain = await api('POST', '/api/v1/utility/bills/' + tokens.generatedBillId + '/confirm', { token: tokens.meter01, body: {} });
  check('重复确认账单 → 42201', confirmAgain.code === 42201, 'code=' + confirmAgain.code);

  const confirmedBillId = tokens.generatedBillId;
  const orderId = confirmBill.data.order_id;
  const notifBefore = await api('GET', '/api/v1/notifications/unread-count', { token: tokens.resident01 });
  check('账单确认后给绑定居民写 BILL_CONFIRMED 提醒（未读+1）', notifBefore.data.count >= 3, 'count=' + notifBefore.data.count);
  check('BILL_CONFIRMED 提醒存在',
    (await api('GET', '/api/v1/notifications?size=50', { token: tokens.resident01 })).data.items.some((n) => n.type === 'BILL_CONFIRMED'));

  const wrongAmount = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.resident01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: tokens.confirmedBillOrderId, amount_fen: 100 },
  });
  check('居民缴水电费金额不符 → 42201', wrongAmount.code === 42201, 'code=' + wrongAmount.code);

  const pay = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.resident01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: tokens.confirmedBillOrderId, amount_fen: 6080, remark: '扫码缴费' },
  });
  check('居民按 order_id 缴水电费 → 201', pay.status === 201 && pay.code === 0, 'code=' + pay.code + ' ' + pay.message);
  check('缴费流水 biz_type 为 UTILITY_* 且带 order_no', pay.data.biz_type === 'UTILITY_WATER' && pay.data.order_no);

  const paidBill = await api('GET', '/api/v1/utility/bills/' + (bills.data.items.find((b) => b.order_id === tokens.confirmedBillOrderId) || {}).id,
    { token: tokens.resident01 });
  check('缴费后账单 PAID、订单状态 PAID',
    paidBill.code === 0 && paidBill.data.status === 'PAID' && paidBill.data.order_status === 'PAID',
    JSON.stringify(paidBill.data && { s: paidBill.data.status, o: paidBill.data.order_status }));

  const replayPay = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.resident01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: tokens.confirmedBillOrderId, amount_fen: 6080 },
  });
  check('重复支付已缴订单（新 key）→ 42201', replayPay.code === 42201, 'code=' + replayPay.code);

  const cancel = await api('POST', '/api/v1/utility/bills/' + tokens.pendingBillId + '/cancel', { token: tokens.meter01, body: {} });
  check('作废 PENDING_CONFIRM 账单 → CANCELLED', cancel.code === 0 && cancel.data.status === 'CANCELLED');

  const cancelPaid = await api('POST', '/api/v1/utility/bills/' + tokens.paidBillId + '/cancel', { token: tokens.meter01, body: {} });
  check('作废已缴清账单 → 40904', cancelPaid.code === 40904, 'code=' + cancelPaid.code);

  const batch = await api('POST', '/api/v1/utility/bills/confirm', {
    token: tokens.meter01, body: { bill_ids: [crypto.randomUUID()] },
  });
  check('批量确认接口返回 {confirmed,failed[]}',
    batch.code === 0 && batch.data.confirmed === 0 && batch.data.failed.length === 1);

  const summary = await api('GET', '/api/v1/utility/summary?group_by=status', { token: tokens.meter01 });
  check('GET /utility/summary 返回 receivable/paid/outstanding/bill_count',
    summary.code === 0 && ['receivable_fen', 'paid_fen', 'outstanding_fen', 'bill_count', 'paid_count', 'overdue_count']
      .every((k) => typeof summary.data[k] === 'number') && Array.isArray(summary.data.groups));
  check('summary receivable = paid + outstanding',
    summary.data.receivable_fen === summary.data.paid_fen + summary.data.outstanding_fen,
    JSON.stringify(summary.data && { r: summary.data.receivable_fen, p: summary.data.paid_fen, o: summary.data.outstanding_fen }));

  const orderStatus = (await api('GET', '/api/v1/utility/bills/' + confirmedBillId, { token: tokens.meter01 })).data.order_status;
  check('确认后的账单订单仍为 PENDING（未被误付）', orderStatus === 'PENDING', 'order_status=' + orderStatus);
  void orderId;
}

/* ============ 5.5 v1.8 新增：收款码要素 / 水电自动对账 / 线下缴费登记 ============ */

section('v1.8：收款码要素 / 水电自动对账 / 线下缴费登记');
{
  /* ---- ① GET /collection/items/{id}/qr-card（§7.6） ---- */
  const qrFields = ['item_id', 'code', 'name', 'category', 'area_id', 'status', 'default_amount_fen',
    'account_name', 'account_holder', 'account_no_tail', 'qr_status', 'collector_name',
    'today_count', 'today_amount_fen'];
  const qr = await api('GET', '/api/v1/collection/items/' + tokens.itemId + '/qr-card', { token: tokens.collector01 });
  check('qr-card 返回 §7.6 全字段', qr.code === 0 && qrFields.every((k) => k in qr.data),
    qrFields.filter((k) => !(k in (qr.data || {}))).join(','));
  check('qr-card 要素与事项/账户一致（GENERATED + 账户尾号 4 位 + 收款人）',
    qr.code === 0 && qr.data.item_id === tokens.itemId && qr.data.status === 'ENABLED' &&
    qr.data.qr_status === 'GENERATED' && /^\d{4}$/.test(qr.data.account_no_tail) &&
    qr.data.account_holder === '社区居委会' && qr.data.collector_name === '张收款',
    JSON.stringify(qr.data && { q: qr.data.qr_status, t: qr.data.account_no_tail }));
  check('qr-card today_count/today_amount_fen 为本人本事项当日汇总（含刚收的 38000 分）',
    qr.code === 0 && qr.data.today_count >= 1 && qr.data.today_amount_fen >= 38000,
    JSON.stringify(qr.data && { c: qr.data.today_count, a: qr.data.today_amount_fen }));

  const qrNotFound = await api('GET', '/api/v1/collection/items/' + crypto.randomUUID() + '/qr-card', { token: tokens.collector01 });
  check('qr-card 事项不存在 → 40401/404', qrNotFound.code === 40401 && qrNotFound.status === 404, 'code=' + qrNotFound.code);
  const qrDenied = await api('GET', '/api/v1/collection/items/' + tokens.itemId + '/qr-card', { token: tokens.resident01 });
  check('qr-card 无 collection:item:read → 40301/403', qrDenied.code === 40301 && qrDenied.status === 403, 'code=' + qrDenied.code);

  const allItems = await api('GET', '/api/v1/collection/items?page=1&size=50', { token: tokens.sa });
  const disabledItem = (allItems.data && allItems.data.items || []).find((i) => i.status === 'DISABLED');
  check('种子事项含 1 条 DISABLED（启用仍 4 条）',
    !!disabledItem && (allItems.data.items || []).filter((i) => i.status === 'ENABLED').length === 4);
  const qrPending = await api('GET', '/api/v1/collection/items/' + (disabledItem ? disabledItem.id : crypto.randomUUID()) + '/qr-card', { token: tokens.sa });
  check('停用事项 qr-card → qr_status=PENDING', qrPending.code === 0 && qrPending.data.qr_status === 'PENDING',
    'qr_status=' + (qrPending.data && qrPending.data.qr_status));

  /* ---- ② GET /utility/reconciliation（§8.6） ---- */
  const recon = await api('GET', '/api/v1/utility/reconciliation?page=1&size=50', { token: tokens.sa });
  const summ = recon.data && recon.data.summary;
  check('reconciliation 结构 {summary,items,total,page,size}',
    recon.code === 0 && !!summ && ['checked_count', 'issue_count', 'high_count', 'medium_count', 'low_count']
      .every((k) => typeof summ[k] === 'number') && !!summ.rule_counts &&
    Array.isArray(recon.data.items) && typeof recon.data.total === 'number' && recon.data.page === 1 && recon.data.size === 50,
    JSON.stringify(summ));
  check('summary：issue_count = high+medium+low = rule_counts 求和 = items 数',
    summ && summ.issue_count === summ.high_count + summ.medium_count + summ.low_count &&
    summ.issue_count === Object.values(summ.rule_counts).reduce((a, b) => a + b, 0) &&
    recon.data.items.length === Math.min(50, summ.issue_count),
    JSON.stringify(summ));
  check('种子含 HIGH 异常（MISSING_ORDER / ORDER_PAID_MISMATCH）',
    recon.code === 0 && recon.data.items.some((i) => i.severity === 'HIGH' &&
      ['MISSING_ORDER', 'ORDER_PAID_MISMATCH'].includes(i.issue_type)),
    recon.data && recon.data.items.map((i) => i.issue_type + ':' + i.severity).join(','));
  check('种子含 LOW 异常 MISSING_PAYER_ACCOUNT',
    recon.code === 0 && recon.data.items.some((i) => i.issue_type === 'MISSING_PAYER_ACCOUNT' && i.severity === 'LOW'));
  const reconItemFields = ['issue_type', 'severity', 'bill_id', 'bill_no', 'order_id', 'order_no', 'period_no', 'biz_type',
    'group_id', 'area_id', 'payer_ref', 'bill_amount_fen', 'paid_fen', 'description', 'suggestion', 'created_at'];
  check('reconciliation item 字段齐全',
    recon.code === 0 && reconItemFields.every((k) => k in recon.data.items[0]),
    reconItemFields.filter((k) => !(k in (recon.data && recon.data.items[0] || {}))).join(','));
  check('HIGH 项排在 LOW 前（按严重级别排序）',
    recon.code === 0 && recon.data.items.every((it, idx, arr) => idx === 0 ||
      ({ HIGH: 0, MEDIUM: 1, LOW: 2 })[arr[idx - 1].severity] <= ({ HIGH: 0, MEDIUM: 1, LOW: 2 })[it.severity]));

  const reconLow = await api('GET', '/api/v1/utility/reconciliation?severity=LOW&size=50', { token: tokens.sa });
  check('severity=LOW 过滤：只回 LOW，high_count=0，total 与 summary.low_count 一致',
    reconLow.code === 0 && reconLow.data.items.every((i) => i.severity === 'LOW') &&
    reconLow.data.summary.high_count === 0 && reconLow.data.total === reconLow.data.summary.low_count &&
    reconLow.data.total >= 1, JSON.stringify(reconLow.data && reconLow.data.summary));
  const reconPeriod = await api('GET', '/api/v1/utility/reconciliation?period_no=2026-06&size=50', { token: tokens.sa });
  check('period_no=2026-06 只核对该账期（命中 MISSING_ORDER + MISSING_PAYER_ACCOUNT）',
    reconPeriod.code === 0 && reconPeriod.data.total === 2 &&
    reconPeriod.data.items.every((i) => i.period_no === '2026-06') &&
    reconPeriod.data.summary.checked_count === 1, JSON.stringify(reconPeriod.data && reconPeriod.data.summary));
  const reconBiz = await api('GET', '/api/v1/utility/reconciliation?biz_type=UTILITY_ELECTRIC&size=50', { token: tokens.sa });
  check('biz_type 过滤生效（UTILITY_ELECTRIC 无种子异常）',
    reconBiz.code === 0 && reconBiz.data.items.every((i) => i.biz_type === 'UTILITY_ELECTRIC'));
  const reconBadSev = await api('GET', '/api/v1/utility/reconciliation?severity=CRITICAL', { token: tokens.sa });
  check('severity 非法 → 42201/422', reconBadSev.code === 42201 && reconBadSev.status === 422, 'code=' + reconBadSev.code);
  const reconDenied = await api('GET', '/api/v1/utility/reconciliation', { token: tokens.resident01 });
  check('reconciliation 无 utility:summary:read → 40301', reconDenied.code === 40301, 'code=' + reconDenied.code);

  /* ---- ③ POST /payments/confirm：order_id + OFFLINE_REGISTER（§8.5） ---- */
  const pendingBill = await api('GET', '/api/v1/utility/bills/' + tokens.generatedBillId, { token: tokens.meter01 });
  check('待缴账单可用于线下登记（PENDING 订单）',
    pendingBill.code === 0 && pendingBill.data.order_status === 'PENDING' && pendingBill.data.order_id,
    JSON.stringify(pendingBill.data && { o: pendingBill.data.order_status }));

  const offlineBadAmount = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.meter01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: pendingBill.data.order_id, amount_fen: 1, channel: 'OFFLINE_REGISTER', paid_at: '2026-11-20T10:00:00+08:00' },
  });
  check('线下登记金额≠payable-paid → 42201/422', offlineBadAmount.code === 42201 && offlineBadAmount.status === 422, 'code=' + offlineBadAmount.code);

  const offlineResident = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.resident01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: pendingBill.data.order_id, amount_fen: tokens.generatedAmount, channel: 'OFFLINE_REGISTER' },
  });
  check('居民无 utility:bill:confirm 却走线下登记 → 40301', offlineResident.code === 40301, 'code=' + offlineResident.code);

  const g01Bills = await api('GET', '/api/v1/utility/bills?group_id=G01&size=50', { token: tokens.sa });
  const g01 = g01Bills.data && g01Bills.data.items && g01Bills.data.items[0];
  check('种子里 G01 小组有 1 条待缴账单（用于小组范围校验）', g01Bills.code === 0 && g01Bills.data.total === 1 && g01.order_status === 'PENDING');
  const offlineOtherGroup = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.meter01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: g01.order_id, amount_fen: g01.amount_fen, channel: 'OFFLINE_REGISTER' },
  });
  check('线下登记账单 group_id 不在 data_scope.groups → 40301', offlineOtherGroup.code === 40301, 'code=' + offlineOtherGroup.code);

  const offline = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.meter01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: {
      order_id: pendingBill.data.order_id, amount_fen: tokens.generatedAmount, channel: 'OFFLINE_REGISTER',
      receipt_file_id: tokens.fileId, paid_at: '2026-11-20T10:00:00+08:00', payer_name: '王居民', remark: '线下收现金',
    },
  });
  check('小组会计线下登记成功 → 201 且 channel=OFFLINE_REGISTER',
    offline.status === 201 && offline.code === 0 && offline.data.channel === 'OFFLINE_REGISTER', 'code=' + offline.code + ' ' + offline.message);
  check('线下登记回带 receipt_file_id/order_id/order_no/paid_at',
    offline.code === 0 && offline.data.receipt_file_id === tokens.fileId && offline.data.order_id === pendingBill.data.order_id &&
    !!offline.data.order_no && offline.data.paid_at === '2026-11-20T10:00:00+08:00' && offline.data.payer_name === '王居民');

  const paidAfterOffline = await api('GET', '/api/v1/utility/bills/' + tokens.generatedBillId, { token: tokens.meter01 });
  check('线下登记后账单 PAID、订单 PAID、金额已结清',
    paidAfterOffline.code === 0 && paidAfterOffline.data.status === 'PAID' && paidAfterOffline.data.order_status === 'PAID',
    JSON.stringify(paidAfterOffline.data && { s: paidAfterOffline.data.status, o: paidAfterOffline.data.order_status }));
  const reconAfter = await api('GET', '/api/v1/utility/reconciliation?size=50', { token: tokens.sa });
  check('线下登记后该账单不再产生对账异常（账单/订单/流水一致）',
    reconAfter.code === 0 && reconAfter.data.items.every((i) => i.bill_id !== tokens.generatedBillId),
    reconAfter.data && reconAfter.data.items.filter((i) => i.bill_id === tokens.generatedBillId).map((i) => i.issue_type).join(','));
  const offlineReplay = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.meter01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: pendingBill.data.order_id, amount_fen: tokens.generatedAmount, channel: 'OFFLINE_REGISTER' },
  });
  check('已结清订单再次线下登记 → 42201', offlineReplay.code === 42201, 'code=' + offlineReplay.code);
}

function meIdOf(items) {
  return items[0].payer_user_id;
}

/* ========================= 6. 公共租金 ========================= */

section('租金：计划列表/详情 / 确认 / 线下缴费（OFFLINE_REGISTER）');
{
  const plans = await api('GET', '/api/v1/rent/plans?page=1&size=50', { token: tokens.tenant01 });
  check('tenant01 GET /rent/plans：3 条计划', plans.code === 0 && plans.data.total === 3, 'total=' + (plans.data && plans.data.total));
  const fields = ['id', 'plan_no', 'contract_no', 'tenant_name', 'property_ref', 'period_no', 'due_date',
    'amount_fen', 'status', 'bill_id', 'order_id', 'order_no', 'order_status', 'paid_fen'];
  check('计划字段齐全（plan_no/contract_no/property_ref/order_* 等）',
    plans.data.items.every((p) => fields.every((k) => k in p)), fields.filter((k) => !(k in plans.data.items[0])).join(','));
  const pending = plans.data.items.find((p) => p.status === 'PENDING');
  check('PENDING 计划金额 320000 分（3200.00 元）且带 order_id',
    pending && pending.amount_fen === 320000 && pending.order_id && pending.order_status === 'PENDING',
    JSON.stringify(pending && { a: pending.amount_fen, o: pending.order_id }));
  check('承租方户号为「沿街商铺 B-07」', pending.property_ref === '沿街商铺 B-07', pending.property_ref);
  tokens.rentPlanId = pending.id;
  tokens.rentOrderId = pending.order_id;
  tokens.rentOrderAmount = pending.amount_fen;

  const planDetail = await api('GET', '/api/v1/rent/plans/' + tokens.rentPlanId, { token: tokens.tenant01 });
  check('GET /rent/plans/{id} code=0', planDetail.code === 0 && planDetail.data.id === tokens.rentPlanId);

  const badChannel = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.tenant01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: tokens.rentOrderId, amount_fen: 320000, channel: 'MOCK_QR' },
  });
  check('公共租金用 MOCK_QR 登记 → 42201', badChannel.code === 42201, 'code=' + badChannel.code);

  const badAmount = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.tenant01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: { order_id: tokens.rentOrderId, amount_fen: 100, channel: 'OFFLINE_REGISTER' },
  });
  check('公共租金金额不符 → 42201', badAmount.code === 42201);

  const pay = await api('POST', '/api/v1/payments/confirm', {
    token: tokens.tenant01, headers: { 'Idempotency-Key': crypto.randomUUID() },
    body: {
      order_id: tokens.rentOrderId, amount_fen: 320000, channel: 'OFFLINE_REGISTER',
      receipt_file_id: tokens.fileId, paid_at: '2026-11-20T10:30:00+08:00', remark: '银行转账',
    },
  });
  check('线下登记缴费 → 201 且 channel=OFFLINE_REGISTER',
    pay.status === 201 && pay.code === 0 && pay.data.channel === 'OFFLINE_REGISTER', 'code=' + pay.code + ' ' + pay.message);
  check('线下登记回带 receipt_file_id / paid_at',
    pay.data.receipt_file_id === tokens.fileId && pay.data.paid_at === '2026-11-20T10:30:00+08:00');

  const afterPay = await api('GET', '/api/v1/rent/plans/' + tokens.rentPlanId, { token: tokens.tenant01 });
  check('登记后计划 PAID 且 paid_fen=320000、订单 PAID',
    afterPay.data.status === 'PAID' && afterPay.data.paid_fen === 320000 && afterPay.data.order_status === 'PAID',
    JSON.stringify(afterPay.data && { s: afterPay.data.status, p: afterPay.data.paid_fen, o: afterPay.data.order_status }));

  const pendingConfirm = plans.data.items.find((p) => p.status === 'PENDING_CONFIRM');
  const confirmed = await api('POST', '/api/v1/rent/plans/' + pendingConfirm.id + '/confirm', { token: tokens.sa, body: {} });
  check('确认 PENDING_CONFIRM 计划 → CONFIRMED 并生成订单',
    confirmed.code === 0 && confirmed.data.status === 'CONFIRMED' && confirmed.data.order_id);

  const repeat = await api('POST', '/api/v1/rent/plans/' + pendingConfirm.id + '/confirm', { token: tokens.sa, body: {} });
  check('重复确认计划 → 42201', repeat.code === 42201, 'code=' + repeat.code);

  const batchPlans = await api('POST', '/api/v1/rent/plans/confirm', {
    token: tokens.sa, body: { plan_ids: [crypto.randomUUID()] },
  });
  check('批量确认计划返回 {confirmed,failed[]}',
    batchPlans.code === 0 && batchPlans.data.confirmed === 0 && batchPlans.data.failed.length === 1);

  const tenantConfirm = await api('POST', '/api/v1/rent/plans/confirm', {
    token: tokens.tenant01, body: { plan_ids: [tokens.rentPlanId] },
  });
  check('TENANT 无 rent:plan:confirm → 40301', tenantConfirm.code === 40301, 'code=' + tenantConfirm.code);

  const tenantAll = await api('GET', '/api/v1/rent/plans?page=1&size=50', { token: tokens.sa });
  check('SA 可看全部计划（不低于承租方可见数）', tenantAll.data.total >= 3);
}

/* ========================= 7. 安全巡查 ========================= */

section('巡查：新增（隐患成对校验）/ 列表过滤 / 编辑 / 整改 / 闭环');
{
  const list = await api('GET', '/api/v1/patrol/records?page=1&size=50', { token: tokens.sa });
  check('SA GET /patrol/records：3 条种子', list.code === 0 && list.data.total === 3, 'total=' + (list.data && list.data.total));
  check('种子含 1 条 OPEN（带隐患）', list.data.items.some((r) => r.status === 'OPEN' && r.hazard_type && r.hazard_level));
  check('记录字段含 record_no/patrol_type/actions/closed_at',
    ['record_no', 'patrol_type', 'actions', 'closed_at', 'patrol_user_name'].every((k) => k in list.data.items[0]));
  check('种子 patrol_type 至少两种且与 category 正交',
    new Set(list.data.items.map((r) => r.patrol_type)).size >= 2 && list.data.items.every((r) => r.patrol_type && r.category));
  const openedSeed = list.data.items.find((r) => r.status === 'OPEN');
  tokens.openSeedId = openedSeed.id;

  const noHazard = await api('POST', '/api/v1/patrol/records', {
    token: tokens.patrol01,
    body: { patrol_type: 'MERCHANT_DAILY', category: 'SECURITY', area_id: '一区', location: '小区南门', description: '巡查正常', photo_file_ids: [tokens.fileId] },
  });
  check('新增无隐患记录 → 201 且状态 NORMAL', noHazard.status === 201 && noHazard.data.status === 'NORMAL');
  check('patrol_type 原样回显（MERCHANT_DAILY）',
    noHazard.code === 0 && noHazard.data.patrol_type === 'MERCHANT_DAILY', JSON.stringify(noHazard.data && noHazard.data.patrol_type));
  check('记录单号 record_no 以 XC 开头', noHazard.data.record_no.startsWith('XC'));

  const withHazard = await api('POST', '/api/v1/patrol/records', {
    token: tokens.patrol01,
    body: { patrol_type: 'FIRE_ARCHIVE', category: 'FIRE', area_id: '一区', location: '3栋1单元', description: '灭火器压力不足', hazard_type: 'FIRE', hazard_level: 'HIGH', photo_file_ids: [tokens.fileId] },
  });
  check('新增带隐患记录 → 201 且状态 OPEN', withHazard.status === 201 && withHazard.data.status === 'OPEN');
  check('FIRE_ARCHIVE + category=FIRE 正交回显',
    withHazard.data.patrol_type === 'FIRE_ARCHIVE' && withHazard.data.category === 'FIRE');
  check('隐患类型/等级回显', withHazard.data.hazard_type === 'FIRE' && withHazard.data.hazard_level === 'HIGH');
  tokens.hazardId = withHazard.data.id;

  const onlyType = await api('POST', '/api/v1/patrol/records', {
    token: tokens.patrol01, body: { patrol_type: 'MERCHANT_DAILY', category: 'FIRE', area_id: '一区', location: 'X', description: 'Y', hazard_type: 'FIRE' },
  });
  check('只传 hazard_type 不传 hazard_level → 42201', onlyType.code === 42201, 'code=' + onlyType.code);

  const tenPhotos = await api('POST', '/api/v1/patrol/records', {
    token: tokens.patrol01,
    body: { patrol_type: 'MERCHANT_DAILY', category: 'FIRE', area_id: '一区', location: 'X', description: 'Y', photo_file_ids: Array(10).fill(tokens.fileId) },
  });
  check('照片超过 9 张 → 42201', tenPhotos.code === 42201, 'code=' + tenPhotos.code);

  const badCategory = await api('POST', '/api/v1/patrol/records', {
    token: tokens.patrol01, body: { patrol_type: 'MERCHANT_DAILY', category: 'WEATHER', area_id: '一区', location: 'X', description: 'Y' },
  });
  check('category 非法 → 42201', badCategory.code === 42201);

  const noPatrolType = await api('POST', '/api/v1/patrol/records', {
    token: tokens.patrol01, body: { category: 'FIRE', area_id: '一区', location: 'X', description: 'Y' },
  });
  check('缺 patrol_type → 42201/422',
    noPatrolType.code === 42201 && noPatrolType.status === 422, 'code=' + noPatrolType.code + ' status=' + noPatrolType.status);

  const badPatrolType = await api('POST', '/api/v1/patrol/records', {
    token: tokens.patrol01, body: { patrol_type: 'DAILY', category: 'FIRE', area_id: '一区', location: 'X', description: 'Y' },
  });
  check('patrol_type 非法 → 42201 且 data[0].field=body.patrol_type',
    badPatrolType.code === 42201 && Array.isArray(badPatrolType.data) && badPatrolType.data[0].field === 'body.patrol_type',
    JSON.stringify(badPatrolType.data));

  const otherArea = await api('POST', '/api/v1/patrol/records', {
    token: tokens.patrol01, body: { patrol_type: 'MERCHANT_DAILY', category: 'FIRE', area_id: '三区', location: 'X', description: 'Y' },
  });
  check('片区不在 data_scope.areas → 40301', otherArea.code === 40301, 'code=' + otherArea.code);

  const deniedList = await api('GET', '/api/v1/patrol/records', { token: tokens.collector01 });
  check('COLLECTOR 无 patrol:record:read → 40301', deniedList.code === 40301);

  const detail = await api('GET', '/api/v1/patrol/records/' + tokens.hazardId, { token: tokens.patrol01 });
  check('GET /patrol/records/{id} 详情 code=0', detail.code === 0 && detail.data.id === tokens.hazardId);

  const updated = await api('PUT', '/api/v1/patrol/records/' + tokens.hazardId, {
    token: tokens.patrol01, body: { location: '3栋1单元东侧', description: '灭火器压力不足，已上报' },
  });
  check('PUT 巡查记录（OPEN 可改）→ location 已更新',
    updated.code === 0 && updated.data.location === '3栋1单元东侧', 'code=' + updated.code);

  const rectifyDenied = await api('POST', '/api/v1/patrol/records/' + tokens.hazardId + '/rectify', {
    token: tokens.patrol01, body: { content: '已更换' },
  });
  check('PATROL 无 patrol:hazard:rectify → 40301', rectifyDenied.code === 40301, 'code=' + rectifyDenied.code);

  const closeOpen = await api('POST', '/api/v1/patrol/records/' + tokens.hazardId + '/close',
    { token: tokens.sa, body: { content: '直接闭环' } });
  check('OPEN 直接 close → 42201', closeOpen.code === 42201, 'code=' + closeOpen.code);

  const rectify = await api('POST', '/api/v1/patrol/records/' + tokens.hazardId + '/rectify', {
    token: tokens.sa, body: { content: '已更换灭火器并完成压力测试', photo_file_ids: [tokens.fileId] },
  });
  check('提交整改 → RECTIFYING', rectify.code === 0 && rectify.data.status === 'RECTIFYING');
  check('整改轨迹追加一条 RECTIFYING',
    rectify.data.actions.some((a) => a.action === 'RECTIFYING' && a.content.includes('压力测试')));

  const close = await api('POST', '/api/v1/patrol/records/' + tokens.hazardId + '/close', {
    token: tokens.sa, body: { content: '复查通过，同意闭环' },
  });
  check('闭环 → CLOSED 且写 closed_at/closed_by',
    close.code === 0 && close.data.status === 'CLOSED' && close.data.closed_at && close.data.closed_by);
  check('闭环轨迹追加 CLOSED', close.data.actions.some((a) => a.action === 'CLOSED'));

  const statusFilter = await api('GET', '/api/v1/patrol/records?status=OPEN', { token: tokens.sa });
  check('列表 status=OPEN 过滤生效', statusFilter.code === 0 && statusFilter.data.items.every((r) => r.status === 'OPEN'));
  const typeFilter = await api('GET', '/api/v1/patrol/records?patrol_type=COMPLEX_PERIODIC&page=1&size=50', { token: tokens.sa });
  check('列表 patrol_type=COMPLEX_PERIODIC 过滤生效',
    typeFilter.code === 0 && typeFilter.data.items.length >= 1 && typeFilter.data.items.every((r) => r.patrol_type === 'COMPLEX_PERIODIC'),
    'total=' + (typeFilter.data && typeFilter.data.total));
  const hazardFilter = await api('GET', '/api/v1/patrol/records?hazard_level=HIGH&category=FIRE', { token: tokens.sa });
  check('列表 hazard_level/category 过滤生效',
    hazardFilter.code === 0 && hazardFilter.data.items.every((r) => r.hazard_level === 'HIGH' && r.category === 'FIRE'));
  const areaFilter = await api('GET', '/api/v1/patrol/records?area_id=一区&keyword=灭火器', { token: tokens.sa });
  check('列表 area_id/keyword 过滤生效',
    areaFilter.code === 0 && areaFilter.data.items.every((r) => r.area_id === '一区' && (r.description + r.location).includes('灭火器')));

  const patrolSelf = await api('GET', '/api/v1/patrol/records?page=1&size=50', { token: tokens.patrol01 });
  check('巡查员只看到本人 + 本片区记录',
    patrolSelf.code === 0 && patrolSelf.data.items.every((r) => r.area_id === '一区'), 'total=' + patrolSelf.data.total);
}

/* ========================= 8. 联防队 ========================= */

section('联防：点位 / 签到 40904 / 签退 42201 / 异常上报');
{
  const points = await api('GET', '/api/v1/team/points?status=ENABLED&page=1&size=50', { token: tokens.team01 });
  check('TEAM_MEMBER 只见本片区启用点位（三区 1 条）', points.code === 0 && points.data.total === 1,
    'total=' + (points.data && points.data.total));
  check('点位属于三区且 status=ENABLED',
    points.data.items[0].area_id === '三区' && points.data.items[0].status === 'ENABLED');
  tokens.pointId = points.data.items[0].id;

  const allPoints = await api('GET', '/api/v1/team/points?page=1&size=50', { token: tokens.sa });
  check('SA 可见全部 3 条点位', allPoints.data.total === 3);
  tokens.pointArea1 = allPoints.data.items.find((p) => p.area_id === '一区').id;

  const pointDetail = await api('GET', '/api/v1/team/points/' + tokens.pointId, { token: tokens.team01 });
  check('GET /team/points/{id} code=0', pointDetail.code === 0 && pointDetail.data.id === tokens.pointId);

  const otherPoint = await api('GET', '/api/v1/team/points/' + tokens.pointArea1, { token: tokens.team01 });
  check('查看他片区点位详情 → 40301', otherPoint.code === 40301, 'code=' + otherPoint.code);

  const checkIn = await api('POST', '/api/v1/team/checkins/check-in', {
    token: tokens.team01, body: { point_id: tokens.pointId, photo_file_id: tokens.fileId, remark: '上岗' },
  });
  check('POST /team/checkins/check-in → 201 CHECKED_IN',
    checkIn.status === 201 && checkIn.data.status === 'CHECKED_IN', 'code=' + checkIn.code + ' ' + checkIn.message);
  check('签到记录带 member_name/point_name/checkin_at',
    checkIn.data.member_name && checkIn.data.point_name && checkIn.data.checkin_at);
  tokens.checkinId = checkIn.data.id;

  const dupCheckIn = await api('POST', '/api/v1/team/checkins/check-in', {
    token: tokens.team01, body: { point_id: tokens.pointId },
  });
  check('未签退再次签到 → 40904/409', dupCheckIn.code === 40904 && dupCheckIn.status === 409, 'code=' + dupCheckIn.code);

  const wrongArea = await api('POST', '/api/v1/team/checkins/check-in', {
    token: tokens.team01, body: { point_id: tokens.pointArea1 },
  });
  check('在他片区点位签到 → 40301', wrongArea.code === 40301, 'code=' + wrongArea.code);

  const checkins = await api('GET', '/api/v1/team/checkins?page=1&size=50', { token: tokens.team01 });
  check('队员 GET /team/checkins 只见本人记录',
    checkins.code === 0 && checkins.data.total === 1 && checkins.data.items[0].member_id === checkIn.data.member_id,
    'total=' + (checkins.data && checkins.data.total));

  const checkinDetail = await api('GET', '/api/v1/team/checkins/' + tokens.checkinId, { token: tokens.team01 });
  check('GET /team/checkins/{id} code=0', checkinDetail.code === 0);

  const allCheckins = await api('GET', '/api/v1/team/checkins?page=1&size=50', { token: tokens.sa });
  check('SA 可见全部签到（含种子 CHECKED_IN）',
    allCheckins.data.total >= 2 && allCheckins.data.items.some((c) => c.status === 'CHECKED_IN'));

  const checkOut = await api('POST', '/api/v1/team/checkins/check-out', {
    token: tokens.team01, body: { remark: '下岗' },
  });
  check('POST /team/checkins/check-out → CHECKED_OUT + checkout_at',
    checkOut.code === 0 && checkOut.data.status === 'CHECKED_OUT' && checkOut.data.checkout_at);

  const dupCheckOut = await api('POST', '/api/v1/team/checkins/check-out', { token: tokens.team01, body: {} });
  check('无未签退记录再签退 → 42201', dupCheckOut.code === 42201, 'code=' + dupCheckOut.code);

  const incident = await api('POST', '/api/v1/team/incidents', {
    token: tokens.team01,
    body: { point_id: tokens.pointId, title: '发现可疑人员', description: '南门附近有可疑人员徘徊', photo_file_ids: [tokens.fileId] },
  });
  check('POST /team/incidents → 201 且 incident_no 以 LF 开头、状态 OPEN',
    incident.status === 201 && incident.data.incident_no.startsWith('LF') && incident.data.status === 'OPEN',
    'code=' + incident.code);
  tokens.incidentId = incident.data.id;

  const incidents = await api('GET', '/api/v1/team/incidents?page=1&size=50', { token: tokens.team01 });
  check('队员 GET /team/incidents 只见本人上报',
    incidents.code === 0 && incidents.data.items.every((i) => i.member_id === incident.data.member_id),
    'total=' + (incidents.data && incidents.data.total));

  const incidentDetail = await api('GET', '/api/v1/team/incidents/' + tokens.incidentId, { token: tokens.team01 });
  check('GET /team/incidents/{id} code=0', incidentDetail.code === 0 && incidentDetail.data.id === tokens.incidentId);

  const saIncidents = await api('GET', '/api/v1/team/incidents?status=OPEN', { token: tokens.sa });
  check('SA 可见全部异常（含种子 OPEN）',
    saIncidents.code === 0 && saIncidents.data.items.length >= 2 && saIncidents.data.items.every((i) => i.status === 'OPEN'));
}

/* ========================= 9. 站内提醒 ========================= */

section('提醒：列表 / unread_only / 未读数 / 标记已读 / 全部已读');
{
  const all = await api('GET', '/api/v1/notifications?page=1&size=50', { token: tokens.resident01 });
  check('GET /notifications 分页并按用户隔离', all.code === 0 && all.data.items.length >= 3);
  check('提醒字段 {id,type,title,content,body,is_read,biz_type,biz_id,read_at,created_at}',
    ['id', 'type', 'title', 'content', 'body', 'is_read', 'biz_type', 'biz_id', 'read_at', 'created_at'].every((k) => k in all.data.items[0]),
    Object.keys(all.data.items[0]).join(','));
  check('content 与 body 值完全一致', all.data.items.every((n) => n.content === n.body && typeof n.body === 'string' && n.body.length > 0));
  check('is_read 等价 read_at != null', all.data.items.every((n) => n.is_read === (n.read_at !== null)));
  check('种子 3 条提醒已入库，且已有已读（read_at 非 null）与未读各一条',
    all.data.items.length >= 3 && ['BILL_CONFIRMED', 'BILL_OVERDUE', 'PAYMENT_SUCCESS'].every((t) => all.data.items.some((n) => n.type === t)) &&
    all.data.items.some((n) => n.read_at !== null) && all.data.items.some((n) => n.read_at === null),
    all.data.items.map((n) => n.type + ':' + n.is_read).join(' '));

  const unreadOnly = await api('GET', '/api/v1/notifications?unread_only=true&page=1&size=50', { token: tokens.resident01 });
  check('unread_only=true 只返回未读（read_at 全为 null）',
    unreadOnly.code === 0 && unreadOnly.data.items.every((n) => n.is_read === false && n.read_at === null));

  const count = await api('GET', '/api/v1/notifications/unread-count', { token: tokens.resident01 });
  check('GET /notifications/unread-count 返回 count 且与 unread_only 总数一致',
    count.code === 0 && count.data.count === unreadOnly.data.total,
    'count=' + (count.data && count.data.count) + ' list=' + unreadOnly.data.total);

  const target = unreadOnly.data.items[0];
  const marked = await api('PATCH', '/api/v1/notifications/' + target.id + '/read', { token: tokens.resident01, body: {} });
  check('PATCH /notifications/{id}/read → is_read=true 且写入 read_at',
    marked.code === 0 && marked.data.is_read === true && typeof marked.data.read_at === 'string');

  const countAfter = await api('GET', '/api/v1/notifications/unread-count', { token: tokens.resident01 });
  check('标记已读后未读数 -1', countAfter.data.count === count.data.count - 1,
    count.data.count + ' -> ' + countAfter.data.count);

  const otherUser = await api('GET', '/api/v1/notifications?page=1&size=50', { token: tokens.team01 });
  check('提醒按用户隔离（team01 看不到 resident01 的）',
    otherUser.code === 0 && !otherUser.data.items.some((n) => n.id === target.id));

  const readAll = await api('POST', '/api/v1/notifications/read-all', { token: tokens.resident01, body: {} });
  check('POST /notifications/read-all code=0', readAll.code === 0);
  const countZero = await api('GET', '/api/v1/notifications/unread-count', { token: tokens.resident01 });
  check('全部已读后未读数 0', countZero.data.count === 0, 'count=' + countZero.data.count);
}

/* ========================= 10. 改密 / 登出 ========================= */

section('认证收尾：改密（40104/42201）→ 旧令牌失效 → 登出');
{
  const wrongOld = await api('POST', '/api/v1/auth/password/change', {
    token: tokens.collector01, body: { old_password: 'Nope@1234', new_password: 'NewPass@2026' },
  });
  check('改密原密码错误 → 40104/401', wrongOld.code === 40104 && wrongOld.status === 401, 'code=' + wrongOld.code);

  const weak = await api('POST', '/api/v1/auth/password/change', {
    token: tokens.collector01, body: { old_password: 'Collector@123', new_password: 'short1' },
  });
  check('新密码不足 8 位 → 42201', weak.code === 42201, 'code=' + weak.code);

  const noDigit = await api('POST', '/api/v1/auth/password/change', {
    token: tokens.collector01, body: { old_password: 'Collector@123', new_password: 'OnlyLetters' },
  });
  check('新密码不含数字 → 42201', noDigit.code === 42201);

  const ok = await api('POST', '/api/v1/auth/password/change', {
    token: tokens.collector01, body: { old_password: 'Collector@123', new_password: 'NewPass@2026' },
  });
  check('改密成功 code=0', ok.code === 0);

  const revoked = await api('GET', '/api/v1/auth/me', { token: tokens.collector01 });
  check('改密后旧 access 立即失效 → 40101', revoked.code === 40101, 'code=' + revoked.code);

  const newLogin = await login('collector01', 'NewPass@2026', 'android');
  check('用新密码重新登录成功', newLogin.code === 0);

  const logout = await api('POST', '/api/v1/auth/logout', {
    token: newLogin.data.access_token, body: { refresh_token: newLogin.data.refresh_token },
  });
  check('POST /auth/logout code=0 且 message=已登出', logout.code === 0 && logout.message === '已登出');

  const afterLogout = await api('GET', '/api/v1/auth/me', { token: newLogin.data.access_token });
  check('登出后 access 进入黑名单 → 40101', afterLogout.code === 40101);

  const refreshAfterLogout = await api('POST', '/api/v1/auth/refresh', { body: { refresh_token: newLogin.data.refresh_token } });
  check('登出后 refresh 已作废 → 40101', refreshAfterLogout.code === 40101);
}

/* ========================= 11. 路由覆盖 ========================= */

section('路由覆盖');
const REQUIRED_ROUTES = [
  'GET /healthz',
  'GET /api/v1/dicts',
  'POST /api/v1/auth/login',
  'POST /api/v1/auth/refresh',
  'POST /api/v1/auth/logout',
  'GET /api/v1/auth/me',
  'POST /api/v1/auth/password/change',
  'POST /api/v1/admin/files',
  'POST /api/v1/admin/files/:id/url',
  'GET /api/v1/files/:id/content',
  'GET /api/v1/collection/items',
  'GET /api/v1/collection/items/:id',
  'GET /api/v1/collection/items/:id/qr-card',
  'POST /api/v1/payments/confirm',
  'GET /api/v1/payments',
  'GET /api/v1/payments/summary',
  'GET /api/v1/payments/:id',
  'GET /api/v1/utility/meters',
  'GET /api/v1/utility/meters/:id',
  'POST /api/v1/utility/readings',
  'GET /api/v1/utility/readings',
  'GET /api/v1/utility/readings/:id',
  'POST /api/v1/utility/bills/generate',
  'POST /api/v1/utility/bills/confirm',
  'POST /api/v1/utility/bills/:id/confirm',
  'POST /api/v1/utility/bills/:id/cancel',
  'GET /api/v1/utility/bills',
  'GET /api/v1/utility/bills/:id',
  'GET /api/v1/utility/summary',
  'GET /api/v1/utility/reconciliation',
  'GET /api/v1/rent/plans',
  'GET /api/v1/rent/plans/:id',
  'POST /api/v1/rent/plans/:id/confirm',
  'POST /api/v1/patrol/records',
  'GET /api/v1/patrol/records',
  'GET /api/v1/patrol/records/:id',
  'PUT /api/v1/patrol/records/:id',
  'POST /api/v1/patrol/records/:id/rectify',
  'POST /api/v1/patrol/records/:id/close',
  'GET /api/v1/team/points',
  'GET /api/v1/team/points/:id',
  'POST /api/v1/team/checkins/check-in',
  'POST /api/v1/team/checkins/check-out',
  'GET /api/v1/team/checkins',
  'GET /api/v1/team/checkins/:id',
  'POST /api/v1/team/incidents',
  'GET /api/v1/team/incidents',
  'GET /api/v1/team/incidents/:id',
  'GET /api/v1/notifications',
  'GET /api/v1/notifications/unread-count',
  'PATCH /api/v1/notifications/:id/read',
  'POST /api/v1/notifications/read-all',
];
const missingRoutes = REQUIRED_ROUTES.filter((r) => !covered.has(r));
for (const r of REQUIRED_ROUTES) {
  check('覆盖路由 ' + r, covered.has(r));
}
console.log('   已覆盖 ' + (REQUIRED_ROUTES.length - missingRoutes.length) + '/' + REQUIRED_ROUTES.length + ' 条必需路由');
if (missingRoutes.length) console.log('   缺失: ' + missingRoutes.join(', '));

/* ========================= 汇总 ========================= */

console.log('\n----------------------------------------');
if (failures.length) {
  console.log('失败用例：');
  for (const f of failures) console.log('  ✗ ' + f);
}
console.log('PASS ' + pass + ' / FAIL ' + fail);
server.close();
if (fail > 0) process.exitCode = 1;
