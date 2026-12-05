package com.trackberry.webhooks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.trackberry.client.ApiClient;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies a webhook delivery, as the Standard Webhooks scheme Trackberry signs with: the {@code
 * webhook-signature} header holds one or more space-separated {@code v1,<base64>} signatures, each
 * an HMAC-SHA256, keyed with the base64-decoded secret after {@code whsec_}, of {@code
 * "<webhook-id>.<webhook-timestamp>.<body>"}.
 *
 * <pre>{@code
 * WebhookEvent event = Webhook.verify(rawBody, headers, System.getenv("TRACKBERRY_WEBHOOK_SECRET"));
 * if (event.getType().equals("shipment.erp_ready")) {
 *   ShipmentErpReadyRequest ready = event.as(ShipmentErpReadyRequest.class);
 * }
 * }</pre>
 *
 * <p>Pass the body exactly as received: parsing and re-serializing it changes the bytes and the
 * signature no longer matches.
 */
public final class Webhook {
  /** How far a delivery's timestamp may be from now, by default. */
  public static final Duration DEFAULT_TOLERANCE = Duration.ofMinutes(5);

  private static final String SECRET_PREFIX = "whsec_";
  private static final ObjectMapper MAPPER = ApiClient.createDefaultObjectMapper();

  private Webhook() {}

  /** Verifies with the default tolerance of 5 minutes. */
  public static WebhookEvent verify(String payload, Map<String, String> headers, String secret) {
    return verify(payload, headers, secret, DEFAULT_TOLERANCE);
  }

  /**
   * Verifies a delivery and returns its event.
   *
   * @param payload the raw request body
   * @param headers the request headers; names are matched ignoring case
   * @param secret the endpoint's signing secret ({@code whsec_...})
   * @param tolerance how far {@code webhook-timestamp} may be from now, either way
   * @throws WebhookVerificationException when a header is missing, the timestamp is outside the
   *     tolerance, or no signature matches
   */
  public static WebhookEvent verify(
      String payload, Map<String, String> headers, String secret, Duration tolerance) {
    return verify(payload, headers, secret, tolerance, Clock.systemUTC());
  }

  /** Verifies the raw body bytes, with the default tolerance of 5 minutes. */
  public static WebhookEvent verify(byte[] payload, Map<String, String> headers, String secret) {
    return verify(payload, headers, secret, DEFAULT_TOLERANCE);
  }

  /** Verifies the raw body bytes: safest, since no charset decoding can change them. */
  public static WebhookEvent verify(
      byte[] payload, Map<String, String> headers, String secret, Duration tolerance) {
    return verify(payload, headers, secret, tolerance, Clock.systemUTC());
  }

  static WebhookEvent verify(
      String payload, Map<String, String> headers, String secret, Duration tolerance, Clock clock) {
    Objects.requireNonNull(payload, "payload");
    return verify(payload.getBytes(StandardCharsets.UTF_8), headers, secret, tolerance, clock);
  }

  static WebhookEvent verify(
      byte[] payload, Map<String, String> headers, String secret, Duration tolerance, Clock clock) {
    Objects.requireNonNull(payload, "payload");
    Objects.requireNonNull(headers, "headers");
    String id = header(headers, "webhook-id");
    String timestamp = header(headers, "webhook-timestamp");
    String signatures = header(headers, "webhook-signature");
    verifySignature(payload, id, timestamp, signatures, secret, tolerance, clock);
    return parse(new String(payload, StandardCharsets.UTF_8));
  }

  /**
   * Checks a delivery from its three header values, without parsing the body.
   *
   * @throws WebhookVerificationException when it does not verify
   */
  public static void verifySignature(
      String payload, String id, String timestamp, String signatures, String secret, Duration tolerance) {
    Objects.requireNonNull(payload, "payload");
    verifySignature(
        payload.getBytes(StandardCharsets.UTF_8), id, timestamp, signatures, secret, tolerance, Clock.systemUTC());
  }

