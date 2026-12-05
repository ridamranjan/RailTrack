import { reserveSharedQuota } from "../shared-quota/shared-quota.mjs";

const RAILKIT_ORIGIN = "https://api.railkit.in";
const MAX_RESPONSE_BYTES = 8 * 1024 * 1024;

function endpoint(kind, value, other) {
  const segment = encodeURIComponent(value ?? "");
  const date = kind === "live" || kind === "live-v2" ? other.split("-").reverse().join("-") : null;
  let path;
  switch (kind) {
    case "schedule": path = "/api/v1/trains/" + segment + "/info"; break;
    case "live": path = "/api/v1/trains/" + segment + "/live/" + date; break;
    case "live-v2": path = "/api/v2/trains/" + segment + "/live/" + date; break;
    case "live-map": path = "/api/v1/trains/live-map"; break;
    case "pair": path = "/api/v1/trains/between/" + segment + "/" + encodeURIComponent(other); break;
    case "stations": path = "/api/v1/stations/search"; break;
    case "trains": path = "/api/v1/trains/search"; break;
    default: throw new Error("Unknown RailKit lookup");
  }
  const url = new URL(path, RAILKIT_ORIGIN);
  if (kind === "stations" || kind === "trains") url.searchParams.set("name", value);
  return url;
}

function failure(responseStatus, payload) {
  const error = payload?.error;
  const status = Number(payload?.statusCode ?? payload?.status ?? error?.statusCode);
  const detail = [error?.code, error?.message, typeof error === "string" ? error : null, payload?.message]
    .filter(value => typeof value === "string").join(" ");
  if (responseStatus === 429 || status === 429 || /\b429\b|rate[_ -]limit|quota|too[_ -]many/i.test(detail)) {
    return { ok: false, status: 429 };
  }
  if (responseStatus === 404 || status === 404 || /not[_ -]found|no live|no record|does not run/i.test(detail)) {
    return { ok: false, status: 404 };
  }
  return { ok: false, status: 503 };
}

async function readBody(response) {
  if (!response.body) return null;
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let size = 0;
  let body = "";
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) return body + decoder.decode();
      size += value.byteLength;
      if (size > MAX_RESPONSE_BYTES) throw new Error("RailKit response exceeded size limit");
      body += decoder.decode(value, { stream: true });
    }
  } finally {
    if (size > MAX_RESPONSE_BYTES) void reader.cancel().catch(() => {});
    reader.releaseLock();
  }
}

async function railKitFetch(url, key) {
  const options = {
    headers: { "x-api-key": key, accept: "application/json" },
    redirect: "manual",
    signal: AbortSignal.timeout(10_000)
  };
  for (let redirects = 0; redirects <= 2; redirects++) {
    const response = await fetch(url.href, options);
    if (response.status < 300 || response.status >= 400) return response;
    const location = response.headers.get("Location");
    const next = location ? new URL(location, url) : null;
    if (next?.origin !== RAILKIT_ORIGIN || !/^\/api\/v[12]\//.test(next.pathname)) {
      const railKitHost = next?.hostname === "railkit.in" || next?.hostname.endsWith(".railkit.in");
      console.warn("RailKit REST redirect rejected", response.status, next?.protocol,
        railKitHost ? next.hostname : "other host", next?.pathname.startsWith("/api/"));
      return null;
    }
    if (redirects === 2) return response;
    void response.body?.cancel().catch(() => {});
    url = next;
  }
}

export async function lookupRailKit({ key, env, developmentKey, captureRaw }, kind, value, other) {
  const url = endpoint(kind, value, other);
  if (!await reserveSharedQuota(env, developmentKey)) {
    return { ok: false, status: 429, quotaLimited: true };
  }
  try {
    const response = await railKitFetch(url, key);
    if (!response) return { ok: false, status: 503, transportUnavailable: true };
    const body = await readBody(response).catch(() => null);
    let payload;
    try {
      payload = JSON.parse(body);
    } catch {
      payload = null;
    }
    if (response.ok && payload?.success === true) {
      return captureRaw
        ? { ok: true, data: payload.data, rawResponse: body, fetchedAt: Date.now() }
        : { ok: true, data: payload.data };
    }
    if (response.ok && kind === "live-map" && Array.isArray(payload?.trains)) {
      return { ok: true, data: payload };
    }
    const result = failure(response.status, payload);
    if (result.status === 503) {
      console.warn("RailKit REST lookup rejected", kind, response.status, payload != null);
    }
    return result;
  } catch (error) {
    const message = String(error?.message ?? "");
    const failureKind = /cache mode/i.test(message) ? "unsupported cache mode"
      : /header|bytestring/i.test(message) ? "invalid header"
      : /redirect/i.test(message) ? "unexpected redirect"
      : error.name;
    console.warn("RailKit REST request failed", kind, failureKind);
    return { ok: false, status: 503, transportUnavailable: true };
  }
}
