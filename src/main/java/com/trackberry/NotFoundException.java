package com.trackberry;

import java.net.http.HttpHeaders;

/** The object does not exist or belongs to another organization (404). */
public class NotFoundException extends TrackberryException {
  NotFoundException(String m, int s, String t, String c, String p, HttpHeaders h, String b) {
    super(m, s, t, c, p, h, b, null);
  }
}
