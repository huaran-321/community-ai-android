#!/usr/bin/env node
/**
 * 社区治理 App —— 后端 v1.8 本机 Mock（零依赖，单文件，node:http）。
 *
 *   node server.mjs 8000        # 监听 0.0.0.0:8000
 *   PORT=8012 node server.mjs   # 或环境变量
 *
 * 契约唯一依据：D:\21146\下载\接口清单 (3).md（v1.8：v1.7 + 收款码要素 §7.6 / 水电自动对账 §8.6 / 线下缴费登记 §8.5）。
 * 内存态：进程重启回到种子数据。
 */
import http from 'node:http';
import crypto from 'node:crypto';
import { pathToFileURL } from 'node:url';

/* =========================================================================
 * 0. 通用工具
 * ========================================================================= */

const ACCESS_TTL = 21600;          // 6 小时
const PC_REFRESH_TTL = 3 * 86400;  // PC 3 天
const ANDROID_REFRESH_TTL = 30 * 86400;
const IDEM_TTL_MS = 600 * 1000;    // 幂等锁 600 秒
const FILE_MAX_BYTES = 20 * 1024 * 1024;
const FILE_TOKEN_TTL = 300;        // 秒
const BODY_MAX_BYTES = 25 * 1024 * 1024;

/** ISO 8601 +08:00。 */
function iso(date = new Date()) {
  const t = new Date(date.getTime() + 8 * 3600 * 1000);
  return t.toISOString().slice(0, 19) + '+08:00';
}
/** 当天日期 YYYY-MM-DD（+08:00）。 */
function today() {
  return iso().slice(0, 10);
}
/** 时间戳片段，用于业务单号。 */
function stamp() {
  return new Date().toISOString().replace(/[-:TZ.]/g, '').slice(0, 14);
}
function rand6() {
  return crypto.randomBytes(3).toString('hex').toUpperCase();
}
function newId() {
  return crypto.randomUUID();
}
function round2(n) {
  return Math.round(n * 100) / 100;
}

const KIND = {
  user: 1, acct: 2, item: 3, meter: 4, reading: 5, bill: 6, order: 7,
  pay: 8, ledger: 9, plan: 10, patrol: 11, point: 12, checkin: 13,
  incident: 14, notif: 15, file: 16, member: 17, contract: 18,
};
/** 种子数据用稳定 UUID（形如 00000003-0000-4000-8000-000000000001）。 */
function sid(kind, n) {
  return String(KIND[kind]).padStart(8, '0') + '-0000-4000-8000-' + String(n).padStart(12, '0');
}

class ApiError extends Error {
  constructor(code, message, data = null) {
    super(message);
    this.code = code;
    this.data = data ?? null;
  }
}
function bad(field, message) {
  return new ApiError(42201, '参数校验失败', [{ field, message }]);
}
function badList(list) {
  return new ApiError(42201, '参数校验失败', list);
}

const HTTP_OF_CODE = {
  0: 200, 40101: 401, 40102: 401, 40103: 429, 40104: 401, 40301: 403,
  40401: 404, 40901: 409, 40903: 409, 40904: 409, 42201: 422, 50000: 500,
};

/* =========================================================================
 * 1. 角色与权限（§12 + M1–M5 权限码表）
 * ========================================================================= */

const PC_ROLES = ['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT'];
const ADMIN_ROLES = ['SUPER_ADMIN', 'ADMIN'];

const ROLE_LABEL = {
  SUPER_ADMIN: '超级管理员', ADMIN: '后台管理员', ACCOUNTANT: '会计（公共租金）',
  COLLECTOR: '收款人员', METER_READER: '抄表员', GROUP_ACCOUNTANT: '小组会计',
  RESIDENT: '居民', TENANT: '承租方', PATROL: '安全巡查员', TEAM_MEMBER: '联防队员',
};

const ALL_ROLES = Object.keys(ROLE_LABEL);

