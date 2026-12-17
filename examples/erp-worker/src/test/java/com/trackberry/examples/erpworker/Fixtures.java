package com.trackberry.examples.erpworker;

import java.util.stream.Collectors;
import java.util.stream.Stream;

/** JSON answers with only the fields the worker reads. */
final class Fixtures {
  private Fixtures() {}

  static String shipment(String id, String erpStatus, String updatedAt) {
    return shipment(id, erpStatus, updatedAt, "{\"id\":\"cmp_1\",\"name\":\"Acme Farms\",\"erp_code\":\"S-100\"}");
  }

  static String shipment(String id, String erpStatus, String updatedAt, String supplier) {
    return "{\"object\":\"shipment\",\"id\":\"" + id + "\",\"erp_status\":\"" + erpStatus + "\",\"updated_at\":\""
        + updatedAt + "\",\"supplier\":" + supplier
        + ",\"origin\":{\"timezone\":\"-05:00\",\"code\":\"PEPAI\"}"
        + ",\"destination\":{\"timezone\":\"+02:00\",\"code\":\"NLRTM\"}"
        + ",\"effective_eta\":\"2026-12-20T23:30:00Z\",\"etd\":\"2026-12-01T01:00:00Z\"}";
  }

  /** An exported shipment with its dates given by the caller. */
  static String exportedShipment(String id, String updatedAt, String eta, String etd) {
    return "{\"object\":\"shipment\",\"id\":\"" + id + "\",\"erp_status\":\"exported\",\"updated_at\":\"" + updatedAt
        + "\",\"origin\":{\"timezone\":\"-05:00\",\"code\":\"PEPAI\"}"
        + ",\"destination\":{\"timezone\":\"+02:00\",\"code\":\"NLRTM\"}"
        + ",\"effective_eta\":\"" + eta + "\",\"etd\":\"" + etd + "\"}";
  }

  static String archived(String shipmentJson) {
    return "{\"archived\":true," + shipmentJson.substring(1);
  }

  static String list(boolean hasMore, String... shipments) {
    return "{\"object\":\"list\",\"data\":[" + String.join(",", shipments) + "],\"has_more\":" + hasMore + "}";
  }

  static String line(String id, String article, String sub, int boxes) {
    return "{\"object\":\"erp_consignment_line\",\"packing_line_id\":\"" + id + "\",\"container_number\":\"MSCU1\""
        + ",\"pallet_number\":\"1\",\"article_code\":" + quoted(article) + ",\"sub_article_code\":" + quoted(sub)
        + ",\"box_count\":" + (boxes < 0 ? "null" : boxes) + "}";
  }

  static final String SUPPLIER = "{\"id\":\"cmp_1\",\"name\":\"Acme Farms\",\"erp_code\":\"S-100\"}";

  static String consignment(String shipmentId, String reviewStatus, String figuresVersion, String... lines) {
    return consignmentOf(SUPPLIER, shipmentId, reviewStatus, figuresVersion, lines);
  }

  static String consignmentOf(String supplier, String shipmentId, String reviewStatus, String figuresVersion, String... lines) {
    return "{\"object\":\"erp_consignment\",\"shipment_id\":\"" + shipmentId + "\",\"review_status\":\"" + reviewStatus
        + "\",\"supplier\":" + supplier + ",\"figures_version\":\"" + figuresVersion + "\",\"grouping\":\"pallet_lines\",\"lines\":["
        + Stream.of(lines).collect(Collectors.joining(",")) + "]}";
  }

  static String export(String shipmentId, String reviewStatus) {
    return "{\"object\":\"erp_export\",\"shipment_id\":\"" + shipmentId + "\",\"review_status\":\"" + reviewStatus + "\"}";
  }

  private static String quoted(String value) {
    return value == null ? "null" : "\"" + value + "\"";
  }
}
