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
import com.trackberry.client.model.CompanyReference;
import com.trackberry.client.model.FreeTimeBucket;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One free-time rule of the organization, read off a terms document it uploaded: who charges what, for which carrier, place, equipment and period. It is &#x60;proposed&#x60; until a person reviews it; only a &#x60;confirmed&#x60; rule prices a shipment&#39;s &#x60;expected_costs&#x60;. A blank scope field (country, port, equipment, length, booking type) matches anything. Confirm or turn one down with &#x60;confirm_free_time_rule&#x60; and &#x60;reject_free_time_rule&#x60;.
 */
@JsonPropertyOrder({
  FreeTimeRule.JSON_PROPERTY_OBJECT,
  FreeTimeRule.JSON_PROPERTY_ID,
  FreeTimeRule.JSON_PROPERTY_STATE,
  FreeTimeRule.JSON_PROPERTY_SOURCE,
  FreeTimeRule.JSON_PROPERTY_CARRIER_NAME,
  FreeTimeRule.JSON_PROPERTY_COUNTRY_CODE,
  FreeTimeRule.JSON_PROPERTY_PORT_CODE,
  FreeTimeRule.JSON_PROPERTY_EQUIPMENT,
  FreeTimeRule.JSON_PROPERTY_LENGTH_FEET,
  FreeTimeRule.JSON_PROPERTY_BOOKING_TYPE,
  FreeTimeRule.JSON_PROPERTY_APPLIES_TO,
  FreeTimeRule.JSON_PROPERTY_REFERENCE,
  FreeTimeRule.JSON_PROPERTY_TRADE_LANE,
  FreeTimeRule.JSON_PROPERTY_COMMODITY,
  FreeTimeRule.JSON_PROPERTY_VALID_FROM,
  FreeTimeRule.JSON_PROPERTY_VALID_TO,
  FreeTimeRule.JSON_PROPERTY_PRICE_DATE_BASIS,
  FreeTimeRule.JSON_PROPERTY_DOCUMENT_ID,
  FreeTimeRule.JSON_PROPERTY_SHIPMENT_ID,
  FreeTimeRule.JSON_PROPERTY_SUPPLIER,
  FreeTimeRule.JSON_PROPERTY_BUCKETS,
  FreeTimeRule.JSON_PROPERTY_CREATED_AT,
  FreeTimeRule.JSON_PROPERTY_UPDATED_AT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class FreeTimeRule {
  /**
   * Always &#x60;free_time_rule&#x60;.
   */
  public enum ObjectEnum {
    FREE_TIME_RULE(String.valueOf("free_time_rule")),
    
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
   * &#x60;proposed&#x60; waits for review, &#x60;confirmed&#x60; is in use and prices expected costs, &#x60;rejected&#x60; was turned down and is kept so a re-read of the document does not propose it again.
   */
  public enum StateEnum {
    PROPOSED(String.valueOf("proposed")),
    
    CONFIRMED(String.valueOf("confirmed")),
    
    REJECTED(String.valueOf("rejected")),
    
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

  /**
   * Where the terms come from. &#x60;negotiated&#x60; is a contract or agreement the organization uploaded.
   */
  public enum SourceEnum {
    NEGOTIATED(String.valueOf("negotiated")),
    
    INFERRED_FROM_INVOICES(String.valueOf("inferred_from_invoices")),
    
    CARRIER_STANDARD(String.valueOf("carrier_standard")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    SourceEnum(String value) {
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
    public static SourceEnum fromValue(String value) {
      for (SourceEnum b : SourceEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_SOURCE = "source";
  @jakarta.annotation.Nonnull
  private SourceEnum source;

  public static final String JSON_PROPERTY_CARRIER_NAME = "carrier_name";
  @jakarta.annotation.Nonnull
  private String carrierName;

  public static final String JSON_PROPERTY_COUNTRY_CODE = "country_code";
  @jakarta.annotation.Nullable
  private String countryCode;

  public static final String JSON_PROPERTY_PORT_CODE = "port_code";
  @jakarta.annotation.Nullable
  private String portCode;

  /**
   * The kind of container the rule is for. Null for any.
   */
  public enum EquipmentEnum {
    REEFER(String.valueOf("reefer")),
    
    DRY(String.valueOf("dry")),
    
    SPECIAL(String.valueOf("special")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    EquipmentEnum(String value) {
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
    public static EquipmentEnum fromValue(String value) {
      for (EquipmentEnum b : EquipmentEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_EQUIPMENT = "equipment";
  @jakarta.annotation.Nullable
  private EquipmentEnum equipment;

  public static final String JSON_PROPERTY_LENGTH_FEET = "length_feet";
  @jakarta.annotation.Nullable
  private Integer lengthFeet;

  /**
   * Whether the rule is for spot or contract bookings. Null for both.
   */
  public enum BookingTypeEnum {
    SPOT(String.valueOf("spot")),
    
    CONTRACT(String.valueOf("contract")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    BookingTypeEnum(String value) {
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
    public static BookingTypeEnum fromValue(String value) {
      for (BookingTypeEnum b : BookingTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_BOOKING_TYPE = "booking_type";
  @jakarta.annotation.Nullable
  private BookingTypeEnum bookingType;

  /**
   * Which party the terms bind, when the document says. Null otherwise.
   */
  public enum AppliesToEnum {
    SHIPPER(String.valueOf("shipper")),
    
    CONSIGNEE(String.valueOf("consignee")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    AppliesToEnum(String value) {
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
    public static AppliesToEnum fromValue(String value) {
      for (AppliesToEnum b : AppliesToEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_APPLIES_TO = "applies_to";
  @jakarta.annotation.Nullable
  private AppliesToEnum appliesTo;

  public static final String JSON_PROPERTY_REFERENCE = "reference";
  @jakarta.annotation.Nullable
  private String reference;

  public static final String JSON_PROPERTY_TRADE_LANE = "trade_lane";
  @jakarta.annotation.Nullable
  private String tradeLane;

  public static final String JSON_PROPERTY_COMMODITY = "commodity";
  @jakarta.annotation.Nullable
  private String commodity;

  public static final String JSON_PROPERTY_VALID_FROM = "valid_from";
  @jakarta.annotation.Nullable
  private LocalDate validFrom;

  public static final String JSON_PROPERTY_VALID_TO = "valid_to";
  @jakarta.annotation.Nullable
  private LocalDate validTo;

  /**
   * Which shipment date picks the rule when the period changes mid-voyage, the first vessel&#39;s departure or the discharge.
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

  public static final String JSON_PROPERTY_DOCUMENT_ID = "document_id";
  @jakarta.annotation.Nullable
  private String documentId;

  public static final String JSON_PROPERTY_SHIPMENT_ID = "shipment_id";
  @jakarta.annotation.Nullable
  private String shipmentId;

  public static final String JSON_PROPERTY_SUPPLIER = "supplier";
  @jakarta.annotation.Nullable
  private CompanyReference supplier;

  public static final String JSON_PROPERTY_BUCKETS = "buckets";
  @jakarta.annotation.Nonnull
  private List<FreeTimeBucket> buckets = new ArrayList<>();

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_UPDATED_AT = "updated_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime updatedAt;

  public FreeTimeRule() { 
  }

  public FreeTimeRule _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;free_time_rule&#x60;.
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


  public FreeTimeRule id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The free-time rule id.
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


  public FreeTimeRule state(@jakarta.annotation.Nonnull StateEnum state) {
    this.state = state;
    return this;
  }

  /**
   * &#x60;proposed&#x60; waits for review, &#x60;confirmed&#x60; is in use and prices expected costs, &#x60;rejected&#x60; was turned down and is kept so a re-read of the document does not propose it again.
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


  public FreeTimeRule source(@jakarta.annotation.Nonnull SourceEnum source) {
    this.source = source;
    return this;
  }

  /**
   * Where the terms come from. &#x60;negotiated&#x60; is a contract or agreement the organization uploaded.
   * @return source
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SOURCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public SourceEnum getSource() {
    return source;
  }


  @JsonProperty(value = JSON_PROPERTY_SOURCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSource(@jakarta.annotation.Nonnull SourceEnum source) {
    this.source = source;
  }


  public FreeTimeRule carrierName(@jakarta.annotation.Nonnull String carrierName) {
    this.carrierName = carrierName;
    return this;
  }

  /**
   * The carrier the rule is for.
   * @return carrierName
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CARRIER_NAME, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCarrierName() {
    return carrierName;
  }


  @JsonProperty(value = JSON_PROPERTY_CARRIER_NAME, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCarrierName(@jakarta.annotation.Nonnull String carrierName) {
    this.carrierName = carrierName;
  }


  public FreeTimeRule countryCode(@jakarta.annotation.Nullable String countryCode) {
    this.countryCode = countryCode;
    return this;
  }

  /**
   * The ISO 3166-1 alpha-2 country of the port. Derived from the port when there is one. Null when the rule covers every country.
   * @return countryCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_COUNTRY_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCountryCode() {
    return countryCode;
  }


  @JsonProperty(value = JSON_PROPERTY_COUNTRY_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCountryCode(@jakarta.annotation.Nullable String countryCode) {
    this.countryCode = countryCode;
  }


  public FreeTimeRule portCode(@jakarta.annotation.Nullable String portCode) {
    this.portCode = portCode;
    return this;
  }

  /**
   * The UN/LOCODE of the discharge port. Null when the rule covers the whole country.
   * @return portCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PORT_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPortCode() {
    return portCode;
  }


  @JsonProperty(value = JSON_PROPERTY_PORT_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPortCode(@jakarta.annotation.Nullable String portCode) {
    this.portCode = portCode;
  }


  public FreeTimeRule equipment(@jakarta.annotation.Nullable EquipmentEnum equipment) {
    this.equipment = equipment;
    return this;
  }

  /**
   * The kind of container the rule is for. Null for any.
   * @return equipment
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_EQUIPMENT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public EquipmentEnum getEquipment() {
    return equipment;
  }


  @JsonProperty(value = JSON_PROPERTY_EQUIPMENT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEquipment(@jakarta.annotation.Nullable EquipmentEnum equipment) {
    this.equipment = equipment;
  }


  public FreeTimeRule lengthFeet(@jakarta.annotation.Nullable Integer lengthFeet) {
    this.lengthFeet = lengthFeet;
    return this;
  }

  /**
   * The container length in feet the rule is for. Null for any.
   * @return lengthFeet
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LENGTH_FEET, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getLengthFeet() {
    return lengthFeet;
  }


  @JsonProperty(value = JSON_PROPERTY_LENGTH_FEET, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLengthFeet(@jakarta.annotation.Nullable Integer lengthFeet) {
    this.lengthFeet = lengthFeet;
  }


  public FreeTimeRule bookingType(@jakarta.annotation.Nullable BookingTypeEnum bookingType) {
    this.bookingType = bookingType;
    return this;
  }

  /**
   * Whether the rule is for spot or contract bookings. Null for both.
   * @return bookingType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BOOKING_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BookingTypeEnum getBookingType() {
    return bookingType;
  }


  @JsonProperty(value = JSON_PROPERTY_BOOKING_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setBookingType(@jakarta.annotation.Nullable BookingTypeEnum bookingType) {
    this.bookingType = bookingType;
  }


  public FreeTimeRule appliesTo(@jakarta.annotation.Nullable AppliesToEnum appliesTo) {
    this.appliesTo = appliesTo;
    return this;
  }

  /**
   * Which party the terms bind, when the document says. Null otherwise.
   * @return appliesTo
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_APPLIES_TO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public AppliesToEnum getAppliesTo() {
    return appliesTo;
  }


  @JsonProperty(value = JSON_PROPERTY_APPLIES_TO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAppliesTo(@jakarta.annotation.Nullable AppliesToEnum appliesTo) {
    this.appliesTo = appliesTo;
  }


  public FreeTimeRule reference(@jakarta.annotation.Nullable String reference) {
    this.reference = reference;
    return this;
  }

  /**
   * The agreement&#39;s own reference, as the document gives it.
   * @return reference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getReference() {
    return reference;
  }


  @JsonProperty(value = JSON_PROPERTY_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReference(@jakarta.annotation.Nullable String reference) {
    this.reference = reference;
  }


  public FreeTimeRule tradeLane(@jakarta.annotation.Nullable String tradeLane) {
    this.tradeLane = tradeLane;
    return this;
  }

  /**
   * The trade lane the document names, such as &#x60;Peru to Spain&#x60;. A rule that names one does not price expected costs yet.
   * @return tradeLane
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TRADE_LANE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getTradeLane() {
    return tradeLane;
  }


  @JsonProperty(value = JSON_PROPERTY_TRADE_LANE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTradeLane(@jakarta.annotation.Nullable String tradeLane) {
    this.tradeLane = tradeLane;
  }


  public FreeTimeRule commodity(@jakarta.annotation.Nullable String commodity) {
    this.commodity = commodity;
    return this;
  }

  /**
   * The commodity the document names. A rule that names one does not price expected costs yet.
   * @return commodity
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_COMMODITY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCommodity() {
    return commodity;
  }


  @JsonProperty(value = JSON_PROPERTY_COMMODITY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCommodity(@jakarta.annotation.Nullable String commodity) {
    this.commodity = commodity;
  }


  public FreeTimeRule validFrom(@jakarta.annotation.Nullable LocalDate validFrom) {
    this.validFrom = validFrom;
    return this;
  }

  /**
   * The first day the rule applies. Null while a proposed rule still lacks a start date, which a person sets in Trackberry before it can be confirmed.
   * @return validFrom
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VALID_FROM, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getValidFrom() {
    return validFrom;
  }


  @JsonProperty(value = JSON_PROPERTY_VALID_FROM, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setValidFrom(@jakarta.annotation.Nullable LocalDate validFrom) {
    this.validFrom = validFrom;
  }


  public FreeTimeRule validTo(@jakarta.annotation.Nullable LocalDate validTo) {
    this.validTo = validTo;
    return this;
  }

  /**
   * The last day the rule applies. Null for open-ended.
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


  public FreeTimeRule priceDateBasis(@jakarta.annotation.Nonnull PriceDateBasisEnum priceDateBasis) {
    this.priceDateBasis = priceDateBasis;
    return this;
  }

  /**
   * Which shipment date picks the rule when the period changes mid-voyage, the first vessel&#39;s departure or the discharge.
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


  public FreeTimeRule documentId(@jakarta.annotation.Nullable String documentId) {
    this.documentId = documentId;
    return this;
  }

  /**
   * The terms document the rule was read from, as &#x60;list_documents&#x60; gives it.
   * @return documentId
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DOCUMENT_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getDocumentId() {
    return documentId;
  }


  @JsonProperty(value = JSON_PROPERTY_DOCUMENT_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDocumentId(@jakarta.annotation.Nullable String documentId) {
    this.documentId = documentId;
  }


  public FreeTimeRule shipmentId(@jakarta.annotation.Nullable String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The shipment that document sits on.
   * @return shipmentId
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getShipmentId() {
    return shipmentId;
  }


  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setShipmentId(@jakarta.annotation.Nullable String shipmentId) {
    this.shipmentId = shipmentId;
  }


  public FreeTimeRule supplier(@jakarta.annotation.Nullable CompanyReference supplier) {
    this.supplier = supplier;
    return this;
  }

  /**
   * The supplier the rule is specific to, when it is. Null for a general rule.
   * @return supplier
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUPPLIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public CompanyReference getSupplier() {
    return supplier;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPPLIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupplier(@jakarta.annotation.Nullable CompanyReference supplier) {
    this.supplier = supplier;
  }


  public FreeTimeRule buckets(@jakarta.annotation.Nonnull List<FreeTimeBucket> buckets) {
    this.buckets = buckets;
    return this;
  }

  public FreeTimeRule addBucketsItem(FreeTimeBucket bucketsItem) {
    if (this.buckets == null) {
      this.buckets = new ArrayList<>();
    }
    this.buckets.add(bucketsItem);
    return this;
  }

  /**
   * The charges of the rule, one per kind.
   * @return buckets
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_BUCKETS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FreeTimeBucket> getBuckets() {
    return buckets;
  }


  @JsonProperty(value = JSON_PROPERTY_BUCKETS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setBuckets(@jakarta.annotation.Nonnull List<FreeTimeBucket> buckets) {
    this.buckets = buckets;
  }


  public FreeTimeRule createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When the rule was read from the document.
   * @return createdAt
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CREATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getCreatedAt() {
    return createdAt;
  }


  @JsonProperty(value = JSON_PROPERTY_CREATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCreatedAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
  }


  public FreeTimeRule updatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
    return this;
  }

  /**
   * When the rule was last changed, for example by a review.
   * @return updatedAt
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_UPDATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getUpdatedAt() {
    return updatedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_UPDATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUpdatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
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
  public FreeTimeRule putAdditionalProperty(String key, Object value) {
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
   * Return true if this FreeTimeRule object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    FreeTimeRule freeTimeRule = (FreeTimeRule) o;
    return Objects.equals(this._object, freeTimeRule._object) &&
        Objects.equals(this.id, freeTimeRule.id) &&
        Objects.equals(this.state, freeTimeRule.state) &&
        Objects.equals(this.source, freeTimeRule.source) &&
        Objects.equals(this.carrierName, freeTimeRule.carrierName) &&
        Objects.equals(this.countryCode, freeTimeRule.countryCode) &&
        Objects.equals(this.portCode, freeTimeRule.portCode) &&
        Objects.equals(this.equipment, freeTimeRule.equipment) &&
        Objects.equals(this.lengthFeet, freeTimeRule.lengthFeet) &&
        Objects.equals(this.bookingType, freeTimeRule.bookingType) &&
        Objects.equals(this.appliesTo, freeTimeRule.appliesTo) &&
        Objects.equals(this.reference, freeTimeRule.reference) &&
        Objects.equals(this.tradeLane, freeTimeRule.tradeLane) &&
        Objects.equals(this.commodity, freeTimeRule.commodity) &&
        Objects.equals(this.validFrom, freeTimeRule.validFrom) &&
        Objects.equals(this.validTo, freeTimeRule.validTo) &&
        Objects.equals(this.priceDateBasis, freeTimeRule.priceDateBasis) &&
        Objects.equals(this.documentId, freeTimeRule.documentId) &&
        Objects.equals(this.shipmentId, freeTimeRule.shipmentId) &&
        Objects.equals(this.supplier, freeTimeRule.supplier) &&
        Objects.equals(this.buckets, freeTimeRule.buckets) &&
        Objects.equals(this.createdAt, freeTimeRule.createdAt) &&
        Objects.equals(this.updatedAt, freeTimeRule.updatedAt)&&
        Objects.equals(this.additionalProperties, freeTimeRule.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, state, source, carrierName, countryCode, portCode, equipment, lengthFeet, bookingType, appliesTo, reference, tradeLane, commodity, validFrom, validTo, priceDateBasis, documentId, shipmentId, supplier, buckets, createdAt, updatedAt, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class FreeTimeRule {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    state: ").append(toIndentedString(state)).append("\n");
    sb.append("    source: ").append(toIndentedString(source)).append("\n");
    sb.append("    carrierName: ").append(toIndentedString(carrierName)).append("\n");
    sb.append("    countryCode: ").append(toIndentedString(countryCode)).append("\n");
    sb.append("    portCode: ").append(toIndentedString(portCode)).append("\n");
    sb.append("    equipment: ").append(toIndentedString(equipment)).append("\n");
    sb.append("    lengthFeet: ").append(toIndentedString(lengthFeet)).append("\n");
    sb.append("    bookingType: ").append(toIndentedString(bookingType)).append("\n");
    sb.append("    appliesTo: ").append(toIndentedString(appliesTo)).append("\n");
    sb.append("    reference: ").append(toIndentedString(reference)).append("\n");
    sb.append("    tradeLane: ").append(toIndentedString(tradeLane)).append("\n");
    sb.append("    commodity: ").append(toIndentedString(commodity)).append("\n");
    sb.append("    validFrom: ").append(toIndentedString(validFrom)).append("\n");
    sb.append("    validTo: ").append(toIndentedString(validTo)).append("\n");
    sb.append("    priceDateBasis: ").append(toIndentedString(priceDateBasis)).append("\n");
    sb.append("    documentId: ").append(toIndentedString(documentId)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    supplier: ").append(toIndentedString(supplier)).append("\n");
    sb.append("    buckets: ").append(toIndentedString(buckets)).append("\n");
    sb.append("    createdAt: ").append(toIndentedString(createdAt)).append("\n");
    sb.append("    updatedAt: ").append(toIndentedString(updatedAt)).append("\n");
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

    // add `state` to the URL query string
    if (getState() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstate%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getState()))));
    }

    // add `source` to the URL query string
    if (getSource() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssource%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSource()))));
    }

    // add `carrier_name` to the URL query string
    if (getCarrierName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scarrier_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCarrierName()))));
    }

    // add `country_code` to the URL query string
    if (getCountryCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scountry_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCountryCode()))));
    }

    // add `port_code` to the URL query string
    if (getPortCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sport_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPortCode()))));
    }

    // add `equipment` to the URL query string
    if (getEquipment() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sequipment%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEquipment()))));
    }

    // add `length_feet` to the URL query string
    if (getLengthFeet() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slength_feet%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLengthFeet()))));
    }

    // add `booking_type` to the URL query string
    if (getBookingType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbooking_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBookingType()))));
    }

    // add `applies_to` to the URL query string
    if (getAppliesTo() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sapplies_to%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAppliesTo()))));
    }

    // add `reference` to the URL query string
    if (getReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReference()))));
    }

    // add `trade_lane` to the URL query string
    if (getTradeLane() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%strade_lane%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTradeLane()))));
    }

    // add `commodity` to the URL query string
    if (getCommodity() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scommodity%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCommodity()))));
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

    // add `document_id` to the URL query string
    if (getDocumentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdocument_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDocumentId()))));
    }

    // add `shipment_id` to the URL query string
    if (getShipmentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentId()))));
    }

    // add `supplier` to the URL query string
    if (getSupplier() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupplier()))));
    }

    // add `buckets` to the URL query string
    if (getBuckets() != null) {
      for (int i = 0; i < getBuckets().size(); i++) {
        if (getBuckets().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sbuckets%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getBuckets().get(i)))));
        }
      }
    }

    // add `created_at` to the URL query string
    if (getCreatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%screated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCreatedAt()))));
    }

    // add `updated_at` to the URL query string
    if (getUpdatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%supdated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUpdatedAt()))));
    }

    return joiner.toString();
  }
}

