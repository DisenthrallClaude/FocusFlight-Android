#!/usr/bin/env bash
# Deploy the FocusFlight API (Cloudflare Workers + D1) with wrangler.
# Needs: CLOUDFLARE_API_TOKEN (Workers Scripts:Edit, D1:Edit, Account Settings:Read) and CLOUDFLARE_ACCOUNT_ID.
# Secrets live in the workspace secrets/ dir (never in git): admin_token.txt is created on first run.
set -euo pipefail
cd "$(dirname "$0")"
SECRETS=${FF_SECRETS_DIR:-../../secrets}
export CLOUDFLARE_ACCOUNT_ID=${CLOUDFLARE_ACCOUNT_ID:-$(cat "$SECRETS/cloudflare_account_id.txt" 2>/dev/null)}
: "${CLOUDFLARE_ACCOUNT_ID:?set CLOUDFLARE_ACCOUNT_ID}"
[ -d node_modules ] || npm install --no-audit --no-fund
# 1) D1 database (idempotent)
DBID=$(npx wrangler d1 list --json 2>/dev/null | node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{const l=JSON.parse(s||"[]");const d=l.find(x=>x.name==="focusflight");console.log(d?d.uuid:"")})')
if [ -z "$DBID" ]; then npx wrangler d1 create focusflight; DBID=$(npx wrangler d1 list --json | node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{console.log(JSON.parse(s).find(x=>x.name==="focusflight").uuid)})'); fi
sed -i.bak "s/database_id = \".*\"/database_id = \"$DBID\"/" wrangler.toml && rm -f wrangler.toml.bak
# 2) schema
npx wrangler d1 migrations apply focusflight --remote
# 3) worker
npx wrangler deploy | tee /tmp/ff_deploy.log
URL=$(grep -oE "https://[a-z0-9.-]+\.workers\.dev" /tmp/ff_deploy.log | head -1)
# 4) admin token (generated once, kept only in secrets/)
mkdir -p "$SECRETS"; chmod 700 "$SECRETS"
[ -s "$SECRETS/admin_token.txt" ] || (openssl rand -base64 36 | tr -d '\n/+=' > "$SECRETS/admin_token.txt"; chmod 600 "$SECRETS/admin_token.txt")
npx wrangler secret put ADMIN_TOKEN < "$SECRETS/admin_token.txt"
[ -n "$URL" ] && echo "$URL" > "$SECRETS/api_base_url.txt"
echo "deployed: $URL  (D1 $DBID)"
