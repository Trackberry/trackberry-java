# Changelog

Releases are tagged `YYYY.MM.DD.N` and published to Maven Central as `YYYY.M.D.N`. Each entry names the API version the release pins (`Trackberry-Version`); a release that moves the pin starts with "Breaking".

## Unreleased

Pins API version `2026-10-01` (the spec of the trackberry commit in `openapi/SOURCE`).

- First version: the client generated from the OpenAPI document (openapi-generator 7.28.0, `java` generator, `native` library), and the `Trackberry` client on top of it: bearer token, pinned `Trackberry-Version`, retries honouring `Retry-After` with jittered backoff otherwise, an automatic `Idempotency-Key` on writes, typed `TrackberryException`s, `listAll` pagination, `Webhook.verify` and `isSandbox()`.
