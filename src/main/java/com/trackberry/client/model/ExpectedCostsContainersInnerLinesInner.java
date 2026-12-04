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
import com.trackberry.client.model.ExpectedCostsContainersInnerLinesInnerFreePeriod;
import com.trackberry.client.model.ExpectedCostsContainersInnerLinesInnerNextChange;
import com.trackberry.client.model.ExpectedCostsContainersInnerLinesInnerOrigin;
import java.math.BigDecimal;
import java.util.Arrays;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * ExpectedCostsContainersInnerLinesInner
 */
@JsonPropertyOrder({
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_KIND,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_STATE,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_ORIGIN,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_FREE_DAYS,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_FREE_PERIOD,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_CHARGED_DAYS,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_CURRENCY,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_AMOUNT,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_UPPER_AMOUNT,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_RATE,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_NEXT_CHANGE,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_LOWER_BOUND,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_ESTIMATE,
  ExpectedCostsContainersInnerLinesInner.JSON_PROPERTY_TERMINAL_ASSUMED
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ExpectedCostsContainersInnerLinesInner {
  /**
   * The charge: demurrage, detention, combined (one allowance for both), storage or plug_in.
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

  /**
   * Where the charge stands: not_started, running, final, or end_not_reported when the end was never reported.
   */
  public enum StateEnum {
    NOT_STARTED(String.valueOf("not_started")),
    
    RUNNING(String.valueOf("running")),
    
    FINAL(String.valueOf("final")),
    
    END_NOT_REPORTED(String.valueOf("end_not_reported")),
    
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

  public static final String JSON_PROPERTY_ORIGIN = "origin";
  @jakarta.annotation.Nonnull
  private ExpectedCostsContainersInnerLinesInnerOrigin origin;

  public static final String JSON_PROPERTY_FREE_DAYS = "free_days";
  @jakarta.annotation.Nullable
  private Integer freeDays;

  public static final String JSON_PROPERTY_FREE_PERIOD = "free_period";
  @jakarta.annotation.Nullable
  private ExpectedCostsContainersInnerLinesInnerFreePeriod freePeriod;

  public static final String JSON_PROPERTY_CHARGED_DAYS = "charged_days";
  @jakarta.annotation.Nullable
  private Integer chargedDays;

  public static final String JSON_PROPERTY_CURRENCY = "currency";
  @jakarta.annotation.Nullable
  private String currency;

  public static final String JSON_PROPERTY_AMOUNT = "amount";
  @jakarta.annotation.Nullable
  private BigDecimal amount;

  public static final String JSON_PROPERTY_UPPER_AMOUNT = "upper_amount";
  @jakarta.annotation.Nullable
  private BigDecimal upperAmount;

  public static final String JSON_PROPERTY_RATE = "rate";
  @jakarta.annotation.Nullable
  private BigDecimal rate;

  public static final String JSON_PROPERTY_NEXT_CHANGE = "next_change";
  @jakarta.annotation.Nullable
  private ExpectedCostsContainersInnerLinesInnerNextChange nextChange;

  public static final String JSON_PROPERTY_LOWER_BOUND = "lower_bound";
  @jakarta.annotation.Nonnull
  private Boolean lowerBound;

  public static final String JSON_PROPERTY_ESTIMATE = "estimate";
  @jakarta.annotation.Nonnull
  private Boolean estimate;

  public static final String JSON_PROPERTY_TERMINAL_ASSUMED = "terminal_assumed";
  @jakarta.annotation.Nonnull
  private Boolean terminalAssumed;

  public ExpectedCostsContainersInnerLinesInner() { 
  }

  public ExpectedCostsContainersInnerLinesInner kind(@jakarta.annotation.Nonnull KindEnum kind) {
    this.kind = kind;
    return this;
  }

  /**
   * The charge: demurrage, detention, combined (one allowance for both), storage or plug_in.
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


  public ExpectedCostsContainersInnerLinesInner state(@jakarta.annotation.Nonnull StateEnum state) {
    this.state = state;
    return this;
  }

  /**
   * Where the charge stands: not_started, running, final, or end_not_reported when the end was never reported.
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


  public ExpectedCostsContainersInnerLinesInner origin(@jakarta.annotation.Nonnull ExpectedCostsContainersInnerLinesInnerOrigin origin) {
    this.origin = origin;
    return this;
  }

  /**
   * Get origin
   * @return origin
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ORIGIN, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ExpectedCostsContainersInnerLinesInnerOrigin getOrigin() {
    return origin;
  }


  @JsonProperty(value = JSON_PROPERTY_ORIGIN, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOrigin(@jakarta.annotation.Nonnull ExpectedCostsContainersInnerLinesInnerOrigin origin) {
    this.origin = origin;
  }


  public ExpectedCostsContainersInnerLinesInner freeDays(@jakarta.annotation.Nullable Integer freeDays) {
    this.freeDays = freeDays;
    return this;
  }

  /**
   * The free days of the charge. Null when none apply.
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


  public ExpectedCostsContainersInnerLinesInner freePeriod(@jakarta.annotation.Nullable ExpectedCostsContainersInnerLinesInnerFreePeriod freePeriod) {
    this.freePeriod = freePeriod;
    return this;
  }

  /**
   * Get freePeriod
   * @return freePeriod
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FREE_PERIOD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ExpectedCostsContainersInnerLinesInnerFreePeriod getFreePeriod() {
    return freePeriod;
  }


  @JsonProperty(value = JSON_PROPERTY_FREE_PERIOD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFreePeriod(@jakarta.annotation.Nullable ExpectedCostsContainersInnerLinesInnerFreePeriod freePeriod) {
    this.freePeriod = freePeriod;
  }


  public ExpectedCostsContainersInnerLinesInner chargedDays(@jakarta.annotation.Nullable Integer chargedDays) {
    this.chargedDays = chargedDays;
    return this;
  }

  /**
   * The days charged so far. Null while nothing has started.
   * @return chargedDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CHARGED_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getChargedDays() {
    return chargedDays;
  }


  @JsonProperty(value = JSON_PROPERTY_CHARGED_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChargedDays(@jakarta.annotation.Nullable Integer chargedDays) {
    this.chargedDays = chargedDays;
  }


  public ExpectedCostsContainersInnerLinesInner currency(@jakarta.annotation.Nullable String currency) {
    this.currency = currency;
    return this;
  }

  /**
   * The currency code of the amounts of this line.
   * @return currency
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CURRENCY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCurrency() {
    return currency;
  }


  @JsonProperty(value = JSON_PROPERTY_CURRENCY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCurrency(@jakarta.annotation.Nullable String currency) {
    this.currency = currency;
  }


  public ExpectedCostsContainersInnerLinesInner amount(@jakarta.annotation.Nullable BigDecimal amount) {
    this.amount = amount;
    return this;
  }

  /**
   * Charged so far. Null while the rates are unknown.
   * @return amount
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_AMOUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getAmount() {
    return amount;
  }


  @JsonProperty(value = JSON_PROPERTY_AMOUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAmount(@jakarta.annotation.Nullable BigDecimal amount) {
    this.amount = amount;
  }


  public ExpectedCostsContainersInnerLinesInner upperAmount(@jakarta.annotation.Nullable BigDecimal upperAmount) {
    this.upperAmount = upperAmount;
    return this;
  }

  /**
   * The most a lower-bound line can have cost, when a ceiling is known.
   * @return upperAmount
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_UPPER_AMOUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getUpperAmount() {
    return upperAmount;
  }


  @JsonProperty(value = JSON_PROPERTY_UPPER_AMOUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUpperAmount(@jakarta.annotation.Nullable BigDecimal upperAmount) {
    this.upperAmount = upperAmount;
  }


  public ExpectedCostsContainersInnerLinesInner rate(@jakarta.annotation.Nullable BigDecimal rate) {
    this.rate = rate;
    return this;
  }

  /**
   * The daily rate being charged now (0 while the days are free). Only for a running line with known rates.
   * @return rate
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_RATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getRate() {
    return rate;
  }


  @JsonProperty(value = JSON_PROPERTY_RATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRate(@jakarta.annotation.Nullable BigDecimal rate) {
    this.rate = rate;
  }


  public ExpectedCostsContainersInnerLinesInner nextChange(@jakarta.annotation.Nullable ExpectedCostsContainersInnerLinesInnerNextChange nextChange) {
    this.nextChange = nextChange;
    return this;
  }

  /**
   * Get nextChange
   * @return nextChange
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_NEXT_CHANGE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ExpectedCostsContainersInnerLinesInnerNextChange getNextChange() {
    return nextChange;
  }


  @JsonProperty(value = JSON_PROPERTY_NEXT_CHANGE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNextChange(@jakarta.annotation.Nullable ExpectedCostsContainersInnerLinesInnerNextChange nextChange) {
    this.nextChange = nextChange;
  }


  public ExpectedCostsContainersInnerLinesInner lowerBound(@jakarta.annotation.Nonnull Boolean lowerBound) {
    this.lowerBound = lowerBound;
    return this;
  }

  /**
   * True when the figure is a minimum because the end of the stay was never reported.
   * @return lowerBound
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_LOWER_BOUND, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getLowerBound() {
    return lowerBound;
  }


  @JsonProperty(value = JSON_PROPERTY_LOWER_BOUND, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLowerBound(@jakarta.annotation.Nonnull Boolean lowerBound) {
    this.lowerBound = lowerBound;
  }


  public ExpectedCostsContainersInnerLinesInner estimate(@jakarta.annotation.Nonnull Boolean estimate) {
    this.estimate = estimate;
    return this;
  }

  /**
   * True when the figure is an estimate from a terminal&#39;s maximum rate. It is never added into a total.
   * @return estimate
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ESTIMATE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getEstimate() {
    return estimate;
  }


  @JsonProperty(value = JSON_PROPERTY_ESTIMATE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEstimate(@jakarta.annotation.Nonnull Boolean estimate) {
    this.estimate = estimate;
  }


  public ExpectedCostsContainersInnerLinesInner terminalAssumed(@jakarta.annotation.Nonnull Boolean terminalAssumed) {
    this.terminalAssumed = terminalAssumed;
    return this;
  }

  /**
   * True when the terminal was not known, so the port&#39;s default or dearest terminal was priced.
   * @return terminalAssumed
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TERMINAL_ASSUMED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getTerminalAssumed() {
    return terminalAssumed;
  }


  @JsonProperty(value = JSON_PROPERTY_TERMINAL_ASSUMED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTerminalAssumed(@jakarta.annotation.Nonnull Boolean terminalAssumed) {
    this.terminalAssumed = terminalAssumed;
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
  public ExpectedCostsContainersInnerLinesInner putAdditionalProperty(String key, Object value) {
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
   * Return true if this ExpectedCosts_containers_inner_lines_inner object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ExpectedCostsContainersInnerLinesInner expectedCostsContainersInnerLinesInner = (ExpectedCostsContainersInnerLinesInner) o;
    return Objects.equals(this.kind, expectedCostsContainersInnerLinesInner.kind) &&
        Objects.equals(this.state, expectedCostsContainersInnerLinesInner.state) &&
        Objects.equals(this.origin, expectedCostsContainersInnerLinesInner.origin) &&
        Objects.equals(this.freeDays, expectedCostsContainersInnerLinesInner.freeDays) &&
        Objects.equals(this.freePeriod, expectedCostsContainersInnerLinesInner.freePeriod) &&
        Objects.equals(this.chargedDays, expectedCostsContainersInnerLinesInner.chargedDays) &&
        Objects.equals(this.currency, expectedCostsContainersInnerLinesInner.currency) &&
        Objects.equals(this.amount, expectedCostsContainersInnerLinesInner.amount) &&
        Objects.equals(this.upperAmount, expectedCostsContainersInnerLinesInner.upperAmount) &&
        Objects.equals(this.rate, expectedCostsContainersInnerLinesInner.rate) &&
        Objects.equals(this.nextChange, expectedCostsContainersInnerLinesInner.nextChange) &&
        Objects.equals(this.lowerBound, expectedCostsContainersInnerLinesInner.lowerBound) &&
        Objects.equals(this.estimate, expectedCostsContainersInnerLinesInner.estimate) &&
        Objects.equals(this.terminalAssumed, expectedCostsContainersInnerLinesInner.terminalAssumed)&&
        Objects.equals(this.additionalProperties, expectedCostsContainersInnerLinesInner.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(kind, state, origin, freeDays, freePeriod, chargedDays, currency, amount, upperAmount, rate, nextChange, lowerBound, estimate, terminalAssumed, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ExpectedCostsContainersInnerLinesInner {\n");
    sb.append("    kind: ").append(toIndentedString(kind)).append("\n");
    sb.append("    state: ").append(toIndentedString(state)).append("\n");
    sb.append("    origin: ").append(toIndentedString(origin)).append("\n");
    sb.append("    freeDays: ").append(toIndentedString(freeDays)).append("\n");
    sb.append("    freePeriod: ").append(toIndentedString(freePeriod)).append("\n");
    sb.append("    chargedDays: ").append(toIndentedString(chargedDays)).append("\n");
    sb.append("    currency: ").append(toIndentedString(currency)).append("\n");
    sb.append("    amount: ").append(toIndentedString(amount)).append("\n");
    sb.append("    upperAmount: ").append(toIndentedString(upperAmount)).append("\n");
    sb.append("    rate: ").append(toIndentedString(rate)).append("\n");
    sb.append("    nextChange: ").append(toIndentedString(nextChange)).append("\n");
    sb.append("    lowerBound: ").append(toIndentedString(lowerBound)).append("\n");
    sb.append("    estimate: ").append(toIndentedString(estimate)).append("\n");
    sb.append("    terminalAssumed: ").append(toIndentedString(terminalAssumed)).append("\n");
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

    // add `state` to the URL query string
    if (getState() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstate%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getState()))));
    }

    // add `origin` to the URL query string
    if (getOrigin() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOrigin()))));
    }

    // add `free_days` to the URL query string
    if (getFreeDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreeDays()))));
    }

    // add `free_period` to the URL query string
    if (getFreePeriod() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_period%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreePeriod()))));
    }

    // add `charged_days` to the URL query string
    if (getChargedDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scharged_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getChargedDays()))));
    }

    // add `currency` to the URL query string
    if (getCurrency() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scurrency%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCurrency()))));
    }

    // add `amount` to the URL query string
    if (getAmount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%samount%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAmount()))));
    }

    // add `upper_amount` to the URL query string
    if (getUpperAmount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%supper_amount%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUpperAmount()))));
    }

    // add `rate` to the URL query string
    if (getRate() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%srate%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getRate()))));
    }

    // add `next_change` to the URL query string
    if (getNextChange() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snext_change%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNextChange()))));
    }

    // add `lower_bound` to the URL query string
    if (getLowerBound() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slower_bound%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLowerBound()))));
    }

    // add `estimate` to the URL query string
    if (getEstimate() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sestimate%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEstimate()))));
    }

    // add `terminal_assumed` to the URL query string
    if (getTerminalAssumed() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sterminal_assumed%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTerminalAssumed()))));
    }

    return joiner.toString();
  }
}

