package com.trackberry;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.trackberry.client.ApiResponse;
import com.trackberry.client.api.ShipmentActionsApi;
import com.trackberry.client.api.ShipmentsApi;
import com.trackberry.client.model.Company;
import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.ErpConsignmentGroup;
import com.trackberry.client.model.ErpConsignmentLine;
import com.trackberry.client.model.ErpConsignmentLinesInner;
import com.trackberry.client.model.ErpExport;
import com.trackberry.client.model.ErpReservation;
import com.trackberry.client.model.Product;
import com.trackberry.client.model.RecordErpExportRequest;
import com.trackberry.client.model.ReserveShipmentForErpRequest;
import com.trackberry.client.model.Shipment;
import com.trackberry.client.model.ShipmentErpReadyRequest;
import com.trackberry.client.model.ShipmentList;
import com.trackberry.webhooks.Webhook;
import com.trackberry.webhooks.WebhookEvent;
import com.trackberry.webhooks.WebhookVerificationException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The README's examples, kept compiling. Only {@link #compiles()} runs; it calls nothing. */
class ReadmeExamplesTest {
  @Test
  void compiles() throws Exception {
    assertNotNull(ReadmeExamplesTest.class.getDeclaredMethod("quickStart", Trackberry.class));
  }

  @SuppressWarnings("unused")
  static void quickStart(Trackberry trackberry) throws Exception {
    ShipmentsApi.APIListShipmentsRequest.Builder request = ShipmentsApi.APIListShipmentsRequest.newBuilder()
        .erpStatus(List.of("ready", "changed_since_export"))
        .updatedAfter("2026-12-01T00:00:00Z");

    for (Shipment shipment : trackberry.listAll(
        cursor -> trackberry.shipments().listShipments(request.startingAfter(cursor).build()),
        ShipmentList::getData,
        ShipmentList::getHasMore)) {
      System.out.println(shipment.getId() + " " + shipment.getErpStatus());
    }

    String attemptKey = java.util.UUID.randomUUID().toString(); // README: stored before the call
    ErpReservation reservation = trackberry.shipmentActions().reserveShipmentForErp(
        ShipmentActionsApi.APIReserveShipmentForErpRequest.newBuilder()
            .shipmentId("shp_812")
            .reserveShipmentForErpRequest(new ReserveShipmentForErpRequest().holder("OFFICE-PC-2"))
            .idempotencyKey(attemptKey)
            .build());

    ErpConsignment consignment = trackberry.shipments().getErpConsignment(
        ShipmentsApi.APIGetErpConsignmentRequest.newBuilder().shipmentId("shp_812").build());

    for (ErpConsignmentLinesInner row : consignment.getLines()) {
      if (row.getActualInstance() instanceof ErpConsignmentLine line) {
        System.out.println(line.getContainerNumber() + " " + line.getArticleCode());
      } else if (row.getActualInstance() instanceof ErpConsignmentGroup group) {
        System.out.println(group.getArticleCode() + " x " + group.getPalletCount());
      }
    }

    ShipmentActionsApi.APIRecordErpExportRequest export = ShipmentActionsApi.APIRecordErpExportRequest.newBuilder()
        .shipmentId("shp_812")
        .recordErpExportRequest(new RecordErpExportRequest()
            .figuresVersion(consignment.getFiguresVersion())
            .erpReference("PO-2026-0412")
            .reservationId(reservation.getId()))
        .build();
    ErpExport recorded = trackberry.shipmentActions().recordErpExport(export);
    String key = java.util.UUID.randomUUID().toString(); // README: job.idempotencyKey(), stored with the job
    trackberry.shipmentNotes().appendShipmentNote(
        com.trackberry.client.api.ShipmentNotesApi.APIAppendShipmentNoteRequest.newBuilder()
            .shipmentId("shp_812")
            .appendShipmentNoteRequest(new com.trackberry.client.model.AppendShipmentNoteRequest().text("Received at the dock"))
            .idempotencyKey(key)
            .build());
    ApiResponse<ErpExport> response = trackberry.shipmentActions().recordErpExportWithHttpInfo(export);
    boolean replayed = Idempotency.isReplayed(response);

    try {
      trackberry.shipments().getShipment(ShipmentsApi.APIGetShipmentRequest.newBuilder().id("shp_999").build());
    } catch (NotFoundException e) {
      System.out.println(e.getCode() + e.getMessage() + e.getParam() + e.getRequestId());
    } catch (TrackberryException e) {
      System.out.println(e.getStatusCode() + " " + e.getCode());
    }

    Trackberry tuned = Trackberry.builder()
        .token("tb_...")
        .maxRetries(5)
        .maxRetryAfter(Duration.ofSeconds(120))
        .build();
    boolean sandbox = trackberry.isSandbox();
  }

  @SuppressWarnings("unused")
  static void keepingInSync(Trackberry trackberry) {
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
        System.out.println(result.getItem() + " " + result.getOutcome());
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
  }

  @SuppressWarnings("unused")
  static void webhook(String rawBody, Map<String, String> headers) {
    try {
      WebhookEvent event = Webhook.verify(rawBody, headers, System.getenv("TRACKBERRY_WEBHOOK_SECRET"));
      if (event.getType().equals("shipment.erp_ready")) {
        ShipmentErpReadyRequest ready = event.as(ShipmentErpReadyRequest.class);
        System.out.println(ready.getData().getObject().getId());
      }
    } catch (WebhookVerificationException e) {
      // answer 400 and ignore the request
    }
  }
}
