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
import com.trackberry.client.model.TrackingEventLocation;
import com.trackberry.client.model.TrackingEventPosition;
import com.trackberry.client.model.TrackingEventVessel;
import java.time.OffsetDateTime;
import java.util.Arrays;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One milestone of the cargo&#39;s journey, actual or estimated. Most come from the carrier or a terminal. When no carrier reports them, an actual &#x60;departed&#x60; or &#x60;arrived&#x60; can come from the ship&#39;s AIS, and an actual &#x60;arrived&#x60; from a person marking the shipment arrived or from an email that gives the arrival day; a day without a time is midnight at the port. A carrier or terminal event for the same milestone at the port replaces these.
 */
@JsonPropertyOrder({
  TrackingEvent.JSON_PROPERTY_OBJECT,
  TrackingEvent.JSON_PROPERTY_ID,
  TrackingEvent.JSON_PROPERTY_MILESTONE,
  TrackingEvent.JSON_PROPERTY_ACTUAL,
  TrackingEvent.JSON_PROPERTY_OCCURRED_AT,
  TrackingEvent.JSON_PROPERTY_OCCURRED_AT_LOCAL,
  TrackingEvent.JSON_PROPERTY_CONTAINER_NUMBER,
  TrackingEvent.JSON_PROPERTY_LEG_INDEX,
  TrackingEvent.JSON_PROPERTY_LOCATION,
  TrackingEvent.JSON_PROPERTY_VESSEL,
  TrackingEvent.JSON_PROPERTY_FLIGHT_NUMBER,
  TrackingEvent.JSON_PROPERTY_POSITION
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class TrackingEvent {
  /**
   * Always &#x60;tracking_event&#x60;.
   */
  public enum ObjectEnum {
    TRACKING_EVENT(String.valueOf("tracking_event")),
    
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

  /**
   * What happened, from Trackberry&#39;s own milestone vocabulary (never a carrier&#39;s raw code). Cargo milestones in usual order: &#x60;booked&#x60;, &#x60;received_from_shipper&#x60; (air), &#x60;empty_pickup&#x60;, &#x60;stuffed&#x60;, &#x60;gate_in&#x60;, &#x60;manifested&#x60; (air), &#x60;loaded&#x60;, &#x60;departed&#x60;, &#x60;transshipment_arrival&#x60;, &#x60;transshipment_discharge&#x60;, &#x60;transferred&#x60; (air), &#x60;transshipment_load&#x60;, &#x60;transshipment_departure&#x60;, &#x60;arrived&#x60;, &#x60;discharged&#x60;, &#x60;held&#x60; and &#x60;hold_released&#x60; (a hold on the box at the destination terminal, reported only by a terminal feed and timed when first seen), &#x60;customs_cleared&#x60;, &#x60;notified&#x60; (air), &#x60;available_for_pickup&#x60;, &#x60;gate_out&#x60;, &#x60;cfs_released&#x60; (LCL, when the forwarder releases the cargo at its freight station; known to the day only, so &#x60;occurred_at&#x60; is 00:00Z of that day), &#x60;delivered&#x60;, &#x60;stripped&#x60;, &#x60;empty_return&#x60;. Lifecycle milestones: &#x60;eta_revised&#x60;, &#x60;exception&#x60;, &#x60;untracked&#x60;. &#x60;discharged&#x60; (off the vessel) and &#x60;gate_out&#x60; (left the terminal) start and stop the demurrage clock.
   */
  public enum MilestoneEnum {
    BOOKED(String.valueOf("booked")),
    
    RECEIVED_FROM_SHIPPER(String.valueOf("received_from_shipper")),
    
    EMPTY_PICKUP(String.valueOf("empty_pickup")),
    
    STUFFED(String.valueOf("stuffed")),
    
    GATE_IN(String.valueOf("gate_in")),
    
    MANIFESTED(String.valueOf("manifested")),
    
    LOADED(String.valueOf("loaded")),
    
    DEPARTED(String.valueOf("departed")),
    
    TRANSSHIPMENT_ARRIVAL(String.valueOf("transshipment_arrival")),
    
    TRANSSHIPMENT_DISCHARGE(String.valueOf("transshipment_discharge")),
    
    TRANSFERRED(String.valueOf("transferred")),
    
    TRANSSHIPMENT_LOAD(String.valueOf("transshipment_load")),
    
    TRANSSHIPMENT_DEPARTURE(String.valueOf("transshipment_departure")),
    
    ARRIVED(String.valueOf("arrived")),
    
    DISCHARGED(String.valueOf("discharged")),
    
    HELD(String.valueOf("held")),
    
    HOLD_RELEASED(String.valueOf("hold_released")),
    
    CUSTOMS_CLEARED(String.valueOf("customs_cleared")),
    
    NOTIFIED(String.valueOf("notified")),
    
    AVAILABLE_FOR_PICKUP(String.valueOf("available_for_pickup")),
    
    GATE_OUT(String.valueOf("gate_out")),
    
    CFS_RELEASED(String.valueOf("cfs_released")),
    
    DELIVERED(String.valueOf("delivered")),
    
    STRIPPED(String.valueOf("stripped")),
    
    EMPTY_RETURN(String.valueOf("empty_return")),
    
    ETA_REVISED(String.valueOf("eta_revised")),
    
    EXCEPTION(String.valueOf("exception")),
    
    UNTRACKED(String.valueOf("untracked")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    MilestoneEnum(String value) {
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
    public static MilestoneEnum fromValue(String value) {
      for (MilestoneEnum b : MilestoneEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_MILESTONE = "milestone";
  @jakarta.annotation.Nonnull
  private MilestoneEnum milestone;

  public static final String JSON_PROPERTY_ACTUAL = "actual";
  @jakarta.annotation.Nonnull
  private Boolean actual;

  public static final String JSON_PROPERTY_OCCURRED_AT = "occurred_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime occurredAt;

  public static final String JSON_PROPERTY_OCCURRED_AT_LOCAL = "occurred_at_local";
  @jakarta.annotation.Nullable
  private OffsetDateTime occurredAtLocal;

  public static final String JSON_PROPERTY_CONTAINER_NUMBER = "container_number";
  @jakarta.annotation.Nullable
  private String containerNumber;

  public static final String JSON_PROPERTY_LEG_INDEX = "leg_index";
  @jakarta.annotation.Nullable
  private Integer legIndex;

  public static final String JSON_PROPERTY_LOCATION = "location";
  @jakarta.annotation.Nonnull
  private TrackingEventLocation location;

  public static final String JSON_PROPERTY_VESSEL = "vessel";
  @jakarta.annotation.Nonnull
  private TrackingEventVessel vessel;

  public static final String JSON_PROPERTY_FLIGHT_NUMBER = "flight_number";
  @jakarta.annotation.Nullable
  private String flightNumber;

  public static final String JSON_PROPERTY_POSITION = "position";
  @jakarta.annotation.Nonnull
  private TrackingEventPosition position;

  public TrackingEvent() { 
  }

  public TrackingEvent _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;tracking_event&#x60;.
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


  public TrackingEvent id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The event id.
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


  public TrackingEvent milestone(@jakarta.annotation.Nonnull MilestoneEnum milestone) {
    this.milestone = milestone;
    return this;
  }

  /**
   * What happened, from Trackberry&#39;s own milestone vocabulary (never a carrier&#39;s raw code). Cargo milestones in usual order: &#x60;booked&#x60;, &#x60;received_from_shipper&#x60; (air), &#x60;empty_pickup&#x60;, &#x60;stuffed&#x60;, &#x60;gate_in&#x60;, &#x60;manifested&#x60; (air), &#x60;loaded&#x60;, &#x60;departed&#x60;, &#x60;transshipment_arrival&#x60;, &#x60;transshipment_discharge&#x60;, &#x60;transferred&#x60; (air), &#x60;transshipment_load&#x60;, &#x60;transshipment_departure&#x60;, &#x60;arrived&#x60;, &#x60;discharged&#x60;, &#x60;held&#x60; and &#x60;hold_released&#x60; (a hold on the box at the destination terminal, reported only by a terminal feed and timed when first seen), &#x60;customs_cleared&#x60;, &#x60;notified&#x60; (air), &#x60;available_for_pickup&#x60;, &#x60;gate_out&#x60;, &#x60;cfs_released&#x60; (LCL, when the forwarder releases the cargo at its freight station; known to the day only, so &#x60;occurred_at&#x60; is 00:00Z of that day), &#x60;delivered&#x60;, &#x60;stripped&#x60;, &#x60;empty_return&#x60;. Lifecycle milestones: &#x60;eta_revised&#x60;, &#x60;exception&#x60;, &#x60;untracked&#x60;. &#x60;discharged&#x60; (off the vessel) and &#x60;gate_out&#x60; (left the terminal) start and stop the demurrage clock.
   * @return milestone
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_MILESTONE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public MilestoneEnum getMilestone() {
    return milestone;
  }


  @JsonProperty(value = JSON_PROPERTY_MILESTONE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMilestone(@jakarta.annotation.Nonnull MilestoneEnum milestone) {
    this.milestone = milestone;
  }


  public TrackingEvent actual(@jakarta.annotation.Nonnull Boolean actual) {
    this.actual = actual;
    return this;
  }

  /**
   * True when the event has happened; false when it is an estimate of a future or unconfirmed milestone.
   * @return actual
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ACTUAL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getActual() {
    return actual;
  }


  @JsonProperty(value = JSON_PROPERTY_ACTUAL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setActual(@jakarta.annotation.Nonnull Boolean actual) {
    this.actual = actual;
  }


  public TrackingEvent occurredAt(@jakarta.annotation.Nullable OffsetDateTime occurredAt) {
    this.occurredAt = occurredAt;
    return this;
  }

  /**
   * When the event happened (or is expected to), in UTC. Null when the source gave no time.
   * @return occurredAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_OCCURRED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getOccurredAt() {
    return occurredAt;
  }


  @JsonProperty(value = JSON_PROPERTY_OCCURRED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOccurredAt(@jakarta.annotation.Nullable OffsetDateTime occurredAt) {
    this.occurredAt = occurredAt;
  }


  public TrackingEvent occurredAtLocal(@jakarta.annotation.Nullable OffsetDateTime occurredAtLocal) {
    this.occurredAtLocal = occurredAtLocal;
    return this;
  }

  /**
   * The same instant written with the UTC offset of the place it happened (for example &#x60;2026-09-10T09:20:00-05:00&#x60;), when the source reported the offset; otherwise the UTC time. Null when &#x60;occurred_at&#x60; is null.
   * @return occurredAtLocal
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_OCCURRED_AT_LOCAL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getOccurredAtLocal() {
    return occurredAtLocal;
  }


  @JsonProperty(value = JSON_PROPERTY_OCCURRED_AT_LOCAL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOccurredAtLocal(@jakarta.annotation.Nullable OffsetDateTime occurredAtLocal) {
    this.occurredAtLocal = occurredAtLocal;
  }


  public TrackingEvent containerNumber(@jakarta.annotation.Nullable String containerNumber) {
    this.containerNumber = containerNumber;
    return this;
  }

  /**
   * The container the event is about. Null for events about the whole shipment.
   * @return containerNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CONTAINER_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getContainerNumber() {
    return containerNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_CONTAINER_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setContainerNumber(@jakarta.annotation.Nullable String containerNumber) {
    this.containerNumber = containerNumber;
  }


  public TrackingEvent legIndex(@jakarta.annotation.Nullable Integer legIndex) {
    this.legIndex = legIndex;
    return this;
  }

  /**
   * The one-based number of the vessel or flight leg of the journey the event belongs to, as counted from the carrier&#39;s event sequence (1 is the first leg, 2 comes after a transshipment). Not the &#x60;position&#x60; of a shipment leg. Null when the source does not say.
   * @return legIndex
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LEG_INDEX, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getLegIndex() {
    return legIndex;
  }


  @JsonProperty(value = JSON_PROPERTY_LEG_INDEX, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLegIndex(@jakarta.annotation.Nullable Integer legIndex) {
    this.legIndex = legIndex;
  }


  public TrackingEvent location(@jakarta.annotation.Nonnull TrackingEventLocation location) {
    this.location = location;
    return this;
  }

  /**
   * Get location
   * @return location
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_LOCATION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TrackingEventLocation getLocation() {
    return location;
  }


  @JsonProperty(value = JSON_PROPERTY_LOCATION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLocation(@jakarta.annotation.Nonnull TrackingEventLocation location) {
    this.location = location;
  }


  public TrackingEvent vessel(@jakarta.annotation.Nonnull TrackingEventVessel vessel) {
    this.vessel = vessel;
    return this;
  }

  /**
   * Get vessel
   * @return vessel
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_VESSEL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TrackingEventVessel getVessel() {
    return vessel;
  }


  @JsonProperty(value = JSON_PROPERTY_VESSEL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setVessel(@jakarta.annotation.Nonnull TrackingEventVessel vessel) {
    this.vessel = vessel;
  }


  public TrackingEvent flightNumber(@jakarta.annotation.Nullable String flightNumber) {
    this.flightNumber = flightNumber;
    return this;
  }

  /**
   * The flight, for air events.
   * @return flightNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FLIGHT_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getFlightNumber() {
    return flightNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_FLIGHT_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFlightNumber(@jakarta.annotation.Nullable String flightNumber) {
    this.flightNumber = flightNumber;
  }


  public TrackingEvent position(@jakarta.annotation.Nonnull TrackingEventPosition position) {
    this.position = position;
    return this;
  }

  /**
   * Get position
   * @return position
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_POSITION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TrackingEventPosition getPosition() {
    return position;
  }


  @JsonProperty(value = JSON_PROPERTY_POSITION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPosition(@jakarta.annotation.Nonnull TrackingEventPosition position) {
    this.position = position;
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
  public TrackingEvent putAdditionalProperty(String key, Object value) {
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
   * Return true if this TrackingEvent object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    TrackingEvent trackingEvent = (TrackingEvent) o;
    return Objects.equals(this._object, trackingEvent._object) &&
        Objects.equals(this.id, trackingEvent.id) &&
        Objects.equals(this.milestone, trackingEvent.milestone) &&
        Objects.equals(this.actual, trackingEvent.actual) &&
        Objects.equals(this.occurredAt, trackingEvent.occurredAt) &&
        Objects.equals(this.occurredAtLocal, trackingEvent.occurredAtLocal) &&
        Objects.equals(this.containerNumber, trackingEvent.containerNumber) &&
        Objects.equals(this.legIndex, trackingEvent.legIndex) &&
        Objects.equals(this.location, trackingEvent.location) &&
        Objects.equals(this.vessel, trackingEvent.vessel) &&
        Objects.equals(this.flightNumber, trackingEvent.flightNumber) &&
        Objects.equals(this.position, trackingEvent.position)&&
        Objects.equals(this.additionalProperties, trackingEvent.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, milestone, actual, occurredAt, occurredAtLocal, containerNumber, legIndex, location, vessel, flightNumber, position, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class TrackingEvent {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    milestone: ").append(toIndentedString(milestone)).append("\n");
    sb.append("    actual: ").append(toIndentedString(actual)).append("\n");
    sb.append("    occurredAt: ").append(toIndentedString(occurredAt)).append("\n");
    sb.append("    occurredAtLocal: ").append(toIndentedString(occurredAtLocal)).append("\n");
    sb.append("    containerNumber: ").append(toIndentedString(containerNumber)).append("\n");
    sb.append("    legIndex: ").append(toIndentedString(legIndex)).append("\n");
    sb.append("    location: ").append(toIndentedString(location)).append("\n");
    sb.append("    vessel: ").append(toIndentedString(vessel)).append("\n");
    sb.append("    flightNumber: ").append(toIndentedString(flightNumber)).append("\n");
    sb.append("    position: ").append(toIndentedString(position)).append("\n");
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

    // add `milestone` to the URL query string
    if (getMilestone() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smilestone%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMilestone()))));
    }

    // add `actual` to the URL query string
    if (getActual() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sactual%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getActual()))));
    }

    // add `occurred_at` to the URL query string
    if (getOccurredAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soccurred_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOccurredAt()))));
    }

    // add `occurred_at_local` to the URL query string
    if (getOccurredAtLocal() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soccurred_at_local%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOccurredAtLocal()))));
    }

    // add `container_number` to the URL query string
    if (getContainerNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontainer_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContainerNumber()))));
    }

    // add `leg_index` to the URL query string
    if (getLegIndex() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sleg_index%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLegIndex()))));
    }

    // add `location` to the URL query string
    if (getLocation() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slocation%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLocation()))));
    }

    // add `vessel` to the URL query string
    if (getVessel() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svessel%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getVessel()))));
    }

    // add `flight_number` to the URL query string
    if (getFlightNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sflight_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFlightNumber()))));
    }

    // add `position` to the URL query string
    if (getPosition() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sposition%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPosition()))));
    }

    return joiner.toString();
  }
}

