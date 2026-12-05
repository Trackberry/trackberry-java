# Changelog

Releases follow [semantic versioning](https://semver.org): tag `v0.1.0` publishes `0.1.0` to Maven Central. Below 1.0, a minor version adds or changes generated code and a patch version only fixes; from 1.0, a major version is a breaking change or a new pinned API version. Each entry names the API version the release pins (`Trackberry-Version`); a release that moves the pin starts with "Breaking".

## 0.1.0 (unreleased)

Pins API version `2026-10-01` (the spec of the trackberry commit in `openapi/SOURCE`).

- First version: the client generated from the OpenAPI document (openapi-generator 7.28.0, `java` generator, `native` library), and the `Trackberry` client on top of it: bearer token, pinned `Trackberry-Version`, retries honouring `Retry-After` with jittered backoff otherwise, an automatic `Idempotency-Key` on writes, typed `TrackberryException`s, `listAll` pagination, `Webhook.verify` and `isSandbox()`.
