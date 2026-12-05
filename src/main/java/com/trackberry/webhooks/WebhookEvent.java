package com.trackberry.webhooks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Optional;

/**
 * A verified webhook event. The common fields are read here; {@link #typed()} or {@link #as(Class)}
 * gives the generated model of its {@code type} ({@code shipment.erp_ready} is {@code
 * ShipmentErpReadyRequest}, named after the webhook's operation).
 */
public final class WebhookEvent {
  private static final String MODEL_PACKAGE = "com.trackberry.client.model.";

  private final JsonNode json;
  private final ObjectMapper mapper;

  WebhookEvent(JsonNode json, ObjectMapper mapper) {
    this.json = json;
    this.mapper = mapper;
  }

  /** The event id ({@code evt_...}), the same on every retry: use it to drop duplicates. */
  public String getId() {
    return text("id");
  }

  /** {@code shipment.erp_ready}, {@code alert.created}, ... */
  public String getType() {
    return text("type");
  }

  public OffsetDateTime getCreatedAt() {
    String value = text("created_at");
    return value == null ? null : OffsetDateTime.parse(value);
  }

  /** The API version the payload is rendered in (the organization's pinned version). */
  public String getApiVersion() {
    return text("api_version");
  }

  /** False for an event of an ERP sandbox organization. */
  public boolean isLivemode() {
    return json.path("livemode").asBoolean(true);
  }

  /** True for an event of an ERP sandbox organization. */
  public boolean isSandbox() {
    return !isLivemode();
  }

  /** True only for a test event sent by hand. */
  public boolean isTest() {
    return json.path("test").asBoolean(false);
  }

  /** {@code data}, as JSON. */
  public JsonNode getData() {
    return json.path("data");
  }

  /** The whole event, as JSON. */
  public JsonNode getJson() {
    return json;
  }

  /** The event read as a generated model. */
  public <T> T as(Class<T> modelClass) {
    try {
      return mapper.treeToValue(json, modelClass);
    } catch (Exception e) {
      throw new IllegalArgumentException("Cannot read a " + getType() + " event as " + modelClass.getSimpleName(), e);
    }
  }

  /**
   * The event read as the generated model of its type, or empty for a type this release does not
   * know (added to the API since): read it with {@link #getJson()}.
   */
  public Optional<Object> typed() {
    Class<?> modelClass = modelClass(getType());
    return modelClass == null ? Optional.empty() : Optional.of(as(modelClass));
  }

  static Class<?> modelClass(String type) {
    if (type == null || !type.matches("[a-z0-9_.]+")) return null;
    StringBuilder name = new StringBuilder();
    for (String part : type.split("[._]")) {
      if (part.isEmpty()) continue;
      name.append(part.substring(0, 1).toUpperCase(Locale.ROOT)).append(part.substring(1));
    }
    try {
      Class<?> candidate = Class.forName(MODEL_PACKAGE + name + "Request");
      // Only an event model: request bodies share the naming but carry no livemode.
      candidate.getMethod("getLivemode");
      return candidate;
    } catch (ClassNotFoundException | NoSuchMethodException unknown) {
      return null;
    }
  }

  private String text(String field) {
    JsonNode node = json.get(field);
    return node == null || node.isNull() ? null : node.asText();
  }

  @Override
  public String toString() {
    return "WebhookEvent[" + getType() + " " + getId() + "]";
  }
}