/** 权限码 -> 授予角色（逐条抄自 §7.6 / §8.9 / §9.6 / §10.6 / §11.7 / §12）。 */
const PERM_ROLES = {
  'admin:user:read': ['SUPER_ADMIN', 'ADMIN'],
  'admin:user:create': ['SUPER_ADMIN'],
  'admin:user:update': ['SUPER_ADMIN'],
  'admin:user:reset': ['SUPER_ADMIN'],
  'admin:audit:read': ['SUPER_ADMIN'],
  'admin:dict:read': ['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT'],
  // v1.7 §12：file:upload 授予全部 10 个角色（v1.6 缺 GROUP_ACCOUNTANT、RESIDENT）。
  'file:upload': ['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'COLLECTOR', 'METER_READER', 'GROUP_ACCOUNTANT', 'RESIDENT', 'TENANT', 'PATROL', 'TEAM_MEMBER'],

  'collection:account:read': ['SUPER_ADMIN', 'ADMIN'],
  'collection:account:manage': ['SUPER_ADMIN', 'ADMIN'],
  'collection:item:read': ['SUPER_ADMIN', 'ADMIN', 'COLLECTOR'],
  'collection:item:manage': ['SUPER_ADMIN', 'ADMIN'],
  'payment:confirm': ['SUPER_ADMIN', 'ADMIN', 'COLLECTOR'],
  'payment:record:read': ['SUPER_ADMIN', 'ADMIN', 'COLLECTOR'],
  'ledger:read': ['SUPER_ADMIN', 'ADMIN'],
  'ledger:export': ['SUPER_ADMIN', 'ADMIN'],

  'utility:price:read': ['SUPER_ADMIN', 'ADMIN'],
  'utility:price:manage': ['SUPER_ADMIN', 'ADMIN'],
  'utility:meter:read': ['SUPER_ADMIN', 'ADMIN', 'METER_READER', 'GROUP_ACCOUNTANT'],
  'utility:meter:manage': ['SUPER_ADMIN', 'ADMIN'],
  'utility:reading:read': ['SUPER_ADMIN', 'ADMIN', 'METER_READER', 'GROUP_ACCOUNTANT'],
  'utility:reading:create': ['SUPER_ADMIN', 'ADMIN', 'METER_READER'],
  'utility:bill:read': ['SUPER_ADMIN', 'ADMIN', 'GROUP_ACCOUNTANT', 'RESIDENT'],
  'utility:bill:manage': ['SUPER_ADMIN', 'ADMIN', 'GROUP_ACCOUNTANT'],
  'utility:bill:confirm': ['SUPER_ADMIN', 'ADMIN', 'GROUP_ACCOUNTANT'],
  'utility:bill:pay': ['RESIDENT'],
  'utility:summary:read': ['SUPER_ADMIN', 'ADMIN', 'GROUP_ACCOUNTANT'],

  'rent:contract:read': ['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'TENANT'],
  'rent:contract:manage': ['SUPER_ADMIN', 'ADMIN'],
  'rent:plan:read': ['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'TENANT'],
  'rent:plan:manage': ['SUPER_ADMIN', 'ADMIN'],
  'rent:plan:confirm': ['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT'],
  'rent:bill:pay': ['TENANT'],
  'rent:stats:read': ['SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT'],

  'patrol:record:read': ['SUPER_ADMIN', 'ADMIN', 'PATROL'],
  'patrol:record:create': ['SUPER_ADMIN', 'ADMIN', 'PATROL'],
  'patrol:record:update': ['SUPER_ADMIN', 'ADMIN', 'PATROL'],
  'patrol:record:delete': ['SUPER_ADMIN', 'ADMIN'],
  'patrol:hazard:rectify': ['SUPER_ADMIN', 'ADMIN'],
  'patrol:stats:read': ['SUPER_ADMIN', 'ADMIN'],
  'patrol:export': ['SUPER_ADMIN', 'ADMIN'],

  'team:member:read': ['SUPER_ADMIN', 'ADMIN'],
  'team:member:manage': ['SUPER_ADMIN', 'ADMIN'],
  'team:point:read': ['SUPER_ADMIN', 'ADMIN', 'TEAM_MEMBER'],
  'team:point:manage': ['SUPER_ADMIN', 'ADMIN'],
  'team:checkin:read': ['SUPER_ADMIN', 'ADMIN', 'TEAM_MEMBER'],
  'team:checkin:create': ['TEAM_MEMBER'],
  'team:incident:read': ['SUPER_ADMIN', 'ADMIN', 'TEAM_MEMBER'],
  'team:incident:create': ['TEAM_MEMBER'],
  'team:incident:handle': ['SUPER_ADMIN', 'ADMIN'],
  'team:stats:read': ['SUPER_ADMIN', 'ADMIN'],
  'team:export': ['SUPER_ADMIN', 'ADMIN'],
};

function permsOf(user) {
  const out = new Set();
  for (const role of user.roles) {
    for (const [perm, roles] of Object.entries(PERM_ROLES)) {
      if (roles.includes(role)) out.add(perm);
    }
  }
  return [...out].sort();
}
function hasPerm(user, perm) {
  return permsOf(user).includes(perm);
}
function requirePerm(user, perm) {
  if (!hasPerm(user, perm)) throw new ApiError(40301, '无权限：缺少 ' + perm);
}
function isAdmin(user) {
  return user.roles.some((r) => ADMIN_ROLES.includes(r));
}

/* =========================================================================
 * 2. 内存态
 * ========================================================================= */

const state = {
  users: [],
  accounts: [],
  items: [],
  meters: [],
  readings: [],
  bills: [],
  orders: [],
  payments: [],
  ledgers: [],
  plans: [],
  contracts: [],
  patrols: [],
  points: [],
  members: [],
  checkins: [],
  incidents: [],
  notifications: [],
  prices: [],
  files: new Map(),        // id -> file
  fileTokens: new Map(),   // token -> {file_id, exp}
  accessTokens: new Map(), // token -> {user_id, exp, revoked}
  refreshTokens: new Map(),// token -> {user_id, device, exp, revoked}
  idem: new Map(),         // path|key -> ts
  loginFails: new Map(),   // username|ip -> {count, until}
};

function findUser(id) {
  return state.users.find((u) => u.id === id) || null;
}
function findItem(id) {
  return state.items.find((i) => i.id === id && !i.deleted) || null;
}
function findBill(id) {
  return state.bills.find((b) => b.id === id) || null;
}
function findOrder(id) {
  return state.orders.find((o) => o.id === id) || null;
}
function findPlan(id) {
  return state.plans.find((p) => p.id === id) || null;
}

/* =========================================================================
 * 3. 种子数据（App 各页面必须非空）
 * ========================================================================= */

function addUser({ n, username, password, real_name, roles, areas = [], items = [], groups = [], phone = null }) {
  const user = {
    id: sid('user', n),
    username,
    password,
    real_name,
    phone,
    status: 'ACTIVE',
    roles,
    data_scope: { areas, items, groups },
    last_login_at: null,
    created_at: iso(),
  };
  state.users.push(user);
  return user;
}

function addOrder({ id, biz_type, ref_type, ref_id, payer_user_id, payable_fen, due_date, status = 'PENDING', paid_fen = 0 }) {
  const order = {
    id,
    order_no: 'DD' + stamp() + rand6(),
    biz_type,
    ref_type,
    ref_id,
    payer_user_id,
    payable_fen,
    paid_fen,
    status,
    due_date,
    created_at: iso(),
  };
  state.orders.push(order);
  return order;
}

function addBill({
  id, biz_type, period_no, payer_user_id, payer_name, payer_ref, area_id, group_id,
  meter_id, meter_no, usage_value, unit_price_fen, fixed_fee_fen, amount_fen,
  status, due_date, order_id = null,
}) {
  const bill = {
    id,
    bill_no: 'SB' + stamp() + rand6(),
    biz_type, period_no, payer_user_id, payer_name, payer_ref, area_id, group_id,
    meter_id, meter_no, usage_value, unit_price_fen, fixed_fee_fen, amount_fen,
    status, due_date, order_id,
    created_at: iso(),
    updated_at: iso(),
  };
  state.bills.push(bill);
  return bill;
}

function seedState() {
  /* --- 收款账户（§7.1） --- */
  state.accounts.push({
    id: sid('acct', 1),
    name: '社区收款账户',
    bank_name: '社区支行',
    account_no: '6222000011112222',
    account_holder: '社区居委会',
    status: 'ENABLED',
    remark: '统一收款专用',
    created_at: iso(),
    updated_at: iso(),
  });
  const account = state.accounts[0];

  /* --- 收款事项 4 条（§7.2），片区「一区」 --- */
  const itemSeeds = [
    ['WS-2026-0301', '卫生费', 'SANITATION_FEE', 12000, '2026 年度卫生费', 1],
    ['YL-2026-04', '养老互助金', 'OTHER', 38000, '2026 年 4 季度养老互助金', 2],
    ['HY-2026-01', '物业服务费', 'PROPERTY_FEE', 6000, '2026 年 1 季度物业服务费', 3],
    ['TC-2026-02', '停车费', 'PARKING_FEE', 15000, '2026 年 2 季度停车费', 4],
  ];
  itemSeeds.forEach(([code, name, category, amount, description, sort], i) => {
    state.items.push({
      id: sid('item', i + 1),
      code, name, category,
      area_id: '一区',
      account_id: account.id,
      default_amount_fen: amount,
      status: 'ENABLED',
      description,
      sort,
      deleted: false,
      created_at: iso(),
      updated_at: iso(),
    });
  });
  /* v1.8：第 5 条事项停用，用于 /qr-card 的 qr_status=PENDING 分支（列表默认 status=ENABLED 时仍是 4 条） */
  state.items.push({
    id: sid('item', 5),
    code: 'TC-2026-03', name: '临时摊位费', category: 'OTHER',
    area_id: '一区',
    account_id: account.id,
    default_amount_fen: 5000,
    status: 'DISABLED',
    description: '摊位费已停收，二维码不再生成',
    sort: 5,
    deleted: false,
    created_at: iso(),
    updated_at: iso(),
  });
  const itemIds = state.items.map((i) => i.id);

  /* --- 账号（7 个主账号 + 1 个补位联防队员账号） --- */
  addUser({
    n: 1, username: 'superadmin', password: 'Admin@12345', real_name: '超级管理员',
    roles: ['SUPER_ADMIN'], areas: [], items: [], groups: [],
  });
  addUser({
    n: 2, username: 'collector01', password: 'Collector@123', real_name: '张收款',
    roles: ['COLLECTOR'], areas: ['一区'], items: itemIds, groups: [],
  });
  addUser({
    n: 3, username: 'meter01', password: 'Meter@123', real_name: '李抄表',
    roles: ['METER_READER', 'GROUP_ACCOUNTANT'], areas: ['一区'], items: [], groups: ['G03'],
  });
  addUser({
    n: 4, username: 'resident01', password: 'Resident@123', real_name: '王居民',
    roles: ['RESIDENT'], areas: ['一区'], items: [], groups: ['G03'], phone: '13800138001',
  });
  addUser({
    n: 5, username: 'tenant01', password: 'Tenant@123', real_name: '陈承租',
    roles: ['TENANT'], areas: ['一区'], items: [], groups: [], phone: '13900139001',
  });
  addUser({
    n: 6, username: 'patrol01', password: 'Patrol@123', real_name: '赵巡查',
    roles: ['PATROL'], areas: ['一区'], items: [], groups: [],
  });
  addUser({
    n: 7, username: 'team01', password: 'Team@123', real_name: '孙联防',
    roles: ['TEAM_MEMBER'], areas: ['三区'], items: [], groups: [],
  });
  addUser({
    n: 8, username: 'team02', password: 'Team@123', real_name: '周联防',
    roles: ['TEAM_MEMBER'], areas: ['一区'], items: [], groups: [],
  });
  const resident = findUser(sid('user', 4));
  const tenant = findUser(sid('user', 5));

  /* --- 价格规则（§8.1）：水 304 分/吨，电 588 分/度 --- */
  state.prices.push(
    { id: sid('acct', 11), biz_type: 'UTILITY_WATER', area_id: '一区', unit_price_fen: 304, fixed_fee_fen: 0, effective_from: '2026-01-01', effective_to: null, status: 'ENABLED', remark: '居民生活用水', created_at: iso() },
    { id: sid('acct', 12), biz_type: 'UTILITY_ELECTRIC', area_id: '一区', unit_price_fen: 588, fixed_fee_fen: 0, effective_from: '2026-01-01', effective_to: null, status: 'ENABLED', remark: '居民生活用电', created_at: iso() },
  );

  /* --- 表计 4 户（3 组 12/15/18/21 号），全部绑定 resident01 --- */
  const meterSeeds = [
    ['W-3-12', 'UTILITY_WATER', '3-12', 287.0, '吨'],
    ['W-3-15', 'UTILITY_WATER', '3-15', 240.0, '吨'],
    ['E-3-18', 'UTILITY_ELECTRIC', '3-18', 372.0, '度'],
    ['E-3-21', 'UTILITY_ELECTRIC', '3-21', 300.0, '度'],
  ];
  meterSeeds.forEach(([meter_no, biz_type, payer_ref, initial_reading, unit], i) => {
    state.meters.push({
      id: sid('meter', i + 1),
      meter_no, biz_type,
      area_id: '一区', group_id: 'G03',
      resident_user_id: resident.id,
      holder_name: '王居民',
      payer_ref,
      initial_reading,
      unit,
      status: 'ENABLED',
      install_date: '2025-01-01',
      remark: '',
      deleted: false,
      created_at: iso(),
      updated_at: iso(),
    });
  });

  /* --- 2026-10 已抄（BIILED）；2026-11 未抄，形成「待抄表 4 户」 --- */
  const octReadings = [[1, 287.0, 312.0], [2, 240.0, 268.0], [3, 372.0, 405.0], [4, 300.0, 331.5]];
  octReadings.forEach(([n, prev, cur], i) => {
    const meter = state.meters[n - 1];
    state.readings.push({
      id: sid('reading', i + 1),
      meter_id: meter.id,
      meter_no: meter.meter_no,
      period_no: '2026-10',
      previous_reading: prev,
      current_reading: cur,
      usage_value: round2(cur - prev),
      read_at: '2026-10-18T09:00:00+08:00',
      read_by: findUser(sid('user', 3)).id,
      read_by_name: '李抄表',
      photo_file_id: null,
      status: 'BILLED',
      remark: '',
      created_at: '2026-10-18T09:01:00+08:00',
    });
  });

  /* --- 水电账单：2 条 PENDING_CONFIRM、1 条 CONFIRMED（带单）、1 条 PAID（带单） --- */
  const meter12 = state.meters[0];
  const meter15 = state.meters[1];

  addBill({
    id: sid('bill', 1), biz_type: 'UTILITY_WATER', period_no: '2026-09',
    payer_user_id: resident.id, payer_name: '王居民', payer_ref: '3-12',
    area_id: '一区', group_id: 'G03', meter_id: meter12.id, meter_no: meter12.meter_no,
    usage_value: 24.5, unit_price_fen: 304, fixed_fee_fen: 0, amount_fen: Math.round(24.5 * 304),
    status: 'PENDING_CONFIRM', due_date: '2026-10-15',
  });
  addBill({
    id: sid('bill', 2), biz_type: 'UTILITY_WATER', period_no: '2026-09',
    payer_user_id: resident.id, payer_name: '王居民', payer_ref: '3-15',
    area_id: '一区', group_id: 'G03', meter_id: meter15.id, meter_no: meter15.meter_no,
    usage_value: 21.0, unit_price_fen: 304, fixed_fee_fen: 0, amount_fen: 21 * 304,
    status: 'PENDING_CONFIRM', due_date: '2026-10-15',
  });
  const orderConfirmed = addOrder({
    id: sid('order', 1), biz_type: 'UTILITY_WATER', ref_type: 'BILL', ref_id: sid('bill', 3),
    payer_user_id: resident.id, payable_fen: 20 * 304, due_date: '2026-09-15',
  });
  addBill({
    id: sid('bill', 3), biz_type: 'UTILITY_WATER', period_no: '2026-08',
    payer_user_id: resident.id, payer_name: '王居民', payer_ref: '3-12',
    area_id: '一区', group_id: 'G03', meter_id: meter12.id, meter_no: meter12.meter_no,
    usage_value: 20.0, unit_price_fen: 304, fixed_fee_fen: 0, amount_fen: 20 * 304,
    status: 'CONFIRMED', due_date: '2026-09-15', order_id: orderConfirmed.id,
  });
  const orderPaid = addOrder({
    id: sid('order', 2), biz_type: 'UTILITY_WATER', ref_type: 'BILL', ref_id: sid('bill', 4),
    payer_user_id: resident.id, payable_fen: 19 * 304, due_date: '2026-08-15',
    status: 'PAID', paid_fen: 19 * 304,
  });
  addBill({
    id: sid('bill', 4), biz_type: 'UTILITY_WATER', period_no: '2026-07',
    payer_user_id: resident.id, payer_name: '王居民', payer_ref: '3-12',
    area_id: '一区', group_id: 'G03', meter_id: meter12.id, meter_no: meter12.meter_no,
    usage_value: 19.0, unit_price_fen: 304, fixed_fee_fen: 0, amount_fen: 19 * 304,
    status: 'PAID', due_date: '2026-08-15', order_id: orderPaid.id,
  });

  /* v1.8：对账异常种子——2026-06 账单已确认但没有订单，且未绑定居民账号（MISSING_ORDER HIGH + MISSING_PAYER_ACCOUNT LOW） */
  addBill({
    id: sid('bill', 5), biz_type: 'UTILITY_WATER', period_no: '2026-06',
    payer_user_id: null, payer_name: '', payer_ref: '3-99',
    area_id: '一区', group_id: 'G03', meter_id: meter12.id, meter_no: 'W-3-99',
    usage_value: 10.0, unit_price_fen: 304, fixed_fee_fen: 0, amount_fen: 10 * 304,
    status: 'CONFIRMED', due_date: '2026-07-15',
  });

  /* v1.8：另一居民小组（G01）的待缴账单，用于线下登记的小组数据范围校验（meter01 只有 G03） */
  const orderG01 = addOrder({
    id: sid('order', 6), biz_type: 'UTILITY_WATER', ref_type: 'BILL', ref_id: sid('bill', 6),
    payer_user_id: null, payable_fen: 5000, due_date: '2026-09-15',
  });
  addBill({
    id: sid('bill', 6), biz_type: 'UTILITY_WATER', period_no: '2026-05',
    payer_user_id: null, payer_name: '', payer_ref: '1-101',
    area_id: '一区', group_id: 'G01', meter_id: meter12.id, meter_no: 'W-1-101',
    usage_value: 10.0, unit_price_fen: 304, fixed_fee_fen: 1960, amount_fen: 5000,
    status: 'CONFIRMED', due_date: '2026-09-15', order_id: orderG01.id,
  });

  /* --- 收款流水 2 条（collector01），让「我的流水」非空 --- */
  const collector = findUser(sid('user', 2));
  const paySeeds = [
    ['2026-11-18T10:30:00+08:00', 1, 12000, '张三', '3-2-501'],
    ['2026-11-19T15:10:00+08:00', 4, 15000, '李四', '3-1-102'],
  ];
  paySeeds.forEach(([paid_at, itemNo, amount, payer, ref], i) => {
    const item = state.items[itemNo - 1];
    const payment = {
      id: sid('pay', i + 1),
      payment_no: 'SK' + stamp() + rand6(),
      biz_type: 'COLLECTION',
      channel: 'MOCK_QR',
      item_id: item.id,
      item_name: item.name,
      area_id: item.area_id,
      amount_fen: amount,
      payer_name: payer,
      payer_phone: null,
      payer_ref: ref,
      collector_id: collector.id,
      collector_name: collector.real_name,
      paid_at,
      remark: '扫码缴费',
      order_id: null,
      order_no: null,
      receipt_file_id: null,
      created_at: paid_at,
    };
    state.payments.push(payment);
    state.ledgers.push({
      id: sid('ledger', i + 1),
      entry_no: 'LZ' + stamp() + rand6(),
      payment_record_id: payment.id,
      payment_no: payment.payment_no,
      biz_type: 'COLLECTION',
      direction: 'IN',
      amount_fen: amount,
      occurred_at: paid_at,
      area_id: item.area_id,
      item_id: item.id,
      item_name: item.name,
      summary: item.name + ' ' + (amount / 100).toFixed(2) + ' 元',
      created_at: paid_at,
    });
  });

  /* --- 公共租金：1 合同 3 计划（PENDING 带 order_id 320000 分） --- */
  state.contracts.push({
    id: sid('contract', 1),
    contract_no: 'ZL-001',
    tenant_user_id: tenant.id,
    tenant_name: '陈承租',
    tenant_phone: '13900139001',
    area_id: '一区',
    group_id: null,
    property_ref: '沿街商铺 B-07',
    start_date: '2026-01-01',
    end_date: '2026-12-31',
    monthly_rent_fen: 320000,
    deposit_fen: 640000,
    attachment_file_id: null,
    status: 'ACTIVE',
    remark: '',
    created_at: iso(),
    updated_at: iso(),
  });
  const contract = state.contracts[0];

  const planOrderPending = addOrder({
    id: sid('order', 10), biz_type: 'RENT', ref_type: 'PLAN', ref_id: sid('plan', 1),
    payer_user_id: tenant.id, payable_fen: 320000, due_date: '2026-10-05',
  });
  const planOrderPaid = addOrder({
    id: sid('order', 11), biz_type: 'RENT', ref_type: 'PLAN', ref_id: sid('plan', 2),
    payer_user_id: tenant.id, payable_fen: 320000, due_date: '2026-09-05',
    status: 'PAID', paid_fen: 320000,
  });
  state.plans.push(
    {
      id: sid('plan', 1), plan_no: 'JH' + stamp() + rand6(), contract_id: contract.id, contract_no: contract.contract_no,
      tenant_user_id: tenant.id, tenant_name: tenant.real_name, property_ref: contract.property_ref,
      area_id: '一区', group_id: null, period_no: '2026-10', due_date: '2026-10-05',
      amount_fen: 320000, status: 'PENDING', bill_id: null, order_id: planOrderPending.id,
      paid_fen: 0, confirmed_at: '2026-10-01T09:00:00+08:00', created_at: '2026-09-25T09:00:00+08:00',
    },
    {
      id: sid('plan', 2), plan_no: 'JH' + stamp() + rand6(), contract_id: contract.id, contract_no: contract.contract_no,
      tenant_user_id: tenant.id, tenant_name: tenant.real_name, property_ref: contract.property_ref,
      area_id: '一区', group_id: null, period_no: '2026-09', due_date: '2026-09-05',
      amount_fen: 320000, status: 'PAID', bill_id: null, order_id: planOrderPaid.id,
      paid_fen: 320000, confirmed_at: '2026-09-01T09:00:00+08:00', created_at: '2026-08-25T09:00:00+08:00',
    },
    {
      id: sid('plan', 3), plan_no: 'JH' + stamp() + rand6(), contract_id: contract.id, contract_no: contract.contract_no,
      tenant_user_id: tenant.id, tenant_name: tenant.real_name, property_ref: contract.property_ref,
      area_id: '一区', group_id: null, period_no: '2026-11', due_date: '2026-11-05',
      amount_fen: 320000, status: 'PENDING_CONFIRM', bill_id: null, order_id: null,
      paid_fen: 0, confirmed_at: null, created_at: '2026-10-25T09:00:00+08:00',
    },
  );

  /* --- 巡查记录 3 条（1 条 OPEN 带隐患） --- */
  const patrol = findUser(sid('user', 6));
  state.patrols.push(
    {
      id: sid('patrol', 1), record_no: 'XC' + stamp() + rand6(),
      patrol_type: 'MERCHANT_DAILY', category: 'FIRE', area_id: '一区', location: '3栋1单元',
      patrol_at: '2026-11-18T09:30:00+08:00',
      patrol_user_id: patrol.id, patrol_user_name: patrol.real_name,
      description: '灭火器压力不足，已拍照留存',
      hazard_type: 'FIRE', hazard_level: 'HIGH',
      status: 'OPEN', photo_file_ids: [], rectification_photo_file_ids: [],
      actions: [], closed_at: null, closed_by: null, extra: {},
      created_at: '2026-11-18T09:31:00+08:00', updated_at: '2026-11-18T09:31:00+08:00',
    },
    {
      id: sid('patrol', 2), record_no: 'XC' + stamp() + rand6(),
      patrol_type: 'COMPLEX_PERIODIC', category: 'SECURITY', area_id: '一区', location: '小区北门',
      patrol_at: '2026-11-17T20:10:00+08:00',
      patrol_user_id: patrol.id, patrol_user_name: patrol.real_name,
      description: '门岗值守正常，无异常',
      hazard_type: null, hazard_level: null,
      status: 'NORMAL', photo_file_ids: [], rectification_photo_file_ids: [],
      actions: [], closed_at: null, closed_by: null, extra: {},
      created_at: '2026-11-17T20:11:00+08:00', updated_at: '2026-11-17T20:11:00+08:00',
    },
    {
      id: sid('patrol', 3), record_no: 'XC' + stamp() + rand6(),
      patrol_type: 'LICENSE_INSTANT', category: 'FACILITY', area_id: '一区', location: '2栋电梯机房',
      patrol_at: '2026-11-15T10:00:00+08:00',
      patrol_user_id: patrol.id, patrol_user_name: patrol.real_name,
      description: '电梯机房门锁损坏，已报修',
      hazard_type: 'OTHER', hazard_level: 'MEDIUM',
      status: 'CLOSED', photo_file_ids: [], rectification_photo_file_ids: [],
      actions: [
        { id: newId(), action: 'RECTIFYING', status: 'RECTIFYING', content: '已联系维保更换门锁', operator_id: patrol.id, operator_name: patrol.real_name, photo_file_ids: [], created_at: '2026-11-15T14:00:00+08:00' },
        { id: newId(), action: 'CLOSED', status: 'CLOSED', content: '复查通过，同意闭环', operator_id: patrol.id, operator_name: patrol.real_name, photo_file_ids: [], created_at: '2026-11-16T09:00:00+08:00' },
      ],
      closed_at: '2026-11-16T09:00:00+08:00', closed_by: patrol.real_name, extra: {},
      created_at: '2026-11-15T10:01:00+08:00', updated_at: '2026-11-16T09:00:00+08:00',
    },
  );

  /* --- 联防队：3 点位、2 名队员、1 条 CHECKED_IN、1 条 OPEN 异常 --- */
  state.points.push(
    { id: sid('point', 1), point_no: 'P-01', name: '东门岗亭', area_id: '一区', location: '小区东门', status: 'ENABLED', remark: '', deleted: false, created_at: iso(), updated_at: iso() },
    { id: sid('point', 2), point_no: 'P-02', name: '西门岗亭', area_id: '二区', location: '小区西门', status: 'ENABLED', remark: '', deleted: false, created_at: iso(), updated_at: iso() },
    { id: sid('point', 3), point_no: 'P-03', name: '南门岗亭', area_id: '三区', location: '小区南门', status: 'ENABLED', remark: '', deleted: false, created_at: iso(), updated_at: iso() },
  );
  const member1 = { id: sid('member', 1), member_no: 'TM-01', user_id: findUser(sid('user', 7)).id, name: '孙联防', phone: '13700137001', area_id: '三区', join_date: '2026-01-01', status: 'ACTIVE', remark: '', deleted: false, created_at: iso(), updated_at: iso() };
  const member2 = { id: sid('member', 2), member_no: 'TM-02', user_id: findUser(sid('user', 8)).id, name: '周联防', phone: '13700137002', area_id: '一区', join_date: '2026-01-01', status: 'ACTIVE', remark: '', deleted: false, created_at: iso(), updated_at: iso() };
  state.members.push(member1, member2);

  state.checkins.push({
    id: sid('checkin', 1), member_id: member2.id, member_name: member2.name,
    point_id: sid('point', 1), point_name: '东门岗亭', area_id: '一区',
    checkin_at: '2026-11-19T08:00:00+08:00', checkout_at: null,
    status: 'CHECKED_IN', checkin_photo_file_id: null, checkout_photo_file_id: null,
    remark: '', created_at: '2026-11-19T08:00:00+08:00',
  });
  state.incidents.push({
    id: sid('incident', 1), incident_no: 'LF' + stamp() + rand6(),
    member_id: member2.id, member_name: member2.name, member_user_id: member2.user_id,
    point_id: sid('point', 1), point_name: '东门岗亭', area_id: '一区',
    title: '发现可疑人员', description: '东门附近有可疑人员徘徊',
    photo_file_ids: [], status: 'OPEN',
    handled_at: null, handled_by: null, handle_note: null, closed_at: null, closed_by: null, close_note: null,
    created_at: '2026-11-19T21:10:00+08:00',
  });

  /* --- 提醒 3 条（2 条未读；v1.7 报文：content 原文 + read_at 决定 is_read） --- */
  state.notifications.push(
    { id: sid('notif', 1), user_id: resident.id, type: 'BILL_CONFIRMED', title: '水电费账单待缴', content: '您有一笔 60.80 元水电费账单已确认，请及时缴纳。', biz_type: 'UTILITY_WATER', biz_id: sid('bill', 3), read_at: null, created_at: '2026-08-16T09:00:00+08:00' },
    { id: sid('notif', 2), user_id: resident.id, type: 'BILL_OVERDUE', title: '账单已逾期', content: '您有一笔 57.76 元水电费账单已逾期，请尽快处理。', biz_type: 'UTILITY_WATER', biz_id: sid('bill', 4), read_at: null, created_at: '2026-08-20T09:00:00+08:00' },
    { id: sid('notif', 3), user_id: resident.id, type: 'PAYMENT_SUCCESS', title: '缴费成功', content: '您缴纳的 57.76 元水电费已到账。', biz_type: 'UTILITY_WATER', biz_id: sid('bill', 4), read_at: '2026-08-21T09:05:00+08:00', created_at: '2026-08-21T09:00:00+08:00' },
  );
}

/* =========================================================================
 * 4. DTO
 * ========================================================================= */

function userPublic(user) {
  return {
    id: user.id,
    username: user.username,
    real_name: user.real_name,
    roles: [...user.roles],
    permissions: permsOf(user),
    data_scope: {
      areas: [...user.data_scope.areas],
      items: [...user.data_scope.items],
      groups: [...user.data_scope.groups],
    },
  };
}

function accountName(id) {
  const a = state.accounts.find((x) => x.id === id);
  return a ? a.name : '';
}

function itemDto(item) {
  return {
    id: item.id,
    code: item.code,
    name: item.name,
    category: item.category,
    area_id: item.area_id,
    account_id: item.account_id,
    account_name: accountName(item.account_id),
    default_amount_fen: item.default_amount_fen,
    status: item.status,
    description: item.description,
    sort: item.sort,
    created_at: item.created_at,
    updated_at: item.updated_at,
  };
}

function paymentDto(p) {
  return {
    id: p.id,
    payment_no: p.payment_no,
    biz_type: p.biz_type,
    channel: p.channel,
    item_id: p.item_id || null,
    item_name: p.item_name || '',
    area_id: p.area_id || null,
    amount_fen: p.amount_fen,
    payer_name: p.payer_name || '',
    payer_phone: p.payer_phone || null,
    payer_ref: p.payer_ref || '',
    collector_id: p.collector_id || null,
    collector_name: p.collector_name || '',
    paid_at: p.paid_at,
    remark: p.remark || '',
    order_id: p.order_id || null,
    order_no: p.order_no || null,
    receipt_file_id: p.receipt_file_id || null,
    created_at: p.created_at,
  };
}

function meterDto(m) {
  return {
    id: m.id, meter_no: m.meter_no, biz_type: m.biz_type, area_id: m.area_id,
    group_id: m.group_id, resident_user_id: m.resident_user_id, holder_name: m.holder_name,
    payer_ref: m.payer_ref, initial_reading: m.initial_reading, unit: m.unit,
    status: m.status, install_date: m.install_date, remark: m.remark,
  };
}

function readingDto(r) {
  return {
    id: r.id, meter_id: r.meter_id, meter_no: r.meter_no, period_no: r.period_no,
    previous_reading: r.previous_reading, current_reading: r.current_reading,
    usage_value: r.usage_value, read_at: r.read_at, read_by: r.read_by,
    read_by_name: r.read_by_name, photo_file_id: r.photo_file_id,
    status: r.status, remark: r.remark,
  };
}

function billDto(b) {
  const order = b.order_id ? findOrder(b.order_id) : null;
  return {
    id: b.id, bill_no: b.bill_no, biz_type: b.biz_type, period_no: b.period_no,
    payer_user_id: b.payer_user_id, payer_name: b.payer_name, payer_ref: b.payer_ref,
    area_id: b.area_id, group_id: b.group_id, meter_id: b.meter_id, meter_no: b.meter_no,
    usage_value: b.usage_value, unit_price_fen: b.unit_price_fen, fixed_fee_fen: b.fixed_fee_fen,
    amount_fen: b.amount_fen, status: b.status, due_date: b.due_date,
    order_id: order ? order.id : null,
    order_no: order ? order.order_no : null,
    order_status: order ? order.status : null,
    created_at: b.created_at, updated_at: b.updated_at,
  };
}

function planDto(p) {
  const order = p.order_id ? findOrder(p.order_id) : null;
  return {
    id: p.id, plan_no: p.plan_no, contract_id: p.contract_id, contract_no: p.contract_no,
    tenant_user_id: p.tenant_user_id, tenant_name: p.tenant_name, property_ref: p.property_ref,
    area_id: p.area_id, group_id: p.group_id, period_no: p.period_no, due_date: p.due_date,
    amount_fen: p.amount_fen, status: p.status, bill_id: p.bill_id,
    order_id: order ? order.id : null,
    order_no: order ? order.order_no : null,
    order_status: order ? order.status : null,
    paid_fen: p.paid_fen, confirmed_at: p.confirmed_at, created_at: p.created_at,
  };
}

function patrolDto(r) {
  return {
    id: r.id, record_no: r.record_no, patrol_type: r.patrol_type, category: r.category, area_id: r.area_id,
    location: r.location, patrol_at: r.patrol_at,
    patrol_user_id: r.patrol_user_id, patrol_user_name: r.patrol_user_name,
    description: r.description, hazard_type: r.hazard_type, hazard_level: r.hazard_level,
    status: r.status, photo_file_ids: [...r.photo_file_ids],
    rectification_photo_file_ids: [...r.rectification_photo_file_ids],
    actions: r.actions.map((a) => ({ ...a, photo_file_ids: [...a.photo_file_ids] })),
    closed_at: r.closed_at, closed_by: r.closed_by,
    created_at: r.created_at, updated_at: r.updated_at,
  };
}

function pointDto(p) {
  return {
    id: p.id, point_no: p.point_no, name: p.name, area_id: p.area_id,
    location: p.location, status: p.status, remark: p.remark,
    created_at: p.created_at, updated_at: p.updated_at,
  };
}

function checkinDto(c) {
  return {
    id: c.id, member_id: c.member_id, member_name: c.member_name,
    point_id: c.point_id, point_name: c.point_name, area_id: c.area_id,
    checkin_at: c.checkin_at, checkout_at: c.checkout_at, status: c.status,
    checkin_photo_file_id: c.checkin_photo_file_id,
    checkout_photo_file_id: c.checkout_photo_file_id,
    remark: c.remark, created_at: c.created_at,
  };
}

function incidentDto(i) {
  return {
    id: i.id, incident_no: i.incident_no, member_id: i.member_id, member_name: i.member_name,
    point_id: i.point_id, point_name: i.point_name, area_id: i.area_id,
    title: i.title, description: i.description, photo_file_ids: [...i.photo_file_ids],
    status: i.status,
    handled_at: i.handled_at, handled_by: i.handled_by, handle_note: i.handle_note,
    closed_at: i.closed_at, closed_by: i.closed_by, close_note: i.close_note,
    created_at: i.created_at,
  };
}

// v1.7 §8.6 报文：content 为原始字段，body 为其别名（值完全一致），is_read 等价 read_at != null。
function notificationDto(n) {
  const readAt = n.read_at ?? null;
  return {
    id: n.id, type: n.type, title: n.title, content: n.content, body: n.content,
    biz_type: n.biz_type, biz_id: n.biz_id,
    is_read: readAt !== null, read_at: readAt, created_at: n.created_at,
  };
}

function pushNotification(userId, type, title, content, bizType, bizId) {
  if (!userId) return null;
  const n = {
    id: newId(), user_id: userId, type, title, content,
    biz_type: bizType || null, biz_id: bizId || null,
    read_at: null, created_at: iso(),
  };
  state.notifications.push(n);
  return n;
}

/* =========================================================================
 * 5. 鉴权与幂等
 * ========================================================================= */

function b64url(obj) {
  return Buffer.from(JSON.stringify(obj)).toString('base64url');
}

function issueTokens(user, device) {
  const access = 'eyJhbGciOiJIUzI1NiJ9.' + b64url({ sub: user.id, typ: 'access', iat: Date.now(), exp: Date.now() + ACCESS_TTL * 1000 }) + '.mock';
  const ttl = device === 'android' ? ANDROID_REFRESH_TTL : PC_REFRESH_TTL;
  const refresh = 'eyJhbGciOiJIUzI1NiJ9.' + b64url({ sub: user.id, typ: 'refresh', device, iat: Date.now(), exp: Date.now() + ttl * 1000 }) + '.mock';
  state.accessTokens.set(access, { user_id: user.id, exp: Date.now() + ACCESS_TTL * 1000, revoked: false });
  state.refreshTokens.set(refresh, { user_id: user.id, device, exp: Date.now() + ttl * 1000, revoked: false });
  return { access_token: access, refresh_token: refresh, token_type: 'Bearer', expires_in: ACCESS_TTL };
}

function revokeAll(userId) {
  for (const rec of state.accessTokens.values()) if (rec.user_id === userId) rec.revoked = true;
  for (const rec of state.refreshTokens.values()) if (rec.user_id === userId) rec.revoked = true;
}
function revokeAllRefresh(userId) {
  for (const rec of state.refreshTokens.values()) if (rec.user_id === userId) rec.revoked = true;
}

function bearer(req) {
  const header = req.headers['authorization'] || '';
  const m = /^Bearer\s+(.+)$/i.exec(header.trim());
  return m ? m[1].trim() : null;
}

function authenticate(req) {
  const token = bearer(req);
  if (!token) throw new ApiError(40101, '令牌缺失，请重新登录');
  const rec = state.accessTokens.get(token);
  if (!rec || rec.revoked) throw new ApiError(40101, '令牌无效或已失效，请重新登录');
  if (rec.exp <= Date.now()) throw new ApiError(40101, '令牌已过期，请重新登录');
  const user = findUser(rec.user_id);
  if (!user) throw new ApiError(40101, '令牌无效，请重新登录');
  if (user.status === 'DISABLED') throw new ApiError(40102, '账号已停用，请联系管理员');
  user.__token = token;
  return user;
}

/** 幂等键必填 + 600 秒防重（接口路径 + key）。 */
function requireIdemKey(req) {
  const key = String(req.headers['idempotency-key'] || '').trim();
  if (!key) throw bad('header.Idempotency-Key', '缺少 Idempotency-Key 请求头');
  if (key.length > 128) throw bad('header.Idempotency-Key', '长度不能超过 128');
  return key;
}
function claimIdemKey(pathname, key) {
  const mapKey = pathname + '|' + key;
  const now = Date.now();
  const hit = state.idem.get(mapKey);
  if (hit && now - hit < IDEM_TTL_MS) {
    throw new ApiError(40903, '重复提交：请勿使用同一个 Idempotency-Key 重复提交');
  }
  state.idem.set(mapKey, now);
}

/* =========================================================================
 * 6. 校验工具
 * ========================================================================= */

function asObject(body) {
  if (body === null || typeof body !== 'object' || Array.isArray(body)) {
    throw bad('body', '请求体必须是 JSON 对象');
  }
  return body;
}
function strField(body, name, { min = 0, max = 255, required = false } = {}) {
  const v = body[name];
  if (v === undefined || v === null || v === '') {
    if (required) throw bad('body.' + name, '该字段必填');
    return null;
  }
  if (typeof v !== 'string') throw bad('body.' + name, '必须是字符串');
  const s = v.trim();
  if (s.length < min) throw bad('body.' + name, '长度不能少于 ' + min + ' 位');
  if (s.length > max) throw bad('body.' + name, '长度不能超过 ' + max + ' 位');
  return s;
}
function oneOf(body, name, allowed, { required = false } = {}) {
  const v = body[name];
  if (v === undefined || v === null || v === '') {
    if (required) throw bad('body.' + name, '该字段必填');
    return null;
  }
  if (!allowed.includes(v)) throw bad('body.' + name, '取值必须是 ' + allowed.join(' / '));
  return v;
}
function intField(body, name, { required = false, min = null, max = null } = {}) {
  const v = body[name];
  if (v === undefined || v === null) {
    if (required) throw bad('body.' + name, '该字段必填');
    return null;
  }
  if (typeof v !== 'number' || !Number.isInteger(v)) throw bad('body.' + name, '必须是整数');
  if (min !== null && v < min) throw bad('body.' + name, '不能小于 ' + min);
  if (max !== null && v > max) throw bad('body.' + name, '不能大于 ' + max);
  return v;
}
function numField(body, name, { required = false, min = null } = {}) {
  const v = body[name];
  if (v === undefined || v === null) {
    if (required) throw bad('body.' + name, '该字段必填');
    return null;
  }
  if (typeof v !== 'number' || !Number.isFinite(v)) throw bad('body.' + name, '必须是数字');
  if (min !== null && v < min) throw bad('body.' + name, '不能小于 ' + min);
  return v;
}
function idListField(body, name, maxLen) {
  const v = body[name];
  if (v === undefined || v === null) return null;
  if (!Array.isArray(v)) throw bad('body.' + name, '必须是数组');
  if (v.length > maxLen) throw bad('body.' + name, '最多 ' + maxLen + ' 个');
  for (const x of v) {
    if (typeof x !== 'string' || !x) throw bad('body.' + name, '元素必须是非空字符串');
    if (!state.files.has(x)) throw bad('body.' + name, '文件不存在：' + x);
  }
  return v;
}
function isoField(body, name, { required = false } = {}) {
  const v = body[name];
  if (v === undefined || v === null || v === '') {
    if (required) throw bad('body.' + name, '该字段必填');
    return null;
  }
  if (typeof v !== 'string' || Number.isNaN(Date.parse(v))) {
    throw bad('body.' + name, '必须是 ISO 8601 时间');
  }
  return v;
}

/* =========================================================================
 * 7. HTTP 基础
 * ========================================================================= */

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS',
  'Access-Control-Allow-Headers': 'Authorization,Content-Type,Idempotency-Key,X-Request-ID',
  'Access-Control-Expose-Headers': 'X-Request-ID,Content-Disposition',
};

function sendJson(res, reqId, status, payload) {
  const text = JSON.stringify(payload);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(text),
    'X-Request-ID': reqId,
    'Cache-Control': 'no-store',
    ...CORS,
  });
  res.end(text);
}
function sendOk(res, reqId, data, status = 200, message = 'ok') {
  sendJson(res, reqId, status, { code: 0, message, data: data ?? null, request_id: reqId });
}
function sendEnvelope(res, reqId, code, message, data = null) {
  const status = HTTP_OF_CODE[code] || 500;
  const payload = { code, message, data: data ?? null, request_id: reqId };
  if (code === 40103) payload.data = data ?? null;
  sendJson(res, reqId, status, payload);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on('data', (chunk) => {
      size += chunk.length;
      if (size > BODY_MAX_BYTES) {
        reject(bad('body', '请求体过大（上限 20MB）'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}

function parseJson(raw) {
  if (!raw || raw.length === 0) return {};
  try {
    return JSON.parse(raw.toString('utf8'));
  } catch {
    throw bad('body', 'JSON 格式错误');
  }
}

function parseMultipart(raw, contentType) {
  const m = /boundary=(?:"([^"]+)"|([^;]+))/i.exec(contentType || '');
  if (!m) throw bad('header.Content-Type', '缺少 multipart boundary');
  const boundary = Buffer.from('--' + (m[1] || m[2]).trim());
  const parts = [];
  let pos = raw.indexOf(boundary);
  if (pos < 0) throw bad('body', 'multipart 报文不完整');
  while (true) {
    pos += boundary.length;
    const tail = raw.slice(pos, pos + 2).toString('latin1');
    if (tail === '--') break;
    if (tail === '\r\n') pos += 2;
    const headerEnd = raw.indexOf('\r\n\r\n', pos);
    if (headerEnd < 0) break;
    const headerText = raw.slice(pos, headerEnd).toString('utf8');
    const dataStart = headerEnd + 4;
    const next = raw.indexOf(boundary, dataStart);
    if (next < 0) break;
    let dataEnd = next;
    if (raw[dataEnd - 2] === 0x0d && raw[dataEnd - 1] === 0x0a) dataEnd -= 2;
    const headers = {};
    for (const line of headerText.split('\r\n')) {
      const i = line.indexOf(':');
      if (i > 0) headers[line.slice(0, i).trim().toLowerCase()] = line.slice(i + 1).trim();
    }
    const disposition = headers['content-disposition'] || '';
    const nameMatch = /name="([^"]*)"/.exec(disposition);
    const fileMatch = /filename="([^"]*)"/.exec(disposition);
    parts.push({
      name: nameMatch ? nameMatch[1] : null,
      filename: fileMatch ? fileMatch[1] : null,
      contentType: headers['content-type'] || null,
      data: raw.slice(dataStart, dataEnd),
    });
    pos = next;
  }
  return parts;
}

