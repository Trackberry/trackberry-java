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
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One row of the shipments feed: a shipment flattened for a BI tool. Every column is always present; a column with no value is empty in CSV and null in JSON.
 */
@JsonPropertyOrder({
  ShipmentFeedRow.JSON_PROPERTY_ID,
  ShipmentFeedRow.JSON_PROPERTY_REFERENCE,
  ShipmentFeedRow.JSON_PROPERTY_ERP_REFERENCE,
  ShipmentFeedRow.JSON_PROPERTY_DISPLAY_NAME,
  ShipmentFeedRow.JSON_PROPERTY_TRANSPORT_TYPE,
  ShipmentFeedRow.JSON_PROPERTY_LOAD_TYPE,
  ShipmentFeedRow.JSON_PROPERTY_STATUS,
  ShipmentFeedRow.JSON_PROPERTY_ARCHIVED,
  ShipmentFeedRow.JSON_PROPERTY_TRANSPORT_REFERENCE,
  ShipmentFeedRow.JSON_PROPERTY_HOUSE_BL,
  ShipmentFeedRow.JSON_PROPERTY_CONTAINER_COUNT,
  ShipmentFeedRow.JSON_PROPERTY_PRODUCE,
  ShipmentFeedRow.JSON_PROPERTY_ORGANIC,
  ShipmentFeedRow.JSON_PROPERTY_CARRIER,
  ShipmentFeedRow.JSON_PROPERTY_CARRIER_SCAC,
  ShipmentFeedRow.JSON_PROPERTY_SUPPLIER,
  ShipmentFeedRow.JSON_PROPERTY_CUSTOMER,
  ShipmentFeedRow.JSON_PROPERTY_FORWARDER,
  ShipmentFeedRow.JSON_PROPERTY_CONSIGNOR,
  ShipmentFeedRow.JSON_PROPERTY_CONSIGNEE,
  ShipmentFeedRow.JSON_PROPERTY_ORIGIN_LOCATION,
  ShipmentFeedRow.JSON_PROPERTY_ORIGIN_COUNTRY,
  ShipmentFeedRow.JSON_PROPERTY_DESTINATION_LOCATION,
  ShipmentFeedRow.JSON_PROPERTY_DESTINATION_COUNTRY,
  ShipmentFeedRow.JSON_PROPERTY_POL,
  ShipmentFeedRow.JSON_PROPERTY_POL_LOCODE,
  ShipmentFeedRow.JSON_PROPERTY_POD,
  ShipmentFeedRow.JSON_PROPERTY_POD_LOCODE,
  ShipmentFeedRow.JSON_PROPERTY_ETD,
  ShipmentFeedRow.JSON_PROPERTY_ATD,
  ShipmentFeedRow.JSON_PROPERTY_ETA,
  ShipmentFeedRow.JSON_PROPERTY_ORIGINAL_ETA,
  ShipmentFeedRow.JSON_PROPERTY_AVAILABILITY_DATE,
  ShipmentFeedRow.JSON_PROPERTY_ATA,
  ShipmentFeedRow.JSON_PROPERTY_TRANSIT_DAYS,
  ShipmentFeedRow.JSON_PROPERTY_DELAY_DAYS,
  ShipmentFeedRow.JSON_PROPERTY_FREE_TIME_END,
  ShipmentFeedRow.JSON_PROPERTY_DEMURRAGE_STATE,
  ShipmentFeedRow.JSON_PROPERTY_DEMURRAGE_FREE_DAYS,
  ShipmentFeedRow.JSON_PROPERTY_DEMURRAGE_OVERDUE_DAYS,
  ShipmentFeedRow.JSON_PROPERTY_DETENTION_LAST_FREE_DAY,
  ShipmentFeedRow.JSON_PROPERTY_DETENTION_OVERDUE_DAYS,
  ShipmentFeedRow.JSON_PROPERTY_PALLETS,
  ShipmentFeedRow.JSON_PROPERTY_BOXES,
  ShipmentFeedRow.JSON_PROPERTY_NET_WEIGHT_KG,
  ShipmentFeedRow.JSON_PROPERTY_GROSS_WEIGHT_KG,
  ShipmentFeedRow.JSON_PROPERTY_CO2_TONNES,
  ShipmentFeedRow.JSON_PROPERTY_INVOICE_VALUE,
  ShipmentFeedRow.JSON_PROPERTY_INVOICE_CURRENCY,
  ShipmentFeedRow.JSON_PROPERTY_CREATED_AT,
  ShipmentFeedRow.JSON_PROPERTY_APPROVED_AT,
  ShipmentFeedRow.JSON_PROPERTY_VALIDATED_AT,
  ShipmentFeedRow.JSON_PROPERTY_ARCHIVED_AT,
  ShipmentFeedRow.JSON_PROPERTY_UPDATED_AT,
  ShipmentFeedRow.JSON_PROPERTY_NET_WEIGHT_LB,
  ShipmentFeedRow.JSON_PROPERTY_GROSS_WEIGHT_LB,
  ShipmentFeedRow.JSON_PROPERTY_ORIGIN_CODE,
  ShipmentFeedRow.JSON_PROPERTY_DESTINATION_CODE,
  ShipmentFeedRow.JSON_PROPERTY_FREE_DAYS_LEFT,
  ShipmentFeedRow.JSON_PROPERTY_DD_COST_ESTIMATE,
  ShipmentFeedRow.JSON_PROPERTY_DD_COST_CURRENCY,
  ShipmentFeedRow.JSON_PROPERTY_DD_COST_PER_DAY,
  ShipmentFeedRow.JSON_PROPERTY_DD_COST_AT_LEAST,
  ShipmentFeedRow.JSON_PROPERTY_DD_COST_FINAL
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ShipmentFeedRow {
  public static final String JSON_PROPERTY_ID = "id";
  @jakarta.annotation.Nonnull
  private String id;

  public static final String JSON_PROPERTY_REFERENCE = "reference";
  @jakarta.annotation.Nonnull
  private String reference;

  public static final String JSON_PROPERTY_ERP_REFERENCE = "erp_reference";
  @jakarta.annotation.Nullable
  private String erpReference;

  public static final String JSON_PROPERTY_DISPLAY_NAME = "display_name";
  @jakarta.annotation.Nonnull
  private String displayName;

  /**
   * The mode of transport.
   */
  public enum TransportTypeEnum {
    OCEAN(String.valueOf("ocean")),
    
    AIR(String.valueOf("air")),
    
    ROAD(String.valueOf("road")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    TransportTypeEnum(String value) {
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
    public static TransportTypeEnum fromValue(String value) {
      for (TransportTypeEnum b : TransportTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_TRANSPORT_TYPE = "transport_type";
  @jakarta.annotation.Nullable
  private TransportTypeEnum transportType;

  /**
   * Full container load or less than container load. Null for air, road or when unknown.
   */
  public enum LoadTypeEnum {
    FCL(String.valueOf("fcl")),
    
    LCL(String.valueOf("lcl")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    LoadTypeEnum(String value) {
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
    public static LoadTypeEnum fromValue(String value) {
      for (LoadTypeEnum b : LoadTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_LOAD_TYPE = "load_type";
  @jakarta.annotation.Nullable
  private LoadTypeEnum loadType;

  /**
   * Where the shipment stands in its lifecycle.
   */
  public enum StatusEnum {
    DRAFT(String.valueOf("draft")),
    
    VALIDATED(String.valueOf("validated")),
    
    IN_TRANSIT(String.valueOf("in_transit")),
    
    ARRIVED(String.valueOf("arrived")),
    
    IN_WAREHOUSE(String.valueOf("in_warehouse")),
    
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

  public static final String JSON_PROPERTY_ARCHIVED = "archived";
  @jakarta.annotation.Nonnull
  private Boolean archived;

  public static final String JSON_PROPERTY_TRANSPORT_REFERENCE = "transport_reference";
  @jakarta.annotation.Nullable
  private String transportReference;

  public static final String JSON_PROPERTY_HOUSE_BL = "house_bl";
  @jakarta.annotation.Nullable
  private String houseBl;

  public static final String JSON_PROPERTY_CONTAINER_COUNT = "container_count";
  @jakarta.annotation.Nonnull
  private Integer containerCount;

  public static final String JSON_PROPERTY_PRODUCE = "produce";
  @jakarta.annotation.Nullable
  private String produce;

  public static final String JSON_PROPERTY_ORGANIC = "organic";
  @jakarta.annotation.Nonnull
  private Boolean organic;

  public static final String JSON_PROPERTY_CARRIER = "carrier";
  @jakarta.annotation.Nullable
  private String carrier;

  public static final String JSON_PROPERTY_CARRIER_SCAC = "carrier_scac";
  @jakarta.annotation.Nullable
  private String carrierScac;

  public static final String JSON_PROPERTY_SUPPLIER = "supplier";
  @jakarta.annotation.Nullable
  private String supplier;

  public static final String JSON_PROPERTY_CUSTOMER = "customer";
  @jakarta.annotation.Nullable
  private String customer;

  public static final String JSON_PROPERTY_FORWARDER = "forwarder";
  @jakarta.annotation.Nullable
  private String forwarder;

  public static final String JSON_PROPERTY_CONSIGNOR = "consignor";
  @jakarta.annotation.Nullable
  private String consignor;

  public static final String JSON_PROPERTY_CONSIGNEE = "consignee";
  @jakarta.annotation.Nullable
  private String consignee;

  public static final String JSON_PROPERTY_ORIGIN_LOCATION = "origin_location";
  @jakarta.annotation.Nullable
  private String originLocation;

  public static final String JSON_PROPERTY_ORIGIN_COUNTRY = "origin_country";
  @jakarta.annotation.Nullable
  private String originCountry;

  public static final String JSON_PROPERTY_DESTINATION_LOCATION = "destination_location";
  @jakarta.annotation.Nullable
  private String destinationLocation;

  public static final String JSON_PROPERTY_DESTINATION_COUNTRY = "destination_country";
  @jakarta.annotation.Nullable
  private String destinationCountry;

  public static final String JSON_PROPERTY_POL = "pol";
  @jakarta.annotation.Nullable
  private String pol;

  public static final String JSON_PROPERTY_POL_LOCODE = "pol_locode";
  @jakarta.annotation.Nullable
  private String polLocode;

  public static final String JSON_PROPERTY_POD = "pod";
  @jakarta.annotation.Nullable
  private String pod;

  public static final String JSON_PROPERTY_POD_LOCODE = "pod_locode";
  @jakarta.annotation.Nullable
  private String podLocode;

  public static final String JSON_PROPERTY_ETD = "etd";
  @jakarta.annotation.Nullable
  private OffsetDateTime etd;

  public static final String JSON_PROPERTY_ATD = "atd";
  @jakarta.annotation.Nullable
  private OffsetDateTime atd;

  public static final String JSON_PROPERTY_ETA = "eta";
  @jakarta.annotation.Nullable
  private OffsetDateTime eta;

  public static final String JSON_PROPERTY_ORIGINAL_ETA = "original_eta";
  @jakarta.annotation.Nullable
  private OffsetDateTime originalEta;

  public static final String JSON_PROPERTY_AVAILABILITY_DATE = "availability_date";
  @jakarta.annotation.Nullable
  private LocalDate availabilityDate;

  public static final String JSON_PROPERTY_ATA = "ata";
  @jakarta.annotation.Nullable
  private OffsetDateTime ata;

  public static final String JSON_PROPERTY_TRANSIT_DAYS = "transit_days";
  @jakarta.annotation.Nullable
  private BigDecimal transitDays;

  public static final String JSON_PROPERTY_DELAY_DAYS = "delay_days";
  @jakarta.annotation.Nullable
  private BigDecimal delayDays;

  public static final String JSON_PROPERTY_FREE_TIME_END = "free_time_end";
  @jakarta.annotation.Nullable
  private LocalDate freeTimeEnd;

  public static final String JSON_PROPERTY_DEMURRAGE_STATE = "demurrage_state";
  @jakarta.annotation.Nullable
  private String demurrageState;

  public static final String JSON_PROPERTY_DEMURRAGE_FREE_DAYS = "demurrage_free_days";
  @jakarta.annotation.Nullable
  private Integer demurrageFreeDays;

  public static final String JSON_PROPERTY_DEMURRAGE_OVERDUE_DAYS = "demurrage_overdue_days";
  @jakarta.annotation.Nullable
  private Integer demurrageOverdueDays;

  public static final String JSON_PROPERTY_DETENTION_LAST_FREE_DAY = "detention_last_free_day";
  @jakarta.annotation.Nullable
  private LocalDate detentionLastFreeDay;

  public static final String JSON_PROPERTY_DETENTION_OVERDUE_DAYS = "detention_overdue_days";
  @jakarta.annotation.Nullable
  private Integer detentionOverdueDays;

  public static final String JSON_PROPERTY_PALLETS = "pallets";
  @jakarta.annotation.Nonnull
  private Integer pallets;

  public static final String JSON_PROPERTY_BOXES = "boxes";
  @jakarta.annotation.Nonnull
  private Integer boxes;

  public static final String JSON_PROPERTY_NET_WEIGHT_KG = "net_weight_kg";
  @jakarta.annotation.Nonnull
  private BigDecimal netWeightKg;

  public static final String JSON_PROPERTY_GROSS_WEIGHT_KG = "gross_weight_kg";
  @jakarta.annotation.Nonnull
  private BigDecimal grossWeightKg;

  public static final String JSON_PROPERTY_CO2_TONNES = "co2_tonnes";
  @jakarta.annotation.Nullable
  private BigDecimal co2Tonnes;

  public static final String JSON_PROPERTY_INVOICE_VALUE = "invoice_value";
  @jakarta.annotation.Nullable
  private BigDecimal invoiceValue;

  public static final String JSON_PROPERTY_INVOICE_CURRENCY = "invoice_currency";
  @jakarta.annotation.Nullable
  private String invoiceCurrency;

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_APPROVED_AT = "approved_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime approvedAt;

  public static final String JSON_PROPERTY_VALIDATED_AT = "validated_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime validatedAt;

  public static final String JSON_PROPERTY_ARCHIVED_AT = "archived_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime archivedAt;

  public static final String JSON_PROPERTY_UPDATED_AT = "updated_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime updatedAt;

  public static final String JSON_PROPERTY_NET_WEIGHT_LB = "net_weight_lb";
  @jakarta.annotation.Nonnull
  private Double netWeightLb;

  public static final String JSON_PROPERTY_GROSS_WEIGHT_LB = "gross_weight_lb";
  @jakarta.annotation.Nonnull
  private Double grossWeightLb;

  public static final String JSON_PROPERTY_ORIGIN_CODE = "origin_code";
  @jakarta.annotation.Nullable
  private String originCode;

  public static final String JSON_PROPERTY_DESTINATION_CODE = "destination_code";
  @jakarta.annotation.Nullable
  private String destinationCode;

  public static final String JSON_PROPERTY_FREE_DAYS_LEFT = "free_days_left";
  @jakarta.annotation.Nullable
  private Integer freeDaysLeft;

  public static final String JSON_PROPERTY_DD_COST_ESTIMATE = "dd_cost_estimate";
  @jakarta.annotation.Nullable
  private Double ddCostEstimate;

  public static final String JSON_PROPERTY_DD_COST_CURRENCY = "dd_cost_currency";
  @jakarta.annotation.Nullable
  private String ddCostCurrency;

  public static final String JSON_PROPERTY_DD_COST_PER_DAY = "dd_cost_per_day";
  @jakarta.annotation.Nullable
  private Double ddCostPerDay;

  public static final String JSON_PROPERTY_DD_COST_AT_LEAST = "dd_cost_at_least";
  @jakarta.annotation.Nullable
  private Boolean ddCostAtLeast;

  public static final String JSON_PROPERTY_DD_COST_FINAL = "dd_cost_final";
  @jakarta.annotation.Nullable
  private Boolean ddCostFinal;

  public ShipmentFeedRow() { 
  }

  public ShipmentFeedRow id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The shipment id. Use it to join with the events feed and to call the per-shipment endpoints.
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


  public ShipmentFeedRow reference(@jakarta.annotation.Nonnull String reference) {
    this.reference = reference;
    return this;
  }

  /**
   * Trackberry&#39;s own reference for the shipment.
   * @return reference
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_REFERENCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getReference() {
    return reference;
  }


  @JsonProperty(value = JSON_PROPERTY_REFERENCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReference(@jakarta.annotation.Nonnull String reference) {
    this.reference = reference;
  }


  public ShipmentFeedRow erpReference(@jakarta.annotation.Nullable String erpReference) {
    this.erpReference = erpReference;
    return this;
  }

  /**
   * Your ERP or purchase order reference, when one was set.
   * @return erpReference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ERP_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getErpReference() {
    return erpReference;
  }


  @JsonProperty(value = JSON_PROPERTY_ERP_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setErpReference(@jakarta.annotation.Nullable String erpReference) {
    this.erpReference = erpReference;
  }


  public ShipmentFeedRow displayName(@jakarta.annotation.Nonnull String displayName) {
    this.displayName = displayName;
    return this;
  }

  /**
   * What people call the shipment: the container numbers for ocean (comma separated), the air waybill for air, otherwise the transport reference or Trackberry&#39;s reference.
   * @return displayName
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DISPLAY_NAME, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getDisplayName() {
    return displayName;
  }


  @JsonProperty(value = JSON_PROPERTY_DISPLAY_NAME, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDisplayName(@jakarta.annotation.Nonnull String displayName) {
    this.displayName = displayName;
  }


  public ShipmentFeedRow transportType(@jakarta.annotation.Nullable TransportTypeEnum transportType) {
    this.transportType = transportType;
    return this;
  }

  /**
   * The mode of transport.
   * @return transportType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TransportTypeEnum getTransportType() {
    return transportType;
  }


  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTransportType(@jakarta.annotation.Nullable TransportTypeEnum transportType) {
    this.transportType = transportType;
  }


  public ShipmentFeedRow loadType(@jakarta.annotation.Nullable LoadTypeEnum loadType) {
    this.loadType = loadType;
    return this;
  }

  /**
   * Full container load or less than container load. Null for air, road or when unknown.
   * @return loadType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LOAD_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LoadTypeEnum getLoadType() {
    return loadType;
  }


  @JsonProperty(value = JSON_PROPERTY_LOAD_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLoadType(@jakarta.annotation.Nullable LoadTypeEnum loadType) {
    this.loadType = loadType;
  }


  public ShipmentFeedRow status(@jakarta.annotation.Nonnull StatusEnum status) {
    this.status = status;
    return this;
  }

  /**
   * Where the shipment stands in its lifecycle.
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


  public ShipmentFeedRow archived(@jakarta.annotation.Nonnull Boolean archived) {
    this.archived = archived;
    return this;
  }

  /**
   * Whether the shipment has been archived.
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


  public ShipmentFeedRow transportReference(@jakarta.annotation.Nullable String transportReference) {
    this.transportReference = transportReference;
    return this;
  }

  /**
   * The bill of lading number for ocean or the air waybill number for air.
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


  public ShipmentFeedRow houseBl(@jakarta.annotation.Nullable String houseBl) {
    this.houseBl = houseBl;
    return this;
  }

  /**
   * The forwarder&#39;s house bill of lading, for consolidated cargo.
   * @return houseBl
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_HOUSE_BL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getHouseBl() {
    return houseBl;
  }


  @JsonProperty(value = JSON_PROPERTY_HOUSE_BL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setHouseBl(@jakarta.annotation.Nullable String houseBl) {
    this.houseBl = houseBl;
  }


  public ShipmentFeedRow containerCount(@jakarta.annotation.Nonnull Integer containerCount) {
    this.containerCount = containerCount;
    return this;
  }

  /**
   * Number of containers on the shipment.
   * @return containerCount
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CONTAINER_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getContainerCount() {
    return containerCount;
  }


  @JsonProperty(value = JSON_PROPERTY_CONTAINER_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setContainerCount(@jakarta.annotation.Nonnull Integer containerCount) {
    this.containerCount = containerCount;
  }


  public ShipmentFeedRow produce(@jakarta.annotation.Nullable String produce) {
    this.produce = produce;
    return this;
  }

  /**
   * The produce names found on the packing lists, separated by semicolons.
   * @return produce
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PRODUCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getProduce() {
    return produce;
  }


  @JsonProperty(value = JSON_PROPERTY_PRODUCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setProduce(@jakarta.annotation.Nullable String produce) {
    this.produce = produce;
  }


  public ShipmentFeedRow organic(@jakarta.annotation.Nonnull Boolean organic) {
    this.organic = organic;
    return this;
  }

  /**
   * Whether any packing line is organic.
   * @return organic
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ORGANIC, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getOrganic() {
    return organic;
  }


  @JsonProperty(value = JSON_PROPERTY_ORGANIC, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOrganic(@jakarta.annotation.Nonnull Boolean organic) {
    this.organic = organic;
  }


  public ShipmentFeedRow carrier(@jakarta.annotation.Nullable String carrier) {
    this.carrier = carrier;
    return this;
  }

  /**
   * The shipping line or airline under one canonical name, so the same carrier is never spelled two ways.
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


  public ShipmentFeedRow carrierScac(@jakarta.annotation.Nullable String carrierScac) {
    this.carrierScac = carrierScac;
    return this;
  }

  /**
   * The carrier&#39;s SCAC or airline code.
   * @return carrierScac
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CARRIER_SCAC, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCarrierScac() {
    return carrierScac;
  }


  @JsonProperty(value = JSON_PROPERTY_CARRIER_SCAC, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCarrierScac(@jakarta.annotation.Nullable String carrierScac) {
    this.carrierScac = carrierScac;
  }


  public ShipmentFeedRow supplier(@jakarta.annotation.Nullable String supplier) {
    this.supplier = supplier;
    return this;
  }

  /**
   * The supplier the goods were bought from.
   * @return supplier
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUPPLIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSupplier() {
    return supplier;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPPLIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupplier(@jakarta.annotation.Nullable String supplier) {
    this.supplier = supplier;
  }


  public ShipmentFeedRow customer(@jakarta.annotation.Nullable String customer) {
    this.customer = customer;
    return this;
  }

  /**
   * The customer the goods are sold to (exports).
   * @return customer
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CUSTOMER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCustomer() {
    return customer;
  }


  @JsonProperty(value = JSON_PROPERTY_CUSTOMER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCustomer(@jakarta.annotation.Nullable String customer) {
    this.customer = customer;
  }


  public ShipmentFeedRow forwarder(@jakarta.annotation.Nullable String forwarder) {
    this.forwarder = forwarder;
    return this;
  }

  /**
   * The freight forwarder that moved the shipment.
   * @return forwarder
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FORWARDER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getForwarder() {
    return forwarder;
  }


  @JsonProperty(value = JSON_PROPERTY_FORWARDER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setForwarder(@jakarta.annotation.Nullable String forwarder) {
    this.forwarder = forwarder;
  }


  public ShipmentFeedRow consignor(@jakarta.annotation.Nullable String consignor) {
    this.consignor = consignor;
    return this;
  }

  /**
   * The consignor as written on the transport document.
   * @return consignor
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CONSIGNOR, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getConsignor() {
    return consignor;
  }


  @JsonProperty(value = JSON_PROPERTY_CONSIGNOR, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setConsignor(@jakarta.annotation.Nullable String consignor) {
    this.consignor = consignor;
  }


  public ShipmentFeedRow consignee(@jakarta.annotation.Nullable String consignee) {
    this.consignee = consignee;
    return this;
  }

  /**
   * The consignee as written on the transport document.
   * @return consignee
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CONSIGNEE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getConsignee() {
    return consignee;
  }


  @JsonProperty(value = JSON_PROPERTY_CONSIGNEE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setConsignee(@jakarta.annotation.Nullable String consignee) {
    this.consignee = consignee;
  }


  public ShipmentFeedRow originLocation(@jakarta.annotation.Nullable String originLocation) {
    this.originLocation = originLocation;
    return this;
  }

  /**
   * Place of origin.
   * @return originLocation
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ORIGIN_LOCATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getOriginLocation() {
    return originLocation;
  }


  @JsonProperty(value = JSON_PROPERTY_ORIGIN_LOCATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOriginLocation(@jakarta.annotation.Nullable String originLocation) {
    this.originLocation = originLocation;
  }


  public ShipmentFeedRow originCountry(@jakarta.annotation.Nullable String originCountry) {
    this.originCountry = originCountry;
    return this;
  }

  /**
   * Country of origin.
   * @return originCountry
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ORIGIN_COUNTRY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getOriginCountry() {
    return originCountry;
  }


  @JsonProperty(value = JSON_PROPERTY_ORIGIN_COUNTRY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOriginCountry(@jakarta.annotation.Nullable String originCountry) {
    this.originCountry = originCountry;
  }


  public ShipmentFeedRow destinationLocation(@jakarta.annotation.Nullable String destinationLocation) {
    this.destinationLocation = destinationLocation;
    return this;
  }

  /**
   * Place of destination.
   * @return destinationLocation
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DESTINATION_LOCATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getDestinationLocation() {
    return destinationLocation;
  }


  @JsonProperty(value = JSON_PROPERTY_DESTINATION_LOCATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDestinationLocation(@jakarta.annotation.Nullable String destinationLocation) {
    this.destinationLocation = destinationLocation;
  }


  public ShipmentFeedRow destinationCountry(@jakarta.annotation.Nullable String destinationCountry) {
    this.destinationCountry = destinationCountry;
    return this;
  }

  /**
   * Country of destination.
   * @return destinationCountry
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DESTINATION_COUNTRY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getDestinationCountry() {
    return destinationCountry;
  }


  @JsonProperty(value = JSON_PROPERTY_DESTINATION_COUNTRY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDestinationCountry(@jakarta.annotation.Nullable String destinationCountry) {
    this.destinationCountry = destinationCountry;
  }


  public ShipmentFeedRow pol(@jakarta.annotation.Nullable String pol) {
    this.pol = pol;
    return this;
  }

  /**
   * Port of loading as the carrier names it.
   * @return pol
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_POL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPol() {
    return pol;
  }


  @JsonProperty(value = JSON_PROPERTY_POL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPol(@jakarta.annotation.Nullable String pol) {
    this.pol = pol;
  }


  public ShipmentFeedRow polLocode(@jakarta.annotation.Nullable String polLocode) {
    this.polLocode = polLocode;
    return this;
  }

  /**
   * UN/LOCODE of the port of loading, when known.
   * @return polLocode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_POL_LOCODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPolLocode() {
    return polLocode;
  }


  @JsonProperty(value = JSON_PROPERTY_POL_LOCODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPolLocode(@jakarta.annotation.Nullable String polLocode) {
    this.polLocode = polLocode;
  }


  public ShipmentFeedRow pod(@jakarta.annotation.Nullable String pod) {
    this.pod = pod;
    return this;
  }

  /**
   * Port of discharge as the carrier names it.
   * @return pod
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_POD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPod() {
    return pod;
  }


  @JsonProperty(value = JSON_PROPERTY_POD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPod(@jakarta.annotation.Nullable String pod) {
    this.pod = pod;
  }


  public ShipmentFeedRow podLocode(@jakarta.annotation.Nullable String podLocode) {
    this.podLocode = podLocode;
    return this;
  }

  /**
   * UN/LOCODE of the port of discharge, when known.
   * @return podLocode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_POD_LOCODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPodLocode() {
    return podLocode;
  }


  @JsonProperty(value = JSON_PROPERTY_POD_LOCODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPodLocode(@jakarta.annotation.Nullable String podLocode) {
    this.podLocode = podLocode;
  }


  public ShipmentFeedRow etd(@jakarta.annotation.Nullable OffsetDateTime etd) {
    this.etd = etd;
    return this;
  }

  /**
   * Estimated (later actual) time of departure.
   * @return etd
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ETD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getEtd() {
    return etd;
  }


  @JsonProperty(value = JSON_PROPERTY_ETD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEtd(@jakarta.annotation.Nullable OffsetDateTime etd) {
    this.etd = etd;
  }


  public ShipmentFeedRow atd(@jakarta.annotation.Nullable OffsetDateTime atd) {
    this.atd = atd;
    return this;
  }

  /**
   * Actual time of departure from the port of loading. Null until the carrier confirms it.
   * @return atd
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ATD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getAtd() {
    return atd;
  }


  @JsonProperty(value = JSON_PROPERTY_ATD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAtd(@jakarta.annotation.Nullable OffsetDateTime atd) {
    this.atd = atd;
  }


  public ShipmentFeedRow eta(@jakarta.annotation.Nullable OffsetDateTime eta) {
    this.eta = eta;
    return this;
  }

  /**
   * Current estimated arrival: the shipment&#39;s ETA, else the earliest container ETA.
   * @return eta
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getEta() {
    return eta;
  }


  @JsonProperty(value = JSON_PROPERTY_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEta(@jakarta.annotation.Nullable OffsetDateTime eta) {
    this.eta = eta;
  }


  public ShipmentFeedRow originalEta(@jakarta.annotation.Nullable OffsetDateTime originalEta) {
    this.originalEta = originalEta;
    return this;
  }

  /**
   * The first ETA Trackberry recorded, the baseline for delays.
   * @return originalEta
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ORIGINAL_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getOriginalEta() {
    return originalEta;
  }


  @JsonProperty(value = JSON_PROPERTY_ORIGINAL_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOriginalEta(@jakarta.annotation.Nullable OffsetDateTime originalEta) {
    this.originalEta = originalEta;
  }


  public ShipmentFeedRow availabilityDate(@jakarta.annotation.Nullable LocalDate availabilityDate) {
    this.availabilityDate = availabilityDate;
    return this;
  }

  /**
   * The date the cargo can be picked up and sold, the ETA plus the organization&#39;s working days, skipping weekends and the destination port&#39;s public holidays. Null unless the organization uses availability dates, and for shipments by air or road, to ports the rule does not cover, or with no ETA.
   * @return availabilityDate
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_AVAILABILITY_DATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getAvailabilityDate() {
    return availabilityDate;
  }


  @JsonProperty(value = JSON_PROPERTY_AVAILABILITY_DATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAvailabilityDate(@jakarta.annotation.Nullable LocalDate availabilityDate) {
    this.availabilityDate = availabilityDate;
  }


  public ShipmentFeedRow ata(@jakarta.annotation.Nullable OffsetDateTime ata) {
    this.ata = ata;
    return this;
  }

  /**
   * Actual time of arrival at the port of discharge. Null until the carrier confirms it.
   * @return ata
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ATA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getAta() {
    return ata;
  }


  @JsonProperty(value = JSON_PROPERTY_ATA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAta(@jakarta.annotation.Nullable OffsetDateTime ata) {
    this.ata = ata;
  }


  public ShipmentFeedRow transitDays(@jakarta.annotation.Nullable BigDecimal transitDays) {
    this.transitDays = transitDays;
    return this;
  }

  /**
   * Days from actual departure to actual arrival, one decimal. Null until both are known.
   * @return transitDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TRANSIT_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getTransitDays() {
    return transitDays;
  }


  @JsonProperty(value = JSON_PROPERTY_TRANSIT_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTransitDays(@jakarta.annotation.Nullable BigDecimal transitDays) {
    this.transitDays = transitDays;
  }


  public ShipmentFeedRow delayDays(@jakarta.annotation.Nullable BigDecimal delayDays) {
    this.delayDays = delayDays;
    return this;
  }

  /**
   * Days between the original ETA and the actual arrival, one decimal. Positive is late, negative is early. Null until the shipment has arrived.
   * @return delayDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DELAY_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getDelayDays() {
    return delayDays;
  }


  @JsonProperty(value = JSON_PROPERTY_DELAY_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDelayDays(@jakarta.annotation.Nullable BigDecimal delayDays) {
    this.delayDays = delayDays;
  }


  public ShipmentFeedRow freeTimeEnd(@jakarta.annotation.Nullable LocalDate freeTimeEnd) {
    this.freeTimeEnd = freeTimeEnd;
    return this;
  }

  /**
   * The last free day of the demurrage clock (the day free time ends). Null when there is no clock or no terms.
   * @return freeTimeEnd
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FREE_TIME_END, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getFreeTimeEnd() {
    return freeTimeEnd;
  }


  @JsonProperty(value = JSON_PROPERTY_FREE_TIME_END, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFreeTimeEnd(@jakarta.annotation.Nullable LocalDate freeTimeEnd) {
    this.freeTimeEnd = freeTimeEnd;
  }


  public ShipmentFeedRow demurrageState(@jakarta.annotation.Nullable String demurrageState) {
    this.demurrageState = demurrageState;
    return this;
  }

  /**
   * State of the most urgent demurrage clock, for example &#x60;running&#x60;, &#x60;stopped&#x60; or &#x60;not_started&#x60;.
   * @return demurrageState
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DEMURRAGE_STATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getDemurrageState() {
    return demurrageState;
  }


  @JsonProperty(value = JSON_PROPERTY_DEMURRAGE_STATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDemurrageState(@jakarta.annotation.Nullable String demurrageState) {
    this.demurrageState = demurrageState;
  }


  public ShipmentFeedRow demurrageFreeDays(@jakarta.annotation.Nullable Integer demurrageFreeDays) {
    this.demurrageFreeDays = demurrageFreeDays;
    return this;
  }

  /**
   * Free days granted before demurrage starts, when known.
   * @return demurrageFreeDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DEMURRAGE_FREE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getDemurrageFreeDays() {
    return demurrageFreeDays;
  }


  @JsonProperty(value = JSON_PROPERTY_DEMURRAGE_FREE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDemurrageFreeDays(@jakarta.annotation.Nullable Integer demurrageFreeDays) {
    this.demurrageFreeDays = demurrageFreeDays;
  }


  public ShipmentFeedRow demurrageOverdueDays(@jakarta.annotation.Nullable Integer demurrageOverdueDays) {
    this.demurrageOverdueDays = demurrageOverdueDays;
    return this;
  }

  /**
   * Days beyond the free days that were used. Only set when the clock has stopped.
   * @return demurrageOverdueDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DEMURRAGE_OVERDUE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getDemurrageOverdueDays() {
    return demurrageOverdueDays;
  }


  @JsonProperty(value = JSON_PROPERTY_DEMURRAGE_OVERDUE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDemurrageOverdueDays(@jakarta.annotation.Nullable Integer demurrageOverdueDays) {
    this.demurrageOverdueDays = demurrageOverdueDays;
  }


  public ShipmentFeedRow detentionLastFreeDay(@jakarta.annotation.Nullable LocalDate detentionLastFreeDay) {
    this.detentionLastFreeDay = detentionLastFreeDay;
    return this;
  }

  /**
   * The last free day of the detention clock.
   * @return detentionLastFreeDay
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DETENTION_LAST_FREE_DAY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getDetentionLastFreeDay() {
    return detentionLastFreeDay;
  }


  @JsonProperty(value = JSON_PROPERTY_DETENTION_LAST_FREE_DAY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDetentionLastFreeDay(@jakarta.annotation.Nullable LocalDate detentionLastFreeDay) {
    this.detentionLastFreeDay = detentionLastFreeDay;
  }


  public ShipmentFeedRow detentionOverdueDays(@jakarta.annotation.Nullable Integer detentionOverdueDays) {
    this.detentionOverdueDays = detentionOverdueDays;
    return this;
  }

  /**
   * Days beyond the detention free days that were used. Only set when the clock has stopped.
   * @return detentionOverdueDays
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DETENTION_OVERDUE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getDetentionOverdueDays() {
    return detentionOverdueDays;
  }


  @JsonProperty(value = JSON_PROPERTY_DETENTION_OVERDUE_DAYS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDetentionOverdueDays(@jakarta.annotation.Nullable Integer detentionOverdueDays) {
    this.detentionOverdueDays = detentionOverdueDays;
  }


  public ShipmentFeedRow pallets(@jakarta.annotation.Nonnull Integer pallets) {
    this.pallets = pallets;
    return this;
  }

  /**
   * Number of pallets on the packing lists.
   * @return pallets
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PALLETS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getPallets() {
    return pallets;
  }


  @JsonProperty(value = JSON_PROPERTY_PALLETS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPallets(@jakarta.annotation.Nonnull Integer pallets) {
    this.pallets = pallets;
  }


  public ShipmentFeedRow boxes(@jakarta.annotation.Nonnull Integer boxes) {
    this.boxes = boxes;
    return this;
  }

  /**
   * Number of boxes on the packing lists.
   * @return boxes
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_BOXES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getBoxes() {
    return boxes;
  }


  @JsonProperty(value = JSON_PROPERTY_BOXES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setBoxes(@jakarta.annotation.Nonnull Integer boxes) {
    this.boxes = boxes;
  }


  public ShipmentFeedRow netWeightKg(@jakarta.annotation.Nonnull BigDecimal netWeightKg) {
    this.netWeightKg = netWeightKg;
    return this;
  }

  /**
   * Net weight from the packing lists, in kilograms.
   * @return netWeightKg
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_NET_WEIGHT_KG, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getNetWeightKg() {
    return netWeightKg;
  }


  @JsonProperty(value = JSON_PROPERTY_NET_WEIGHT_KG, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNetWeightKg(@jakarta.annotation.Nonnull BigDecimal netWeightKg) {
    this.netWeightKg = netWeightKg;
  }


  public ShipmentFeedRow grossWeightKg(@jakarta.annotation.Nonnull BigDecimal grossWeightKg) {
    this.grossWeightKg = grossWeightKg;
    return this;
  }

  /**
   * Gross weight from the packing lists, in kilograms.
   * @return grossWeightKg
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_GROSS_WEIGHT_KG, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getGrossWeightKg() {
    return grossWeightKg;
  }


  @JsonProperty(value = JSON_PROPERTY_GROSS_WEIGHT_KG, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGrossWeightKg(@jakarta.annotation.Nonnull BigDecimal grossWeightKg) {
    this.grossWeightKg = grossWeightKg;
  }


  public ShipmentFeedRow co2Tonnes(@jakarta.annotation.Nullable BigDecimal co2Tonnes) {
    this.co2Tonnes = co2Tonnes;
    return this;
  }

  /**
   * Estimated CO2 emissions in tonnes, when computed.
   * @return co2Tonnes
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CO2_TONNES, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getCo2Tonnes() {
    return co2Tonnes;
  }


  @JsonProperty(value = JSON_PROPERTY_CO2_TONNES, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCo2Tonnes(@jakarta.annotation.Nullable BigDecimal co2Tonnes) {
    this.co2Tonnes = co2Tonnes;
  }


  public ShipmentFeedRow invoiceValue(@jakarta.annotation.Nullable BigDecimal invoiceValue) {
    this.invoiceValue = invoiceValue;
    return this;
  }

  /**
   * Sum of the invoice line totals. Null when there are no invoices, or when they mix currencies.
   * @return invoiceValue
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_INVOICE_VALUE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getInvoiceValue() {
    return invoiceValue;
  }


  @JsonProperty(value = JSON_PROPERTY_INVOICE_VALUE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setInvoiceValue(@jakarta.annotation.Nullable BigDecimal invoiceValue) {
    this.invoiceValue = invoiceValue;
  }


  public ShipmentFeedRow invoiceCurrency(@jakarta.annotation.Nullable String invoiceCurrency) {
    this.invoiceCurrency = invoiceCurrency;
    return this;
  }

  /**
   * The currency of &#x60;invoice_value&#x60;.
   * @return invoiceCurrency
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_INVOICE_CURRENCY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getInvoiceCurrency() {
    return invoiceCurrency;
  }


  @JsonProperty(value = JSON_PROPERTY_INVOICE_CURRENCY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setInvoiceCurrency(@jakarta.annotation.Nullable String invoiceCurrency) {
    this.invoiceCurrency = invoiceCurrency;
  }


  public ShipmentFeedRow createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When the shipment was created in Trackberry.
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


  public ShipmentFeedRow approvedAt(@jakarta.annotation.Nullable OffsetDateTime approvedAt) {
    this.approvedAt = approvedAt;
    return this;
  }

  /**
   * When the shipment was approved.
   * @return approvedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_APPROVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getApprovedAt() {
    return approvedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_APPROVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setApprovedAt(@jakarta.annotation.Nullable OffsetDateTime approvedAt) {
    this.approvedAt = approvedAt;
  }


  public ShipmentFeedRow validatedAt(@jakarta.annotation.Nullable OffsetDateTime validatedAt) {
    this.validatedAt = validatedAt;
    return this;
  }

  /**
   * When the shipment was validated.
   * @return validatedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VALIDATED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getValidatedAt() {
    return validatedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_VALIDATED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setValidatedAt(@jakarta.annotation.Nullable OffsetDateTime validatedAt) {
    this.validatedAt = validatedAt;
  }


  public ShipmentFeedRow archivedAt(@jakarta.annotation.Nullable OffsetDateTime archivedAt) {
    this.archivedAt = archivedAt;
    return this;
  }

  /**
   * When the shipment was archived.
   * @return archivedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ARCHIVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getArchivedAt() {
    return archivedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_ARCHIVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setArchivedAt(@jakarta.annotation.Nullable OffsetDateTime archivedAt) {
    this.archivedAt = archivedAt;
  }


  public ShipmentFeedRow updatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
    return this;
  }

  /**
   * When the shipment last changed.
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


  public ShipmentFeedRow netWeightLb(@jakarta.annotation.Nonnull Double netWeightLb) {
    this.netWeightLb = netWeightLb;
    return this;
  }

  /**
   * The same net weight as net_weight_kg, in pounds.
   * @return netWeightLb
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_NET_WEIGHT_LB, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Double getNetWeightLb() {
    return netWeightLb;
  }


  @JsonProperty(value = JSON_PROPERTY_NET_WEIGHT_LB, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNetWeightLb(@jakarta.annotation.Nonnull Double netWeightLb) {
    this.netWeightLb = netWeightLb;
  }


  public ShipmentFeedRow grossWeightLb(@jakarta.annotation.Nonnull Double grossWeightLb) {
    this.grossWeightLb = grossWeightLb;
    return this;
  }

  /**
   * The same gross weight as gross_weight_kg, in pounds.
   * @return grossWeightLb
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_GROSS_WEIGHT_LB, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Double getGrossWeightLb() {
    return grossWeightLb;
  }


  @JsonProperty(value = JSON_PROPERTY_GROSS_WEIGHT_LB, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGrossWeightLb(@jakarta.annotation.Nonnull Double grossWeightLb) {
    this.grossWeightLb = grossWeightLb;
  }


  public ShipmentFeedRow originCode(@jakarta.annotation.Nullable String originCode) {
    this.originCode = originCode;
    return this;
  }

  /**
   * Canonical code of the place of origin: a UN/LOCODE for a port or an IATA code for an airport. Null when the place is only known by name.
   * @return originCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ORIGIN_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getOriginCode() {
    return originCode;
  }


  @JsonProperty(value = JSON_PROPERTY_ORIGIN_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOriginCode(@jakarta.annotation.Nullable String originCode) {
    this.originCode = originCode;
  }


  public ShipmentFeedRow destinationCode(@jakarta.annotation.Nullable String destinationCode) {
    this.destinationCode = destinationCode;
    return this;
  }

  /**
   * Canonical code of the place of destination: a UN/LOCODE for a port or an IATA code for an airport. Null when the place is only known by name.
   * @return destinationCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DESTINATION_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getDestinationCode() {
    return destinationCode;
  }


  @JsonProperty(value = JSON_PROPERTY_DESTINATION_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDestinationCode(@jakarta.annotation.Nullable String destinationCode) {
    this.destinationCode = destinationCode;
  }


  public ShipmentFeedRow freeDaysLeft(@jakarta.annotation.Nullable Integer freeDaysLeft) {
    this.freeDaysLeft = freeDaysLeft;
    return this;
  }

  /**
   * Days left on the active free-time clock while it runs, the same number as the shipments list. Negative means days over. Null when no clock is running.
   * @return freeDaysLeft
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS_LEFT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getFreeDaysLeft() {
    return freeDaysLeft;
  }


  @JsonProperty(value = JSON_PROPERTY_FREE_DAYS_LEFT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFreeDaysLeft(@jakarta.annotation.Nullable Integer freeDaysLeft) {
    this.freeDaysLeft = freeDaysLeft;
  }


  public ShipmentFeedRow ddCostEstimate(@jakarta.annotation.Nullable Double ddCostEstimate) {
    this.ddCostEstimate = ddCostEstimate;
    return this;
  }

  /**
   * What demurrage, detention and storage are expected to have cost so far, in dd_cost_currency. Null for a shipment that is not ocean, that has nothing priced or started, or whose charges are in more than one currency.
   * @return ddCostEstimate
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DD_COST_ESTIMATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Double getDdCostEstimate() {
    return ddCostEstimate;
  }


  @JsonProperty(value = JSON_PROPERTY_DD_COST_ESTIMATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDdCostEstimate(@jakarta.annotation.Nullable Double ddCostEstimate) {
    this.ddCostEstimate = ddCostEstimate;
  }


  public ShipmentFeedRow ddCostCurrency(@jakarta.annotation.Nullable String ddCostCurrency) {
    this.ddCostCurrency = ddCostCurrency;
    return this;
  }

  /**
   * Currency code of dd_cost_estimate and dd_cost_per_day.
   * @return ddCostCurrency
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DD_COST_CURRENCY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getDdCostCurrency() {
    return ddCostCurrency;
  }


  @JsonProperty(value = JSON_PROPERTY_DD_COST_CURRENCY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDdCostCurrency(@jakarta.annotation.Nullable String ddCostCurrency) {
    this.ddCostCurrency = ddCostCurrency;
  }


  public ShipmentFeedRow ddCostPerDay(@jakarta.annotation.Nullable Double ddCostPerDay) {
    this.ddCostPerDay = ddCostPerDay;
    return this;
  }

  /**
   * What one more day adds, tomorrow&#39;s rate of every window still running. 0 when nothing is running or tomorrow is still free.
   * @return ddCostPerDay
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DD_COST_PER_DAY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Double getDdCostPerDay() {
    return ddCostPerDay;
  }


  @JsonProperty(value = JSON_PROPERTY_DD_COST_PER_DAY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDdCostPerDay(@jakarta.annotation.Nullable Double ddCostPerDay) {
    this.ddCostPerDay = ddCostPerDay;
  }


  public ShipmentFeedRow ddCostAtLeast(@jakarta.annotation.Nullable Boolean ddCostAtLeast) {
    this.ddCostAtLeast = ddCostAtLeast;
    return this;
  }

  /**
   * True when dd_cost_estimate is a floor: a window whose end was never reported, a missing D&amp;D rate, or only a terminal&#39;s maximum rate priced. The shipment page says \&quot;at least\&quot;.
   * @return ddCostAtLeast
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DD_COST_AT_LEAST, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getDdCostAtLeast() {
    return ddCostAtLeast;
  }


  @JsonProperty(value = JSON_PROPERTY_DD_COST_AT_LEAST, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDdCostAtLeast(@jakarta.annotation.Nullable Boolean ddCostAtLeast) {
    this.ddCostAtLeast = ddCostAtLeast;
  }


  public ShipmentFeedRow ddCostFinal(@jakarta.annotation.Nullable Boolean ddCostFinal) {
    this.ddCostFinal = ddCostFinal;
    return this;
  }

  /**
   * True when every box is back and the figure is complete, so it will not grow.
   * @return ddCostFinal
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DD_COST_FINAL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getDdCostFinal() {
    return ddCostFinal;
  }


  @JsonProperty(value = JSON_PROPERTY_DD_COST_FINAL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDdCostFinal(@jakarta.annotation.Nullable Boolean ddCostFinal) {
    this.ddCostFinal = ddCostFinal;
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
  public ShipmentFeedRow putAdditionalProperty(String key, Object value) {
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
   * Return true if this ShipmentFeedRow object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ShipmentFeedRow shipmentFeedRow = (ShipmentFeedRow) o;
    return Objects.equals(this.id, shipmentFeedRow.id) &&
        Objects.equals(this.reference, shipmentFeedRow.reference) &&
        Objects.equals(this.erpReference, shipmentFeedRow.erpReference) &&
        Objects.equals(this.displayName, shipmentFeedRow.displayName) &&
        Objects.equals(this.transportType, shipmentFeedRow.transportType) &&
        Objects.equals(this.loadType, shipmentFeedRow.loadType) &&
        Objects.equals(this.status, shipmentFeedRow.status) &&
        Objects.equals(this.archived, shipmentFeedRow.archived) &&
        Objects.equals(this.transportReference, shipmentFeedRow.transportReference) &&
        Objects.equals(this.houseBl, shipmentFeedRow.houseBl) &&
        Objects.equals(this.containerCount, shipmentFeedRow.containerCount) &&
        Objects.equals(this.produce, shipmentFeedRow.produce) &&
        Objects.equals(this.organic, shipmentFeedRow.organic) &&
        Objects.equals(this.carrier, shipmentFeedRow.carrier) &&
        Objects.equals(this.carrierScac, shipmentFeedRow.carrierScac) &&
        Objects.equals(this.supplier, shipmentFeedRow.supplier) &&
        Objects.equals(this.customer, shipmentFeedRow.customer) &&
        Objects.equals(this.forwarder, shipmentFeedRow.forwarder) &&
        Objects.equals(this.consignor, shipmentFeedRow.consignor) &&
        Objects.equals(this.consignee, shipmentFeedRow.consignee) &&
        Objects.equals(this.originLocation, shipmentFeedRow.originLocation) &&
        Objects.equals(this.originCountry, shipmentFeedRow.originCountry) &&
        Objects.equals(this.destinationLocation, shipmentFeedRow.destinationLocation) &&
        Objects.equals(this.destinationCountry, shipmentFeedRow.destinationCountry) &&
        Objects.equals(this.pol, shipmentFeedRow.pol) &&
        Objects.equals(this.polLocode, shipmentFeedRow.polLocode) &&
        Objects.equals(this.pod, shipmentFeedRow.pod) &&
        Objects.equals(this.podLocode, shipmentFeedRow.podLocode) &&
        Objects.equals(this.etd, shipmentFeedRow.etd) &&
        Objects.equals(this.atd, shipmentFeedRow.atd) &&
        Objects.equals(this.eta, shipmentFeedRow.eta) &&
        Objects.equals(this.originalEta, shipmentFeedRow.originalEta) &&
        Objects.equals(this.availabilityDate, shipmentFeedRow.availabilityDate) &&
        Objects.equals(this.ata, shipmentFeedRow.ata) &&
        Objects.equals(this.transitDays, shipmentFeedRow.transitDays) &&
        Objects.equals(this.delayDays, shipmentFeedRow.delayDays) &&
        Objects.equals(this.freeTimeEnd, shipmentFeedRow.freeTimeEnd) &&
        Objects.equals(this.demurrageState, shipmentFeedRow.demurrageState) &&
        Objects.equals(this.demurrageFreeDays, shipmentFeedRow.demurrageFreeDays) &&
        Objects.equals(this.demurrageOverdueDays, shipmentFeedRow.demurrageOverdueDays) &&
        Objects.equals(this.detentionLastFreeDay, shipmentFeedRow.detentionLastFreeDay) &&
        Objects.equals(this.detentionOverdueDays, shipmentFeedRow.detentionOverdueDays) &&
        Objects.equals(this.pallets, shipmentFeedRow.pallets) &&
        Objects.equals(this.boxes, shipmentFeedRow.boxes) &&
        Objects.equals(this.netWeightKg, shipmentFeedRow.netWeightKg) &&
        Objects.equals(this.grossWeightKg, shipmentFeedRow.grossWeightKg) &&
        Objects.equals(this.co2Tonnes, shipmentFeedRow.co2Tonnes) &&
        Objects.equals(this.invoiceValue, shipmentFeedRow.invoiceValue) &&
        Objects.equals(this.invoiceCurrency, shipmentFeedRow.invoiceCurrency) &&
        Objects.equals(this.createdAt, shipmentFeedRow.createdAt) &&
        Objects.equals(this.approvedAt, shipmentFeedRow.approvedAt) &&
        Objects.equals(this.validatedAt, shipmentFeedRow.validatedAt) &&
        Objects.equals(this.archivedAt, shipmentFeedRow.archivedAt) &&
        Objects.equals(this.updatedAt, shipmentFeedRow.updatedAt) &&
        Objects.equals(this.netWeightLb, shipmentFeedRow.netWeightLb) &&
        Objects.equals(this.grossWeightLb, shipmentFeedRow.grossWeightLb) &&
        Objects.equals(this.originCode, shipmentFeedRow.originCode) &&
        Objects.equals(this.destinationCode, shipmentFeedRow.destinationCode) &&
        Objects.equals(this.freeDaysLeft, shipmentFeedRow.freeDaysLeft) &&
        Objects.equals(this.ddCostEstimate, shipmentFeedRow.ddCostEstimate) &&
        Objects.equals(this.ddCostCurrency, shipmentFeedRow.ddCostCurrency) &&
        Objects.equals(this.ddCostPerDay, shipmentFeedRow.ddCostPerDay) &&
        Objects.equals(this.ddCostAtLeast, shipmentFeedRow.ddCostAtLeast) &&
        Objects.equals(this.ddCostFinal, shipmentFeedRow.ddCostFinal)&&
        Objects.equals(this.additionalProperties, shipmentFeedRow.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, reference, erpReference, displayName, transportType, loadType, status, archived, transportReference, houseBl, containerCount, produce, organic, carrier, carrierScac, supplier, customer, forwarder, consignor, consignee, originLocation, originCountry, destinationLocation, destinationCountry, pol, polLocode, pod, podLocode, etd, atd, eta, originalEta, availabilityDate, ata, transitDays, delayDays, freeTimeEnd, demurrageState, demurrageFreeDays, demurrageOverdueDays, detentionLastFreeDay, detentionOverdueDays, pallets, boxes, netWeightKg, grossWeightKg, co2Tonnes, invoiceValue, invoiceCurrency, createdAt, approvedAt, validatedAt, archivedAt, updatedAt, netWeightLb, grossWeightLb, originCode, destinationCode, freeDaysLeft, ddCostEstimate, ddCostCurrency, ddCostPerDay, ddCostAtLeast, ddCostFinal, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ShipmentFeedRow {\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    reference: ").append(toIndentedString(reference)).append("\n");
    sb.append("    erpReference: ").append(toIndentedString(erpReference)).append("\n");
    sb.append("    displayName: ").append(toIndentedString(displayName)).append("\n");
    sb.append("    transportType: ").append(toIndentedString(transportType)).append("\n");
    sb.append("    loadType: ").append(toIndentedString(loadType)).append("\n");
    sb.append("    status: ").append(toIndentedString(status)).append("\n");
    sb.append("    archived: ").append(toIndentedString(archived)).append("\n");
    sb.append("    transportReference: ").append(toIndentedString(transportReference)).append("\n");
    sb.append("    houseBl: ").append(toIndentedString(houseBl)).append("\n");
    sb.append("    containerCount: ").append(toIndentedString(containerCount)).append("\n");
    sb.append("    produce: ").append(toIndentedString(produce)).append("\n");
    sb.append("    organic: ").append(toIndentedString(organic)).append("\n");
    sb.append("    carrier: ").append(toIndentedString(carrier)).append("\n");
    sb.append("    carrierScac: ").append(toIndentedString(carrierScac)).append("\n");
    sb.append("    supplier: ").append(toIndentedString(supplier)).append("\n");
    sb.append("    customer: ").append(toIndentedString(customer)).append("\n");
    sb.append("    forwarder: ").append(toIndentedString(forwarder)).append("\n");
    sb.append("    consignor: ").append(toIndentedString(consignor)).append("\n");
    sb.append("    consignee: ").append(toIndentedString(consignee)).append("\n");
    sb.append("    originLocation: ").append(toIndentedString(originLocation)).append("\n");
    sb.append("    originCountry: ").append(toIndentedString(originCountry)).append("\n");
    sb.append("    destinationLocation: ").append(toIndentedString(destinationLocation)).append("\n");
    sb.append("    destinationCountry: ").append(toIndentedString(destinationCountry)).append("\n");
    sb.append("    pol: ").append(toIndentedString(pol)).append("\n");
    sb.append("    polLocode: ").append(toIndentedString(polLocode)).append("\n");
    sb.append("    pod: ").append(toIndentedString(pod)).append("\n");
    sb.append("    podLocode: ").append(toIndentedString(podLocode)).append("\n");
    sb.append("    etd: ").append(toIndentedString(etd)).append("\n");
    sb.append("    atd: ").append(toIndentedString(atd)).append("\n");
    sb.append("    eta: ").append(toIndentedString(eta)).append("\n");
    sb.append("    originalEta: ").append(toIndentedString(originalEta)).append("\n");
    sb.append("    availabilityDate: ").append(toIndentedString(availabilityDate)).append("\n");
    sb.append("    ata: ").append(toIndentedString(ata)).append("\n");
    sb.append("    transitDays: ").append(toIndentedString(transitDays)).append("\n");
    sb.append("    delayDays: ").append(toIndentedString(delayDays)).append("\n");
    sb.append("    freeTimeEnd: ").append(toIndentedString(freeTimeEnd)).append("\n");
    sb.append("    demurrageState: ").append(toIndentedString(demurrageState)).append("\n");
    sb.append("    demurrageFreeDays: ").append(toIndentedString(demurrageFreeDays)).append("\n");
    sb.append("    demurrageOverdueDays: ").append(toIndentedString(demurrageOverdueDays)).append("\n");
    sb.append("    detentionLastFreeDay: ").append(toIndentedString(detentionLastFreeDay)).append("\n");
    sb.append("    detentionOverdueDays: ").append(toIndentedString(detentionOverdueDays)).append("\n");
    sb.append("    pallets: ").append(toIndentedString(pallets)).append("\n");
    sb.append("    boxes: ").append(toIndentedString(boxes)).append("\n");
    sb.append("    netWeightKg: ").append(toIndentedString(netWeightKg)).append("\n");
    sb.append("    grossWeightKg: ").append(toIndentedString(grossWeightKg)).append("\n");
    sb.append("    co2Tonnes: ").append(toIndentedString(co2Tonnes)).append("\n");
    sb.append("    invoiceValue: ").append(toIndentedString(invoiceValue)).append("\n");
    sb.append("    invoiceCurrency: ").append(toIndentedString(invoiceCurrency)).append("\n");
    sb.append("    createdAt: ").append(toIndentedString(createdAt)).append("\n");
    sb.append("    approvedAt: ").append(toIndentedString(approvedAt)).append("\n");
    sb.append("    validatedAt: ").append(toIndentedString(validatedAt)).append("\n");
    sb.append("    archivedAt: ").append(toIndentedString(archivedAt)).append("\n");
    sb.append("    updatedAt: ").append(toIndentedString(updatedAt)).append("\n");
    sb.append("    netWeightLb: ").append(toIndentedString(netWeightLb)).append("\n");
    sb.append("    grossWeightLb: ").append(toIndentedString(grossWeightLb)).append("\n");
    sb.append("    originCode: ").append(toIndentedString(originCode)).append("\n");
    sb.append("    destinationCode: ").append(toIndentedString(destinationCode)).append("\n");
    sb.append("    freeDaysLeft: ").append(toIndentedString(freeDaysLeft)).append("\n");
    sb.append("    ddCostEstimate: ").append(toIndentedString(ddCostEstimate)).append("\n");
    sb.append("    ddCostCurrency: ").append(toIndentedString(ddCostCurrency)).append("\n");
    sb.append("    ddCostPerDay: ").append(toIndentedString(ddCostPerDay)).append("\n");
    sb.append("    ddCostAtLeast: ").append(toIndentedString(ddCostAtLeast)).append("\n");
    sb.append("    ddCostFinal: ").append(toIndentedString(ddCostFinal)).append("\n");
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

    // add `id` to the URL query string
    if (getId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sid%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getId()))));
    }

    // add `reference` to the URL query string
    if (getReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReference()))));
    }

    // add `erp_reference` to the URL query string
    if (getErpReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpReference()))));
    }

    // add `display_name` to the URL query string
    if (getDisplayName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdisplay_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDisplayName()))));
    }

    // add `transport_type` to the URL query string
    if (getTransportType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stransport_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTransportType()))));
    }

    // add `load_type` to the URL query string
    if (getLoadType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sload_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLoadType()))));
    }

    // add `status` to the URL query string
    if (getStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstatus%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStatus()))));
    }

    // add `archived` to the URL query string
    if (getArchived() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarchived%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArchived()))));
    }

    // add `transport_reference` to the URL query string
    if (getTransportReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stransport_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTransportReference()))));
    }

    // add `house_bl` to the URL query string
    if (getHouseBl() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%shouse_bl%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getHouseBl()))));
    }

    // add `container_count` to the URL query string
    if (getContainerCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontainer_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContainerCount()))));
    }

    // add `produce` to the URL query string
    if (getProduce() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sproduce%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getProduce()))));
    }

    // add `organic` to the URL query string
    if (getOrganic() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorganic%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOrganic()))));
    }

    // add `carrier` to the URL query string
    if (getCarrier() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scarrier%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCarrier()))));
    }

    // add `carrier_scac` to the URL query string
    if (getCarrierScac() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scarrier_scac%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCarrierScac()))));
    }

    // add `supplier` to the URL query string
    if (getSupplier() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupplier()))));
    }

    // add `customer` to the URL query string
    if (getCustomer() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scustomer%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCustomer()))));
    }

    // add `forwarder` to the URL query string
    if (getForwarder() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sforwarder%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getForwarder()))));
    }

    // add `consignor` to the URL query string
    if (getConsignor() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sconsignor%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getConsignor()))));
    }

    // add `consignee` to the URL query string
    if (getConsignee() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sconsignee%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getConsignee()))));
    }

    // add `origin_location` to the URL query string
    if (getOriginLocation() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_location%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginLocation()))));
    }

    // add `origin_country` to the URL query string
    if (getOriginCountry() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_country%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginCountry()))));
    }

    // add `destination_location` to the URL query string
    if (getDestinationLocation() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdestination_location%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDestinationLocation()))));
    }

    // add `destination_country` to the URL query string
    if (getDestinationCountry() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdestination_country%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDestinationCountry()))));
    }

    // add `pol` to the URL query string
    if (getPol() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spol%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPol()))));
    }

    // add `pol_locode` to the URL query string
    if (getPolLocode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spol_locode%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPolLocode()))));
    }

    // add `pod` to the URL query string
    if (getPod() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spod%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPod()))));
    }

    // add `pod_locode` to the URL query string
    if (getPodLocode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spod_locode%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPodLocode()))));
    }

    // add `etd` to the URL query string
    if (getEtd() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%setd%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEtd()))));
    }

    // add `atd` to the URL query string
    if (getAtd() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%satd%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAtd()))));
    }

    // add `eta` to the URL query string
    if (getEta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%seta%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEta()))));
    }

    // add `original_eta` to the URL query string
    if (getOriginalEta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soriginal_eta%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginalEta()))));
    }

    // add `availability_date` to the URL query string
    if (getAvailabilityDate() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%savailability_date%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAvailabilityDate()))));
    }

    // add `ata` to the URL query string
    if (getAta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sata%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAta()))));
    }

    // add `transit_days` to the URL query string
    if (getTransitDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stransit_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTransitDays()))));
    }

    // add `delay_days` to the URL query string
    if (getDelayDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdelay_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDelayDays()))));
    }

    // add `free_time_end` to the URL query string
    if (getFreeTimeEnd() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_time_end%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreeTimeEnd()))));
    }

    // add `demurrage_state` to the URL query string
    if (getDemurrageState() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdemurrage_state%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDemurrageState()))));
    }

    // add `demurrage_free_days` to the URL query string
    if (getDemurrageFreeDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdemurrage_free_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDemurrageFreeDays()))));
    }

    // add `demurrage_overdue_days` to the URL query string
    if (getDemurrageOverdueDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdemurrage_overdue_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDemurrageOverdueDays()))));
    }

    // add `detention_last_free_day` to the URL query string
    if (getDetentionLastFreeDay() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdetention_last_free_day%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDetentionLastFreeDay()))));
    }

    // add `detention_overdue_days` to the URL query string
    if (getDetentionOverdueDays() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdetention_overdue_days%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDetentionOverdueDays()))));
    }

    // add `pallets` to the URL query string
    if (getPallets() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spallets%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPallets()))));
    }

    // add `boxes` to the URL query string
    if (getBoxes() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sboxes%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBoxes()))));
    }

    // add `net_weight_kg` to the URL query string
    if (getNetWeightKg() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snet_weight_kg%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNetWeightKg()))));
    }

    // add `gross_weight_kg` to the URL query string
    if (getGrossWeightKg() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgross_weight_kg%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGrossWeightKg()))));
    }

    // add `co2_tonnes` to the URL query string
    if (getCo2Tonnes() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sco2_tonnes%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCo2Tonnes()))));
    }

    // add `invoice_value` to the URL query string
    if (getInvoiceValue() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sinvoice_value%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getInvoiceValue()))));
    }

    // add `invoice_currency` to the URL query string
    if (getInvoiceCurrency() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sinvoice_currency%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getInvoiceCurrency()))));
    }

    // add `created_at` to the URL query string
    if (getCreatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%screated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCreatedAt()))));
    }

    // add `approved_at` to the URL query string
    if (getApprovedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sapproved_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getApprovedAt()))));
    }

    // add `validated_at` to the URL query string
    if (getValidatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svalidated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getValidatedAt()))));
    }

    // add `archived_at` to the URL query string
    if (getArchivedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarchived_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArchivedAt()))));
    }

    // add `updated_at` to the URL query string
    if (getUpdatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%supdated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUpdatedAt()))));
    }

    // add `net_weight_lb` to the URL query string
    if (getNetWeightLb() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snet_weight_lb%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNetWeightLb()))));
    }

    // add `gross_weight_lb` to the URL query string
    if (getGrossWeightLb() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgross_weight_lb%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGrossWeightLb()))));
    }

    // add `origin_code` to the URL query string
    if (getOriginCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginCode()))));
    }

    // add `destination_code` to the URL query string
    if (getDestinationCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdestination_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDestinationCode()))));
    }

    // add `free_days_left` to the URL query string
    if (getFreeDaysLeft() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfree_days_left%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFreeDaysLeft()))));
    }

    // add `dd_cost_estimate` to the URL query string
    if (getDdCostEstimate() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdd_cost_estimate%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDdCostEstimate()))));
    }

    // add `dd_cost_currency` to the URL query string
    if (getDdCostCurrency() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdd_cost_currency%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDdCostCurrency()))));
    }

    // add `dd_cost_per_day` to the URL query string
    if (getDdCostPerDay() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdd_cost_per_day%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDdCostPerDay()))));
    }

    // add `dd_cost_at_least` to the URL query string
    if (getDdCostAtLeast() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdd_cost_at_least%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDdCostAtLeast()))));
    }

    // add `dd_cost_final` to the URL query string
    if (getDdCostFinal() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdd_cost_final%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDdCostFinal()))));
    }

    return joiner.toString();
  }
}

