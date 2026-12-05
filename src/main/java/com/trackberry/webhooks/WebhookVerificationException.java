package com.trackberry.webhooks;

/** A webhook delivery that did not verify: reject it (answer 400) and do not act on it. */
public class WebhookVerificationException extends RuntimeException {
  public WebhookVerificationException(String message) {
    super(message);
  }
}
