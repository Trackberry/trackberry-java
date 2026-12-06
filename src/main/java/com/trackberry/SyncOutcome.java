package com.trackberry;

/** What an {@link ErpSync} call did with one item. */
public enum SyncOutcome {
  /** The item did not exist in Trackberry and was created. */
  CREATED,
  /** The item existed and was changed (a field patched, or an alias added). */
  UPDATED,
  /** The item existed and already matched, or there was nothing to do: no write was sent. */
  UNCHANGED,
  /** The item could not be synced; {@link SyncResult#getError()} says why. */
  FAILED
}
