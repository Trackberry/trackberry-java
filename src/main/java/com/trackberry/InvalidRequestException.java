package com.trackberry;

import java.net.http.HttpHeaders;

/**
 * The request cannot be done as sent (400, 409, 422): a bad parameter, a state that forbids it,
 * or an {@code Idempotency-Key} reused with another request ({@code idempotency_key_reused}) or
 * whose first response was too large to keep ({@code idempotency_response_too_large}, see
 * {@link #getLocation()}).
 */
public class InvalidRequestException extends TrackberryException {
  InvalidRequestException(String m, int s, String t, String c, String p, HttpHeaders h, String b) {
    super(m, s, t, c, p, h, b, null);
  }
}
