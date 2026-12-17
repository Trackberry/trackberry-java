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

`--once` runs the work poll and the dates poll once and exits 0, or 1 if a pass was cut short or a shipment needs another try (a reported validation error, or a shipment waiting for confirmation, is not a failure). Look at what it did in `demo-erp.json` and `erp-worker-state.json`, both written in the directory you run it from. Without `--once` it polls every 5 minutes for shipments and every 30 minutes for dates, until you press Ctrl+C. `--state FILE` and `--erp FILE` move the two files.

It refuses to start unless the token belongs to a sandbox: the demo ERP would mark real shipments as imported.

It depends on `com.trackberry:trackberry-java` through the `trackberry.version` property of the pom, which names the latest release. To try the example against another version, for example one you installed with `mvn install` at the root of this repository, pass `-Dtrackberry.version=...`. To run the tests: `mvn test`. They are offline: a local fake server stands in for Trackberry.

## How it works

The work poll lists the shipments whose `erp_status` is `ready` or `changed_since_export`, all pages, changed since the last pass minus 5 minutes (the overlap makes sure a shipment saved just after the cursor is not lost). A shipment already processed at the same `updated_at` is skipped, never by id alone. For each shipment:

1. If the ERP already has a record that Trackberry was never told about (the last run stopped in between), only tell Trackberry, with the version that was stored.
2. Otherwise read the consignment, validate it, and report every error at once with `report_erp_import_failed` (nothing is created: a shipment is imported whole or not at all).
3. Create or update the record in one transaction, then call `record_erp_export` with the `figures_version` that was read and the ERP's reference.

The cursor moves forward after every pass that finished (a shipment to retry is kept by id in the state, so it does not hold the cursor), and the state is saved after each shipment, so a crash loses little. The code comments say why for each case: a shipment that is not ready yet, one corrected while it was being imported, one Trackberry says was exported but the ERP has no record of (a person decides, it is never created again), one that was deleted.

`record_erp_export` is called without an `Idempotency-Key` of your own, on purpose. Trackberry keeps the first answer to a key for 24 hours, errors included, so a key built from the shipment and the figures version would keep replaying `erp_not_ready` after someone confirmed the shipment, and would replay an old success when the figures go from A to B and back to A. The call is already safe to repeat, and the client gives every call its own key for its own retries.

Errors: the client retries 429 (waiting for `Retry-After`), 502, 503, 504, timeouts and a key still in progress; it does not retry a 500. A 401 or 403 stops the worker with a non-zero exit. One bad shipment never blocks the rest: any error about it (a 4xx, a 5xx, a timeout, an exception from your `Erp`) is logged with the shipment id, its code and request id, and retried at the next pass. A pass ends early, with the cursor unchanged, when the list fails, on a 429, or when 3 shipments in a row fail with a 5xx, a timeout or a network failure. Shipments we owe an answer for are kept in the state and looked at every pass.

## Replace the demo ERP

Implement `Erp` for your ERP and pass it to `ErpWorker` in `Main`. Each of `create`, `update`, `updateDates` and `markRecorded` must be atomic. `create` and `update` store `recorded = false` together with the figures version: that flag is how the worker knows the last run stopped before Trackberry was told. `validate` returns every error, not the first: the ones you leave out are taken as fixed.

## Try each case in a sandbox

An ERP sandbox starts with a sample shipment for each case; their references start with `SBX-`. Run `--once` and read `demo-erp.json`, `erp-worker-state.json` and the log. The list is newest first, so the worker meets the samples newest first. What the first run does with each (this follows how the sandbox is seeded; check it against yours):

| Sample | State in Trackberry | What the worker does |
| --- | --- | --- |
| `SBX-READY` | ready, with a supplier ERP code | Imported: record created, export recorded. |
| `SBX-USD` | ready, with a supplier ERP code | Imported. |
| `SBX-GROUPED`, `SBX-MIXED` | ready, no supplier | Reported at once as `unknown_supplier` (nothing is created), so they turn into `erp_failed` and drop out of the list. |
| `SBX-NOT-READY` | needs review (a line has no article numbers) | Never listed. Simulate `sub_article_mapping` on it: under automatic sign-off it becomes ready (under explicit sign-off it waits for an admin's confirmation), and, having no supplier, is then reported as `unknown_supplier`. |
| `SBX-FAILED` | `erp_failed` | Not listed. |
| `SBX-EXPORTED` | exported, ERP reference set | Not listed in the work poll. The dates poll has no record of it and skips it. |
| `SBX-CHANGED`, `SBX-CORRECTED-PL` | changed after export | The ERP has no record: the worker logs a warning and creates nothing, because creating it could duplicate a shipment a person already has. |

A line with no article may keep a shipment in `needs_review`, where it is never listed: so the worker cannot be shown `unknown_article` by a sample. To start over, have the customer's admin choose **Reset the sample data** (the shipments come back with new ids) AND delete both `erp-worker-state.json` and `demo-erp.json`.

Then, with `SBX-READY` imported:

- **A change after the import.** Simulate `packing_list_correction` on `SBX-READY` (`POST /shipments/{id}/simulations`, at most 120 an hour): it becomes `changed_since_export`. A corrected packing list gives every line a new `packing_line_id`, so the next run removes the old lines and adds the new ones, then records the new version. Under explicit sign-off the export answers `erp_not_ready` until an admin confirms the figures: the record stays pending, and the worker tries it again each pass.
- **Dates.** Simulate `eta_change`, `etd_change` or `port_change` on `SBX-READY`: the next run updates the dates, without calling `record_erp_export`.

```sh
curl -X POST https://trackberry.com/api/v1/shipments/shp_812/simulations \
  -H "Authorization: Bearer $TRACKBERRY_API_TOKEN" -H "Content-Type: application/json" \
  -d '{"type": "packing_list_correction"}'
```

## The state file

`erp-worker-state.json` holds the two cursors, the shipments already processed, and `waiting`: the ids we owe Trackberry an answer for, looked at every pass (the server does not always move `updated_at` when an admin confirms figures, so listing alone would not show them). Deleting it is safe for imports while the ERP keeps its records: they carry the shipment id, so the next run finds them and only tells Trackberry what is missing. Date changes since the last dates poll are missed, though, until the shipment changes again. Deleting `demo-erp.json` is not safe for shipments already exported: the worker would no longer know the ERP has them. An unreadable file of either kind stops the program with a message naming it.

## Limits

- One process at a time per state file. Two workers on the same file would overwrite each other's cursor.
- Keep the machine's clock synchronized: a clock more than 5 minutes fast can miss a change.
- While a shipment waits for sign-off its dates are not refreshed; they catch up once it is exported.
- A shipment deleted or archived after the import is not noticed by the polls. One archived while it is in `waiting` is logged and dropped, never imported, and its ERP record is left for a person.
- Under explicit sign-off, the ERP gets a correction before the admin confirms it. Agree with the customer whether `Erp.update` should wait.
- What to do when goods have been received and the figures change is a rule to agree with your customer. The example overwrites; a real ERP should show the changed quantities to a person (see `Erp.update`).
- The demo ERP is not a database: it rewrites a whole file on every change.
- Stopping: Ctrl+C or SIGTERM lets the pass in progress finish (up to 30 seconds), then the process exits with the JVM's usual code for a signal (143 for SIGTERM). A refused token (401, 403) ends it with exit code 1.