/* =========================================================================
 * 8. 路由表
 * ========================================================================= */

const routes = [];
function route(method, pattern, handler) {
  const names = [...pattern.matchAll(/:([a-zA-Z_]+)/g)].map((m) => m[1]);
  const re = new RegExp('^' + pattern.replace(/:([a-zA-Z_]+)/g, '([^/]+)') + '$');
  routes.push({ method, re, handler, names });
}

function pageOf(list, query) {
  const page = Math.max(1, Number.parseInt(query.get('page') || '1', 10) || 1);
  let size = Number.parseInt(query.get('size') || '20', 10) || 20;
  size = Math.min(100, Math.max(1, size));
  const start = (page - 1) * size;
  return { items: list.slice(start, start + size), total: list.length, page, size };
}
function queryStr(query, name) {
  const v = query.get(name);
  return v === null || v === '' ? null : v;
}

/* ---------------------------- 7.1 通用 ---------------------------- */

route('GET', '/healthz', ({ res, reqId }) => {
  sendOk(res, reqId, { status: 'ok', service: 'community-mock', contract: 'v1.8', time: iso() });
});

route('GET', '/api/v1/dicts', ({ res, reqId, user }) => {
  // §12 仅 SA/ADMIN/ACCOUNTANT 持有 admin:dict:read，但 Android 各角色「我的」页都会拉字典，
  // 故这里只要求登录（放宽点已记入 README 的 known_gaps）。
  if (!user) throw new ApiError(40101, '令牌无效');
  const dict = (entries) => entries.map(([code, label], i) => ({ code, label, sort: i + 1 }));
  sendOk(res, reqId, {
    role: ALL_ROLES.map((code, i) => ({ code, label: ROLE_LABEL[code], sort: i + 1 })),
    user_status: dict([['ACTIVE', '启用'], ['DISABLED', '停用']]),
    device: dict([['pc', 'PC 管理后台'], ['android', 'Android 移动端']]),
    enable_status: dict([['ENABLED', '启用'], ['DISABLED', '停用']]),
    collection_item_type: dict([['PROPERTY_FEE', '物业费'], ['SANITATION_FEE', '卫生费'], ['PARKING_FEE', '停车费'], ['OTHER', '其他']]),
    payment_channel: dict([['MOCK_QR', '模拟扫码'], ['OFFLINE_REGISTER', '线下登记'], ['CASH', '现金']]),
    billing_biz_type: dict([['UTILITY_WATER', '水费'], ['UTILITY_ELECTRIC', '电费'], ['RENT', '公共租金'], ['COLLECTION', '统一收款']]),
    reading_status: dict([['SUBMITTED', '已提交'], ['BILLED', '已出账']]),
    notification_type: dict([['BILL_CONFIRMED', '账单待缴'], ['BILL_OVERDUE', '账单逾期'], ['PAYMENT_SUCCESS', '缴费成功']]),
    contract_status: dict([['ACTIVE', '生效'], ['TERMINATED', '已终止']]),
    rent_plan_status: dict([['PENDING_CONFIRM', '待确认'], ['CONFIRMED', '已确认'], ['PENDING', '待缴费'], ['OVERDUE', '已逾期'], ['PAID', '已缴清'], ['CANCELLED', '已作废']]),
    patrol_category: dict([['FIRE', '消防'], ['SECURITY', '治安'], ['FACILITY', '设施'], ['ENVIRONMENT', '环境']]),
    patrol_type: dict([['MERCHANT_DAILY', '自建房商户日常'], ['COMPLEX_PERIODIC', '综合楼定期'], ['LICENSE_INSTANT', '经营许可即时'], ['FIRE_ARCHIVE', '火警专档']]),
    hazard_type: dict([['FIRE', '消防'], ['ELECTRIC', '电气'], ['GAS', '燃气'], ['STRUCTURE', '结构'], ['OTHER', '其他']]),
    hazard_level: dict([['LOW', '低'], ['MEDIUM', '中'], ['HIGH', '高'], ['CRITICAL', '紧急']]),
    patrol_status: dict([['NORMAL', '正常'], ['OPEN', '待整改'], ['RECTIFYING', '整改中'], ['CLOSED', '已闭环']]),
    team_member_status: dict([['ACTIVE', '在册'], ['INACTIVE', '离队']]),
    checkin_status: dict([['CHECKED_IN', '已签到'], ['CHECKED_OUT', '已签退']]),
    team_incident_status: dict([['OPEN', '待处置'], ['HANDLED', '已处置'], ['CLOSED', '已关闭']]),
  });
});

