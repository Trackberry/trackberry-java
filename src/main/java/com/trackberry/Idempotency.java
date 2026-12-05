package com.trackberry;

import com.trackberry.client.ApiResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What an answer says about its {@code Idempotency-Key}. Call the generated {@code ...WithHttpInfo}
 * variant of a write to get its headers:
 *
 * <pre>{@code
 * ApiResponse<ErpExport> response = trackberry.shipmentActions().recordErpExportWithHttpInfo(request);
 * if (Idempotency.isReplayed(response)) { ... the first request already did it ... }
 * }</pre>
 *
 * <p>{@code track_shipment}, {@code upload_document} and {@code simulate_shipment_event} keep their
 * own key handling and never send these headers: do not rely on them there.
 */
public final class Idempotency {
  private Idempotency() {}

  /** True when the API answered with the stored response of an earlier request with the same key. */
  public static boolean isReplayed(ApiResponse<?> response) {
    return header(response.getHeaders(), "Idempotent-Replayed").map("true"::equalsIgnoreCase).orElse(false);
  }

  /** With a replayed answer, the {@code X-Request-Id} of the request that did the work. */
  public static Optional<String> originalRequestId(ApiResponse<?> response) {
    return header(response.getHeaders(), "Original-Request-Id");
  }

  /** The {@code X-Request-Id} of this answer. */
  public static Optional<String> requestId(ApiResponse<?> response) {
    return header(response.getHeaders(), "X-Request-Id");
  }

  private static Optional<String> header(Map<String, List<String>> headers, String name) {
    if (headers == null) return Optional.empty();
    for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
      if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name) && !entry.getValue().isEmpty()) {
        return Optional.of(entry.getValue().get(0));
      }
    }
    return Optional.empty();
  }
}
