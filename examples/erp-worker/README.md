# ERP sync worker

A small, complete example of the loop an ERP integration runs against Trackberry: import the shipments that are ready, tell Trackberry what you imported, report what you could not import, follow changes after the import, keep the dates up to date. It is meant to be read top to bottom and copied. It is not part of the published library.

It runs against an ERP sandbox with a demo ERP kept in a JSON file, so nothing needs to be installed. To use it for real, replace the demo ERP.

## What is in it

| Class | What it does |
| --- | --- |
| `ErpWorker` | The sync logic: the work poll, the dates poll, every error case. |
| `Erp` | The only part you replace: find, validate, create, update, update dates, mark recorded. |
| `DemoErp` | An `Erp` that keeps its records in a JSON file. |
| `WorkerState` | The cursors and the shipments already processed, in a JSON file of their own. |
| `Main` | Reads the token, refuses anything but a sandbox, runs once or forever. |

## Run it

You need Java 17 and Maven, and an API token with write access for an ERP sandbox organization (Settings, API & webhooks).

```sh
export TRACKBERRY_API_TOKEN=tb_...
mvn -q compile exec:java -Dexec.args="--once"
```

`--once` runs the work poll and the dates poll once and exits (non-zero if a pass was cut short by an error). Look at what it did in `demo-erp.json` and `worker-state.json`, both written in the directory you run it from. Without `--once` it polls every 5 minutes for shipments and every 30 minutes for dates, until you press Ctrl+C. `--state FILE` and `--erp FILE` move the two files.

It refuses to start unless the token belongs to a sandbox: the demo ERP would mark real shipments as imported.

It depends on `com.trackberry:trackberry-java` through the `trackberry.version` property of the pom, which names the latest release. To try the example against another version, for example one you installed with `mvn install` at the root of this repository, pass `-Dtrackberry.version=...`. To run the tests: `mvn test`. They are offline: a local fake server stands in for Trackberry.

## How it works

The work poll lists the shipments whose `erp_status` is `ready` or `changed_since_export`, all pages, changed since the last pass minus 5 minutes (the overlap makes sure a shipment saved just after the cursor is not lost). A shipment already processed at the same `updated_at` is skipped, never by id alone. For each shipment:

1. If the ERP already has a record that Trackberry was never told about (the last run stopped in between), only tell Trackberry, with the version that was stored.
2. Otherwise read the consignment, validate it, and report every error at once with `report_erp_import_failed` (nothing is created: a shipment is imported whole or not at all).
3. Create or update the record in one transaction, then call `record_erp_export` with the `figures_version` that was read and the ERP's reference.

The cursor moves forward only after a pass that finished with nothing to retry, and the state is saved after each shipment, so a crash loses little. The code comments say why for each case: a shipment that is not ready yet, one corrected while it was being imported, one Trackberry says was exported but the ERP has no record of (a person decides, it is never created again), one that was deleted.

`record_erp_export` is called without an `Idempotency-Key` of your own, on purpose. Trackberry keeps the first answer to a key for 24 hours, errors included, so a key built from the shipment and the figures version would keep replaying `erp_not_ready` after someone confirmed the shipment, and would replay an old success when the figures go from A to B and back to A. The call is already safe to repeat, and the client gives every call its own key for its own retries.

Errors: the client retries 429 (waiting for `Retry-After`), 502, 503, 504, timeouts and a key still in progress; it does not retry a 500. A 401 or 403 stops the worker with a non-zero exit. Any other error about one shipment is logged with its code, parameter and request id and retried at the next pass. A 429, a 5xx or a lost connection ends the pass without moving the cursor.

## Replace the demo ERP

Implement `Erp` for your ERP and pass it to `ErpWorker` in `Main`. Each of `create`, `update`, `updateDates` and `markRecorded` must be atomic. `create` and `update` store `recorded = false` together with the figures version: that flag is how the worker knows the last run stopped before Trackberry was told. `validate` returns every error, not the first: the ones you leave out are taken as fixed.

## Try each case in a sandbox

Run `--once` after each step and read what changed. A sandbox can simulate what happens in the outside world (the `simulate_shipment_event` operation, `POST /shipments/{id}/simulations`, at most 120 an hour):

```sh
curl -X POST https://trackberry.com/api/v1/shipments/shp_812/simulations \
  -H "Authorization: Bearer $TRACKBERRY_API_TOKEN" -H "Content-Type: application/json" \
  -d '{"type": "packing_list_correction"}'
```

- **First import.** The first run imports every shipment that is ready.
- **A change after the import.** Simulate `packing_list_correction` on an imported shipment: it becomes `changed_since_export`, the next run updates the lines and records the new version.
- **Dates.** Simulate `eta_change`, `etd_change` or `port_change` on an imported shipment: the next run updates its dates, without calling `record_erp_export`.
- **A line without an article.** If the sandbox has a shipment with a line without article numbers, the demo ERP reports `unknown_article` for it and creates nothing. Simulate `sub_article_mapping` for that line (`packing_line_id`, `product_id`), and the next run imports it.
- **Not ready.** A shipment that still needs review is not listed. If one turns out not to be ready by the time it is exported, the worker leaves the record pending and exports it when the shipment is listed again.

## Limits

- One process at a time per state file. Two workers on the same file would overwrite each other's cursor.
- What to do when goods have been received and the figures change is a rule to agree with your customer. The example overwrites; a real ERP should show the changed quantities to a person (see `Erp.update`).
- The demo ERP is not a database: it rewrites a whole file on every change.
