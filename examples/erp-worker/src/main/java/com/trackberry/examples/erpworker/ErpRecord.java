package com.trackberry.examples.erpworker;

import java.util.List;

/**
 * What the ERP holds for one shipment. {@code supplierCode} is the supplier's ERP code as the consignment gave it. {@code figuresVersion} is the version of the consignment the
 * lines came from, the one to send back to Trackberry. {@code recorded} is false from the moment the
 * ERP stored the figures until Trackberry has been told: a record that stays false is how the worker
 * knows the last run stopped in between.
 */
public record ErpRecord(
    String shipmentId,
    String erpReference,
    String supplierCode,
    String figuresVersion,
    boolean recorded,
    List<ErpLine> lines,
    ShipmentDates dates) {

  public ErpRecord withRecorded(boolean recorded) {
    return new ErpRecord(shipmentId, erpReference, supplierCode, figuresVersion, recorded, lines, dates);
  }

  public ErpRecord withDates(ShipmentDates dates) {
    return new ErpRecord(shipmentId, erpReference, supplierCode, figuresVersion, recorded, lines, dates);
  }
}
