export const DEVELOPMENT_KEY_HEADER = "X-RailTrack-Development-Key";
export const QUOTA_LIMIT = 20_000;
export const SAFE_POINT = 300;
const PRODUCTION_PER_MINUTE = 500;
const DEVELOPMENT_PER_MINUTE = 100;
const DAY_MS = 86_400_000;

const SUM_REQUESTS = `
  COALESCE((
    SELECT SUM(requests_reserved) FROM provider_quota_usage
    WHERE provider = 'railkit' AND period_key BETWEEN ?2 AND ?1
  ), 0)
`;
const RESERVE = `
  INSERT INTO railkit_recent_requests (id, period_key, started_second, lane)
  SELECT ?7, ?1, ?5, ?6
  FROM provider_quota_config
  WHERE provider = 'railkit' AND enabled = 1
    AND typeof(COALESCE(monthly_limit_override, quota_limit)) = 'integer'
    AND ${SUM_REQUESTS} < MIN(?3, COALESCE(monthly_limit_override, quota_limit)) - ?4
    AND (
      SELECT COUNT(*) FROM railkit_recent_requests
      WHERE lane = ?6 AND started_second > ?5 - 60
    ) < ?8
  RETURNING id
`;
const READ_STATUS = `
  SELECT priority, enabled, MIN(?3, COALESCE(monthly_limit_override, quota_limit)) AS quota_limit,
    ${SUM_REQUESTS} AS used
  FROM provider_quota_config
  WHERE provider = 'railkit'
`;

function isDevelopment(env, presented) {
  const expected = env.DEVELOPMENT_API_KEY;
  if (typeof expected !== "string" || expected.length < 32 || presented?.length !== expected.length) {
    return false;
  }
  let difference = 0;
  for (let i = 0; i < expected.length; i++) {
    difference |= expected.charCodeAt(i) ^ presented.charCodeAt(i);
  }
  return difference === 0;
}

function period(now) {
  return [
    new Date(now).toISOString().slice(0, 7),
    new Date(now - 30 * DAY_MS).toISOString().slice(0, 7)
  ];
}

export async function reserveSharedQuota(env, developmentKey, now = Date.now()) {
  const development = isDevelopment(env, developmentKey);
  if (development ? env.DEVLOPMENT_API_FLAG !== "true" : env.PRODUCTION_API_FLAG !== "true") return null;
  const lane = development ? "development" : "production";
  return env.SHARED_QUOTA_DB.prepare(RESERVE).bind(
    ...period(now),
    QUOTA_LIMIT,
    development ? 0 : SAFE_POINT,
    Math.floor(now / 1_000),
    lane,
    crypto.randomUUID(),
    development ? DEVELOPMENT_PER_MINUTE : PRODUCTION_PER_MINUTE
  ).first();
}

export async function sharedQuotaStatus(env, now = Date.now()) {
  const [currentPeriod, earliestPeriod] = period(now);
  const row = await env.SHARED_QUOTA_DB.prepare(READ_STATUS)
    .bind(currentPeriod, earliestPeriod, QUOTA_LIMIT).first();
  const enabled = row?.enabled === 1 && Number.isInteger(row.quota_limit) && row.quota_limit > 0;
  return {
    period: currentPeriod,
    row,
    enabled,
    productionApiEnabled: enabled && env.PRODUCTION_API_FLAG === "true" && row.used < row.quota_limit - SAFE_POINT,
    developmentApiEnabled: enabled && env.DEVLOPMENT_API_FLAG === "true" && row.used < row.quota_limit
  };
}
