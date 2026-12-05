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
import com.trackberry.client.model.ExpectedShipmentDocumentsInner;
import com.trackberry.client.model.ExpectedShipmentSuggestionsInner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * A container a supplier has agreed to send, planned before any shipping document exists, with the documents received for it and, once matched, the tracked shipment it became.
 */
@JsonPropertyOrder({
  ExpectedShipment.JSON_PROPERTY_OBJECT,
  ExpectedShipment.JSON_PROPERTY_ID,
  ExpectedShipment.JSON_PROPERTY_STATUS,
  ExpectedShipment.JSON_PROPERTY_SUPPLIER,
  ExpectedShipment.JSON_PROPERTY_ORDER_NUMBER,
  ExpectedShipment.JSON_PROPERTY_PRODUCE_NAME,
  ExpectedShipment.JSON_PROPERTY_VARIETY,
  ExpectedShipment.JSON_PROPERTY_CALIBRE,
  ExpectedShipment.JSON_PROPERTY_BOXES,
  ExpectedShipment.JSON_PROPERTY_PALLETS,
  ExpectedShipment.JSON_PROPERTY_EXPECTED_WEEK_START,
  ExpectedShipment.JSON_PROPERTY_EXPECTED_WEEK_END,
  ExpectedShipment.JSON_PROPERTY_OVERDUE,
  ExpectedShipment.JSON_PROPERTY_ORIGIN_LOCATION,
  ExpectedShipment.JSON_PROPERTY_DESTINATION_LOCATION,
  ExpectedShipment.JSON_PROPERTY_UNIT_PRICE,
  ExpectedShipment.JSON_PROPERTY_PRICE_BASIS,
  ExpectedShipment.JSON_PROPERTY_CURRENCY,
  ExpectedShipment.JSON_PROPERTY_NOTES,
  ExpectedShipment.JSON_PROPERTY_SHIPMENT_ID,
  ExpectedShipment.JSON_PROPERTY_MATCHED_AT,
  ExpectedShipment.JSON_PROPERTY_MATCH_SOURCE,
  ExpectedShipment.JSON_PROPERTY_CANCELLED_AT,
  ExpectedShipment.JSON_PROPERTY_SUGGESTIONS,
  ExpectedShipment.JSON_PROPERTY_DOCUMENTS,
  ExpectedShipment.JSON_PROPERTY_CREATED_AT,
  ExpectedShipment.JSON_PROPERTY_UPDATED_AT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ExpectedShipment {
  /**
   * Always &#x60;expected_shipment&#x60;.
   */
  public enum ObjectEnum {
    EXPECTED_SHIPMENT(String.valueOf("expected_shipment")),
    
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
   * &#x60;planned&#x60; while the container is still to come, &#x60;matched&#x60; once it was matched to a tracked shipment, &#x60;cancelled&#x60; when it will not come.
   */
  public enum StatusEnum {
    PLANNED(String.valueOf("planned")),
    
    MATCHED(String.valueOf("matched")),
    
    CANCELLED(String.valueOf("cancelled")),
    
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

  public static final String JSON_PROPERTY_SUPPLIER = "supplier";
  @jakarta.annotation.Nullable
  private CompanyReference supplier;

  public static final String JSON_PROPERTY_ORDER_NUMBER = "order_number";
  @jakarta.annotation.Nullable
  private String orderNumber;

  public static final String JSON_PROPERTY_PRODUCE_NAME = "produce_name";
  @jakarta.annotation.Nullable
  private String produceName;

  public static final String JSON_PROPERTY_VARIETY = "variety";
  @jakarta.annotation.Nullable
  private String variety;

  public static final String JSON_PROPERTY_CALIBRE = "calibre";
  @jakarta.annotation.Nullable
  private String calibre;

  public static final String JSON_PROPERTY_BOXES = "boxes";
  @jakarta.annotation.Nullable
  private Integer boxes;

  public static final String JSON_PROPERTY_PALLETS = "pallets";
  @jakarta.annotation.Nullable
  private Integer pallets;

  public static final String JSON_PROPERTY_EXPECTED_WEEK_START = "expected_week_start";
  @jakarta.annotation.Nonnull
  private LocalDate expectedWeekStart;

  public static final String JSON_PROPERTY_EXPECTED_WEEK_END = "expected_week_end";
  @jakarta.annotation.Nonnull
  private LocalDate expectedWeekEnd;

  public static final String JSON_PROPERTY_OVERDUE = "overdue";
  @jakarta.annotation.Nonnull
  private Boolean overdue;

  public static final String JSON_PROPERTY_ORIGIN_LOCATION = "origin_location";
  @jakarta.annotation.Nullable
  private String originLocation;

  public static final String JSON_PROPERTY_DESTINATION_LOCATION = "destination_location";
  @jakarta.annotation.Nullable
  private String destinationLocation;

  public static final String JSON_PROPERTY_UNIT_PRICE = "unit_price";
  @jakarta.annotation.Nullable
  private BigDecimal unitPrice;

  /**
   * What &#x60;unit_price&#x60; is the price of: one &#x60;box&#x60;, the &#x60;total&#x60; of the order, or the whole &#x60;container&#x60;.
   */
  public enum PriceBasisEnum {
    BOX(String.valueOf("box")),
    
    TOTAL(String.valueOf("total")),
    
    CONTAINER(String.valueOf("container")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    PriceBasisEnum(String value) {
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
    public static PriceBasisEnum fromValue(String value) {
      for (PriceBasisEnum b : PriceBasisEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_PRICE_BASIS = "price_basis";
  @jakarta.annotation.Nonnull
  private PriceBasisEnum priceBasis;

  public static final String JSON_PROPERTY_CURRENCY = "currency";
  @jakarta.annotation.Nullable
  private String currency;

  public static final String JSON_PROPERTY_NOTES = "notes";
  @jakarta.annotation.Nullable
  private String notes;

  public static final String JSON_PROPERTY_SHIPMENT_ID = "shipment_id";
  @jakarta.annotation.Nullable
  private String shipmentId;

  public static final String JSON_PROPERTY_MATCHED_AT = "matched_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime matchedAt;

  /**
   * How the match was made: by &#x60;manual&#x60; choice, from a shipping &#x60;document&#x60; or from an &#x60;email&#x60;. Null when not matched.
   */
  public enum MatchSourceEnum {
    MANUAL(String.valueOf("manual")),
    
    DOCUMENT(String.valueOf("document")),
    
    EMAIL(String.valueOf("email")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    MatchSourceEnum(String value) {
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
    public static MatchSourceEnum fromValue(String value) {
      for (MatchSourceEnum b : MatchSourceEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_MATCH_SOURCE = "match_source";
  @jakarta.annotation.Nullable
  private MatchSourceEnum matchSource;

  public static final String JSON_PROPERTY_CANCELLED_AT = "cancelled_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime cancelledAt;

  public static final String JSON_PROPERTY_SUGGESTIONS = "suggestions";
  @jakarta.annotation.Nonnull
  private List<ExpectedShipmentSuggestionsInner> suggestions = new ArrayList<>();

  public static final String JSON_PROPERTY_DOCUMENTS = "documents";
  @jakarta.annotation.Nonnull
  private List<ExpectedShipmentDocumentsInner> documents = new ArrayList<>();

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_UPDATED_AT = "updated_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime updatedAt;

  public ExpectedShipment() { 
  }

  public ExpectedShipment _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;expected_shipment&#x60;.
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


  public ExpectedShipment id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The expected container id.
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


  public ExpectedShipment status(@jakarta.annotation.Nonnull StatusEnum status) {
    this.status = status;
    return this;
  }

  /**
   * &#x60;planned&#x60; while the container is still to come, &#x60;matched&#x60; once it was matched to a tracked shipment, &#x60;cancelled&#x60; when it will not come.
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


  public ExpectedShipment supplier(@jakarta.annotation.Nullable CompanyReference supplier) {
    this.supplier = supplier;
    return this;
  }

  /**
   * The supplier, with its id for &#x60;get_company&#x60;. Null when none was set.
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


  public ExpectedShipment orderNumber(@jakarta.annotation.Nullable String orderNumber) {
    this.orderNumber = orderNumber;
    return this;
  }

  /**
   * The organization&#39;s purchase order number for the container. Null when none was set.
   * @return orderNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ORDER_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getOrderNumber() {
    return orderNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_ORDER_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOrderNumber(@jakarta.annotation.Nullable String orderNumber) {
    this.orderNumber = orderNumber;
  }


  public ExpectedShipment produceName(@jakarta.annotation.Nullable String produceName) {
    this.produceName = produceName;
    return this;
  }

  /**
   * The produce expected, such as &#x60;Hass avocado&#x60;.
   * @return produceName
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PRODUCE_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getProduceName() {
    return produceName;
  }


  @JsonProperty(value = JSON_PROPERTY_PRODUCE_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setProduceName(@jakarta.annotation.Nullable String produceName) {
    this.produceName = produceName;
  }


  public ExpectedShipment variety(@jakarta.annotation.Nullable String variety) {
    this.variety = variety;
    return this;
  }

  /**
   * The produce&#39;s variety. Null when none was set.
   * @return variety
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VARIETY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getVariety() {
    return variety;
  }


  @JsonProperty(value = JSON_PROPERTY_VARIETY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setVariety(@jakarta.annotation.Nullable String variety) {
    this.variety = variety;
  }


  public ExpectedShipment calibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = calibre;
    return this;
  }

  /**
   * The produce&#39;s size grade. Null when none was set.
   * @return calibre
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CALIBRE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getCalibre() {
    return calibre;
  }


  @JsonProperty(value = JSON_PROPERTY_CALIBRE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCalibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = calibre;
  }


  public ExpectedShipment boxes(@jakarta.annotation.Nullable Integer boxes) {
    this.boxes = boxes;
    return this;
  }

  /**
   * How many boxes are expected. Null when unknown.
   * @return boxes
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BOXES, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getBoxes() {
    return boxes;
  }


  @JsonProperty(value = JSON_PROPERTY_BOXES, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setBoxes(@jakarta.annotation.Nullable Integer boxes) {
    this.boxes = boxes;
  }


  public ExpectedShipment pallets(@jakarta.annotation.Nullable Integer pallets) {
    this.pallets = pallets;
    return this;
  }

  /**
   * How many pallets are expected. Null when unknown.
   * @return pallets
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PALLETS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getPallets() {
    return pallets;
  }


  @JsonProperty(value = JSON_PROPERTY_PALLETS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPallets(@jakarta.annotation.Nullable Integer pallets) {
    this.pallets = pallets;
  }


  public ExpectedShipment expectedWeekStart(@jakarta.annotation.Nonnull LocalDate expectedWeekStart) {
    this.expectedWeekStart = expectedWeekStart;
    return this;
  }

  /**
   * The Monday of the week the container is expected to leave the origin.
   * @return expectedWeekStart
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_EXPECTED_WEEK_START, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getExpectedWeekStart() {
    return expectedWeekStart;
  }


  @JsonProperty(value = JSON_PROPERTY_EXPECTED_WEEK_START, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setExpectedWeekStart(@jakarta.annotation.Nonnull LocalDate expectedWeekStart) {
    this.expectedWeekStart = expectedWeekStart;
  }


  public ExpectedShipment expectedWeekEnd(@jakarta.annotation.Nonnull LocalDate expectedWeekEnd) {
    this.expectedWeekEnd = expectedWeekEnd;
    return this;
  }

  /**
   * The Sunday of that week.
   * @return expectedWeekEnd
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_EXPECTED_WEEK_END, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getExpectedWeekEnd() {
    return expectedWeekEnd;
  }


  @JsonProperty(value = JSON_PROPERTY_EXPECTED_WEEK_END, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setExpectedWeekEnd(@jakarta.annotation.Nonnull LocalDate expectedWeekEnd) {
    this.expectedWeekEnd = expectedWeekEnd;
  }


  public ExpectedShipment overdue(@jakarta.annotation.Nonnull Boolean overdue) {
    this.overdue = overdue;
    return this;
  }

  /**
   * True when the container is still planned and its expected week has passed.
   * @return overdue
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_OVERDUE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getOverdue() {
    return overdue;
  }


  @JsonProperty(value = JSON_PROPERTY_OVERDUE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOverdue(@jakarta.annotation.Nonnull Boolean overdue) {
    this.overdue = overdue;
  }


  public ExpectedShipment originLocation(@jakarta.annotation.Nullable String originLocation) {
    this.originLocation = originLocation;
    return this;
  }

  /**
   * Where the container is expected to leave from. Null when none was set.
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


  public ExpectedShipment destinationLocation(@jakarta.annotation.Nullable String destinationLocation) {
    this.destinationLocation = destinationLocation;
    return this;
  }

  /**
   * Where the container is expected to arrive. Null when none was set.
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


  public ExpectedShipment unitPrice(@jakarta.annotation.Nullable BigDecimal unitPrice) {
    this.unitPrice = unitPrice;
    return this;
  }

  /**
   * The agreed price, in the unit &#x60;price_basis&#x60; names. Null when there is none.
   * @return unitPrice
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_UNIT_PRICE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getUnitPrice() {
    return unitPrice;
  }


  @JsonProperty(value = JSON_PROPERTY_UNIT_PRICE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUnitPrice(@jakarta.annotation.Nullable BigDecimal unitPrice) {
    this.unitPrice = unitPrice;
  }


  public ExpectedShipment priceBasis(@jakarta.annotation.Nonnull PriceBasisEnum priceBasis) {
    this.priceBasis = priceBasis;
    return this;
  }

  /**
   * What &#x60;unit_price&#x60; is the price of: one &#x60;box&#x60;, the &#x60;total&#x60; of the order, or the whole &#x60;container&#x60;.
   * @return priceBasis
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PRICE_BASIS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public PriceBasisEnum getPriceBasis() {
    return priceBasis;
  }


  @JsonProperty(value = JSON_PROPERTY_PRICE_BASIS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPriceBasis(@jakarta.annotation.Nonnull PriceBasisEnum priceBasis) {
    this.priceBasis = priceBasis;
  }


  public ExpectedShipment currency(@jakarta.annotation.Nullable String currency) {
    this.currency = currency;
    return this;
  }

  /**
   * The three-letter currency code of the price. Null when there is no price.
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


  public ExpectedShipment notes(@jakarta.annotation.Nullable String notes) {
    this.notes = notes;
    return this;
  }

  /**
   * Free-text notes kept on the expected container. Null when there are none.
   * @return notes
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_NOTES, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getNotes() {
    return notes;
  }


  @JsonProperty(value = JSON_PROPERTY_NOTES, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNotes(@jakarta.annotation.Nullable String notes) {
    this.notes = notes;
  }


  public ExpectedShipment shipmentId(@jakarta.annotation.Nullable String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The tracked shipment this container was matched to. Null while it is not matched, or when the matched shipment is not available through the API.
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


  public ExpectedShipment matchedAt(@jakarta.annotation.Nullable OffsetDateTime matchedAt) {
    this.matchedAt = matchedAt;
    return this;
  }

  /**
   * When the container was matched to a shipment. Null when not matched.
   * @return matchedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_MATCHED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getMatchedAt() {
    return matchedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_MATCHED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMatchedAt(@jakarta.annotation.Nullable OffsetDateTime matchedAt) {
    this.matchedAt = matchedAt;
  }


  public ExpectedShipment matchSource(@jakarta.annotation.Nullable MatchSourceEnum matchSource) {
    this.matchSource = matchSource;
    return this;
  }

  /**
   * How the match was made: by &#x60;manual&#x60; choice, from a shipping &#x60;document&#x60; or from an &#x60;email&#x60;. Null when not matched.
   * @return matchSource
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_MATCH_SOURCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public MatchSourceEnum getMatchSource() {
    return matchSource;
  }


  @JsonProperty(value = JSON_PROPERTY_MATCH_SOURCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMatchSource(@jakarta.annotation.Nullable MatchSourceEnum matchSource) {
    this.matchSource = matchSource;
  }


  public ExpectedShipment cancelledAt(@jakarta.annotation.Nullable OffsetDateTime cancelledAt) {
    this.cancelledAt = cancelledAt;
    return this;
  }

  /**
   * When the expected container was cancelled. Null when it was not.
   * @return cancelledAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CANCELLED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getCancelledAt() {
    return cancelledAt;
  }


  @JsonProperty(value = JSON_PROPERTY_CANCELLED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCancelledAt(@jakarta.annotation.Nullable OffsetDateTime cancelledAt) {
    this.cancelledAt = cancelledAt;
  }


  public ExpectedShipment suggestions(@jakarta.annotation.Nonnull List<ExpectedShipmentSuggestionsInner> suggestions) {
    this.suggestions = suggestions;
    return this;
  }

  public ExpectedShipment addSuggestionsItem(ExpectedShipmentSuggestionsInner suggestionsItem) {
    if (this.suggestions == null) {
      this.suggestions = new ArrayList<>();
    }
    this.suggestions.add(suggestionsItem);
    return this;
  }

  /**
   * The tracked shipments Trackberry thinks might be this container and a person has not yet confirmed or set aside, best first. Only a planned container has any. &#x60;accept_expected_shipment_suggestion&#x60; matches the container to one; &#x60;reject_expected_shipment_suggestion&#x60; sets it aside for good.
   * @return suggestions
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SUGGESTIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ExpectedShipmentSuggestionsInner> getSuggestions() {
    return suggestions;
  }


  @JsonProperty(value = JSON_PROPERTY_SUGGESTIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSuggestions(@jakarta.annotation.Nonnull List<ExpectedShipmentSuggestionsInner> suggestions) {
    this.suggestions = suggestions;
  }


  public ExpectedShipment documents(@jakarta.annotation.Nonnull List<ExpectedShipmentDocumentsInner> documents) {
    this.documents = documents;
    return this;
  }

  public ExpectedShipment addDocumentsItem(ExpectedShipmentDocumentsInner documentsItem) {
    if (this.documents == null) {
      this.documents = new ArrayList<>();
    }
    this.documents.add(documentsItem);
    return this;
  }

  /**
   * The proformas and other documents received for this container, oldest first.
   * @return documents
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DOCUMENTS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ExpectedShipmentDocumentsInner> getDocuments() {
    return documents;
  }


  @JsonProperty(value = JSON_PROPERTY_DOCUMENTS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDocuments(@jakarta.annotation.Nonnull List<ExpectedShipmentDocumentsInner> documents) {
    this.documents = documents;
  }


  public ExpectedShipment createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When the expected container was added.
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


  public ExpectedShipment updatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
    return this;
  }

  /**
   * When the expected container last changed.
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
  public ExpectedShipment putAdditionalProperty(String key, Object value) {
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
   * Return true if this ExpectedShipment object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ExpectedShipment expectedShipment = (ExpectedShipment) o;
    return Objects.equals(this._object, expectedShipment._object) &&
        Objects.equals(this.id, expectedShipment.id) &&
        Objects.equals(this.status, expectedShipment.status) &&
        Objects.equals(this.supplier, expectedShipment.supplier) &&
        Objects.equals(this.orderNumber, expectedShipment.orderNumber) &&
        Objects.equals(this.produceName, expectedShipment.produceName) &&
        Objects.equals(this.variety, expectedShipment.variety) &&
        Objects.equals(this.calibre, expectedShipment.calibre) &&
        Objects.equals(this.boxes, expectedShipment.boxes) &&
        Objects.equals(this.pallets, expectedShipment.pallets) &&
        Objects.equals(this.expectedWeekStart, expectedShipment.expectedWeekStart) &&
        Objects.equals(this.expectedWeekEnd, expectedShipment.expectedWeekEnd) &&
        Objects.equals(this.overdue, expectedShipment.overdue) &&
        Objects.equals(this.originLocation, expectedShipment.originLocation) &&
        Objects.equals(this.destinationLocation, expectedShipment.destinationLocation) &&
        Objects.equals(this.unitPrice, expectedShipment.unitPrice) &&
        Objects.equals(this.priceBasis, expectedShipment.priceBasis) &&
        Objects.equals(this.currency, expectedShipment.currency) &&
        Objects.equals(this.notes, expectedShipment.notes) &&
        Objects.equals(this.shipmentId, expectedShipment.shipmentId) &&
        Objects.equals(this.matchedAt, expectedShipment.matchedAt) &&
        Objects.equals(this.matchSource, expectedShipment.matchSource) &&
        Objects.equals(this.cancelledAt, expectedShipment.cancelledAt) &&
        Objects.equals(this.suggestions, expectedShipment.suggestions) &&
        Objects.equals(this.documents, expectedShipment.documents) &&
        Objects.equals(this.createdAt, expectedShipment.createdAt) &&
        Objects.equals(this.updatedAt, expectedShipment.updatedAt)&&
        Objects.equals(this.additionalProperties, expectedShipment.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, status, supplier, orderNumber, produceName, variety, calibre, boxes, pallets, expectedWeekStart, expectedWeekEnd, overdue, originLocation, destinationLocation, unitPrice, priceBasis, currency, notes, shipmentId, matchedAt, matchSource, cancelledAt, suggestions, documents, createdAt, updatedAt, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ExpectedShipment {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    status: ").append(toIndentedString(status)).append("\n");
    sb.append("    supplier: ").append(toIndentedString(supplier)).append("\n");
    sb.append("    orderNumber: ").append(toIndentedString(orderNumber)).append("\n");
    sb.append("    produceName: ").append(toIndentedString(produceName)).append("\n");
    sb.append("    variety: ").append(toIndentedString(variety)).append("\n");
    sb.append("    calibre: ").append(toIndentedString(calibre)).append("\n");
    sb.append("    boxes: ").append(toIndentedString(boxes)).append("\n");
    sb.append("    pallets: ").append(toIndentedString(pallets)).append("\n");
    sb.append("    expectedWeekStart: ").append(toIndentedString(expectedWeekStart)).append("\n");
    sb.append("    expectedWeekEnd: ").append(toIndentedString(expectedWeekEnd)).append("\n");
    sb.append("    overdue: ").append(toIndentedString(overdue)).append("\n");
    sb.append("    originLocation: ").append(toIndentedString(originLocation)).append("\n");
    sb.append("    destinationLocation: ").append(toIndentedString(destinationLocation)).append("\n");
    sb.append("    unitPrice: ").append(toIndentedString(unitPrice)).append("\n");
    sb.append("    priceBasis: ").append(toIndentedString(priceBasis)).append("\n");
    sb.append("    currency: ").append(toIndentedString(currency)).append("\n");
    sb.append("    notes: ").append(toIndentedString(notes)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    matchedAt: ").append(toIndentedString(matchedAt)).append("\n");
    sb.append("    matchSource: ").append(toIndentedString(matchSource)).append("\n");
    sb.append("    cancelledAt: ").append(toIndentedString(cancelledAt)).append("\n");
    sb.append("    suggestions: ").append(toIndentedString(suggestions)).append("\n");
    sb.append("    documents: ").append(toIndentedString(documents)).append("\n");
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

    // add `status` to the URL query string
    if (getStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstatus%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStatus()))));
    }

    // add `supplier` to the URL query string
    if (getSupplier() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupplier()))));
    }

    // add `order_number` to the URL query string
    if (getOrderNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorder_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOrderNumber()))));
    }

    // add `produce_name` to the URL query string
    if (getProduceName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sproduce_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getProduceName()))));
    }

    // add `variety` to the URL query string
    if (getVariety() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svariety%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getVariety()))));
    }

    // add `calibre` to the URL query string
    if (getCalibre() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scalibre%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCalibre()))));
    }

    // add `boxes` to the URL query string
    if (getBoxes() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sboxes%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBoxes()))));
    }

    // add `pallets` to the URL query string
    if (getPallets() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spallets%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPallets()))));
    }

    // add `expected_week_start` to the URL query string
    if (getExpectedWeekStart() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sexpected_week_start%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getExpectedWeekStart()))));
    }

    // add `expected_week_end` to the URL query string
    if (getExpectedWeekEnd() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sexpected_week_end%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getExpectedWeekEnd()))));
    }

    // add `overdue` to the URL query string
    if (getOverdue() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soverdue%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOverdue()))));
    }

    // add `origin_location` to the URL query string
    if (getOriginLocation() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_location%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginLocation()))));
    }

    // add `destination_location` to the URL query string
    if (getDestinationLocation() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdestination_location%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDestinationLocation()))));
    }

    // add `unit_price` to the URL query string
    if (getUnitPrice() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sunit_price%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUnitPrice()))));
    }

    // add `price_basis` to the URL query string
    if (getPriceBasis() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sprice_basis%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPriceBasis()))));
    }

    // add `currency` to the URL query string
    if (getCurrency() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scurrency%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCurrency()))));
    }

    // add `notes` to the URL query string
    if (getNotes() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snotes%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNotes()))));
    }

    // add `shipment_id` to the URL query string
    if (getShipmentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentId()))));
    }

    // add `matched_at` to the URL query string
    if (getMatchedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smatched_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMatchedAt()))));
    }

    // add `match_source` to the URL query string
    if (getMatchSource() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smatch_source%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMatchSource()))));
    }

    // add `cancelled_at` to the URL query string
    if (getCancelledAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scancelled_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCancelledAt()))));
    }

    // add `suggestions` to the URL query string
    if (getSuggestions() != null) {
      for (int i = 0; i < getSuggestions().size(); i++) {
        if (getSuggestions().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%ssuggestions%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getSuggestions().get(i)))));
        }
      }
    }

    // add `documents` to the URL query string
    if (getDocuments() != null) {
      for (int i = 0; i < getDocuments().size(); i++) {
        if (getDocuments().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sdocuments%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getDocuments().get(i)))));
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

