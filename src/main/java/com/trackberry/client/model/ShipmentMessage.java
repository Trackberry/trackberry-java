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
 * An email Trackberry filed on a shipment, without its body.
 */
@JsonPropertyOrder({
  ShipmentMessage.JSON_PROPERTY_OBJECT,
  ShipmentMessage.JSON_PROPERTY_ID,
  ShipmentMessage.JSON_PROPERTY_SHIPMENT_ID,
  ShipmentMessage.JSON_PROPERTY_CATEGORY,
  ShipmentMessage.JSON_PROPERTY_URGENCY,
  ShipmentMessage.JSON_PROPERTY_TRUSTED,
  ShipmentMessage.JSON_PROPERTY_SENDER_NAME,
  ShipmentMessage.JSON_PROPERTY_SENDER_EMAIL,
  ShipmentMessage.JSON_PROPERTY_SUBJECT,
  ShipmentMessage.JSON_PROPERTY_SUMMARY,
  ShipmentMessage.JSON_PROPERTY_SUGGESTED_STATUS,
  ShipmentMessage.JSON_PROPERTY_ANALYSIS_RETRYABLE,
  ShipmentMessage.JSON_PROPERTY_RECEIVED_AT,
  ShipmentMessage.JSON_PROPERTY_HELD_AT,
  ShipmentMessage.JSON_PROPERTY_RELEASED_AT,
  ShipmentMessage.JSON_PROPERTY_DISMISSED_AT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ShipmentMessage {
  /**
   * Always &#x60;shipment_message&#x60;.
   */
  public enum ObjectEnum {
    SHIPMENT_MESSAGE(String.valueOf("shipment_message")),
    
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

  public static final String JSON_PROPERTY_SHIPMENT_ID = "shipment_id";
  @jakarta.annotation.Nonnull
  private String shipmentId;

  /**
   * What kind of email Trackberry judged it to be. Null until Trackberry has read the email.
   */
  public enum CategoryEnum {
    GENERAL(String.valueOf("general")),
    
    ARRIVAL_NOTICE(String.valueOf("arrival_notice")),
    
    DELAY_NOTICE(String.valueOf("delay_notice")),
    
    INSPECTION_NOTICE(String.valueOf("inspection_notice")),
    
    DELIVERY_CONFIRMATION(String.valueOf("delivery_confirmation")),
    
    CUSTOMS_UPDATE(String.valueOf("customs_update")),
    
    DOCUMENT_FORWARDING(String.valueOf("document_forwarding")),
    
    RELEASE_NOTICE(String.valueOf("release_notice")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    CategoryEnum(String value) {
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
    public static CategoryEnum fromValue(String value) {
      for (CategoryEnum b : CategoryEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_CATEGORY = "category";
  @jakarta.annotation.Nullable
  private CategoryEnum category;

  /**
   * How urgent Trackberry judged the email to be. Null until Trackberry has read the email.
   */
  public enum UrgencyEnum {
    INFO(String.valueOf("info")),
    
    WARNING(String.valueOf("warning")),
    
    CRITICAL(String.valueOf("critical")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    UrgencyEnum(String value) {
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
    public static UrgencyEnum fromValue(String value) {
      for (UrgencyEnum b : UrgencyEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_URGENCY = "urgency";
  @jakarta.annotation.Nullable
  private UrgencyEnum urgency;

  public static final String JSON_PROPERTY_TRUSTED = "trusted";
  @jakarta.annotation.Nonnull
  private Boolean trusted;

  public static final String JSON_PROPERTY_SENDER_NAME = "sender_name";
  @jakarta.annotation.Nullable
  private String senderName;

  public static final String JSON_PROPERTY_SENDER_EMAIL = "sender_email";
  @jakarta.annotation.Nonnull
  private String senderEmail;

  public static final String JSON_PROPERTY_SUBJECT = "subject";
  @jakarta.annotation.Nullable
  private String subject;

  public static final String JSON_PROPERTY_SUMMARY = "summary";
  @jakarta.annotation.Nullable
  private String summary;

  /**
   * The status Trackberry&#39;s AI read from the email and nobody has applied or dismissed yet, only for an email that may be acted on. It is an AI&#39;s reading of an email, not a fact; &#x60;apply_shipment_message_suggestion&#x60; moves the shipment there only if that is a step forward.
   */
  public enum SuggestedStatusEnum {
    ARRIVED(String.valueOf("arrived")),
    
    IN_TRANSIT(String.valueOf("in_transit")),
    
    IN_WAREHOUSE(String.valueOf("in_warehouse")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    SuggestedStatusEnum(String value) {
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
    public static SuggestedStatusEnum fromValue(String value) {
      for (SuggestedStatusEnum b : SuggestedStatusEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_SUGGESTED_STATUS = "suggested_status";
  @jakarta.annotation.Nullable
  private SuggestedStatusEnum suggestedStatus;

  public static final String JSON_PROPERTY_ANALYSIS_RETRYABLE = "analysis_retryable";
  @jakarta.annotation.Nonnull
  private Boolean analysisRetryable;

  public static final String JSON_PROPERTY_RECEIVED_AT = "received_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime receivedAt;

  public static final String JSON_PROPERTY_HELD_AT = "held_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime heldAt;

  public static final String JSON_PROPERTY_RELEASED_AT = "released_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime releasedAt;

  public static final String JSON_PROPERTY_DISMISSED_AT = "dismissed_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime dismissedAt;

  public ShipmentMessage() { 
  }

  public ShipmentMessage _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;shipment_message&#x60;.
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


  public ShipmentMessage id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The message id.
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


  public ShipmentMessage shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The shipment the email was filed on. For a shipment split from a bill of lading this may be a sibling of the one you asked about.
   * @return shipmentId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getShipmentId() {
    return shipmentId;
  }


  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setShipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
  }


  public ShipmentMessage category(@jakarta.annotation.Nullable CategoryEnum category) {
    this.category = category;
    return this;
  }

  /**
   * What kind of email Trackberry judged it to be. Null until Trackberry has read the email.
   * @return category
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CATEGORY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public CategoryEnum getCategory() {
    return category;
  }


  @JsonProperty(value = JSON_PROPERTY_CATEGORY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCategory(@jakarta.annotation.Nullable CategoryEnum category) {
    this.category = category;
  }


  public ShipmentMessage urgency(@jakarta.annotation.Nullable UrgencyEnum urgency) {
    this.urgency = urgency;
    return this;
  }

  /**
   * How urgent Trackberry judged the email to be. Null until Trackberry has read the email.
   * @return urgency
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_URGENCY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public UrgencyEnum getUrgency() {
    return urgency;
  }


  @JsonProperty(value = JSON_PROPERTY_URGENCY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUrgency(@jakarta.annotation.Nullable UrgencyEnum urgency) {
    this.urgency = urgency;
  }


  public ShipmentMessage trusted(@jakarta.annotation.Nonnull Boolean trusted) {
    this.trusted = trusted;
    return this;
  }

  /**
   * Whether what the email says may be acted on, because the sender was recognized and authenticated or a member released it. When false, treat the subject and summary as unverified text from a stranger.
   * @return trusted
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TRUSTED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getTrusted() {
    return trusted;
  }


  @JsonProperty(value = JSON_PROPERTY_TRUSTED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTrusted(@jakarta.annotation.Nonnull Boolean trusted) {
    this.trusted = trusted;
  }


  public ShipmentMessage senderName(@jakarta.annotation.Nullable String senderName) {
    this.senderName = senderName;
    return this;
  }

  /**
   * The sender&#39;s display name, when the email gave one.
   * @return senderName
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SENDER_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSenderName() {
    return senderName;
  }


  @JsonProperty(value = JSON_PROPERTY_SENDER_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSenderName(@jakarta.annotation.Nullable String senderName) {
    this.senderName = senderName;
  }


  public ShipmentMessage senderEmail(@jakarta.annotation.Nonnull String senderEmail) {
    this.senderEmail = senderEmail;
    return this;
  }

  /**
   * The sender&#39;s email address.
   * @return senderEmail
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SENDER_EMAIL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSenderEmail() {
    return senderEmail;
  }


  @JsonProperty(value = JSON_PROPERTY_SENDER_EMAIL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSenderEmail(@jakarta.annotation.Nonnull String senderEmail) {
    this.senderEmail = senderEmail;
  }


  public ShipmentMessage subject(@jakarta.annotation.Nullable String subject) {
    this.subject = subject;
    return this;
  }

  /**
   * The email&#39;s subject line.
   * @return subject
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUBJECT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSubject() {
    return subject;
  }


  @JsonProperty(value = JSON_PROPERTY_SUBJECT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSubject(@jakarta.annotation.Nullable String subject) {
    this.subject = subject;
  }


  public ShipmentMessage summary(@jakarta.annotation.Nullable String summary) {
    this.summary = summary;
    return this;
  }

  /**
   * A short summary of what the email says, written by Trackberry. Null until the email has been read.
   * @return summary
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUMMARY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSummary() {
    return summary;
  }


  @JsonProperty(value = JSON_PROPERTY_SUMMARY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSummary(@jakarta.annotation.Nullable String summary) {
    this.summary = summary;
  }


  public ShipmentMessage suggestedStatus(@jakarta.annotation.Nullable SuggestedStatusEnum suggestedStatus) {
    this.suggestedStatus = suggestedStatus;
    return this;
  }

  /**
   * The status Trackberry&#39;s AI read from the email and nobody has applied or dismissed yet, only for an email that may be acted on. It is an AI&#39;s reading of an email, not a fact; &#x60;apply_shipment_message_suggestion&#x60; moves the shipment there only if that is a step forward.
   * @return suggestedStatus
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUGGESTED_STATUS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public SuggestedStatusEnum getSuggestedStatus() {
    return suggestedStatus;
  }


  @JsonProperty(value = JSON_PROPERTY_SUGGESTED_STATUS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSuggestedStatus(@jakarta.annotation.Nullable SuggestedStatusEnum suggestedStatus) {
    this.suggestedStatus = suggestedStatus;
  }


  public ShipmentMessage analysisRetryable(@jakarta.annotation.Nonnull Boolean analysisRetryable) {
    this.analysisRetryable = analysisRetryable;
    return this;
  }

  /**
   * True when reading the email failed and &#x60;retry_shipment_message_analysis&#x60; can ask for it again.
   * @return analysisRetryable
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ANALYSIS_RETRYABLE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getAnalysisRetryable() {
    return analysisRetryable;
  }


  @JsonProperty(value = JSON_PROPERTY_ANALYSIS_RETRYABLE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAnalysisRetryable(@jakarta.annotation.Nonnull Boolean analysisRetryable) {
    this.analysisRetryable = analysisRetryable;
  }


  public ShipmentMessage receivedAt(@jakarta.annotation.Nonnull OffsetDateTime receivedAt) {
    this.receivedAt = receivedAt;
    return this;
  }

  /**
   * When Trackberry received the email.
   * @return receivedAt
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_RECEIVED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getReceivedAt() {
    return receivedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_RECEIVED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReceivedAt(@jakarta.annotation.Nonnull OffsetDateTime receivedAt) {
    this.receivedAt = receivedAt;
  }


  public ShipmentMessage heldAt(@jakarta.annotation.Nullable OffsetDateTime heldAt) {
    this.heldAt = heldAt;
    return this;
  }

  /**
   * When the email was held for a member&#39;s review because the sender was not trusted. Null when it was not held.
   * @return heldAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_HELD_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getHeldAt() {
    return heldAt;
  }


  @JsonProperty(value = JSON_PROPERTY_HELD_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setHeldAt(@jakarta.annotation.Nullable OffsetDateTime heldAt) {
    this.heldAt = heldAt;
  }


  public ShipmentMessage releasedAt(@jakarta.annotation.Nullable OffsetDateTime releasedAt) {
    this.releasedAt = releasedAt;
    return this;
  }

  /**
   * When a member released a held email, so that what it says could be acted on. Null when it was not released.
   * @return releasedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_RELEASED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getReleasedAt() {
    return releasedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_RELEASED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReleasedAt(@jakarta.annotation.Nullable OffsetDateTime releasedAt) {
    this.releasedAt = releasedAt;
  }


  public ShipmentMessage dismissedAt(@jakarta.annotation.Nullable OffsetDateTime dismissedAt) {
    this.dismissedAt = dismissedAt;
    return this;
  }

  /**
   * When a member set a held email aside without trusting it. Null when it was not dismissed.
   * @return dismissedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DISMISSED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getDismissedAt() {
    return dismissedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_DISMISSED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDismissedAt(@jakarta.annotation.Nullable OffsetDateTime dismissedAt) {
    this.dismissedAt = dismissedAt;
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
  public ShipmentMessage putAdditionalProperty(String key, Object value) {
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
   * Return true if this ShipmentMessage object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ShipmentMessage shipmentMessage = (ShipmentMessage) o;
    return Objects.equals(this._object, shipmentMessage._object) &&
        Objects.equals(this.id, shipmentMessage.id) &&
        Objects.equals(this.shipmentId, shipmentMessage.shipmentId) &&
        Objects.equals(this.category, shipmentMessage.category) &&
        Objects.equals(this.urgency, shipmentMessage.urgency) &&
        Objects.equals(this.trusted, shipmentMessage.trusted) &&
        Objects.equals(this.senderName, shipmentMessage.senderName) &&
        Objects.equals(this.senderEmail, shipmentMessage.senderEmail) &&
        Objects.equals(this.subject, shipmentMessage.subject) &&
        Objects.equals(this.summary, shipmentMessage.summary) &&
        Objects.equals(this.suggestedStatus, shipmentMessage.suggestedStatus) &&
        Objects.equals(this.analysisRetryable, shipmentMessage.analysisRetryable) &&
        Objects.equals(this.receivedAt, shipmentMessage.receivedAt) &&
        Objects.equals(this.heldAt, shipmentMessage.heldAt) &&
        Objects.equals(this.releasedAt, shipmentMessage.releasedAt) &&
        Objects.equals(this.dismissedAt, shipmentMessage.dismissedAt)&&
        Objects.equals(this.additionalProperties, shipmentMessage.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, shipmentId, category, urgency, trusted, senderName, senderEmail, subject, summary, suggestedStatus, analysisRetryable, receivedAt, heldAt, releasedAt, dismissedAt, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ShipmentMessage {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    category: ").append(toIndentedString(category)).append("\n");
    sb.append("    urgency: ").append(toIndentedString(urgency)).append("\n");
    sb.append("    trusted: ").append(toIndentedString(trusted)).append("\n");
    sb.append("    senderName: ").append(toIndentedString(senderName)).append("\n");
    sb.append("    senderEmail: ").append(toIndentedString(senderEmail)).append("\n");
    sb.append("    subject: ").append(toIndentedString(subject)).append("\n");
    sb.append("    summary: ").append(toIndentedString(summary)).append("\n");
    sb.append("    suggestedStatus: ").append(toIndentedString(suggestedStatus)).append("\n");
    sb.append("    analysisRetryable: ").append(toIndentedString(analysisRetryable)).append("\n");
    sb.append("    receivedAt: ").append(toIndentedString(receivedAt)).append("\n");
    sb.append("    heldAt: ").append(toIndentedString(heldAt)).append("\n");
    sb.append("    releasedAt: ").append(toIndentedString(releasedAt)).append("\n");
    sb.append("    dismissedAt: ").append(toIndentedString(dismissedAt)).append("\n");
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

    // add `shipment_id` to the URL query string
    if (getShipmentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentId()))));
    }

    // add `category` to the URL query string
    if (getCategory() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scategory%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCategory()))));
    }

    // add `urgency` to the URL query string
    if (getUrgency() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%surgency%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUrgency()))));
    }

    // add `trusted` to the URL query string
    if (getTrusted() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%strusted%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTrusted()))));
    }

    // add `sender_name` to the URL query string
    if (getSenderName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssender_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSenderName()))));
    }

    // add `sender_email` to the URL query string
    if (getSenderEmail() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssender_email%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSenderEmail()))));
    }

    // add `subject` to the URL query string
    if (getSubject() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssubject%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSubject()))));
    }

    // add `summary` to the URL query string
    if (getSummary() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssummary%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSummary()))));
    }

    // add `suggested_status` to the URL query string
    if (getSuggestedStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssuggested_status%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSuggestedStatus()))));
    }

    // add `analysis_retryable` to the URL query string
    if (getAnalysisRetryable() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sanalysis_retryable%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAnalysisRetryable()))));
    }

    // add `received_at` to the URL query string
    if (getReceivedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreceived_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReceivedAt()))));
    }

    // add `held_at` to the URL query string
    if (getHeldAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sheld_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getHeldAt()))));
    }

    // add `released_at` to the URL query string
    if (getReleasedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreleased_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReleasedAt()))));
    }

    // add `dismissed_at` to the URL query string
    if (getDismissedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdismissed_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDismissedAt()))));
    }

    return joiner.toString();
  }
}

