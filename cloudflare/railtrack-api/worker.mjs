import { lookupRailKit } from "./railkit-rest.mjs";
import { handleRawSearch } from "./raw-search.mjs";
import { saveTrainResponse } from "./train-response-store.mjs";
import { DEVELOPMENT_KEY_HEADER } from "../shared-quota/shared-quota.mjs";

// normalize.mjs
function text(value, limit = 180) {
  if (typeof value !== "string" && typeof value !== "number") return null;
  const result = String(value).trim();
  return result && !["--", "-", "SRC", "DST", "NA", "N/A"].includes(result) ? result.slice(0, limit) : null;
}
function number(value, min, max) {
  if (text(value) === null) return null;
  const result = Number(value);
  return Number.isFinite(result) && result >= min && result <= max ? result : null;
}
function code(value) {
  const result = text(value, 12)?.toUpperCase();
  return result && /^[A-Z0-9]{1,12}$/.test(result) ? result : null;
}
function coordinates(source) {
  const latitude = number(source?.latitude, -90, 90);
  const longitude = number(source?.longitude, -180, 180);
  return latitude === null || longitude === null || latitude === 0 && longitude === 0 ? null : { latitude, longitude };
}
const MONTHS = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"];
function railDate(value) {
  const match = /^(\d{1,2})-([A-Za-z]{3})-(\d{4})$/.exec(value ?? "");
  if (!match) return null;
  const month = MONTHS.indexOf(match[2].toLowerCase()) + 1;
  return month ? `${match[3]}-${String(month).padStart(2, "0")}-${match[1].padStart(2, "0")}` : null;
}
function observationTime(value) {
  const match = /^(\d{1,2}-[A-Za-z]{3}-\d{4})\s+(\d{2}:\d{2})(?::(\d{2}))?(?:\s+IST)?$/i.exec(value ?? "");
  if (!match) return null;
  const date = railDate(match[1]);
  const epoch = date ? Date.parse(`${date}T${match[2]}:${match[3] ?? "00"}+05:30`) : NaN;
  return Number.isFinite(epoch) && epoch <= Date.now() + 3e5 ? epoch : null;
}
function wimtDate(value) {
  if (/^\d{4}-\d{2}-\d{2}$/.test(value ?? "")) return value;
  if (/^\d{2}-\d{2}-\d{4}$/.test(value ?? "")) return value.split("-").reverse().join("-");
  return railDate(value);
}
function wimtObservationTime(value) {
  const match = /^([A-Za-z]{3})\s+(\d{1,2}),\s+(\d{4}),?\s+(\d{2}:\d{2}(?::\d{2})?)(?:\s+IST)?$/i.exec(value ?? "");
  return match ? observationTime(`${match[2]}-${match[1]}-${match[3]} ${match[4]}`) : observationTime(value);
}
function liveWimt(data, trainNumber, originDate) {
  const info = Array.isArray(data?.trainInfo) ? data.trainInfo.find((item) => text(item?.number) === trainNumber) : data?.trainInfo;
  if (text(info?.number) !== trainNumber || !Array.isArray(data.route) || data.route.length > 500) {
    throw new Error("INVALID_WIMT_RESPONSE");
  }
  if (wimtDate(text(data.startDate)) !== originDate) throw new Error("WRONG_JOURNEY_DATE");
  const observedAt = text(data.lastUpdatedAt, 64);
  const stationCode = code(data.currentLocation?.stnCode);
  const journeyStatus = text(data.status, 40)?.toLowerCase();
  const status = text(data.statusText) ?? (stationCode ? text(data.currentLocation?.status) : null);
  if (!isTerminalJourney(journeyStatus) && (data.isLive === false || !status && !stationCode)) {
    throw new Error("NO_WIMT_MOVEMENT_REPORT");
  }
  return {
    provider: "wimt",
    number: trainNumber,
    originDate,
    name: text(info.name) ?? trainNumber,
    status: status ?? journeyStatus,
    journeyStatus,
    observedAt,
    observedAtMs: wimtObservationTime(observedAt),
    stationCode,
    timeline: data.route.flatMap((item) => {
      const stationCode2 = code(item?.stnCode) ?? code(item?.stationCode);
      if (!stationCode2) return [];
      return [{
        code: stationCode2,
        name: text(item.stnName) ?? stationCode2,
        kind: item.isHalt === false ? "Pass-through" : "Stop",
        arrival: text(item.arrival?.scheduled, 32),
        departure: text(item.departure?.scheduled, 32),
        actualArrival: text(item.arrival?.actual, 32),
        actualDeparture: text(item.departure?.actual, 32),
        distanceKm: number(item.distanceKm, 0, 15e3),
        position: coordinates(item.coordinates)
      }];
    })
  };
}
function isTerminalJourney(status) {
  return ["cancelled", "canceled", "terminated", "completed"].includes(status);
}
function schedule(data, trainNumber) {
  const info = data?.trainInfo;
  if (text(info?.train_no) !== trainNumber || !Array.isArray(data.route) || data.route.length > 500) {
    throw new Error("INVALID_SCHEDULE");
  }
  const stations = data.route.map((item, index, route) => {
    const stationCode = code(item.stnCode);
    if (!stationCode) throw new Error("INVALID_STATION");
    return {
      code: stationCode,
      name: text(item.stnName) ?? stationCode,
      kind: index === 0 ? "Origin" : index === route.length - 1 ? "Destination" : "Scheduled stop",
      arrival: text(item.arrival, 32),
      departure: text(item.departure, 32),
      day: number(item.day, 1, 20),
      haltMinutes: number(item.haltMinutes, 0, 1440),
      distanceKm: number(item.distance, 0, 15e3),
      position: coordinates(item.coordinates)
    };
  });
  if (stations.length < 2) throw new Error("INCOMPLETE_SCHEDULE");
  return { number: trainNumber, name: text(info.train_name) ?? trainNumber, stations };
}
function live(data, trainNumber, originDate) {
  if (text(data?.trainNo) !== trainNumber || !Array.isArray(data.timeline) || data.timeline.length > 500) {
    throw new Error("INVALID_LIVE_RESPONSE");
  }
  const returnedDate = wimtDate(text(data.date));
  if (returnedDate !== originDate) throw new Error("WRONG_JOURNEY_DATE");
  const timeline = data.timeline.map((item) => {
    const stationCode = code(item.stationCode);
    if (!stationCode) throw new Error("INVALID_STATION");
    return {
      code: stationCode,
      name: text(item.stationName) ?? stationCode,
      kind: item.type === "intermediate" ? "Pass-through" : "Stop",
      arrival: text(item.arrival?.scheduled, 32),
      departure: text(item.departure?.scheduled, 32),
      actualArrival: text(item.arrival?.actual, 32),
      actualDeparture: text(item.departure?.actual, 32),
      distanceKm: number(item.distanceKm, 0, 15e3)
    };
  });
  const observedAt = text(data.lastUpdate, 64);
  return {
    provider: "ntes",
    number: trainNumber,
    originDate,
    name: text(data.trainName) ?? trainNumber,
    status: text(data.statusNote) ?? "No movement report",
    journeyStatus: text(data.progress?.journeyStatus, 40),
    observedAt,
    observedAtMs: observationTime(observedAt),
    stationCode: code(data.currentStationCode),
    timeline
  };
}

