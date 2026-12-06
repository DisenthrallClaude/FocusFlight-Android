-- Remote configuration served by GET /v1/update (update.json body, GitHub mirror list, API base URLs)
CREATE TABLE IF NOT EXISTS app_config (
  k TEXT PRIMARY KEY,
  v TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);
