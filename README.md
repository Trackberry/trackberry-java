# Trackberry Java SDK

The official Java client for the [Trackberry API](https://trackberry.com/learn/docs/guides/api): shipments, documents, ERP exports, webhooks and the rest of the REST API, with retries, idempotency keys, typed errors, pagination and webhook verification built in.

Java 17 or later. The client is generated from the API's OpenAPI document; a thin hand-written layer (`com.trackberry`) adds the parts a generator cannot.

## Install

Maven:

```xml
<dependency>
  <groupId>com.trackberry</groupId>
  <artifactId>trackberry-java</artifactId>
  <version>0.3.0</version>
</dependency>
```

Gradle:

```kotlin
implementation("com.trackberry:trackberry-java:0.3.0")
```

Releases follow [semantic versioning](https://semver.org). Below 1.0, a minor version (0.2.0) adds or changes generated code and may need changes on your side; a patch version (0.1.1) only fixes. From 1.0, a major version is a breaking change or a new pinned `Trackberry-Version`, a minor version adds operations or fields, and a patch version fixes. See [CHANGELOG.md](CHANGELOG.md) for the API version each release pins.

## Quick start

Create an API token in Trackberry under Settings, API & webhooks. A "Read and write" token is needed for anything that is not a read.

```java
import com.trackberry.Trackberry;
import com.trackberry.client.api.ShipmentActionsApi;
import com.trackberry.client.api.ShipmentsApi;
import com.trackberry.client.model.*;
import java.util.List;

Trackberry trackberry = Trackberry.builder()
    .token(System.getenv("TRACKBERRY_API_TOKEN"))   // or Trackberry.fromEnvironment()
    .build();
```

Build one client and share it: it is thread-safe.

### List the shipments ready for your ERP

`listAll` walks every page for you, passing the last id as `starting_after` while `has_more` is true:

```java
ShipmentsApi.APIListShipmentsRequest.Builder request = ShipmentsApi.APIListShipmentsRequest.newBuilder()
    .erpStatus(List.of("ready", "changed_since_export"))
    .updatedAfter("2026-12-01T00:00:00Z");

for (Shipment shipment : trackberry.listAll(
    cursor -> trackberry.shipments().listShipments(request.startingAfter(cursor).build()),
    ShipmentList::getData,
    ShipmentList::getHasMore)) {
  System.out.println(shipment.getId() + " " + shipment.getErpStatus());
}
```

The same pattern works for every list that takes `starting_after` (`listCompanies`, `listAlerts`, `listProducts`, ...). `Pages.streamAll` gives a `Stream` instead.

### Read a consignment

Each row of a consignment is a pallet line (`ErpConsignmentLine`) or, in the grouped view, a group of identical lines (`ErpConsignmentGroup`):

```java
ErpConsignment consignment = trackberry.shipments().getErpConsignment(
    ShipmentsApi.APIGetErpConsignmentRequest.newBuilder().shipmentId("shp_812").build());

for (ErpConsignmentLinesInner row : consignment.getLines()) {
  if (row.getActualInstance() instanceof ErpConsignmentLine line) {
    System.out.println(line.getContainerNumber() + " " + line.getArticleCode());
  } else if (row.getActualInstance() instanceof ErpConsignmentGroup group) {
    System.out.println(group.getArticleCode() + " x " + group.getPalletCount());
  }
}
```

### Record an export

Send back the `figures_version` you imported, so Trackberry can tell you when the figures change afterwards:

```java
ErpExport export = trackberry.shipmentActions().recordErpExport(
    ShipmentActionsApi.APIRecordErpExportRequest.newBuilder()
        .shipmentId("shp_812")
        .recordErpExportRequest(new RecordErpExportRequest()
            .figuresVersion(consignment.getFiguresVersion())
            .erpReference("PO-2026-0412"))
        .build());
```

### Reserve a shipment first

If the import runs in more than one place, reserve the shipment before you read its consignment. Only the caller that gets an answer enters it. The others get an `InvalidRequestException`: `already_reserved` while somebody has it, `already_exported` once the import is recorded. Do not enter the shipment on any error.

```java
ErpReservation reservation = trackberry.shipmentActions().reserveShipmentForErp(
    ShipmentActionsApi.APIReserveShipmentForErpRequest.newBuilder()
        .shipmentId("shp_812")
        .reserveShipmentForErpRequest(new ReserveShipmentForErpRequest().holder("OFFICE-PC-2"))
        .idempotencyKey(attemptKey)  // a new UUID for this attempt, stored before the call
        .build());
```

Then:

1. Read the consignment. `getReservation()` must have your reservation's id, and its review status and exported date say whether to create a record in the ERP or update one.
2. Read it again just before saving. Do not save when the reservation is not yours any more (a person can release it in Trackberry), when somebody else recorded an export, or when the figures version changed.
3. Save in the ERP and record the export with `.reservationId(reservation.getId())`, which ends the reservation. If the export's answer still has a reservation, somebody else is entering the shipment too.

When the ERP does not have the shipment after all, call `releaseErpReservation`. When you do not know whether the ERP saved it, keep the reservation until somebody has looked: it does not run out.

Make a new idempotency key for each attempt, store it before the call, and send it again only to repeat a call whose answer was lost, for example after a crash. Without it, the next run is refused with `already_reserved` by its own reservation. Never build the key from the shipment: two computers with the same key would both get an answer. When a repeat is refused with `reservation_ended`, look in the ERP before you reserve again with a new key.

### Examples and other sections

A complete sync loop (polling, validation errors, changes after import, dates, restarts) is in [examples/erp-worker](examples/erp-worker): a standalone Maven project you can run against an ERP sandbox and copy. It does not reserve shipments: run one copy of it, or add the reservation.

Every API section has an accessor named after it: `shipments()`, `shipmentActions()`, `documents()`, `companies()`, `alertsAndChecks()`, `webhooks()`, and so on. Method names are the operation ids of the [API reference](https://trackberry.com/learn/docs/guides/api) in camelCase (`list_shipments` is `listShipments`). Each method has a request-object form (shown above), a form with positional arguments, and a `...WithHttpInfo` variant that also returns the status and headers.

## Errors

Every answer outside 2xx throws a `TrackberryException` (unchecked), typed by the error's `type`:

| Exception | When |
| --- | --- |
| `AuthenticationException` | 401: missing, malformed or revoked token |
| `PermissionException` | 403: for example a read-only token on a write |
| `NotFoundException` | 404 |
| `InvalidRequestException` | 400, 409, 422: a bad parameter or a state that forbids the request |
| `RateLimitException` | 429, still so after the retries |
| `ApiConnectionException` | no answer at all after the retries |

```java
try {
  trackberry.shipments().getShipment(ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_999").build());
} catch (NotFoundException e) {
  System.out.println(e.getCode());       // "resource_missing": branch on this
  System.out.println(e.getMessage());    // for people
  System.out.println(e.getParam());      // the parameter at fault, or null
  System.out.println(e.getRequestId());  // X-Request-Id: quote it to support
} catch (TrackberryException e) {
  System.out.println(e.getStatusCode() + " " + e.getCode());
}
```

`getCode()` is a string, so a code added to the API after your release still reads. The generated methods also declare the checked `ApiException`, which is thrown only when an answer cannot be read.

## Retries and idempotency

The client retries on 429, 502, 503, 504, on connection failures, and on a 409 `idempotency_key_in_progress` (the first request with that key is still running). It waits for `Retry-After` when the answer has one, and otherwise backs off exponentially with full jitter (up to 0.5 s, 1 s, 2 s, capped at 30 s). Three retries by default:

```java
Trackberry trackberry = Trackberry.builder()
    .token("tb_...")
    .maxRetries(5)                           // 0 turns retries off
    .maxRetryAfter(Duration.ofSeconds(120))  // a longer Retry-After is thrown, not waited for
    .build();
```

A read is always retried. A write is retried only when it carries an `Idempotency-Key`, so it can never happen twice. The client gives every write a random UUID key and keeps it across that write's retries. To make a write safe to repeat across restarts of your program, give it one key per operation. Create the key once, when the operation is created, store it with the job, and send the same one on every retry of that operation:

```java
// Created once and stored with the job (a row in your queue, say). Never made up again on a retry.
String key = job.idempotencyKey();  // for example a UUID saved when the job was created

trackberry.shipmentNotes().appendShipmentNote(
    ShipmentNotesApi.APIAppendShipmentNoteRequest.newBuilder()
        .shipmentId("shp_812")
        .appendShipmentNoteRequest(new AppendShipmentNoteRequest().text("Received at the dock"))
        .idempotencyKey(key)
        .build());
```

Do not build the key from what the write is about (a shipment id and a figures version, say): a repeat of a key gets the first answer again for 24 hours, errors included, so such a key would keep replaying an old answer after the situation changed. That is why `recordErpExport` needs no key of your own: it is safe to repeat as it is, and the client gives every call its own key for its own retries.

A repeat of a key within 24 hours gets the first answer again. `Idempotency.isReplayed(response)` and `Idempotency.originalRequestId(response)` read that from a `...WithHttpInfo` response. The same key with a different request is an `InvalidRequestException` with code `idempotency_key_reused`; a first answer too large to keep is `idempotency_response_too_large`, with the object in `getLocation()`.

`track_shipment`, `upload_document` and `simulate_shipment_event` handle their key themselves (shared by your organization's tokens), so they get no automatic key and are retried only when you pass one.

## API version

The client sends `Trackberry-Version: 2026-10-01` (`Trackberry.API_VERSION`), the version this release was generated from, so answers keep the shape these classes expect even after your organization's pinned version moves. To use another version:

```java
Trackberry.builder().token("tb_...").apiVersion("2026-10-01").build();   // per client
Trackberry.builder().token("tb_...").apiVersion(null).build();           // the organization's pin
```

The generated methods' `trackberryVersion` argument overrides it for one call.

## Webhooks

`Webhook.verify` checks a delivery's signature (the [Standard Webhooks](https://www.standardwebhooks.com) scheme) and timestamp, and returns the event. Pass the body exactly as received:

```java
import com.trackberry.webhooks.Webhook;
import com.trackberry.webhooks.WebhookEvent;
import com.trackberry.webhooks.WebhookVerificationException;

try {
  WebhookEvent event = Webhook.verify(rawBody, headers, System.getenv("TRACKBERRY_WEBHOOK_SECRET"));
  if (event.getType().equals("shipment.erp_ready")) {
    ShipmentErpReadyRequest ready = event.as(ShipmentErpReadyRequest.class);
    System.out.println(ready.getData().getObject().getId());
  }
} catch (WebhookVerificationException e) {
  // answer 400 and ignore the request
}
```

`rawBody` is the body as a `String` or, safest, as the `byte[]` you received. `headers` is a `Map<String, String>` of the request's headers (names are matched ignoring case). Deliveries older or newer than 5 minutes are refused; pass a `Duration` as a fourth argument to change that. `event.typed()` returns the generated model of the event's type, or empty for a type added to the API after your release (read it with `event.getJson()`). Use `event.getId()` to drop duplicates: retries keep the same id.

## Keeping articles and customers in sync

`trackberry.erpSync()` keeps your ERP's articles and customers in Trackberry. Each call looks the record up, creates it if it is missing, patches only the fields that differ, and sends nothing when it already matches, so you can run it on every export. Requests go through the same client as everything else: retries, an `Idempotency-Key` on writes, typed errors.

```java
import com.trackberry.ErpCompany;
import com.trackberry.ErpProduct;
import com.trackberry.SyncResult;

List<SyncResult<ErpProduct, Product>> products = trackberry.erpSync().syncProducts(List.of(
    ErpProduct.builder()
        .sku("PEAR-11049-21")
        .description("Pears, class I")
        .erpArticleNumber("11049")
        .erpSubArticleNumber("21")
        .produce("pear")
        .originCountry("PE")
        .build(),
    ErpProduct.builder().sku("PEAR-OLD").discontinued(true).build()));

for (SyncResult<ErpProduct, Product> result : products) {
  if (result.isFailed()) {
    System.out.println(result.getItem() + " failed: " + result.getError().getMessage());
  } else {
    System.out.println(result.getItem() + " " + result.getOutcome());   // CREATED, UPDATED or UNCHANGED
  }
}

SyncResult<ErpCompany, Company> customer = trackberry.erpSync().syncCompany(
    ErpCompany.builder()
        .erpCode("C-1001")
        .name("Acme Produce")
        .country("ES")
        .alias("Acme Produce S.L.")
        .build());
Company company = customer.throwIfFailed().getEntity();
```

`syncProduct` and `syncCompany` do one item and return a `SyncResult` (the outcome, the product or company as Trackberry has it now, the error when it failed, and the item you passed). A failed result still carries the record when one had been found or written before the failure. `throwIfFailed()` turns a failure into an exception.

`syncProducts` and `syncCompanies` take a list, run it one item after the other and return one result per item in the same order. A failure about the item itself (a 400, 404, 409, 422 or other 4xx answer except 401, 403 and 429, a `SyncValidationException`, an `AmbiguousLookupException`) is recorded in that item's result and the batch carries on. A failure that would hit every item aborts the batch by throwing: 401 and 403, a 429 or a 5xx left after the client's retries, a connection failure or timeout left after the retries, an answer that cannot be read, a thread interrupt (`CancellationException`) and a programming error such as a null item. The helpers are idempotent, so running the batch again is safe.

Every input string is trimmed and its runs of whitespace collapsed to one space (the server does the same to names, SKUs, descriptions and units), and a whitespace-only value counts as absent (blank aliases are dropped). A thread interrupt (`CancellationException`) and a null item throw from the single-item calls too.

Products:

- A product is found by both ERP numbers (`erpArticleNumber` and `erpSubArticleNumber`); if that finds nothing and the item has a `sku`, by `sku`. Without ERP numbers it is found by `sku`. An item needs one or the other; one ERP number without the other is invalid and fails without a request. Discontinued products are found too.
- A missing product is created, which needs a `sku`. A discontinued item that does not exist creates nothing (`UNCHANGED`, no product).
- With ERP numbers, `produce`, `variety`, `calibre`, `packFormat`, `originCountry` and `organic` are the ERP's word: null means "any value" and clears what Trackberry holds. Without them, null leaves the stored value alone. A product found by `sku` that gets ERP numbers (it had none, or other ones) receives all five attributes and `organic` in the same request, as the API requires.
- `discontinued(true)` flags the product discontinued; a later run without it reinstates it.
- The SKU is looked up before the create, so `product_exists` means a product with that SKU appeared between the lookup and the create: it is looked up by `sku` once more and synced as an existing one.

Companies:

- A company is found by role and ERP code; the role is `CompanyRole.CUSTOMER` unless you set another (`CompanyRole.SUPPLIER` works the same way). ERP codes are unique in the organization and match any of a company's codes, not only the default one.
- If nothing has the role, the code is looked up once more without it. A company found that way (a supplier, a company with no roles, your own company) is never created over or changed: the item fails with a `SyncValidationException` naming its id.
- A missing company is created with that role and code. An existing one has its name and country patched when they differ. The ERP code and the roles are never sent (the server matches the code ignoring case, and a PATCH of `roles` replaces the whole list).
- Aliases are other spellings of the name. Missing ones are added and none are ever removed, so a spelling someone added by hand survives. They are compared ignoring case, spaces and punctuation, for any letters. The item counts as `UPDATED` only when the company's aliases really grew: the server folds legal-form spellings ("S.L." and "Sociedad Limitada") and answers without adding one.
- If the create fails with `company_exists`, the name or one of its spellings already belongs to a company, typically one Trackberry knows from documents but without this ERP code. The error's message names it. The company is looked up by code once more; if that finds one without the role, the item fails with the same `SyncValidationException` as above. Set its ERP code once (in Trackberry, or with `update_company`) and later runs find it.

Send the forms Trackberry stores, or every run reports an update: `produce` as the lower-case English name, countries as ISO alpha-2 codes (`PE`, not `Peru`; `UK` is stored as `GB`), and `packFormat` as written in Trackberry (the server compares it by weight, so "6000 g" equals "6 kg").

A lookup that matches more than one product or company writes nothing and fails with an `AmbiguousLookupException` (code `ambiguous_lookup`) naming the ids in `getMatchingIds()`: a discontinued product can share its ERP numbers with an active one. Resolve it in Trackberry and run again. A failure before anything was sent, such as a company without an ERP code, is a `SyncValidationException` (code `invalid_sync_item`).

## Sandbox

An ERP sandbox organization holds seeded test data and never reaches outside Trackberry. `trackberry.isSandbox()` says whether the token belongs to one (it asks the API once, then remembers). Webhook events from a sandbox have `livemode: false` (`event.isSandbox()`), and their deliveries carry the header `Trackberry-Sandbox: true`.

## Configuration

```java
Trackberry.builder()
    .token("tb_...")
    .baseUrl("https://trackberry.com/api/v1")
    .connectTimeout(Duration.ofSeconds(10))
    .readTimeout(Duration.ofSeconds(80))
    .httpClient(HttpClient.newBuilder().proxy(ProxySelector.of(proxy)).build())  // a proxy or custom TLS
    .build();
```

Requests carry `User-Agent: trackberry-java/<version>`. The token is never logged or included in `toString()`.

## Development

The code under `src/main/java/com/trackberry/client` is generated: never edit it by hand. To regenerate it from `openapi/openapi.json` with the openapi-generator version pinned in `generator/pom.xml` and the options in `generator/java.yaml`:

```bash
bin/regenerate
```

Build and test with Maven (`mvn verify`). The smoke test runs against a [Prism](https://github.com/stoplightio/prism) mock of the spec when `TRACKBERRY_PRISM_URL` is set:

```bash
npm ci --prefix ci/prism
ci/prism/node_modules/.bin/prism mock --port 4010 openapi/openapi.json &
TRACKBERRY_PRISM_URL=http://127.0.0.1:4010 mvn verify
```

## Releasing

Publishing a GitHub release whose tag is `vMAJOR.MINOR.PATCH` (`v0.1.0`, or `v0.2.0-rc.1` for a pre-release) runs `.github/workflows/release.yml`, which publishes the tag without its `v` to Maven Central. It refuses a tag that is not semver or whose commit is not on `main`. The `maven-central` environment holds the publishing secrets and allows `main` and tags matching `v*`. The workflow file that runs is the one in the tagged commit, so the main check guards against mistakes, not against someone with push access: restrict who can create `v*` tags with a tag ruleset (admins only) and/or require reviewers on the environment. Before tagging, give the version's CHANGELOG section its release date.

```sh
gh release create v0.1.0 --repo Trackberry/trackberry-java --target main --title v0.1.0 --notes-file <notes>
```

## License

[MIT](LICENSE)