// search.mjs
const STATION_CODE = /^[A-Z0-9]{1,8}$/;
const TRAIN_NUMBER = /^\d{5}$/;
const NAME = /^[\p{L}\p{M}]+(?: [\p{L}\p{M}]+)*$/u;
function normalizedName(value) {
  return typeof value === "string" ? value.trim().replace(/\s+/g, " ").toUpperCase() : "";
}
function searchInput(kind, value, destination) {
  if (kind === "pair") {
    return STATION_CODE.test(value ?? "") && STATION_CODE.test(destination ?? "") && value !== destination ? { kind, value, destination, key: `search/pair/${value}/${destination}` } : null;
  }
  if (kind !== "stations" && kind !== "trains") return null;
  const name = normalizedName(value);
  if (name.length < 2 || name.length > 64 || !NAME.test(name)) return null;
  return { kind, value: name, key: `search/${kind}/${name}` };
}
function field(value) {
  return typeof value === "string" && value.trim() ? value.trim().slice(0, 125) : null;
}
function normalizeSearch(kind, source) {
  const rows = kind === "pair" ? source : kind === "stations" ? source?.stations : source?.trains;
  if (!Array.isArray(rows)) throw new Error("INVALID_SEARCH_RESPONSE");
  const results = new Map();
  for (const row of rows.slice(0, 120)) {
    if (kind === "stations") {
      const code2 = field(row?.code)?.toUpperCase();
      const name2 = field(row?.name);
      if (code2 && STATION_CODE.test(code2) && name2) results.set(code2, { code: code2, name: name2 });
      continue;
    }
    const number2 = String(row?.train_no ?? row?.trainNo ?? "");
    const name = field(row?.train_name ?? row?.trainName);
    if (TRAIN_NUMBER.test(number2) && name) {
      results.set(number2, { number: number2, name, departure: field(row?.from_time), arrival: field(row?.to_time) });
    }
  }
  return [...results.values()];
}

