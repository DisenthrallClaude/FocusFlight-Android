/**
 * FocusFlight account service — Cloudflare Workers + D1.
 *
 *  POST /v1/auth/register   {username,password}        → {token,user}
 *  POST /v1/auth/login      {username,password}        → {token,user}
 *  GET  /v1/me              Bearer                     → {user,quota}
 *  POST /v1/redeem          Bearer {code}              → {user,planDays,remainingUses}
 *  GET  /v1/quota?month=    Bearer                     → {quota,allowed}
 *  POST /v1/quota/consume   Bearer {month}             → {quota,allowed}
 *  GET  /v1/health                                     → {ok}
 *  GET  /v1/update                                     → update.json (+ mirrors, apiBaseUrls) from app_config
 *  POST /admin/config      {key, value}                → store "update" (JSON object), "mirrors", "apiBaseUrls" (arrays)
 *
 *  Admin (Authorization: Bearer ADMIN_TOKEN):
 *  POST /admin/codes        {count,maxUses,planDays,expiresAt?,expiresInDays?,prefix?,note?} → {codes}
 *  GET  /admin/codes?limit=&offset=                    → {codes}
 *  POST /admin/codes/disable {codes:[...]}             → {disabled}
 *  GET  /admin/stats                                   → {users,members,codes,redemptions}
 *
 * Passwords: PBKDF2-SHA256, 100k iterations, 16-byte random salt (WebCrypto). Sessions: random 32-byte
 * tokens, only their SHA-256 is stored. Errors are {error:"code", message}.
 */

export interface Env {
  DB: D1Database;
  ADMIN_TOKEN: string;
  FREE_FLIGHTS?: string;
}

const PBKDF2_ITER = 100_000;
const SESSION_DAYS = 180;
const DAY = 86_400_000;
const enc = new TextEncoder();

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "access-control-allow-origin": "*", "cache-control": "no-store" },
  });
const fail = (status: number, error: string, message = error) => json({ error, message }, status);

const b64 = (buf: ArrayBuffer | Uint8Array) => btoa(String.fromCharCode(...new Uint8Array(buf as ArrayBuffer)));
const unb64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
const hex = (buf: ArrayBuffer) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
const sha256 = async (s: string) => hex(await crypto.subtle.digest("SHA-256", enc.encode(s)));
const randomToken = (n = 32) => {
  const a = new Uint8Array(n);
  crypto.getRandomValues(a);
  return b64(a).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

async function pbkdf2(password: string, salt: Uint8Array, iter: number): Promise<string> {
  const key = await crypto.subtle.importKey("raw", enc.encode(password), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt, iterations: iter }, key, 256);
  return b64(bits);
}

