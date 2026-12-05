# RailTrack Cloudflare Worker

The Android app calls the Worker in [railtrack-api/worker.mjs](railtrack-api/worker.mjs). The Worker handles railway lookups, caching, and shared RailKit quota.

## Deployment bindings

| Binding | Purpose |
| --- | --- |
| RAILKIT_API_KEY | Worker secret for the upstream RailKit REST API. |
| DEVELOPMENT_API_KEY | Worker secret for the optional development quota lane. |
| TRACKING_DB | D1 tracking cache. Its table is defined in [quota-schema.sql](shared-quota/quota-schema.sql). |
| SHARED_QUOTA_DB | D1 quota storage. Use the same [quota schema](shared-quota/quota-schema.sql). |
| TRAIN_MAP_DB | D1 raw response storage. Apply [the train-map schema](train-map/schema.sql). |
| TRACKING_RATE | Workers rate-limiting binding for refresh requests. |
| RAILKIT | Optional service binding used for mapped lookups when REST is unavailable. Raw upstream lookups require the REST key. |
| PRODUCTION_API_FLAG, DEVLOPMENT_API_FLAG | Set each lane to the string true to enable it. The spelling of DEVLOPMENT_API_FLAG matches the current Worker binding. |

Use Cloudflare Worker secrets for upstream keys. For local Wrangler development, use an ignored .dev.vars or .env file next to your configuration. The repository ignores wrangler.local.toml, wrangler.local.json, and wrangler.local.jsonc for deployment-specific configuration. Keep Cloudflare deployment tokens in your local environment or CI secret store. [Cloudflare secrets documentation](https://developers.cloudflare.com/workers/configuration/secrets/)

The Android build receives only the Worker origin. Anyone with the APK can recover that origin. The Worker enforces upstream quotas and refresh rate limits.

## Test the Worker

From the repository root, run the tests with Node.js.

~~~sh
node --test cloudflare/railtrack-api/railkit-rest.test.mjs cloudflare/shared-quota/shared-quota.test.mjs
~~~