// worker.mjs
const LIVE_INTERVAL = 6e4;
const LIVE_MAP_INTERVAL = 10 * 6e4;
const SCHEDULE_INTERVAL = 3 * 864e5;
const SEARCH_INTERVAL = 24 * 60 * 6e4;
const LEASE_MS = 4e4;
const MAX_REPORT_AGE_MS = 6 * 864e5;
const formatter = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Kolkata",
  year: "numeric",
  month: "2-digit",
  day: "2-digit"
});
function response(payload, status = 200, headers = {}) {
  return Response.json(payload, { status, headers: { "Cache-Control": "no-store", ...headers } });
}
function retry(message, status, seconds) {
  return response({ error: message, retryAfterSeconds: seconds }, status, { "Retry-After": String(seconds) });
}
function dateMillis(value) {
  const millis = Date.parse(value);
  return Number.isFinite(millis) && new Date(millis).toISOString().slice(0, 10) === value ? millis : NaN;
}
async function read(db, key) {
  return db.prepare("SELECT payload, stored_at_ms, next_attempt_ms FROM tracking_cache WHERE cache_key = ?").bind(key).first();
}
function normalizeLiveMap(data) {
  const sweptAt = typeof data?.lastSweepAt === "number"
    ? data.lastSweepAt : Date.parse(data?.lastSweepAt);
  if (!Number.isFinite(sweptAt) || !Array.isArray(data?.trains) || data.trains.length > 8000) {
    throw new Error("INVALID_LIVE_MAP");
  }
  const dates = Object.create(null);
  for (const train of data.trains) {
    const trainNumber = text(train?.trainNo, 12);
    const date = wimtDate(text(train?.journeyDate));
    if (!/^\d{5}$/.test(trainNumber ?? "") || !Number.isFinite(dateMillis(date))) continue;
    if (!dates[trainNumber] || dates[trainNumber] < date) dates[trainNumber] = date;
  }
  return { dates, sweptAt, stale: data.stale !== false };
}

