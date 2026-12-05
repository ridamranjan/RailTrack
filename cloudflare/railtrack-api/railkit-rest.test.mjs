import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { lookupRailKit } from "./railkit-rest.mjs";
import worker from "./worker.mjs";

function sharedQuota(allowed = true) {
  const reservations = [];
  return {
    reservations,
    prepare(sql) {
      assert.match(sql, /INSERT INTO railkit_recent_requests/);
      return {
        bind(current, earliest) {
          return {
            async first() {
              reservations.push({ current, earliest });
              return allowed ? { requests_reserved: 1 } : null;
            }
          };
        }
      };
    }
  };
}

test("maps each lookup to RailKit REST and reserves a shared quota slot", async t => {
  const quotaDb = sharedQuota();
  const calls = t.mock.method(globalThis, "fetch", async () =>
    Response.json({ success: true, data: { marker: "rest" } })
  );

  const cases = [
    ["schedule", "12392", null, "/api/v1/trains/12392/info"],
    ["live", "12392", "2026-12-05", "/api/v1/trains/12392/live/05-12-2026"],
    ["live-v2", "12392", "2026-12-05", "/api/v2/trains/12392/live/05-12-2026"],
    ["live-map", null, null, "/api/v1/trains/live-map"],
    ["stations", "NEW DELHI", null, "/api/v1/stations/search?name=NEW+DELHI"],
    ["trains", "VANDE BHARAT", null, "/api/v1/trains/search?name=VANDE+BHARAT"],
    ["pair", "NDLS", "PNBE", "/api/v1/trains/between/NDLS/PNBE"]
  ];
  for (const [kind, value, other, expected] of cases) {
    const result = await lookupRailKit({ env: { SHARED_QUOTA_DB: quotaDb, PRODUCTION_API_FLAG: "true" }, key: "test-key" }, kind, value, other);
    assert.deepEqual(result, { ok: true, data: { marker: "rest" } });
    const [url, options] = calls.mock.calls.at(-1).arguments;
    assert.equal(url, "https://api.railkit.in" + expected);
    assert.equal(options.headers["x-api-key"], "test-key");
    assert.equal(options.redirect, "manual");
  }
  assert.equal(quotaDb.reservations.length, cases.length);
});

test("fails closed on quota and preserves upstream miss and limit signals", async t => {
  const upstream = t.mock.method(globalThis, "fetch", async () =>
    new Response("Too Many Requests", { status: 429 })
  );
  const allowed = { key: "test-key", env: { SHARED_QUOTA_DB: sharedQuota(), PRODUCTION_API_FLAG: "true" } };
  const blocked = { key: "test-key", env: { SHARED_QUOTA_DB: sharedQuota(false), PRODUCTION_API_FLAG: "true" } };

  assert.deepEqual(await lookupRailKit(blocked, "schedule", "12392"), { ok: false, status: 429, quotaLimited: true });
  assert.equal(upstream.mock.callCount(), 0);
  assert.deepEqual(await lookupRailKit(allowed, "schedule", "12392"), { ok: false, status: 429 });
  upstream.mock.mockImplementation(async () => Response.json({ success: false, error: { code: "NOT_FOUND" } }));
  assert.deepEqual(await lookupRailKit(allowed, "schedule", "12392"), { ok: false, status: 404 });
  upstream.mock.mockImplementation(async () => new Response("Bad credential", { status: 401 }));
  assert.deepEqual(await lookupRailKit(allowed, "schedule", "12392"), { ok: false, status: 503 });
});

function trackingDb() {
  return {
    prepare(sql) {
      return {
        bind() {
          return {
            async first() { return sql.startsWith("SELECT") ? null : { cache_key: "test" }; },
            async run() {}
          };
        }
      };
    }
  };
}

function trackEnvironment() {
  return {
    SHARED_QUOTA_DB: sharedQuota(),
    PRODUCTION_API_FLAG: "true",
    TRACKING_DB: trackingDb(),
    TRACKING_RATE: { async limit() { return { success: true }; } }
  };
}

function request(path) {
  return new Request("https://railtrack.example" + path, {
    method: "POST",
    headers: { "CF-Connecting-IP": "192.0.2.1" }
  });
}