  static void verifySignature(
      byte[] payload,
      String id,
      String timestamp,
      String signatures,
      String secret,
      Duration tolerance,
      Clock clock) {
    Objects.requireNonNull(payload, "payload");
    Objects.requireNonNull(tolerance, "tolerance");
    if (id == null || id.isEmpty()) throw new WebhookVerificationException("Missing the webhook-id header");
    if (timestamp == null || timestamp.isEmpty()) {
      throw new WebhookVerificationException("Missing the webhook-timestamp header");
    }
    if (signatures == null || signatures.isEmpty()) {
      throw new WebhookVerificationException("Missing the webhook-signature header");
    }
    long seconds;
    try {
      seconds = Long.parseLong(timestamp.trim());
    } catch (NumberFormatException e) {
      throw new WebhookVerificationException("webhook-timestamp is not a number of seconds");
    }
    boolean inTolerance;
    try {
      Duration skew = Duration.between(Instant.ofEpochSecond(seconds), clock.instant()).abs();
      inTolerance = skew.compareTo(tolerance) <= 0;
    } catch (DateTimeException | ArithmeticException outOfRange) {
      inTolerance = false;
    }
    if (!inTolerance) {
      throw new WebhookVerificationException("webhook-timestamp is outside the tolerance of " + tolerance);
    }

    byte[] expected =
        signature(secret, id, timestamp.trim(), payload).getBytes(StandardCharsets.US_ASCII);
    for (String candidate : signatures.trim().split(" +")) {
      if (candidate.startsWith("v1,")
          && MessageDigest.isEqual(expected, candidate.getBytes(StandardCharsets.US_ASCII))) {
        return;
      }
    }
    throw new WebhookVerificationException("No webhook-signature matches");
  }

  /**
   * The {@code v1,<base64>} signature of a delivery: what Trackberry sends in {@code
   * webhook-signature}. Useful to sign a delivery in a test.
   */
  public static String signature(String secret, String id, String timestamp, String payload) {
    return signature(secret, id, timestamp, payload.getBytes(StandardCharsets.UTF_8));
  }

  /** {@link #signature(String, String, String, String)} over the raw body bytes. */
  public static String signature(String secret, String id, String timestamp, byte[] payload) {
    Objects.requireNonNull(secret, "secret");
    Objects.requireNonNull(payload, "payload");
    String encoded = secret.startsWith(SECRET_PREFIX) ? secret.substring(SECRET_PREFIX.length()) : secret;
    byte[] key;
    try {
      key = Base64.getDecoder().decode(encoded);
    } catch (IllegalArgumentException e) {
      throw new WebhookVerificationException("The secret is not whsec_ followed by base64");
    }
    if (key.length == 0) throw new WebhookVerificationException("The secret is empty");
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
      mac.update((id + "." + timestamp + ".").getBytes(StandardCharsets.UTF_8));
      byte[] digest = mac.doFinal(payload);
      return "v1," + Base64.getEncoder().encodeToString(digest);
    } catch (NoSuchAlgorithmException | InvalidKeyException e) {
      throw new IllegalStateException("HmacSHA256 is not available", e);
    }
  }

  /** Reads an event without verifying it: only for a body already verified. */
  public static WebhookEvent parse(String payload) {
    try {
      JsonNode root = MAPPER.readTree(payload);
      if (root == null || !root.isObject()) {
        throw new WebhookVerificationException("The body is not a JSON object");
      }
      return new WebhookEvent(root, MAPPER);
    } catch (WebhookVerificationException e) {
      throw e;
    } catch (Exception e) {
      throw new WebhookVerificationException("The body is not JSON: " + e.getMessage());
    }
  }

  private static String header(Map<String, String> headers, String name) {
    String exact = headers.get(name);
    if (exact != null) return exact;
    for (Map.Entry<String, String> entry : headers.entrySet()) {
      if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) return entry.getValue();
    }
    return null;
  }
}
