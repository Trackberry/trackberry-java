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
import java.time.LocalDate;
import java.util.Arrays;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One demurrage or detention clock for one container. Demurrage starts at the container&#39;s discharge and stops at gate out (or, without one, at the return of the empty container). Detention starts at gate out and stops at the return of the empty container. Days are counted in the local calendar of the port. This object has no &#x60;id&#x60;.
 */
@JsonPropertyOrder({
  FreeTimeClock.JSON_PROPERTY_OBJECT,
  FreeTimeClock.JSON_PROPERTY_KIND,
  FreeTimeClock.JSON_PROPERTY_CONTAINER_NUMBER,
  FreeTimeClock.JSON_PROPERTY_STATE,
  FreeTimeClock.JSON_PROPERTY_FREE_DAYS,
  FreeTimeClock.JSON_PROPERTY_FREE_DAYS_SOURCE,
  FreeTimeClock.JSON_PROPERTY_FREE_DAYS_BASIS,
  FreeTimeClock.JSON_PROPERTY_STARTED_ON,
  FreeTimeClock.JSON_PROPERTY_START_MILESTONE,
  FreeTimeClock.JSON_PROPERTY_ENDED_ON,
  FreeTimeClock.JSON_PROPERTY_END_MILESTONE,
  FreeTimeClock.JSON_PROPERTY_LAST_FREE_DAY,
  FreeTimeClock.JSON_PROPERTY_DAYS_LEFT,
  FreeTimeClock.JSON_PROPERTY_ELAPSED_DAYS,
  FreeTimeClock.JSON_PROPERTY_USED_DAYS,
  FreeTimeClock.JSON_PROPERTY_OVERDUE_DAYS,
  FreeTimeClock.JSON_PROPERTY_CARRIER
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class FreeTimeClock {
  /**
   * Always &#x60;free_time_clock&#x60;.
   */
  public enum ObjectEnum {
    FREE_TIME_CLOCK(String.valueOf("free_time_clock")),
    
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

  /**
   * Which charge this clock measures.
   */
  public enum KindEnum {
    DEMURRAGE(String.valueOf("demurrage")),
    
    DETENTION(String.valueOf("detention")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    KindEnum(String value) {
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
    public static KindEnum fromValue(String value) {
      for (KindEnum b : KindEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_KIND = "kind";
  @jakarta.annotation.Nonnull
  private KindEnum kind;

  public static final String JSON_PROPERTY_CONTAINER_NUMBER = "container_number";
  @jakarta.annotation.Nullable
  private String containerNumber;

  /**
   * &#x60;not_started&#x60; means the clock has nothing to count from yet; &#x60;running&#x60; means it is counting against known free days; &#x60;running_unknown_terms&#x60; means it is counting but the free days are unknown (only &#x60;elapsed_days&#x60; is filled); &#x60;stopped&#x60; means it has ended (see &#x60;ended_on&#x60;, &#x60;used_days&#x60;, &#x60;overdue_days&#x60;); &#x60;end_not_reported&#x60; (demurrage) and &#x60;return_not_reported&#x60; (detention) mean the clock gave up waiting for the ending event because the container was archived or received in the warehouse, or 30 days passed without it.
   */
  public enum StateEnum {
    NOT_STARTED(String.valueOf("not_started")),
    
    RUNNING(String.valueOf("running")),
    
    RUNNING_UNKNOWN_TERMS(String.valueOf("running_unknown_terms")),
    
    STOPPED(String.valueOf("stopped")),
    
    END_NOT_REPORTED(String.valueOf("end_not_reported")),
    
    RETURN_NOT_REPORTED(String.valueOf("return_not_reported")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    StateEnum(String value) {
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
    public static StateEnum fromValue(String value) {
      for (StateEnum b : StateEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_STATE = "state";
  @jakarta.annotation.Nonnull
  private StateEnum state;

  public static final String JSON_PROPERTY_FREE_DAYS = "free_days";
  @jakarta.annotation.Nullable
  private Integer freeDays;

  /**
   * Where &#x60;free_days&#x60; comes from, in order of authority. &#x60;shipment&#x60; means set on the shipment itself; &#x60;notice&#x60; means read from the latest arrival notice; &#x60;carrier&#x60; means the organization&#39;s negotiated terms for this carrier. Null when &#x60;free_days&#x60; is unknown.
   */
  public enum FreeDaysSourceEnum {
    SHIPMENT(String.valueOf("shipment")),
    
    NOTICE(String.valueOf("notice")),
    
    CARRIER(String.valueOf("carrier")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    FreeDaysSourceEnum(String value) {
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
    public static FreeDaysSourceEnum fromValue(String value) {
      for (FreeDaysSourceEnum b : FreeDaysSourceEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_FREE_DAYS_SOURCE = "free_days_source";
  @jakarta.annotation.Nullable
  private FreeDaysSourceEnum freeDaysSource;

  /**
   * How days are counted. &#x60;calendar&#x60; counts every day; &#x60;working&#x60; skips weekends and the country&#39;s public holidays. Null when there are no known terms.
   */
  public enum FreeDaysBasisEnum {
    CALENDAR(String.valueOf("calendar")),
    
    WORKING(String.valueOf("working")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    FreeDaysBasisEnum(String value) {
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
    public static FreeDaysBasisEnum fromValue(String value) {
      for (FreeDaysBasisEnum b : FreeDaysBasisEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_FREE_DAYS_BASIS = "free_days_basis";
  @jakarta.annotation.Nullable
  private FreeDaysBasisEnum freeDaysBasis;

  public static final String JSON_PROPERTY_STARTED_ON = "started_on";
  @jakarta.annotation.Nullable
  private LocalDate startedOn;

  /**
   * The tracking milestone of the event the clock started at: &#x60;discharged&#x60; for demurrage, &#x60;gate_out&#x60; for detention. Null while &#x60;not_started&#x60;.
   */
  public enum StartMilestoneEnum {
    DISCHARGED(String.valueOf("discharged")),
    
    GATE_OUT(String.valueOf("gate_out")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    StartMilestoneEnum(String value) {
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
    public static StartMilestoneEnum fromValue(String value) {
      for (StartMilestoneEnum b : StartMilestoneEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_START_MILESTONE = "start_milestone";
  @jakarta.annotation.Nullable
  private StartMilestoneEnum startMilestone;

  public static final String JSON_PROPERTY_ENDED_ON = "ended_on";
  @jakarta.annotation.Nullable
  private LocalDate endedOn;

  /**
   * The tracking milestone of the event the clock ended at: &#x60;gate_out&#x60; for demurrage (or &#x60;empty_return&#x60; when the container left the terminal with no gate out on record), &#x60;empty_return&#x60; for detention. Null unless &#x60;stopped&#x60;.
   */
  public enum EndMilestoneEnum {
    GATE_OUT(String.valueOf("gate_out")),
    
    EMPTY_RETURN(String.valueOf("empty_return")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    EndMilestoneEnum(String value) {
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
    public static EndMilestoneEnum fromValue(String value) {
      for (EndMilestoneEnum b : EndMilestoneEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_END_MILESTONE = "end_milestone";
  @jakarta.annotation.Nullable
  private EndMilestoneEnum endMilestone;

  public static final String JSON_PROPERTY_LAST_FREE_DAY = "last_free_day";
  @jakarta.annotation.Nullable
  private LocalDate lastFreeDay;

  public static final String JSON_PROPERTY_DAYS_LEFT = "days_left";
  @jakarta.annotation.Nullable
  private Integer daysLeft;

  public static final String JSON_PROPERTY_ELAPSED_DAYS = "elapsed_days";
  @jakarta.annotation.Nullable
  private Integer elapsedDays;

  public static final String JSON_PROPERTY_USED_DAYS = "used_days";
  @jakarta.annotation.Nullable
  private Integer usedDays;

  public static final String JSON_PROPERTY_OVERDUE_DAYS = "overdue_days";
  @jakarta.annotation.Nullable
  private Integer overdueDays;

  public static final String JSON_PROPERTY_CARRIER = "carrier";
  @jakarta.annotation.Nullable
  private String carrier;

  public FreeTimeClock() { 
  }

  public FreeTimeClock _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;free_time_clock&#x60;.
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


  public FreeTimeClock kind(@jakarta.annotation.Nonnull KindEnum kind) {
    this.kind = kind;
    return this;
  }

  /**
   * Which charge this clock measures.
   * @return kind
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_KIND, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public KindEnum getKind() {
    return kind;
  }


  @JsonProperty(value = JSON_PROPERTY_KIND, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setKind(@jakarta.annotation.Nonnull KindEnum kind) {
    this.kind = kind;
  }


  public FreeTimeClock containerNumber(@jakarta.annotation.Nullable String containerNumber) {
    this.containerNumber = containerNumber;
    return this;
  }

  /**
   * The container the clock is for. Null when tracking events carry no container number.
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


  public FreeTimeClock state(@jakarta.annotation.Nonnull StateEnum state) {
    this.state = state;
    return this;
  }

  /**
   * &#x60;not_started&#x60; means the clock has nothing to count from yet; &#x60;running&#x60; means it is counting against known free days; &#x60;running_unknown_terms&#x60; means it is counting but the free days are unknown (only &#x60;elapsed_days&#x60; is filled); &#x60;stopped&#x60; means it has ended (see &#x60;ended_on&#x60;, &#x60;used_days&#x60;, &#x60;overdue_days&#x60;); &#x60;end_not_reported&#x60; (demurrage) and &#x60;return_not_reported&#x60; (detention) mean the clock gave up waiting for the ending event because the container was archived or received in the warehouse, or 30 days passed without it.
   * @return state
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_STATE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public StateEnum getState() {
    return state;
  }


  @JsonProperty(value = JSON_PROPERTY_STATE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setState(@jakarta.annotation.Nonnull StateEnum state) {
    this.state = state;
  }


  public FreeTimeClock freeDays(@jakarta.annotation.Nullable Integer freeDays) {
    this.freeDays = freeDays;
    return this;
  }

  /**
   * The number of free days that apply. Null when unknown.
   * @return freeDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getFreeDays() {
    return freeDays;
  }


  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFreeDays(@jakarta.annotation.Nullable Integer freeDays) {
    this.freeDays = freeDays;
  }


  public FreeTimeClock freeDaysSource(@jakarta.annotation.Nullable FreeDaysSourceEnum freeDaysSource) {
    this.freeDaysSource = freeDaysSource;
    return this;
  }

  /**
   * Where &#x60;free_days&#x60; comes from, in order of authority. &#x60;shipment&#x60; means set on the shipment itself; &#x60;notice&#x60; means read from the latest arrival notice; &#x60;carrier&#x60; means the organization&#39;s negotiated terms for this carrier. Null when &#x60;free_days&#x60; is unknown.
   * @return freeDaysSource
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS_SOURCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public FreeDaysSourceEnum getFreeDaysSource() {
    return freeDaysSource;
  }


  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS_SOURCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFreeDaysSource(@jakarta.annotation.Nullable FreeDaysSourceEnum freeDaysSource) {
    this.freeDaysSource = freeDaysSource;
  }


  public FreeTimeClock freeDaysBasis(@jakarta.annotation.Nullable FreeDaysBasisEnum freeDaysBasis) {
    this.freeDaysBasis = freeDaysBasis;
    return this;
  }

  /**
   * How days are counted. &#x60;calendar&#x60; counts every day; &#x60;working&#x60; skips weekends and the country&#39;s public holidays. Null when there are no known terms.
   * @return freeDaysBasis
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS_BASIS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public FreeDaysBasisEnum getFreeDaysBasis() {
    return freeDaysBasis;
  }


  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS_BASIS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFreeDaysBasis(@jakarta.annotation.Nullable FreeDaysBasisEnum freeDaysBasis) {
    this.freeDaysBasis = freeDaysBasis;
  }


  public FreeTimeClock startedOn(@jakarta.annotation.Nullable LocalDate startedOn) {
    this.startedOn = startedOn;
    return this;
  }

  /**
   * The port-local day the clock started (the discharge day for demurrage, the gate-out day for detention). Null while &#x60;not_started&#x60;.
   * @return startedOn
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_STARTED_ON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getStartedOn() {
    return startedOn;
  }


  @JsonProperty(value = JSON_PROPERTY_STARTED_ON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setStartedOn(@jakarta.annotation.Nullable LocalDate startedOn) {
    this.startedOn = startedOn;
  }


  public FreeTimeClock startMilestone(@jakarta.annotation.Nullable StartMilestoneEnum startMilestone) {
    this.startMilestone = startMilestone;
    return this;
  }

  /**
   * The tracking milestone of the event the clock started at: &#x60;discharged&#x60; for demurrage, &#x60;gate_out&#x60; for detention. Null while &#x60;not_started&#x60;.
   * @return startMilestone
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_START_MILESTONE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public StartMilestoneEnum getStartMilestone() {
    return startMilestone;
  }


  @JsonProperty(value = JSON_PROPERTY_START_MILESTONE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setStartMilestone(@jakarta.annotation.Nullable StartMilestoneEnum startMilestone) {
    this.startMilestone = startMilestone;
  }


  public FreeTimeClock endedOn(@jakarta.annotation.Nullable LocalDate endedOn) {
    this.endedOn = endedOn;
    return this;
  }

  /**
   * The port-local day the clock ended. Null unless &#x60;stopped&#x60;.
   * @return endedOn
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ENDED_ON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getEndedOn() {
    return endedOn;
  }


  @JsonProperty(value = JSON_PROPERTY_ENDED_ON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEndedOn(@jakarta.annotation.Nullable LocalDate endedOn) {
    this.endedOn = endedOn;
  }


  public FreeTimeClock endMilestone(@jakarta.annotation.Nullable EndMilestoneEnum endMilestone) {
    this.endMilestone = endMilestone;
    return this;
  }

  /**
   * The tracking milestone of the event the clock ended at: &#x60;gate_out&#x60; for demurrage (or &#x60;empty_return&#x60; when the container left the terminal with no gate out on record), &#x60;empty_return&#x60; for detention. Null unless &#x60;stopped&#x60;.
   * @return endMilestone
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_END_MILESTONE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public EndMilestoneEnum getEndMilestone() {
    return endMilestone;
  }


  @JsonProperty(value = JSON_PROPERTY_END_MILESTONE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEndMilestone(@jakarta.annotation.Nullable EndMilestoneEnum endMilestone) {
    this.endMilestone = endMilestone;
  }


  public FreeTimeClock lastFreeDay(@jakarta.annotation.Nullable LocalDate lastFreeDay) {
    this.lastFreeDay = lastFreeDay;
    return this;
  }

  /**
   * The last day that is still free. Null unless &#x60;running&#x60;.
   * @return lastFreeDay
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LAST_FREE_DAY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getLastFreeDay() {
    return lastFreeDay;
  }


  @JsonProperty(value = JSON_PROPERTY_LAST_FREE_DAY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLastFreeDay(@jakarta.annotation.Nullable LocalDate lastFreeDay) {
    this.lastFreeDay = lastFreeDay;
  }


  public FreeTimeClock daysLeft(@jakarta.annotation.Nullable Integer daysLeft) {
    this.daysLeft = daysLeft;
    return this;
  }

  /**
   * Free days remaining after today, counted on &#x60;free_days_basis&#x60;. 0 means today is the last free day. Negative once overdue (at least -1). Null unless &#x60;running&#x60;.
   * @return daysLeft
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DAYS_LEFT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getDaysLeft() {
    return daysLeft;
  }


  @JsonProperty(value = JSON_PROPERTY_DAYS_LEFT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDaysLeft(@jakarta.annotation.Nullable Integer daysLeft) {
    this.daysLeft = daysLeft;
  }


  public FreeTimeClock elapsedDays(@jakarta.annotation.Nullable Integer elapsedDays) {
    this.elapsedDays = elapsedDays;
    return this;
  }

  /**
   * Calendar days since the start, counting the start day. Only set while &#x60;running_unknown_terms&#x60;.
   * @return elapsedDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ELAPSED_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getElapsedDays() {
    return elapsedDays;
  }


  @JsonProperty(value = JSON_PROPERTY_ELAPSED_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setElapsedDays(@jakarta.annotation.Nullable Integer elapsedDays) {
    this.elapsedDays = elapsedDays;
  }


  public FreeTimeClock usedDays(@jakarta.annotation.Nullable Integer usedDays) {
    this.usedDays = usedDays;
    return this;
  }

  /**
   * How many days were used between start and end, counting both. Only set when &#x60;stopped&#x60;.
   * @return usedDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_USED_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getUsedDays() {
    return usedDays;
  }


  @JsonProperty(value = JSON_PROPERTY_USED_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUsedDays(@jakarta.annotation.Nullable Integer usedDays) {
    this.usedDays = usedDays;
  }


  public FreeTimeClock overdueDays(@jakarta.annotation.Nullable Integer overdueDays) {
    this.overdueDays = overdueDays;
    return this;
  }

  /**
   * How many days beyond the free days were used. 0 when the clock stopped in time. Only set when &#x60;stopped&#x60; and the free days are known.
   * @return overdueDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_OVERDUE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getOverdueDays() {
    return overdueDays;
  }


  @JsonProperty(value = JSON_PROPERTY_OVERDUE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOverdueDays(@jakarta.annotation.Nullable Integer overdueDays) {
    this.overdueDays = overdueDays;
  }


  public FreeTimeClock carrier(@jakarta.annotation.Nullable String carrier) {
    this.carrier = carrier;
    return this;
  }

  /**
   * The carrier the terms belong to, as a label.
   * @return carrier
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CARRIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCarrier() {
    return carrier;
  }


  @JsonProperty(value = JSON_PROPERTY_CARRIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCarrier(@jakarta.annotation.Nullable String carrier) {
    this.carrier = carrier;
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
  public FreeTimeClock putAdditionalProperty(String key, Object value) {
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
   * Return true if this FreeTimeClock object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    FreeTimeClock freeTimeClock = (FreeTimeClock) o;
    return Objects.equals(this._object, freeTimeClock._object) &&
        Objects.equals(this.kind, freeTimeClock.kind) &&
        Objects.equals(this.containerNumber, freeTimeClock.containerNumber) &&
        Objects.equals(this.state, freeTimeClock.state) &&
        Objects.equals(this.freeDays, freeTimeClock.freeDays) &&
        Objects.equals(this.freeDaysSource, freeTimeClock.freeDaysSource) &&
        Objects.equals(this.freeDaysBasis, freeTimeClock.freeDaysBasis) &&
        Objects.equals(this.startedOn, freeTimeClock.startedOn) &&
        Objects.equals(this.startMilestone, freeTimeClock.startMilestone) &&
        Objects.equals(this.endedOn, freeTimeClock.endedOn) &&
        Objects.equals(this.endMilestone, freeTimeClock.endMilestone) &&
        Objects.equals(this.lastFreeDay, freeTimeClock.lastFreeDay) &&
        Objects.equals(this.daysLeft, freeTimeClock.daysLeft) &&
        Objects.equals(this.elapsedDays, freeTimeClock.elapsedDays) &&
        Objects.equals(this.usedDays, freeTimeClock.usedDays) &&
        Objects.equals(this.overdueDays, freeTimeClock.overdueDays) &&
        Objects.equals(this.carrier, freeTimeClock.carrier)&&
        Objects.equals(this.additionalProperties, freeTimeClock.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, kind, containerNumber, state, freeDays, freeDaysSource, freeDaysBasis, startedOn, startMilestone, endedOn, endMilestone, lastFreeDay, daysLeft, elapsedDays, usedDays, overdueDays, carrier, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class FreeTimeClock {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    kind: ").append(toIndentedString(kind)).append("\n");
    sb.append("    containerNumber: ").append(toIndentedString(containerNumber)).append("\n");
    sb.append("    state: ").append(toIndentedString(state)).append("\n");
    sb.append("    freeDays: ").append(toIndentedString(freeDays)).append("\n");
    sb.append("    freeDaysSource: ").append(toIndentedString(freeDaysSource)).append("\n");
    sb.append("    freeDaysBasis: ").append(toIndentedString(freeDaysBasis)).append("\n");
    sb.append("    startedOn: ").append(toIndentedString(startedOn)).append("\n");
    sb.append("    startMilestone: ").append(toIndentedString(startMilestone)).append("\n");
    sb.append("    endedOn: ").append(toIndentedString(endedOn)).append("\n");
    sb.append("    endMilestone: ").append(toIndentedString(endMilestone)).append("\n");
    sb.append("    lastFreeDay: ").append(toIndentedString(lastFreeDay)).append("\n");
    sb.append("    daysLeft: ").append(toIndentedString(daysLeft)).append("\n");
    sb.append("    elapsedDays: ").append(toIndentedString(elapsedDays)).append("\n");
    sb.append("    usedDays: ").append(toIndentedString(usedDays)).append("\n");
    sb.append("    overdueDays: ").append(toIndentedString(overdueDays)).append("\n");
    sb.append("    carrier: ").append(toIndentedString(carrier)).append("\n");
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

    // add `kind` to the URL query string
    if (getKind() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%skind%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getKind()))));
    }

    // add `container_number` to the URL query string
    if (getContainerNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontainer_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContainerNumber()))));
    }

    // add `state` to the URL query string
    if (getState() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstate%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getState()))));
    }

    // add `free_days` to the URL query string
    if (getFreeDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreeDays()))));
    }

    // add `free_days_source` to the URL query string
    if (getFreeDaysSource() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_days_source%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreeDaysSource()))));
    }

    // add `free_days_basis` to the URL query string
    if (getFreeDaysBasis() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_days_basis%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreeDaysBasis()))));
    }

    // add `started_on` to the URL query string
    if (getStartedOn() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstarted_on%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStartedOn()))));
    }

    // add `start_milestone` to the URL query string
    if (getStartMilestone() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstart_milestone%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStartMilestone()))));
    }

    // add `ended_on` to the URL query string
    if (getEndedOn() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sended_on%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEndedOn()))));
    }

    // add `end_milestone` to the URL query string
    if (getEndMilestone() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%send_milestone%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEndMilestone()))));
    }

    // add `last_free_day` to the URL query string
    if (getLastFreeDay() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slast_free_day%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLastFreeDay()))));
    }

    // add `days_left` to the URL query string
    if (getDaysLeft() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdays_left%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDaysLeft()))));
    }

    // add `elapsed_days` to the URL query string
    if (getElapsedDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%selapsed_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getElapsedDays()))));
    }

    // add `used_days` to the URL query string
    if (getUsedDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sused_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUsedDays()))));
    }

    // add `overdue_days` to the URL query string
    if (getOverdueDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soverdue_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOverdueDays()))));
    }

    // add `carrier` to the URL query string
    if (getCarrier() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scarrier%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCarrier()))));
    }

    return joiner.toString();
  }
}

