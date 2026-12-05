import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { reserveSharedQuota, sharedQuotaStatus } from "./shared-quota.mjs";

const NOW = Date.parse("2026-12-05T12:00:00Z");
const DEV_KEY = "development-test-key-of-at-least-32-characters";

function database() {
  const sql = new DatabaseSync(":memory:");
  sql.exec(readFileSync(new URL("quota-schema.sql", import.meta.url), "utf8"));
  const binding = {
    prepare(statement) {
      return {
        bind(...args) {
          return { async first() { return sql.prepare(statement).get(...args); } };
        }
      };
    }
  };
  const env = {
    SHARED_QUOTA_DB: binding,
    PRODUCTION_API_FLAG: "true",
    DEVLOPMENT_API_FLAG: "true",
    DEVELOPMENT_API_KEY: DEV_KEY
  };
  return { sql, env };
}

test("production stops at 19,700; authenticated development can use the reserve up to 20,000", async () => {
  const { sql, env } = database();
  sql.exec("INSERT INTO provider_quota_usage VALUES ('railkit', '2026-12', 19699)");
  assert.ok(await reserveSharedQuota(env, null, NOW));
  assert.equal(await reserveSharedQuota({ ...env }, "incorrect-key", NOW), undefined);
  assert.equal((await sharedQuotaStatus(env, NOW)).productionApiEnabled, false);
  assert.ok(await reserveSharedQuota(env, DEV_KEY, NOW));

  sql.exec("UPDATE provider_quota_usage SET requests_reserved = 19999");
  assert.ok(await reserveSharedQuota({ ...env }, DEV_KEY, NOW));
  assert.equal(await reserveSharedQuota(env, DEV_KEY, NOW), undefined);
  assert.equal(await reserveSharedQuota(env, null, NOW), undefined);
  const status = await sharedQuotaStatus(env, NOW);
  assert.equal(status.row.used, 20000);
  assert.equal(status.developmentApiEnabled, false);
});

test("both callers share rolling limits of 500 production and 100 development per minute", async () => {
  const { env } = database();
  for (let n = 0; n < 500; n++) assert.ok(await reserveSharedQuota(n % 2 ? env : { ...env }, null, NOW));
  for (let n = 0; n < 100; n++) assert.ok(await reserveSharedQuota(n % 2 ? env : { ...env }, DEV_KEY, NOW));
  assert.equal(await reserveSharedQuota(env, null, NOW + 59_000), undefined);
  assert.equal(await reserveSharedQuota(env, DEV_KEY, NOW + 59_000), undefined);
  assert.ok(await reserveSharedQuota(env, null, NOW + 60_000));
  assert.ok(await reserveSharedQuota(env, DEV_KEY, NOW + 60_000));
  assert.equal((await sharedQuotaStatus(env, NOW)).row.used, 602);
});

test("manual production and development flags independently reject requests before reservation", async () => {
  const { env } = database();
  assert.equal(await reserveSharedQuota({ ...env, PRODUCTION_API_FLAG: "false" }, null, NOW), null);
  assert.equal(await reserveSharedQuota({ ...env, DEVLOPMENT_API_FLAG: "false" }, DEV_KEY, NOW), null);
  assert.equal((await sharedQuotaStatus(env, NOW)).row.used, 0);
});
