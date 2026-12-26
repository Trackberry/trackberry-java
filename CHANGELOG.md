# Changelog

Releases follow [semantic versioning](https://semver.org): tag `v0.1.0` publishes `0.1.0` to Maven Central. Below 1.0, a minor version adds or changes generated code and a patch version only fixes; from 1.0, a major version is a breaking change or a new pinned API version. Each entry names the API version the release pins (`Trackberry-Version`); a release that moves the pin starts with "Breaking".

## 0.3.0 (2026-12-26)

Pins API version `2026-10-01` (the spec of the trackberry commit in `openapi/SOURCE`).

- New: ERP reservations. `reserveShipmentForErp` sets a shipment aside before you enter it in the ERP, so that a second computer does not enter it too, and `releaseErpReservation` gives it back. `RecordErpExportRequest` takes a `reservationId`, which ends the reservation, and `ErpConsignment` and `ErpExport` have `getReservation()`, the one that is open. Reserving is optional.
- Two error codes came with it, `already_reserved` and `reservation_ended`. A `switch` expression over `ErrorError.CodeEnum` without a `default` no longer compiles until it handles them.
- Jackson 2.23.1.
- Also regenerated from the API as it is now: a warehouse's receiving hours, time zone, delivery instructions, transit times, unloading mode and empty collection days, `empty_return` on the free time summary and `audience` on share links.
- New: `examples/erp-worker`, a reference ERP sync worker as a standalone Maven project (not part of the published jar). It polls for shipments that are ready or changed after an import, validates them against your ERP, reports every import error in one call, records the export with the figures version it imported, keeps dates up to date, and survives restarts and partial failures. It runs against an ERP sandbox with a demo ERP kept in a JSON file, so you can try every case with nothing installed, and `Erp` is the one interface to replace. CI installs the library and runs the example's tests against it.
- Docs: the README no longer suggests an idempotency key built from the shipment and the figures version for `recordErpExport`. Trackberry keeps the first answer to a key for 24 hours, errors included, so such a key keeps replaying `erp_not_ready` after the shipment is confirmed and replays an old success when the figures go from A to B and back to A. The call is safe to repeat without one, and the client gives every call its own key for its own retries. No change to the library's behavior.

## 0.2.0 (2026-12-06)

Pins API version `2026-10-01` (the spec of the trackberry commit in `openapi/SOURCE`).

- ERP sync helpers in the hand-written layer: `trackberry.erpSync()` keeps articles (`syncProduct`, `syncProducts`) and customers, suppliers or forwarders (`syncCompany`, `syncCompanies`) in Trackberry. Each looks the record up (products by ERP numbers, then SKU; companies by role and ERP code, then by code alone, which fails the item if it belongs to a company without that role), creates it if missing, patches only what differs and sends nothing when it already matches. Inputs are trimmed. Results are `SyncResult`s with a `SyncOutcome` (`CREATED`, `UPDATED`, `UNCHANGED`, `FAILED`) and carry the record when there was one; a lookup that matches more than one record fails with the new `AmbiguousLookupException`. A batch records failures about an item and carries on, and aborts on 401, 403, 429, 5xx, connection errors, unreadable answers, interrupts and a null item. No change to the generated code or the pinned API version.

## 0.1.0 (2026-12-05)

Pins API version `2026-10-01` (the spec of the trackberry commit in `openapi/SOURCE`).

- First version: the client generated from the OpenAPI document (openapi-generator 7.28.0, `java` generator, `native` library), and the `Trackberry` client on top of it: bearer token, pinned `Trackberry-Version`, retries honouring `Retry-After` with jittered backoff otherwise, an automatic `Idempotency-Key` on writes, typed `TrackberryException`s, `listAll` pagination, `Webhook.verify` and `isSandbox()`.
