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
import com.trackberry.client.model.ErpConsignmentChangesSinceExportInner;
import com.trackberry.client.model.ErpConsignmentLinesInner;
import com.trackberry.client.model.ErpConsignmentSupplierInvoicesInner;
import com.trackberry.client.model.ErpConsignmentWarningsInner;
import com.trackberry.client.model.ErpImportError;
import com.trackberry.client.model.ErpReservation;
import com.trackberry.client.model.ShipmentSupplier;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * A shipment&#39;s pallet lines flattened for an ERP import, with the figures the ERP needs repeated on each line.
 */
@JsonPropertyOrder({
  ErpConsignment.JSON_PROPERTY_OBJECT,
  ErpConsignment.JSON_PROPERTY_SHIPMENT_ID,
  ErpConsignment.JSON_PROPERTY_ERP_REFERENCE,
  ErpConsignment.JSON_PROPERTY_REVIEW_STATUS,
  ErpConsignment.JSON_PROPERTY_EXPORTED_AT,
  ErpConsignment.JSON_PROPERTY_RESERVATION,
  ErpConsignment.JSON_PROPERTY_FIGURES_VERSION,
  ErpConsignment.JSON_PROPERTY_TRANSPORT_REFERENCE,
  ErpConsignment.JSON_PROPERTY_SUPPLIER,
  ErpConsignment.JSON_PROPERTY_DEAL_TYPE,
  ErpConsignment.JSON_PROPERTY_DEAL_TYPE_SOURCE,
  ErpConsignment.JSON_PROPERTY_SUPPLIER_INVOICES,
  ErpConsignment.JSON_PROPERTY_ORIGIN_COUNTRY,
  ErpConsignment.JSON_PROPERTY_ORIGIN_COUNTRY_NAME,
  ErpConsignment.JSON_PROPERTY_CHANGES_SINCE_EXPORT,
  ErpConsignment.JSON_PROPERTY_IMPORT_ERRORS,
  ErpConsignment.JSON_PROPERTY_WARNINGS,
  ErpConsignment.JSON_PROPERTY_GROUPING,
  ErpConsignment.JSON_PROPERTY_LINES
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ErpConsignment {
  /**
   * Always &#x60;erp_consignment&#x60;.
   */
  public enum ObjectEnum {
    ERP_CONSIGNMENT(String.valueOf("erp_consignment")),
    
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

  public static final String JSON_PROPERTY_SHIPMENT_ID = "shipment_id";
  @jakarta.annotation.Nonnull
  private String shipmentId;

  public static final String JSON_PROPERTY_ERP_REFERENCE = "erp_reference";
  @jakarta.annotation.Nullable
  private String erpReference;

  public static final String JSON_PROPERTY_REVIEW_STATUS = "review_status";
  @jakarta.annotation.Nonnull
  private String reviewStatus;

  public static final String JSON_PROPERTY_EXPORTED_AT = "exported_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime exportedAt;

  public static final String JSON_PROPERTY_RESERVATION = "reservation";
  @jakarta.annotation.Nullable
  private ErpReservation reservation;

  public static final String JSON_PROPERTY_FIGURES_VERSION = "figures_version";
  @jakarta.annotation.Nonnull
  private String figuresVersion;

  public static final String JSON_PROPERTY_TRANSPORT_REFERENCE = "transport_reference";
  @jakarta.annotation.Nullable
  private String transportReference;

  public static final String JSON_PROPERTY_SUPPLIER = "supplier";
  @jakarta.annotation.Nullable
  private ShipmentSupplier supplier;

  /**
   * The shipment&#39;s deal type, as &#x60;get_shipment&#x60; gives it: its own, else the supplier&#39;s default, else the organization&#39;s. Only a &#x60;fixed_price&#x60; shipment carries prices: on each line, and in &#x60;supplier_invoices&#x60;. For &#x60;commission&#x60;, or null, every price is null and &#x60;supplier_invoices&#x60; is empty. Part of &#x60;figures_version&#x60;; a change since an export that recorded it is listed in &#x60;changes_since_export&#x60; as &#x60;deal_type&#x60;.
   */
  public enum DealTypeEnum {
    FIXED_PRICE(String.valueOf("fixed_price")),
    
    COMMISSION(String.valueOf("commission")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    DealTypeEnum(String value) {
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
    public static DealTypeEnum fromValue(String value) {
      for (DealTypeEnum b : DealTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_DEAL_TYPE = "deal_type";
  @jakarta.annotation.Nullable
  private DealTypeEnum dealType;

  /**
   * Where &#x60;deal_type&#x60; comes from, as on the shipment. Null when &#x60;deal_type&#x60; is.
   */
  public enum DealTypeSourceEnum {
    SHIPMENT(String.valueOf("shipment")),
    
    AUTOMATION(String.valueOf("automation")),
    
    SUPPLIER(String.valueOf("supplier")),
    
    ORGANIZATION(String.valueOf("organization")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    DealTypeSourceEnum(String value) {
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
    public static DealTypeSourceEnum fromValue(String value) {
      for (DealTypeSourceEnum b : DealTypeSourceEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_DEAL_TYPE_SOURCE = "deal_type_source";
  @jakarta.annotation.Nullable
  private DealTypeSourceEnum dealTypeSource;

  public static final String JSON_PROPERTY_SUPPLIER_INVOICES = "supplier_invoices";
  @jakarta.annotation.Nonnull
  private List<ErpConsignmentSupplierInvoicesInner> supplierInvoices = new ArrayList<>();

  public static final String JSON_PROPERTY_ORIGIN_COUNTRY = "origin_country";
  @jakarta.annotation.Nullable
  private String originCountry;

  public static final String JSON_PROPERTY_ORIGIN_COUNTRY_NAME = "origin_country_name";
  @jakarta.annotation.Nullable
  private String originCountryName;

  public static final String JSON_PROPERTY_CHANGES_SINCE_EXPORT = "changes_since_export";
  @jakarta.annotation.Nonnull
  private List<ErpConsignmentChangesSinceExportInner> changesSinceExport = new ArrayList<>();

  public static final String JSON_PROPERTY_IMPORT_ERRORS = "import_errors";
  @jakarta.annotation.Nonnull
  private List<ErpImportError> importErrors = new ArrayList<>();

  public static final String JSON_PROPERTY_WARNINGS = "warnings";
  @jakarta.annotation.Nonnull
  private List<ErpConsignmentWarningsInner> warnings = new ArrayList<>();

  /**
   * How &#x60;lines&#x60; lists the pallet lines: &#x60;pallet_lines&#x60;, one row per packing line, or &#x60;grouped&#x60;, one row per group of identical pallet lines with a pallet count. The organization&#39;s setting decides, unless the request&#39;s &#x60;grouping&#x60; parameter names one.
   */
  public enum GroupingEnum {
    PALLET_LINES(String.valueOf("pallet_lines")),
    
    GROUPED(String.valueOf("grouped")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    GroupingEnum(String value) {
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
    public static GroupingEnum fromValue(String value) {
      for (GroupingEnum b : GroupingEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_GROUPING = "grouping";
  @jakarta.annotation.Nonnull
  private GroupingEnum grouping;

  public static final String JSON_PROPERTY_LINES = "lines";
  @jakarta.annotation.Nonnull
  private List<ErpConsignmentLinesInner> lines = new ArrayList<>();

  public ErpConsignment() { 
  }

  public ErpConsignment _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;erp_consignment&#x60;.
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


  public ErpConsignment shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The shipment.
   * @return shipmentId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getShipmentId() {
    return shipmentId;
  }


  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setShipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
  }


  public ErpConsignment erpReference(@jakarta.annotation.Nullable String erpReference) {
    this.erpReference = erpReference;
    return this;
  }

  /**
   * The ERP&#39;s own reference for the shipment. Null when none is set.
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


  public ErpConsignment reviewStatus(@jakarta.annotation.Nonnull String reviewStatus) {
    this.reviewStatus = reviewStatus;
    return this;
  }

  /**
   * Where the shipment stands for the ERP: &#x60;needs_review&#x60;, &#x60;ready&#x60;, &#x60;exported&#x60;, &#x60;changed_since_export&#x60; or &#x60;erp_failed&#x60;.
   * @return reviewStatus
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_REVIEW_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getReviewStatus() {
    return reviewStatus;
  }


  @JsonProperty(value = JSON_PROPERTY_REVIEW_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReviewStatus(@jakarta.annotation.Nonnull String reviewStatus) {
    this.reviewStatus = reviewStatus;
  }


  public ErpConsignment exportedAt(@jakarta.annotation.Nullable OffsetDateTime exportedAt) {
    this.exportedAt = exportedAt;
    return this;
  }

  /**
   * When the shipment was last recorded as exported. Null when it never was.
   * @return exportedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_EXPORTED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getExportedAt() {
    return exportedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_EXPORTED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setExportedAt(@jakarta.annotation.Nullable OffsetDateTime exportedAt) {
    this.exportedAt = exportedAt;
  }


  public ErpConsignment reservation(@jakarta.annotation.Nullable ErpReservation reservation) {
    this.reservation = reservation;
    return this;
  }

  /**
   * Who is entering the shipment in the ERP right now (&#x60;reserve_shipment_for_erp&#x60;). Null when nobody is. Not part of &#x60;figures_version&#x60;.
   * @return reservation
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_RESERVATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ErpReservation getReservation() {
    return reservation;
  }


  @JsonProperty(value = JSON_PROPERTY_RESERVATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReservation(@jakarta.annotation.Nullable ErpReservation reservation) {
    this.reservation = reservation;
  }


  public ErpConsignment figuresVersion(@jakarta.annotation.Nonnull String figuresVersion) {
    this.figuresVersion = figuresVersion;
    return this;
  }

  /**
   * The version of the figures this response gives. Send it back unchanged with &#x60;record_erp_export&#x60; once the ERP has imported them, so Trackberry records the figures the ERP read, even if they changed since. The same figures always give the same version; any change to a figure the ERP receives gives another. Opaque: compare it, never parse it.
   * @return figuresVersion
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_FIGURES_VERSION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getFiguresVersion() {
    return figuresVersion;
  }


  @JsonProperty(value = JSON_PROPERTY_FIGURES_VERSION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFiguresVersion(@jakarta.annotation.Nonnull String figuresVersion) {
    this.figuresVersion = figuresVersion;
  }


  public ErpConsignment transportReference(@jakarta.annotation.Nullable String transportReference) {
    this.transportReference = transportReference;
    return this;
  }

  /**
   * The container, bill of lading or air waybill number the shipment is tracked by.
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


  public ErpConsignment supplier(@jakarta.annotation.Nullable ShipmentSupplier supplier) {
    this.supplier = supplier;
    return this;
  }

  /**
   * The shipment&#39;s supplier with the ERP code that applies to it, the same object &#x60;get_shipment&#x60; gives: the code chosen for the shipment, else the supplier&#39;s default. That code is part of &#x60;figures_version&#x60;, and a change to it since an export that recorded it is listed in &#x60;changes_since_export&#x60; as &#x60;supplier.erp_code&#x60;. In the header only, the same in both groupings. Null when the shipment has no supplier.
   * @return supplier
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUPPLIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentSupplier getSupplier() {
    return supplier;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPPLIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupplier(@jakarta.annotation.Nullable ShipmentSupplier supplier) {
    this.supplier = supplier;
  }


  public ErpConsignment dealType(@jakarta.annotation.Nullable DealTypeEnum dealType) {
    this.dealType = dealType;
    return this;
  }

  /**
   * The shipment&#39;s deal type, as &#x60;get_shipment&#x60; gives it: its own, else the supplier&#39;s default, else the organization&#39;s. Only a &#x60;fixed_price&#x60; shipment carries prices: on each line, and in &#x60;supplier_invoices&#x60;. For &#x60;commission&#x60;, or null, every price is null and &#x60;supplier_invoices&#x60; is empty. Part of &#x60;figures_version&#x60;; a change since an export that recorded it is listed in &#x60;changes_since_export&#x60; as &#x60;deal_type&#x60;.
   * @return dealType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public DealTypeEnum getDealType() {
    return dealType;
  }


  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDealType(@jakarta.annotation.Nullable DealTypeEnum dealType) {
    this.dealType = dealType;
  }


  public ErpConsignment dealTypeSource(@jakarta.annotation.Nullable DealTypeSourceEnum dealTypeSource) {
    this.dealTypeSource = dealTypeSource;
    return this;
  }

  /**
   * Where &#x60;deal_type&#x60; comes from, as on the shipment. Null when &#x60;deal_type&#x60; is.
   * @return dealTypeSource
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE_SOURCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public DealTypeSourceEnum getDealTypeSource() {
    return dealTypeSource;
  }


  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE_SOURCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDealTypeSource(@jakarta.annotation.Nullable DealTypeSourceEnum dealTypeSource) {
    this.dealTypeSource = dealTypeSource;
  }


  public ErpConsignment supplierInvoices(@jakarta.annotation.Nonnull List<ErpConsignmentSupplierInvoicesInner> supplierInvoices) {
    this.supplierInvoices = supplierInvoices;
    return this;
  }

  public ErpConsignment addSupplierInvoicesItem(ErpConsignmentSupplierInvoicesInner supplierInvoicesItem) {
    if (this.supplierInvoices == null) {
      this.supplierInvoices = new ArrayList<>();
    }
    this.supplierInvoices.add(supplierInvoicesItem);
    return this;
  }

  /**
   * For a &#x60;fixed_price&#x60; shipment, the supplier&#39;s invoices its prices come from, by date, then number: the header of each as the invoice states it. Empty for any other shipment. Part of &#x60;figures_version&#x60;; a change since an export that recorded them is listed in &#x60;changes_since_export&#x60; as &#x60;supplier_invoices.&lt;n&gt;.&lt;field&gt;&#x60;.
   * @return supplierInvoices
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_INVOICES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ErpConsignmentSupplierInvoicesInner> getSupplierInvoices() {
    return supplierInvoices;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_INVOICES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupplierInvoices(@jakarta.annotation.Nonnull List<ErpConsignmentSupplierInvoicesInner> supplierInvoices) {
    this.supplierInvoices = supplierInvoices;
  }


  public ErpConsignment originCountry(@jakarta.annotation.Nullable String originCountry) {
    this.originCountry = originCountry;
    return this;
  }

  /**
   * The country the shipment comes from, as an ISO 3166-1 alpha-2 code such as &#x60;PE&#x60;, whatever the spelling or language its documents gave (\&quot;Peru\&quot;, \&quot;Perú\&quot;). Null when the shipment has no origin country or one Trackberry does not recognize as a country.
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


  public ErpConsignment originCountryName(@jakarta.annotation.Nullable String originCountryName) {
    this.originCountryName = originCountryName;
    return this;
  }

  /**
   * The English name of the &#x60;origin_country&#x60; code, such as &#x60;Peru&#x60; for &#x60;PE&#x60;. Always the code&#39;s name, never the text a document gave. Null when &#x60;origin_country&#x60; is null. For display only: match on &#x60;origin_country&#x60;, as a name may be reworded in a later release.
   * @return originCountryName
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ORIGIN_COUNTRY_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getOriginCountryName() {
    return originCountryName;
  }


  @JsonProperty(value = JSON_PROPERTY_ORIGIN_COUNTRY_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOriginCountryName(@jakarta.annotation.Nullable String originCountryName) {
    this.originCountryName = originCountryName;
  }


  public ErpConsignment changesSinceExport(@jakarta.annotation.Nonnull List<ErpConsignmentChangesSinceExportInner> changesSinceExport) {
    this.changesSinceExport = changesSinceExport;
    return this;
  }

  public ErpConsignment addChangesSinceExportItem(ErpConsignmentChangesSinceExportInner changesSinceExportItem) {
    if (this.changesSinceExport == null) {
      this.changesSinceExport = new ArrayList<>();
    }
    this.changesSinceExport.add(changesSinceExportItem);
    return this;
  }

  /**
   * What changed in the figures the ERP receives since the shipment was last exported: header totals, invoice lines and pallet lines. Always present; empty when it never was exported, nothing changed, or the shipment is &#x60;changed_since_export&#x60; only because a blocking check now fails.
   * @return changesSinceExport
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CHANGES_SINCE_EXPORT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ErpConsignmentChangesSinceExportInner> getChangesSinceExport() {
    return changesSinceExport;
  }


  @JsonProperty(value = JSON_PROPERTY_CHANGES_SINCE_EXPORT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChangesSinceExport(@jakarta.annotation.Nonnull List<ErpConsignmentChangesSinceExportInner> changesSinceExport) {
    this.changesSinceExport = changesSinceExport;
  }


  public ErpConsignment importErrors(@jakarta.annotation.Nonnull List<ErpImportError> importErrors) {
    this.importErrors = importErrors;
    return this;
  }

  public ErpConsignment addImportErrorsItem(ErpImportError importErrorsItem) {
    if (this.importErrors == null) {
      this.importErrors = new ArrayList<>();
    }
    this.importErrors.add(importErrorsItem);
    return this;
  }

  /**
   * The open errors of the last failed import that are about the whole shipment, plus any whose line is no longer among &#x60;lines&#x60;. Empty when there is none. The errors about a line are on that line.
   * @return importErrors
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_IMPORT_ERRORS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ErpImportError> getImportErrors() {
    return importErrors;
  }


  @JsonProperty(value = JSON_PROPERTY_IMPORT_ERRORS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setImportErrors(@jakarta.annotation.Nonnull List<ErpImportError> importErrors) {
    this.importErrors = importErrors;
  }


  public ErpConsignment warnings(@jakarta.annotation.Nonnull List<ErpConsignmentWarningsInner> warnings) {
    this.warnings = warnings;
    return this;
  }

  public ErpConsignment addWarningsItem(ErpConsignmentWarningsInner warningsItem) {
    if (this.warnings == null) {
      this.warnings = new ArrayList<>();
    }
    this.warnings.add(warningsItem);
    return this;
  }

  /**
   * What the ERP may want to fill in by hand. Never holds the shipment back. Empty when there is nothing: &#x60;price_missing&#x60; names the lines of a &#x60;fixed_price&#x60; shipment that no invoice line prices (their prices are null), and &#x60;price_per_box_unknown&#x60; the lines priced by weight with no box weight to give a price per box.
   * @return warnings
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_WARNINGS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ErpConsignmentWarningsInner> getWarnings() {
    return warnings;
  }


  @JsonProperty(value = JSON_PROPERTY_WARNINGS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setWarnings(@jakarta.annotation.Nonnull List<ErpConsignmentWarningsInner> warnings) {
    this.warnings = warnings;
  }


  public ErpConsignment grouping(@jakarta.annotation.Nonnull GroupingEnum grouping) {
    this.grouping = grouping;
    return this;
  }

  /**
   * How &#x60;lines&#x60; lists the pallet lines: &#x60;pallet_lines&#x60;, one row per packing line, or &#x60;grouped&#x60;, one row per group of identical pallet lines with a pallet count. The organization&#39;s setting decides, unless the request&#39;s &#x60;grouping&#x60; parameter names one.
   * @return grouping
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_GROUPING, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public GroupingEnum getGrouping() {
    return grouping;
  }


  @JsonProperty(value = JSON_PROPERTY_GROUPING, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGrouping(@jakarta.annotation.Nonnull GroupingEnum grouping) {
    this.grouping = grouping;
  }


  public ErpConsignment lines(@jakarta.annotation.Nonnull List<ErpConsignmentLinesInner> lines) {
    this.lines = lines;
    return this;
  }

  public ErpConsignment addLinesItem(ErpConsignmentLinesInner linesItem) {
    if (this.lines == null) {
      this.lines = new ArrayList<>();
    }
    this.lines.add(linesItem);
    return this;
  }

  /**
   * With &#x60;grouping&#x60; &#x60;pallet_lines&#x60;, one row per visible packing line (&#x60;ErpConsignmentLine&#x60;), ordered by container number, pallet number and the line&#39;s place on the pallet. With &#x60;grouped&#x60;, one row per group of identical pallet lines (&#x60;ErpConsignmentGroup&#x60;), in the order of each group&#39;s first line. Each row&#39;s &#x60;object&#x60; says which it is: &#x60;erp_consignment_line&#x60; or &#x60;erp_consignment_group&#x60;.
   * @return lines
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_LINES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ErpConsignmentLinesInner> getLines() {
    return lines;
  }


  @JsonProperty(value = JSON_PROPERTY_LINES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLines(@jakarta.annotation.Nonnull List<ErpConsignmentLinesInner> lines) {
    this.lines = lines;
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
  public ErpConsignment putAdditionalProperty(String key, Object value) {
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
   * Return true if this ErpConsignment object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ErpConsignment erpConsignment = (ErpConsignment) o;
    return Objects.equals(this._object, erpConsignment._object) &&
        Objects.equals(this.shipmentId, erpConsignment.shipmentId) &&
        Objects.equals(this.erpReference, erpConsignment.erpReference) &&
        Objects.equals(this.reviewStatus, erpConsignment.reviewStatus) &&
        Objects.equals(this.exportedAt, erpConsignment.exportedAt) &&
        Objects.equals(this.reservation, erpConsignment.reservation) &&
        Objects.equals(this.figuresVersion, erpConsignment.figuresVersion) &&
        Objects.equals(this.transportReference, erpConsignment.transportReference) &&
        Objects.equals(this.supplier, erpConsignment.supplier) &&
        Objects.equals(this.dealType, erpConsignment.dealType) &&
        Objects.equals(this.dealTypeSource, erpConsignment.dealTypeSource) &&
        Objects.equals(this.supplierInvoices, erpConsignment.supplierInvoices) &&
        Objects.equals(this.originCountry, erpConsignment.originCountry) &&
        Objects.equals(this.originCountryName, erpConsignment.originCountryName) &&
        Objects.equals(this.changesSinceExport, erpConsignment.changesSinceExport) &&
        Objects.equals(this.importErrors, erpConsignment.importErrors) &&
        Objects.equals(this.warnings, erpConsignment.warnings) &&
        Objects.equals(this.grouping, erpConsignment.grouping) &&
        Objects.equals(this.lines, erpConsignment.lines)&&
        Objects.equals(this.additionalProperties, erpConsignment.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, shipmentId, erpReference, reviewStatus, exportedAt, reservation, figuresVersion, transportReference, supplier, dealType, dealTypeSource, supplierInvoices, originCountry, originCountryName, changesSinceExport, importErrors, warnings, grouping, lines, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ErpConsignment {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    erpReference: ").append(toIndentedString(erpReference)).append("\n");
    sb.append("    reviewStatus: ").append(toIndentedString(reviewStatus)).append("\n");
    sb.append("    exportedAt: ").append(toIndentedString(exportedAt)).append("\n");
    sb.append("    reservation: ").append(toIndentedString(reservation)).append("\n");
    sb.append("    figuresVersion: ").append(toIndentedString(figuresVersion)).append("\n");
    sb.append("    transportReference: ").append(toIndentedString(transportReference)).append("\n");
    sb.append("    supplier: ").append(toIndentedString(supplier)).append("\n");
    sb.append("    dealType: ").append(toIndentedString(dealType)).append("\n");
    sb.append("    dealTypeSource: ").append(toIndentedString(dealTypeSource)).append("\n");
    sb.append("    supplierInvoices: ").append(toIndentedString(supplierInvoices)).append("\n");
    sb.append("    originCountry: ").append(toIndentedString(originCountry)).append("\n");
    sb.append("    originCountryName: ").append(toIndentedString(originCountryName)).append("\n");
    sb.append("    changesSinceExport: ").append(toIndentedString(changesSinceExport)).append("\n");
    sb.append("    importErrors: ").append(toIndentedString(importErrors)).append("\n");
    sb.append("    warnings: ").append(toIndentedString(warnings)).append("\n");
    sb.append("    grouping: ").append(toIndentedString(grouping)).append("\n");
    sb.append("    lines: ").append(toIndentedString(lines)).append("\n");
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

    // add `shipment_id` to the URL query string
    if (getShipmentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentId()))));
    }

    // add `erp_reference` to the URL query string
    if (getErpReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpReference()))));
    }

    // add `review_status` to the URL query string
    if (getReviewStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreview_status%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReviewStatus()))));
    }

    // add `exported_at` to the URL query string
    if (getExportedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sexported_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getExportedAt()))));
    }

    // add `reservation` to the URL query string
    if (getReservation() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreservation%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReservation()))));
    }

    // add `figures_version` to the URL query string
    if (getFiguresVersion() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfigures_version%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFiguresVersion()))));
    }

    // add `transport_reference` to the URL query string
    if (getTransportReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stransport_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTransportReference()))));
    }

    // add `supplier` to the URL query string
    if (getSupplier() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupplier()))));
    }

    // add `deal_type` to the URL query string
    if (getDealType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdeal_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDealType()))));
    }

    // add `deal_type_source` to the URL query string
    if (getDealTypeSource() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdeal_type_source%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDealTypeSource()))));
    }

    // add `supplier_invoices` to the URL query string
    if (getSupplierInvoices() != null) {
      for (int i = 0; i < getSupplierInvoices().size(); i++) {
        if (getSupplierInvoices().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier_invoices%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getSupplierInvoices().get(i)))));
        }
      }
    }

    // add `origin_country` to the URL query string
    if (getOriginCountry() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_country%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginCountry()))));
    }

    // add `origin_country_name` to the URL query string
    if (getOriginCountryName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_country_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginCountryName()))));
    }

    // add `changes_since_export` to the URL query string
    if (getChangesSinceExport() != null) {
      for (int i = 0; i < getChangesSinceExport().size(); i++) {
        if (getChangesSinceExport().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%schanges_since_export%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getChangesSinceExport().get(i)))));
        }
      }
    }

    // add `import_errors` to the URL query string
    if (getImportErrors() != null) {
      for (int i = 0; i < getImportErrors().size(); i++) {
        if (getImportErrors().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%simport_errors%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getImportErrors().get(i)))));
        }
      }
    }

    // add `warnings` to the URL query string
    if (getWarnings() != null) {
      for (int i = 0; i < getWarnings().size(); i++) {
        if (getWarnings().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%swarnings%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getWarnings().get(i)))));
        }
      }
    }

    // add `grouping` to the URL query string
    if (getGrouping() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgrouping%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGrouping()))));
    }

    // add `lines` to the URL query string
    if (getLines() != null) {
      for (int i = 0; i < getLines().size(); i++) {
        if (getLines().get(i) != null) {
          joiner.add(getLines().get(i).toUrlQueryString(String.format(java.util.Locale.ROOT, "%slines%s%s", prefix, suffix,
          "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix))));
        }
      }
    }

    return joiner.toString();
  }
}