/* ---------------------------- 3. 认证 ---------------------------- */

const LOGIN_MAX_FAILS = 5;
const LOGIN_LOCK_MS = 3 * 60 * 1000;

route('POST', '/api/v1/auth/login', ({ req, res, reqId, body }) => {
  const b = asObject(body);
  const username = strField(b, 'username', { required: true, min: 3, max: 32 });
  const password = strField(b, 'password', { required: true, min: 1, max: 128 });
  const device = oneOf(b, 'device', ['pc', 'android']) || 'pc';

  const key = username + '|' + (req.socket.remoteAddress || '');
  const fail = state.loginFails.get(key);
  if (fail && fail.until > Date.now()) {
    const retry = Math.ceil((fail.until - Date.now()) / 1000);
    throw new ApiError(40103, '登录失败次数过多，请 ' + retry + ' 秒后再试', { retry_after: retry });
  }

  const user = state.users.find((u) => u.username === username);
  if (!user || user.password !== password) {
    const prev = fail && fail.until > 0 && fail.until <= Date.now() ? null : fail;
    const next = { count: (prev ? prev.count : 0) + 1, until: 0 };
    if (next.count >= LOGIN_MAX_FAILS) next.until = Date.now() + LOGIN_LOCK_MS;
    state.loginFails.set(key, next);
    throw new ApiError(40104, '账号或密码错误');
  }
  if (user.status === 'DISABLED') throw new ApiError(40102, '账号已停用，请联系管理员');
  if (device === 'pc' && !user.roles.some((r) => PC_ROLES.includes(r))) {
    throw new ApiError(40301, '该账号没有 PC 后台角色，请使用 Android 端登录');
  }
  state.loginFails.delete(key);
  user.last_login_at = iso();
  const tokens = issueTokens(user, device);
  sendOk(res, reqId, { ...tokens, user: userPublic(user) });
});

route('POST', '/api/v1/auth/refresh', ({ res, reqId, body }) => {
  const b = asObject(body);
  const token = strField(b, 'refresh_token', { required: true, max: 512 });
  const rec = state.refreshTokens.get(token);
  if (!rec) throw new ApiError(40101, '刷新令牌无效，请重新登录');
  if (rec.revoked) {
    // 已作废 refresh 被重放：按文档吊销该用户全部 refresh。
    revokeAllRefresh(rec.user_id);
    throw new ApiError(40101, '刷新令牌已作废（检测到重放），该账号全部刷新令牌已吊销');
  }
  if (rec.exp <= Date.now()) throw new ApiError(40101, '刷新令牌已过期，请重新登录');
  const user = findUser(rec.user_id);
  if (!user) throw new ApiError(40101, '刷新令牌无效，请重新登录');
  if (user.status === 'DISABLED') throw new ApiError(40102, '账号已停用，请联系管理员');
  rec.revoked = true;
  const tokens = issueTokens(user, rec.device);
  sendOk(res, reqId, tokens);
});

route('POST', '/api/v1/auth/logout', ({ res, reqId, body, user }) => {
  const refresh = body && typeof body === 'object' ? body.refresh_token : null;
  if (typeof refresh === 'string') {
    const rec = state.refreshTokens.get(refresh);
    if (rec && rec.user_id === user.id) rec.revoked = true;
  }
  const at = state.accessTokens.get(user.__token);
  if (at) at.revoked = true;
  sendOk(res, reqId, null, 200, '已登出');
});

route('GET', '/api/v1/auth/me', ({ res, reqId, user }) => {
  sendOk(res, reqId, userPublic(user));
});

route('POST', '/api/v1/auth/password/change', ({ res, reqId, body, user }) => {
  const b = asObject(body);
  const oldPassword = strField(b, 'old_password', { required: true, max: 128 });
  const newPassword = strField(b, 'new_password', { required: true, min: 8, max: 128 });
  if (oldPassword !== user.password) throw new ApiError(40104, '原密码错误');
  if (!/[A-Za-z]/.test(newPassword) || !/[0-9]/.test(newPassword)) {
    throw bad('body.new_password', '新密码必须同时包含字母和数字');
  }
  if (newPassword === oldPassword) throw bad('body.new_password', '新密码不能与原密码相同');
  user.password = newPassword;
  revokeAll(user.id);
  sendOk(res, reqId, null, 200, '密码已修改，请重新登录');
});

/* ---------------------------- 6. 文件 ---------------------------- */

const ALLOWED_EXT = ['jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp', 'pdf', 'xlsx', 'xls', 'csv'];

route('POST', '/api/v1/admin/files', ({ req, res, reqId, raw, user }) => {
  requirePerm(user, 'file:upload');
  const key = requireIdemKey(req);
  const parts = parseMultipart(raw, req.headers['content-type']);
  const filePart = parts.find((p) => p.name === 'file' && p.filename);
  if (!filePart) throw bad('file', '缺少文件字段 file');
  if (filePart.data.length === 0) throw bad('file', '文件内容为空');
  if (filePart.data.length > FILE_MAX_BYTES) throw bad('file', '文件大小不能超过 20MB');
  const contentType = filePart.contentType || 'application/octet-stream';
  const ext = (filePart.filename.split('.').pop() || '').toLowerCase();
  const mimeOk = /^image\//i.test(contentType) || ['application/pdf', 'application/vnd.ms-excel',
    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', 'text/csv'].includes(contentType);
  if (!mimeOk && !ALLOWED_EXT.includes(ext)) {
    throw bad('file', '不支持的文件类型：' + contentType);
  }
  const bizType = parts.find((p) => p.name === 'biz_type');
  const bizId = parts.find((p) => p.name === 'biz_id');
  const bizTypeText = bizType ? bizType.data.toString('utf8') : '';
  const bizIdText = bizId ? bizId.data.toString('utf8') : '';
  if (bizTypeText.length > 32) throw bad('biz_type', '长度不能超过 32 位');
  if (bizIdText.length > 64) throw bad('biz_id', '长度不能超过 64 位');
  if (bizTypeText && !/^[A-Za-z0-9_-]+$/.test(bizTypeText)) throw bad('biz_type', '只能包含字母/数字/下划线/中划线');

  claimIdemKey('/api/v1/admin/files', key);
  const file = {
    id: newId(),
    original_name: filePart.filename,
    content_type: contentType,
    size: filePart.data.length,
    sha256: crypto.createHash('sha256').update(filePart.data).digest('hex'),
    biz_type: bizTypeText || null,
    biz_id: bizIdText || null,
    data: filePart.data,
    created_at: iso(),
  };
  state.files.set(file.id, file);
  sendOk(res, reqId, {
    id: file.id, original_name: file.original_name, content_type: file.content_type,
    size: file.size, sha256: file.sha256, biz_type: file.biz_type, biz_id: file.biz_id,
    created_at: file.created_at,
  }, 201);
});

route('POST', '/api/v1/admin/files/:file_id/url', ({ res, reqId, params, user }) => {
  requirePerm(user, 'file:upload');
  const file = state.files.get(params.file_id);
  if (!file) throw new ApiError(40401, '文件不存在');
  const token = crypto.randomBytes(24).toString('base64url');
  state.fileTokens.set(token, { file_id: file.id, exp: Date.now() + FILE_TOKEN_TTL * 1000 });
  sendOk(res, reqId, { url: '/api/v1/files/' + file.id + '/content?token=' + token, expires_in: FILE_TOKEN_TTL });
});

route('GET', '/api/v1/files/:file_id/content', ({ res, reqId, params, query }) => {
  const token = query.get('token');
  const rec = token ? state.fileTokens.get(token) : null;
  if (!rec || rec.file_id !== params.file_id) throw new ApiError(40101, '文件令牌无效');
  if (rec.exp <= Date.now()) throw new ApiError(40101, '文件令牌已过期');
  const file = state.files.get(params.file_id);
  if (!file) throw new ApiError(40401, '文件不存在');
  res.writeHead(200, {
    'Content-Type': file.content_type || 'application/octet-stream',
    'Content-Length': file.data.length,
    'Content-Disposition': 'attachment; filename="' + encodeURIComponent(file.original_name) + '"',
    'X-Request-ID': reqId,
    ...CORS,
  });
  res.end(file.data);
});

/* ---------------------------- 7. 统一收款 ---------------------------- */

function collectorScope(user) {
  // PC 管理角色不受限；Android 收款员必须同时命中 areas 与 items。
  if (isAdmin(user)) return null;
  return {
    areas: user.data_scope.areas || [],
    items: user.data_scope.items || [],
  };
}

function itemVisible(user, item) {
  const scope = collectorScope(user);
  if (!scope) return true;
  if (!scope.areas.length || !scope.items.length) return false;
  return scope.areas.includes(item.area_id) && scope.items.includes(item.id);
}

route('GET', '/api/v1/collection/items', ({ res, reqId, user, query }) => {
  requirePerm(user, 'collection:item:read');
  const status = queryStr(query, 'status');
  const areaId = queryStr(query, 'area_id');
  const category = queryStr(query, 'category');
  const keyword = queryStr(query, 'keyword');
  let list = state.items.filter((i) => !i.deleted && itemVisible(user, i));
  if (status) list = list.filter((i) => i.status === status);
  if (areaId) list = list.filter((i) => i.area_id === areaId);
  if (category) list = list.filter((i) => i.category === category);
  if (keyword) list = list.filter((i) => (i.name + i.code).includes(keyword));
  list = list.slice().sort((a, b) => a.sort - b.sort);
  sendOk(res, reqId, pageOf(list.map(itemDto), query));
});