test("configured Worker preserves station-search responses through REST", async t => {
  t.mock.method(globalThis, "fetch", async () =>
    Response.json({ success: true, data: { stations: [{ code: "NDLS", name: "New Delhi" }] } })
  );
  const env = {
    ...trackEnvironment(),
    RAILKIT_API_KEY: "test-key",
    RAILKIT: { lookup() { assert.fail("The linked Worker should not handle a configured REST lookup"); } }
  };

  const response = await worker.fetch(request("/v1/search/stations?q=New+Delhi"), env);
  assert.equal(response.status, 200);
  assert.deepEqual((await response.json()).data, [{ code: "NDLS", name: "New Delhi" }]);
});

test("latest-run keeps the existing compact date map and stays compatible without a secret", async t => {
  const now = new Date();
  const date = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(now);
  const fetchCalls = t.mock.method(globalThis, "fetch", async () => Response.json({
    success: true,
    data: {
      lastSweepAt: now.toISOString(),
      stale: false,
      trains: [{ trainNo: "12392", journeyDate: date.split("-").reverse().join("-") }]
    }
  }));
  const path = "/v1/trains/12392/latest-run";
  const direct = await worker.fetch(request(path), { ...trackEnvironment(), RAILKIT_API_KEY: "test-key" });
  assert.deepEqual(await direct.json(), { number: "12392", originDate: date, source: "live-map" });

  const legacy = await worker.fetch(request(path), {
    ...trackEnvironment(),
    RAILKIT: {
      async lookup(kind) {
        assert.equal(kind, "live-map");
        return { ok: true, data: { dates: { "12392": date }, sweptAt: +now, stale: false } };
      }
    }
  });
  assert.deepEqual(await legacy.json(), { number: "12392", originDate: date, source: "live-map" });
  assert.equal(fetchCalls.mock.callCount(), 1);
});

test("stores exact V1 response bodies, one latest row per train, after their own upstream requests", async t => {
  const day = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format();
  const yesterday = new Date(Date.parse(day) - 86_400_000).toISOString().slice(0, 10);
  const toProviderDate = value => value.split("-").reverse().join("-");
  const sql = new DatabaseSync(":memory:");
  sql.exec(readFileSync(new URL("../train-map/schema.sql", import.meta.url), "utf8"));

  let infoTitle = "First train response";
  let liveAvailable = true;
  const infoBody = () => JSON.stringify({
    success: true,
    data: {
      trainInfo: { train_no: "22928", train_name: infoTitle },
      route: [{ stnCode: "NDLS" }, { stnCode: "PNBE" }]
    },
    untouched: "meta"
  }, null, 2);

  const liveBody = date => JSON.stringify({
    success: true, data: { trainNo: "22928", date, timeline: [] }
  }, null, 2);

  const fetchCalls = t.mock.method(globalThis, "fetch", async url => {
    if (url.includes("/api/v2/")) return Response.json({
      success: true,
      data: { trainInfo: { number: "22928" }, startDate: day, status: "completed", route: [] }
    });
    if (url.includes("/live/")) {
      if (!liveAvailable) return new Response(null, { status: 404 });
      return new Response(liveBody(url.split("/").at(-1)));
    }
    return new Response(infoBody());
  });
  const env = {
    ...trackEnvironment(),
    RAILKIT_API_KEY: "test-key",
    TRAIN_MAP_DB: {
      prepare(statement) {
        return {
          bind(...args) {
            return {
              async run() { return sql.prepare(statement).run(...args); }
            };
          }
        };
      }
    }
  };
  const tasks = [];
  const ctx = { waitUntil(task) { tasks.push(task); } };
  const getInfo = () => sql.prepare('SELECT raw_response FROM "train-info"').all();
  const getTrack = () => sql.prepare('SELECT origin_date, raw_response FROM "train-track"').all();

  assert.equal((await worker.fetch(new Request("https://railtrack.example/v1/trains/22928/schedule"), env, ctx)).status, 404);
  assert.equal(fetchCalls.mock.callCount(), 0);
  assert.deepEqual(getInfo(), []);
  assert.deepEqual(getTrack(), []);

  assert.equal((await worker.fetch(request("/v1/trains/22928/schedule"), env, ctx)).status, 200);
  await Promise.all(tasks);
  assert.equal(getInfo()[0].raw_response, infoBody());
  assert.deepEqual(getTrack(), []);
  infoTitle = "Latest train response";
  assert.equal((await worker.fetch(request("/v1/trains/22928/schedule"), env, ctx)).status, 200);
  await Promise.all(tasks);
  assert.deepEqual(getInfo().map(row => row.raw_response), [infoBody()]);

  assert.equal((await worker.fetch(request("/v1/runs/22928/" + yesterday), env, ctx)).status, 200);
  assert.equal((await worker.fetch(request("/v1/runs/22928/" + day), env, ctx)).status, 200);
  await Promise.all(tasks);
  assert.deepEqual(getTrack().map(row => ({ ...row })), [
    { origin_date: day, raw_response: liveBody(toProviderDate(day)) }
  ]);

  liveAvailable = false;
  const fallback = await worker.fetch(request("/v1/runs/22928/" + day), env, ctx);
  assert.equal((await fallback.json()).data.provider, "wimt");
  await Promise.all(tasks);
  assert.deepEqual(getTrack().map(row => row.raw_response), [liveBody(toProviderDate(day))]);
  assert.equal(fetchCalls.mock.calls.filter(call => call.arguments[0].endsWith("/22928/info")).length, 2);
});

