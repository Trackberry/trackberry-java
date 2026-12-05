/*
 * Trackberry API
 * The Trackberry API gives a customer's own scripts, BI tools, ERPs and coding agents access to the shipments of one organization: shipment details, containers, tracking events, ETA history, demurrage and detention clocks, open monitoring alerts, document checks, documents, the data extracted from documents, and packing lists with pallets and lines.  It is **mostly read-only**: most endpoints are a `GET`. The writes include creating and revoking a customer's tracking link (`create_shipment_share_link`, `revoke_share_link`), uploading a document for extraction (`upload_document`), filing, moving, replacing, restoring, recategorizing, reparsing and deleting a document (`set_document_relevance`, `move_document`, `replace_document`, `restore_document`, `recategorize_document`, `reparse_document`, `delete_document`), pre-allocating boxes to a customer (`create_packing_line_preallocation`, `update_preallocation`, `delete_preallocation`), writing a shipment's notes (`append_shipment_note`, `replace_shipment_notes`), correcting a shipment's low-risk fields (`update_shipment`) and adding or removing warehouse closures (`create_warehouse_closure`, `delete_warehouse_closure`), among others. Every endpoint that is not a `GET` is a write and needs a token with the `write` scope (a 403 `insufficient_scope` otherwise), an ERP sandbox's `simulate_shipment_event` included. It sends no CORS headers (it is for servers and scripts, not browsers). To be called when something changes instead of polling, set up signed webhooks: the events and their payloads are under `webhooks` below, and the guide is at /learn/docs/guides/webhooks.  ## When to use which endpoint  - Find shipments: `list_shipments` (filter by text, status, label, archived flag, creation time or ETA). - Everything about one shipment: `get_shipment`, then `get_shipment_timeline` for tracking events and ETA   revisions, `get_shipment_map` for the route, vessel position and track to draw on a map, `get_shipment_free_time` for demurrage and detention, `list_shipment_documents` and   `list_shipment_packing_lists` for paperwork. - One document: `get_document` for its details, `get_document_data` for the data extracted from it and   `download_document_file` to download the file itself. - Turn a loading sheet, packing list, invoice or bill of lading into data, tracked or not: `upload_document`,   then `get_document_data` once `get_document` says `data_available` is true (or wait for the `document.processed` webhook). - Suppliers, forwarders and customers: `list_companies` (search by name or any spelling) and `get_company`;   pass a company id as `supplier`, `forwarder` or `customer` to `list_shipments`. - What needs attention now: `list_alerts` (open monitoring alerts), `list_checks` (failed and warning   document checks) and `list_free_time_at_risk` (containers close to or past their free time). - Give one of your customers a tracking link for a shipment: `create_shipment_share_link` (send the   customer's own order number as `customer_reference`; asking again for the same one returns the same   link). List a shipment's links with `list_shipment_share_links`, read one with `get_share_link` and   switch one off with `revoke_share_link`. - Set boxes aside for a customer: `list_shipment_preallocations` to see what is taken (and   `preallocated_boxes` on each line of `list_shipment_packing_lists` to see what is free), then   `create_packing_line_preallocation`, `update_preallocation` and `delete_preallocation`. - Correct a shipment's reference, ERP reference, consignor, delivery place, dates, load type or forwarder details:   `update_shipment`; the answer lists what changed. - Tell Trackberry the warehouse is shut (or open against its calendar): `create_warehouse_closure`, undone   with `delete_warehouse_closure`; read them with `list_warehouse_closures`. - Leave a note on a shipment: `append_shipment_note` adds a paragraph and never overwrites a colleague's   text; `replace_shipment_notes` replaces the whole text. - Which organization and API version a token is bound to: `get_organization`. - Load data into Power BI, Excel or another BI tool: `list_feed_shipments`, `list_feed_events` and   `list_feed_kpis` return whole flat tables (see \"BI feeds\" below).  ## Authentication  Send a token in the `Authorization` header: `Authorization: Bearer tb_...`. A token is `tb_` followed by 40 letters and digits. A member of the organization creates it under Settings, API & webhooks, and it is shown once. A token belongs to one user and one organization and can read what that user can read in that organization. A token has the `read` scope, or `read` and `write`; `write` is chosen at creation and lets it call every endpoint that is not a `GET` (the writes, an ERP sandbox's simulations included), and only while its owner is not a read-only member. It expires after 30 days, 90 days, 1 year or never (chosen at creation), stops working when revoked, and stops working when the user leaves the organization. The organization is implied by the token: there is no organization slug in any URL. The only endpoint that needs no token is `get_openapi_document`.  ## Versioning  The API is versioned. A version is named after its release day, for example `2026-10-01`, and this document describes the latest one (`info.version`). An organization is pinned to the latest version on its first request that has no `Trackberry-Version` header, and every later response has that shape until an organization admin moves the pin forward in settings. To try another published version, send `Trackberry-Version: <version>` on a request: it applies to that request only and does not change the pin. An unknown version is a 400 with code `invalid_version`. Responses carry a `Trackberry-Version` header with the version they were built for.  Additive changes never create a new version: new endpoints, new fields, new optional parameters and new values in a documented enum are added to every version. **Clients must ignore unknown fields** (every object here sets `additionalProperties: true`) and should not fail on an enum value they do not know. Removing or renaming a field, changing a type, unit or meaning, or changing a default filter is a breaking change and only ever ships as a new version.  ## IDs  Object ids are strings shaped `<prefix>_<integer>`, for example `shp_812`. The prefix names the kind of object: `org` organization, `tok` API token, `shp` shipment, `ctr` container, `lbl` label, `leg` shipment leg, `evt` tracking event, `eta` ETA revision, `alr` monitoring alert, `chk` shipment check, `doc` document, `pkl` packing list, `plt` pallet, `pln` packing line, `shl` customer link, `pre` pre-allocation, `whs` warehouse, `wcl` warehouse closure. Treat ids as opaque and pass them back exactly as received. An id with the wrong prefix or from another organization in a path is a 404; a malformed id given as a query parameter is a 400.  ## Lists and paging  List endpoints return `{ \"object\": \"list\", \"data\": [...], \"has_more\": boolean }`. Lists that can grow (`list_shipments`, `list_alerts`, `list_checks`, `list_companies`, `list_shipment_share_links`) are ordered by id, newest first, and use keyset paging: `limit` (1 to 100, default 25) and `starting_after`, the `id` of the last item of the previous page. Keep paging while `has_more` is true. Items that arrive while you page cause no gaps and no repeats. Lists bounded by one shipment or one population (documents, packing lists, free time at risk) are not paged and always have `has_more: false`. Filters that take several values take them as one comma-separated value, for example `status=in_transit,arrived`.  ## Formats  Timestamps are UTC ISO 8601 with a `Z` suffix (`2026-09-29T14:03:00Z`); the only exception is `occurred_at_local`, which keeps the local offset of the place the event happened. Calendar days are `YYYY-MM-DD`. Query parameters that take a time accept either a full date-time or a bare date (midnight UTC). Weights are kilograms, temperatures are degrees Celsius, statuses are lowercase snake_case strings. A field with no value is always present and `null`, never omitted; empty lists are `[]`. A path may end in `.json`; any other extension is a 404, except on the three BI feeds, which also take `.csv`. Unknown query parameters are ignored.  ## BI feeds  `list_feed_shipments`, `list_feed_events` and `list_feed_kpis` (paths under `/feed`) return a whole table in one response instead of a paged list, as CSV (`.csv`) or JSON (`.json`, the default). They use the same Bearer token, so Power BI's Web connector can call them with an `Authorization` header and refresh on a schedule. Column names are `snake_case` and stable; new columns are only ever added at the end. In JSON the body is `{ \"object\": \"feed\", \"name\", \"columns\", \"data\" }`, `data` being one flat object per row. In CSV the first line is the header. Dates are ISO 8601; empty cells are `null` in JSON. The response is streamed, so large organizations are fine. A CSV cell that would run as a formula in a spreadsheet (it starts with `=`, `+`, `-` or `@`, the full-width forms included) is written with a leading apostrophe, and line breaks inside a cell become spaces. CSV starts with a UTF-8 byte order mark. Prefer JSON for Power BI: numbers arrive typed and no locale can misread a decimal point. The token goes in the header only: a token in a URL would end up in logs and browser history.  Feeds are heavy, so each organization runs one at a time (a second request while one is running is a 429 with code `feed_in_progress` and a `Retry-After` header) and a token may request at most 6 feeds a minute. A failure while a feed is streaming ends the connection abnormally, which a client sees as an error and not as a short table. Power BI ignores columns added later until its query is edited.  ## Errors  Every error has the same body, `{ \"error\": { \"type\", \"code\", \"message\", \"param\" } }`, with `param` naming the offending parameter or header when there is one and `null` otherwise. Branch on `code`, show `message` to people. Requests with a body send it as JSON with `Content-Type: application/json` (`create_shipment_share_link`, `create_packing_line_preallocation`, `update_preallocation`, `append_shipment_note`, `replace_shipment_notes`, `update_shipment`, `create_warehouse_closure`, `set_document_relevance`, `move_document`, `recategorize_document`), except `upload_document` and `replace_document`, which are `multipart/form-data`.  ## Retrying writes  Every request that is not a `GET` takes an optional `Idempotency-Key` header: a key you generate, such as a UUID. Retry a write that timed out with the same key and the same request, and you get the first response again, marked `Idempotent-Replayed: true`, instead of doing the write twice. Keys last 24 hours and belong to the token. The same key with a different request is a 400 (`idempotency_key_reused`), and a retry while the first request is still running is a 409 (`idempotency_key_in_progress`). `track_shipment` (where the key is required), `upload_document` and `simulate_shipment_event` keep their own handling of the key, shared by the organization's tokens and without the `Idempotent-Replayed` header: their descriptions say how. So do `send_webhook_test_event` and `redeliver_webhook_delivery`, whose key is kept on the delivery it made, per endpoint, for as long as the delivery (30 days). A replayed request still counts toward the rate limits.  ## Rate limits  600 requests per 5 minutes per token, 1,200 per 5 minutes per IP address across all tokens, and 30 per 5 minutes per IP address for requests that carry no token (this includes `get_openapi_document`), and 120 uploads (`upload_document`, `replace_document`) an hour per token, and 10 re-readings (`recategorize_document`, `reparse_document`) an hour per token. Past a limit the response is a 429 with a `Retry-After` header giving the seconds to wait.  ## Support  Email support@trackberry.com with what you are building if a missing capability blocks you. 
 *
 * The version of the OpenAPI document: 2026-10-01
 * Contact: support@trackberry.com
 *
 * NOTE: This class is auto generated by OpenAPI Generator (https://openapi-generator.tech).
 * https://openapi-generator.tech
 * Do not edit the class manually.
 */


