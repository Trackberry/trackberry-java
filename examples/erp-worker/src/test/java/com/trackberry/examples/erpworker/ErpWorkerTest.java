package com.trackberry.examples.erpworker;

import static com.trackberry.examples.erpworker.FakeTrackberry.error;
import static com.trackberry.examples.erpworker.FakeTrackberry.json;
import static com.trackberry.examples.erpworker.Fixtures.consignment;
import static com.trackberry.examples.erpworker.Fixtures.export;
import static com.trackberry.examples.erpworker.Fixtures.line;
import static com.trackberry.examples.erpworker.Fixtures.list;
import static com.trackberry.examples.erpworker.Fixtures.shipment;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.trackberry.AuthenticationException;
import com.trackberry.Trackberry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ErpWorkerTest {
  static final Instant T0 = Instant.parse("2026-12-10T10:00:00Z");

  /** A clock the test moves by hand. */
  static final class TestClock extends Clock {
    Instant now = T0;

    @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(java.time.ZoneId zone) { return this; }
    @Override public Instant instant() { return now; }
  }

  @TempDir Path dir;
  FakeTrackberry server;
  TestClock clock;
  Path erpFile;
  Path stateFile;
  DemoErp erp;
  WorkerState state;
  ErpWorker worker;
  Trackberry client;

  @BeforeEach
  void start() throws Exception {
    server = new FakeTrackberry();
    clock = new TestClock();
    erpFile = dir.resolve("erp.json");
    stateFile = dir.resolve("state.json");
    erp = new DemoErp(erpFile);
    state = WorkerState.load(stateFile);
    // Retries off: the tests do not wait. (500 is never retried anyway; 503 would be.)
    client = Trackberry.builder().token("tb_test_token").baseUrl(server.baseUrl()).maxRetries(0).build();
    worker = new ErpWorker(client, erp, state, clock);
  }

  @AfterEach
  void stop() {
    server.close();
  }

  // ---------------------------------------------------------------- helpers

  static final String LIST = "/shipments";

  static String consignmentPath(String id) { return "/shipments/" + id + "/erp_consignment"; }
  static String exportPath(String id) { return "/shipments/" + id + "/erp_export"; }
  static String reportPath(String id) { return "/shipments/" + id + "/erp_import_failed"; }

  JsonNode body(FakeTrackberry.Recorded request) throws Exception {
    return Json.MAPPER.readTree(request.body());
  }

  /** Puts a record in the demo ERP, as an earlier run would have left it. */
  void seed(ErpRecord record) throws Exception {
    Files.writeString(erpFile, Json.MAPPER.writeValueAsString(
        Map.of("counter", 1, "records", Map.of(record.shipmentId(), record))));
  }

  static ErpRecord record(String id, String figuresVersion, boolean recorded, ErpLine... lines) {
    return new ErpRecord(id, "DEMO-0001", figuresVersion, recorded, List.of(lines),
        new ShipmentDates(LocalDate.parse("2026-12-20"), LocalDate.parse("2026-11-30"), "PEPAI", "NLRTM"));
  }

  ErpRecord stored(String id) {
    return erp.find(id).orElseThrow();
  }

  // ---------------------------------------------------------------- 1. a ready shipment

  @Test
  void aReadyShipmentIsCreatedAndExportedWithTheVersionRead() throws Exception {
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:58:00Z"))))
        .on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "ready", "fv_1", line("pln_1", "A1", "01", 10))))
        .on("POST", exportPath("shp_1"), json(200, export("shp_1", "exported")));

    assertTrue(worker.workPoll());

    ErpRecord record = stored("shp_1");
    assertEquals("DEMO-0001", record.erpReference());
    assertEquals("fv_1", record.figuresVersion());
    assertTrue(record.recorded());
    assertEquals(1, record.lines().size());

    JsonNode sent = body(server.to("POST", exportPath("shp_1")).get(0));
    assertEquals("fv_1", sent.get("figures_version").asText());
    assertEquals("DEMO-0001", sent.get("erp_reference").asText());
    // The view we parse is named, not left to a default.
    assertTrue(server.to("GET", consignmentPath("shp_1")).get(0).query().contains("grouping=pallet_lines"));
    assertEquals(T0, state.workCursor());
  }

  // ---------------------------------------------------------------- 2. crash between create and export

  @Test
  void aRecordNotYetRecordedOnlyExportsTheStoredVersion() throws Exception {
    seed(record("shp_1", "fv_stored", false, new ErpLine("pln_1", "MSCU1", "1", "A1", "01", 10)));
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:58:00Z"))))
        .on("POST", exportPath("shp_1"), json(200, export("shp_1", "exported")));

    assertTrue(worker.workPoll());

    assertEquals("fv_stored", body(server.to("POST", exportPath("shp_1")).get(0)).get("figures_version").asText());
    assertEquals(0, server.to("GET", consignmentPath("shp_1")).size());
    assertEquals(1, server.to("POST", exportPath("shp_1")).size());
    assertTrue(stored("shp_1").recorded());
    assertEquals("DEMO-0001", stored("shp_1").erpReference()); // no second record
    assertEquals(1, Json.MAPPER.readTree(erpFile.toFile()).get("counter").asInt());
  }

  // ---------------------------------------------------------------- 3. the pending export is stale

  @Test
  void aPendingExportThatIsChangedSinceExportReadsAgainUpdatesAndExportsTheNewVersion() throws Exception {
    assertPendingExportFallsBackTo(json(200, export("shp_1", "changed_since_export")));
  }

  @Test
  void aPendingExportWithAnUnknownVersionReadsAgainUpdatesAndExportsTheNewVersion() throws Exception {
    assertPendingExportFallsBackTo(error(400, "invalid_request_error", "unknown_figures_version"));
  }

  private void assertPendingExportFallsBackTo(FakeTrackberry.Answer firstExport) throws Exception {
    seed(record("shp_1", "fv_old", false, new ErpLine("pln_1", "MSCU1", "1", "A1", "01", 10)));
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "changed_since_export", "2026-12-10T09:58:00Z"))))
        .on("GET", consignmentPath("shp_1"),
            json(200, consignment("shp_1", "changed_since_export", "fv_new", line("pln_1", "A1", "01", 12))))
        .on("POST", exportPath("shp_1"), firstExport, json(200, export("shp_1", "exported")));

    assertTrue(worker.workPoll());

    List<FakeTrackberry.Recorded> exports = server.to("POST", exportPath("shp_1"));
    assertEquals(2, exports.size());
    assertEquals("fv_old", body(exports.get(0)).get("figures_version").asText());
    assertEquals("fv_new", body(exports.get(1)).get("figures_version").asText());
    assertEquals(12, stored("shp_1").lines().get(0).boxCount());
    assertEquals("DEMO-0001", stored("shp_1").erpReference());
    assertTrue(stored("shp_1").recorded());
  }

  // ---------------------------------------------------------------- 4. changed after export

  @Test
  void aChangedShipmentUpdatesRemovesAndAddsLinesByPackingLineId() throws Exception {
    seed(record("shp_1", "fv_1", true,
        new ErpLine("pln_1", "MSCU1", "1", "A1", "01", 10),
        new ErpLine("pln_2", "MSCU1", "1", "A2", "01", 5)));
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "changed_since_export", "2026-12-10T09:58:00Z"))))
        .on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "changed_since_export", "fv_2",
            line("pln_1", "A1", "01", 8), line("pln_3", "A3", "02", 7))))
        .on("POST", exportPath("shp_1"), json(200, export("shp_1", "exported")));

    assertTrue(worker.workPoll());

    List<ErpLine> lines = stored("shp_1").lines();
    assertEquals(List.of("pln_1", "pln_3"), lines.stream().map(ErpLine::packingLineId).toList());
    assertEquals(8, lines.get(0).boxCount()); // updated
    assertEquals("A3", lines.get(1).articleCode()); // added; pln_2 removed
    assertEquals("fv_2", body(server.to("POST", exportPath("shp_1")).get(0)).get("figures_version").asText());
    assertTrue(stored("shp_1").recorded());
  }

  // ---------------------------------------------------------------- 5. changed, but no record

  @Test
  void aChangedShipmentTheErpHasNeverSeenCreatesAndExportsNothing() {
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "changed_since_export", "2026-12-10T09:58:00Z"))))
        .on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "changed_since_export", "fv_2", line("pln_1", "A1", "01", 8))));

    assertTrue(worker.workPoll());

    assertTrue(erp.find("shp_1").isEmpty());
    assertFalse(Files.exists(erpFile));
    assertEquals(0, server.to("POST", exportPath("shp_1")).size());
    assertEquals(0, server.to("POST", reportPath("shp_1")).size());
  }

  // ---------------------------------------------------------------- 6. validation errors

  @Test
  void validationErrorsAreReportedTogetherAndNothingIsCreated() throws Exception {
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:58:00Z", "null"))))
        .on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "ready", "fv_1",
            line("pln_1", "A1", "01", 10), line("pln_2", null, "01", 5), line("pln_3", null, null, 6))))
        .on("POST", reportPath("shp_1"), json(201, "{\"object\":\"erp_import_report\",\"id\":\"eir_1\"}"));

    assertTrue(worker.workPoll());

    assertEquals(1, server.to("POST", reportPath("shp_1")).size());
    JsonNode errors = body(server.to("POST", reportPath("shp_1")).get(0)).get("errors");
    assertEquals(3, errors.size());
    assertEquals("unknown_supplier", errors.get(0).get("code").asText());
    assertFalse(errors.get(0).has("packing_line_id"));

    JsonNode half = errors.get(1); // article missing, sub-article present: each code exactly as read
    assertEquals("unknown_article", half.get("code").asText());
    assertEquals("pln_2", half.get("packing_line_id").asText());
    assertTrue(half.has("article_code") && half.get("article_code").isNull());
    assertEquals("01", half.get("sub_article_code").asText());

    JsonNode none = errors.get(2); // neither: both are explicit nulls, not missing keys
    assertTrue(none.has("article_code") && none.get("article_code").isNull());
    assertTrue(none.has("sub_article_code") && none.get("sub_article_code").isNull());

    assertTrue(erp.find("shp_1").isEmpty());
    assertEquals(0, server.to("POST", exportPath("shp_1")).size());
    assertEquals("2026-12-10T09:58:00Z", state.seen("shp_1")); // done: not reported again until it changes
  }

  // ---------------------------------------------------------------- 7. overlap and the cursor

  @Test
  void theSameUpdatedAtIsSkippedAndANewOneIsProcessed() {
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:58:00Z"))))
        .on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "ready", "fv_1", line("pln_1", "A1", "01", 10))))
        .on("POST", exportPath("shp_1"), json(200, export("shp_1", "exported")));

    assertTrue(worker.workPoll());
    assertFalse(String.valueOf(server.to("GET", LIST).get(0).query()).contains("updated_after")); // none on the first run
    assertEquals(T0, state.workCursor());

    // Three minutes later the overlap lists it again with the same updated_at: skipped.
    clock.now = T0.plusSeconds(180);
    assertTrue(worker.workPoll());
    String query = server.to("GET", LIST).get(1).query();
    assertTrue(query.contains("updated_after=2026-12-10T09:55:00Z"), query); // cursor minus five minutes
    assertEquals(1, server.to("GET", consignmentPath("shp_1")).size());
    assertEquals(1, server.to("POST", exportPath("shp_1")).size());

    // Changed again: a new updated_at is a new version.
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T10:02:00Z"))));
    clock.now = T0.plusSeconds(360);
    assertTrue(worker.workPoll());
    assertEquals(2, server.to("GET", consignmentPath("shp_1")).size());
    assertEquals(2, server.to("POST", exportPath("shp_1")).size());
  }

  @Test
  void theListAsksForReadyAndChangedShipmentsAHundredAtATime() {
    server.on("GET", LIST, json(200, list(false)));

    assertTrue(worker.workPoll());

    String query = server.to("GET", LIST).get(0).query();
    assertTrue(query.contains("erp_status=ready,changed_since_export"), query);
    assertTrue(query.contains("limit=100"), query);
    assertFalse(query.contains("updated_after"), query);
  }

  // ---------------------------------------------------------------- 8. pages

  @Test
  void bothPagesAreProcessed() {
    server.on("GET", LIST,
            json(200, list(true, shipment("shp_2", "ready", "2026-12-10T09:58:00Z"))),
            json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:57:00Z"))));
    for (String id : List.of("shp_1", "shp_2")) {
      server.on("GET", consignmentPath(id), json(200, consignment(id, "ready", "fv_" + id, line("pln_1", "A1", "01", 10))))
          .on("POST", exportPath(id), json(200, export(id, "exported")));
    }

    assertTrue(worker.workPoll());

    assertEquals(2, server.to("GET", LIST).size());
    assertTrue(server.to("GET", LIST).get(1).query().contains("starting_after=shp_2"));
    assertTrue(stored("shp_1").recorded());
    assertTrue(stored("shp_2").recorded());
  }

  // ---------------------------------------------------------------- 9. a server error mid-pass

  @Test
  void aServerErrorEndsThePassKeepsTheCursorAndDoesNotRepeatFinishedShipments() {
    state.advanceWorkCursor(Instant.parse("2026-12-10T09:00:00Z"));
    server.on("GET", LIST, json(200, list(false,
            shipment("shp_2", "ready", "2026-12-10T09:58:00Z"), shipment("shp_1", "ready", "2026-12-10T09:57:00Z"))))
        .on("GET", consignmentPath("shp_2"), json(200, consignment("shp_2", "ready", "fv_2", line("pln_1", "A1", "01", 10))))
        .on("POST", exportPath("shp_2"), json(200, export("shp_2", "exported")))
        .on("GET", consignmentPath("shp_1"), error(503, "api_error", "unavailable"));

    assertFalse(worker.workPoll());
    assertEquals(Instant.parse("2026-12-10T09:00:00Z"), state.workCursor());
    assertEquals(1, server.to("POST", exportPath("shp_2")).size());

    // Next pass: the server is back. shp_2 is listed again (cursor unchanged) but is skipped.
    server.on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "ready", "fv_1", line("pln_1", "A1", "01", 10))))
        .on("POST", exportPath("shp_1"), json(200, export("shp_1", "exported")));
    clock.now = T0.plusSeconds(300);
    assertTrue(worker.workPoll());

    assertEquals(1, server.to("GET", consignmentPath("shp_2")).size());
    assertEquals(1, server.to("POST", exportPath("shp_2")).size());
    assertEquals(1, server.to("POST", exportPath("shp_1")).size());
    assertEquals(clock.now, state.workCursor());
    assertEquals(stateFromDisk().workCursor(), state.workCursor()); // and it was saved
  }

  private WorkerState stateFromDisk() {
    return WorkerState.load(stateFile);
  }

  // ---------------------------------------------------------------- 10 and 13. erp_not_ready

  @Test
  void aShipmentNotReadyWaitsTheCursorMovesOnAndALaterPassExportsIt() throws Exception {
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:58:00Z"))))
        .on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "ready", "fv_1", line("pln_1", "A1", "01", 10))))
        .on("POST", exportPath("shp_1"), error(400, "invalid_request_error", "erp_not_ready"));

    assertTrue(worker.workPoll());

    assertFalse(stored("shp_1").recorded()); // the record keeps recorded = false
    assertEquals(T0, state.workCursor()); // waiting does not hold the cursor
    assertNull(state.seen("shp_1")); // and it is not marked seen

    // An admin confirmed it: it is listed again with a new updated_at.
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T10:04:00Z"))))
        .on("POST", exportPath("shp_1"), json(200, export("shp_1", "exported")));
    clock.now = T0.plusSeconds(600);
    assertTrue(worker.workPoll());

    assertTrue(stored("shp_1").recorded());
    assertEquals(1, server.to("GET", consignmentPath("shp_1")).size()); // only the stored version was sent
    List<FakeTrackberry.Recorded> exports = server.to("POST", exportPath("shp_1"));
    assertEquals(2, exports.size());
    assertEquals("fv_1", body(exports.get(1)).get("figures_version").asText());

    // 13. The same version exported twice: no key of ours, and never the same one twice. A key built
    // from shipment and version would have replayed the erp_not_ready for 24 hours.
    Set<String> keys = new LinkedHashSet<>();
    for (FakeTrackberry.Recorded export : exports) {
      keys.add(export.header("Idempotency-Key"));
    }
    assertEquals(2, keys.size());
    assertFalse(keys.contains(null));
    assertFalse(keys.stream().anyMatch(key -> key.startsWith("export-")));
  }

  // ---------------------------------------------------------------- 11. a bad token

  @Test
  void aRefusedTokenStopsTheWorker() {
    server.on("GET", LIST, error(401, "authentication_error", "invalid_token"));

    assertThrows(AuthenticationException.class, worker::workPoll);
    assertNull(state.workCursor());
  }

  // ---------------------------------------------------------------- 12. dates

  @Test
  void aChangedEtaUpdatesTheRecordASameEtaDoesNothingAndNoExportIsSent() throws Exception {
    seed(record("shp_1", "fv_1", true, new ErpLine("pln_1", "MSCU1", "1", "A1", "01", 10)));
    // 2026-12-21T23:30Z is 2026-12-22 at +02:00: the date crosses midnight. The ETD, 01:00Z at -05:00, is the day before.
    server.on("GET", LIST, json(200, list(false,
        Fixtures.exportedShipment("shp_1", "2026-12-10T09:58:00Z", "2026-12-21T23:30:00Z", "2026-12-01T01:00:00Z"))));

    assertTrue(worker.datesPoll());

    ShipmentDates dates = stored("shp_1").dates();
    assertEquals(LocalDate.parse("2026-12-22"), dates.eta());
    assertEquals(LocalDate.parse("2026-11-30"), dates.etd());
    assertEquals("NLRTM", dates.destinationPort());
    assertEquals(T0, state.datesCursor());

    // Same answer again: nothing to change.
    ErpRecord before = stored("shp_1");
    assertFalse(erp.updateDates(before, shipmentFrom("2026-12-21T23:30:00Z", "2026-12-01T01:00:00Z")));
    clock.now = T0.plusSeconds(1800);
    assertTrue(worker.datesPoll());
    assertEquals(before, stored("shp_1"));
    String query = server.to("GET", LIST).get(1).query();
    assertTrue(query.contains("updated_after=2026-12-10T09:55:00Z"), query);
    assertTrue(query.contains("erp_status=exported"), query);

    assertEquals(0, server.requests.stream().filter(r -> r.path().endsWith("/erp_export")).count());
  }

  private com.trackberry.client.model.Shipment shipmentFrom(String eta, String etd) throws Exception {
    // Parsed by the client's own mapper, as the worker's answers are.
    return client.apiClient().getObjectMapper().readValue(
        Fixtures.exportedShipment("shp_1", "2026-12-10T09:58:00Z", eta, etd), com.trackberry.client.model.Shipment.class);
  }

  @Test
  void theFirstDatesPassLooksBackFiveMinutesOnly() {
    server.on("GET", LIST, json(200, list(false)));

    assertTrue(worker.datesPoll());

    assertTrue(server.to("GET", LIST).get(0).query().contains("updated_after=2026-12-10T09:55:00Z"));
  }

  @Test
  void theDatesCursorIsSetBeforeTheFirstWorkPoll() throws Exception {
    server.on("GET", LIST, error(503, "api_error", "unavailable"));

    assertFalse(worker.workPoll());

    assertEquals(T0, stateFromDisk().datesCursor()); // persisted even though the pass failed
    assertNull(stateFromDisk().workCursor());
  }

  // ---------------------------------------------------------------- per-shipment API errors

  @Test
  void aDeletedShipmentIsLoggedAndLeftAloneInTheErp() throws Exception {
    seed(record("shp_1", "fv_1", true, new ErpLine("pln_1", "MSCU1", "1", "A1", "01", 10)));
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "changed_since_export", "2026-12-10T09:58:00Z"))))
        .on("GET", consignmentPath("shp_1"), error(404, "not_found_error", "resource_missing"));

    assertTrue(worker.workPoll());

    assertEquals("fv_1", stored("shp_1").figuresVersion()); // not deleted, not touched
    assertEquals("2026-12-10T09:58:00Z", state.seen("shp_1"));
    assertEquals(T0, state.workCursor());
  }

  @Test
  void anotherBadRequestIsRetriedAndHoldsTheCursor() {
    state.advanceWorkCursor(Instant.parse("2026-12-10T09:00:00Z"));
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:58:00Z", "null"))))
        .on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "ready", "fv_1", line("pln_1", "A1", "01", 10))))
        .on("POST", reportPath("shp_1"), error(400, "invalid_request_error", "invalid_packing_line"));

    assertTrue(worker.workPoll());

    assertEquals(Instant.parse("2026-12-10T09:00:00Z"), state.workCursor());
    assertNull(state.seen("shp_1"));
  }

  @Test
  void theExportIsNeverCalledWithoutAStoredVersion() throws Exception {
    seed(record("shp_1", " ", false));
    server.on("GET", LIST, json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:58:00Z"))))
        .on("GET", consignmentPath("shp_1"), json(200, consignment("shp_1", "ready", "fv_1", line("pln_1", "A1", "01", 10))))
        .on("POST", exportPath("shp_1"), json(200, export("shp_1", "exported")));

    assertTrue(worker.workPoll());

    // The blank version made no call; the consignment was read and the one export carries the new version.
    assertEquals(1, server.to("POST", exportPath("shp_1")).size());
    assertEquals("fv_1", body(server.to("POST", exportPath("shp_1")).get(0)).get("figures_version").asText());
    assertNotEquals(" ", stored("shp_1").figuresVersion());
  }
}
