package com.trackberry;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.trackberry.http.RetryAfter;
import java.net.http.HttpHeaders;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * A request the API answered with a status outside 2xx, or that never got an answer.
 *
 * <p>Every error the API returns has the same body, {@code {"error": {"type", "code", "message",
 * "param"}}}. Branch on {@link #getCode()}; show {@link #getMessage()} to people. The subclass
 * follows {@code type}: {@link AuthenticationException}, {@link PermissionException}, {@link
 * NotFoundException}, {@link InvalidRequestException}, {@link RateLimitException}. A request that
 * could not reach the API after its retries is an {@link ApiConnectionException}.
 *
 * <p>Unchecked, so it passes through the generated API methods unchanged.
 */
public class TrackberryException extends RuntimeException {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final int statusCode;
  private final String type;
  private final String code;
  private final String param;
  private final String requestId;
  private final Duration retryAfter;
  private final HttpHeaders headers;
  private final String body;

  protected TrackberryException(
      String message,
      int statusCode,
      String type,
      String code,
      String param,
      HttpHeaders headers,
      String body,
      Throwable cause) {
    super(message, cause);
    this.statusCode = statusCode;
    this.type = type;
    this.code = code;
    this.param = param;
    this.headers = headers == null ? HttpHeaders.of(java.util.Map.of(), (a, b) -> true) : headers;
    this.body = body;
    this.requestId = this.headers.firstValue("X-Request-Id").orElse(null);
    this.retryAfter = RetryAfter.parse(this.headers).orElse(null);
  }

  /**
   * Converts the generated client's checked {@code ApiException}: an I/O failure becomes an {@link
   * ApiConnectionException}; anything else (an answer that could not be read, a required argument
   * missing before anything was sent) keeps status 0, since no error answer came from the API.
   */
  public static TrackberryException fromApiException(com.trackberry.client.ApiException e) {
    if (e.getCause() instanceof java.io.IOException) {
      return new ApiConnectionException(e.getCause().getMessage(), e.getCause());
    }
    return new TrackberryException(e.getMessage(), 0, null, null, null, null, null, e);
  }

  /**
   * Builds the exception for an answer outside 2xx, picking the subclass by the error's {@code
   * type} (or, when the body is not the API's error body, by the status code).
   */
  public static TrackberryException fromResponse(int statusCode, HttpHeaders headers, byte[] body) {
    String text = body == null ? "" : new String(body, StandardCharsets.UTF_8);
    String type = null;
    String code = null;
    String message = null;
    String param = null;
    try {
      JsonNode error = MAPPER.readTree(text).path("error");
      if (error.isObject()) {
        type = textOrNull(error.get("type"));
        code = textOrNull(error.get("code"));
        message = textOrNull(error.get("message"));
        param = textOrNull(error.get("param"));
      }
    } catch (Exception notJson) {
      // A proxy's HTML page, an empty body: keep the status and the raw body.
    }
    if (message == null) {
      message = "HTTP " + statusCode + (text.isBlank() ? "" : ": " + abbreviate(text));
    }
    if (type == null) {
      type = typeForStatus(statusCode);
    }
    switch (type == null ? "" : type) {
      case "authentication_error":
        return new AuthenticationException(message, statusCode, type, code, param, headers, text);
      case "permission_error":
        return new PermissionException(message, statusCode, type, code, param, headers, text);
      case "not_found_error":
        return new NotFoundException(message, statusCode, type, code, param, headers, text);
      case "invalid_request_error":
        return new InvalidRequestException(message, statusCode, type, code, param, headers, text);
      case "rate_limit_error":
        return new RateLimitException(message, statusCode, type, code, param, headers, text);
      default:
        return new TrackberryException(message, statusCode, type, code, param, headers, text, null);
    }
  }

  private static String typeForStatus(int statusCode) {
    switch (statusCode) {
      case 400:
      case 409:
      case 422:
        return "invalid_request_error";
      case 401:
        return "authentication_error";
      case 403:
        return "permission_error";
      case 404:
        return "not_found_error";
      case 429:
        return "rate_limit_error";
      default:
        return null;
    }
  }

  private static String textOrNull(JsonNode node) {
    return node == null || node.isNull() ? null : node.asText();
  }

  private static String abbreviate(String text) {
    String flat = text.strip().replaceAll("\\s+", " ");
    return flat.length() > 200 ? flat.substring(0, 200) + "..." : flat;
  }

  /** The HTTP status, or 0 when no answer arrived. */
  public int getStatusCode() {
    return statusCode;
  }

  /** The broad class of the error ({@code invalid_request_error}, ...), or null. */
  public String getType() {
    return type;
  }

  /**
   * The specific error ({@code resource_missing}, {@code idempotency_key_reused}, ...), kept as a
   * string so a code added to the API after this release still reads. Null when the body was not
   * the API's error body.
   */
  public String getCode() {
    return code;
  }

  /** The parameter or header the error is about, or null. */
  public String getParam() {
    return param;
  }

  /** {@code X-Request-Id}: quote it to support. Null when no answer arrived. */
  public String getRequestId() {
    return requestId;
  }

  /** {@code Retry-After}, when the answer carried it. */
  public Duration getRetryAfter() {
    return retryAfter;
  }

  /**
   * {@code Location}: with {@code idempotency_response_too_large}, the object the first request
   * made, when its response named one. Read it instead of retrying.
   */
  public Optional<String> getLocation() {
    return headers.firstValue("Location");
  }

  /** The answer's headers (empty when no answer arrived). */
  public HttpHeaders getHeaders() {
    return headers;
  }

  /** The answer's raw body, or null. */
  public String getBody() {
    return body;
  }

  @Override
  public String toString() {
    StringBuilder out = new StringBuilder(getClass().getName()).append(": ");
    if (statusCode != 0) out.append(statusCode).append(' ');
    if (code != null) out.append(code).append(' ');
    out.append(getMessage());
    if (param != null) out.append(" (param ").append(param).append(')');
    if (requestId != null) out.append(" [request ").append(requestId).append(']');
    return out.toString();
  }
}
