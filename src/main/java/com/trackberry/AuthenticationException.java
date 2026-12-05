package com.trackberry;

import java.net.http.HttpHeaders;

/** The token is missing, malformed or revoked (401). */
public class AuthenticationException extends TrackberryException {
  AuthenticationException(String m, int s, String t, String c, String p, HttpHeaders h, String b) {
    super(m, s, t, c, p, h, b, null);
  }
}
