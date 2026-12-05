package com.trackberry;

import static com.trackberry.StubServer.drop;
import static com.trackberry.StubServer.error;
import static com.trackberry.StubServer.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.trackberry.client.api.DocumentsApi;
import com.trackberry.client.api.ShipmentActionsApi;
import com.trackberry.client.api.ShipmentsApi;
import com.trackberry.client.model.RecordErpExportRequest;
import com.trackberry.client.model.Shipment;
import java.io.File;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RetryTest {
  static final String SHIPMENT = "{\"object\":\"shipment\",\"id\":\"shp_1\"}";
  static final String EXPORT = "{\"object\":\"erp_export\",\"review_status\":\"exported\"}";

  StubServer server;
  List<Duration> sleeps;
  Trackberry trackberry;

  @BeforeEach
  void start() throws Exception {
    server = new StubServer();
    sleeps = new ArrayList<>();
    trackberry = server.client(sleeps);
  }

  @AfterEach
  void stop() {
    server.close();
  }

  Shipment getShipment() throws Exception {
    return trackberry.shipments().getShipment(ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_1").build());
  }

  void recordExport() throws Exception {
    trackberry.shipmentActions().recordErpExport(ShipmentActionsApi.APIRecordErpExportRequest.newBuilder()
        .shipmentId("shp_1")
        .recordErpExportRequest(new RecordErpExportRequest().figuresVersion("fv_1"))
        .build());
  }

  @Test
  void aGetRetriesOnEachRetryableStatusWithJitteredBackoff() throws Exception {
    server.answer(
        error(502, "api_error", "bad_gateway", "Bad gateway"),
        error(503, "api_error", "busy", "Busy"),
        error(504, "api_error", "timeout", "Timeout"),
        json(200, SHIPMENT));

    assertEquals("shp_1", getShipment().getId());
    assertEquals(4, server.requests.size());
    // Full jitter with random() = 0.5: half of 0.5 s, 1 s, 2 s.
    assertEquals(List.of(Duration.ofMillis(250), Duration.ofMillis(500), Duration.ofMillis(1000)), sleeps);
  }

  @Test
  void retryAfterIsHonoured() throws Exception {
    server.answer(
        error(429, "rate_limit_error", "rate_limited", "Slow down").header("Retry-After", "7"),
        json(200, SHIPMENT));

    getShipment();
    assertEquals(List.of(Duration.ofSeconds(7)), sleeps);
  }

  @Test
  void aRetryAfterLongerThanTheMaximumIsThrownNotWaited() {
    server.answer(error(429, "rate_limit_error", "feed_in_progress", "One feed at a time").header("Retry-After", "600"));

    RateLimitException e = assertThrows(RateLimitException.class, this::getShipment);
    assertEquals(Duration.ofSeconds(600), e.getRetryAfter());
    assertEquals("feed_in_progress", e.getCode());
    assertEquals(1, server.requests.size());
    assertTrue(sleeps.isEmpty());
  }

  @Test
  void givesUpAfterThreeRetries() {
    for (int i = 0; i < 5; i++) server.answer(error(503, "api_error", "busy", "Busy"));

    TrackberryException e = assertThrows(TrackberryException.class, this::getShipment);
    assertEquals(503, e.getStatusCode());
    assertEquals(4, server.requests.size());
    assertEquals(3, sleeps.size());
  }

  @Test
  void maxRetriesZeroTurnsRetriesOff() throws Exception {
    Trackberry noRetries = Trackberry.builder().token("tb_x").baseUrl(server.baseUrl()).maxRetries(0).build();
    server.answer(error(503, "api_error", "busy", "Busy"));

    assertThrows(TrackberryException.class,
        () -> noRetries.shipments().getShipment(ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_1").build()));
    assertEquals(1, server.requests.size());
  }

  @Test
  void aWriteIsRetriedWithItsKeyAndTheSameBody() throws Exception {
    server.answer(error(503, "api_error", "busy", "Busy"), json(201, EXPORT));

    recordExport();

    assertEquals(2, server.requests.size());
    String key = server.request(0).header("Idempotency-Key");
    assertNotNull(key);
    assertEquals(key, server.request(1).header("Idempotency-Key"));
    assertEquals(server.request(0).bodyText(), server.request(1).bodyText());
    assertTrue(server.request(1).bodyText().contains("\"figures_version\":\"fv_1\""));
  }

  @Test
  void aConflictWhileTheFirstRequestRunsIsRetried() throws Exception {
    server.answer(
        error(409, "invalid_request_error", "idempotency_key_in_progress", "Still running"),
        json(201, EXPORT));

    recordExport();
    assertEquals(2, server.requests.size());
    assertEquals(server.request(0).header("Idempotency-Key"), server.request(1).header("Idempotency-Key"));
    assertEquals(List.of(Duration.ofMillis(250)), sleeps);
  }

  @Test
  void aRetryAfterDateIsHonouredAndOneEqualToTheMaximumIsWaited() throws Exception {
    String inAMinute = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(
        java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).plusSeconds(30));
    server.answer(
        error(503, "api_error", "busy", "Busy").header("Retry-After", inAMinute),
        error(429, "rate_limit_error", "rate_limited", "Slow down").header("Retry-After", "60"),
        json(200, SHIPMENT));

    getShipment();
    assertEquals(3, server.requests.size());
    assertTrue(sleeps.get(0).compareTo(Duration.ofSeconds(25)) > 0, "waited " + sleeps.get(0));
    assertEquals(Duration.ofSeconds(60), sleeps.get(1));
  }

  @Test
  void aGetFollowsARedirectWithoutTakingTheTokenOffTheApi() throws Exception {
    try (StubServer storage = new StubServer()) {
      storage.answer(StubServer.json(200, "PK-zip-bytes"));
      server.answer(StubServer.json(302, "").header("Location", storage.baseUrl() + "/signed/pack.zip?sig=abc"));

      File zip = trackberry.emailsAndClaimPacks().downloadClaimPack(
          com.trackberry.client.api.EmailsAndClaimPacksApi.APIDownloadClaimPackRequest.newBuilder()
              .claimPackId("cp_1").build());

      assertEquals("PK-zip-bytes", Files.readString(zip.toPath()));
      assertEquals("Bearer tb_test_token", server.request(0).header("Authorization"));
      StubServer.Recorded signed = storage.request(0);
      assertEquals("/api/v1/signed/pack.zip", signed.path);
      assertEquals("sig=abc", signed.query);
      assertEquals(null, signed.header("Authorization"));
      assertEquals(null, signed.header("Trackberry-Version"));
      assertTrue(sleeps.isEmpty());
    }
  }

  @Test
  void anyOtherConflictIsThrownAtOnce() {
    server.answer(error(409, "invalid_request_error", "already_exported", "Already exported"));

    InvalidRequestException e = assertThrows(InvalidRequestException.class, this::recordExport);
    assertEquals("already_exported", e.getCode());
    assertEquals(1, server.requests.size());
  }

  @Test
  void anOperationWithItsOwnKeyHandlingIsNotRetriedWithoutAKey() throws Exception {
    server.answer(error(503, "api_error", "busy", "Busy"));
    File file = File.createTempFile("invoice", ".pdf");
    Files.writeString(file.toPath(), "%PDF-1.4 test");

    assertThrows(TrackberryException.class, () -> trackberry.documents().uploadDocument(
        DocumentsApi.APIUploadDocumentRequest.newBuilder()._file(file).shipmentId("shp_1").build()));
    assertEquals(1, server.requests.size());
    assertEquals(null, server.request(0).header("Idempotency-Key"));
  }

  @Test
  void anUploadWithTheCallersKeyIsRetriedWithTheSameMultipartBody() throws Exception {
    server.answer(error(502, "api_error", "bad_gateway", "Bad gateway"),
        json(201, "{\"object\":\"document\",\"id\":\"doc_1\"}"));
    File file = File.createTempFile("invoice", ".pdf");
    Files.writeString(file.toPath(), "%PDF-1.4 test");

    trackberry.documents().uploadDocument(
        DocumentsApi.APIUploadDocumentRequest.newBuilder()._file(file).shipmentId("shp_1").build(),
        Map.of("Idempotency-Key", "upload-1"));

    assertEquals(2, server.requests.size());
    assertEquals("upload-1", server.request(1).header("Idempotency-Key"));
    assertTrue(Arrays.equals(server.request(0).body, server.request(1).body));
    assertTrue(server.request(1).bodyText().contains("%PDF-1.4 test"));
  }

  @Test
  void connectionFailuresAreRetriedThenReported() throws Exception {
    server.answer(drop(), json(200, SHIPMENT));
    assertEquals("shp_1", getShipment().getId());


    server.requests.clear();
    sleeps.clear();
    for (int i = 0; i < 100; i++) server.answer(drop());
    ApiConnectionException e = assertThrows(ApiConnectionException.class, this::getShipment);
    assertEquals(0, e.getStatusCode());
    assertFalse(e.getMessage().contains("tb_test_token"));
    // The SDK's own three retries (the JDK may also retry a dropped GET once by itself).
    assertEquals(3, sleeps.size());
    assertTrue(server.requests.size() >= 4 && server.requests.size() < 100, "requests: " + server.requests.size());
  }
}
