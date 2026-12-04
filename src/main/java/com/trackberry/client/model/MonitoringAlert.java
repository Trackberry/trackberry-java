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
 * A problem Trackberry&#39;s monitoring found on a shipment and that is still open. An alert opens when a problem starts, can grow from &#x60;warning&#x60; to &#x60;critical&#x60;, and disappears from the API once resolved.
 */
@JsonPropertyOrder({
  MonitoringAlert.JSON_PROPERTY_OBJECT,
  MonitoringAlert.JSON_PROPERTY_ID,
  MonitoringAlert.JSON_PROPERTY_SHIPMENT_ID,
  MonitoringAlert.JSON_PROPERTY_SHIPMENT_REFERENCE,
  MonitoringAlert.JSON_PROPERTY_KEY,
  MonitoringAlert.JSON_PROPERTY_GROUP,
  MonitoringAlert.JSON_PROPERTY_SEVERITY,
  MonitoringAlert.JSON_PROPERTY_TITLE,
  MonitoringAlert.JSON_PROPERTY_SUMMARY,
  MonitoringAlert.JSON_PROPERTY_SINCE,
  MonitoringAlert.JSON_PROPERTY_FIRST_DETECTED_AT,
  MonitoringAlert.JSON_PROPERTY_LAST_DETECTED_AT,
  MonitoringAlert.JSON_PROPERTY_RESOLVED_AT,
  MonitoringAlert.JSON_PROPERTY_DISMISSED_AT,
  MonitoringAlert.JSON_PROPERTY_SNOOZED_UNTIL
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class MonitoringAlert {
  /**
   * Always &#x60;monitoring_alert&#x60;.
   */
  public enum ObjectEnum {
    MONITORING_ALERT(String.valueOf("monitoring_alert")),
    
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

  public static final String JSON_PROPERTY_SHIPMENT_REFERENCE = "shipment_reference";
  @jakarta.annotation.Nonnull
  private String shipmentReference;

  /**
   * Which monitor raised it. &#x60;tracking_halted&#x60;: the tracking source said it stopped producing data. &#x60;tracking_blind&#x60;: the tracking source stopped reaching the carrier. &#x60;tracking_stale&#x60;: the carrier has published nothing new for longer than usual. &#x60;tracking_silent&#x60;: registered for tracking but the carrier never said anything. &#x60;tracking_not_found&#x60;: the tracking source does not recognize the reference. &#x60;overdue_eta&#x60;: the ETA passed and arrival is not confirmed. &#x60;missing_eta&#x60;: nothing says when it will arrive. &#x60;eta_drift&#x60;: the ETA moved 5 days or more later than first quoted. &#x60;rollover&#x60;: the container is not on the ship it was booked on. &#x60;port_dwell&#x60;: discharged more than 5 days ago and not yet gated out. &#x60;customs_hold&#x60;: a port terminal reports a customs inspection that has not been released. &#x60;stalled_draft&#x60;: approved but never validated. &#x60;unresolved_checks&#x60;: failed checks left unresolved for more than 3 days. &#x60;free_time_at_risk&#x60;: demurrage free time is running out or has run out. &#x60;correction_needs_attention&#x60;: a document correction stalled and needs a decision. &#x60;missing_phytosanitary_certificate&#x60;: produce is on its way and no phytosanitary certificate has been uploaded. &#x60;quality_below_threshold&#x60;: the latest inspection report grades the shipment C or D overall, or scores a pallet D. New keys may be added.
   */
  public enum KeyEnum {
    TRACKING_HALTED(String.valueOf("tracking_halted")),
    
    TRACKING_BLIND(String.valueOf("tracking_blind")),
    
    TRACKING_STALE(String.valueOf("tracking_stale")),
    
    TRACKING_SILENT(String.valueOf("tracking_silent")),
    
    TRACKING_NOT_FOUND(String.valueOf("tracking_not_found")),
    
    OVERDUE_ETA(String.valueOf("overdue_eta")),
    
    MISSING_ETA(String.valueOf("missing_eta")),
    
    ETA_DRIFT(String.valueOf("eta_drift")),
    
    ROLLOVER(String.valueOf("rollover")),
    
    PORT_DWELL(String.valueOf("port_dwell")),
    
    CUSTOMS_HOLD(String.valueOf("customs_hold")),
    
    STALLED_DRAFT(String.valueOf("stalled_draft")),
    
    UNRESOLVED_CHECKS(String.valueOf("unresolved_checks")),
    
    FREE_TIME_AT_RISK(String.valueOf("free_time_at_risk")),
    
    CORRECTION_NEEDS_ATTENTION(String.valueOf("correction_needs_attention")),
    
    MISSING_PHYTOSANITARY_CERTIFICATE(String.valueOf("missing_phytosanitary_certificate")),
    
    QUALITY_BELOW_THRESHOLD(String.valueOf("quality_below_threshold")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    KeyEnum(String value) {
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
    public static KeyEnum fromValue(String value) {
      for (KeyEnum b : KeyEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_KEY = "key";
  @jakarta.annotation.Nonnull
  private KeyEnum key;

  /**
   * The theme of the alert. Null if the monitor that raised it no longer exists.
   */
  public enum GroupEnum {
    TRACKING(String.valueOf("tracking")),
    
    SCHEDULE(String.valueOf("schedule")),
    
    WORKFLOW(String.valueOf("workflow")),
    
    DOCUMENTS(String.valueOf("documents")),
    
    QUALITY(String.valueOf("quality")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    GroupEnum(String value) {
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
    public static GroupEnum fromValue(String value) {
      for (GroupEnum b : GroupEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_GROUP = "group";
  @jakarta.annotation.Nullable
  private GroupEnum group;

  /**
   * How urgent it is. Severity can rise from &#x60;warning&#x60; to &#x60;critical&#x60; as the problem ages.
   */
  public enum SeverityEnum {
    WARNING(String.valueOf("warning")),
    
    CRITICAL(String.valueOf("critical")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    SeverityEnum(String value) {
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
    public static SeverityEnum fromValue(String value) {
      for (SeverityEnum b : SeverityEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_SEVERITY = "severity";
  @jakarta.annotation.Nonnull
  private SeverityEnum severity;

  public static final String JSON_PROPERTY_TITLE = "title";
  @jakarta.annotation.Nonnull
  private String title;

  public static final String JSON_PROPERTY_SUMMARY = "summary";
  @jakarta.annotation.Nullable
  private String summary;

  public static final String JSON_PROPERTY_SINCE = "since";
  @jakarta.annotation.Nullable
  private OffsetDateTime since;

  public static final String JSON_PROPERTY_FIRST_DETECTED_AT = "first_detected_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime firstDetectedAt;

  public static final String JSON_PROPERTY_LAST_DETECTED_AT = "last_detected_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime lastDetectedAt;

  public static final String JSON_PROPERTY_RESOLVED_AT = "resolved_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime resolvedAt;

  public static final String JSON_PROPERTY_DISMISSED_AT = "dismissed_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime dismissedAt;

  public static final String JSON_PROPERTY_SNOOZED_UNTIL = "snoozed_until";
  @jakarta.annotation.Nullable
  private OffsetDateTime snoozedUntil;

  public MonitoringAlert() { 
  }

  public MonitoringAlert _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;monitoring_alert&#x60;.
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


  public MonitoringAlert id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The alert id.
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


  public MonitoringAlert shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The shipment the alert is about.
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


  public MonitoringAlert shipmentReference(@jakarta.annotation.Nonnull String shipmentReference) {
    this.shipmentReference = shipmentReference;
    return this;
  }

  /**
   * That shipment&#39;s Trackberry reference.
   * @return shipmentReference
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_REFERENCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getShipmentReference() {
    return shipmentReference;
  }


  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_REFERENCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setShipmentReference(@jakarta.annotation.Nonnull String shipmentReference) {
    this.shipmentReference = shipmentReference;
  }


  public MonitoringAlert key(@jakarta.annotation.Nonnull KeyEnum key) {
    this.key = key;
    return this;
  }

  /**
   * Which monitor raised it. &#x60;tracking_halted&#x60;: the tracking source said it stopped producing data. &#x60;tracking_blind&#x60;: the tracking source stopped reaching the carrier. &#x60;tracking_stale&#x60;: the carrier has published nothing new for longer than usual. &#x60;tracking_silent&#x60;: registered for tracking but the carrier never said anything. &#x60;tracking_not_found&#x60;: the tracking source does not recognize the reference. &#x60;overdue_eta&#x60;: the ETA passed and arrival is not confirmed. &#x60;missing_eta&#x60;: nothing says when it will arrive. &#x60;eta_drift&#x60;: the ETA moved 5 days or more later than first quoted. &#x60;rollover&#x60;: the container is not on the ship it was booked on. &#x60;port_dwell&#x60;: discharged more than 5 days ago and not yet gated out. &#x60;customs_hold&#x60;: a port terminal reports a customs inspection that has not been released. &#x60;stalled_draft&#x60;: approved but never validated. &#x60;unresolved_checks&#x60;: failed checks left unresolved for more than 3 days. &#x60;free_time_at_risk&#x60;: demurrage free time is running out or has run out. &#x60;correction_needs_attention&#x60;: a document correction stalled and needs a decision. &#x60;missing_phytosanitary_certificate&#x60;: produce is on its way and no phytosanitary certificate has been uploaded. &#x60;quality_below_threshold&#x60;: the latest inspection report grades the shipment C or D overall, or scores a pallet D. New keys may be added.
   * @return key
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_KEY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public KeyEnum getKey() {
    return key;
  }


  @JsonProperty(value = JSON_PROPERTY_KEY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setKey(@jakarta.annotation.Nonnull KeyEnum key) {
    this.key = key;
  }


  public MonitoringAlert group(@jakarta.annotation.Nullable GroupEnum group) {
    this.group = group;
    return this;
  }

  /**
   * The theme of the alert. Null if the monitor that raised it no longer exists.
   * @return group
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_GROUP, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public GroupEnum getGroup() {
    return group;
  }


  @JsonProperty(value = JSON_PROPERTY_GROUP, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGroup(@jakarta.annotation.Nullable GroupEnum group) {
    this.group = group;
  }


  public MonitoringAlert severity(@jakarta.annotation.Nonnull SeverityEnum severity) {
    this.severity = severity;
    return this;
  }

  /**
   * How urgent it is. Severity can rise from &#x60;warning&#x60; to &#x60;critical&#x60; as the problem ages.
   * @return severity
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SEVERITY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public SeverityEnum getSeverity() {
    return severity;
  }


  @JsonProperty(value = JSON_PROPERTY_SEVERITY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSeverity(@jakarta.annotation.Nonnull SeverityEnum severity) {
    this.severity = severity;
  }


  public MonitoringAlert title(@jakarta.annotation.Nonnull String title) {
    this.title = title;
    return this;
  }

  /**
   * A short English title for the kind of problem.
   * @return title
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TITLE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getTitle() {
    return title;
  }


  @JsonProperty(value = JSON_PROPERTY_TITLE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTitle(@jakarta.annotation.Nonnull String title) {
    this.title = title;
  }


  public MonitoringAlert summary(@jakarta.annotation.Nullable String summary) {
    this.summary = summary;
    return this;
  }

  /**
   * An English sentence saying what is wrong on this shipment.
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


  public MonitoringAlert since(@jakarta.annotation.Nullable OffsetDateTime since) {
    this.since = since;
    return this;
  }

  /**
   * When the problem began, as the monitor measures it (for example the moment the ETA passed). Null when unknown.
   * @return since
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SINCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getSince() {
    return since;
  }


  @JsonProperty(value = JSON_PROPERTY_SINCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSince(@jakarta.annotation.Nullable OffsetDateTime since) {
    this.since = since;
  }


  public MonitoringAlert firstDetectedAt(@jakarta.annotation.Nullable OffsetDateTime firstDetectedAt) {
    this.firstDetectedAt = firstDetectedAt;
    return this;
  }

  /**
   * When a monitoring sweep first saw the problem.
   * @return firstDetectedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FIRST_DETECTED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getFirstDetectedAt() {
    return firstDetectedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_FIRST_DETECTED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFirstDetectedAt(@jakarta.annotation.Nullable OffsetDateTime firstDetectedAt) {
    this.firstDetectedAt = firstDetectedAt;
  }


  public MonitoringAlert lastDetectedAt(@jakarta.annotation.Nullable OffsetDateTime lastDetectedAt) {
    this.lastDetectedAt = lastDetectedAt;
    return this;
  }

  /**
   * When the latest sweep still saw it.
   * @return lastDetectedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LAST_DETECTED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getLastDetectedAt() {
    return lastDetectedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_LAST_DETECTED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLastDetectedAt(@jakarta.annotation.Nullable OffsetDateTime lastDetectedAt) {
    this.lastDetectedAt = lastDetectedAt;
  }


  public MonitoringAlert resolvedAt(@jakarta.annotation.Nullable OffsetDateTime resolvedAt) {
    this.resolvedAt = resolvedAt;
    return this;
  }

  /**
   * When the problem went away. Always null here, because only open alerts are returned.
   * @return resolvedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_RESOLVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getResolvedAt() {
    return resolvedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_RESOLVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setResolvedAt(@jakarta.annotation.Nullable OffsetDateTime resolvedAt) {
    this.resolvedAt = resolvedAt;
  }


  public MonitoringAlert dismissedAt(@jakarta.annotation.Nullable OffsetDateTime dismissedAt) {
    this.dismissedAt = dismissedAt;
    return this;
  }

  /**
   * When a member dismissed the alert on the issues page, which hides it there for as long as the problem lasts. Null when it was not dismissed.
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


  public MonitoringAlert snoozedUntil(@jakarta.annotation.Nullable OffsetDateTime snoozedUntil) {
    this.snoozedUntil = snoozedUntil;
    return this;
  }

  /**
   * When a member&#39;s snooze ends, while it is still running. Null when the alert is not snoozed or the snooze has ended.
   * @return snoozedUntil
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SNOOZED_UNTIL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getSnoozedUntil() {
    return snoozedUntil;
  }


  @JsonProperty(value = JSON_PROPERTY_SNOOZED_UNTIL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSnoozedUntil(@jakarta.annotation.Nullable OffsetDateTime snoozedUntil) {
    this.snoozedUntil = snoozedUntil;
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
  public MonitoringAlert putAdditionalProperty(String key, Object value) {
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
   * Return true if this MonitoringAlert object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    MonitoringAlert monitoringAlert = (MonitoringAlert) o;
    return Objects.equals(this._object, monitoringAlert._object) &&
        Objects.equals(this.id, monitoringAlert.id) &&
        Objects.equals(this.shipmentId, monitoringAlert.shipmentId) &&
        Objects.equals(this.shipmentReference, monitoringAlert.shipmentReference) &&
        Objects.equals(this.key, monitoringAlert.key) &&
        Objects.equals(this.group, monitoringAlert.group) &&
        Objects.equals(this.severity, monitoringAlert.severity) &&
        Objects.equals(this.title, monitoringAlert.title) &&
        Objects.equals(this.summary, monitoringAlert.summary) &&
        Objects.equals(this.since, monitoringAlert.since) &&
        Objects.equals(this.firstDetectedAt, monitoringAlert.firstDetectedAt) &&
        Objects.equals(this.lastDetectedAt, monitoringAlert.lastDetectedAt) &&
        Objects.equals(this.resolvedAt, monitoringAlert.resolvedAt) &&
        Objects.equals(this.dismissedAt, monitoringAlert.dismissedAt) &&
        Objects.equals(this.snoozedUntil, monitoringAlert.snoozedUntil)&&
        Objects.equals(this.additionalProperties, monitoringAlert.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, shipmentId, shipmentReference, key, group, severity, title, summary, since, firstDetectedAt, lastDetectedAt, resolvedAt, dismissedAt, snoozedUntil, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class MonitoringAlert {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    shipmentReference: ").append(toIndentedString(shipmentReference)).append("\n");
    sb.append("    key: ").append(toIndentedString(key)).append("\n");
    sb.append("    group: ").append(toIndentedString(group)).append("\n");
    sb.append("    severity: ").append(toIndentedString(severity)).append("\n");
    sb.append("    title: ").append(toIndentedString(title)).append("\n");
    sb.append("    summary: ").append(toIndentedString(summary)).append("\n");
    sb.append("    since: ").append(toIndentedString(since)).append("\n");
    sb.append("    firstDetectedAt: ").append(toIndentedString(firstDetectedAt)).append("\n");
    sb.append("    lastDetectedAt: ").append(toIndentedString(lastDetectedAt)).append("\n");
    sb.append("    resolvedAt: ").append(toIndentedString(resolvedAt)).append("\n");
    sb.append("    dismissedAt: ").append(toIndentedString(dismissedAt)).append("\n");
    sb.append("    snoozedUntil: ").append(toIndentedString(snoozedUntil)).append("\n");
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

    // add `shipment_reference` to the URL query string
    if (getShipmentReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentReference()))));
    }

    // add `key` to the URL query string
    if (getKey() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%skey%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getKey()))));
    }

    // add `group` to the URL query string
    if (getGroup() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgroup%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGroup()))));
    }

    // add `severity` to the URL query string
    if (getSeverity() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sseverity%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSeverity()))));
    }

    // add `title` to the URL query string
    if (getTitle() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stitle%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTitle()))));
    }

    // add `summary` to the URL query string
    if (getSummary() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssummary%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSummary()))));
    }

    // add `since` to the URL query string
    if (getSince() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssince%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSince()))));
    }

    // add `first_detected_at` to the URL query string
    if (getFirstDetectedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfirst_detected_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFirstDetectedAt()))));
    }

    // add `last_detected_at` to the URL query string
    if (getLastDetectedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slast_detected_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLastDetectedAt()))));
    }

    // add `resolved_at` to the URL query string
    if (getResolvedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sresolved_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getResolvedAt()))));
    }

    // add `dismissed_at` to the URL query string
    if (getDismissedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdismissed_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDismissedAt()))));
    }

    // add `snoozed_until` to the URL query string
    if (getSnoozedUntil() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssnoozed_until%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSnoozedUntil()))));
    }

    return joiner.toString();
  }
}

