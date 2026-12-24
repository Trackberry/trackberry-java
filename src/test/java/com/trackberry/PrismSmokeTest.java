package com.trackberry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.trackberry.client.ApiResponse;
import com.trackberry.client.api.DocumentsApi;
import com.trackberry.client.api.ShipmentActionsApi;
import com.trackberry.client.api.ShipmentsApi;
import com.trackberry.client.model.Document;
import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.ErpConsignmentLine;
import com.trackberry.client.model.ErpExport;
import com.trackberry.client.model.ErpReservation;
import com.trackberry.client.model.RecordErpExportRequest;
import com.trackberry.client.model.ReserveShipmentForErpRequest;
import com.trackberry.client.model.Shipment;
import com.trackberry.client.model.ShipmentList;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * The smoke test against a Prism mock of openapi/openapi.json, which answers with the spec's own
 * examples: it checks that the client sends what the spec asks and reads back what it promises.
 * Runs when TRACKBERRY_PRISM_URL is set (CI starts the mock and sets it).
 */
@EnabledIfEnvironmentVariable(named = "TRACKBERRY_PRISM_URL", matches = ".+")
class PrismSmokeTest {
  static Trackberry trackberry;

  @BeforeAll
  static void connect() {
    trackberry = Trackberry.builder()
        .token("tb_0000000000000000000000000000000000000000")
        .baseUrl(System.getenv("TRACKBERRY_PRISM_URL"))
        .maxRetries(0)
        .build();
  }

  @Test
  void listShipmentsByErpStatus() throws Exception {
    ShipmentList page = trackberry.shipments().listShipments(ShipmentsApi.APIListShipmentsRequest.newBuilder()
        .erpStatus(List.of("ready", "changed_since_export"))
        .updatedAfter("2026-12-01T00:00:00Z")
        .limit(50)
        .build());
    assertFalse(page.getData().isEmpty());
    assertNotNull(page.getData().get(0).getId());
    assertNotNull(page.getData().get(0).getErpStatus());
  }

  @Test
  void listAllShipments() {
    ShipmentsApi.APIListShipmentsRequest.Builder request = ShipmentsApi.APIListShipmentsRequest.newBuilder().limit(10);
    Iterable<Shipment> all = trackberry.listAll(
        cursor -> trackberry.shipments().listShipments(request.startingAfter(cursor).build()),
        ShipmentList::getData, ShipmentList::getHasMore);
    // The mock answers the same example page every time, with has_more true: read the first page
    // only, then check the walk refuses to fetch it again instead of looping.
    java.util.Iterator<Shipment> shipments = all.iterator();
    assertNotNull(shipments.next().getId());
    while (true) {
      try {
        if (!shipments.hasNext()) break;
      } catch (IllegalStateException expected) {
        break;
      }
      assertNotNull(shipments.next().getId());
    }
  }

  @Test
  void readAnErpConsignment() throws Exception {
    ErpConsignment consignment = trackberry.shipments().getErpConsignment(
        ShipmentsApi.APIGetErpConsignmentRequest.newBuilder().shipmentId("shp_812").build());
    assertNotNull(consignment.getFiguresVersion());
    assertFalse(consignment.getLines().isEmpty());
    ErpConsignmentLine line = assertInstanceOf(ErpConsignmentLine.class, consignment.getLines().get(0).getActualInstance());
    assertNotNull(line.getArticleCode());
  }

  @Test
  void recordAnErpExport() throws Exception {
    ApiResponse<ErpExport> response = trackberry.shipmentActions().recordErpExportWithHttpInfo(
        ShipmentActionsApi.APIRecordErpExportRequest.newBuilder()
            .shipmentId("shp_812")
            .recordErpExportRequest(new RecordErpExportRequest().figuresVersion("fv_example").reservationId("erv_31"))
            .build());
    assertEquals(2, response.getStatusCode() / 100);
    assertNotNull(response.getData().getReviewStatus());
  }

  @Test
  void reserveAShipmentAndReleaseIt() throws Exception {
    ErpReservation reservation = trackberry.shipmentActions().reserveShipmentForErp(
        ShipmentActionsApi.APIReserveShipmentForErpRequest.newBuilder()
            .shipmentId("shp_812")
            .reserveShipmentForErpRequest(new ReserveShipmentForErpRequest().holder("OFFICE-PC-2"))
            .build());
    assertEquals("erv_31", reservation.getId());
    assertEquals("OFFICE-PC-2", reservation.getHolder());
    assertNull(reservation.getReleasedAt());

    ErpReservation released = trackberry.shipmentActions().releaseErpReservation(
        ShipmentActionsApi.APIReleaseErpReservationRequest.newBuilder()
            .shipmentId("shp_812")
            .reservationId(reservation.getId())
            .build());
    assertEquals(ErpReservation.ReleaseReasonEnum.RELEASED, released.getReleaseReason());
  }

  @Test
  void downloadADocumentFile() throws Exception {
    File file = trackberry.documents().downloadDocumentFile(
        DocumentsApi.APIDownloadDocumentFileRequest.newBuilder().id("doc_1").build());
    assertTrue(file.length() > 0);
  }

  @Test
  void uploadADocument() throws Exception {
    File file = File.createTempFile("invoice", ".pdf");
    Files.writeString(file.toPath(), "%PDF-1.4 smoke");
    Document document = trackberry.documents().uploadDocument(
        DocumentsApi.APIUploadDocumentRequest.newBuilder()._file(file).shipmentId("shp_812").build());
    assertNotNull(document.getId());
  }

  @Test
  void aNotFoundIsATypedError() {
    NotFoundException e = assertThrows(NotFoundException.class, () -> trackberry.shipments().getShipment(
        ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_404").build(), Map.of("Prefer", "code=404")));
    assertEquals(404, e.getStatusCode());
    assertEquals("resource_missing", e.getCode());
    assertNotNull(e.getMessage());
    assertNotNull(e.getRequestId());
  }
}
