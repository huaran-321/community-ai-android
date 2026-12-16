// 轻量可观测性：进程内计数 + 最近 500 条耗时样本，不引入第三方依赖
const MAX_SAMPLES = 500;
const state = {
  startedAt: Date.now(),
  total: 0,
  byRoute: new Map(),
  statusClass: { "2xx": 0, "4xx": 0, "5xx": 0 },
  engine: new Map(),
  upstream: new Map(),
  samples: [],
  fallbackReasons: new Map(),
};

function bump(map, key) {
  map.set(key, (map.get(key) || 0) + 1);
}

export function record(route, status, ms, engine, upstream) {
  state.total += 1;
  bump(state.byRoute, route);
  const cls = status >= 500 ? "5xx" : status >= 400 ? "4xx" : "2xx";
  state.statusClass[cls] += 1;
  state.samples.push(ms);
  if (state.samples.length > MAX_SAMPLES) state.samples.shift();
  if (engine) bump(state.engine, engine);
  if (upstream) bump(state.upstream, upstream);
}

export function noteFallback(reason) {
  bump(state.fallbackReasons, reason);
}

function percentile(sorted, p) {
  if (!sorted.length) return 0;
  const idx = Math.min(sorted.length - 1, Math.floor(sorted.length * p));
  return sorted[idx];
}

export function snapshot() {
  const sorted = [...state.samples].sort((a, b) => a - b);
  const avg = sorted.length ? Math.round(sorted.reduce((a, b) => a + b, 0) / sorted.length) : 0;
  return {
    uptime_s: Math.round((Date.now() - state.startedAt) / 1000),
    requests: {
      total: state.total,
      by_route: Object.fromEntries(state.byRoute),
      status_class: state.statusClass,
    },
    latency_ms: {
      samples: sorted.length,
      p50: percentile(sorted, 0.5),
      p95: percentile(sorted, 0.95),
      max: sorted.length ? sorted[sorted.length - 1] : 0,
      avg,
    },
    engine: Object.fromEntries(state.engine),
    upstream: Object.fromEntries(state.upstream),
    fallback_reasons: Object.fromEntries(state.fallbackReasons),
  };
}
