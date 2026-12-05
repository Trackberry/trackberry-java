package com.trackberry;

import java.net.http.HttpHeaders;

/** The token may not do this, for example a read-only token on a write (403). */
public class PermissionException extends TrackberryException {
  PermissionException(String m, int s, String t, String c, String p, HttpHeaders h, String b) {
    super(m, s, t, c, p, h, b, null);
  }
}