function railwayProvider(env, developmentKey, ctx) {
  const key = env.RAILKIT_API_KEY?.trim();
  if (!key) {
    return { lookup: (kind, value, other) => env.RAILKIT.lookup(kind, value, other, developmentKey) };
  }
  return {
    async lookup(kind, value, other) {
      const captureRaw = Boolean(ctx && env.TRAIN_MAP_DB && (kind === "schedule" || kind === "live" || kind === "pair"));
      const result = await lookupRailKit({ key, env, developmentKey, captureRaw }, kind, value, other);
      if (captureRaw && result.ok && result.rawResponse) {
        ctx.waitUntil(saveTrainResponse(env.TRAIN_MAP_DB, kind, value, other, result).catch(error => {
          console.warn("Raw RailKit response could not be saved", kind, error.name);
        }));
      }
      if (result.transportUnavailable && env.RAILKIT) {
        return env.RAILKIT.lookup(kind, value, other, developmentKey);
      }
      if (kind === "live-map" && result.ok) {
        return { ok: true, data: normalizeLiveMap(result.data) };
      }
      return result;
    }
  };
}

async function liveReport(provider, number2, date) {
  const ntes = await provider.lookup("live", number2, date);
  if (ntes.ok) {
    try {
      return { ok: true, data: live(ntes.data, number2, date) };
    } catch (error) {
      console.warn("NTES report could not be used", error.message);
    }
  } else if (![400, 404, 503].includes(ntes.status)) {
    return ntes;
  }
  const wimt = await provider.lookup("live-v2", number2, date);
  if (wimt.ok) {
    try {
      return { ok: true, data: liveWimt(wimt.data, number2, date) };
    } catch (error) {
      console.warn("WIMT report could not be used", error.message);
    }
  } else if (![400, 404, 503].includes(wimt.status)) {
    return wimt;
  }
  return ntes.ok ? { ok: false, status: 503 } : ntes;
}
function cached(row, now, dated) {
  return row?.payload && (!dated || now - row.stored_at_ms < MAX_REPORT_AGE_MS);
}
function cachedData(row, dated) {
  const data = JSON.parse(row.payload);
  if (dated && data.observedAtMs == null) data.observedAtMs = observationTime(data.observedAt);
  return data;
}
async function lookup(request, env, number2, date, search, { liveMap = false, ctx } = {}) {
  const now = Date.now();
  const key = liveMap ? "map/origin-dates" : search?.key ?? (date ? `live/${number2}/${date}` : `schedule/${number2}`);
  const db = env.TRACKING_DB;
  const stored = await read(db, key);
  const cachedResponse = (row, warning) => response({
    data: cachedData(row, date),
    fetchedAt: row.stored_at_ms,
    nextRefreshAt: row.next_attempt_ms,
    ...date ? { liveCacheVersion: 1 } : {},
    warning
  });
  if (request.method === "GET") {
    return cached(stored, now, date) ? cachedResponse(stored) : response({ error: "No shared cached result is available yet." }, 404);
  }
  if (stored && stored.next_attempt_ms > now) {
    return cached(stored, now, date) ? cachedResponse(stored) : retry("A lookup is pending or cooling down.", 429, Math.ceil((stored.next_attempt_ms - now) / 1e3));
  }
  if (date) {
    const age = dateMillis(formatter.format(now)) - dateMillis(date);
    if (!Number.isFinite(age) || age < 0 || age > 5 * 864e5) {
      return response({ error: "Select the train's origin departure date from the last six days in IST." }, 400);
    }
  }
  const limiterKey = request.headers.get("CF-Connecting-IP");
  if (!limiterKey || !(await env.TRACKING_RATE.limit({ key: limiterKey })).success) {
    return retry("Too many requests. Try again shortly.", 429, 60);
  }
  const token = crypto.randomUUID();
  const lease = await db.prepare(`
        INSERT INTO tracking_cache (cache_key, next_attempt_ms, lease_token) VALUES (?, ?, ?)
        ON CONFLICT(cache_key) DO UPDATE
          SET next_attempt_ms = excluded.next_attempt_ms, lease_token = excluded.lease_token
          WHERE tracking_cache.next_attempt_ms <= ?
        RETURNING cache_key
    `).bind(key, now + LEASE_MS, token, now).first();
  if (!lease) return retry("Another request is refreshing this journey.", 429, 20);
  let cooldown = liveMap ? LIVE_MAP_INTERVAL : LIVE_INTERVAL;
  let status = 503;
  let message = "RailKit did not return a usable response. Try again later.";
  try {
    const provider = railwayProvider(env, request.headers.get(DEVELOPMENT_KEY_HEADER), ctx);
    const result = liveMap ? await provider.lookup("live-map")
      : date ? await liveReport(provider, number2, date)
      : search ? await provider.lookup(search.kind, search.value, search.destination)
      : await provider.lookup("schedule", number2);
    if (result.quotaLimited) {
      await db.prepare("UPDATE tracking_cache SET next_attempt_ms = ?, lease_token = NULL WHERE cache_key = ? AND lease_token = ?")
        .bind(now, key, token).run();
      const warning = "The shared RailKit quota or rate limit has been reached.";
      return cached(stored, now, date) ? cachedResponse(stored, warning) : retry(warning, 429, 60);
    }
    if (result.ok || search && result.status === 404) {
      const body = search ? result.ok ? normalizeSearch(search.kind, result.data) : [] : date || liveMap ? result.data : schedule(result.data, number2);
      const serialized = JSON.stringify(body);
      if (serialized.length > 22e4) throw new Error("EXCESSIVE_PROVIDER_RESPONSE");
      const fetchedAt = Date.now();
      const nextRefreshAt2 = fetchedAt + (liveMap ? LIVE_MAP_INTERVAL : search ? SEARCH_INTERVAL : date ? LIVE_INTERVAL : SCHEDULE_INTERVAL);
      const previous = date && stored?.payload ? cachedData(stored, date) : null;
      const terminal = isTerminalJourney(body.journeyStatus);
      const retain = previous?.observedAtMs && (body.observedAtMs ? body.observedAtMs < previous.observedAtMs : !terminal);
      const applied = await db.prepare(`
                UPDATE tracking_cache SET payload = ?, stored_at_ms = ?, next_attempt_ms = ?, lease_token = NULL
                WHERE cache_key = ? AND lease_token = ? RETURNING cache_key
            `).bind(
        retain ? stored.payload : serialized,
        retain ? stored.stored_at_ms : fetchedAt,
        nextRefreshAt2,
        key,
        token
      ).first();
      if (!applied) return retry("A newer refresh is in progress.", 429, 20);
      return response({
        data: retain ? previous : body,
        fetchedAt: retain ? stored.stored_at_ms : fetchedAt,
        nextRefreshAt: nextRefreshAt2,
        ...date ? { liveCacheVersion: 1 } : {}
      });
    }
    status = result.status;
    if (status === 429) {
      message = "The shared RailKit quota or rate limit has been reached.";
      cooldown = 60 * 6e4;
    } else if (status === 404) {
      message = date ? "RailKit has no report for this train and origin date." : "RailKit did not find this train.";
    }
  } catch (error) {
    console.warn("tracking lookup failed", error.name);
  }
  const nextRefreshAt = Date.now() + cooldown;
  await db.prepare("UPDATE tracking_cache SET next_attempt_ms = ?, lease_token = NULL WHERE cache_key = ? AND lease_token = ?").bind(nextRefreshAt, key, token).run();
  return cached(stored, now, date) ? cachedResponse({ ...stored, next_attempt_ms: nextRefreshAt }, message) : retry(message, status, Math.ceil(cooldown / 1e3));
}
async function latestRun(request, env, number2) {
  const today = formatter.format(Date.now());
  const earliest = new Date(dateMillis(today) - 5 * 864e5).toISOString().slice(0, 10);
  const snapshot = await lookup(request, env, null, null, null, { liveMap: true });
  const map = snapshot.ok ? (await snapshot.json()).data : null;
  const mapDate = map?.dates?.[number2];
  const validMapDate = Number.isFinite(dateMillis(mapDate)) && mapDate >= earliest && mapDate <= today;
  if (validMapDate && !map.stale && Date.now() - map.sweptAt <= 2 * LIVE_MAP_INTERVAL) {
    return response({ number: number2, originDate: mapDate, source: "live-map" });
  }
  const previous = await env.TRACKING_DB.prepare(`
        SELECT json_extract(payload, '$.originDate') AS origin_date FROM tracking_cache
        WHERE cache_key BETWEEN ? AND ? AND payload IS NOT NULL
          AND json_extract(payload, '$.number') = ?
          AND json_extract(payload, '$.observedAtMs') > 0
          AND COALESCE(json_extract(payload, '$.journeyStatus'), '') NOT IN ('cancelled', 'canceled')
        ORDER BY cache_key DESC LIMIT 1
    `).bind(`live/${number2}/${earliest}`, `live/${number2}/${today}`, number2).first();
  const date = previous?.origin_date;
  const validPrevious = Number.isFinite(dateMillis(date)) && date >= earliest && date <= today;
  if (validPrevious && (!validMapDate || date >= mapDate)) {
    return response({ number: number2, originDate: date, source: "cached-report" });
  }
  if (validMapDate) return response({ number: number2, originDate: mapDate, source: "last-live-map" });
  if (!snapshot.ok && snapshot.status !== 404) return snapshot;
  return response({ error: "No recent origin departure date could be confirmed." }, 404);
}
export default {
  async scheduled(_event, env) {
    const now = Date.now();
    await env.TRACKING_DB.prepare(`
            DELETE FROM tracking_cache WHERE cache_key IN (
                SELECT cache_key FROM tracking_cache
                WHERE next_attempt_ms < ?1 AND (
                    stored_at_ms IS NULL OR
                    (cache_key LIKE 'live/%' AND stored_at_ms < ?2) OR
                    (cache_key LIKE 'search/%' AND stored_at_ms < ?3)
                )
                LIMIT 1000
            )
        `).bind(now, now - MAX_REPORT_AGE_MS, now - 7 * 864e5).run();
  },
  async fetch(request, env, ctx) {
    const { pathname, searchParams } = new URL(request.url);
    if (pathname.startsWith("/v1/raw/")) {
      try {
        return await handleRawSearch(request, env);
      } catch (error) {
        console.warn("Raw RailKit search failed", error.name);
        return response({ error: "Railway search is temporarily unavailable." }, 503);
      }
    }
    if (pathname === "/health" && request.method === "GET") {
      await env.TRACKING_DB.prepare("SELECT cache_key FROM tracking_cache LIMIT 1").first();
      return response({ service: "railtrack-api", status: "ok" }, 200, {
        "X-RailTrack-Transport": env.RAILKIT_API_KEY?.trim() ? "railkit-rest" : "service-binding"
      });
    }
    const schedulePath = /^\/v1\/trains\/([0-9]{5})\/schedule$/.exec(pathname);
    const latestPath = /^\/v1\/trains\/([0-9]{5})\/latest-run$/.exec(pathname);
    const livePath = /^\/v1\/runs\/([0-9]{5})\/(\d{4}-\d{2}-\d{2})$/.exec(pathname);
    const searchPath = /^\/v1\/search\/(pair|stations|trains)$/.exec(pathname);
    const search = searchPath && searchInput(
      searchPath[1],
      searchParams.get(searchPath[1] === "pair" ? "from" : "q"),
      searchParams.get("to")
    );
    const match = schedulePath ?? livePath;
    if (searchPath && !search) return response({ error: "Enter a valid search or two different station codes." }, 400);
    if (!match && !search && !latestPath) return response({ error: "Endpoint not found." }, 404);
    if (!["GET", "POST"].includes(request.method)) return response({ error: "Use GET or POST." }, 405);
    try {
      if (latestPath) return await latestRun(request, env, latestPath[1]);
      return await lookup(request, env, match?.[1], livePath?.[2], search, { ctx });
    } catch (error) {
      console.error("tracking request failed", error.name);
      return response({ error: "Tracking is temporarily unavailable." }, 503);
    }
  }
};