test("raw station-pair lookup reads D1 first and stores the unchanged RailKit result once", async t => {
  const sql = new DatabaseSync(":memory:");
  sql.exec(readFileSync(new URL("../train-map/schema.sql", import.meta.url), "utf8"));
  const payload = '{\n  "success": true, "data": [{"train_no":"22928"}]\n}';
  const fetchCalls = t.mock.method(globalThis, "fetch", async url => {
    assert.equal(url, "https://api.railkit.in/api/v1/trains/between/NDLS/PNBE");
    return new Response(payload);
  });
  const env = {
    ...trackEnvironment(),
    RAILKIT_API_KEY: "test-key",
    TRAIN_MAP_DB: {
      prepare(statement) {
        return {
          bind(...args) {
            return {
              async first() { return sql.prepare(statement).get(...args); },
              async run() { return sql.prepare(statement).run(...args); }
            };
          }
        };
      }
    }
  };
  const path = "/v1/raw/trains/between?from=NDLS&to=PNBE";
  const get = new Request("https://railtrack.example" + path);
  assert.equal((await worker.fetch(get, env)).status, 404);
  assert.equal(fetchCalls.mock.callCount(), 0);
  assert.equal(await (await worker.fetch(request(path), env)).text(), payload);
  assert.equal(await (await worker.fetch(get, env)).text(), payload);
  assert.equal(await (await worker.fetch(request(path), env)).text(), payload);
  assert.equal(fetchCalls.mock.callCount(), 1);
  assert.equal(sql.prepare('SELECT raw_response FROM "train-between"').get().raw_response, payload);
});

test("raw live refresh replaces a stale snapshot and reuses a report fetched within a minute", async t => {
  const sql = new DatabaseSync(":memory:");
  sql.exec(readFileSync(new URL("../train-map/schema.sql", import.meta.url), "utf8"));
  const date = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format();
  const snapshot = station => JSON.stringify({
    success: true, data: { trainNo: "19037", date, currentStationCode: station, timeline: [] }
  });
  const previous = snapshot("NDLS");
  const latest = snapshot("GZB");
  sql.prepare('INSERT INTO "train-track" VALUES (?, ?, ?, ?)').run("19037", date, Date.now() - 61_000, previous);
  const upstream = t.mock.method(globalThis, "fetch", async () => new Response(latest));
  const env = {
    ...trackEnvironment(),
    RAILKIT_API_KEY: "test-key",
    TRAIN_MAP_DB: {
      prepare(statement) {
        return {
          bind(...args) {
            return {
              async first() { return sql.prepare(statement).get(...args); },
              async run() { return sql.prepare(statement).run(...args); }
            };
          }
        };
      }
    }
  };
  const path = "/v1/raw/runs/19037/" + date;
  const get = () => new Request("https://railtrack.example" + path);
  const refresh = () => request(path + "?refresh=1");
  assert.equal(await (await worker.fetch(get(), env)).text(), previous);
  assert.equal(await (await worker.fetch(request(path), env)).text(), previous);
  assert.equal(upstream.mock.callCount(), 0);
  assert.equal(await (await worker.fetch(refresh(), env)).text(), latest);
  assert.equal(await (await worker.fetch(refresh(), env)).text(), latest);
  assert.equal(await (await worker.fetch(get(), env)).text(), latest);
  assert.equal(upstream.mock.callCount(), 1);
  assert.equal(env.SHARED_QUOTA_DB.reservations.length, 1);

  sql.prepare('UPDATE "train-track" SET fetched_at_ms = ?').run(Date.now() - 61_000);
  upstream.mock.mockImplementation(async () => new Response(null, { status: 503 }));
  assert.equal((await worker.fetch(refresh(), env)).status, 503);
  assert.equal(await (await worker.fetch(get(), env)).text(), latest);
});
