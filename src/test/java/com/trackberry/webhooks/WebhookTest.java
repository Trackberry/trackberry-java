package com.trackberry.webhooks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.trackberry.client.model.ShipmentErpReadyRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebhookTest {
  // The vector Webhooks::Signer is tested against in the trackberry repository
  // (test/services/webhooks/signer_test.rb), which is the Standard Webhooks test vector.
  static final String SECRET = "whsec_MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw";
  static final String ID = "msg_p5jXN8AQM9LWM0D4loKWxJek";
  static final long TIMESTAMP = 1_614_265_330L;
  static final String PAYLOAD = "{\"test\": 2432232314}";
  static final String SIGNATURE = "v1,g0hM9SsE+OTPJTGt/tmIKtSyZlE3uFJELVlNIOLJ1OE=";

  static final Clock AT_TIMESTAMP = Clock.fixed(Instant.ofEpochSecond(TIMESTAMP), ZoneOffset.UTC);

  static Map<String, String> headers(String signature) {
    Map<String, String> headers = new HashMap<>();
    headers.put("webhook-id", ID);
    headers.put("webhook-timestamp", Long.toString(TIMESTAMP));
    headers.put("webhook-signature", signature);
    return headers;
  }

  @Test
  void signsLikeWebhooksSigner() {
    assertEquals(SIGNATURE, Webhook.signature(SECRET, ID, Long.toString(TIMESTAMP), PAYLOAD));
  }

  @Test
  void verifiesRawBytesAndASecretWithoutThePrefix() {
    byte[] bytes = PAYLOAD.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    assertEquals(SIGNATURE, Webhook.signature(SECRET, ID, Long.toString(TIMESTAMP), bytes));
    Webhook.verify(bytes, headers(SIGNATURE), SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP);
    Webhook.verify(PAYLOAD, headers(SIGNATURE), SECRET.substring("whsec_".length()), Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP);
  }

  @Test
  void verifiesTheVector() {
    WebhookEvent event = Webhook.verify(PAYLOAD, headers(SIGNATURE), SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP);
    assertEquals(2432232314L, event.getJson().path("test").asLong());
  }

  @Test
  void headerNamesAreMatchedIgnoringCase() {
    Map<String, String> headers = new HashMap<>();
    headers.put("Webhook-Id", ID);
    headers.put("WEBHOOK-TIMESTAMP", Long.toString(TIMESTAMP));
    headers.put("Webhook-Signature", SIGNATURE);
    Webhook.verify(PAYLOAD, headers, SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP);
  }

  @Test
  void acceptsAnyMatchingSignatureOfSeveral() {
    String rotated = "v1,bm90IHRoZSByaWdodCBzaWduYXR1cmUgYXQgYWxsIQ== v2,whatever " + SIGNATURE;
    Webhook.verify(PAYLOAD, headers(rotated), SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP);
  }

  @Test
  void refusesAChangedBodyIdTimestampOrSecret() {
    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify("{\"test\": 2432232315}", headers(SIGNATURE), SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));

    Map<String, String> otherId = headers(SIGNATURE);
    otherId.put("webhook-id", "msg_other");
    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify(PAYLOAD, otherId, SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));

    Map<String, String> otherTimestamp = headers(SIGNATURE);
    otherTimestamp.put("webhook-timestamp", Long.toString(TIMESTAMP + 1));
    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify(PAYLOAD, otherTimestamp, SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));

    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify(PAYLOAD, headers(SIGNATURE), "whsec_" + "QUJDREVGR0hJSktMTU5PUA==", Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));
  }

  @Test
  void refusesATimestampOutsideTheTolerance() {
    Clock late = Clock.fixed(Instant.ofEpochSecond(TIMESTAMP + 301), ZoneOffset.UTC);
    Clock early = Clock.fixed(Instant.ofEpochSecond(TIMESTAMP - 301), ZoneOffset.UTC);
    Clock justInTime = Clock.fixed(Instant.ofEpochSecond(TIMESTAMP + 300), ZoneOffset.UTC);

    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify(PAYLOAD, headers(SIGNATURE), SECRET, Webhook.DEFAULT_TOLERANCE, late));
    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify(PAYLOAD, headers(SIGNATURE), SECRET, Webhook.DEFAULT_TOLERANCE, early));
    Webhook.verify(PAYLOAD, headers(SIGNATURE), SECRET, Webhook.DEFAULT_TOLERANCE, justInTime);
    Webhook.verify(PAYLOAD, headers(SIGNATURE), SECRET, Duration.ofMinutes(10), late);
    // The public overload uses the real clock, years after the vector's timestamp.
    assertThrows(WebhookVerificationException.class, () -> Webhook.verify(PAYLOAD, headers(SIGNATURE), SECRET));
  }

  @Test
  void refusesMissingOrMalformedHeaders() {
    for (String name : new String[] {"webhook-id", "webhook-timestamp", "webhook-signature"}) {
      Map<String, String> missing = headers(SIGNATURE);
      missing.remove(name);
      WebhookVerificationException e = assertThrows(WebhookVerificationException.class,
          () -> Webhook.verify(PAYLOAD, missing, SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));
      assertTrue(e.getMessage().contains(name), e.getMessage());
    }
    for (String extreme : new String[] {"99999999999999999", "-99999999999999999", "9223372036854775807"}) {
      Map<String, String> outOfRange = headers(SIGNATURE);
      outOfRange.put("webhook-timestamp", extreme);
      assertThrows(WebhookVerificationException.class,
          () -> Webhook.verify(PAYLOAD, outOfRange, SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));
    }
    Map<String, String> notANumber = headers(SIGNATURE);
    notANumber.put("webhook-timestamp", "yesterday");
    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify(PAYLOAD, notANumber, SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));
    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify(PAYLOAD, headers("v1,"), SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));
    assertThrows(WebhookVerificationException.class,
        () -> Webhook.verify(PAYLOAD, headers(SIGNATURE), "whsec_not base64!", Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP));
  }

  @Test
  void returnsTheEventTypedByItsType() {
    String body = "{\"id\":\"evt_1\",\"type\":\"shipment.erp_ready\",\"created_at\":\"2026-12-04T10:00:00Z\","
        + "\"api_version\":\"2026-10-01\",\"livemode\":false,"
        + "\"data\":{\"object\":{\"object\":\"shipment\",\"id\":\"shp_1\"},\"previous_attributes\":{},"
        + "\"erp\":{\"status\":\"ready\"}}}";
    String timestamp = Long.toString(TIMESTAMP);
    Map<String, String> headers = headers(Webhook.signature(SECRET, ID, timestamp, body));

    WebhookEvent event = Webhook.verify(body, headers, SECRET, Webhook.DEFAULT_TOLERANCE, AT_TIMESTAMP);

    assertEquals("evt_1", event.getId());
    assertEquals("shipment.erp_ready", event.getType());
    assertEquals("2026-10-01", event.getApiVersion());
    assertEquals(Instant.parse("2026-12-04T10:00:00Z"), event.getCreatedAt().toInstant());
    assertTrue(event.isSandbox());
    assertFalse(event.isLivemode());
    assertFalse(event.isTest());
    ShipmentErpReadyRequest ready = assertInstanceOf(ShipmentErpReadyRequest.class, event.typed().orElseThrow());
    assertEquals("shp_1", ready.getData().getObject().getId());
    assertEquals("shp_1", event.as(ShipmentErpReadyRequest.class).getData().getObject().getId());
  }

  @Test
  void anEventTypeThisReleaseDoesNotKnowStaysJson() {
    String body = "{\"id\":\"evt_2\",\"type\":\"shipment.something_new\",\"livemode\":true,\"data\":{}}";
    WebhookEvent event = Webhook.parse(body);
    assertTrue(event.typed().isEmpty());
    assertTrue(event.isLivemode());
    // A request body model shares the naming scheme but is not an event.
    assertEquals(null, WebhookEvent.modelClass("record.erp_export"));
    assertEquals(ShipmentErpReadyRequest.class, WebhookEvent.modelClass("shipment.erp_ready"));
  }
}
