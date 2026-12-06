package com.trackberry;

/**
 * An item given to {@link ErpSync} is not valid, found before anything was sent (no HTTP request
 * was made for it): for example a product with neither a SKU nor both ERP numbers. {@link
 * #getCode()} is {@code invalid_sync_item}; {@link #getStatusCode()} is 0.
 */
public class SyncValidationException extends TrackberryException {
  SyncValidationException(String message) {
    super(message, 0, null, "invalid_sync_item", null, null, null, null);
  }
}
