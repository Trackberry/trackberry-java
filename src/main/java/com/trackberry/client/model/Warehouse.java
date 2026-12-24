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
import com.trackberry.client.model.WarehouseDeliveryInstructions;
import com.trackberry.client.model.WarehouseTransitTimesInner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * The importer&#39;s own site, where containers are delivered. It exists so the dates Trackberry promises skip the days nobody is there to receive the goods.
 */
@JsonPropertyOrder({
  Warehouse.JSON_PROPERTY_OBJECT,
  Warehouse.JSON_PROPERTY_ID,
  Warehouse.JSON_PROPERTY_NAME,
  Warehouse.JSON_PROPERTY_STREET,
  Warehouse.JSON_PROPERTY_POSTAL_CODE,
  Warehouse.JSON_PROPERTY_CITY,
  Warehouse.JSON_PROPERTY_COUNTRY_CODE,
  Warehouse.JSON_PROPERTY_OPEN_DAYS,
  Warehouse.JSON_PROPERTY_HOLIDAY_REGION,
  Warehouse.JSON_PROPERTY_EFFECTIVE_HOLIDAY_REGION,
  Warehouse.JSON_PROPERTY_TRUCKERS_COLLECT_ON_SATURDAY,
  Warehouse.JSON_PROPERTY_TIMEZONE,
  Warehouse.JSON_PROPERTY_EFFECTIVE_TIMEZONE,
  Warehouse.JSON_PROPERTY_RECEIVING_WINDOWS,
  Warehouse.JSON_PROPERTY_TRANSIT_TIMES,
  Warehouse.JSON_PROPERTY_UNLOADING_MODE,
  Warehouse.JSON_PROPERTY_EMPTY_COLLECTION_DAYS,
  Warehouse.JSON_PROPERTY_DELIVERY_INSTRUCTIONS,
  Warehouse.JSON_PROPERTY_ERP_CODE,
  Warehouse.JSON_PROPERTY_LOCATED,
  Warehouse.JSON_PROPERTY_DEFAULT,
  Warehouse.JSON_PROPERTY_ARCHIVED
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class Warehouse {
  /**
   * Always &#x60;warehouse&#x60;.
   */
  public enum ObjectEnum {
    WAREHOUSE(String.valueOf("warehouse")),
    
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

  public static final String JSON_PROPERTY_NAME = "name";
  @jakarta.annotation.Nonnull
  private String name;

  public static final String JSON_PROPERTY_STREET = "street";
  @jakarta.annotation.Nullable
  private String street;

  public static final String JSON_PROPERTY_POSTAL_CODE = "postal_code";
  @jakarta.annotation.Nullable
  private String postalCode;

  public static final String JSON_PROPERTY_CITY = "city";
  @jakarta.annotation.Nullable
  private String city;

  public static final String JSON_PROPERTY_COUNTRY_CODE = "country_code";
  @jakarta.annotation.Nonnull
  private String countryCode;

  /**
   * Gets or Sets openDays
   */
  public enum OpenDaysEnum {
    MON(String.valueOf("mon")),
    
    TUE(String.valueOf("tue")),
    
    WED(String.valueOf("wed")),
    
    THU(String.valueOf("thu")),
    
    FRI(String.valueOf("fri")),
    
    SAT(String.valueOf("sat")),
    
    SUN(String.valueOf("sun")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    OpenDaysEnum(String value) {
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
    public static OpenDaysEnum fromValue(String value) {
      for (OpenDaysEnum b : OpenDaysEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_OPEN_DAYS = "open_days";
  @jakarta.annotation.Nonnull
  private List<OpenDaysEnum> openDays = new ArrayList<>();

  public static final String JSON_PROPERTY_HOLIDAY_REGION = "holiday_region";
  @jakarta.annotation.Nullable
  private String holidayRegion;

  public static final String JSON_PROPERTY_EFFECTIVE_HOLIDAY_REGION = "effective_holiday_region";
  @jakarta.annotation.Nonnull
  private String effectiveHolidayRegion;

  public static final String JSON_PROPERTY_TRUCKERS_COLLECT_ON_SATURDAY = "truckers_collect_on_saturday";
  @jakarta.annotation.Nonnull
  private Boolean truckersCollectOnSaturday;

  public static final String JSON_PROPERTY_TIMEZONE = "timezone";
  @jakarta.annotation.Nullable
  private String timezone;

  public static final String JSON_PROPERTY_EFFECTIVE_TIMEZONE = "effective_timezone";
  @jakarta.annotation.Nonnull
  private String effectiveTimezone;

  public static final String JSON_PROPERTY_RECEIVING_WINDOWS = "receiving_windows";
  @jakarta.annotation.Nonnull
  private Map<String, List<List<String>>> receivingWindows = new HashMap<>();

  public static final String JSON_PROPERTY_TRANSIT_TIMES = "transit_times";
  @jakarta.annotation.Nonnull
  private List<WarehouseTransitTimesInner> transitTimes = new ArrayList<>();

  /**
   * &#x60;live&#x60; when the truck waits and takes the empty back the same day, &#x60;drop&#x60; when the container is left and the empty collected later. Null when not set.
   */
  public enum UnloadingModeEnum {
    LIVE(String.valueOf("live")),
    
    DROP(String.valueOf("drop")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    UnloadingModeEnum(String value) {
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
    public static UnloadingModeEnum fromValue(String value) {
      for (UnloadingModeEnum b : UnloadingModeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_UNLOADING_MODE = "unloading_mode";
  @jakarta.annotation.Nullable
  private UnloadingModeEnum unloadingMode;

  public static final String JSON_PROPERTY_EMPTY_COLLECTION_DAYS = "empty_collection_days";
  @jakarta.annotation.Nullable
  private Integer emptyCollectionDays;

  public static final String JSON_PROPERTY_DELIVERY_INSTRUCTIONS = "delivery_instructions";
  @jakarta.annotation.Nonnull
  private WarehouseDeliveryInstructions deliveryInstructions;

  public static final String JSON_PROPERTY_ERP_CODE = "erp_code";
  @jakarta.annotation.Nullable
  private String erpCode;

  public static final String JSON_PROPERTY_LOCATED = "located";
  @jakarta.annotation.Nonnull
  private Boolean located;

  public static final String JSON_PROPERTY_DEFAULT = "default";
  @jakarta.annotation.Nonnull
  private Boolean _default;

  public static final String JSON_PROPERTY_ARCHIVED = "archived";
  @jakarta.annotation.Nonnull
  private Boolean archived;

  public Warehouse() { 
  }

  public Warehouse _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;warehouse&#x60;.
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


  public Warehouse id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The warehouse id.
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


  public Warehouse name(@jakarta.annotation.Nonnull String name) {
    this.name = name;
    return this;
  }

  /**
   * The warehouse&#39;s name.
   * @return name
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_NAME, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getName() {
    return name;
  }


  @JsonProperty(value = JSON_PROPERTY_NAME, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setName(@jakarta.annotation.Nonnull String name) {
    this.name = name;
  }


  public Warehouse street(@jakarta.annotation.Nullable String street) {
    this.street = street;
    return this;
  }

  /**
   * Street and number. Null when not entered.
   * @return street
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_STREET, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getStreet() {
    return street;
  }


  @JsonProperty(value = JSON_PROPERTY_STREET, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setStreet(@jakarta.annotation.Nullable String street) {
    this.street = street;
  }


  public Warehouse postalCode(@jakarta.annotation.Nullable String postalCode) {
    this.postalCode = postalCode;
    return this;
  }

  /**
   * Postal code. Null when not entered.
   * @return postalCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_POSTAL_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPostalCode() {
    return postalCode;
  }


  @JsonProperty(value = JSON_PROPERTY_POSTAL_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPostalCode(@jakarta.annotation.Nullable String postalCode) {
    this.postalCode = postalCode;
  }


  public Warehouse city(@jakarta.annotation.Nullable String city) {
    this.city = city;
    return this;
  }

  /**
   * City. Null when not entered.
   * @return city
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CITY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCity() {
    return city;
  }


  @JsonProperty(value = JSON_PROPERTY_CITY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCity(@jakarta.annotation.Nullable String city) {
    this.city = city;
  }


  public Warehouse countryCode(@jakarta.annotation.Nonnull String countryCode) {
    this.countryCode = countryCode;
    return this;
  }

  /**
   * The two-letter ISO country code of the warehouse.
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


  public Warehouse openDays(@jakarta.annotation.Nonnull List<OpenDaysEnum> openDays) {
    this.openDays = openDays;
    return this;
  }

  public Warehouse addOpenDaysItem(OpenDaysEnum openDaysItem) {
    if (this.openDays == null) {
      this.openDays = new ArrayList<>();
    }
    this.openDays.add(openDaysItem);
    return this;
  }

  /**
   * The weekdays it receives containers, in week order. Closures can still shut or open single days.
   * @return openDays
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_OPEN_DAYS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<OpenDaysEnum> getOpenDays() {
    return openDays;
  }


  @JsonProperty(value = JSON_PROPERTY_OPEN_DAYS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOpenDays(@jakarta.annotation.Nonnull List<OpenDaysEnum> openDays) {
    this.openDays = openDays;
  }


  public Warehouse holidayRegion(@jakarta.annotation.Nullable String holidayRegion) {
    this.holidayRegion = holidayRegion;
    return this;
  }

  /**
   * The public-holiday region someone chose for this warehouse, such as &#x60;DE-BY&#x60;. Null when none was chosen.
   * @return holidayRegion
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_HOLIDAY_REGION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getHolidayRegion() {
    return holidayRegion;
  }


  @JsonProperty(value = JSON_PROPERTY_HOLIDAY_REGION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setHolidayRegion(@jakarta.annotation.Nullable String holidayRegion) {
    this.holidayRegion = holidayRegion;
  }


  public Warehouse effectiveHolidayRegion(@jakarta.annotation.Nonnull String effectiveHolidayRegion) {
    this.effectiveHolidayRegion = effectiveHolidayRegion;
    return this;
  }

  /**
   * Whose public holidays count at this warehouse: the chosen &#x60;holiday_region&#x60;, else the region found from the address, else the country code.
   * @return effectiveHolidayRegion
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_EFFECTIVE_HOLIDAY_REGION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getEffectiveHolidayRegion() {
    return effectiveHolidayRegion;
  }


  @JsonProperty(value = JSON_PROPERTY_EFFECTIVE_HOLIDAY_REGION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEffectiveHolidayRegion(@jakarta.annotation.Nonnull String effectiveHolidayRegion) {
    this.effectiveHolidayRegion = effectiveHolidayRegion;
  }


  public Warehouse truckersCollectOnSaturday(@jakarta.annotation.Nonnull Boolean truckersCollectOnSaturday) {
    this.truckersCollectOnSaturday = truckersCollectOnSaturday;
    return this;
  }

  /**
   * Whether the truckers who collect for this warehouse work on Saturdays. Off by default: trucking stops at the weekend, so a Saturday counts as usable only when the warehouse is open on it and this is true. Warehouses that were open on Saturday before this setting existed have it on.
   * @return truckersCollectOnSaturday
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TRUCKERS_COLLECT_ON_SATURDAY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getTruckersCollectOnSaturday() {
    return truckersCollectOnSaturday;
  }


  @JsonProperty(value = JSON_PROPERTY_TRUCKERS_COLLECT_ON_SATURDAY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTruckersCollectOnSaturday(@jakarta.annotation.Nonnull Boolean truckersCollectOnSaturday) {
    this.truckersCollectOnSaturday = truckersCollectOnSaturday;
  }


  public Warehouse timezone(@jakarta.annotation.Nullable String timezone) {
    this.timezone = timezone;
    return this;
  }

  /**
   * The IANA time zone someone chose for this warehouse, such as &#x60;Europe/Berlin&#x60;. Null when none was chosen.
   * @return timezone
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TIMEZONE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getTimezone() {
    return timezone;
  }


  @JsonProperty(value = JSON_PROPERTY_TIMEZONE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTimezone(@jakarta.annotation.Nullable String timezone) {
    this.timezone = timezone;
  }


  public Warehouse effectiveTimezone(@jakarta.annotation.Nonnull String effectiveTimezone) {
    this.effectiveTimezone = effectiveTimezone;
    return this;
  }

  /**
   * The time zone &#x60;receiving_windows&#x60; are in, the chosen &#x60;timezone&#x60;, else the one its address is in, else &#x60;UTC&#x60;.
   * @return effectiveTimezone
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_EFFECTIVE_TIMEZONE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getEffectiveTimezone() {
    return effectiveTimezone;
  }


  @JsonProperty(value = JSON_PROPERTY_EFFECTIVE_TIMEZONE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEffectiveTimezone(@jakarta.annotation.Nonnull String effectiveTimezone) {
    this.effectiveTimezone = effectiveTimezone;
  }


  public Warehouse receivingWindows(@jakarta.annotation.Nonnull Map<String, List<List<String>>> receivingWindows) {
    this.receivingWindows = receivingWindows;
    return this;
  }

  public Warehouse putReceivingWindowsItem(String key, List<List<String>> receivingWindowsItem) {
    if (this.receivingWindows == null) {
      this.receivingWindows = new HashMap<>();
    }
    this.receivingWindows.put(key, receivingWindowsItem);
    return this;
  }

  /**
   * The hours trucks are received, by weekday (&#x60;mon&#x60; to &#x60;sun&#x60;), in &#x60;effective_timezone&#x60;. Each window is a pair of times, from and to. The end of a day&#39;s last window is the cut-off, and a truck arriving later counts as the next usable day. A weekday that is missing has no hours on record; whether it is open is in &#x60;open_days&#x60;.
   * @return receivingWindows
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_RECEIVING_WINDOWS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Map<String, List<List<String>>> getReceivingWindows() {
    return receivingWindows;
  }


  @JsonProperty(value = JSON_PROPERTY_RECEIVING_WINDOWS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReceivingWindows(@jakarta.annotation.Nonnull Map<String, List<List<String>>> receivingWindows) {
    this.receivingWindows = receivingWindows;
  }


  public Warehouse transitTimes(@jakarta.annotation.Nonnull List<WarehouseTransitTimesInner> transitTimes) {
    this.transitTimes = transitTimes;
    return this;
  }

  public Warehouse addTransitTimesItem(WarehouseTransitTimesInner transitTimesItem) {
    if (this.transitTimes == null) {
      this.transitTimes = new ArrayList<>();
    }
    this.transitTimes.add(transitTimesItem);
    return this;
  }

  /**
   * How many usable days a container takes from a port to this warehouse, one entry per port that has its own. Any other port takes the organization&#39;s setting.
   * @return transitTimes
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TRANSIT_TIMES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<WarehouseTransitTimesInner> getTransitTimes() {
    return transitTimes;
  }


  @JsonProperty(value = JSON_PROPERTY_TRANSIT_TIMES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTransitTimes(@jakarta.annotation.Nonnull List<WarehouseTransitTimesInner> transitTimes) {
    this.transitTimes = transitTimes;
  }


  public Warehouse unloadingMode(@jakarta.annotation.Nullable UnloadingModeEnum unloadingMode) {
    this.unloadingMode = unloadingMode;
    return this;
  }

  /**
   * &#x60;live&#x60; when the truck waits and takes the empty back the same day, &#x60;drop&#x60; when the container is left and the empty collected later. Null when not set.
   * @return unloadingMode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_UNLOADING_MODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public UnloadingModeEnum getUnloadingMode() {
    return unloadingMode;
  }


  @JsonProperty(value = JSON_PROPERTY_UNLOADING_MODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUnloadingMode(@jakarta.annotation.Nullable UnloadingModeEnum unloadingMode) {
    this.unloadingMode = unloadingMode;
  }


  public Warehouse emptyCollectionDays(@jakarta.annotation.Nullable Integer emptyCollectionDays) {
    this.emptyCollectionDays = emptyCollectionDays;
    return this;
  }

  /**
   * With &#x60;drop&#x60;, the usable days until the empty is collected. Null otherwise.
   * @return emptyCollectionDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_EMPTY_COLLECTION_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getEmptyCollectionDays() {
    return emptyCollectionDays;
  }


  @JsonProperty(value = JSON_PROPERTY_EMPTY_COLLECTION_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEmptyCollectionDays(@jakarta.annotation.Nullable Integer emptyCollectionDays) {
    this.emptyCollectionDays = emptyCollectionDays;
  }


  public Warehouse deliveryInstructions(@jakarta.annotation.Nonnull WarehouseDeliveryInstructions deliveryInstructions) {
    this.deliveryInstructions = deliveryInstructions;
    return this;
  }

  /**
   * Get deliveryInstructions
   * @return deliveryInstructions
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DELIVERY_INSTRUCTIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public WarehouseDeliveryInstructions getDeliveryInstructions() {
    return deliveryInstructions;
  }


  @JsonProperty(value = JSON_PROPERTY_DELIVERY_INSTRUCTIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDeliveryInstructions(@jakarta.annotation.Nonnull WarehouseDeliveryInstructions deliveryInstructions) {
    this.deliveryInstructions = deliveryInstructions;
  }


  public Warehouse erpCode(@jakarta.annotation.Nullable String erpCode) {
    this.erpCode = erpCode;
    return this;
  }

  /**
   * The warehouse&#39;s code in the organization&#39;s ERP. Null when none was set.
   * @return erpCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ERP_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getErpCode() {
    return erpCode;
  }


  @JsonProperty(value = JSON_PROPERTY_ERP_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setErpCode(@jakarta.annotation.Nullable String erpCode) {
    this.erpCode = erpCode;
  }


  public Warehouse located(@jakarta.annotation.Nonnull Boolean located) {
    this.located = located;
    return this;
  }

  /**
   * Whether the address was found on the map. The coordinates themselves are not exposed.
   * @return located
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_LOCATED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getLocated() {
    return located;
  }


  @JsonProperty(value = JSON_PROPERTY_LOCATED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLocated(@jakarta.annotation.Nonnull Boolean located) {
    this.located = located;
  }


  public Warehouse _default(@jakarta.annotation.Nonnull Boolean _default) {
    this._default = _default;
    return this;
  }

  /**
   * Whether this is the organization&#39;s default warehouse, the one dates are counted for.
   * @return _default
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DEFAULT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getDefault() {
    return _default;
  }


  @JsonProperty(value = JSON_PROPERTY_DEFAULT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDefault(@jakarta.annotation.Nonnull Boolean _default) {
    this._default = _default;
  }


  public Warehouse archived(@jakarta.annotation.Nonnull Boolean archived) {
    this.archived = archived;
    return this;
  }

  /**
   * Whether the warehouse has been retired. Archived warehouses are listed only on request.
   * @return archived
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ARCHIVED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getArchived() {
    return archived;
  }


  @JsonProperty(value = JSON_PROPERTY_ARCHIVED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setArchived(@jakarta.annotation.Nonnull Boolean archived) {
    this.archived = archived;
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
  public Warehouse putAdditionalProperty(String key, Object value) {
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
   * Return true if this Warehouse object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    Warehouse warehouse = (Warehouse) o;
    return Objects.equals(this._object, warehouse._object) &&
        Objects.equals(this.id, warehouse.id) &&
        Objects.equals(this.name, warehouse.name) &&
        Objects.equals(this.street, warehouse.street) &&
        Objects.equals(this.postalCode, warehouse.postalCode) &&
        Objects.equals(this.city, warehouse.city) &&
        Objects.equals(this.countryCode, warehouse.countryCode) &&
        Objects.equals(this.openDays, warehouse.openDays) &&
        Objects.equals(this.holidayRegion, warehouse.holidayRegion) &&
        Objects.equals(this.effectiveHolidayRegion, warehouse.effectiveHolidayRegion) &&
        Objects.equals(this.truckersCollectOnSaturday, warehouse.truckersCollectOnSaturday) &&
        Objects.equals(this.timezone, warehouse.timezone) &&
        Objects.equals(this.effectiveTimezone, warehouse.effectiveTimezone) &&
        Objects.equals(this.receivingWindows, warehouse.receivingWindows) &&
        Objects.equals(this.transitTimes, warehouse.transitTimes) &&
        Objects.equals(this.unloadingMode, warehouse.unloadingMode) &&
        Objects.equals(this.emptyCollectionDays, warehouse.emptyCollectionDays) &&
        Objects.equals(this.deliveryInstructions, warehouse.deliveryInstructions) &&
        Objects.equals(this.erpCode, warehouse.erpCode) &&
        Objects.equals(this.located, warehouse.located) &&
        Objects.equals(this._default, warehouse._default) &&
        Objects.equals(this.archived, warehouse.archived)&&
        Objects.equals(this.additionalProperties, warehouse.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, name, street, postalCode, city, countryCode, openDays, holidayRegion, effectiveHolidayRegion, truckersCollectOnSaturday, timezone, effectiveTimezone, receivingWindows, transitTimes, unloadingMode, emptyCollectionDays, deliveryInstructions, erpCode, located, _default, archived, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class Warehouse {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    name: ").append(toIndentedString(name)).append("\n");
    sb.append("    street: ").append(toIndentedString(street)).append("\n");
    sb.append("    postalCode: ").append(toIndentedString(postalCode)).append("\n");
    sb.append("    city: ").append(toIndentedString(city)).append("\n");
    sb.append("    countryCode: ").append(toIndentedString(countryCode)).append("\n");
    sb.append("    openDays: ").append(toIndentedString(openDays)).append("\n");
    sb.append("    holidayRegion: ").append(toIndentedString(holidayRegion)).append("\n");
    sb.append("    effectiveHolidayRegion: ").append(toIndentedString(effectiveHolidayRegion)).append("\n");
    sb.append("    truckersCollectOnSaturday: ").append(toIndentedString(truckersCollectOnSaturday)).append("\n");
    sb.append("    timezone: ").append(toIndentedString(timezone)).append("\n");
    sb.append("    effectiveTimezone: ").append(toIndentedString(effectiveTimezone)).append("\n");
    sb.append("    receivingWindows: ").append(toIndentedString(receivingWindows)).append("\n");
    sb.append("    transitTimes: ").append(toIndentedString(transitTimes)).append("\n");
    sb.append("    unloadingMode: ").append(toIndentedString(unloadingMode)).append("\n");
    sb.append("    emptyCollectionDays: ").append(toIndentedString(emptyCollectionDays)).append("\n");
    sb.append("    deliveryInstructions: ").append(toIndentedString(deliveryInstructions)).append("\n");
    sb.append("    erpCode: ").append(toIndentedString(erpCode)).append("\n");
    sb.append("    located: ").append(toIndentedString(located)).append("\n");
    sb.append("    _default: ").append(toIndentedString(_default)).append("\n");
    sb.append("    archived: ").append(toIndentedString(archived)).append("\n");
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

    // add `name` to the URL query string
    if (getName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sname%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getName()))));
    }

    // add `street` to the URL query string
    if (getStreet() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstreet%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStreet()))));
    }

    // add `postal_code` to the URL query string
    if (getPostalCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spostal_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPostalCode()))));
    }

    // add `city` to the URL query string
    if (getCity() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scity%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCity()))));
    }

    // add `country_code` to the URL query string
    if (getCountryCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scountry_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCountryCode()))));
    }

    // add `open_days` to the URL query string
    if (getOpenDays() != null) {
      for (int i = 0; i < getOpenDays().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sopen_days%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getOpenDays().get(i)))));
      }
    }

    // add `holiday_region` to the URL query string
    if (getHolidayRegion() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sholiday_region%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getHolidayRegion()))));
    }

    // add `effective_holiday_region` to the URL query string
    if (getEffectiveHolidayRegion() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%seffective_holiday_region%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEffectiveHolidayRegion()))));
    }

    // add `truckers_collect_on_saturday` to the URL query string
    if (getTruckersCollectOnSaturday() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%struckers_collect_on_saturday%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTruckersCollectOnSaturday()))));
    }

    // add `timezone` to the URL query string
    if (getTimezone() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stimezone%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTimezone()))));
    }

    // add `effective_timezone` to the URL query string
    if (getEffectiveTimezone() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%seffective_timezone%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEffectiveTimezone()))));
    }

    // add `receiving_windows` to the URL query string
    if (getReceivingWindows() != null) {
      for (String _key : getReceivingWindows().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sreceiving_windows%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getReceivingWindows().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getReceivingWindows().get(_key)))));
      }
    }

    // add `transit_times` to the URL query string
    if (getTransitTimes() != null) {
      for (int i = 0; i < getTransitTimes().size(); i++) {
        if (getTransitTimes().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%stransit_times%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getTransitTimes().get(i)))));
        }
      }
    }

    // add `unloading_mode` to the URL query string
    if (getUnloadingMode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sunloading_mode%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUnloadingMode()))));
    }

    // add `empty_collection_days` to the URL query string
    if (getEmptyCollectionDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sempty_collection_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEmptyCollectionDays()))));
    }

    // add `delivery_instructions` to the URL query string
    if (getDeliveryInstructions() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdelivery_instructions%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDeliveryInstructions()))));
    }

    // add `erp_code` to the URL query string
    if (getErpCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpCode()))));
    }

    // add `located` to the URL query string
    if (getLocated() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slocated%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLocated()))));
    }

    // add `default` to the URL query string
    if (getDefault() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdefault%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDefault()))));
    }

    // add `archived` to the URL query string
    if (getArchived() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarchived%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArchived()))));
    }

    return joiner.toString();
  }
}