route('GET', '/api/v1/collection/items/:item_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'collection:item:read');
  const item = findItem(params.item_id);
  if (!item) throw new ApiError(40401, '收款事项不存在');
  if (!itemVisible(user, item)) throw new ApiError(40301, '该收款事项不在你的数据范围内');
  sendOk(res, reqId, itemDto(item));
});

/* v1.8 §7.6 收款码要素：二维码由前端按事项本地渲染，后端只下发要素 */
route('GET', '/api/v1/collection/items/:item_id/qr-card', ({ res, reqId, user, params }) => {
  requirePerm(user, 'collection:item:read');
  const item = findItem(params.item_id);
  if (!item) throw new ApiError(40401, '收款事项不存在');
  if (!itemVisible(user, item)) throw new ApiError(40301, '该收款事项不在你的数据范围内');
  const account = state.accounts.find((a) => a.id === item.account_id) || null;
  const day = today();
  /* 当前登录收款人本人、本事项、当天（本地时区自然日）的收款 */
  const mine = state.payments.filter((p) => p.collector_id === user.id && p.item_id === item.id &&
    String(p.paid_at).slice(0, 10) === day);
  const qrEnabled = item.status === 'ENABLED' && !!account && account.status === 'ENABLED';
  sendOk(res, reqId, {
    item_id: item.id,
    code: item.code,
    name: item.name,
    category: item.category,
    area_id: item.area_id,
    status: item.status,
    default_amount_fen: item.default_amount_fen,
    account_name: account ? account.name : '',
    account_holder: account ? account.account_holder : '',
    account_no_tail: account && account.account_no ? account.account_no.slice(-4) : '',
    qr_status: qrEnabled ? 'GENERATED' : 'PENDING',
    collector_name: user.real_name,
    today_count: mine.length,
    today_amount_fen: mine.reduce((s, p) => s + p.amount_fen, 0),
  });
});

function createPaymentRecord({ user, bizType, channel, itemId, itemName, areaId, amountFen, payerName, payerPhone, payerRef, paidAt, remark, orderId, orderNo, receiptFileId }) {
  const payment = {
    id: newId(),
    payment_no: 'SK' + stamp() + rand6(),
    biz_type: bizType,
    channel,
    item_id: itemId || null,
    item_name: itemName || '',
    area_id: areaId || null,
    amount_fen: amountFen,
    payer_name: payerName || '',
    payer_phone: payerPhone || null,
    payer_ref: payerRef || '',
    collector_id: user.id,
    collector_name: user.real_name,
    paid_at: paidAt || iso(),
    remark: remark || '',
    order_id: orderId || null,
    order_no: orderNo || null,
    receipt_file_id: receiptFileId || null,
    created_at: iso(),
  };
  state.payments.push(payment);
  state.ledgers.push({
    id: newId(),
    entry_no: 'LZ' + stamp() + rand6(),
    payment_record_id: payment.id,
    payment_no: payment.payment_no,
    biz_type: bizType,
    direction: 'IN',
    amount_fen: amountFen,
    occurred_at: payment.paid_at,
    area_id: areaId || null,
    item_id: itemId || null,
    item_name: itemName || '',
    summary: (itemName || '缴费') + ' ' + (amountFen / 100).toFixed(2) + ' 元',
    created_at: iso(),
  });
  return payment;
}

route('POST', '/api/v1/payments/confirm', ({ req, res, reqId, body, user, pathname }) => {
  const key = requireIdemKey(req);
  const b = asObject(body);
  const itemId = strField(b, 'item_id', { max: 64 });
  const orderId = strField(b, 'order_id', { max: 64 });
  if (!itemId && !orderId) throw bad('body.item_id', 'item_id 与 order_id 必须二选一');
  if (itemId && orderId) throw bad('body.item_id', 'item_id 与 order_id 只能二选一');
  const amountFen = intField(b, 'amount_fen', { required: true, min: 1, max: 1000000000 });
  const payerName = strField(b, 'payer_name', { max: 64 });
  const payerPhone = strField(b, 'payer_phone', { max: 11 });
  const payerRef = strField(b, 'payer_ref', { max: 64 });
  const remark = strField(b, 'remark', { max: 255 });
  const paidAt = isoField(b, 'paid_at');
  const channelIn = strField(b, 'channel', { max: 32 });
  const receiptFileId = strField(b, 'receipt_file_id', { max: 64 });
  if (payerPhone && !/^1\d{10}$/.test(payerPhone)) throw bad('body.payer_phone', '必须是 11 位手机号');
  if (receiptFileId && !state.files.has(receiptFileId)) throw bad('body.receipt_file_id', '凭证文件不存在');

  claimIdemKey(pathname, key);

  if (itemId) {
    requirePerm(user, 'payment:confirm');
    const item = findItem(itemId);
    if (!item) throw new ApiError(40401, '收款事项不存在');
    if (!itemVisible(user, item)) throw new ApiError(40301, '该收款事项不在你的数据范围内');
    if (item.status !== 'ENABLED') throw bad('body.item_id', '收款事项未启用');
    if (channelIn && channelIn !== 'MOCK_QR') throw bad('body.channel', '统一收款渠道固定为 MOCK_QR');
    const payment = createPaymentRecord({
      user, bizType: 'COLLECTION', channel: 'MOCK_QR',
      itemId: item.id, itemName: item.name, areaId: item.area_id,
      amountFen, payerName, payerPhone, payerRef, paidAt, remark,
    });
    sendOk(res, reqId, paymentDto(payment), 201);
    return;
  }

  const order = findOrder(orderId);
  if (!order) throw new ApiError(40401, '订单不存在');
  const isUtility = String(order.biz_type).startsWith('UTILITY');
  if (!['PENDING', 'OVERDUE'].includes(order.status)) {
    throw bad('body.order_id', '订单状态为 ' + order.status + '，不允许支付');
  }
  const remaining = order.payable_fen - order.paid_fen;
  if (amountFen !== remaining) throw bad('body.amount_fen', '金额必须等于订单待缴金额 ' + remaining + ' 分');

  let channel = 'MOCK_QR';
  if (!isUtility) {
    /* §9.4 公共租金只允许线下登记 */
    requirePerm(user, 'rent:bill:pay');
    if (!isAdmin(user) && order.payer_user_id !== user.id) throw new ApiError(40301, '只能支付本人订单');
    if (channelIn && channelIn !== 'OFFLINE_REGISTER') throw bad('body.channel', '公共租金只允许 OFFLINE_REGISTER');
    channel = 'OFFLINE_REGISTER';
  } else if (channelIn === 'OFFLINE_REGISTER') {
    /* v1.8 §8.5 线下缴费登记：需 utility:bill:confirm，且账单 group_id 在 data_scope.groups 内 */
    requirePerm(user, 'utility:bill:confirm');
    const bill = order.ref_type === 'BILL' ? findBill(order.ref_id) : null;
    if (!bill) throw bad('body.order_id', '订单未关联水电账单，不能线下登记');
    if (!isAdmin(user) && !(groupScopeOf(user) || []).includes(bill.group_id)) {
      throw new ApiError(40301, '该账单不属于你的居民小组（data_scope.groups）');
    }
    channel = 'OFFLINE_REGISTER';
  } else if (!channelIn || channelIn === 'MOCK_QR') {
    /* §8.5 线上支付：居民本人，PC 管理员可代付 */
    requirePerm(user, 'utility:bill:pay');
    if (!isAdmin(user) && order.payer_user_id !== user.id) throw new ApiError(40301, '只能支付本人订单');
  } else {
    throw bad('body.channel', '取值必须是 MOCK_QR / OFFLINE_REGISTER');
  }

  order.paid_fen += amountFen;
  order.status = 'PAID';
  let itemName = '公共租金';
  let payerRefOut = payerRef;
  if (order.ref_type === 'BILL') {
    const bill = findBill(order.ref_id);
    if (bill) {
      bill.status = 'PAID';
      bill.updated_at = iso();
      itemName = bill.biz_type === 'UTILITY_WATER' ? '水费' : '电费';
      payerRefOut = payerRef || bill.payer_ref;
      pushNotification(bill.payer_user_id, 'PAYMENT_SUCCESS', '缴费成功',
        bill.period_no + ' ' + itemName + ' ' + (amountFen / 100).toFixed(2) + ' 元已缴纳成功',
        'UTILITY_BILL', bill.id);
    }
  } else if (order.ref_type === 'PLAN') {
    const plan = findPlan(order.ref_id);
    if (plan) {
      plan.status = 'PAID';
      plan.paid_fen = plan.paid_fen + amountFen;
      itemName = '公共租金';
      payerRefOut = payerRef || plan.property_ref;
      pushNotification(plan.tenant_user_id, 'PAYMENT_SUCCESS', '缴费成功',
        plan.period_no + ' 租金 ' + (amountFen / 100).toFixed(2) + ' 元已登记', 'RENT_PLAN', plan.id);
    }
  }
  const payment = createPaymentRecord({
    user, bizType: order.biz_type, channel,
    itemId: null, itemName, areaId: null,
    amountFen, payerName, payerPhone, payerRef: payerRefOut, paidAt, remark,
    orderId: order.id, orderNo: order.order_no, receiptFileId,
  });
  sendOk(res, reqId, paymentDto(payment), 201);
});

function canReadPayments(user) {
  return hasPerm(user, 'payment:record:read') || user.roles.includes('RESIDENT') || user.roles.includes('TENANT');
}

route('GET', '/api/v1/payments/summary', ({ res, reqId, user, query }) => {
  requirePerm(user, 'payment:record:read');
  const groupBy = queryStr(query, 'group_by') || 'day';
  if (!['day', 'month', 'item', 'collector'].includes(groupBy)) {
    throw bad('group_by', '取值必须是 day / month / item / collector');
  }
  const dateFrom = queryStr(query, 'date_from') || today().slice(0, 8) + '01';
  const dateTo = queryStr(query, 'date_to') || today();
  let list = state.payments.filter((p) => {
    const d = (p.paid_at || '').slice(0, 10);
    return d >= dateFrom && d <= dateTo;
  });
  if (!isAdmin(user)) {
    list = list.filter((p) => p.collector_id === user.id || p.payer_user_id === user.id);
  }
  const map = new Map();
  for (const p of list) {
    let key;
    let name = null;
    if (groupBy === 'day') key = (p.paid_at || '').slice(0, 10);
    else if (groupBy === 'month') key = (p.paid_at || '').slice(0, 7);
    else if (groupBy === 'item') { key = p.item_id || p.order_id || '(order)'; name = p.item_name; }
    else { key = p.collector_id || '(none)'; name = p.collector_name; }
    const g = map.get(key) || { key, name, amount_fen: 0, count: 0 };
    g.amount_fen += p.amount_fen;
    g.count += 1;
    map.set(key, g);
  }
  const groups = [...map.values()].sort((a, b) => String(a.key).localeCompare(String(b.key)));
  sendOk(res, reqId, {
    total_amount_fen: list.reduce((s, p) => s + p.amount_fen, 0),
    count: list.length,
    group_by: groupBy,
    groups,
  });
});

route('GET', '/api/v1/payments', ({ res, reqId, user, query }) => {
  if (!canReadPayments(user)) throw new ApiError(40301, '无权限：缺少 payment:record:read');
  let list = state.payments.slice();
  if (!isAdmin(user)) {
    list = list.filter((p) => p.collector_id === user.id || p.payer_user_id === user.id);
  }
  const itemId = queryStr(query, 'item_id');
  const areaId = queryStr(query, 'area_id');
  const collectorId = queryStr(query, 'collector_id');
  const dateFrom = queryStr(query, 'date_from');
  const dateTo = queryStr(query, 'date_to');
  const keyword = queryStr(query, 'keyword');
  if (itemId) list = list.filter((p) => p.item_id === itemId);
  if (areaId) list = list.filter((p) => p.area_id === areaId);
  if (collectorId && isAdmin(user)) list = list.filter((p) => p.collector_id === collectorId);
  if (dateFrom) list = list.filter((p) => (p.paid_at || '').slice(0, 10) >= dateFrom);
  if (dateTo) list = list.filter((p) => (p.paid_at || '').slice(0, 10) <= dateTo);
  if (keyword) list = list.filter((p) => (p.payment_no + (p.payer_name || '') + (p.payer_ref || '')).includes(keyword));
  list.sort((a, b) => String(b.paid_at).localeCompare(String(a.paid_at)));
  sendOk(res, reqId, pageOf(list.map(paymentDto), query));
});

route('GET', '/api/v1/payments/:payment_id', ({ res, reqId, user, params }) => {
  if (!canReadPayments(user)) throw new ApiError(40301, '无权限：缺少 payment:record:read');
  const p = state.payments.find((x) => x.id === params.payment_id);
  if (!p) throw new ApiError(40401, '收款流水不存在');
  if (!isAdmin(user) && p.collector_id !== user.id && p.payer_user_id !== user.id) {
    throw new ApiError(40301, '不能查看他人的收款流水');
  }
  sendOk(res, reqId, paymentDto(p));
});

/* ---------------------------- 8. 水电 ---------------------------- */

function groupScopeOf(user) {
  if (isAdmin(user)) return null;
  return user.data_scope.groups || [];
}

function meterVisible(user, meter) {
  const groups = groupScopeOf(user);
  if (!groups) return true;
  if (!groups.length) return false;
  return groups.includes(meter.group_id);
}

route('GET', '/api/v1/utility/meters', ({ res, reqId, user, query }) => {
  requirePerm(user, 'utility:meter:read');
  let list = state.meters.filter((m) => !m.deleted && meterVisible(user, m));
  const areaId = queryStr(query, 'area_id');
  const groupId = queryStr(query, 'group_id');
  const status = queryStr(query, 'status');
  const bizType = queryStr(query, 'biz_type');
  const keyword = queryStr(query, 'keyword');
  if (areaId) list = list.filter((m) => m.area_id === areaId);
  if (groupId) list = list.filter((m) => m.group_id === groupId);
  if (status) list = list.filter((m) => m.status === status);
  if (bizType) list = list.filter((m) => m.biz_type === bizType);
  if (keyword) list = list.filter((m) => (m.meter_no + m.payer_ref + m.holder_name).includes(keyword));
  sendOk(res, reqId, pageOf(list.map(meterDto), query));
});

route('GET', '/api/v1/utility/meters/:meter_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'utility:meter:read');
  const meter = state.meters.find((m) => m.id === params.meter_id && !m.deleted);
  if (!meter) throw new ApiError(40401, '表计不存在');
  if (!meterVisible(user, meter)) throw new ApiError(40301, '该表计不在你的数据范围内');
  sendOk(res, reqId, meterDto(meter));
});

function latestReading(meterId, excludeId) {
  const list = state.readings.filter((r) => r.meter_id === meterId && r.id !== excludeId);
  if (!list.length) return null;
  list.sort((a, b) => (a.period_no === b.period_no ? 0 : a.period_no < b.period_no ? -1 : 1));
  return list[list.length - 1];
}

