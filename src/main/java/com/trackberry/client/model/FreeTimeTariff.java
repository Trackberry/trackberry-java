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
import com.trackberry.client.model.FreeTimeTariffIncludedInner;
import com.trackberry.client.model.FreeTimeTariffNotCoveredInner;
import com.trackberry.client.model.FreeTimeTariffRulesInner;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One version of a demurrage, detention or storage tariff Trackberry maintains from what a carrier or terminal publishes. The last source an expected cost falls back to, after the shipment&#39;s own free days and the organization&#39;s confirmed rules. The same for every organization; read only. It has a &#x60;key&#x60; and no numeric id.
 */
@JsonPropertyOrder({
  FreeTimeTariff.JSON_PROPERTY_OBJECT,
  FreeTimeTariff.JSON_PROPERTY_KEY,
  FreeTimeTariff.JSON_PROPERTY_KIND,
  FreeTimeTariff.JSON_PROPERTY_CARRIER_NAME,
  FreeTimeTariff.JSON_PROPERTY_TERMINAL_NAME,
  FreeTimeTariff.JSON_PROPERTY_TERMINALS,
  FreeTimeTariff.JSON_PROPERTY_COUNTRY_CODE,
  FreeTimeTariff.JSON_PROPERTY_VALID_FROM,
  FreeTimeTariff.JSON_PROPERTY_VALID_TO,
  FreeTimeTariff.JSON_PROPERTY_PRICE_DATE_BASIS,
  FreeTimeTariff.JSON_PROPERTY_BILLED_TO,
  FreeTimeTariff.JSON_PROPERTY_CHARGE_TYPE,
  FreeTimeTariff.JSON_PROPERTY_SOURCE_URL,
  FreeTimeTariff.JSON_PROPERTY_CHECKED_ON,
  FreeTimeTariff.JSON_PROPERTY_RULES,
  FreeTimeTariff.JSON_PROPERTY_NOT_COVERED,
  FreeTimeTariff.JSON_PROPERTY_INCLUDED
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class FreeTimeTariff {
  /**
   * Always &#x60;free_time_tariff&#x60;.
   */
  public enum ObjectEnum {
    FREE_TIME_TARIFF(String.valueOf("free_time_tariff")),
    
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

  public static final String JSON_PROPERTY_KEY = "key";
  @jakarta.annotation.Nonnull
  private String key;

  /**
   * &#x60;carrier&#x60; for a shipping line&#39;s demurrage and detention (or combined D&amp;D); &#x60;terminal&#x60; for a terminal&#39;s storage and plug-in charges.
   */
  public enum KindEnum {
    CARRIER(String.valueOf("carrier")),
    
    TERMINAL(String.valueOf("terminal")),
    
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

  public static final String JSON_PROPERTY_CARRIER_NAME = "carrier_name";
  @jakarta.annotation.Nullable
  private String carrierName;

  public static final String JSON_PROPERTY_TERMINAL_NAME = "terminal_name";
  @jakarta.annotation.Nullable
  private String terminalName;

  public static final String JSON_PROPERTY_TERMINALS = "terminals";
  @jakarta.annotation.Nonnull
  private List<String> terminals = new ArrayList<>();

  public static final String JSON_PROPERTY_COUNTRY_CODE = "country_code";
  @jakarta.annotation.Nonnull
  private String countryCode;

  public static final String JSON_PROPERTY_VALID_FROM = "valid_from";
  @jakarta.annotation.Nonnull
  private LocalDate validFrom;

  public static final String JSON_PROPERTY_VALID_TO = "valid_to";
  @jakarta.annotation.Nullable
  private LocalDate validTo;

  /**
   * Which shipment date picks the version, the first vessel&#39;s departure or the discharge.
   */
  public enum PriceDateBasisEnum {
    DEPARTURE(String.valueOf("departure")),
    
    DISCHARGE(String.valueOf("discharge")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    PriceDateBasisEnum(String value) {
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
    public static PriceDateBasisEnum fromValue(String value) {
      for (PriceDateBasisEnum b : PriceDateBasisEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_PRICE_DATE_BASIS = "price_date_basis";
  @jakarta.annotation.Nonnull
  private PriceDateBasisEnum priceDateBasis;

  /**
   * For a terminal tariff, who the terminal invoices. A charge billed to the &#x60;line&#x60; is shown for reference and is not added to an expected cost. Null for a carrier tariff.
   */
  public enum BilledToEnum {
    MERCHANT(String.valueOf("merchant")),
    
    LINE(String.valueOf("line")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    BilledToEnum(String value) {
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
    public static BilledToEnum fromValue(String value) {
      for (BilledToEnum b : BilledToEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_BILLED_TO = "billed_to";
  @jakarta.annotation.Nullable
  private BilledToEnum billedTo;

  /**
   * For a terminal tariff, whether the figures are a published &#x60;charge&#x60; or a &#x60;cap&#x60;, the maximum a terminal may charge, used only as an estimate. Null for a carrier tariff.
   */
  public enum ChargeTypeEnum {
    CHARGE(String.valueOf("charge")),
    
    CAP(String.valueOf("cap")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    ChargeTypeEnum(String value) {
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
    public static ChargeTypeEnum fromValue(String value) {
      for (ChargeTypeEnum b : ChargeTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_CHARGE_TYPE = "charge_type";
  @jakarta.annotation.Nullable
  private ChargeTypeEnum chargeType;

  public static final String JSON_PROPERTY_SOURCE_URL = "source_url";
  @jakarta.annotation.Nullable
  private String sourceUrl;

  public static final String JSON_PROPERTY_CHECKED_ON = "checked_on";
  @jakarta.annotation.Nullable
  private LocalDate checkedOn;

  public static final String JSON_PROPERTY_RULES = "rules";
  @jakarta.annotation.Nonnull
  private List<FreeTimeTariffRulesInner> rules = new ArrayList<>();

  public static final String JSON_PROPERTY_NOT_COVERED = "not_covered";
  @jakarta.annotation.Nonnull
  private List<FreeTimeTariffNotCoveredInner> notCovered = new ArrayList<>();

  public static final String JSON_PROPERTY_INCLUDED = "included";
  @jakarta.annotation.Nonnull
  private List<FreeTimeTariffIncludedInner> included = new ArrayList<>();

  public FreeTimeTariff() { 
  }

  public FreeTimeTariff _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;free_time_tariff&#x60;.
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


  public FreeTimeTariff key(@jakarta.annotation.Nonnull String key) {
    this.key = key;
    return this;
  }

  /**
   * The tariff version&#39;s key, such as &#x60;maersk-es-2026-08&#x60;. Use it as &#x60;starting_after&#x60; to page.
   * @return key
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_KEY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getKey() {
    return key;
  }


  @JsonProperty(value = JSON_PROPERTY_KEY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setKey(@jakarta.annotation.Nonnull String key) {
    this.key = key;
  }


  public FreeTimeTariff kind(@jakarta.annotation.Nonnull KindEnum kind) {
    this.kind = kind;
    return this;
  }

  /**
   * &#x60;carrier&#x60; for a shipping line&#39;s demurrage and detention (or combined D&amp;D); &#x60;terminal&#x60; for a terminal&#39;s storage and plug-in charges.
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


  public FreeTimeTariff carrierName(@jakarta.annotation.Nullable String carrierName) {
    this.carrierName = carrierName;
    return this;
  }

  /**
   * The carrier. Null for a terminal tariff.
   * @return carrierName
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CARRIER_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCarrierName() {
    return carrierName;
  }


  @JsonProperty(value = JSON_PROPERTY_CARRIER_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCarrierName(@jakarta.annotation.Nullable String carrierName) {
    this.carrierName = carrierName;
  }


  public FreeTimeTariff terminalName(@jakarta.annotation.Nullable String terminalName) {
    this.terminalName = terminalName;
    return this;
  }

  /**
   * The terminal or group of terminals. Null for a carrier tariff.
   * @return terminalName
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TERMINAL_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getTerminalName() {
    return terminalName;
  }


  @JsonProperty(value = JSON_PROPERTY_TERMINAL_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTerminalName(@jakarta.annotation.Nullable String terminalName) {
    this.terminalName = terminalName;
  }


  public FreeTimeTariff terminals(@jakarta.annotation.Nonnull List<String> terminals) {
    this.terminals = terminals;
    return this;
  }

  public FreeTimeTariff addTerminalsItem(String terminalsItem) {
    if (this.terminals == null) {
      this.terminals = new ArrayList<>();
    }
    this.terminals.add(terminalsItem);
    return this;
  }

  /**
   * The names of the terminals a terminal tariff covers. Empty for a carrier tariff.
   * @return terminals
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TERMINALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<String> getTerminals() {
    return terminals;
  }


  @JsonProperty(value = JSON_PROPERTY_TERMINALS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTerminals(@jakarta.annotation.Nonnull List<String> terminals) {
    this.terminals = terminals;
  }


  public FreeTimeTariff countryCode(@jakarta.annotation.Nonnull String countryCode) {
    this.countryCode = countryCode;
    return this;
  }

  /**
   * The ISO 3166-1 alpha-2 country the tariff is for.
   * @return countryCode
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_COUNTRY_CODE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCountryCode() {
    return countryCode;
  }


  @JsonProperty(value = JSON_PROPERTY_COUNTRY_CODE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCountryCode(@jakarta.annotation.Nonnull String countryCode) {
    this.countryCode = countryCode;
  }


  public FreeTimeTariff validFrom(@jakarta.annotation.Nonnull LocalDate validFrom) {
    this.validFrom = validFrom;
    return this;
  }

  /**
   * The first day this version applies.
   * @return validFrom
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_VALID_FROM, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getValidFrom() {
    return validFrom;
  }


  @JsonProperty(value = JSON_PROPERTY_VALID_FROM, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setValidFrom(@jakarta.annotation.Nonnull LocalDate validFrom) {
    this.validFrom = validFrom;
  }


  public FreeTimeTariff validTo(@jakarta.annotation.Nullable LocalDate validTo) {
    this.validTo = validTo;
    return this;
  }

  /**
   * The last day this version applies. Null while it is the current one.
   * @return validTo
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VALID_TO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getValidTo() {
    return validTo;
  }


  @JsonProperty(value = JSON_PROPERTY_VALID_TO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setValidTo(@jakarta.annotation.Nullable LocalDate validTo) {
    this.validTo = validTo;
  }


  public FreeTimeTariff priceDateBasis(@jakarta.annotation.Nonnull PriceDateBasisEnum priceDateBasis) {
    this.priceDateBasis = priceDateBasis;
    return this;
  }

  /**
   * Which shipment date picks the version, the first vessel&#39;s departure or the discharge.
   * @return priceDateBasis
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PRICE_DATE_BASIS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public PriceDateBasisEnum getPriceDateBasis() {
    return priceDateBasis;
  }


  @JsonProperty(value = JSON_PROPERTY_PRICE_DATE_BASIS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPriceDateBasis(@jakarta.annotation.Nonnull PriceDateBasisEnum priceDateBasis) {
    this.priceDateBasis = priceDateBasis;
  }


  public FreeTimeTariff billedTo(@jakarta.annotation.Nullable BilledToEnum billedTo) {
    this.billedTo = billedTo;
    return this;
  }

  /**
   * For a terminal tariff, who the terminal invoices. A charge billed to the &#x60;line&#x60; is shown for reference and is not added to an expected cost. Null for a carrier tariff.
   * @return billedTo
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BILLED_TO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BilledToEnum getBilledTo() {
    return billedTo;
  }


  @JsonProperty(value = JSON_PROPERTY_BILLED_TO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setBilledTo(@jakarta.annotation.Nullable BilledToEnum billedTo) {
    this.billedTo = billedTo;
  }


  public FreeTimeTariff chargeType(@jakarta.annotation.Nullable ChargeTypeEnum chargeType) {
    this.chargeType = chargeType;
    return this;
  }

  /**
   * For a terminal tariff, whether the figures are a published &#x60;charge&#x60; or a &#x60;cap&#x60;, the maximum a terminal may charge, used only as an estimate. Null for a carrier tariff.
   * @return chargeType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CHARGE_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ChargeTypeEnum getChargeType() {
    return chargeType;
  }


  @JsonProperty(value = JSON_PROPERTY_CHARGE_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChargeType(@jakarta.annotation.Nullable ChargeTypeEnum chargeType) {
    this.chargeType = chargeType;
  }


  public FreeTimeTariff sourceUrl(@jakarta.annotation.Nullable String sourceUrl) {
    this.sourceUrl = sourceUrl;
    return this;
  }

  /**
   * The page or document the carrier or terminal published the tariff on.
   * @return sourceUrl
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SOURCE_URL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSourceUrl() {
    return sourceUrl;
  }


  @JsonProperty(value = JSON_PROPERTY_SOURCE_URL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSourceUrl(@jakarta.annotation.Nullable String sourceUrl) {
    this.sourceUrl = sourceUrl;
  }


  public FreeTimeTariff checkedOn(@jakarta.annotation.Nullable LocalDate checkedOn) {
    this.checkedOn = checkedOn;
    return this;
  }

  /**
   * The day Trackberry last compared the tariff with that source.
   * @return checkedOn
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CHECKED_ON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getCheckedOn() {
    return checkedOn;
  }


  @JsonProperty(value = JSON_PROPERTY_CHECKED_ON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCheckedOn(@jakarta.annotation.Nullable LocalDate checkedOn) {
    this.checkedOn = checkedOn;
  }


  public FreeTimeTariff rules(@jakarta.annotation.Nonnull List<FreeTimeTariffRulesInner> rules) {
    this.rules = rules;
    return this;
  }

  public FreeTimeTariff addRulesItem(FreeTimeTariffRulesInner rulesItem) {
    if (this.rules == null) {
      this.rules = new ArrayList<>();
    }
    this.rules.add(rulesItem);
    return this;
  }

  /**
   * The lines of the published table, one per equipment, container length and set of ports.
   * @return rules
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_RULES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FreeTimeTariffRulesInner> getRules() {
    return rules;
  }


  @JsonProperty(value = JSON_PROPERTY_RULES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRules(@jakarta.annotation.Nonnull List<FreeTimeTariffRulesInner> rules) {
    this.rules = rules;
  }


  public FreeTimeTariff notCovered(@jakarta.annotation.Nonnull List<FreeTimeTariffNotCoveredInner> notCovered) {
    this.notCovered = notCovered;
    return this;
  }

  public FreeTimeTariff addNotCoveredItem(FreeTimeTariffNotCoveredInner notCoveredItem) {
    if (this.notCovered == null) {
      this.notCovered = new ArrayList<>();
    }
    this.notCovered.add(notCoveredItem);
    return this;
  }

  /**
   * What the tariff leaves out, so a total never looks more complete than it is.
   * @return notCovered
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_NOT_COVERED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FreeTimeTariffNotCoveredInner> getNotCovered() {
    return notCovered;
  }


  @JsonProperty(value = JSON_PROPERTY_NOT_COVERED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNotCovered(@jakarta.annotation.Nonnull List<FreeTimeTariffNotCoveredInner> notCovered) {
    this.notCovered = notCovered;
  }


  public FreeTimeTariff included(@jakarta.annotation.Nonnull List<FreeTimeTariffIncludedInner> included) {
    this.included = included;
    return this;
  }

  public FreeTimeTariff addIncludedItem(FreeTimeTariffIncludedInner includedItem) {
    if (this.included == null) {
      this.included = new ArrayList<>();
    }
    this.included.add(includedItem);
    return this;
  }

  /**
   * What the tariff folds into another charge (for example plug-in into storage). Empty for a terminal tariff.
   * @return included
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_INCLUDED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FreeTimeTariffIncludedInner> getIncluded() {
    return included;
  }


  @JsonProperty(value = JSON_PROPERTY_INCLUDED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setIncluded(@jakarta.annotation.Nonnull List<FreeTimeTariffIncludedInner> included) {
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
  public FreeTimeTariff putAdditionalProperty(String key, Object value) {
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
   * Return true if this FreeTimeTariff object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    FreeTimeTariff freeTimeTariff = (FreeTimeTariff) o;
    return Objects.equals(this._object, freeTimeTariff._object) &&
        Objects.equals(this.key, freeTimeTariff.key) &&
        Objects.equals(this.kind, freeTimeTariff.kind) &&
        Objects.equals(this.carrierName, freeTimeTariff.carrierName) &&
        Objects.equals(this.terminalName, freeTimeTariff.terminalName) &&
        Objects.equals(this.terminals, freeTimeTariff.terminals) &&
        Objects.equals(this.countryCode, freeTimeTariff.countryCode) &&
        Objects.equals(this.validFrom, freeTimeTariff.validFrom) &&
        Objects.equals(this.validTo, freeTimeTariff.validTo) &&
        Objects.equals(this.priceDateBasis, freeTimeTariff.priceDateBasis) &&
        Objects.equals(this.billedTo, freeTimeTariff.billedTo) &&
        Objects.equals(this.chargeType, freeTimeTariff.chargeType) &&
        Objects.equals(this.sourceUrl, freeTimeTariff.sourceUrl) &&
        Objects.equals(this.checkedOn, freeTimeTariff.checkedOn) &&
        Objects.equals(this.rules, freeTimeTariff.rules) &&
        Objects.equals(this.notCovered, freeTimeTariff.notCovered) &&
        Objects.equals(this.included, freeTimeTariff.included)&&
        Objects.equals(this.additionalProperties, freeTimeTariff.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, key, kind, carrierName, terminalName, terminals, countryCode, validFrom, validTo, priceDateBasis, billedTo, chargeType, sourceUrl, checkedOn, rules, notCovered, included, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class FreeTimeTariff {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    key: ").append(toIndentedString(key)).append("\n");
    sb.append("    kind: ").append(toIndentedString(kind)).append("\n");
    sb.append("    carrierName: ").append(toIndentedString(carrierName)).append("\n");
    sb.append("    terminalName: ").append(toIndentedString(terminalName)).append("\n");
    sb.append("    terminals: ").append(toIndentedString(terminals)).append("\n");
    sb.append("    countryCode: ").append(toIndentedString(countryCode)).append("\n");
    sb.append("    validFrom: ").append(toIndentedString(validFrom)).append("\n");
    sb.append("    validTo: ").append(toIndentedString(validTo)).append("\n");
    sb.append("    priceDateBasis: ").append(toIndentedString(priceDateBasis)).append("\n");
    sb.append("    billedTo: ").append(toIndentedString(billedTo)).append("\n");
    sb.append("    chargeType: ").append(toIndentedString(chargeType)).append("\n");
    sb.append("    sourceUrl: ").append(toIndentedString(sourceUrl)).append("\n");
    sb.append("    checkedOn: ").append(toIndentedString(checkedOn)).append("\n");
    sb.append("    rules: ").append(toIndentedString(rules)).append("\n");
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

    // add `object` to the URL query string
    if (getObject() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sobject%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getObject()))));
    }

    // add `key` to the URL query string
    if (getKey() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%skey%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getKey()))));
    }

    // add `kind` to the URL query string
    if (getKind() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%skind%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getKind()))));
    }

    // add `carrier_name` to the URL query string
    if (getCarrierName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scarrier_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCarrierName()))));
    }

    // add `terminal_name` to the URL query string
    if (getTerminalName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sterminal_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTerminalName()))));
    }

    // add `terminals` to the URL query string
    if (getTerminals() != null) {
      for (int i = 0; i < getTerminals().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sterminals%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getTerminals().get(i)))));
      }
    }

    // add `country_code` to the URL query string
    if (getCountryCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scountry_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCountryCode()))));
    }

    // add `valid_from` to the URL query string
    if (getValidFrom() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svalid_from%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getValidFrom()))));
    }

    // add `valid_to` to the URL query string
    if (getValidTo() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svalid_to%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getValidTo()))));
    }

    // add `price_date_basis` to the URL query string
    if (getPriceDateBasis() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sprice_date_basis%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPriceDateBasis()))));
    }

    // add `billed_to` to the URL query string
    if (getBilledTo() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbilled_to%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBilledTo()))));
    }

    // add `charge_type` to the URL query string
    if (getChargeType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scharge_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getChargeType()))));
    }

    // add `source_url` to the URL query string
    if (getSourceUrl() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssource_url%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSourceUrl()))));
    }

    // add `checked_on` to the URL query string
    if (getCheckedOn() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%schecked_on%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCheckedOn()))));
    }

    // add `rules` to the URL query string
    if (getRules() != null) {
      for (int i = 0; i < getRules().size(); i++) {
        if (getRules().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%srules%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getRules().get(i)))));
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

