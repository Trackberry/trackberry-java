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
import com.trackberry.client.model.FreeTimeBucketTiersInner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One kind of charge of a free-time rule or tariff: how many days are free, which events start and stop the clock, and the daily rates that follow as &#x60;tiers&#x60;. Empty &#x60;tiers&#x60; mean the free days are known and the rates are not.
 */
@JsonPropertyOrder({
  FreeTimeBucket.JSON_PROPERTY_KIND,
  FreeTimeBucket.JSON_PROPERTY_FREE_DAYS,
  FreeTimeBucket.JSON_PROPERTY_FREE_DAYS_BASIS,
  FreeTimeBucket.JSON_PROPERTY_CHARGE_BASIS,
  FreeTimeBucket.JSON_PROPERTY_COUNT_START_DAY,
  FreeTimeBucket.JSON_PROPERTY_START_EVENT,
  FreeTimeBucket.JSON_PROPERTY_END_EVENT,
  FreeTimeBucket.JSON_PROPERTY_TIER_MODE,
  FreeTimeBucket.JSON_PROPERTY_CURRENCY,
  FreeTimeBucket.JSON_PROPERTY_TIERS,
  FreeTimeBucket.JSON_PROPERTY_PLUG_IN_INCLUDED,
  FreeTimeBucket.JSON_PROPERTY_RATE_UNIT,
  FreeTimeBucket.JSON_PROPERTY_CHARGE_START
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class FreeTimeBucket {
  /**
   * What is charged. &#x60;combined&#x60; is one demurrage and detention allowance from discharge to empty return; &#x60;storage&#x60; is terminal storage and &#x60;plug_in&#x60; reefer power.
   */
  public enum KindEnum {
    DEMURRAGE(String.valueOf("demurrage")),
    
    DETENTION(String.valueOf("detention")),
    
    COMBINED(String.valueOf("combined")),
    
    STORAGE(String.valueOf("storage")),
    
    PLUG_IN(String.valueOf("plug_in")),
    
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

  public static final String JSON_PROPERTY_FREE_DAYS = "free_days";
  @jakarta.annotation.Nonnull
  private Integer freeDays;

  /**
   * Whether the free days count calendar days or working days.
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
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_FREE_DAYS_BASIS = "free_days_basis";
  @jakarta.annotation.Nonnull
  private FreeDaysBasisEnum freeDaysBasis;

  /**
   * Whether the days after the free days are charged by calendar days or working days.
   */
  public enum ChargeBasisEnum {
    CALENDAR(String.valueOf("calendar")),
    
    WORKING(String.valueOf("working")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    ChargeBasisEnum(String value) {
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
    public static ChargeBasisEnum fromValue(String value) {
      for (ChargeBasisEnum b : ChargeBasisEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_CHARGE_BASIS = "charge_basis";
  @jakarta.annotation.Nonnull
  private ChargeBasisEnum chargeBasis;

  public static final String JSON_PROPERTY_COUNT_START_DAY = "count_start_day";
  @jakarta.annotation.Nonnull
  private Boolean countStartDay;

  /**
   * The event that starts the clock.
   */
  public enum StartEventEnum {
    DISCHARGE(String.valueOf("discharge")),
    
    GATE_OUT(String.valueOf("gate_out")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    StartEventEnum(String value) {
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
    public static StartEventEnum fromValue(String value) {
      for (StartEventEnum b : StartEventEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_START_EVENT = "start_event";
  @jakarta.annotation.Nonnull
  private StartEventEnum startEvent;

  /**
   * The event that stops the clock.
   */
  public enum EndEventEnum {
    GATE_OUT(String.valueOf("gate_out")),
    
    EMPTY_RETURN(String.valueOf("empty_return")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    EndEventEnum(String value) {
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
    public static EndEventEnum fromValue(String value) {
      for (EndEventEnum b : EndEventEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_END_EVENT = "end_event";
  @jakarta.annotation.Nonnull
  private EndEventEnum endEvent;

  /**
   * How &#x60;from_day&#x60; counts. &#x60;absolute&#x60; counts from the start event, so the first tier starts right after the free days; &#x60;relative&#x60; counts from the first day after the free days, so the first tier is day 1.
   */
  public enum TierModeEnum {
    ABSOLUTE(String.valueOf("absolute")),
    
    RELATIVE(String.valueOf("relative")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    TierModeEnum(String value) {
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
    public static TierModeEnum fromValue(String value) {
      for (TierModeEnum b : TierModeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_TIER_MODE = "tier_mode";
  @jakarta.annotation.Nonnull
  private TierModeEnum tierMode;

  public static final String JSON_PROPERTY_CURRENCY = "currency";
  @jakarta.annotation.Nonnull
  private String currency;

  public static final String JSON_PROPERTY_TIERS = "tiers";
  @jakarta.annotation.Nonnull
  private List<FreeTimeBucketTiersInner> tiers = new ArrayList<>();

  public static final String JSON_PROPERTY_PLUG_IN_INCLUDED = "plug_in_included";
  @jakarta.annotation.Nullable
  private Boolean plugInIncluded;

  /**
   * What a rate is charged per. &#x60;teu_day&#x60; is per TEU and day (a 20-foot box counts one, a 40-foot or 45-foot box two).
   */
  public enum RateUnitEnum {
    CONTAINER_DAY(String.valueOf("container_day")),
    
    TEU_DAY(String.valueOf("teu_day")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    RateUnitEnum(String value) {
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
    public static RateUnitEnum fromValue(String value) {
      for (RateUnitEnum b : RateUnitEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_RATE_UNIT = "rate_unit";
  @jakarta.annotation.Nonnull
  private RateUnitEnum rateUnit;

  /**
   * When charging starts after the free days. &#x60;next_working_day&#x60; skips a weekend that follows the free days.
   */
  public enum ChargeStartEnum {
    NEXT_DAY(String.valueOf("next_day")),
    
    NEXT_WORKING_DAY(String.valueOf("next_working_day")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    ChargeStartEnum(String value) {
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
    public static ChargeStartEnum fromValue(String value) {
      for (ChargeStartEnum b : ChargeStartEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_CHARGE_START = "charge_start";
  @jakarta.annotation.Nonnull
  private ChargeStartEnum chargeStart;

  public FreeTimeBucket() { 
  }

  public FreeTimeBucket kind(@jakarta.annotation.Nonnull KindEnum kind) {
    this.kind = kind;
    return this;
  }

  /**
   * What is charged. &#x60;combined&#x60; is one demurrage and detention allowance from discharge to empty return; &#x60;storage&#x60; is terminal storage and &#x60;plug_in&#x60; reefer power.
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


  public FreeTimeBucket freeDays(@jakarta.annotation.Nonnull Integer freeDays) {
    this.freeDays = freeDays;
    return this;
  }

  /**
   * How many days are free before the first tier applies.
   * @return freeDays
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getFreeDays() {
    return freeDays;
  }


  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFreeDays(@jakarta.annotation.Nonnull Integer freeDays) {
    this.freeDays = freeDays;
  }


  public FreeTimeBucket freeDaysBasis(@jakarta.annotation.Nonnull FreeDaysBasisEnum freeDaysBasis) {
    this.freeDaysBasis = freeDaysBasis;
    return this;
  }

  /**
   * Whether the free days count calendar days or working days.
   * @return freeDaysBasis
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS_BASIS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public FreeDaysBasisEnum getFreeDaysBasis() {
    return freeDaysBasis;
  }


  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS_BASIS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFreeDaysBasis(@jakarta.annotation.Nonnull FreeDaysBasisEnum freeDaysBasis) {
    this.freeDaysBasis = freeDaysBasis;
  }


  public FreeTimeBucket chargeBasis(@jakarta.annotation.Nonnull ChargeBasisEnum chargeBasis) {
    this.chargeBasis = chargeBasis;
    return this;
  }

  /**
   * Whether the days after the free days are charged by calendar days or working days.
   * @return chargeBasis
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CHARGE_BASIS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ChargeBasisEnum getChargeBasis() {
    return chargeBasis;
  }


  @JsonProperty(value = JSON_PROPERTY_CHARGE_BASIS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChargeBasis(@jakarta.annotation.Nonnull ChargeBasisEnum chargeBasis) {
    this.chargeBasis = chargeBasis;
  }


  public FreeTimeBucket countStartDay(@jakarta.annotation.Nonnull Boolean countStartDay) {
    this.countStartDay = countStartDay;
    return this;
  }

  /**
   * Whether the day the clock starts counts as day 1.
   * @return countStartDay
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_COUNT_START_DAY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getCountStartDay() {
    return countStartDay;
  }


  @JsonProperty(value = JSON_PROPERTY_COUNT_START_DAY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCountStartDay(@jakarta.annotation.Nonnull Boolean countStartDay) {
    this.countStartDay = countStartDay;
  }


  public FreeTimeBucket startEvent(@jakarta.annotation.Nonnull StartEventEnum startEvent) {
    this.startEvent = startEvent;
    return this;
  }

  /**
   * The event that starts the clock.
   * @return startEvent
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_START_EVENT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public StartEventEnum getStartEvent() {
    return startEvent;
  }


  @JsonProperty(value = JSON_PROPERTY_START_EVENT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setStartEvent(@jakarta.annotation.Nonnull StartEventEnum startEvent) {
    this.startEvent = startEvent;
  }


  public FreeTimeBucket endEvent(@jakarta.annotation.Nonnull EndEventEnum endEvent) {
    this.endEvent = endEvent;
    return this;
  }

  /**
   * The event that stops the clock.
   * @return endEvent
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_END_EVENT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public EndEventEnum getEndEvent() {
    return endEvent;
  }


  @JsonProperty(value = JSON_PROPERTY_END_EVENT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEndEvent(@jakarta.annotation.Nonnull EndEventEnum endEvent) {
    this.endEvent = endEvent;
  }


  public FreeTimeBucket tierMode(@jakarta.annotation.Nonnull TierModeEnum tierMode) {
    this.tierMode = tierMode;
    return this;
  }

  /**
   * How &#x60;from_day&#x60; counts. &#x60;absolute&#x60; counts from the start event, so the first tier starts right after the free days; &#x60;relative&#x60; counts from the first day after the free days, so the first tier is day 1.
   * @return tierMode
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TIER_MODE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TierModeEnum getTierMode() {
    return tierMode;
  }


  @JsonProperty(value = JSON_PROPERTY_TIER_MODE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTierMode(@jakarta.annotation.Nonnull TierModeEnum tierMode) {
    this.tierMode = tierMode;
  }


  public FreeTimeBucket currency(@jakarta.annotation.Nonnull String currency) {
    this.currency = currency;
    return this;
  }

  /**
   * The ISO 4217 currency code of the rates, such as &#x60;EUR&#x60;.
   * @return currency
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CURRENCY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCurrency() {
    return currency;
  }


  @JsonProperty(value = JSON_PROPERTY_CURRENCY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCurrency(@jakarta.annotation.Nonnull String currency) {
    this.currency = currency;
  }


  public FreeTimeBucket tiers(@jakarta.annotation.Nonnull List<FreeTimeBucketTiersInner> tiers) {
    this.tiers = tiers;
    return this;
  }

  public FreeTimeBucket addTiersItem(FreeTimeBucketTiersInner tiersItem) {
    if (this.tiers == null) {
      this.tiers = new ArrayList<>();
    }
    this.tiers.add(tiersItem);
    return this;
  }

  /**
   * The rate tiers in day order. A tier&#39;s &#x60;rate&#x60; applies from its &#x60;from_day&#x60; on, until the next tier.
   * @return tiers
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TIERS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FreeTimeBucketTiersInner> getTiers() {
    return tiers;
  }


  @JsonProperty(value = JSON_PROPERTY_TIERS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTiers(@jakarta.annotation.Nonnull List<FreeTimeBucketTiersInner> tiers) {
    this.tiers = tiers;
  }


  public FreeTimeBucket plugInIncluded(@jakarta.annotation.Nullable Boolean plugInIncluded) {
    this.plugInIncluded = plugInIncluded;
    return this;
  }

  /**
   * For a storage charge, whether reefer plug-in is already part of its rates. Null when not stated.
   * @return plugInIncluded
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PLUG_IN_INCLUDED, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getPlugInIncluded() {
    return plugInIncluded;
  }


  @JsonProperty(value = JSON_PROPERTY_PLUG_IN_INCLUDED, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPlugInIncluded(@jakarta.annotation.Nullable Boolean plugInIncluded) {
    this.plugInIncluded = plugInIncluded;
  }


  public FreeTimeBucket rateUnit(@jakarta.annotation.Nonnull RateUnitEnum rateUnit) {
    this.rateUnit = rateUnit;
    return this;
  }

  /**
   * What a rate is charged per. &#x60;teu_day&#x60; is per TEU and day (a 20-foot box counts one, a 40-foot or 45-foot box two).
   * @return rateUnit
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_RATE_UNIT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public RateUnitEnum getRateUnit() {
    return rateUnit;
  }


  @JsonProperty(value = JSON_PROPERTY_RATE_UNIT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRateUnit(@jakarta.annotation.Nonnull RateUnitEnum rateUnit) {
    this.rateUnit = rateUnit;
  }


  public FreeTimeBucket chargeStart(@jakarta.annotation.Nonnull ChargeStartEnum chargeStart) {
    this.chargeStart = chargeStart;
    return this;
  }

  /**
   * When charging starts after the free days. &#x60;next_working_day&#x60; skips a weekend that follows the free days.
   * @return chargeStart
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CHARGE_START, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ChargeStartEnum getChargeStart() {
    return chargeStart;
  }


  @JsonProperty(value = JSON_PROPERTY_CHARGE_START, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChargeStart(@jakarta.annotation.Nonnull ChargeStartEnum chargeStart) {
    this.chargeStart = chargeStart;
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
  public FreeTimeBucket putAdditionalProperty(String key, Object value) {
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
   * Return true if this FreeTimeBucket object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    FreeTimeBucket freeTimeBucket = (FreeTimeBucket) o;
    return Objects.equals(this.kind, freeTimeBucket.kind) &&
        Objects.equals(this.freeDays, freeTimeBucket.freeDays) &&
        Objects.equals(this.freeDaysBasis, freeTimeBucket.freeDaysBasis) &&
        Objects.equals(this.chargeBasis, freeTimeBucket.chargeBasis) &&
        Objects.equals(this.countStartDay, freeTimeBucket.countStartDay) &&
        Objects.equals(this.startEvent, freeTimeBucket.startEvent) &&
        Objects.equals(this.endEvent, freeTimeBucket.endEvent) &&
        Objects.equals(this.tierMode, freeTimeBucket.tierMode) &&
        Objects.equals(this.currency, freeTimeBucket.currency) &&
        Objects.equals(this.tiers, freeTimeBucket.tiers) &&
        Objects.equals(this.plugInIncluded, freeTimeBucket.plugInIncluded) &&
        Objects.equals(this.rateUnit, freeTimeBucket.rateUnit) &&
        Objects.equals(this.chargeStart, freeTimeBucket.chargeStart)&&
        Objects.equals(this.additionalProperties, freeTimeBucket.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(kind, freeDays, freeDaysBasis, chargeBasis, countStartDay, startEvent, endEvent, tierMode, currency, tiers, plugInIncluded, rateUnit, chargeStart, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class FreeTimeBucket {\n");
    sb.append("    kind: ").append(toIndentedString(kind)).append("\n");
    sb.append("    freeDays: ").append(toIndentedString(freeDays)).append("\n");
    sb.append("    freeDaysBasis: ").append(toIndentedString(freeDaysBasis)).append("\n");
    sb.append("    chargeBasis: ").append(toIndentedString(chargeBasis)).append("\n");
    sb.append("    countStartDay: ").append(toIndentedString(countStartDay)).append("\n");
    sb.append("    startEvent: ").append(toIndentedString(startEvent)).append("\n");
    sb.append("    endEvent: ").append(toIndentedString(endEvent)).append("\n");
    sb.append("    tierMode: ").append(toIndentedString(tierMode)).append("\n");
    sb.append("    currency: ").append(toIndentedString(currency)).append("\n");
    sb.append("    tiers: ").append(toIndentedString(tiers)).append("\n");
    sb.append("    plugInIncluded: ").append(toIndentedString(plugInIncluded)).append("\n");
    sb.append("    rateUnit: ").append(toIndentedString(rateUnit)).append("\n");
    sb.append("    chargeStart: ").append(toIndentedString(chargeStart)).append("\n");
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

    // add `kind` to the URL query string
    if (getKind() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%skind%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getKind()))));
    }

    // add `free_days` to the URL query string
    if (getFreeDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreeDays()))));
    }

    // add `free_days_basis` to the URL query string
    if (getFreeDaysBasis() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_days_basis%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreeDaysBasis()))));
    }

    // add `charge_basis` to the URL query string
    if (getChargeBasis() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scharge_basis%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getChargeBasis()))));
    }

    // add `count_start_day` to the URL query string
    if (getCountStartDay() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scount_start_day%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCountStartDay()))));
    }

    // add `start_event` to the URL query string
    if (getStartEvent() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstart_event%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStartEvent()))));
    }

    // add `end_event` to the URL query string
    if (getEndEvent() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%send_event%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEndEvent()))));
    }

    // add `tier_mode` to the URL query string
    if (getTierMode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stier_mode%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTierMode()))));
    }

    // add `currency` to the URL query string
    if (getCurrency() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scurrency%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCurrency()))));
    }

    // add `tiers` to the URL query string
    if (getTiers() != null) {
      for (int i = 0; i < getTiers().size(); i++) {
        if (getTiers().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%stiers%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getTiers().get(i)))));
        }
      }
    }

    // add `plug_in_included` to the URL query string
    if (getPlugInIncluded() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%splug_in_included%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPlugInIncluded()))));
    }

    // add `rate_unit` to the URL query string
    if (getRateUnit() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%srate_unit%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getRateUnit()))));
    }

    // add `charge_start` to the URL query string
    if (getChargeStart() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scharge_start%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getChargeStart()))));
    }

    return joiner.toString();
  }
}

