package com.trackberry.examples.erpworker;

/**
 * One reason the ERP cannot import a shipment. {@code code} is one of {@code unknown_article},
 * {@code unknown_sub_article}, {@code unknown_supplier}, {@code unknown_company}, {@code
 * invalid_value} or {@code other}. Leave {@code packingLineId} null for an error about the whole
 * shipment. For an error about a line, {@code articleCode} and {@code subArticleCode} are the codes
 * the ERP received for it, null when the line had none: they are sent as they are, null included.
 */
public record ErpError(
    String code, String message, String packingLineId, String articleCode, String subArticleCode) {

  /** An error about the whole shipment. */
  public static ErpError forShipment(String code, String message) {
    return new ErpError(code, message, null, null, null);
  }
}
