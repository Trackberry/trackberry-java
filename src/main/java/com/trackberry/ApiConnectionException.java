package com.trackberry;

/**
 * The request got no answer after its retries: the connection failed or timed out. A write that
 * carried an {@code Idempotency-Key} can be sent again with the same key.
 */
public class ApiConnectionException extends TrackberryException {
  public ApiConnectionException(String message, Throwable cause) {
    super(message, 0, null, null, null, null, null, cause);
  }
}
