package com.trackberry.examples.erpworker;

import com.trackberry.client.model.Place;
import com.trackberry.client.model.Shipment;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * The dates and ports an ERP keeps about a shipment. Trackberry gives instants in UTC; an ERP wants
 * the calendar day at the port, so a ship that arrives at 23:30 UTC at a port on +02:00 arrives the
 * next day.
 */
public record ShipmentDates(LocalDate eta, LocalDate etd, String originPort, String destinationPort) {

  public static ShipmentDates of(Shipment shipment) {
    Place origin = shipment.getOrigin();
    Place destination = shipment.getDestination();
    return new ShipmentDates(
        portDate(shipment.getEffectiveEta(), destination),
        portDate(shipment.getEtd(), origin),
        origin == null ? null : origin.getCode(),
        destination == null ? null : destination.getCode());
  }

  /**
   * The calendar date of {@code instant} at {@code place}. The place's timezone is a fixed offset
   * such as {@code +01:00}, not a zone name; null or unreadable means UTC.
   */
  static LocalDate portDate(OffsetDateTime instant, Place place) {
    if (instant == null) return null;
    ZoneOffset offset = ZoneOffset.UTC;
    String timezone = place == null ? null : place.getTimezone();
    if (timezone != null) {
      try {
        offset = ZoneOffset.of(timezone);
      } catch (java.time.DateTimeException unreadable) {
        // Keep UTC.
      }
    }
    return instant.withOffsetSameInstant(offset).toLocalDate();
  }
}