package com.trackberry.client.model;

import java.util.Map;
import java.util.HashMap;
import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.StringJoiner;
import java.util.Objects;
import java.util.Map;
import java.util.HashMap;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.fasterxml.jackson.annotation.JsonValue;
import java.time.OffsetDateTime;
import java.util.Arrays;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One event on its way to one webhook endpoint, and how its attempts went.
 */
@JsonPropertyOrder({
  WebhookDelivery.JSON_PROPERTY_OBJECT,
  WebhookDelivery.JSON_PROPERTY_ID,
  WebhookDelivery.JSON_PROPERTY_WEBHOOK_ENDPOINT_ID,
  WebhookDelivery.JSON_PROPERTY_EVENT_ID,
  WebhookDelivery.JSON_PROPERTY_EVENT_TYPE,
  WebhookDelivery.JSON_PROPERTY_TEST,
  WebhookDelivery.JSON_PROPERTY_STATUS,
  WebhookDelivery.JSON_PROPERTY_ATTEMPTS,
  WebhookDelivery.JSON_PROPERTY_CREATED_AT,
  WebhookDelivery.JSON_PROPERTY_LAST_ATTEMPTED_AT,
  WebhookDelivery.JSON_PROPERTY_NEXT_ATTEMPT_AT,
  WebhookDelivery.JSON_PROPERTY_DELIVERED_AT,
  WebhookDelivery.JSON_PROPERTY_DURATION_MS,
  WebhookDelivery.JSON_PROPERTY_RESPONSE_STATUS,
  WebhookDelivery.JSON_PROPERTY_RESPONSE_BODY,
  WebhookDelivery.JSON_PROPERTY_ERROR,
  WebhookDelivery.JSON_PROPERTY_REDELIVERY_OF,
  WebhookDelivery.JSON_PROPERTY_REQUEST_BODY
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class WebhookDelivery {
  /**
   * Always &#x60;webhook_delivery&#x60;.
   */
  public enum ObjectEnum {
    WEBHOOK_DELIVERY(String.valueOf("webhook_delivery")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    ObjectEnum(String value) {
      this.value = value;
    }

    @JsonValue
    public String getValue() {
      return value;
    }

    @Override
    public String toString() {
      return String.valueOf(value);
    }

    @JsonCreator
    public static ObjectEnum fromValue(String value) {
      for (ObjectEnum b : ObjectEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_OBJECT = "object";
  @jakarta.annotation.Nonnull
  private ObjectEnum _object;

  public static final String JSON_PROPERTY_ID = "id";
  @jakarta.annotation.Nonnull
  private String id;

  public static final String JSON_PROPERTY_WEBHOOK_ENDPOINT_ID = "webhook_endpoint_id";
  @jakarta.annotation.Nonnull
  private String webhookEndpointId;

  public static final String JSON_PROPERTY_EVENT_ID = "event_id";
  @jakarta.annotation.Nonnull
  private String eventId;

  public static final String JSON_PROPERTY_EVENT_TYPE = "event_type";
  @jakarta.annotation.Nonnull
  private String eventType;

  public static final String JSON_PROPERTY_TEST = "test";
  @jakarta.annotation.Nonnull
  private Boolean test;

  /**
   * &#x60;pending&#x60; while attempts remain; &#x60;succeeded&#x60; once the endpoint answered a 2xx; &#x60;failed&#x60; once the attempts ran out, or the endpoint was disabled.
   */
  public enum StatusEnum {
    PENDING(String.valueOf("pending")),
    
    SUCCEEDED(String.valueOf("succeeded")),
    
    FAILED(String.valueOf("failed")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    StatusEnum(String value) {
      this.value = value;
    }

    @JsonValue
    public String getValue() {
      return value;
    }

    @Override
    public String toString() {
      return String.valueOf(value);
    }

    @JsonCreator
    public static StatusEnum fromValue(String value) {
      for (StatusEnum b : StatusEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_STATUS = "status";
  @jakarta.annotation.Nonnull
  private StatusEnum status;

  public static final String JSON_PROPERTY_ATTEMPTS = "attempts";
  @jakarta.annotation.Nonnull
  private Integer attempts;

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_LAST_ATTEMPTED_AT = "last_attempted_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime lastAttemptedAt;

  public static final String JSON_PROPERTY_NEXT_ATTEMPT_AT = "next_attempt_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime nextAttemptAt;

  public static final String JSON_PROPERTY_DELIVERED_AT = "delivered_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime deliveredAt;

  public static final String JSON_PROPERTY_DURATION_MS = "duration_ms";
  @jakarta.annotation.Nullable
  private Integer durationMs;

  public static final String JSON_PROPERTY_RESPONSE_STATUS = "response_status";
  @jakarta.annotation.Nullable
  private Integer responseStatus;

  public static final String JSON_PROPERTY_RESPONSE_BODY = "response_body";
  @jakarta.annotation.Nullable
  private String responseBody;

  public static final String JSON_PROPERTY_ERROR = "error";
  @jakarta.annotation.Nullable
  private String error;

  public static final String JSON_PROPERTY_REDELIVERY_OF = "redelivery_of";
  @jakarta.annotation.Nullable
  private String redeliveryOf;

  public static final String JSON_PROPERTY_REQUEST_BODY = "request_body";
  @jakarta.annotation.Nullable
  private Object requestBody;

  public WebhookDelivery() { 
  }

  public WebhookDelivery _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;webhook_delivery&#x60;.
   * @return _object
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_OBJECT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ObjectEnum getObject() {
    return _object;
  }


  @JsonProperty(value = JSON_PROPERTY_OBJECT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setObject(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
  }


  public WebhookDelivery id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The delivery id, &#x60;whd_&#x60; and digits.
   * @return id
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getId() {
    return id;
  }


  @JsonProperty(value = JSON_PROPERTY_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setId(@jakarta.annotation.Nonnull String id) {
    this.id = id;
  }


  public WebhookDelivery webhookEndpointId(@jakarta.annotation.Nonnull String webhookEndpointId) {
    this.webhookEndpointId = webhookEndpointId;
    return this;
  }

  /**
   * The endpoint the event was sent to.
   * @return webhookEndpointId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_WEBHOOK_ENDPOINT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getWebhookEndpointId() {
    return webhookEndpointId;
  }


  @JsonProperty(value = JSON_PROPERTY_WEBHOOK_ENDPOINT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setWebhookEndpointId(@jakarta.annotation.Nonnull String webhookEndpointId) {
    this.webhookEndpointId = webhookEndpointId;
  }


  public WebhookDelivery eventId(@jakarta.annotation.Nonnull String eventId) {
    this.eventId = eventId;
    return this;
  }

  /**
   * The event&#39;s id, the &#x60;id&#x60; of the body and the &#x60;webhook-id&#x60; header. The same on every retry and redelivery, and for every endpoint the event went to: dedupe on it.
   * @return eventId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_EVENT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getEventId() {
    return eventId;
  }


  @JsonProperty(value = JSON_PROPERTY_EVENT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEventId(@jakarta.annotation.Nonnull String eventId) {
    this.eventId = eventId;
  }


  public WebhookDelivery eventType(@jakarta.annotation.Nonnull String eventType) {
    this.eventType = eventType;
    return this;
  }

  /**
   * The event type, or &#x60;webhook.test&#x60;.
   * @return eventType
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_EVENT_TYPE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getEventType() {
    return eventType;
  }


  @JsonProperty(value = JSON_PROPERTY_EVENT_TYPE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEventType(@jakarta.annotation.Nonnull String eventType) {
    this.eventType = eventType;
  }


  public WebhookDelivery test(@jakarta.annotation.Nonnull Boolean test) {
    this.test = test;
    return this;
  }

  /**
   * True for a test event sent by hand (&#x60;send_webhook_test_event&#x60;, or Send test event in Trackberry), and its redeliveries.
   * @return test
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TEST, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getTest() {
    return test;
  }


  @JsonProperty(value = JSON_PROPERTY_TEST, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTest(@jakarta.annotation.Nonnull Boolean test) {
    this.test = test;
  }


  public WebhookDelivery status(@jakarta.annotation.Nonnull StatusEnum status) {
    this.status = status;
    return this;
  }

  /**
   * &#x60;pending&#x60; while attempts remain; &#x60;succeeded&#x60; once the endpoint answered a 2xx; &#x60;failed&#x60; once the attempts ran out, or the endpoint was disabled.
   * @return status
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public StatusEnum getStatus() {
    return status;
  }


  @JsonProperty(value = JSON_PROPERTY_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setStatus(@jakarta.annotation.Nonnull StatusEnum status) {
    this.status = status;
  }


  public WebhookDelivery attempts(@jakarta.annotation.Nonnull Integer attempts) {
    this.attempts = attempts;
    return this;
  }

  /**
   * How many attempts were made. Up to 8 over about a day; a test event gets one.
   * minimum: 0
   * @return attempts
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ATTEMPTS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getAttempts() {
    return attempts;
  }


  @JsonProperty(value = JSON_PROPERTY_ATTEMPTS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAttempts(@jakarta.annotation.Nonnull Integer attempts) {
    this.attempts = attempts;
  }


  public WebhookDelivery createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When the delivery was made, as the event was published, sent as a test or redelivered.
   * @return createdAt
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CREATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getCreatedAt() {
    return createdAt;
  }


  @JsonProperty(value = JSON_PROPERTY_CREATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCreatedAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
  }


  public WebhookDelivery lastAttemptedAt(@jakarta.annotation.Nullable OffsetDateTime lastAttemptedAt) {
    this.lastAttemptedAt = lastAttemptedAt;
    return this;
  }

  /**
   * When the last attempt was made, null before the first.
   * @return lastAttemptedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LAST_ATTEMPTED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getLastAttemptedAt() {
    return lastAttemptedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_LAST_ATTEMPTED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLastAttemptedAt(@jakarta.annotation.Nullable OffsetDateTime lastAttemptedAt) {
    this.lastAttemptedAt = lastAttemptedAt;
  }


  public WebhookDelivery nextAttemptAt(@jakarta.annotation.Nullable OffsetDateTime nextAttemptAt) {
    this.nextAttemptAt = nextAttemptAt;
    return this;
  }

  /**
   * When the next attempt is due, for a delivery still pending after a failed attempt.
   * @return nextAttemptAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_NEXT_ATTEMPT_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getNextAttemptAt() {
    return nextAttemptAt;
  }


  @JsonProperty(value = JSON_PROPERTY_NEXT_ATTEMPT_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNextAttemptAt(@jakarta.annotation.Nullable OffsetDateTime nextAttemptAt) {
    this.nextAttemptAt = nextAttemptAt;
  }


  public WebhookDelivery deliveredAt(@jakarta.annotation.Nullable OffsetDateTime deliveredAt) {
    this.deliveredAt = deliveredAt;
    return this;
  }

  /**
   * When the endpoint answered a 2xx, null until it has.
   * @return deliveredAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DELIVERED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getDeliveredAt() {
    return deliveredAt;
  }


  @JsonProperty(value = JSON_PROPERTY_DELIVERED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDeliveredAt(@jakarta.annotation.Nullable OffsetDateTime deliveredAt) {
    this.deliveredAt = deliveredAt;
  }


  public WebhookDelivery durationMs(@jakarta.annotation.Nullable Integer durationMs) {
    this.durationMs = durationMs;
    return this;
  }

  /**
   * How long the last attempt took, in milliseconds, from the address lookup to the end of the response.
   * @return durationMs
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DURATION_MS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getDurationMs() {
    return durationMs;
  }


  @JsonProperty(value = JSON_PROPERTY_DURATION_MS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDurationMs(@jakarta.annotation.Nullable Integer durationMs) {
    this.durationMs = durationMs;
  }


  public WebhookDelivery responseStatus(@jakarta.annotation.Nullable Integer responseStatus) {
    this.responseStatus = responseStatus;
    return this;
  }

  /**
   * The HTTP status of the last response, null when there was none (a timeout, a refused connection).
   * @return responseStatus
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_RESPONSE_STATUS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getResponseStatus() {
    return responseStatus;
  }


  @JsonProperty(value = JSON_PROPERTY_RESPONSE_STATUS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setResponseStatus(@jakarta.annotation.Nullable Integer responseStatus) {
    this.responseStatus = responseStatus;
  }


  public WebhookDelivery responseBody(@jakarta.annotation.Nullable String responseBody) {
    this.responseBody = responseBody;
    return this;
  }

  /**
   * The start of the last response&#39;s body, at most 2 KB, with anything that looks like a secret masked.
   * @return responseBody
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_RESPONSE_BODY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getResponseBody() {
    return responseBody;
  }


  @JsonProperty(value = JSON_PROPERTY_RESPONSE_BODY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setResponseBody(@jakarta.annotation.Nullable String responseBody) {
    this.responseBody = responseBody;
  }


  public WebhookDelivery error(@jakarta.annotation.Nullable String error) {
    this.error = error;
    return this;
  }

  /**
   * What went wrong on the last attempt, null after a success.
   * @return error
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ERROR, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getError() {
    return error;
  }


  @JsonProperty(value = JSON_PROPERTY_ERROR, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setError(@jakarta.annotation.Nullable String error) {
    this.error = error;
  }


  public WebhookDelivery redeliveryOf(@jakarta.annotation.Nullable String redeliveryOf) {
    this.redeliveryOf = redeliveryOf;
    return this;
  }

  /**
   * The delivery this one sends again, while that one is kept.
   * @return redeliveryOf
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_REDELIVERY_OF, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getRedeliveryOf() {
    return redeliveryOf;
  }


  @JsonProperty(value = JSON_PROPERTY_REDELIVERY_OF, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRedeliveryOf(@jakarta.annotation.Nullable String redeliveryOf) {
    this.redeliveryOf = redeliveryOf;
  }


  public WebhookDelivery requestBody(@jakarta.annotation.Nullable Object requestBody) {
    this.requestBody = requestBody;
    return this;
  }

  /**
   * The event as it was sent, with anything that looks like a secret masked (keys such as &#x60;token&#x60; or &#x60;password&#x60;, and Trackberry credentials). Only on &#x60;get_webhook_delivery&#x60; and the answers to a test event or a redelivery; null in the list.
   * @return requestBody
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_REQUEST_BODY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Object getRequestBody() {
    return requestBody;
  }


  @JsonProperty(value = JSON_PROPERTY_REQUEST_BODY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRequestBody(@jakarta.annotation.Nullable Object requestBody) {
    this.requestBody = requestBody;
  }

  /**
   * A container for additional, undeclared properties.
   * This is a holder for any undeclared properties as specified with
   * the 'additionalProperties' keyword in the OAS document.
   */
  private Map<String, Object> additionalProperties;

  /**
   * Set the additional (undeclared) property with the specified name and value.
   * If the property does not already exist, create it otherwise replace it.
   * @param key the name of the property
   * @param value the value of the property
   * @return self reference
   */
  @JsonAnySetter
  public WebhookDelivery putAdditionalProperty(String key, Object value) {
    if (this.additionalProperties == null) {
        this.additionalProperties = new HashMap<String, Object>();
    }
    this.additionalProperties.put(key, value);
    return this;
  }

  /**
   * Return the additional (undeclared) properties.
   * @return the additional (undeclared) properties
   */
  @JsonAnyGetter
  public Map<String, Object> getAdditionalProperties() {
    return additionalProperties;
  }

  /**
   * Return the additional (undeclared) property with the specified name.
   * @param key the name of the property
   * @return the additional (undeclared) property with the specified name
   */
  public Object getAdditionalProperty(String key) {
    if (this.additionalProperties == null) {
        return null;
    }
    return this.additionalProperties.get(key);
  }

  /**
   * Return true if this WebhookDelivery object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    WebhookDelivery webhookDelivery = (WebhookDelivery) o;
    return Objects.equals(this._object, webhookDelivery._object) &&
        Objects.equals(this.id, webhookDelivery.id) &&
        Objects.equals(this.webhookEndpointId, webhookDelivery.webhookEndpointId) &&
        Objects.equals(this.eventId, webhookDelivery.eventId) &&
        Objects.equals(this.eventType, webhookDelivery.eventType) &&
        Objects.equals(this.test, webhookDelivery.test) &&
        Objects.equals(this.status, webhookDelivery.status) &&
        Objects.equals(this.attempts, webhookDelivery.attempts) &&
        Objects.equals(this.createdAt, webhookDelivery.createdAt) &&
        Objects.equals(this.lastAttemptedAt, webhookDelivery.lastAttemptedAt) &&
        Objects.equals(this.nextAttemptAt, webhookDelivery.nextAttemptAt) &&
        Objects.equals(this.deliveredAt, webhookDelivery.deliveredAt) &&
        Objects.equals(this.durationMs, webhookDelivery.durationMs) &&
        Objects.equals(this.responseStatus, webhookDelivery.responseStatus) &&
        Objects.equals(this.responseBody, webhookDelivery.responseBody) &&
        Objects.equals(this.error, webhookDelivery.error) &&
        Objects.equals(this.redeliveryOf, webhookDelivery.redeliveryOf) &&
        Objects.equals(this.requestBody, webhookDelivery.requestBody)&&
        Objects.equals(this.additionalProperties, webhookDelivery.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, webhookEndpointId, eventId, eventType, test, status, attempts, createdAt, lastAttemptedAt, nextAttemptAt, deliveredAt, durationMs, responseStatus, responseBody, error, redeliveryOf, requestBody, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class WebhookDelivery {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    webhookEndpointId: ").append(toIndentedString(webhookEndpointId)).append("\n");
    sb.append("    eventId: ").append(toIndentedString(eventId)).append("\n");
    sb.append("    eventType: ").append(toIndentedString(eventType)).append("\n");
    sb.append("    test: ").append(toIndentedString(test)).append("\n");
    sb.append("    status: ").append(toIndentedString(status)).append("\n");
    sb.append("    attempts: ").append(toIndentedString(attempts)).append("\n");
    sb.append("    createdAt: ").append(toIndentedString(createdAt)).append("\n");
    sb.append("    lastAttemptedAt: ").append(toIndentedString(lastAttemptedAt)).append("\n");
    sb.append("    nextAttemptAt: ").append(toIndentedString(nextAttemptAt)).append("\n");
    sb.append("    deliveredAt: ").append(toIndentedString(deliveredAt)).append("\n");
    sb.append("    durationMs: ").append(toIndentedString(durationMs)).append("\n");
    sb.append("    responseStatus: ").append(toIndentedString(responseStatus)).append("\n");
    sb.append("    responseBody: ").append(toIndentedString(responseBody)).append("\n");
    sb.append("    error: ").append(toIndentedString(error)).append("\n");
    sb.append("    redeliveryOf: ").append(toIndentedString(redeliveryOf)).append("\n");
    sb.append("    requestBody: ").append(toIndentedString(requestBody)).append("\n");
    sb.append("    additionalProperties: ").append(toIndentedString(additionalProperties)).append("\n");
    sb.append("}");
    return sb.toString();
  }

  /**
   * Convert the given object to string with each line indented by 4 spaces
   * (except the first line).
   */
  private String toIndentedString(Object o) {
    return o == null ? "null" : o.toString().replace("\n", "\n    ");
  }

  /**
   * Convert the instance into URL query string.
   *
   * @return URL query string
   */
  public String toUrlQueryString() {
    return toUrlQueryString(null);
  }

  /**
   * Convert the instance into URL query string.
   *
   * @param prefix prefix of the query string
   * @return URL query string
   */
  public String toUrlQueryString(String prefix) {
    String suffix = "";
    String containerSuffix = "";
    String containerPrefix = "";
    if (prefix == null) {
      // style=form, explode=true, e.g. /pet?name=cat&type=manx
      prefix = "";
    } else {
      // deepObject style e.g. /pet?id[name]=cat&id[type]=manx
      prefix = prefix + "[";
      suffix = "]";
      containerSuffix = "]";
      containerPrefix = "[";
    }

    StringJoiner joiner = new StringJoiner("&");

    // add `object` to the URL query string
    if (getObject() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sobject%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getObject()))));
    }

    // add `id` to the URL query string
    if (getId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sid%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getId()))));
    }

    // add `webhook_endpoint_id` to the URL query string
    if (getWebhookEndpointId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%swebhook_endpoint_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getWebhookEndpointId()))));
    }

    // add `event_id` to the URL query string
    if (getEventId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sevent_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEventId()))));
    }

    // add `event_type` to the URL query string
    if (getEventType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sevent_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEventType()))));
    }

    // add `test` to the URL query string
    if (getTest() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stest%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTest()))));
    }

    // add `status` to the URL query string
    if (getStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstatus%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStatus()))));
    }

    // add `attempts` to the URL query string
    if (getAttempts() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sattempts%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAttempts()))));
    }

    // add `created_at` to the URL query string
    if (getCreatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%screated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCreatedAt()))));
    }

    // add `last_attempted_at` to the URL query string
    if (getLastAttemptedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slast_attempted_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLastAttemptedAt()))));
    }

    // add `next_attempt_at` to the URL query string
    if (getNextAttemptAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snext_attempt_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNextAttemptAt()))));
    }

    // add `delivered_at` to the URL query string
    if (getDeliveredAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdelivered_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDeliveredAt()))));
    }

    // add `duration_ms` to the URL query string
    if (getDurationMs() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sduration_ms%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDurationMs()))));
    }

    // add `response_status` to the URL query string
    if (getResponseStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sresponse_status%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getResponseStatus()))));
    }

    // add `response_body` to the URL query string
    if (getResponseBody() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sresponse_body%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getResponseBody()))));
    }

    // add `error` to the URL query string
    if (getError() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serror%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getError()))));
    }

    // add `redelivery_of` to the URL query string
    if (getRedeliveryOf() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sredelivery_of%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getRedeliveryOf()))));
    }

    // add `request_body` to the URL query string
    if (getRequestBody() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%srequest_body%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getRequestBody()))));
    }

    return joiner.toString();
  }
}

