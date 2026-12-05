CREATE TABLE IF NOT EXISTS provider_quota_config (
  provider TEXT PRIMARY KEY,
  priority INTEGER NOT NULL,
  enabled INTEGER NOT NULL CHECK (enabled IN (0, 1)),
  quota_limit INTEGER NOT NULL CHECK (quota_limit > 0),
  monthly_limit_override INTEGER CHECK (monthly_limit_override > 0)
);

CREATE TABLE IF NOT EXISTS provider_quota_usage (
  provider TEXT NOT NULL,
  period_key TEXT NOT NULL,
  requests_reserved INTEGER NOT NULL CHECK (requests_reserved >= 0),
  PRIMARY KEY (provider, period_key)
);

CREATE TABLE IF NOT EXISTS railkit_recent_requests (
  id TEXT PRIMARY KEY,
  period_key TEXT NOT NULL,
  started_second INTEGER NOT NULL,
  lane TEXT NOT NULL CHECK (lane IN ('production', 'development'))
);

CREATE INDEX IF NOT EXISTS railkit_recent_requests_window
  ON railkit_recent_requests (lane, started_second);

CREATE INDEX IF NOT EXISTS railkit_recent_requests_expiry
  ON railkit_recent_requests (started_second);

CREATE TABLE IF NOT EXISTS tracking_cache (
  cache_key TEXT PRIMARY KEY NOT NULL,
  payload TEXT CHECK (payload IS NULL OR json_valid(payload)),
  stored_at_ms INTEGER,
  next_attempt_ms INTEGER NOT NULL,
  lease_token TEXT
) STRICT;

CREATE TRIGGER IF NOT EXISTS railkit_record_reservation
AFTER INSERT ON railkit_recent_requests
BEGIN
  INSERT INTO provider_quota_usage (provider, period_key, requests_reserved)
  VALUES ('railkit', NEW.period_key, 1)
  ON CONFLICT(provider, period_key) DO UPDATE
  SET requests_reserved = requests_reserved + 1;
  DELETE FROM railkit_recent_requests WHERE started_second <= NEW.started_second - 120;
END;

INSERT OR IGNORE INTO provider_quota_config
  (provider, priority, enabled, quota_limit, monthly_limit_override)
VALUES ('railkit', 1, 1, 20000, NULL);
