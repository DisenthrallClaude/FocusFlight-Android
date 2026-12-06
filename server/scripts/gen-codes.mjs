#!/usr/bin/env node
// Batch-create invite codes through the admin API.
//   FF_API=https://focusflight-api.<sub>.workers.dev FF_ADMIN_TOKEN=... node scripts/gen-codes.mjs --count 20 --uses 1 --days 365 [--expires-in 90] [--prefix FF] [--note "beta"] [--csv out.csv]
//   node scripts/gen-codes.mjs --list            (latest codes)      node scripts/gen-codes.mjs --stats
//   node scripts/gen-codes.mjs --disable FF-AAAA-BBBB,FF-CCCC-DDDD
// Without FF_ADMIN_TOKEN it reads ../../secrets/admin_token.txt (workspace only, never in git).
import { readFileSync, writeFileSync, existsSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";
const here = dirname(fileURLToPath(import.meta.url));
const args = Object.fromEntries(process.argv.slice(2).reduce((a, x, i, all) => {
  if (x.startsWith("--")) a.push([x.slice(2), all[i + 1] && !all[i + 1].startsWith("--") ? all[i + 1] : true]);
  return a;
}, []));
const secretFile = join(here, "../../../secrets/admin_token.txt");
const token = process.env.FF_ADMIN_TOKEN || (existsSync(secretFile) ? readFileSync(secretFile, "utf8").trim() : "");
const urlFile = join(here, "../../../secrets/api_base_url.txt");
const api = (process.env.FF_API || (existsSync(urlFile) ? readFileSync(urlFile, "utf8").trim() : "")).replace(/\/+$/, "");
if (!token || !api) { console.error("Set FF_API and FF_ADMIN_TOKEN (or keep them in secrets/)"); process.exit(1); }
const call = async (path, init = {}) => {
  const r = await fetch(api + path, { ...init, headers: { "content-type": "application/json", authorization: `Bearer ${token}`, ...(init.headers || {}) } });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) { console.error(r.status, j); process.exit(2); }
  return j;
};
if (args.stats) console.log(await call("/admin/stats"));
else if (args.list) console.table((await call(`/admin/codes?limit=${args.limit || 50}`)).codes);
else if (args.disable) console.log(await call("/admin/codes/disable", { method: "POST", body: JSON.stringify({ codes: String(args.disable).split(",") }) }));
else {
  const body = {
    count: Number(args.count || 1), maxUses: Number(args.uses || 1), planDays: Number(args.days || 365),
    expiresInDays: args["expires-in"] ? Number(args["expires-in"]) : undefined, prefix: args.prefix || "FF", note: args.note,
  };
  const r = await call("/admin/codes", { method: "POST", body: JSON.stringify(body) });
  r.codes.forEach((c) => console.log(c));
  if (args.csv) { writeFileSync(args.csv, "code,max_uses,plan_days,expires_at\n" + r.codes.map((c) => `${c},${r.maxUses},${r.planDays},${r.expiresAt}`).join("\n") + "\n"); console.error("wrote", args.csv); }
}
