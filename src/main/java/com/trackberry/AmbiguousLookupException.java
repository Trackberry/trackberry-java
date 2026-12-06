package com.trackberry;

import java.util.List;

/**
 * A lookup before an ERP sync write matched more than one product or company, so the SDK cannot
 * tell which one the ERP record belongs to and writes nothing. Resolve it in Trackberry (for a
 * product, an ERP number pair is only unique among active products, so a discontinued product can
 * share it with an active one), then sync again. {@link #getCode()} is {@code ambiguous_lookup};
 * {@link #getStatusCode()} is 0 because the API answered normally.
 */
public class AmbiguousLookupException extends TrackberryException {
  private final List<String> matchingIds;

  AmbiguousLookupException(String what, String key, List<String> matchingIds) {
    super(
        "More than one " + what + " matches " + key + " (" + String.join(", ", matchingIds) + "): nothing was written",
        0,
        null,
        "ambiguous_lookup",
        null,
        null,
        null,
        null);
    this.matchingIds = List.copyOf(matchingIds);
  }

  /** The ids of the products or companies the lookup matched. */
  public List<String> getMatchingIds() {
    return matchingIds;
  }
}