route('POST', '/api/v1/utility/readings', ({ res, reqId, body, user }) => {
  requirePerm(user, 'utility:reading:create');
  const b = asObject(body);
  const meterId = strField(b, 'meter_id', { required: true, max: 64 });
  const periodNo = strField(b, 'period_no', { required: true, max: 7 });
  if (!/^\d{4}-\d{2}$/.test(periodNo)) throw bad('body.period_no', '账期格式必须是 YYYY-MM');
  const currentReading = numField(b, 'current_reading', { required: true, min: 0 });
  const readAt = isoField(b, 'read_at');
  const photoFileId = strField(b, 'photo_file_id', { max: 64 });
  const remark = strField(b, 'remark', { max: 255 });
  if (photoFileId && !state.files.has(photoFileId)) throw bad('body.photo_file_id', '照片文件不存在');

  const meter = state.meters.find((m) => m.id === meterId && !m.deleted);
  if (!meter) throw new ApiError(40401, '表计不存在');
  if (!meterVisible(user, meter)) throw new ApiError(40301, '该表计不在你的数据范围内');
  if (state.readings.some((r) => r.meter_id === meterId && r.period_no === periodNo)) {
    throw new ApiError(40904, '该表计 ' + periodNo + ' 账期已存在抄表记录');
  }
  const prev = latestReading(meterId, null);
  const previousReading = prev ? prev.current_reading : meter.initial_reading;
  if (currentReading < previousReading) {
    throw bad('body.current_reading', '本次读数不能小于上次读数 ' + previousReading);
  }
  const reading = {
    id: newId(),
    meter_id: meter.id,
    meter_no: meter.meter_no,
    period_no: periodNo,
    previous_reading: previousReading,
    current_reading: currentReading,
    usage_value: round2(currentReading - previousReading),
    read_at: readAt || iso(),
    read_by: user.id,
    read_by_name: user.real_name,
    photo_file_id: photoFileId || null,
    status: 'SUBMITTED',
    remark: remark || '',
    created_at: iso(),
  };
  state.readings.push(reading);
  sendOk(res, reqId, readingDto(reading), 201);
});

route('GET', '/api/v1/utility/readings', ({ res, reqId, user, query }) => {
  requirePerm(user, 'utility:reading:read');
  let list = state.readings.slice();
  if (!isAdmin(user)) {
    const meters = new Map(state.meters.map((m) => [m.id, m]));
    list = list.filter((r) => {
      const m = meters.get(r.meter_id);
      return m ? meterVisible(user, m) : false;
    });
  }
  const meterId = queryStr(query, 'meter_id');
  const periodNo = queryStr(query, 'period_no');
  const areaId = queryStr(query, 'area_id');
  const groupId = queryStr(query, 'group_id');
  const status = queryStr(query, 'status');
  const meterById = new Map(state.meters.map((m) => [m.id, m]));
  const filterMeters = (r) => {
    const m = meterById.get(r.meter_id);
    if (!m) return false;
    if (areaId && m.area_id !== areaId) return false;
    if (groupId && m.group_id !== groupId) return false;
    return true;
  };
  if (meterId) list = list.filter((r) => r.meter_id === meterId);
  if (periodNo) list = list.filter((r) => r.period_no === periodNo);
  if (status) list = list.filter((r) => r.status === status);
  if (areaId || groupId) list = list.filter(filterMeters);
  list.sort((a, b) => (a.period_no === b.period_no ? String(b.read_at).localeCompare(String(a.read_at)) : a.period_no < b.period_no ? 1 : -1));
  sendOk(res, reqId, pageOf(list.map(readingDto), query));
});

route('GET', '/api/v1/utility/readings/:reading_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'utility:reading:read');
  const reading = state.readings.find((r) => r.id === params.reading_id);
  if (!reading) throw new ApiError(40401, '抄表记录不存在');
  const meter = state.meters.find((m) => m.id === reading.meter_id);
  if (meter && !meterVisible(user, meter)) throw new ApiError(40301, '该抄表记录不在你的数据范围内');
  sendOk(res, reqId, readingDto(reading));
});

function priceRuleFor(bizType, areaId, periodNo) {
  const dateInPeriod = periodNo + '-01';
  const rules = state.prices.filter((p) => p.biz_type === bizType && p.status === 'ENABLED'
    && p.effective_from <= dateInPeriod && (!p.effective_to || p.effective_to >= dateInPeriod));
  const exact = rules.find((p) => p.area_id === areaId);
  const global = rules.find((p) => !p.area_id);
  return exact || global || null;
}

route('POST', '/api/v1/utility/bills/generate', ({ res, reqId, body, user }) => {
  requirePerm(user, 'utility:bill:manage');
  const b = asObject(body);
  const periodNo = strField(b, 'period_no', { required: true, max: 7 });
  if (!/^\d{4}-\d{2}$/.test(periodNo)) throw bad('body.period_no', '账期格式必须是 YYYY-MM');
  const bizType = oneOf(b, 'biz_type', ['UTILITY_WATER', 'UTILITY_ELECTRIC']);
  const areaId = strField(b, 'area_id', { max: 64 });
  const groupId = strField(b, 'group_id', { max: 64 });
  const dueDate = strField(b, 'due_date', { max: 10 }) || defaultDueDate(periodNo);

  let readings = state.readings.filter((r) => r.period_no === periodNo && r.status === 'SUBMITTED');
  const meterById = new Map(state.meters.map((m) => [m.id, m]));
  if (bizType) readings = readings.filter((r) => (meterById.get(r.meter_id) || {}).biz_type === bizType);
  if (areaId) readings = readings.filter((r) => (meterById.get(r.meter_id) || {}).area_id === areaId);
  if (groupId) readings = readings.filter((r) => (meterById.get(r.meter_id) || {}).group_id === groupId);
  if (!isAdmin(user)) {
    const groups = groupScopeOf(user) || [];
    readings = readings.filter((r) => groups.includes((meterById.get(r.meter_id) || {}).group_id));
  }

  const skipped = [];
  let created = 0;
  for (const reading of readings) {
    const meter = meterById.get(reading.meter_id);
    if (!meter) {
      skipped.push({ reading_id: reading.id, meter_no: '', reason: '表计不存在' });
      continue;
    }
    const hasBill = state.bills.some((x) => x.meter_id === meter.id && x.period_no === periodNo && x.status !== 'CANCELLED');
    if (hasBill) {
      skipped.push({ reading_id: reading.id, meter_no: meter.meter_no, reason: '该账期已有有效账单' });
      continue;
    }
    const price = priceRuleFor(meter.biz_type, meter.area_id, periodNo);
    if (!price) {
      skipped.push({ reading_id: reading.id, meter_no: meter.meter_no, reason: '未配置有效价格规则' });
      continue;
    }
    const amount = Math.round(reading.usage_value * price.unit_price_fen) + (price.fixed_fee_fen || 0);
    if (amount <= 0) {
      skipped.push({ reading_id: reading.id, meter_no: meter.meter_no, reason: '金额为 0' });
      continue;
    }
    addBill({
      id: newId(), biz_type: meter.biz_type, period_no: periodNo,
      payer_user_id: meter.resident_user_id, payer_name: meter.holder_name,
      payer_ref: meter.payer_ref, area_id: meter.area_id, group_id: meter.group_id,
      meter_id: meter.id, meter_no: meter.meter_no,
      usage_value: reading.usage_value, unit_price_fen: price.unit_price_fen,
      fixed_fee_fen: price.fixed_fee_fen || 0, amount_fen: amount,
      status: 'PENDING_CONFIRM', due_date: dueDate,
    });
    reading.status = 'BILLED';
    created += 1;
  }
  sendOk(res, reqId, { period_no: periodNo, created, skipped });
});

function defaultDueDate(periodNo) {
  const [y, m] = periodNo.split('-').map(Number);
  const d = new Date(Date.UTC(y, m - 1 + 1, 15));
  return d.toISOString().slice(0, 10);
}

function billVisible(user, bill) {
  if (isAdmin(user)) return true;
  if (user.roles.includes('RESIDENT')) return bill.payer_user_id === user.id;
  const groups = groupScopeOf(user) || [];
  return groups.length > 0 && groups.includes(bill.group_id);
}

route('GET', '/api/v1/utility/bills', ({ res, reqId, user, query }) => {
  requirePerm(user, 'utility:bill:read');
  let list = state.bills.filter((b) => billVisible(user, b));
  const bizType = queryStr(query, 'biz_type');
  const periodNo = queryStr(query, 'period_no');
  const areaId = queryStr(query, 'area_id');
  const groupId = queryStr(query, 'group_id');
  const status = queryStr(query, 'status');
  const keyword = queryStr(query, 'keyword');
  if (bizType) list = list.filter((b) => b.biz_type === bizType);
  if (periodNo) list = list.filter((b) => b.period_no === periodNo);
  if (areaId) list = list.filter((b) => b.area_id === areaId);
  if (groupId) list = list.filter((b) => b.group_id === groupId);
  if (status) list = list.filter((b) => b.status === status);
  if (keyword) list = list.filter((b) => (b.bill_no + b.payer_ref + b.payer_name).includes(keyword));
  list.sort((a, b) => (a.period_no === b.period_no ? String(b.created_at).localeCompare(String(a.created_at)) : a.period_no < b.period_no ? 1 : -1));
  sendOk(res, reqId, pageOf(list.map(billDto), query));
});

route('GET', '/api/v1/utility/bills/:bill_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'utility:bill:read');
  const bill = findBill(params.bill_id);
  if (!bill) throw new ApiError(40401, '账单不存在');
  if (!billVisible(user, bill)) throw new ApiError(40301, '该账单不在你的数据范围内');
  sendOk(res, reqId, billDto(bill));
});

function confirmBill(bill, user) {
  if (bill.status !== 'PENDING_CONFIRM') {
    throw bad('body.bill_id', '仅 PENDING_CONFIRM 账单可确认，当前状态 ' + bill.status);
  }
  const order = addOrder({
    id: newId(), biz_type: bill.biz_type, ref_type: 'BILL', ref_id: bill.id,
    payer_user_id: bill.payer_user_id, payable_fen: bill.amount_fen, due_date: bill.due_date,
  });
  bill.status = 'CONFIRMED';
  bill.order_id = order.id;
  bill.updated_at = iso();
  pushNotification(bill.payer_user_id, 'BILL_CONFIRMED', '水电账单待缴',
    bill.period_no + ' ' + (bill.biz_type === 'UTILITY_WATER' ? '水费' : '电费') + ' ' +
    (bill.amount_fen / 100).toFixed(2) + ' 元，请于 ' + bill.due_date + ' 前缴纳',
    'UTILITY_BILL', bill.id);
  return bill;
}

route('POST', '/api/v1/utility/bills/:bill_id/confirm', ({ res, reqId, user, params }) => {
  requirePerm(user, 'utility:bill:confirm');
  const bill = findBill(params.bill_id);
  if (!bill) throw new ApiError(40401, '账单不存在');
  if (!billVisible(user, bill)) throw new ApiError(40301, '该账单不在你的数据范围内');
  confirmBill(bill, user);
  sendOk(res, reqId, billDto(bill));
});

route('POST', '/api/v1/utility/bills/confirm', ({ res, reqId, user, body }) => {
  requirePerm(user, 'utility:bill:confirm');
  const b = asObject(body);
  const ids = b.bill_ids;
  if (!Array.isArray(ids) || ids.length === 0) throw bad('body.bill_ids', '必须是非空数组');
  const failed = [];
  let confirmed = 0;
  for (const id of ids) {
    const bill = findBill(id);
    if (!bill) { failed.push({ bill_id: id, reason: '账单不存在' }); continue; }
    if (!billVisible(user, bill)) { failed.push({ bill_id: id, reason: '不在数据范围内' }); continue; }
    if (bill.status !== 'PENDING_CONFIRM') { failed.push({ bill_id: id, reason: '状态不允许确认：' + bill.status }); continue; }
    confirmBill(bill, user);
    confirmed += 1;
  }
  sendOk(res, reqId, { confirmed, failed });
});

route('POST', '/api/v1/utility/bills/:bill_id/cancel', ({ res, reqId, user, params }) => {
  requirePerm(user, 'utility:bill:manage');
  const bill = findBill(params.bill_id);
  if (!bill) throw new ApiError(40401, '账单不存在');
  if (!billVisible(user, bill)) throw new ApiError(40301, '该账单不在你的数据范围内');
  if (!['PENDING_CONFIRM', 'CONFIRMED', 'OVERDUE'].includes(bill.status)) {
    throw new ApiError(40904, '账单状态为 ' + bill.status + '，不允许作废');
  }
  bill.status = 'CANCELLED';
  bill.updated_at = iso();
  if (bill.order_id) {
    const order = findOrder(bill.order_id);
    if (order) order.status = 'CANCELLED';
  }
  const reading = state.readings.find((r) => r.meter_id === bill.meter_id && r.period_no === bill.period_no);
  if (reading) reading.status = 'SUBMITTED';
  sendOk(res, reqId, billDto(bill));
});

route('GET', '/api/v1/utility/summary', ({ res, reqId, user, query }) => {
  requirePerm(user, 'utility:summary:read');
  const groupBy = queryStr(query, 'group_by') || 'status';
  if (!['status', 'area', 'group'].includes(groupBy)) throw bad('group_by', '取值必须是 status / area / group');
  let list = state.bills.filter((b) => billVisible(user, b));
  const bizType = queryStr(query, 'biz_type');
  const periodNo = queryStr(query, 'period_no');
  const areaId = queryStr(query, 'area_id');
  const groupId = queryStr(query, 'group_id');
  if (bizType) list = list.filter((b) => b.biz_type === bizType);
  if (periodNo) list = list.filter((b) => b.period_no === periodNo);
  if (areaId) list = list.filter((b) => b.area_id === areaId);
  if (groupId) list = list.filter((b) => b.group_id === groupId);
  const active = list.filter((b) => b.status !== 'CANCELLED');
  const paid = active.filter((b) => b.status === 'PAID');
  const map = new Map();
  for (const b of active) {
    const key = groupBy === 'status' ? b.status : groupBy === 'area' ? (b.area_id || '(none)') : (b.group_id || '(none)');
    const g = map.get(key) || { key, name: key, amount_fen: 0, count: 0 };
    g.amount_fen += b.amount_fen;
    g.count += 1;
    map.set(key, g);
  }
  sendOk(res, reqId, {
    receivable_fen: active.reduce((s, b) => s + b.amount_fen, 0),
    paid_fen: paid.reduce((s, b) => s + b.amount_fen, 0),
    outstanding_fen: active.filter((b) => b.status !== 'PAID').reduce((s, b) => s + b.amount_fen, 0),
    bill_count: active.length,
    paid_count: paid.length,
    overdue_count: active.filter((b) => b.status === 'OVERDUE').length,
    group_by: groupBy,
    groups: [...map.values()],
  });
});

/* ------------------- v1.8 §8.6 水电费自动对账（实时计算，不落库） ------------------- */

const RECON_SEVERITY = {
  BILL_AMOUNT_RULE_MISMATCH: 'HIGH',
  MISSING_ORDER: 'HIGH',
  BILL_ORDER_AMOUNT_MISMATCH: 'HIGH',
  ORDER_PAID_MISMATCH: 'HIGH',
  ORDER_STATUS_MISMATCH: 'HIGH',
  DUPLICATE_ORDER_PAYMENT: 'MEDIUM',
  BILL_STATUS_MISMATCH: 'MEDIUM',
  MISSING_PAYER_ACCOUNT: 'LOW',
};
const RECON_SUGGESTION = {
  BILL_AMOUNT_RULE_MISMATCH: '按价格规则重算账单金额',
  MISSING_ORDER: '为该账单补建缴费订单',
  BILL_ORDER_AMOUNT_MISMATCH: '核对订单应收与账单金额',
  ORDER_PAID_MISMATCH: '核对收款流水，修正订单已收金额',
  ORDER_STATUS_MISMATCH: '按实缴金额修正订单状态',
  DUPLICATE_ORDER_PAYMENT: '排查重复收款并冲正',
  BILL_STATUS_MISMATCH: '对齐账单与订单状态',
  MISSING_PAYER_ACCOUNT: '为账单绑定居民账号后再推送提醒',
};