/** Constant-time string compare. */
function safeEq(a: string, b: string) {
  if (a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

const USERNAME = /^[A-Za-z0-9_]{3,24}$/;
const MONTH = /^\d{4}-\d{2}$/;
const monthNow = () => new Date().toISOString().slice(0, 7);

type UserRow = { id: string; username: string; pw_hash: string; pw_salt: string; pw_iter: number; plan: string; plan_expires_at: number };

const userDto = (u: UserRow) => {
  const member = u.plan === "member" && u.plan_expires_at > Date.now();
  return { id: u.id, username: u.username, plan: member ? "member" : "free", planExpiresAt: member ? u.plan_expires_at : 0 };
};

async function body<T>(req: Request): Promise<T | null> {
  try { return (await req.json()) as T; } catch { return null; }
}

/** Fixed-window limiter in D1 (per key, e.g. ip+route). */
async function limited(env: Env, key: string, max: number, windowMs: number): Promise<boolean> {
  const now = Date.now();
  const row = await env.DB.prepare("SELECT n, window_start FROM rate_limits WHERE k = ?").bind(key).first<{ n: number; window_start: number }>();
  if (!row || now - row.window_start > windowMs) {
    await env.DB.prepare("INSERT INTO rate_limits (k, n, window_start) VALUES (?, 1, ?) ON CONFLICT(k) DO UPDATE SET n = 1, window_start = excluded.window_start").bind(key, now).run();
    return false;
  }
  if (row.n >= max) return true;
  await env.DB.prepare("UPDATE rate_limits SET n = n + 1 WHERE k = ?").bind(key).run();
  return false;
}

async function issueSession(env: Env, userId: string) {
  const token = randomToken();
  const now = Date.now();
  await env.DB.prepare("INSERT INTO sessions (token_hash, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)")
    .bind(await sha256(token), userId, now, now + SESSION_DAYS * DAY).run();
  return token;
}

async function authed(env: Env, req: Request): Promise<UserRow | null> {
  const h = req.headers.get("authorization") ?? "";
  const m = /^Bearer\s+(.+)$/i.exec(h);
  if (!m) return null;
  const row = await env.DB.prepare(
    "SELECT u.* FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token_hash = ? AND s.expires_at > ?",
  ).bind(await sha256(m[1].trim()), Date.now()).first<UserRow>();
  return row ?? null;
}

async function quotaOf(env: Env, u: UserRow, month: string) {
  const free = Number(env.FREE_FLIGHTS ?? "5");
  const row = await env.DB.prepare("SELECT used FROM flights_quota WHERE user_id = ? AND month = ?").bind(u.id, month).first<{ used: number }>();
  const used = row?.used ?? 0;
  const member = userDto(u).plan === "member";
  return { quota: { month, used, limit: member ? -1 : free }, allowed: member || used < free };
}

function codeGen(prefix: string) {
  // unambiguous alphabet (no 0/O/1/I)
  const A = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const pick = (n: number) => {
    const r = new Uint8Array(n);
    crypto.getRandomValues(r);
    return [...r].map((x) => A[x % A.length]).join("");
  };
  return `${prefix}-${pick(4)}-${pick(4)}`;
}

async function route(req: Request, env: Env): Promise<Response> {
  const url = new URL(req.url);
  const p = url.pathname.replace(/\/+$/, "") || "/";
  const ip = req.headers.get("cf-connecting-ip") ?? "0";

  if (req.method === "OPTIONS") {
    return new Response(null, { headers: { "access-control-allow-origin": "*", "access-control-allow-headers": "authorization, content-type", "access-control-allow-methods": "GET, POST, OPTIONS" } });
  }
  if (p === "/" || p === "/v1/health") return json({ ok: true, service: "focusflight-api", time: Date.now() });

  // ------------------------------------------------------------------ remote config (no auth)
  if (req.method === "GET" && p === "/v1/update") {
    const rows = await env.DB.prepare("SELECT k, v FROM app_config WHERE k IN ('update','mirrors','apiBaseUrls')").all<{ k: string; v: string }>();
    const cfg: Record<string, unknown> = {};
    for (const r of rows.results ?? []) { try { cfg[r.k] = JSON.parse(r.v); } catch { /* skip bad row */ } }
    const upd = (cfg.update as Record<string, unknown>) ?? {};
    return json({ ...upd, ...(cfg.mirrors ? { mirrors: cfg.mirrors } : {}), ...(cfg.apiBaseUrls ? { apiBaseUrls: cfg.apiBaseUrls } : {}) });
  }

  // ------------------------------------------------------------------ auth
  if (req.method === "POST" && (p === "/v1/auth/register" || p === "/v1/auth/login")) {
    if (await limited(env, `auth:${ip}`, 20, 10 * 60_000)) return fail(429, "rate_limited", "Too many attempts");
    const b = await body<{ username?: string; password?: string }>(req);
    const username = (b?.username ?? "").trim();
    const password = b?.password ?? "";
    if (!USERNAME.test(username)) return fail(400, "invalid_username", "3–24 letters, digits or _");
    if (p === "/v1/auth/register") {
      if (password.length < 8 || password.length > 128) return fail(400, "weak_password", "At least 8 characters");
      const exists = await env.DB.prepare("SELECT 1 FROM users WHERE username = ?").bind(username).first();
      if (exists) return fail(409, "username_taken");
      const salt = new Uint8Array(16);
      crypto.getRandomValues(salt);
      const id = crypto.randomUUID();
      const now = Date.now();
      await env.DB.prepare("INSERT INTO users (id, username, pw_hash, pw_salt, pw_iter, plan, plan_expires_at, created_at) VALUES (?, ?, ?, ?, ?, 'free', 0, ?)")
        .bind(id, username, await pbkdf2(password, salt, PBKDF2_ITER), b64(salt), PBKDF2_ITER, now).run();
      const u = await env.DB.prepare("SELECT * FROM users WHERE id = ?").bind(id).first<UserRow>();
      return json({ token: await issueSession(env, id), user: userDto(u!) });
    }
    const u = await env.DB.prepare("SELECT * FROM users WHERE username = ?").bind(username).first<UserRow>();
    // run PBKDF2 even for unknown users so timing does not reveal which usernames exist
    const hash = await pbkdf2(password, u ? unb64(u.pw_salt) : new Uint8Array(16), u?.pw_iter ?? PBKDF2_ITER);
    if (!u || !safeEq(hash, u.pw_hash)) return fail(401, "bad_credentials");
    return json({ token: await issueSession(env, u.id), user: userDto(u) });
  }

  // ------------------------------------------------------------------ user
  if (p.startsWith("/v1/")) {
    const u = await authed(env, req);
    if (!u) return fail(401, "unauthorized");

    if (req.method === "GET" && p === "/v1/me") {
      const q = await quotaOf(env, u, url.searchParams.get("month") ?? monthNow());
      return json({ user: userDto(u), quota: q.quota });
    }

    if (req.method === "POST" && p === "/v1/redeem") {
      if (await limited(env, `redeem:${u.id}`, 10, 10 * 60_000)) return fail(429, "rate_limited");
      const b = await body<{ code?: string }>(req);
      const code = (b?.code ?? "").trim().toUpperCase();
      const c = await env.DB.prepare("SELECT * FROM invite_codes WHERE code = ?").bind(code)
        .first<{ code: string; max_uses: number; used: number; expires_at: number; plan_days: number; disabled: number }>();
      if (!c || c.disabled) return fail(404, "code_not_found");
      if (c.expires_at > 0 && c.expires_at < Date.now()) return fail(410, "code_expired");
      if (c.used >= c.max_uses) return fail(409, "code_used_up");
      const again = await env.DB.prepare("SELECT 1 FROM redemptions WHERE code = ? AND user_id = ?").bind(code, u.id).first();
      if (again) return fail(409, "already_redeemed");
      // atomic-ish: the conditional UPDATE only succeeds while uses remain
      const upd = await env.DB.prepare("UPDATE invite_codes SET used = used + 1 WHERE code = ? AND used < max_uses").bind(code).run();
      if (!upd.meta.changes) return fail(409, "code_used_up");
      const now = Date.now();
      const base = Math.max(now, u.plan === "member" ? u.plan_expires_at : 0);
      const until = base + c.plan_days * DAY;
      await env.DB.batch([
        env.DB.prepare("INSERT INTO redemptions (code, user_id, redeemed_at, plan_days) VALUES (?, ?, ?, ?)").bind(code, u.id, now, c.plan_days),
        env.DB.prepare("UPDATE users SET plan = 'member', plan_expires_at = ? WHERE id = ?").bind(until, u.id),
      ]);
      const nu = await env.DB.prepare("SELECT * FROM users WHERE id = ?").bind(u.id).first<UserRow>();
      return json({ user: userDto(nu!), planDays: c.plan_days, remainingUses: c.max_uses - c.used - 1 });
    }

    if (req.method === "GET" && p === "/v1/quota") {
      const month = url.searchParams.get("month") ?? monthNow();
      if (!MONTH.test(month)) return fail(400, "bad_month");
      return json(await quotaOf(env, u, month));
    }

    if (req.method === "POST" && p === "/v1/quota/consume") {
      const b = await body<{ month?: string }>(req);
      const month = b?.month ?? monthNow();
      if (!MONTH.test(month)) return fail(400, "bad_month");
      await env.DB.prepare(
        "INSERT INTO flights_quota (user_id, month, used, updated_at) VALUES (?, ?, 1, ?) ON CONFLICT(user_id, month) DO UPDATE SET used = used + 1, updated_at = excluded.updated_at",
      ).bind(u.id, month, Date.now()).run();
      return json(await quotaOf(env, u, month));
    }
    return fail(404, "not_found");
  }

  // ------------------------------------------------------------------ admin
  if (p.startsWith("/admin/")) {
    const h = req.headers.get("authorization") ?? "";
    const tok = h.replace(/^Bearer\s+/i, "");
    if (!env.ADMIN_TOKEN || env.ADMIN_TOKEN.length < 24 || !safeEq(tok, env.ADMIN_TOKEN)) {
      await limited(env, `admin:${ip}`, 30, 10 * 60_000);
      return fail(401, "unauthorized");
    }
    if (req.method === "POST" && p === "/admin/codes") {
      const b = (await body<{ count?: number; maxUses?: number; planDays?: number; expiresAt?: number; expiresInDays?: number; prefix?: string; note?: string }>(req)) ?? {};
      const count = Math.min(Math.max(Math.floor(b.count ?? 1), 1), 500);
      const maxUses = Math.min(Math.max(Math.floor(b.maxUses ?? 1), 1), 100_000);
      const planDays = Math.min(Math.max(Math.floor(b.planDays ?? 365), 1), 36_500);
      const expiresAt = b.expiresAt ?? (b.expiresInDays ? Date.now() + b.expiresInDays * DAY : 0);
      const prefix = (b.prefix ?? "FF").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 6) || "FF";
      const now = Date.now();
      const codes: string[] = [];
      const stmts: D1PreparedStatement[] = [];
      for (let i = 0; i < count; i++) {
        const c = codeGen(prefix);
        codes.push(c);
        stmts.push(env.DB.prepare("INSERT OR IGNORE INTO invite_codes (code, max_uses, used, expires_at, plan_days, note, disabled, created_at) VALUES (?, ?, 0, ?, ?, ?, 0, ?)")
          .bind(c, maxUses, expiresAt, planDays, b.note ?? null, now));
      }
      await env.DB.batch(stmts);
      return json({ codes, maxUses, planDays, expiresAt });
    }
    if (req.method === "GET" && p === "/admin/codes") {
      const limit = Math.min(Number(url.searchParams.get("limit") ?? 100), 1000);
      const offset = Number(url.searchParams.get("offset") ?? 0);
      const r = await env.DB.prepare("SELECT * FROM invite_codes ORDER BY created_at DESC LIMIT ? OFFSET ?").bind(limit, offset).all();
      return json({ codes: r.results });
    }
    if (req.method === "POST" && p === "/admin/codes/disable") {
      const b = await body<{ codes?: string[] }>(req);
      const list = (b?.codes ?? []).slice(0, 500);
      if (list.length) await env.DB.batch(list.map((c) => env.DB.prepare("UPDATE invite_codes SET disabled = 1 WHERE code = ?").bind(c.toUpperCase())));
      return json({ disabled: list.length });
    }
    if (req.method === "POST" && p === "/admin/config") {
      const b = await body<{ key?: string; value?: unknown }>(req);
      if (!b?.key || !["update", "mirrors", "apiBaseUrls"].includes(b.key)) return fail(400, "bad_key");
      await env.DB.prepare("INSERT INTO app_config (k, v, updated_at) VALUES (?, ?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v, updated_at = excluded.updated_at")
        .bind(b.key, JSON.stringify(b.value ?? null), Date.now()).run();
      return json({ ok: true, key: b.key });
    }
    if (req.method === "GET" && p === "/admin/stats") {
      const one = async (sql: string, ...args: unknown[]) => ((await env.DB.prepare(sql).bind(...args).first<{ n: number }>())?.n ?? 0);
      return json({
        users: await one("SELECT COUNT(*) n FROM users"),
        members: await one("SELECT COUNT(*) n FROM users WHERE plan = 'member' AND plan_expires_at > ?", Date.now()),
        codes: await one("SELECT COUNT(*) n FROM invite_codes"),
        redemptions: await one("SELECT COUNT(*) n FROM redemptions"),
      });
    }
    return fail(404, "not_found");
  }
  return fail(404, "not_found");
}

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    try {
      return await route(req, env);
    } catch (e) {
      return fail(500, "server_error", e instanceof Error ? e.message : String(e));
    }
  },
};
