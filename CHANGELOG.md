# Changelog

Releases follow [semantic versioning](https://semver.org): tag `v0.1.0` publishes `0.1.0` to Maven Central. Below 1.0, a minor version adds or changes generated code and a patch version only fixes; from 1.0, a major version is a breaking change or a new pinned API version. Each entry names the API version the release pins (`Trackberry-Version`); a release that moves the pin starts with "Breaking".

## 0.2.0 (2026-12-06)

Pins API version `2026-10-01` (the spec of the trackberry commit in `openapi/SOURCE`).

- ERP sync helpers in the hand-written layer: `trackberry.erpSync()` keeps articles (`syncProduct`, `syncProducts`) and customers, suppliers or forwarders (`syncCompany`, `syncCompanies`) in Trackberry. Each looks the record up (products by ERP numbers, then SKU; companies by role and ERP code, then by code alone, which fails the item if it belongs to a company without that role), creates it if missing, patches only what differs and sends nothing when it already matches. Inputs are trimmed. Results are `SyncResult`s with a `SyncOutcome` (`CREATED`, `UPDATED`, `UNCHANGED`, `FAILED`) and carry the record when there was one; a lookup that matches more than one record fails with the new `AmbiguousLookupException`. A batch records failures about an item and carries on, and aborts on 401, 403, 429, 5xx, connection errors, unreadable answers, interrupts and a null item. No change to the generated code or the pinned API version.

## 0.1.0 (2026-12-05)

Pins API version `2026-10-01` (the spec of the trackberry commit in `openapi/SOURCE`).

- First version: the client generated from the OpenAPI document (openapi-generator 7.28.0, `java` generator, `native` library), and the `Trackberry` client on top of it: bearer token, pinned `Trackberry-Version`, retries honouring `Retry-After` with jittered backoff otherwise, an automatic `Idempotency-Key` on writes, typed `TrackberryException`s, `listAll` pagination, `Webhook.verify` and `isSandbox()`.