route('GET', '/api/v1/utility/reconciliation', ({ res, reqId, user, query }) => {
  requirePerm(user, 'utility:summary:read');
  const periodNo = queryStr(query, 'period_no');
  const bizType = queryStr(query, 'biz_type');
  const areaId = queryStr(query, 'area_id');
  const groupId = queryStr(query, 'group_id');
  const severityFilter = queryStr(query, 'severity');
  if (severityFilter && !['HIGH', 'MEDIUM', 'LOW'].includes(severityFilter)) {
    throw bad('severity', '取值必须是 HIGH / MEDIUM / LOW');
  }
  let bills = state.bills.filter((b) => b.status !== 'CANCELLED' && billVisible(user, b));
  if (periodNo) bills = bills.filter((b) => b.period_no === periodNo);
  if (bizType) bills = bills.filter((b) => b.biz_type === bizType);
  if (areaId) bills = bills.filter((b) => b.area_id === areaId);
  if (groupId) bills = bills.filter((b) => b.group_id === groupId);

  const issues = [];
  const pushIssue = (issueType, bill, order, description, paymentNo = null, paidFen = null) => {
    issues.push({
      issue_type: issueType,
      severity: RECON_SEVERITY[issueType],
      bill_id: bill.id,
      bill_no: bill.bill_no,
      order_id: order ? order.id : null,
      order_no: order ? order.order_no : null,
      payment_no: paymentNo,
      period_no: bill.period_no,
      biz_type: bill.biz_type,
      group_id: bill.group_id,
      area_id: bill.area_id,
      payer_ref: bill.payer_ref,
      bill_amount_fen: bill.amount_fen,
      paid_fen: paidFen === null ? (order ? order.paid_fen : 0) : paidFen,
      description,
      suggestion: RECON_SUGGESTION[issueType],
      created_at: bill.created_at,
    });
  };

  for (const bill of bills) {
    const expected = Math.round(Number(bill.usage_value) * bill.unit_price_fen) + (bill.fixed_fee_fen || 0);
    if (expected !== bill.amount_fen) {
      pushIssue('BILL_AMOUNT_RULE_MISMATCH', bill, null,
        '用量 ' + bill.usage_value + ' × 单价 ' + bill.unit_price_fen + ' 分 + 固定费 ' + (bill.fixed_fee_fen || 0) +
        ' 分 = ' + expected + ' 分，与账单金额 ' + bill.amount_fen + ' 分不一致');
    }
    if (!bill.payer_user_id) {
      pushIssue('MISSING_PAYER_ACCOUNT', bill, null, '账单未绑定居民账号，无法推送缴费提醒');
    }
    const order = bill.order_id ? findOrder(bill.order_id) : null;
    const confirmedLike = ['CONFIRMED', 'PAID', 'OVERDUE'].includes(bill.status);
    if (confirmedLike && !order) {
      pushIssue('MISSING_ORDER', bill, null, '账单状态为 ' + bill.status + ' 但没有关联缴费订单');
      continue;
    }
    if (!order) continue;
    if (order.payable_fen !== bill.amount_fen) {
      pushIssue('BILL_ORDER_AMOUNT_MISMATCH', bill, order,
        '订单应收 ' + order.payable_fen + ' 分与账单金额 ' + bill.amount_fen + ' 分不一致');
    }
    const pays = state.payments.filter((p) => p.order_id === order.id);
    const paidSum = pays.reduce((s, p) => s + p.amount_fen, 0);
    if (order.paid_fen !== paidSum) {
      pushIssue('ORDER_PAID_MISMATCH', bill, order,
        '订单已收 ' + order.paid_fen + ' 分与流水合计 ' + paidSum + ' 分不一致',
        pays.length ? pays[0].payment_no : null, paidSum);
    }
    if ((paidSum > 0 && order.status !== 'PAID') || (order.status === 'PAID' && paidSum < order.payable_fen)) {
      pushIssue('ORDER_STATUS_MISMATCH', bill, order,
        '订单状态 ' + order.status + ' 与流水合计 ' + paidSum + ' 分不一致', null, paidSum);
    }
    if (pays.length > 1) {
      pushIssue('DUPLICATE_ORDER_PAYMENT', bill, order,
        '同一订单存在 ' + pays.length + ' 笔流水', pays[0].payment_no, paidSum);
    }
    if ((bill.status === 'PAID') !== (order.status === 'PAID')) {
      pushIssue('BILL_STATUS_MISMATCH', bill, order,
        '账单状态 ' + bill.status + ' 与订单状态 ' + order.status + ' 不一致', null, paidSum);
    }
  }

  const filtered = severityFilter ? issues.filter((i) => i.severity === severityFilter) : issues;
  const rank = { HIGH: 0, MEDIUM: 1, LOW: 2 };
  filtered.sort((a, b) => (rank[a.severity] - rank[b.severity]) ||
    String(a.bill_no).localeCompare(String(b.bill_no)) || a.issue_type.localeCompare(b.issue_type));
  const ruleCounts = {};
  for (const i of filtered) ruleCounts[i.issue_type] = (ruleCounts[i.issue_type] || 0) + 1;
  const page = pageOf(filtered, query);
  sendOk(res, reqId, {
    summary: {
      checked_count: bills.length,
      issue_count: filtered.length,
      high_count: filtered.filter((i) => i.severity === 'HIGH').length,
      medium_count: filtered.filter((i) => i.severity === 'MEDIUM').length,
      low_count: filtered.filter((i) => i.severity === 'LOW').length,
      rule_counts: ruleCounts,
    },
    items: page.items,
    total: page.total,
    page: page.page,
    size: page.size,
  });
});

/* ---------------------------- 9. 公共租金 ---------------------------- */

function planVisible(user, plan) {
  if (isAdmin(user)) return true;
  if (user.roles.includes('ACCOUNTANT')) return true;
  if (user.roles.includes('TENANT')) return plan.tenant_user_id === user.id;
  return false;
}

route('GET', '/api/v1/rent/plans', ({ res, reqId, user, query }) => {
  requirePerm(user, 'rent:plan:read');
  let list = state.plans.filter((p) => planVisible(user, p));
  const contractId = queryStr(query, 'contract_id');
  const periodNo = queryStr(query, 'period_no');
  const status = queryStr(query, 'status');
  const areaId = queryStr(query, 'area_id');
  const groupId = queryStr(query, 'group_id');
  const keyword = queryStr(query, 'keyword');
  if (contractId) list = list.filter((p) => p.contract_id === contractId);
  if (periodNo) list = list.filter((p) => p.period_no === periodNo);
  if (status) list = list.filter((p) => p.status === status);
  if (areaId) list = list.filter((p) => p.area_id === areaId);
  if (groupId) list = list.filter((p) => p.group_id === groupId);
  if (keyword) list = list.filter((p) => ((p.plan_no || '') + p.contract_no + p.tenant_name + p.property_ref).includes(keyword));
  list.sort((a, b) => (a.period_no === b.period_no ? 0 : a.period_no < b.period_no ? 1 : -1));
  sendOk(res, reqId, pageOf(list.map(planDto), query));
});

route('GET', '/api/v1/rent/plans/:plan_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'rent:plan:read');
  const plan = findPlan(params.plan_id);
  if (!plan) throw new ApiError(40401, '缴费计划不存在');
  if (!planVisible(user, plan)) throw new ApiError(40301, '该缴费计划不在你的数据范围内');
  sendOk(res, reqId, planDto(plan));
});

function confirmPlan(plan) {
  if (plan.status !== 'PENDING_CONFIRM') throw bad('body.plan_id', '仅 PENDING_CONFIRM 计划可确认，当前状态 ' + plan.status);
  const contract = state.contracts.find((c) => c.id === plan.contract_id);
  if (contract && contract.status === 'TERMINATED') throw bad('body.plan_id', '合同已终止，不能确认');
  const order = addOrder({
    id: newId(), biz_type: 'RENT', ref_type: 'PLAN', ref_id: plan.id,
    payer_user_id: plan.tenant_user_id, payable_fen: plan.amount_fen, due_date: plan.due_date,
  });
  plan.status = 'CONFIRMED';
  plan.order_id = order.id;
  plan.confirmed_at = iso();
  pushNotification(plan.tenant_user_id, 'BILL_CONFIRMED', '租金账单待缴',
    plan.period_no + ' 租金 ' + (plan.amount_fen / 100).toFixed(2) + ' 元，请于 ' + plan.due_date + ' 前缴纳',
    'RENT_PLAN', plan.id);
  return plan;
}

route('POST', '/api/v1/rent/plans/confirm', ({ res, reqId, user, body }) => {
  requirePerm(user, 'rent:plan:confirm');
  const b = asObject(body);
  const ids = b.plan_ids;
  if (!Array.isArray(ids) || ids.length === 0) throw bad('body.plan_ids', '必须是非空数组');
  const failed = [];
  let confirmed = 0;
  for (const id of ids) {
    const plan = findPlan(id);
    if (!plan) { failed.push({ plan_id: id, reason: '计划不存在' }); continue; }
    if (plan.status !== 'PENDING_CONFIRM') { failed.push({ plan_id: id, reason: '状态不允许确认：' + plan.status }); continue; }
    confirmPlan(plan);
    confirmed += 1;
  }
  sendOk(res, reqId, { confirmed, failed });
});

route('POST', '/api/v1/rent/plans/:plan_id/confirm', ({ res, reqId, user, params }) => {
  requirePerm(user, 'rent:plan:confirm');
  const plan = findPlan(params.plan_id);
  if (!plan) throw new ApiError(40401, '缴费计划不存在');
  confirmPlan(plan);
  sendOk(res, reqId, planDto(plan));
});

/* ---------------------------- 10. 安全巡查 ---------------------------- */

// v1.7：patrol_type（四类巡查）与 category（四条线）正交，两者都必须校验。
const PATROL_TYPES = ['MERCHANT_DAILY', 'COMPLEX_PERIODIC', 'LICENSE_INSTANT', 'FIRE_ARCHIVE'];
const PATROL_CATEGORIES = ['FIRE', 'SECURITY', 'FACILITY', 'ENVIRONMENT'];
const HAZARD_TYPES = ['FIRE', 'ELECTRIC', 'GAS', 'STRUCTURE', 'OTHER'];
const HAZARD_LEVELS = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];

function patrolVisible(user, record) {
  if (isAdmin(user)) return true;
  const areas = user.data_scope.areas || [];
  return record.patrol_user_id === user.id && areas.includes(record.area_id);
}

route('POST', '/api/v1/patrol/records', ({ res, reqId, body, user }) => {
  requirePerm(user, 'patrol:record:create');
  const b = asObject(body);
  const patrolType = oneOf(b, 'patrol_type', PATROL_TYPES, { required: true });
  const category = oneOf(b, 'category', PATROL_CATEGORIES, { required: true });
  const areaId = strField(b, 'area_id', { required: true, max: 64 });
  const location = strField(b, 'location', { required: true, max: 128 });
  const description = strField(b, 'description', { required: true, max: 500 });
  const patrolAt = isoField(b, 'patrol_at');
  const hazardType = oneOf(b, 'hazard_type', HAZARD_TYPES);
  const hazardLevel = oneOf(b, 'hazard_level', HAZARD_LEVELS);
  if ((hazardType && !hazardLevel) || (!hazardType && hazardLevel)) {
    throw bad('body.hazard_level', 'hazard_type 与 hazard_level 必须同时提供');
  }
  const photoIds = idListField(b, 'photo_file_ids', 9) || [];
  const areas = user.data_scope.areas || [];
  if (!isAdmin(user) && !areas.includes(areaId)) {
    throw new ApiError(40301, '片区 ' + areaId + ' 不在你的数据范围内');
  }
  const record = {
    id: newId(),
    record_no: 'XC' + stamp() + rand6(),
    patrol_type: patrolType, category, area_id: areaId, location,
    patrol_at: patrolAt || iso(),
    patrol_user_id: user.id, patrol_user_name: user.real_name,
    description,
    hazard_type: hazardType, hazard_level: hazardLevel,
    status: hazardType ? 'OPEN' : 'NORMAL',
    photo_file_ids: [...photoIds],
    rectification_photo_file_ids: [],
    actions: [],
    closed_at: null, closed_by: null,
    created_at: iso(), updated_at: iso(),
  };
  state.patrols.push(record);
  sendOk(res, reqId, patrolDto(record), 201);
});

route('GET', '/api/v1/patrol/records', ({ res, reqId, user, query }) => {
  requirePerm(user, 'patrol:record:read');
  let list = state.patrols.filter((r) => patrolVisible(user, r));
  const status = queryStr(query, 'status');
  const patrolType = queryStr(query, 'patrol_type');
  const category = queryStr(query, 'category');
  const hazardType = queryStr(query, 'hazard_type');
  const hazardLevel = queryStr(query, 'hazard_level');
  const areaId = queryStr(query, 'area_id');
  const dateFrom = queryStr(query, 'date_from');
  const dateTo = queryStr(query, 'date_to');
  const keyword = queryStr(query, 'keyword');
  if (status) list = list.filter((r) => r.status === status);
  if (patrolType) list = list.filter((r) => r.patrol_type === patrolType);
  if (category) list = list.filter((r) => r.category === category);
  if (hazardType) list = list.filter((r) => r.hazard_type === hazardType);
  if (hazardLevel) list = list.filter((r) => r.hazard_level === hazardLevel);
  if (areaId) list = list.filter((r) => r.area_id === areaId);
  if (dateFrom) list = list.filter((r) => (r.patrol_at || '').slice(0, 10) >= dateFrom);
  if (dateTo) list = list.filter((r) => (r.patrol_at || '').slice(0, 10) <= dateTo);
  if (keyword) list = list.filter((r) => (r.location + r.description + r.record_no).includes(keyword));
  list.sort((a, b) => String(b.patrol_at).localeCompare(String(a.patrol_at)));
  sendOk(res, reqId, pageOf(list.map(patrolDto), query));
});

route('GET', '/api/v1/patrol/records/:record_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'patrol:record:read');
  const record = state.patrols.find((r) => r.id === params.record_id);
  if (!record) throw new ApiError(40401, '巡查记录不存在');
  if (!patrolVisible(user, record)) throw new ApiError(40301, '该记录不在你的数据范围内');
  sendOk(res, reqId, patrolDto(record));
});

route('PUT', '/api/v1/patrol/records/:record_id', ({ res, reqId, user, params, body }) => {
  requirePerm(user, 'patrol:record:update');
  const record = state.patrols.find((r) => r.id === params.record_id);
  if (!record) throw new ApiError(40401, '巡查记录不存在');
  if (!patrolVisible(user, record)) throw new ApiError(40301, '只能修改本人片区的巡查记录');
  if (!['NORMAL', 'OPEN'].includes(record.status)) {
    throw bad('body.status', '仅 NORMAL / OPEN 状态可修改，当前状态 ' + record.status);
  }
  const b = asObject(body);
  const location = strField(b, 'location', { max: 128 });
  const description = strField(b, 'description', { max: 500 });
  const patrolAt = isoField(b, 'patrol_at');
  const photoIds = idListField(b, 'photo_file_ids', 9);
  if (location) record.location = location;
  if (description) record.description = description;
  if (patrolAt) record.patrol_at = patrolAt;
  if (photoIds) record.photo_file_ids = [...photoIds];
  record.updated_at = iso();
  sendOk(res, reqId, patrolDto(record));
});

route('POST', '/api/v1/patrol/records/:record_id/rectify', ({ res, reqId, user, params, body }) => {
  requirePerm(user, 'patrol:hazard:rectify');
  const record = state.patrols.find((r) => r.id === params.record_id);
  if (!record) throw new ApiError(40401, '巡查记录不存在');
  if (!['OPEN', 'RECTIFYING'].includes(record.status)) {
    throw bad('body.status', '仅 OPEN / RECTIFYING 状态可提交整改，当前状态 ' + record.status);
  }
  const b = asObject(body);
  const content = strField(b, 'content', { required: true, max: 500 });
  const photoIds = idListField(b, 'photo_file_ids', 9) || [];
  record.status = 'RECTIFYING';
  record.rectification_photo_file_ids = [...record.rectification_photo_file_ids, ...photoIds];
  record.actions.push({
    id: newId(), action: 'RECTIFYING', status: 'RECTIFYING', content,
    operator_id: user.id, operator_name: user.real_name,
    photo_file_ids: [...photoIds], created_at: iso(),
  });
  record.updated_at = iso();
  sendOk(res, reqId, patrolDto(record));
});

