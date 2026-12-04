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
import com.trackberry.client.model.VesselTrackingCandidatesInner;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * The ship a shipment&#39;s cargo is on and whether Trackberry follows it by its position at sea. Null on a shipment with none. &#x60;status&#x60; is &#x60;resolving&#x60; (the ship is being looked up), &#x60;ambiguous&#x60; (several ships share the name: &#x60;candidates&#x60; lists them, and a person chooses in Trackberry), &#x60;unresolved&#x60; (the name never matched a ship), &#x60;following&#x60; or &#x60;stopped&#x60;.
 */
@JsonPropertyOrder({
  VesselTracking.JSON_PROPERTY_OBJECT,
  VesselTracking.JSON_PROPERTY_NAME,
  VesselTracking.JSON_PROPERTY_IMO,
  VesselTracking.JSON_PROPERTY_MMSI,
  VesselTracking.JSON_PROPERTY_STATUS,
  VesselTracking.JSON_PROPERTY_NAMED_BY_PERSON,
  VesselTracking.JSON_PROPERTY_LOADING_CONFIRMED,
  VesselTracking.JSON_PROPERTY_LOADING_CONFIRMED_BY,
  VesselTracking.JSON_PROPERTY_STOPPED_REASON,
  VesselTracking.JSON_PROPERTY_LAST_POSITION_AT,
  VesselTracking.JSON_PROPERTY_STOPPED_AT,
  VesselTracking.JSON_PROPERTY_CANDIDATES
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class VesselTracking {
  /**
   * Always &#x60;vessel_tracking&#x60;.
   */
  public enum ObjectEnum {
    VESSEL_TRACKING(String.valueOf("vessel_tracking")),
    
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

  public static final String JSON_PROPERTY_NAME = "name";
  @jakarta.annotation.Nullable
  private String name;

  public static final String JSON_PROPERTY_IMO = "imo";
  @jakarta.annotation.Nullable
  private String imo;

  public static final String JSON_PROPERTY_MMSI = "mmsi";
  @jakarta.annotation.Nullable
  private String mmsi;

  /**
   * Where the following stands.
   */
  public enum StatusEnum {
    RESOLVING(String.valueOf("resolving")),
    
    AMBIGUOUS(String.valueOf("ambiguous")),
    
    UNRESOLVED(String.valueOf("unresolved")),
    
    FOLLOWING(String.valueOf("following")),
    
    STOPPED(String.valueOf("stopped")),
    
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

  public static final String JSON_PROPERTY_NAMED_BY_PERSON = "named_by_person";
  @jakarta.annotation.Nonnull
  private Boolean namedByPerson;

  public static final String JSON_PROPERTY_LOADING_CONFIRMED = "loading_confirmed";
  @jakarta.annotation.Nonnull
  private Boolean loadingConfirmed;

  /**
   * Who said the cargo is on this ship. Null until someone has.
   */
  public enum LoadingConfirmedByEnum {
    MEMBER(String.valueOf("member")),
    
    EMAIL(String.valueOf("email")),
    
    CARRIER(String.valueOf("carrier")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    LoadingConfirmedByEnum(String value) {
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
    public static LoadingConfirmedByEnum fromValue(String value) {
      for (LoadingConfirmedByEnum b : LoadingConfirmedByEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_LOADING_CONFIRMED_BY = "loading_confirmed_by";
  @jakarta.annotation.Nullable
  private LoadingConfirmedByEnum loadingConfirmedBy;

  /**
   * Why a stopped following stopped. &#x60;already_called&#x60; is a ship let go because it had already called at the port of discharge. Null unless &#x60;status&#x60; is &#x60;stopped&#x60;.
   */
  public enum StoppedReasonEnum {
    STOPPED_BY_PERSON(String.valueOf("stopped_by_person")),
    
    ALREADY_CALLED(String.valueOf("already_called")),
    
    OTHER(String.valueOf("other")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    StoppedReasonEnum(String value) {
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
    public static StoppedReasonEnum fromValue(String value) {
      for (StoppedReasonEnum b : StoppedReasonEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_STOPPED_REASON = "stopped_reason";
  @jakarta.annotation.Nullable
  private StoppedReasonEnum stoppedReason;

  public static final String JSON_PROPERTY_LAST_POSITION_AT = "last_position_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime lastPositionAt;

  public static final String JSON_PROPERTY_STOPPED_AT = "stopped_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime stoppedAt;

  public static final String JSON_PROPERTY_CANDIDATES = "candidates";
  @jakarta.annotation.Nonnull
  private List<VesselTrackingCandidatesInner> candidates = new ArrayList<>();

  public VesselTracking() { 
  }

  public VesselTracking _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;vessel_tracking&#x60;.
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


  public VesselTracking name(@jakarta.annotation.Nullable String name) {
    this.name = name;
    return this;
  }

  /**
   * The ship&#39;s name, as it was named or read from the documents. Null when only its IMO number is known.
   * @return name
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getName() {
    return name;
  }


  @JsonProperty(value = JSON_PROPERTY_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setName(@jakarta.annotation.Nullable String name) {
    this.name = name;
  }


  public VesselTracking imo(@jakarta.annotation.Nullable String imo) {
    this.imo = imo;
    return this;
  }

  /**
   * The ship&#39;s IMO number, seven digits. Null when not known.
   * @return imo
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_IMO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getImo() {
    return imo;
  }


  @JsonProperty(value = JSON_PROPERTY_IMO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setImo(@jakarta.annotation.Nullable String imo) {
    this.imo = imo;
  }


  public VesselTracking mmsi(@jakarta.annotation.Nullable String mmsi) {
    this.mmsi = mmsi;
    return this;
  }

  /**
   * The ship&#39;s MMSI number once it has been found. Null until then.
   * @return mmsi
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_MMSI, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getMmsi() {
    return mmsi;
  }


  @JsonProperty(value = JSON_PROPERTY_MMSI, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMmsi(@jakarta.annotation.Nullable String mmsi) {
    this.mmsi = mmsi;
  }


  public VesselTracking status(@jakarta.annotation.Nonnull StatusEnum status) {
    this.status = status;
    return this;
  }

  /**
   * Where the following stands.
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


  public VesselTracking namedByPerson(@jakarta.annotation.Nonnull Boolean namedByPerson) {
    this.namedByPerson = namedByPerson;
    return this;
  }

  /**
   * True for a ship somebody named (&#x60;follow_shipment_vessel&#x60;, or the shipment page), which nothing the documents or the carrier say afterwards replaces.
   * @return namedByPerson
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_NAMED_BY_PERSON, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getNamedByPerson() {
    return namedByPerson;
  }


  @JsonProperty(value = JSON_PROPERTY_NAMED_BY_PERSON, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNamedByPerson(@jakarta.annotation.Nonnull Boolean namedByPerson) {
    this.namedByPerson = namedByPerson;
  }


  public VesselTracking loadingConfirmed(@jakarta.annotation.Nonnull Boolean loadingConfirmed) {
    this.loadingConfirmed = loadingConfirmed;
    return this;
  }

  /**
   * Whether the carrier, an email or a person has said the cargo is on this ship.
   * @return loadingConfirmed
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_LOADING_CONFIRMED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getLoadingConfirmed() {
    return loadingConfirmed;
  }


  @JsonProperty(value = JSON_PROPERTY_LOADING_CONFIRMED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLoadingConfirmed(@jakarta.annotation.Nonnull Boolean loadingConfirmed) {
    this.loadingConfirmed = loadingConfirmed;
  }


  public VesselTracking loadingConfirmedBy(@jakarta.annotation.Nullable LoadingConfirmedByEnum loadingConfirmedBy) {
    this.loadingConfirmedBy = loadingConfirmedBy;
    return this;
  }

  /**
   * Who said the cargo is on this ship. Null until someone has.
   * @return loadingConfirmedBy
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LOADING_CONFIRMED_BY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LoadingConfirmedByEnum getLoadingConfirmedBy() {
    return loadingConfirmedBy;
  }


  @JsonProperty(value = JSON_PROPERTY_LOADING_CONFIRMED_BY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLoadingConfirmedBy(@jakarta.annotation.Nullable LoadingConfirmedByEnum loadingConfirmedBy) {
    this.loadingConfirmedBy = loadingConfirmedBy;
  }


  public VesselTracking stoppedReason(@jakarta.annotation.Nullable StoppedReasonEnum stoppedReason) {
    this.stoppedReason = stoppedReason;
    return this;
  }

  /**
   * Why a stopped following stopped. &#x60;already_called&#x60; is a ship let go because it had already called at the port of discharge. Null unless &#x60;status&#x60; is &#x60;stopped&#x60;.
   * @return stoppedReason
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_STOPPED_REASON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public StoppedReasonEnum getStoppedReason() {
    return stoppedReason;
  }


  @JsonProperty(value = JSON_PROPERTY_STOPPED_REASON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setStoppedReason(@jakarta.annotation.Nullable StoppedReasonEnum stoppedReason) {
    this.stoppedReason = stoppedReason;
  }


  public VesselTracking lastPositionAt(@jakarta.annotation.Nullable OffsetDateTime lastPositionAt) {
    this.lastPositionAt = lastPositionAt;
    return this;
  }

  /**
   * When the ship&#39;s position was last read. Null if never.
   * @return lastPositionAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LAST_POSITION_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getLastPositionAt() {
    return lastPositionAt;
  }


  @JsonProperty(value = JSON_PROPERTY_LAST_POSITION_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLastPositionAt(@jakarta.annotation.Nullable OffsetDateTime lastPositionAt) {
    this.lastPositionAt = lastPositionAt;
  }


  public VesselTracking stoppedAt(@jakarta.annotation.Nullable OffsetDateTime stoppedAt) {
    this.stoppedAt = stoppedAt;
    return this;
  }

  /**
   * When the following stopped. Null unless &#x60;status&#x60; is &#x60;stopped&#x60;.
   * @return stoppedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_STOPPED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getStoppedAt() {
    return stoppedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_STOPPED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setStoppedAt(@jakarta.annotation.Nullable OffsetDateTime stoppedAt) {
    this.stoppedAt = stoppedAt;
  }


  public VesselTracking candidates(@jakarta.annotation.Nonnull List<VesselTrackingCandidatesInner> candidates) {
    this.candidates = candidates;
    return this;
  }

  public VesselTracking addCandidatesItem(VesselTrackingCandidatesInner candidatesItem) {
    if (this.candidates == null) {
      this.candidates = new ArrayList<>();
    }
    this.candidates.add(candidatesItem);
    return this;
  }

  /**
   * The ships a name matched, when &#x60;status&#x60; is &#x60;ambiguous&#x60;. Empty otherwise.
   * @return candidates
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CANDIDATES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<VesselTrackingCandidatesInner> getCandidates() {
    return candidates;
  }


  @JsonProperty(value = JSON_PROPERTY_CANDIDATES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCandidates(@jakarta.annotation.Nonnull List<VesselTrackingCandidatesInner> candidates) {
    this.candidates = candidates;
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
  public VesselTracking putAdditionalProperty(String key, Object value) {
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
   * Return true if this VesselTracking object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    VesselTracking vesselTracking = (VesselTracking) o;
    return Objects.equals(this._object, vesselTracking._object) &&
        Objects.equals(this.name, vesselTracking.name) &&
        Objects.equals(this.imo, vesselTracking.imo) &&
        Objects.equals(this.mmsi, vesselTracking.mmsi) &&
        Objects.equals(this.status, vesselTracking.status) &&
        Objects.equals(this.namedByPerson, vesselTracking.namedByPerson) &&
        Objects.equals(this.loadingConfirmed, vesselTracking.loadingConfirmed) &&
        Objects.equals(this.loadingConfirmedBy, vesselTracking.loadingConfirmedBy) &&
        Objects.equals(this.stoppedReason, vesselTracking.stoppedReason) &&
        Objects.equals(this.lastPositionAt, vesselTracking.lastPositionAt) &&
        Objects.equals(this.stoppedAt, vesselTracking.stoppedAt) &&
        Objects.equals(this.candidates, vesselTracking.candidates)&&
        Objects.equals(this.additionalProperties, vesselTracking.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, name, imo, mmsi, status, namedByPerson, loadingConfirmed, loadingConfirmedBy, stoppedReason, lastPositionAt, stoppedAt, candidates, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class VesselTracking {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    name: ").append(toIndentedString(name)).append("\n");
    sb.append("    imo: ").append(toIndentedString(imo)).append("\n");
    sb.append("    mmsi: ").append(toIndentedString(mmsi)).append("\n");
    sb.append("    status: ").append(toIndentedString(status)).append("\n");
    sb.append("    namedByPerson: ").append(toIndentedString(namedByPerson)).append("\n");
    sb.append("    loadingConfirmed: ").append(toIndentedString(loadingConfirmed)).append("\n");
    sb.append("    loadingConfirmedBy: ").append(toIndentedString(loadingConfirmedBy)).append("\n");
    sb.append("    stoppedReason: ").append(toIndentedString(stoppedReason)).append("\n");
    sb.append("    lastPositionAt: ").append(toIndentedString(lastPositionAt)).append("\n");
    sb.append("    stoppedAt: ").append(toIndentedString(stoppedAt)).append("\n");
    sb.append("    candidates: ").append(toIndentedString(candidates)).append("\n");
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

    // add `name` to the URL query string
    if (getName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sname%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getName()))));
    }

    // add `imo` to the URL query string
    if (getImo() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%simo%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getImo()))));
    }

    // add `mmsi` to the URL query string
    if (getMmsi() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smmsi%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMmsi()))));
    }

    // add `status` to the URL query string
    if (getStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstatus%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStatus()))));
    }

    // add `named_by_person` to the URL query string
    if (getNamedByPerson() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snamed_by_person%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNamedByPerson()))));
    }

    // add `loading_confirmed` to the URL query string
    if (getLoadingConfirmed() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sloading_confirmed%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLoadingConfirmed()))));
    }

    // add `loading_confirmed_by` to the URL query string
    if (getLoadingConfirmedBy() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sloading_confirmed_by%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLoadingConfirmedBy()))));
    }

    // add `stopped_reason` to the URL query string
    if (getStoppedReason() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstopped_reason%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStoppedReason()))));
    }

    // add `last_position_at` to the URL query string
    if (getLastPositionAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slast_position_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLastPositionAt()))));
    }

    // add `stopped_at` to the URL query string
    if (getStoppedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstopped_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStoppedAt()))));
    }

    // add `candidates` to the URL query string
    if (getCandidates() != null) {
      for (int i = 0; i < getCandidates().size(); i++) {
        if (getCandidates().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%scandidates%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getCandidates().get(i)))));
        }
      }
    }

    return joiner.toString();
  }
}

