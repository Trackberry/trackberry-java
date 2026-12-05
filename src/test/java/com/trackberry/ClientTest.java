package com.trackberry;

import static com.trackberry.StubServer.error;
import static com.trackberry.StubServer.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trackberry.client.ApiResponse;
import com.trackberry.client.api.ShipmentActionsApi;
import com.trackberry.client.api.ShipmentsApi;
import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.ErpConsignmentGroup;
import com.trackberry.client.model.ErpConsignmentLine;
import com.trackberry.client.model.ErpExport;
import com.trackberry.client.model.RecordErpExportRequest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClientTest {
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

  void getShipment() throws Exception {
    trackberry.shipments().getShipment(ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_1").build());
  }

  ApiResponse<ErpExport> recordExport(Map<String, String> headers) throws Exception {
    return trackberry.shipmentActions().recordErpExportWithHttpInfo(
        ShipmentActionsApi.APIRecordErpExportRequest.newBuilder()
            .shipmentId("shp_1")
            .recordErpExportRequest(new RecordErpExportRequest().figuresVersion("fv_1"))
            .build(),
        headers);
  }

  @Test
  void sendsTheTokenThePinnedVersionAndTheUserAgent() throws Exception {
    server.answer(json(200, "{\"id\":\"shp_1\"}"));
    getShipment();

    StubServer.Recorded request = server.request(0);
    assertEquals("GET", request.method);
    assertEquals("/api/v1/shipments/shp_1", request.path);
    assertEquals("Bearer tb_test_token", request.header("Authorization"));
    assertEquals(Trackberry.API_VERSION, request.header("Trackberry-Version"));
    assertTrue(request.header("User-Agent").startsWith("trackberry-java/" + Trackberry.VERSION + " "), request.header("User-Agent"));
    assertNull(request.header("Idempotency-Key"));
  }

  @Test
  void theLibraryVersionIsASemanticVersion() {
    // Maven filters it from pom.xml: 0.1.0-SNAPSHOT here, the tag without its "v" in a release.
    assertTrue(
        Trackberry.VERSION.matches(
            "(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(-(0|[1-9][0-9]*|[0-9]*[A-Za-z-][0-9A-Za-z-]*)(\\.(0|[1-9][0-9]*|[0-9]*[A-Za-z-][0-9A-Za-z-]*))*)?"),
        Trackberry.VERSION);
  }

  @Test
  void theVersionIsOverridablePerClientAndPerCall() throws Exception {
    Trackberry other = Trackberry.builder().token("tb_x").baseUrl(server.baseUrl()).apiVersion("2027-01-01").build();
    Trackberry unpinned = Trackberry.builder().token("tb_x").baseUrl(server.baseUrl()).apiVersion(null).build();
    server.answer(json(200, "{}"), json(200, "{}"), json(200, "{}"));

    other.shipments().getShipment(ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_1").build());
    other.shipments().getShipment(
        ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_1").trackberryVersion("2026-10-01").build());
    unpinned.shipments().getShipment(ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_1").build());

    assertEquals("2027-01-01", server.request(0).header("Trackberry-Version"));
    assertEquals("2026-10-01", server.request(1).header("Trackberry-Version"));
    assertNull(server.request(2).header("Trackberry-Version"));
  }

  @Test
  void theApiVersionIsTheSpecsVersion() throws Exception {
    String spec = Files.readString(Path.of("openapi/openapi.json"));
    String version = new ObjectMapper().readTree(spec).path("info").path("version").asText();
    assertEquals(version, Trackberry.API_VERSION,
        "openapi/openapi.json moved to another API version: update Trackberry.API_VERSION (a breaking release)");
  }

  @Test
  void eachWriteGetsItsOwnUuidKeyUnlessTheCallerPassesOne() throws Exception {
    server.answer(json(201, "{}"), json(201, "{}"), json(201, "{}"));

    recordExport(null);
    recordExport(null);
    recordExport(Map.of("Idempotency-Key", "my-key"));

    String first = server.request(0).header("Idempotency-Key");
    String second = server.request(1).header("Idempotency-Key");
    UUID.fromString(first);
    UUID.fromString(second);
    assertNotEquals(first, second);
    assertEquals("my-key", server.request(2).header("Idempotency-Key"));
  }

  @Test
  void exposesTheReplayHeaders() throws Exception {
    server.answer(
        json(201, "{}").header("Idempotent-Replayed", "true").header("Original-Request-Id", "req_first")
            .header("X-Request-Id", "req_second"),
        json(201, "{}"));

    ApiResponse<ErpExport> replayed = recordExport(Map.of("Idempotency-Key", "k"));
    assertTrue(Idempotency.isReplayed(replayed));
    assertEquals("req_first", Idempotency.originalRequestId(replayed).orElseThrow());
    assertEquals("req_second", Idempotency.requestId(replayed).orElseThrow());

    ApiResponse<ErpExport> fresh = recordExport(null);
    assertFalse(Idempotency.isReplayed(fresh));
    assertTrue(Idempotency.originalRequestId(fresh).isEmpty());
  }

  @Test
  void errorsAreTypedByTheirType() {
    server.answer(
        json(404, "{\"error\":{\"type\":\"not_found_error\",\"code\":\"resource_missing\","
            + "\"message\":\"No such shipment: 'shp_1'\",\"param\":\"id\"}}").header("X-Request-Id", "req_404"),
        error(401, "authentication_error", "invalid_token", "Invalid token"),
        error(403, "permission_error", "insufficient_scope", "Read-only token"),
        error(400, "invalid_request_error", "idempotency_key_reused", "Another request used this key"),
        error(429, "rate_limit_error", "rate_limited", "Slow down").header("Retry-After", "600"));

    NotFoundException notFound = assertThrows(NotFoundException.class, this::getShipment);
    assertEquals(404, notFound.getStatusCode());
    assertEquals("not_found_error", notFound.getType());
    assertEquals("resource_missing", notFound.getCode());
    assertEquals("No such shipment: 'shp_1'", notFound.getMessage());
    assertEquals("id", notFound.getParam());
    assertEquals("req_404", notFound.getRequestId());
    assertTrue(notFound.toString().contains("req_404"));

    assertEquals("invalid_token", assertThrows(AuthenticationException.class, this::getShipment).getCode());
    assertEquals("insufficient_scope", assertThrows(PermissionException.class, this::getShipment).getCode());
    InvalidRequestException reused = assertThrows(InvalidRequestException.class, () -> recordExport(null));
    assertEquals("idempotency_key_reused", reused.getCode());
    assertEquals(Duration.ofSeconds(600), assertThrows(RateLimitException.class, this::getShipment).getRetryAfter());
  }

  @Test
  void aResponseTooLargeToReplayNamesTheObject() {
    server.answer(error(409, "invalid_request_error", "idempotency_response_too_large", "Read the object instead")
        .header("Location", "https://trackberry.com/api/v1/shipments/shp_1"));

    InvalidRequestException e = assertThrows(InvalidRequestException.class, () -> recordExport(Map.of("Idempotency-Key", "k")));
    assertEquals("idempotency_response_too_large", e.getCode());
    assertEquals("https://trackberry.com/api/v1/shipments/shp_1", e.getLocation().orElseThrow());
    assertEquals(1, server.requests.size());
  }

  @Test
  void anUnknownCodeIsKeptAndANonJsonBodyStillThrows() {
    server.answer(
        error(400, "invalid_request_error", "a_code_from_the_future", "New"),
        json(500, "<html>oops</html>"));

    assertEquals("a_code_from_the_future", assertThrows(InvalidRequestException.class, this::getShipment).getCode());

    // A 500 is not retried: the request may have done its work.
    TrackberryException e = assertThrows(TrackberryException.class, this::getShipment);
    assertEquals(TrackberryException.class, e.getClass());
    assertEquals(500, e.getStatusCode());
    assertNull(e.getCode());
    assertTrue(e.getMessage().contains("oops"));
  }

  @Test
  void theTokenNeverAppearsInStrings() {
    assertFalse(trackberry.toString().contains("tb_test_token"));
    assertFalse(trackberry.apiClient().getHttpClient().toString().contains("tb_test_token"));
  }

  @Test
  void aTokenIsRequired() {
    assertThrows(IllegalStateException.class,
        () -> Trackberry.builder().token(" ").baseUrl(server.baseUrl()).build());
    assertThrows(IllegalArgumentException.class,
        () -> Trackberry.builder().token("tb_x\r\nX-Evil: 1").baseUrl(server.baseUrl()).build());
  }

  @Test
  void isSandboxReadsTheOrganizationOnce() {
    server.answer(json(200, "{\"object\":\"organization\",\"id\":\"org_1\",\"sandbox\":true}"));

    assertTrue(trackberry.isSandbox());
    assertTrue(trackberry.isSandbox());
    assertEquals(1, server.requests.size());
    assertEquals("/api/v1/organization", server.request(0).path);
  }

  @Test
  void theConsignmentRowsAreTypedByTheirObjectTag() throws Exception {
    server.answer(json(200, "{\"object\":\"erp_consignment\",\"figures_version\":\"fv_1\",\"grouping\":\"pallet_lines\","
        + "\"lines\":[{\"object\":\"erp_consignment_line\",\"article_code\":\"A1\"},"
        + "{\"object\":\"erp_consignment_group\",\"article_code\":\"A2\",\"pallet_count\":3}]}"));

    ErpConsignment consignment = trackberry.shipments().getErpConsignment(
        ShipmentsApi.APIGetErpConsignmentRequest.newBuilder().shipmentId("shp_1").build());

    assertEquals("fv_1", consignment.getFiguresVersion());
    assertEquals("A1", ((ErpConsignmentLine) consignment.getLines().get(0).getActualInstance()).getArticleCode());
    assertEquals("A2", ((ErpConsignmentGroup) consignment.getLines().get(1).getActualInstance()).getArticleCode());
  }
}