route('POST', '/api/v1/patrol/records/:record_id/close', ({ res, reqId, user, params, body }) => {
  requirePerm(user, 'patrol:hazard:rectify');
  const record = state.patrols.find((r) => r.id === params.record_id);
  if (!record) throw new ApiError(40401, '巡查记录不存在');
  if (record.status !== 'RECTIFYING') {
    throw bad('body.status', '仅 RECTIFYING 状态可闭环，当前状态 ' + record.status + '（OPEN 需先提交整改）');
  }
  const b = asObject(body);
  const content = strField(b, 'content', { required: true, max: 500 });
  const photoIds = idListField(b, 'photo_file_ids', 9) || [];
  record.status = 'CLOSED';
  record.closed_at = iso();
  record.closed_by = user.real_name;
  record.rectification_photo_file_ids = [...record.rectification_photo_file_ids, ...photoIds];
  record.actions.push({
    id: newId(), action: 'CLOSED', status: 'CLOSED', content,
    operator_id: user.id, operator_name: user.real_name,
    photo_file_ids: [...photoIds], created_at: iso(),
  });
  record.updated_at = iso();
  sendOk(res, reqId, patrolDto(record));
});

/* ---------------------------- 11. 联防队 ---------------------------- */

function memberOf(user) {
  return state.members.find((m) => m.user_id === user.id && !m.deleted) || null;
}

route('GET', '/api/v1/team/points', ({ res, reqId, user, query }) => {
  requirePerm(user, 'team:point:read');
  let list = state.points.filter((p) => !p.deleted);
  if (!isAdmin(user)) {
    const member = memberOf(user);
    const areas = member ? [member.area_id] : (user.data_scope.areas || []);
    list = list.filter((p) => areas.includes(p.area_id) && p.status === 'ENABLED');
  }
  const keyword = queryStr(query, 'keyword');
  const status = queryStr(query, 'status');
  const areaId = queryStr(query, 'area_id');
  if (keyword) list = list.filter((p) => (p.name + p.point_no + p.location).includes(keyword));
  if (status) list = list.filter((p) => p.status === status);
  if (areaId) list = list.filter((p) => p.area_id === areaId);
  sendOk(res, reqId, pageOf(list.map(pointDto), query));
});

route('GET', '/api/v1/team/points/:point_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'team:point:read');
  const point = state.points.find((p) => p.id === params.point_id && !p.deleted);
  if (!point) throw new ApiError(40401, '点位不存在');
  if (!isAdmin(user)) {
    const member = memberOf(user);
    const areas = member ? [member.area_id] : (user.data_scope.areas || []);
    if (!areas.includes(point.area_id)) throw new ApiError(40301, '该点位不在你的片区');
  }
  sendOk(res, reqId, pointDto(point));
});

route('POST', '/api/v1/team/checkins/check-in', ({ res, reqId, user, body }) => {
  requirePerm(user, 'team:checkin:create');
  const member = memberOf(user);
  if (!member) throw new ApiError(40301, '账号未登记联防队花名册，不能签到');
  const b = asObject(body);
  const pointId = strField(b, 'point_id', { required: true, max: 64 });
  const photoFileId = strField(b, 'photo_file_id', { max: 64 });
  const remark = strField(b, 'remark', { max: 255 });
  if (photoFileId && !state.files.has(photoFileId)) throw bad('body.photo_file_id', '照片文件不存在');
  const point = state.points.find((p) => p.id === pointId && !p.deleted);
  if (!point) throw new ApiError(40401, '点位不存在');
  if (point.area_id !== member.area_id) throw new ApiError(40301, '只能在本片区点位签到');
  if (point.status !== 'ENABLED') throw bad('body.point_id', '点位已停用');
  const open = state.checkins.find((c) => c.member_id === member.id && c.status === 'CHECKED_IN');
  if (open) throw new ApiError(40904, '存在未签退的签到记录，请先签退');
  const checkin = {
    id: newId(), member_id: member.id, member_name: member.name,
    point_id: point.id, point_name: point.name, area_id: point.area_id,
    checkin_at: iso(), checkout_at: null, status: 'CHECKED_IN',
    checkin_photo_file_id: photoFileId || null, checkout_photo_file_id: null,
    remark: remark || '', created_at: iso(),
  };
  state.checkins.push(checkin);
  sendOk(res, reqId, checkinDto(checkin), 201);
});

route('POST', '/api/v1/team/checkins/check-out', ({ res, reqId, user, body }) => {
  requirePerm(user, 'team:checkin:create');
  const member = memberOf(user);
  if (!member) throw new ApiError(40301, '账号未登记联防队花名册，不能签退');
  const b = asObject(body);
  const photoFileId = strField(b, 'photo_file_id', { max: 64 });
  const remark = strField(b, 'remark', { max: 255 });
  if (photoFileId && !state.files.has(photoFileId)) throw bad('body.photo_file_id', '照片文件不存在');
  const open = state.checkins.find((c) => c.member_id === member.id && c.status === 'CHECKED_IN');
  if (!open) throw bad('body.status', '没有未签退的签到记录');
  open.status = 'CHECKED_OUT';
  open.checkout_at = iso();
  open.checkout_photo_file_id = photoFileId || null;
  if (remark) open.remark = remark;
  sendOk(res, reqId, checkinDto(open));
});

route('GET', '/api/v1/team/checkins', ({ res, reqId, user, query }) => {
  requirePerm(user, 'team:checkin:read');
  let list = state.checkins.slice();
  if (!isAdmin(user)) {
    const member = memberOf(user);
    list = member ? list.filter((c) => c.member_id === member.id) : [];
  }
  const memberId = queryStr(query, 'member_id');
  const pointId = queryStr(query, 'point_id');
  const areaId = queryStr(query, 'area_id');
  const status = queryStr(query, 'status');
  const dateFrom = queryStr(query, 'date_from');
  const dateTo = queryStr(query, 'date_to');
  if (memberId && isAdmin(user)) list = list.filter((c) => c.member_id === memberId);
  if (pointId) list = list.filter((c) => c.point_id === pointId);
  if (areaId) list = list.filter((c) => c.area_id === areaId);
  if (status) list = list.filter((c) => c.status === status);
  if (dateFrom) list = list.filter((c) => (c.checkin_at || '').slice(0, 10) >= dateFrom);
  if (dateTo) list = list.filter((c) => (c.checkin_at || '').slice(0, 10) <= dateTo);
  list.sort((a, b) => String(b.checkin_at).localeCompare(String(a.checkin_at)));
  sendOk(res, reqId, pageOf(list.map(checkinDto), query));
});

route('GET', '/api/v1/team/checkins/:checkin_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'team:checkin:read');
  const checkin = state.checkins.find((c) => c.id === params.checkin_id);
  if (!checkin) throw new ApiError(40401, '签到记录不存在');
  if (!isAdmin(user)) {
    const member = memberOf(user);
    if (!member || checkin.member_id !== member.id) throw new ApiError(40301, '只能查看本人签到记录');
  }
  sendOk(res, reqId, checkinDto(checkin));
});

route('POST', '/api/v1/team/incidents', ({ res, reqId, user, body }) => {
  requirePerm(user, 'team:incident:create');
  const member = memberOf(user);
  if (!member) throw new ApiError(40301, '账号未登记联防队花名册，不能上报异常');
  const b = asObject(body);
  const title = strField(b, 'title', { required: true, max: 128 });
  const description = strField(b, 'description', { required: true, max: 1000 });
  const pointId = strField(b, 'point_id', { max: 64 });
  const photoIds = idListField(b, 'photo_file_ids', 9) || [];
  let point = null;
  if (pointId) {
    point = state.points.find((p) => p.id === pointId && !p.deleted);
    if (!point) throw new ApiError(40401, '点位不存在');
    if (point.area_id !== member.area_id) throw new ApiError(40301, '只能上报本片区点位的异常');
  }
  const incident = {
    id: newId(),
    incident_no: 'LF' + stamp() + rand6(),
    member_id: member.id, member_name: member.name, member_user_id: member.user_id,
    point_id: point ? point.id : null, point_name: point ? point.name : '',
    area_id: point ? point.area_id : member.area_id,
    title, description, photo_file_ids: [...photoIds], status: 'OPEN',
    handled_at: null, handled_by: null, handle_note: null,
    closed_at: null, closed_by: null, close_note: null,
    created_at: iso(),
  };
  state.incidents.push(incident);
  sendOk(res, reqId, incidentDto(incident), 201);
});

route('GET', '/api/v1/team/incidents', ({ res, reqId, user, query }) => {
  requirePerm(user, 'team:incident:read');
  let list = state.incidents.slice();
  if (!isAdmin(user)) {
    const member = memberOf(user);
    list = member ? list.filter((i) => i.member_id === member.id) : [];
  }
  const memberId = queryStr(query, 'member_id');
  const pointId = queryStr(query, 'point_id');
  const areaId = queryStr(query, 'area_id');
  const status = queryStr(query, 'status');
  const dateFrom = queryStr(query, 'date_from');
  const dateTo = queryStr(query, 'date_to');
  const keyword = queryStr(query, 'keyword');
  if (memberId && isAdmin(user)) list = list.filter((i) => i.member_id === memberId);
  if (pointId) list = list.filter((i) => i.point_id === pointId);
  if (areaId) list = list.filter((i) => i.area_id === areaId);
  if (status) list = list.filter((i) => i.status === status);
  if (dateFrom) list = list.filter((i) => (i.created_at || '').slice(0, 10) >= dateFrom);
  if (dateTo) list = list.filter((i) => (i.created_at || '').slice(0, 10) <= dateTo);
  if (keyword) list = list.filter((i) => (i.title + i.description + i.incident_no).includes(keyword));
  list.sort((a, b) => String(b.created_at).localeCompare(String(a.created_at)));
  sendOk(res, reqId, pageOf(list.map(incidentDto), query));
});

route('GET', '/api/v1/team/incidents/:incident_id', ({ res, reqId, user, params }) => {
  requirePerm(user, 'team:incident:read');
  const incident = state.incidents.find((i) => i.id === params.incident_id);
  if (!incident) throw new ApiError(40401, '异常记录不存在');
  if (!isAdmin(user)) {
    const member = memberOf(user);
    if (!member || incident.member_id !== member.id) throw new ApiError(40301, '只能查看本人上报的异常');
  }
  sendOk(res, reqId, incidentDto(incident));
});

/* ---------------------------- 8.6 站内提醒 ---------------------------- */

route('GET', '/api/v1/notifications/unread-count', ({ res, reqId, user }) => {
  const mine = state.notifications.filter((n) => n.user_id === user.id);
  const unread = mine.filter((n) => n.read_at == null).length;
  sendOk(res, reqId, { count: unread, unread, unread_count: unread, total: mine.length });
});

route('GET', '/api/v1/notifications', ({ res, reqId, user, query }) => {
  let list = state.notifications.filter((n) => n.user_id === user.id);
  const unreadOnly = String(queryStr(query, 'unread_only') || '').toLowerCase() === 'true';
  if (unreadOnly) list = list.filter((n) => n.read_at == null);
  list.sort((a, b) => String(b.created_at).localeCompare(String(a.created_at)));
  sendOk(res, reqId, pageOf(list.map(notificationDto), query));
});

route('PATCH', '/api/v1/notifications/:notification_id/read', ({ res, reqId, user, params }) => {
  const n = state.notifications.find((x) => x.id === params.notification_id && x.user_id === user.id);
  if (!n) throw new ApiError(40401, '提醒不存在');
  if (n.read_at == null) n.read_at = iso();
  sendOk(res, reqId, notificationDto(n));
});

route('POST', '/api/v1/notifications/read-all', ({ res, reqId, user }) => {
  let updated = 0;
  for (const n of state.notifications) {
    if (n.user_id === user.id && n.read_at == null) { n.read_at = iso(); updated += 1; }
  }
  sendOk(res, reqId, { updated });
});

/* =========================================================================
 * 9. 服务器
 * ========================================================================= */

const NO_AUTH = new Set([
  'GET /healthz',
  'POST /api/v1/auth/login',
  'POST /api/v1/auth/refresh',
]);

function isPublicFileDownload(method, pathname) {
  return method === 'GET' && /^\/api\/v1\/files\/[^/]+\/content$/.test(pathname);
}

async function handle(req, res, reqId) {
  const url = new URL(req.url, 'http://mock.local');
  const pathname = url.pathname.replace(/\/+$/, '') || '/';
  const method = req.method.toUpperCase();

  if (method === 'OPTIONS') {
    res.writeHead(204, { 'X-Request-ID': reqId, ...CORS });
    res.end();
    return;
  }

  const match = routes.find((r) => r.method === method && r.re.test(pathname));
  const raw = await readBody(req);
  if (!match) throw new ApiError(40401, '接口不存在：' + method + ' ' + pathname);

  const params = {};
  const m = match.re.exec(pathname);
  match.names.forEach((name, i) => { params[name] = decodeURIComponent(m[i + 1]); });

  const contentType = String(req.headers['content-type'] || '');
  let body = {};
  if (raw.length && contentType.includes('application/json')) body = parseJson(raw);
  else if (raw.length && !contentType.includes('multipart/form-data')) body = parseJson(raw);

  const ctx = {
    req, res, reqId, pathname, query: url.searchParams, params, body, raw,
    user: null,
  };

  if (!(NO_AUTH.has(method + ' ' + pathname) || isPublicFileDownload(method, pathname))) {
    ctx.user = authenticate(req);
  }
  await match.handler(ctx);
}

function createMockServer() {
  return http.createServer((req, res) => {
    const reqId = String(req.headers['x-request-id'] || '') || crypto.randomBytes(16).toString('hex');
    handle(req, res, reqId).catch((err) => {
      if (res.headersSent) {
        try { res.end(); } catch { /* ignore */ }
        return;
      }
      if (err instanceof ApiError) {
        sendEnvelope(res, reqId, err.code, err.message, err.data);
      } else {
        console.error('[mock] 500', req.method, req.url, err);
        sendEnvelope(res, reqId, 50000, '服务内部错误', null);
      }
    });
  });
}

/** 种子 + 启动；selftest 复用同一函数，保证行为一致。 */
export function start(port = 8000, host = '0.0.0.0') {
  // 必须走「清空 + 重新播种」：端口被占用时 selftest 会重试下一次 start()，
  // 若直接 seedState() 会往上一轮的数组里再推一遍，种子全部翻倍。
  resetAndSeedForTest();
  const server = createMockServer();
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(port, host, () => {
      server.removeListener('error', reject);
      resolve({ server, port: server.address().port });
    });
  });
}

export function resetAndSeedForTest() {
  for (const key of ['users', 'accounts', 'items', 'meters', 'readings', 'bills', 'orders',
    'payments', 'ledgers', 'plans', 'contracts', 'patrols', 'points', 'members', 'checkins',
    'incidents', 'notifications', 'prices']) {
    state[key].length = 0;
  }
  state.files.clear();
  state.fileTokens.clear();
  state.accessTokens.clear();
  state.refreshTokens.clear();
  state.idem.clear();
  state.loginFails.clear();
  seedState();
}

const isMain = process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href;
if (isMain) {
  const port = Number(process.argv[2] || process.env.PORT || 8000);
  start(port).then(({ port: actual }) => {
    console.log('[mock] 社区治理 v1.8 Mock 已启动: http://localhost:' + actual + '/  (healthz: /healthz)');
  }).catch((err) => {
    console.error('[mock] 启动失败:', err.message);
    process.exit(1);
  });
}
