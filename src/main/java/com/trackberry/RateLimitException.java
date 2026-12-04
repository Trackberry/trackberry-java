package com.trackberry;

import java.net.http.HttpHeaders;

/** Too many requests (429), still so after the retries. {@link #getRetryAfter()} says how long to wait. */
public class RateLimitException extends TrackberryException {
  RateLimitException(String m, int s, String t, String c, String p, HttpHeaders h, String b) {
    super(m, s, t, c, p, h, b, null);
  }
}
