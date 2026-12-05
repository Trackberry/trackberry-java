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
import com.trackberry.client.model.ExpectedCostsContainersInnerFlagsInner;
import com.trackberry.client.model.ExpectedCostsContainersInnerIncludedInner;
import com.trackberry.client.model.ExpectedCostsContainersInnerLinesInner;
import com.trackberry.client.model.ExpectedCostsContainersInnerNotCoveredInner;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * ExpectedCostsContainersInner
 */
@JsonPropertyOrder({
  ExpectedCostsContainersInner.JSON_PROPERTY_CONTAINER_NUMBER,
  ExpectedCostsContainersInner.JSON_PROPERTY_STATE,
  ExpectedCostsContainersInner.JSON_PROPERTY_FINAL,
  ExpectedCostsContainersInner.JSON_PROPERTY_TOTALS,
  ExpectedCostsContainersInner.JSON_PROPERTY_UPPER_TOTALS,
  ExpectedCostsContainersInner.JSON_PROPERTY_ESTIMATE_TOTALS,
  ExpectedCostsContainersInner.JSON_PROPERTY_DAILY_TOTALS,
  ExpectedCostsContainersInner.JSON_PROPERTY_PLUG_IN_INCLUDED,
  ExpectedCostsContainersInner.JSON_PROPERTY_LINES,
  ExpectedCostsContainersInner.JSON_PROPERTY_FLAGS,
  ExpectedCostsContainersInner.JSON_PROPERTY_NOT_COVERED,
  ExpectedCostsContainersInner.JSON_PROPERTY_INCLUDED
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ExpectedCostsContainersInner {
  public static final String JSON_PROPERTY_CONTAINER_NUMBER = "container_number";
  @jakarta.annotation.Nullable
  private String containerNumber;

  /**
   * &#x60;end_not_reported&#x60; means a window never got its end event, so the figure is a lower bound. &#x60;incomplete&#x60; means every window ended but a figure may still be short, for example no demurrage and detention rate was found. &#x60;state&#x60; describes the priced lines: a box whose demurrage and detention is final but that also carries a terminal estimate stays &#x60;final&#x60; here, while &#x60;final&#x60; below describes the whole container and is false while an estimate stands. Only &#x60;final: true&#x60; is a complete figure.
   */
  public enum StateEnum {
    NOT_STARTED(String.valueOf("not_started")),
    
    RUNNING(String.valueOf("running")),
    
    FINAL(String.valueOf("final")),
    
    END_NOT_REPORTED(String.valueOf("end_not_reported")),
    
    INCOMPLETE(String.valueOf("incomplete")),
    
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

  public static final String JSON_PROPERTY_FINAL = "final";
  @jakarta.annotation.Nonnull
  private Boolean _final;

  public static final String JSON_PROPERTY_TOTALS = "totals";
  @jakarta.annotation.Nonnull
  private Map<String, BigDecimal> totals = new HashMap<>();

  public static final String JSON_PROPERTY_UPPER_TOTALS = "upper_totals";
  @jakarta.annotation.Nonnull
  private Map<String, BigDecimal> upperTotals = new HashMap<>();

  public static final String JSON_PROPERTY_ESTIMATE_TOTALS = "estimate_totals";
  @jakarta.annotation.Nonnull
  private Map<String, BigDecimal> estimateTotals = new HashMap<>();

  public static final String JSON_PROPERTY_DAILY_TOTALS = "daily_totals";
  @jakarta.annotation.Nonnull
  private Map<String, BigDecimal> dailyTotals = new HashMap<>();

  public static final String JSON_PROPERTY_PLUG_IN_INCLUDED = "plug_in_included";
  @jakarta.annotation.Nonnull
  private Boolean plugInIncluded;

  public static final String JSON_PROPERTY_LINES = "lines";
  @jakarta.annotation.Nonnull
  private List<ExpectedCostsContainersInnerLinesInner> lines = new ArrayList<>();

  public static final String JSON_PROPERTY_FLAGS = "flags";
  @jakarta.annotation.Nonnull
  private List<ExpectedCostsContainersInnerFlagsInner> flags = new ArrayList<>();

  public static final String JSON_PROPERTY_NOT_COVERED = "not_covered";
  @jakarta.annotation.Nonnull
  private List<ExpectedCostsContainersInnerNotCoveredInner> notCovered = new ArrayList<>();

  public static final String JSON_PROPERTY_INCLUDED = "included";
  @jakarta.annotation.Nonnull
  private List<ExpectedCostsContainersInnerIncludedInner> included = new ArrayList<>();

  public ExpectedCostsContainersInner() { 
  }

  public ExpectedCostsContainersInner containerNumber(@jakarta.annotation.Nullable String containerNumber) {
    this.containerNumber = containerNumber;
    return this;
  }

  /**
   * The container number. Null when tracking events carry none.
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


  public ExpectedCostsContainersInner state(@jakarta.annotation.Nonnull StateEnum state) {
    this.state = state;
    return this;
  }

  /**
   * &#x60;end_not_reported&#x60; means a window never got its end event, so the figure is a lower bound. &#x60;incomplete&#x60; means every window ended but a figure may still be short, for example no demurrage and detention rate was found. &#x60;state&#x60; describes the priced lines: a box whose demurrage and detention is final but that also carries a terminal estimate stays &#x60;final&#x60; here, while &#x60;final&#x60; below describes the whole container and is false while an estimate stands. Only &#x60;final: true&#x60; is a complete figure.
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


  public ExpectedCostsContainersInner _final(@jakarta.annotation.Nonnull Boolean _final) {
    this._final = _final;
    return this;
  }

  /**
   * True when the charge is final: its end event happened and nothing is missing.
   * @return _final
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_FINAL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getFinal() {
    return _final;
  }


  @JsonProperty(value = JSON_PROPERTY_FINAL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFinal(@jakarta.annotation.Nonnull Boolean _final) {
    this._final = _final;
  }


  public ExpectedCostsContainersInner totals(@jakarta.annotation.Nonnull Map<String, BigDecimal> totals) {
    this.totals = totals;
    return this;
  }

  public ExpectedCostsContainersInner putTotalsItem(String key, BigDecimal totalsItem) {
    if (this.totals == null) {
      this.totals = new HashMap<>();
    }
    this.totals.put(key, totalsItem);
    return this;
  }

  /**
   * Amount charged so far by currency code. A currency nobody charged in is absent.
   * @return totals
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TOTALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Map<String, BigDecimal> getTotals() {
    return totals;
  }


  @JsonProperty(value = JSON_PROPERTY_TOTALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTotals(@jakarta.annotation.Nonnull Map<String, BigDecimal> totals) {
    this.totals = totals;
  }


  public ExpectedCostsContainersInner upperTotals(@jakarta.annotation.Nonnull Map<String, BigDecimal> upperTotals) {
    this.upperTotals = upperTotals;
    return this;
  }

  public ExpectedCostsContainersInner putUpperTotalsItem(String key, BigDecimal upperTotalsItem) {
    if (this.upperTotals == null) {
      this.upperTotals = new HashMap<>();
    }
    this.upperTotals.put(key, upperTotalsItem);
    return this;
  }

  /**
   * &#x60;totals&#x60; with each ceiling applied, by currency code. Empty when some lower-bound figure has no known ceiling.
   * @return upperTotals
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_UPPER_TOTALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Map<String, BigDecimal> getUpperTotals() {
    return upperTotals;
  }


  @JsonProperty(value = JSON_PROPERTY_UPPER_TOTALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUpperTotals(@jakarta.annotation.Nonnull Map<String, BigDecimal> upperTotals) {
    this.upperTotals = upperTotals;
  }


  public ExpectedCostsContainersInner estimateTotals(@jakarta.annotation.Nonnull Map<String, BigDecimal> estimateTotals) {
    this.estimateTotals = estimateTotals;
    return this;
  }

  public ExpectedCostsContainersInner putEstimateTotalsItem(String key, BigDecimal estimateTotalsItem) {
    if (this.estimateTotals == null) {
      this.estimateTotals = new HashMap<>();
    }
    this.estimateTotals.put(key, estimateTotalsItem);
    return this;
  }

  /**
   * Estimates from a terminal&#39;s maximum rate by currency code. Never part of &#x60;totals&#x60;.
   * @return estimateTotals
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ESTIMATE_TOTALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Map<String, BigDecimal> getEstimateTotals() {
    return estimateTotals;
  }


  @JsonProperty(value = JSON_PROPERTY_ESTIMATE_TOTALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEstimateTotals(@jakarta.annotation.Nonnull Map<String, BigDecimal> estimateTotals) {
    this.estimateTotals = estimateTotals;
  }


  public ExpectedCostsContainersInner dailyTotals(@jakarta.annotation.Nonnull Map<String, BigDecimal> dailyTotals) {
    this.dailyTotals = dailyTotals;
    return this;
  }

  public ExpectedCostsContainersInner putDailyTotalsItem(String key, BigDecimal dailyTotalsItem) {
    if (this.dailyTotals == null) {
      this.dailyTotals = new HashMap<>();
    }
    this.dailyTotals.put(key, dailyTotalsItem);
    return this;
  }

  /**
   * What one more day adds, per currency: tomorrow&#39;s rate of every window still running. Empty once every window has ended or while tomorrow is still free.
   * @return dailyTotals
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DAILY_TOTALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Map<String, BigDecimal> getDailyTotals() {
    return dailyTotals;
  }


  @JsonProperty(value = JSON_PROPERTY_DAILY_TOTALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDailyTotals(@jakarta.annotation.Nonnull Map<String, BigDecimal> dailyTotals) {
    this.dailyTotals = dailyTotals;
  }


  public ExpectedCostsContainersInner plugInIncluded(@jakarta.annotation.Nonnull Boolean plugInIncluded) {
    this.plugInIncluded = plugInIncluded;
    return this;
  }

  /**
   * True when the storage rate already covers a reefer&#39;s plug-in, so there is no separate plug-in line.
   * @return plugInIncluded
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PLUG_IN_INCLUDED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getPlugInIncluded() {
    return plugInIncluded;
  }


  @JsonProperty(value = JSON_PROPERTY_PLUG_IN_INCLUDED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPlugInIncluded(@jakarta.annotation.Nonnull Boolean plugInIncluded) {
    this.plugInIncluded = plugInIncluded;
  }


  public ExpectedCostsContainersInner lines(@jakarta.annotation.Nonnull List<ExpectedCostsContainersInnerLinesInner> lines) {
    this.lines = lines;
    return this;
  }

  public ExpectedCostsContainersInner addLinesItem(ExpectedCostsContainersInnerLinesInner linesItem) {
    if (this.lines == null) {
      this.lines = new ArrayList<>();
    }
    this.lines.add(linesItem);
    return this;
  }

  /**
   * One line per charge, in the order demurrage and detention (or combined), storage, plug-in.
   * @return lines
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_LINES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ExpectedCostsContainersInnerLinesInner> getLines() {
    return lines;
  }


  @JsonProperty(value = JSON_PROPERTY_LINES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLines(@jakarta.annotation.Nonnull List<ExpectedCostsContainersInnerLinesInner> lines) {
    this.lines = lines;
  }


  public ExpectedCostsContainersInner flags(@jakarta.annotation.Nonnull List<ExpectedCostsContainersInnerFlagsInner> flags) {
    this.flags = flags;
    return this;
  }

  public ExpectedCostsContainersInner addFlagsItem(ExpectedCostsContainersInnerFlagsInner flagsItem) {
    if (this.flags == null) {
      this.flags = new ArrayList<>();
    }
    this.flags.add(flagsItem);
    return this;
  }

  /**
   * What to tell the user about how far to trust the figures.
   * @return flags
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_FLAGS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ExpectedCostsContainersInnerFlagsInner> getFlags() {
    return flags;
  }


  @JsonProperty(value = JSON_PROPERTY_FLAGS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFlags(@jakarta.annotation.Nonnull List<ExpectedCostsContainersInnerFlagsInner> flags) {
    this.flags = flags;
  }


  public ExpectedCostsContainersInner notCovered(@jakarta.annotation.Nonnull List<ExpectedCostsContainersInnerNotCoveredInner> notCovered) {
    this.notCovered = notCovered;
    return this;
  }

  public ExpectedCostsContainersInner addNotCoveredItem(ExpectedCostsContainersInnerNotCoveredInner notCoveredItem) {
    if (this.notCovered == null) {
      this.notCovered = new ArrayList<>();
    }
    this.notCovered.add(notCoveredItem);
    return this;
  }

  /**
   * What the figures leave out.
   * @return notCovered
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_NOT_COVERED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ExpectedCostsContainersInnerNotCoveredInner> getNotCovered() {
    return notCovered;
  }


  @JsonProperty(value = JSON_PROPERTY_NOT_COVERED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNotCovered(@jakarta.annotation.Nonnull List<ExpectedCostsContainersInnerNotCoveredInner> notCovered) {
    this.notCovered = notCovered;
  }


  public ExpectedCostsContainersInner included(@jakarta.annotation.Nonnull List<ExpectedCostsContainersInnerIncludedInner> included) {
    this.included = included;
    return this;
  }

  public ExpectedCostsContainersInner addIncludedItem(ExpectedCostsContainersInnerIncludedInner includedItem) {
    if (this.included == null) {
      this.included = new ArrayList<>();
    }
    this.included.add(includedItem);
    return this;
  }

  /**
   * Charges folded into another one, so nothing is missing.
   * @return included
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_INCLUDED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ExpectedCostsContainersInnerIncludedInner> getIncluded() {
    return included;
  }


  @JsonProperty(value = JSON_PROPERTY_INCLUDED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setIncluded(@jakarta.annotation.Nonnull List<ExpectedCostsContainersInnerIncludedInner> included) {
    this.included = included;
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
  public ExpectedCostsContainersInner putAdditionalProperty(String key, Object value) {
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
   * Return true if this ExpectedCosts_containers_inner object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ExpectedCostsContainersInner expectedCostsContainersInner = (ExpectedCostsContainersInner) o;
    return Objects.equals(this.containerNumber, expectedCostsContainersInner.containerNumber) &&
        Objects.equals(this.state, expectedCostsContainersInner.state) &&
        Objects.equals(this._final, expectedCostsContainersInner._final) &&
        Objects.equals(this.totals, expectedCostsContainersInner.totals) &&
        Objects.equals(this.upperTotals, expectedCostsContainersInner.upperTotals) &&
        Objects.equals(this.estimateTotals, expectedCostsContainersInner.estimateTotals) &&
        Objects.equals(this.dailyTotals, expectedCostsContainersInner.dailyTotals) &&
        Objects.equals(this.plugInIncluded, expectedCostsContainersInner.plugInIncluded) &&
        Objects.equals(this.lines, expectedCostsContainersInner.lines) &&
        Objects.equals(this.flags, expectedCostsContainersInner.flags) &&
        Objects.equals(this.notCovered, expectedCostsContainersInner.notCovered) &&
        Objects.equals(this.included, expectedCostsContainersInner.included)&&
        Objects.equals(this.additionalProperties, expectedCostsContainersInner.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(containerNumber, state, _final, totals, upperTotals, estimateTotals, dailyTotals, plugInIncluded, lines, flags, notCovered, included, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ExpectedCostsContainersInner {\n");
    sb.append("    containerNumber: ").append(toIndentedString(containerNumber)).append("\n");
    sb.append("    state: ").append(toIndentedString(state)).append("\n");
    sb.append("    _final: ").append(toIndentedString(_final)).append("\n");
    sb.append("    totals: ").append(toIndentedString(totals)).append("\n");
    sb.append("    upperTotals: ").append(toIndentedString(upperTotals)).append("\n");
    sb.append("    estimateTotals: ").append(toIndentedString(estimateTotals)).append("\n");
    sb.append("    dailyTotals: ").append(toIndentedString(dailyTotals)).append("\n");
    sb.append("    plugInIncluded: ").append(toIndentedString(plugInIncluded)).append("\n");
    sb.append("    lines: ").append(toIndentedString(lines)).append("\n");
    sb.append("    flags: ").append(toIndentedString(flags)).append("\n");
    sb.append("    notCovered: ").append(toIndentedString(notCovered)).append("\n");
    sb.append("    included: ").append(toIndentedString(included)).append("\n");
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

    // add `container_number` to the URL query string
    if (getContainerNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontainer_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContainerNumber()))));
    }

    // add `state` to the URL query string
    if (getState() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstate%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getState()))));
    }

    // add `final` to the URL query string
    if (getFinal() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfinal%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFinal()))));
    }

    // add `totals` to the URL query string
    if (getTotals() != null) {
      for (String _key : getTotals().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%stotals%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getTotals().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getTotals().get(_key)))));
      }
    }

    // add `upper_totals` to the URL query string
    if (getUpperTotals() != null) {
      for (String _key : getUpperTotals().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%supper_totals%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getUpperTotals().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getUpperTotals().get(_key)))));
      }
    }

    // add `estimate_totals` to the URL query string
    if (getEstimateTotals() != null) {
      for (String _key : getEstimateTotals().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sestimate_totals%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getEstimateTotals().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getEstimateTotals().get(_key)))));
      }
    }

    // add `daily_totals` to the URL query string
    if (getDailyTotals() != null) {
      for (String _key : getDailyTotals().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sdaily_totals%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getDailyTotals().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getDailyTotals().get(_key)))));
      }
    }

    // add `plug_in_included` to the URL query string
    if (getPlugInIncluded() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%splug_in_included%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPlugInIncluded()))));
    }

    // add `lines` to the URL query string
    if (getLines() != null) {
      for (int i = 0; i < getLines().size(); i++) {
        if (getLines().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%slines%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getLines().get(i)))));
        }
      }
    }

    // add `flags` to the URL query string
    if (getFlags() != null) {
      for (int i = 0; i < getFlags().size(); i++) {
        if (getFlags().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sflags%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getFlags().get(i)))));
        }
      }
    }

    // add `not_covered` to the URL query string
    if (getNotCovered() != null) {
      for (int i = 0; i < getNotCovered().size(); i++) {
        if (getNotCovered().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%snot_covered%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getNotCovered().get(i)))));
        }
      }
    }

    // add `included` to the URL query string
    if (getIncluded() != null) {
      for (int i = 0; i < getIncluded().size(); i++) {
        if (getIncluded().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sincluded%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getIncluded().get(i)))));
        }
      }
    }

    return joiner.toString();
  }
}

