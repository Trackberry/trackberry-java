package com.trackberry.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RetryingHttpClientTest {
  RetryingHttpClient client(double random) {
    return RetryingHttpClient.newRetryingBuilder(HttpClient.newHttpClient())
        .random(() -> random)
        .basePath("/api/v1")
        .idempotencyKeys(() -> "generated-key")
        .build();
  }

  @Test
  void backoffDoublesFromHalfASecondAndIsCappedAtThirtySeconds() {
    RetryingHttpClient top = client(0.999999);
    assertTrue(top.backoff(0).toMillis() >= 499 && top.backoff(0).toMillis() <= 500);
    assertTrue(top.backoff(1).toMillis() >= 999 && top.backoff(1).toMillis() <= 1000);
    assertTrue(top.backoff(2).toMillis() >= 1999 && top.backoff(2).toMillis() <= 2000);
    for (int attempt = 0; attempt < 64; attempt++) {
      assertTrue(top.backoff(attempt).compareTo(Duration.ofSeconds(30)) <= 0, "attempt " + attempt);
    }
    assertTrue(top.backoff(10).compareTo(Duration.ofSeconds(29)) > 0);
    assertEquals(Duration.ZERO, client(0).backoff(3));
  }

  String keyFor(String method, String path) throws Exception {
    HttpRequest request = HttpRequest.newBuilder(URI.create("https://trackberry.com" + path))
        .method(method, HttpRequest.BodyPublishers.noBody())
        .build();
    return client(0.5).prepare(request).headers().firstValue("Idempotency-Key").orElse(null);
  }

  @Test
  void everyWriteGetsAKeyExceptTheThreeWithTheirOwnHandling() throws Exception {
    assertEquals(null, keyFor("GET", "/api/v1/shipments"));
    assertEquals("generated-key", keyFor("POST", "/api/v1/shipments/shp_1/erp_export"));
    assertEquals("generated-key", keyFor("PATCH", "/api/v1/shipments/shp_1"));
    assertEquals("generated-key", keyFor("DELETE", "/api/v1/share_links/sl_1"));
    assertEquals("generated-key", keyFor("PUT", "/api/v1/shipments/shp_1/notes"));
    assertEquals("generated-key", keyFor("POST", "/api/v1/documents/doc_1/move"));
    // track_shipment, upload_document, simulate_shipment_event
    assertEquals(null, keyFor("POST", "/api/v1/shipments"));
    assertEquals(null, keyFor("POST", "/api/v1/shipments.json"));
    assertEquals(null, keyFor("POST", "/api/v1/documents"));
    assertEquals(null, keyFor("POST", "/api/v1/shipments/shp_1/simulations"));
  }

  @Test
  void retryAfterReadsSecondsAndHttpDates() {
    Clock clock = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
    assertEquals(Optional.of(Duration.ofSeconds(3)), RetryAfter.parse(headers("3"), clock));
    assertEquals(Optional.of(Duration.ofMillis(1500)), RetryAfter.parse(headers("1.5"), clock));
    assertEquals(Optional.of(Duration.ofSeconds(20)), RetryAfter.parse(headers("Fri, 04 Dec 2026 10:00:20 GMT"), clock));
    assertEquals(Optional.of(Duration.ZERO), RetryAfter.parse(headers("Fri, 04 Dec 2026 09:00:00 GMT"), clock));
    assertEquals(Optional.empty(), RetryAfter.parse(headers("soon"), clock));
    assertEquals(Optional.empty(), RetryAfter.parse(headers("-1"), clock));
  }

  static HttpHeaders headers(String retryAfter) {
    return HttpHeaders.of(Map.of("Retry-After", List.of(retryAfter)), (a, b) -> true);
  }
}
