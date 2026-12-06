# FocusFlight API (Cloudflare Workers + D1)

Accounts (username + password, PBKDF2-SHA256 100k), invite-code membership, monthly free-flight quota (5/month).

- `migrations/0001_init.sql` — users, sessions, invite_codes, redemptions, flights_quota, rate_limits
- `src/index.ts` — the Worker (routes listed at the top of the file)
- `deploy.sh` — wrangler: creates D1 `focusflight`, applies migrations, deploys `focusflight-api` on workers.dev, sets the `ADMIN_TOKEN` secret from the workspace `secrets/` directory
- `scripts/gen-codes.mjs` — admin CLI: `node scripts/gen-codes.mjs --count 20 --uses 1 --days 365 --expires-in 90 --csv codes.csv`, `--list`, `--stats`, `--disable CODE1,CODE2`

The Android client reads the base URL from the Gradle property `ff.apiBaseUrl` (gradle.properties) → `BuildConfig.API_BASE_URL`.
Never commit `secrets/` (admin token, keystore).
