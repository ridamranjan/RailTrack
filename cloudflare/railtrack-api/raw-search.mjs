import { DEVELOPMENT_KEY_HEADER } from "../shared-quota/shared-quota.mjs";
import { lookupRailKit } from "./railkit-rest.mjs";
import { cachedTrainResponse, saveTrainResponse } from "./train-response-store.mjs";

const IST_DATE = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Kolkata", year: "numeric", month: "2-digit", day: "2-digit"
});
const STATION_CODE = /^[A-Z0-9]{1,8}$/;
const LIVE_REFRESH_INTERVAL_MS = 60_000;
const CLAIM = `
  INSERT INTO tracking_cache (cache_key, next_attempt_ms, lease_token)
  VALUES (?, ?, ?)
  ON CONFLICT(cache_key) DO UPDATE SET
    next_attempt_ms = excluded.next_attempt_ms, lease_token = excluded.lease_token
  WHERE next_attempt_ms <= ?
  RETURNING cache_key
`;

function rawTarget(url) {
  const info = /^\/v1\/raw\/trains\/(\d{5})\/info$/.exec(url.pathname);
  if (info) return { kind: "schedule", value: info[1] };
  const live = /^\/v1\/raw\/runs\/(\d{5})\/(\d{4}-\d{2}-\d{2})$/.exec(url.pathname);
  if (live) return { kind: "live", value: live[1], other: live[2] };
  if (url.pathname === "/v1/raw/trains/between") {
    const value = url.searchParams.get("from") ?? "";
    const other = url.searchParams.get("to") ?? "";
    if (STATION_CODE.test(value) && STATION_CODE.test(other) && value !== other) {
      return { kind: "pair", value, other };
    }
  }
  return null;
}

function rawResponse(body) {
  return new Response(body, {
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
  });
}

function errorResponse(message, status, retrySeconds) {
  const headers = { "Cache-Control": "no-store" };
  if (retrySeconds) headers["Retry-After"] = String(retrySeconds);
  return Response.json({ error: message }, { status, headers });
}

function supportedOriginDate(date, now) {
  const timestamp = Date.parse(date);
  if (!Number.isFinite(timestamp) || new Date(timestamp).toISOString().slice(0, 10) !== date) return false;
  const age = Date.parse(IST_DATE.format(now)) - timestamp;
  return age >= 0 && age <= 5 * 86_400_000;
}

export async function handleRawSearch(request, env) {
  const url = new URL(request.url);
  const target = rawTarget(url);
  if (!target) return errorResponse("Invalid train, station pair, or date.", 400);
  if (request.method !== "GET" && request.method !== "POST") {
    return errorResponse("Use GET or POST.", 405);
  }
  const { kind, value, other } = target;
  const archive = env.TRAIN_MAP_DB;
  const refresh = kind === "live" && request.method === "POST" && url.searchParams.get("refresh") === "1";
  const canReuse = row => row !== null && (!refresh || Date.now() - row.fetched_at_ms < LIVE_REFRESH_INTERVAL_MS);
  const cached = await cachedTrainResponse(archive, kind, value, other);
  if (canReuse(cached)) return rawResponse(cached.raw_response);
  if (request.method === "GET") return errorResponse("No saved RailKit response.", 404);

  const now = Date.now();
  if (kind === "live" && !supportedOriginDate(other, now)) {
    return errorResponse("RailKit live tracking covers today and the previous five days in IST.", 400);
  }
  const key = env.RAILKIT_API_KEY?.trim();
  if (!key) return errorResponse("The railway provider is unavailable.", 503);
  const ip = request.headers.get("CF-Connecting-IP");
  if (!ip || !(await env.TRACKING_RATE.limit({ key: ip })).success) {
    return errorResponse("Too many requests. Try again shortly.", 429, 60);
  }

  const cacheKey = "raw/" + [kind, value, other].filter(Boolean).join("/");
  const token = crypto.randomUUID();
  if (!await env.TRACKING_DB.prepare(CLAIM).bind(cacheKey, now + 40_000, token, now).first()) {
    return errorResponse("A matching lookup is in progress.", 429, 2);
  }

  try {
    const ready = await cachedTrainResponse(archive, kind, value, other);
    if (canReuse(ready)) return rawResponse(ready.raw_response);
    const result = await lookupRailKit({
      key, env, captureRaw: true, developmentKey: request.headers.get(DEVELOPMENT_KEY_HEADER)
    }, kind, value, other);
    if (!result.ok) return errorResponse(
      result.status === 404 ? "RailKit has no result for this search." : "RailKit could not complete the lookup.",
      result.status,
      result.status === 429 ? 60 : undefined
    );
    await saveTrainResponse(archive, kind, value, other, result);
    return rawResponse(result.rawResponse);
  } finally {
    await env.TRACKING_DB.prepare("DELETE FROM tracking_cache WHERE cache_key = ? AND lease_token = ?")
      .bind(cacheKey, token).run().catch(() => {});
  }
}
