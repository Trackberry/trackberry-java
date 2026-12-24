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
import com.trackberry.client.model.ExpectedCosts;
import com.trackberry.client.model.FieldChange;
import com.trackberry.client.model.FreeTimeClock;
import com.trackberry.client.model.FreeTimeSummaryCollectBySkippedInner;
import com.trackberry.client.model.FreeTimeSummaryDaysOff;
import com.trackberry.client.model.FreeTimeSummaryEmptyReturn;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * UpdateShipmentFreeTime200Response
 */
@JsonPropertyOrder({
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_OBJECT,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_SHIPMENT_ID,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_SHIPMENT_REFERENCE,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_TRANSPORT_REFERENCE,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_AT_RISK,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_TERMS_UNKNOWN,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_DEMURRAGE,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_DETENTION,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_ACTIVE_CLOCK,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_COLLECT_BY,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_COLLECT_BY_DAYS_LEFT,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_COLLECT_BY_CALENDARS,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_COLLECT_BY_SKIPPED,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_DAYS_OFF,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_EMPTY_RETURN,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_EXPECTED_COSTS,
  UpdateShipmentFreeTime200Response.JSON_PROPERTY_CHANGES
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class UpdateShipmentFreeTime200Response {
  /**
   * Always &#x60;free_time_summary&#x60;.
   */
  public enum ObjectEnum {
    FREE_TIME_SUMMARY(String.valueOf("free_time_summary")),
    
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

  public static final String JSON_PROPERTY_SHIPMENT_ID = "shipment_id";
  @jakarta.annotation.Nonnull
  private String shipmentId;

  public static final String JSON_PROPERTY_SHIPMENT_REFERENCE = "shipment_reference";
  @jakarta.annotation.Nonnull
  private String shipmentReference;

  public static final String JSON_PROPERTY_TRANSPORT_REFERENCE = "transport_reference";
  @jakarta.annotation.Nullable
  private String transportReference;

  public static final String JSON_PROPERTY_AT_RISK = "at_risk";
  @jakarta.annotation.Nonnull
  private Boolean atRisk;

  public static final String JSON_PROPERTY_TERMS_UNKNOWN = "terms_unknown";
  @jakarta.annotation.Nonnull
  private Boolean termsUnknown;

  public static final String JSON_PROPERTY_DEMURRAGE = "demurrage";
  @jakarta.annotation.Nonnull
  private List<FreeTimeClock> demurrage = new ArrayList<>();

  public static final String JSON_PROPERTY_DETENTION = "detention";
  @jakarta.annotation.Nonnull
  private List<FreeTimeClock> detention = new ArrayList<>();

  public static final String JSON_PROPERTY_ACTIVE_CLOCK = "active_clock";
  @jakarta.annotation.Nullable
  private FreeTimeClock activeClock;

  public static final String JSON_PROPERTY_COLLECT_BY = "collect_by";
  @jakarta.annotation.Nullable
  private LocalDate collectBy;

  public static final String JSON_PROPERTY_COLLECT_BY_DAYS_LEFT = "collect_by_days_left";
  @jakarta.annotation.Nullable
  private Integer collectByDaysLeft;

  public static final String JSON_PROPERTY_COLLECT_BY_CALENDARS = "collect_by_calendars";
  @jakarta.annotation.Nullable
  private List<String> collectByCalendars;

  public static final String JSON_PROPERTY_COLLECT_BY_SKIPPED = "collect_by_skipped";
  @jakarta.annotation.Nullable
  private List<FreeTimeSummaryCollectBySkippedInner> collectBySkipped;

  public static final String JSON_PROPERTY_DAYS_OFF = "days_off";
  @jakarta.annotation.Nullable
  private FreeTimeSummaryDaysOff daysOff;

  public static final String JSON_PROPERTY_EMPTY_RETURN = "empty_return";
  @jakarta.annotation.Nullable
  private FreeTimeSummaryEmptyReturn emptyReturn;

  public static final String JSON_PROPERTY_EXPECTED_COSTS = "expected_costs";
  @jakarta.annotation.Nullable
  private ExpectedCosts expectedCosts;

  public static final String JSON_PROPERTY_CHANGES = "changes";
  @jakarta.annotation.Nonnull
  private List<FieldChange> changes = new ArrayList<>();

  public UpdateShipmentFreeTime200Response() { 
  }

  public UpdateShipmentFreeTime200Response _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;free_time_summary&#x60;.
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


  public UpdateShipmentFreeTime200Response shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The shipment id.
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


  public UpdateShipmentFreeTime200Response shipmentReference(@jakarta.annotation.Nonnull String shipmentReference) {
    this.shipmentReference = shipmentReference;
    return this;
  }

  /**
   * The shipment&#39;s Trackberry reference.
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


  public UpdateShipmentFreeTime200Response transportReference(@jakarta.annotation.Nullable String transportReference) {
    this.transportReference = transportReference;
    return this;
  }

  /**
   * The shipment&#39;s bill of lading, air waybill or container number.
   * @return transportReference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getTransportReference() {
    return transportReference;
  }


  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTransportReference(@jakarta.annotation.Nullable String transportReference) {
    this.transportReference = transportReference;
  }


  public UpdateShipmentFreeTime200Response atRisk(@jakarta.annotation.Nonnull Boolean atRisk) {
    this.atRisk = atRisk;
    return this;
  }

  /**
   * True when the demurrage clock is running with known free days and 2 days or fewer are left (or it is already overdue), or when &#x60;collect_by&#x60; is 2 days away or less. Shipments with unknown terms are never at risk.
   * @return atRisk
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_AT_RISK, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getAtRisk() {
    return atRisk;
  }


  @JsonProperty(value = JSON_PROPERTY_AT_RISK, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAtRisk(@jakarta.annotation.Nonnull Boolean atRisk) {
    this.atRisk = atRisk;
  }


  public UpdateShipmentFreeTime200Response termsUnknown(@jakarta.annotation.Nonnull Boolean termsUnknown) {
    this.termsUnknown = termsUnknown;
    return this;
  }

  /**
   * True when the free days for demurrage or detention are not known, meaning neither the shipment, an arrival notice nor the organization&#39;s carrier terms supply them. Set the terms in Trackberry to get countdowns.
   * @return termsUnknown
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TERMS_UNKNOWN, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getTermsUnknown() {
    return termsUnknown;
  }


  @JsonProperty(value = JSON_PROPERTY_TERMS_UNKNOWN, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTermsUnknown(@jakarta.annotation.Nonnull Boolean termsUnknown) {
    this.termsUnknown = termsUnknown;
  }


  public UpdateShipmentFreeTime200Response demurrage(@jakarta.annotation.Nonnull List<FreeTimeClock> demurrage) {
    this.demurrage = demurrage;
    return this;
  }

  public UpdateShipmentFreeTime200Response addDemurrageItem(FreeTimeClock demurrageItem) {
    if (this.demurrage == null) {
      this.demurrage = new ArrayList<>();
    }
    this.demurrage.add(demurrageItem);
    return this;
  }

  /**
   * One demurrage clock per container. Empty for shipments that are not ocean or have no tracking events for it.
   * @return demurrage
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DEMURRAGE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FreeTimeClock> getDemurrage() {
    return demurrage;
  }


  @JsonProperty(value = JSON_PROPERTY_DEMURRAGE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDemurrage(@jakarta.annotation.Nonnull List<FreeTimeClock> demurrage) {
    this.demurrage = demurrage;
  }


  public UpdateShipmentFreeTime200Response detention(@jakarta.annotation.Nonnull List<FreeTimeClock> detention) {
    this.detention = detention;
    return this;
  }

  public UpdateShipmentFreeTime200Response addDetentionItem(FreeTimeClock detentionItem) {
    if (this.detention == null) {
      this.detention = new ArrayList<>();
    }
    this.detention.add(detentionItem);
    return this;
  }

  /**
   * One detention clock per container, in the same order as &#x60;demurrage&#x60;. Empty for shipments that are not ocean.
   * @return detention
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DETENTION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FreeTimeClock> getDetention() {
    return detention;
  }


  @JsonProperty(value = JSON_PROPERTY_DETENTION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDetention(@jakarta.annotation.Nonnull List<FreeTimeClock> detention) {
    this.detention = detention;
  }


  public UpdateShipmentFreeTime200Response activeClock(@jakarta.annotation.Nullable FreeTimeClock activeClock) {
    this.activeClock = activeClock;
    return this;
  }

  /**
   * The clock to look at first. The most urgent demurrage clock while demurrage has not finished (this includes a &#x60;not_started&#x60; one); once demurrage has stopped or given up, the most urgent detention clock if it is running. Null when there are no clocks or nothing is left to watch.
   * @return activeClock
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ACTIVE_CLOCK, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public FreeTimeClock getActiveClock() {
    return activeClock;
  }


  @JsonProperty(value = JSON_PROPERTY_ACTIVE_CLOCK, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setActiveClock(@jakarta.annotation.Nullable FreeTimeClock activeClock) {
    this.activeClock = activeClock;
  }


  public UpdateShipmentFreeTime200Response collectBy(@jakarta.annotation.Nullable LocalDate collectBy) {
    this.collectBy = collectBy;
    return this;
  }

  /**
   * The last day, on or before the last free day of the most urgent demurrage clock, when the port and the organization&#39;s warehouse are both working. Can be in the past when no usable day is left. Null when the organization has no warehouse, demurrage is not running or is over, or no day since discharge is usable.
   * @return collectBy
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_COLLECT_BY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getCollectBy() {
    return collectBy;
  }


  @JsonProperty(value = JSON_PROPERTY_COLLECT_BY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCollectBy(@jakarta.annotation.Nullable LocalDate collectBy) {
    this.collectBy = collectBy;
  }


  public UpdateShipmentFreeTime200Response collectByDaysLeft(@jakarta.annotation.Nullable Integer collectByDaysLeft) {
    this.collectByDaysLeft = collectByDaysLeft;
    return this;
  }

  /**
   * Calendar days from today to &#x60;collect_by&#x60;. Negative when the last usable day has passed while free time runs on. Null when &#x60;collect_by&#x60; is null.
   * @return collectByDaysLeft
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_COLLECT_BY_DAYS_LEFT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getCollectByDaysLeft() {
    return collectByDaysLeft;
  }


  @JsonProperty(value = JSON_PROPERTY_COLLECT_BY_DAYS_LEFT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCollectByDaysLeft(@jakarta.annotation.Nullable Integer collectByDaysLeft) {
    this.collectByDaysLeft = collectByDaysLeft;
  }


  public UpdateShipmentFreeTime200Response collectByCalendars(@jakarta.annotation.Nullable List<String> collectByCalendars) {
    this.collectByCalendars = collectByCalendars;
    return this;
  }

  public UpdateShipmentFreeTime200Response addCollectByCalendarsItem(String collectByCalendarsItem) {
    if (this.collectByCalendars == null) {
      this.collectByCalendars = new ArrayList<>();
    }
    this.collectByCalendars.add(collectByCalendarsItem);
    return this;
  }

  /**
   * The public holiday calendars &#x60;collect_by&#x60; was counted with, as ISO codes, the warehouse&#39;s first. Null when &#x60;collect_by&#x60; is null.
   * @return collectByCalendars
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_COLLECT_BY_CALENDARS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<String> getCollectByCalendars() {
    return collectByCalendars;
  }


  @JsonProperty(value = JSON_PROPERTY_COLLECT_BY_CALENDARS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCollectByCalendars(@jakarta.annotation.Nullable List<String> collectByCalendars) {
    this.collectByCalendars = collectByCalendars;
  }


  public UpdateShipmentFreeTime200Response collectBySkipped(@jakarta.annotation.Nullable List<FreeTimeSummaryCollectBySkippedInner> collectBySkipped) {
    this.collectBySkipped = collectBySkipped;
    return this;
  }

  public UpdateShipmentFreeTime200Response addCollectBySkippedItem(FreeTimeSummaryCollectBySkippedInner collectBySkippedItem) {
    if (this.collectBySkipped == null) {
      this.collectBySkipped = new ArrayList<>();
    }
    this.collectBySkipped.add(collectBySkippedItem);
    return this;
  }

  /**
   * What moved &#x60;collect_by&#x60; off the last free day: the days after &#x60;collect_by&#x60;, up to and including the last free day, that could not be used, each with its reason. Empty when &#x60;collect_by&#x60; is the last free day. Null when &#x60;collect_by&#x60; is null.
   * @return collectBySkipped
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_COLLECT_BY_SKIPPED, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FreeTimeSummaryCollectBySkippedInner> getCollectBySkipped() {
    return collectBySkipped;
  }


  @JsonProperty(value = JSON_PROPERTY_COLLECT_BY_SKIPPED, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCollectBySkipped(@jakarta.annotation.Nullable List<FreeTimeSummaryCollectBySkippedInner> collectBySkipped) {
    this.collectBySkipped = collectBySkipped;
  }


  public UpdateShipmentFreeTime200Response daysOff(@jakarta.annotation.Nullable FreeTimeSummaryDaysOff daysOff) {
    this.daysOff = daysOff;
    return this;
  }

  /**
   * Get daysOff
   * @return daysOff
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DAYS_OFF, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public FreeTimeSummaryDaysOff getDaysOff() {
    return daysOff;
  }


  @JsonProperty(value = JSON_PROPERTY_DAYS_OFF, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDaysOff(@jakarta.annotation.Nullable FreeTimeSummaryDaysOff daysOff) {
    this.daysOff = daysOff;
  }


  public UpdateShipmentFreeTime200Response emptyReturn(@jakarta.annotation.Nullable FreeTimeSummaryEmptyReturn emptyReturn) {
    this.emptyReturn = emptyReturn;
    return this;
  }

  /**
   * Get emptyReturn
   * @return emptyReturn
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_EMPTY_RETURN, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public FreeTimeSummaryEmptyReturn getEmptyReturn() {
    return emptyReturn;
  }


  @JsonProperty(value = JSON_PROPERTY_EMPTY_RETURN, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEmptyReturn(@jakarta.annotation.Nullable FreeTimeSummaryEmptyReturn emptyReturn) {
    this.emptyReturn = emptyReturn;
  }


  public UpdateShipmentFreeTime200Response expectedCosts(@jakarta.annotation.Nullable ExpectedCosts expectedCosts) {
    this.expectedCosts = expectedCosts;
    return this;
  }

  /**
   * What the shipment&#39;s demurrage, detention, storage and reefer plug-in are expected to cost, per container, from the carrier&#39;s published tariff, the organization&#39;s own terms and the terminal&#39;s tariff. Null when no tariff covers the shipment&#39;s carrier and port.
   * @return expectedCosts
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_EXPECTED_COSTS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ExpectedCosts getExpectedCosts() {
    return expectedCosts;
  }


  @JsonProperty(value = JSON_PROPERTY_EXPECTED_COSTS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setExpectedCosts(@jakarta.annotation.Nullable ExpectedCosts expectedCosts) {
    this.expectedCosts = expectedCosts;
  }


  public UpdateShipmentFreeTime200Response changes(@jakarta.annotation.Nonnull List<FieldChange> changes) {
    this.changes = changes;
    return this;
  }

  public UpdateShipmentFreeTime200Response addChangesItem(FieldChange changesItem) {
    if (this.changes == null) {
      this.changes = new ArrayList<>();
    }
    this.changes.add(changesItem);
    return this;
  }

  /**
   * Each term that changed (&#x60;demurrage_days&#x60;, &#x60;detention_days&#x60;, &#x60;basis&#x60;), with the value it had and the one it has now. Empty when nothing changed.
   * @return changes
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CHANGES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FieldChange> getChanges() {
    return changes;
  }


  @JsonProperty(value = JSON_PROPERTY_CHANGES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChanges(@jakarta.annotation.Nonnull List<FieldChange> changes) {
    this.changes = changes;
  }


  /**
   * Return true if this update_shipment_free_time_200_response object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    UpdateShipmentFreeTime200Response updateShipmentFreeTime200Response = (UpdateShipmentFreeTime200Response) o;
    return Objects.equals(this._object, updateShipmentFreeTime200Response._object) &&
        Objects.equals(this.shipmentId, updateShipmentFreeTime200Response.shipmentId) &&
        Objects.equals(this.shipmentReference, updateShipmentFreeTime200Response.shipmentReference) &&
        Objects.equals(this.transportReference, updateShipmentFreeTime200Response.transportReference) &&
        Objects.equals(this.atRisk, updateShipmentFreeTime200Response.atRisk) &&
        Objects.equals(this.termsUnknown, updateShipmentFreeTime200Response.termsUnknown) &&
        Objects.equals(this.demurrage, updateShipmentFreeTime200Response.demurrage) &&
        Objects.equals(this.detention, updateShipmentFreeTime200Response.detention) &&
        Objects.equals(this.activeClock, updateShipmentFreeTime200Response.activeClock) &&
        Objects.equals(this.collectBy, updateShipmentFreeTime200Response.collectBy) &&
        Objects.equals(this.collectByDaysLeft, updateShipmentFreeTime200Response.collectByDaysLeft) &&
        Objects.equals(this.collectByCalendars, updateShipmentFreeTime200Response.collectByCalendars) &&
        Objects.equals(this.collectBySkipped, updateShipmentFreeTime200Response.collectBySkipped) &&
        Objects.equals(this.daysOff, updateShipmentFreeTime200Response.daysOff) &&
        Objects.equals(this.emptyReturn, updateShipmentFreeTime200Response.emptyReturn) &&
        Objects.equals(this.expectedCosts, updateShipmentFreeTime200Response.expectedCosts) &&
        Objects.equals(this.changes, updateShipmentFreeTime200Response.changes);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, shipmentId, shipmentReference, transportReference, atRisk, termsUnknown, demurrage, detention, activeClock, collectBy, collectByDaysLeft, collectByCalendars, collectBySkipped, daysOff, emptyReturn, expectedCosts, changes);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class UpdateShipmentFreeTime200Response {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    shipmentReference: ").append(toIndentedString(shipmentReference)).append("\n");
    sb.append("    transportReference: ").append(toIndentedString(transportReference)).append("\n");
    sb.append("    atRisk: ").append(toIndentedString(atRisk)).append("\n");
    sb.append("    termsUnknown: ").append(toIndentedString(termsUnknown)).append("\n");
    sb.append("    demurrage: ").append(toIndentedString(demurrage)).append("\n");
    sb.append("    detention: ").append(toIndentedString(detention)).append("\n");
    sb.append("    activeClock: ").append(toIndentedString(activeClock)).append("\n");
    sb.append("    collectBy: ").append(toIndentedString(collectBy)).append("\n");
    sb.append("    collectByDaysLeft: ").append(toIndentedString(collectByDaysLeft)).append("\n");
    sb.append("    collectByCalendars: ").append(toIndentedString(collectByCalendars)).append("\n");
    sb.append("    collectBySkipped: ").append(toIndentedString(collectBySkipped)).append("\n");
    sb.append("    daysOff: ").append(toIndentedString(daysOff)).append("\n");
    sb.append("    emptyReturn: ").append(toIndentedString(emptyReturn)).append("\n");
    sb.append("    expectedCosts: ").append(toIndentedString(expectedCosts)).append("\n");
    sb.append("    changes: ").append(toIndentedString(changes)).append("\n");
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

    // add `shipment_id` to the URL query string
    if (getShipmentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentId()))));
    }

    // add `shipment_reference` to the URL query string
    if (getShipmentReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentReference()))));
    }

    // add `transport_reference` to the URL query string
    if (getTransportReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stransport_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTransportReference()))));
    }

    // add `at_risk` to the URL query string
    if (getAtRisk() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sat_risk%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAtRisk()))));
    }

    // add `terms_unknown` to the URL query string
    if (getTermsUnknown() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sterms_unknown%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTermsUnknown()))));
    }

    // add `demurrage` to the URL query string
    if (getDemurrage() != null) {
      for (int i = 0; i < getDemurrage().size(); i++) {
        if (getDemurrage().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sdemurrage%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getDemurrage().get(i)))));
        }
      }
    }

    // add `detention` to the URL query string
    if (getDetention() != null) {
      for (int i = 0; i < getDetention().size(); i++) {
        if (getDetention().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sdetention%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getDetention().get(i)))));
        }
      }
    }

    // add `active_clock` to the URL query string
    if (getActiveClock() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sactive_clock%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getActiveClock()))));
    }

    // add `collect_by` to the URL query string
    if (getCollectBy() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scollect_by%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCollectBy()))));
    }

    // add `collect_by_days_left` to the URL query string
    if (getCollectByDaysLeft() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scollect_by_days_left%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCollectByDaysLeft()))));
    }

    // add `collect_by_calendars` to the URL query string
    if (getCollectByCalendars() != null) {
      for (int i = 0; i < getCollectByCalendars().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%scollect_by_calendars%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getCollectByCalendars().get(i)))));
      }
    }

    // add `collect_by_skipped` to the URL query string
    if (getCollectBySkipped() != null) {
      for (int i = 0; i < getCollectBySkipped().size(); i++) {
        if (getCollectBySkipped().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%scollect_by_skipped%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getCollectBySkipped().get(i)))));
        }
      }
    }

    // add `days_off` to the URL query string
    if (getDaysOff() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdays_off%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDaysOff()))));
    }

    // add `empty_return` to the URL query string
    if (getEmptyReturn() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sempty_return%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEmptyReturn()))));
    }

    // add `expected_costs` to the URL query string
    if (getExpectedCosts() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sexpected_costs%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getExpectedCosts()))));
    }

    // add `changes` to the URL query string
    if (getChanges() != null) {
      for (int i = 0; i < getChanges().size(); i++) {
        if (getChanges().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%schanges%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getChanges().get(i)))));
        }
      }
    }

    return joiner.toString();
  }
}

