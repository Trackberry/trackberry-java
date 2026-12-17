package com.trackberry.examples.erpworker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.trackberry.client.model.Place;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

class ShipmentDatesTest {
  static final OffsetDateTime LATE = OffsetDateTime.parse("2026-12-20T23:30:00Z");

  static Place at(String timezone) {
    return new Place().timezone(timezone);
  }

  @Test
  void aPositiveOffsetCrossesMidnightForward() {
    assertEquals(LocalDate.parse("2026-12-21"), ShipmentDates.portDate(LATE, at("+02:00")));
  }

  @Test
  void aNegativeOffsetCrossesMidnightBackward() {
    assertEquals(LocalDate.parse("2026-12-20"), ShipmentDates.portDate(OffsetDateTime.parse("2026-12-21T01:00:00Z"), at("-05:00")));
  }

  @Test
  void aMissingOrUnreadableTimezoneMeansUtc() {
    assertEquals(LocalDate.parse("2026-12-20"), ShipmentDates.portDate(LATE, at(null)));
    assertEquals(LocalDate.parse("2026-12-20"), ShipmentDates.portDate(LATE, at("Europe/Amsterdam")));
    assertEquals(LocalDate.parse("2026-12-20"), ShipmentDates.portDate(LATE, null));
    assertEquals(LocalDate.parse("2026-12-20"), ShipmentDates.portDate(LATE, at("+19:00"))); // beyond what an offset can be
  }

  @Test
  void noInstantMeansNoDate() {
    assertNull(ShipmentDates.portDate(null, at("+02:00")));
  }
}
