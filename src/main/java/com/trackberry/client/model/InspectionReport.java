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
import com.trackberry.client.model.InspectionResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * A quality inspection report read from an inspection document, with one result per pallet. Photos are not served; only their counts are given.
 */
@JsonPropertyOrder({
  InspectionReport.JSON_PROPERTY_OBJECT,
  InspectionReport.JSON_PROPERTY_ID,
  InspectionReport.JSON_PROPERTY_SHIPMENT_ID,
  InspectionReport.JSON_PROPERTY_DOCUMENT_ID,
  InspectionReport.JSON_PROPERTY_REPORT_NUMBER,
  InspectionReport.JSON_PROPERTY_INSPECTION_COMPANY,
  InspectionReport.JSON_PROPERTY_INSPECTION_DATE,
  InspectionReport.JSON_PROPERTY_INSPECTION_LOCATION,
  InspectionReport.JSON_PROPERTY_POSITION,
  InspectionReport.JSON_PROPERTY_INSPECTOR_NAME,
  InspectionReport.JSON_PROPERTY_CONTAINER_NUMBER,
  InspectionReport.JSON_PROPERTY_PRODUCE_DESCRIPTION,
  InspectionReport.JSON_PROPERTY_TOTAL_PALLETS,
  InspectionReport.JSON_PROPERTY_OVERALL_SCORE,
  InspectionReport.JSON_PROPERTY_OVERALL_IMPRESSION,
  InspectionReport.JSON_PROPERTY_OVERALL_IMPRESSION_CATEGORY,
  InspectionReport.JSON_PROPERTY_LETTER_GRADE,
  InspectionReport.JSON_PROPERTY_GENERAL_REMARKS,
  InspectionReport.JSON_PROPERTY_PHOTO_COUNT,
  InspectionReport.JSON_PROPERTY_RESULTS,
  InspectionReport.JSON_PROPERTY_CREATED_AT,
  InspectionReport.JSON_PROPERTY_UPDATED_AT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class InspectionReport {
  /**
   * Always &#x60;inspection_report&#x60;.
   */
  public enum ObjectEnum {
    INSPECTION_REPORT(String.valueOf("inspection_report")),
    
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

  public static final String JSON_PROPERTY_SHIPMENT_ID = "shipment_id";
  @jakarta.annotation.Nonnull
  private String shipmentId;

  public static final String JSON_PROPERTY_DOCUMENT_ID = "document_id";
  @jakarta.annotation.Nullable
  private String documentId;

  public static final String JSON_PROPERTY_REPORT_NUMBER = "report_number";
  @jakarta.annotation.Nullable
  private String reportNumber;

  public static final String JSON_PROPERTY_INSPECTION_COMPANY = "inspection_company";
  @jakarta.annotation.Nullable
  private String inspectionCompany;

  public static final String JSON_PROPERTY_INSPECTION_DATE = "inspection_date";
  @jakarta.annotation.Nullable
  private LocalDate inspectionDate;

  public static final String JSON_PROPERTY_INSPECTION_LOCATION = "inspection_location";
  @jakarta.annotation.Nullable
  private String inspectionLocation;

  /**
   * Where in the journey the inspection was made: origin (loading or consolidation, before the cargo left), destination (on or after the arrival day) or unknown (no inspection date, or the cargo arrived with no arrival day recorded).
   */
  public enum PositionEnum {
    ORIGIN(String.valueOf("origin")),
    
    DESTINATION(String.valueOf("destination")),
    
    UNKNOWN(String.valueOf("unknown")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    PositionEnum(String value) {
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
    public static PositionEnum fromValue(String value) {
      for (PositionEnum b : PositionEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_POSITION = "position";
  @jakarta.annotation.Nonnull
  private PositionEnum position;

  public static final String JSON_PROPERTY_INSPECTOR_NAME = "inspector_name";
  @jakarta.annotation.Nullable
  private String inspectorName;

  public static final String JSON_PROPERTY_CONTAINER_NUMBER = "container_number";
  @jakarta.annotation.Nullable
  private String containerNumber;

  public static final String JSON_PROPERTY_PRODUCE_DESCRIPTION = "produce_description";
  @jakarta.annotation.Nullable
  private String produceDescription;

  public static final String JSON_PROPERTY_TOTAL_PALLETS = "total_pallets";
  @jakarta.annotation.Nullable
  private Integer totalPallets;

  public static final String JSON_PROPERTY_OVERALL_SCORE = "overall_score";
  @jakarta.annotation.Nullable
  private BigDecimal overallScore;

  public static final String JSON_PROPERTY_OVERALL_IMPRESSION = "overall_impression";
  @jakarta.annotation.Nullable
  private String overallImpression;

  public static final String JSON_PROPERTY_OVERALL_IMPRESSION_CATEGORY = "overall_impression_category";
  @jakarta.annotation.Nullable
  private String overallImpressionCategory;

  public static final String JSON_PROPERTY_LETTER_GRADE = "letter_grade";
  @jakarta.annotation.Nullable
  private String letterGrade;

  public static final String JSON_PROPERTY_GENERAL_REMARKS = "general_remarks";
  @jakarta.annotation.Nullable
  private String generalRemarks;

  public static final String JSON_PROPERTY_PHOTO_COUNT = "photo_count";
  @jakarta.annotation.Nonnull
  private Integer photoCount;

  public static final String JSON_PROPERTY_RESULTS = "results";
  @jakarta.annotation.Nonnull
  private List<InspectionResult> results = new ArrayList<>();

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_UPDATED_AT = "updated_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime updatedAt;

  public InspectionReport() { 
  }

  public InspectionReport _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;inspection_report&#x60;.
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


  public InspectionReport id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The inspection report id.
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


  public InspectionReport shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The shipment the report belongs to.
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


  public InspectionReport documentId(@jakarta.annotation.Nullable String documentId) {
    this.documentId = documentId;
    return this;
  }

  /**
   * The document the report was read from. Null when that document is not one &#x60;list_shipment_documents&#x60; serves (for example a superseded one), so it never points at a 404.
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


  public InspectionReport reportNumber(@jakarta.annotation.Nullable String reportNumber) {
    this.reportNumber = reportNumber;
    return this;
  }

  /**
   * The inspection company&#39;s own report number.
   * @return reportNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_REPORT_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getReportNumber() {
    return reportNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_REPORT_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReportNumber(@jakarta.annotation.Nullable String reportNumber) {
    this.reportNumber = reportNumber;
  }


  public InspectionReport inspectionCompany(@jakarta.annotation.Nullable String inspectionCompany) {
    this.inspectionCompany = inspectionCompany;
    return this;
  }

  /**
   * The company that carried out the inspection.
   * @return inspectionCompany
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_INSPECTION_COMPANY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getInspectionCompany() {
    return inspectionCompany;
  }


  @JsonProperty(value = JSON_PROPERTY_INSPECTION_COMPANY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setInspectionCompany(@jakarta.annotation.Nullable String inspectionCompany) {
    this.inspectionCompany = inspectionCompany;
  }


  public InspectionReport inspectionDate(@jakarta.annotation.Nullable LocalDate inspectionDate) {
    this.inspectionDate = inspectionDate;
    return this;
  }

  /**
   * The day the inspection took place.
   * @return inspectionDate
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_INSPECTION_DATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getInspectionDate() {
    return inspectionDate;
  }


  @JsonProperty(value = JSON_PROPERTY_INSPECTION_DATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setInspectionDate(@jakarta.annotation.Nullable LocalDate inspectionDate) {
    this.inspectionDate = inspectionDate;
  }


  public InspectionReport inspectionLocation(@jakarta.annotation.Nullable String inspectionLocation) {
    this.inspectionLocation = inspectionLocation;
    return this;
  }

  /**
   * Where the inspection took place.
   * @return inspectionLocation
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_INSPECTION_LOCATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getInspectionLocation() {
    return inspectionLocation;
  }


  @JsonProperty(value = JSON_PROPERTY_INSPECTION_LOCATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setInspectionLocation(@jakarta.annotation.Nullable String inspectionLocation) {
    this.inspectionLocation = inspectionLocation;
  }


  public InspectionReport position(@jakarta.annotation.Nonnull PositionEnum position) {
    this.position = position;
    return this;
  }

  /**
   * Where in the journey the inspection was made: origin (loading or consolidation, before the cargo left), destination (on or after the arrival day) or unknown (no inspection date, or the cargo arrived with no arrival day recorded).
   * @return position
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_POSITION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public PositionEnum getPosition() {
    return position;
  }


  @JsonProperty(value = JSON_PROPERTY_POSITION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPosition(@jakarta.annotation.Nonnull PositionEnum position) {
    this.position = position;
  }


  public InspectionReport inspectorName(@jakarta.annotation.Nullable String inspectorName) {
    this.inspectorName = inspectorName;
    return this;
  }

  /**
   * The inspector named on the report.
   * @return inspectorName
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_INSPECTOR_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getInspectorName() {
    return inspectorName;
  }


  @JsonProperty(value = JSON_PROPERTY_INSPECTOR_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setInspectorName(@jakarta.annotation.Nullable String inspectorName) {
    this.inspectorName = inspectorName;
  }


  public InspectionReport containerNumber(@jakarta.annotation.Nullable String containerNumber) {
    this.containerNumber = containerNumber;
    return this;
  }

  /**
   * The container the report names, as written on it.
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


  public InspectionReport produceDescription(@jakarta.annotation.Nullable String produceDescription) {
    this.produceDescription = produceDescription;
    return this;
  }

  /**
   * The produce the report describes, as written on it.
   * @return produceDescription
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PRODUCE_DESCRIPTION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getProduceDescription() {
    return produceDescription;
  }


  @JsonProperty(value = JSON_PROPERTY_PRODUCE_DESCRIPTION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setProduceDescription(@jakarta.annotation.Nullable String produceDescription) {
    this.produceDescription = produceDescription;
  }


  public InspectionReport totalPallets(@jakarta.annotation.Nullable Integer totalPallets) {
    this.totalPallets = totalPallets;
    return this;
  }

  /**
   * How many pallets the report says were inspected.
   * @return totalPallets
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TOTAL_PALLETS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getTotalPallets() {
    return totalPallets;
  }


  @JsonProperty(value = JSON_PROPERTY_TOTAL_PALLETS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTotalPallets(@jakarta.annotation.Nullable Integer totalPallets) {
    this.totalPallets = totalPallets;
  }


  public InspectionReport overallScore(@jakarta.annotation.Nullable BigDecimal overallScore) {
    this.overallScore = overallScore;
    return this;
  }

  /**
   * The overall score on the usual 1 (discard) to 9 (excellent) scale. Null when the report gives none.
   * @return overallScore
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_OVERALL_SCORE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getOverallScore() {
    return overallScore;
  }


  @JsonProperty(value = JSON_PROPERTY_OVERALL_SCORE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOverallScore(@jakarta.annotation.Nullable BigDecimal overallScore) {
    this.overallScore = overallScore;
  }


  public InspectionReport overallImpression(@jakarta.annotation.Nullable String overallImpression) {
    this.overallImpression = overallImpression;
    return this;
  }

  /**
   * The report&#39;s own wording of its overall impression.
   * @return overallImpression
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_OVERALL_IMPRESSION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getOverallImpression() {
    return overallImpression;
  }


  @JsonProperty(value = JSON_PROPERTY_OVERALL_IMPRESSION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOverallImpression(@jakarta.annotation.Nullable String overallImpression) {
    this.overallImpression = overallImpression;
  }


  public InspectionReport overallImpressionCategory(@jakarta.annotation.Nullable String overallImpressionCategory) {
    this.overallImpressionCategory = overallImpressionCategory;
    return this;
  }

  /**
   * The overall impression classified as excellent, good, fair, poor or reject. Null when it could not be classified.
   * @return overallImpressionCategory
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_OVERALL_IMPRESSION_CATEGORY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getOverallImpressionCategory() {
    return overallImpressionCategory;
  }


  @JsonProperty(value = JSON_PROPERTY_OVERALL_IMPRESSION_CATEGORY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOverallImpressionCategory(@jakarta.annotation.Nullable String overallImpressionCategory) {
    this.overallImpressionCategory = overallImpressionCategory;
  }


  public InspectionReport letterGrade(@jakarta.annotation.Nullable String letterGrade) {
    this.letterGrade = letterGrade;
    return this;
  }

  /**
   * The compact A to D grade Trackberry shows for the report, from its score or impression. Null when neither is known.
   * @return letterGrade
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LETTER_GRADE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getLetterGrade() {
    return letterGrade;
  }


  @JsonProperty(value = JSON_PROPERTY_LETTER_GRADE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLetterGrade(@jakarta.annotation.Nullable String letterGrade) {
    this.letterGrade = letterGrade;
  }


  public InspectionReport generalRemarks(@jakarta.annotation.Nullable String generalRemarks) {
    this.generalRemarks = generalRemarks;
    return this;
  }

  /**
   * The report&#39;s general remarks.
   * @return generalRemarks
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_GENERAL_REMARKS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getGeneralRemarks() {
    return generalRemarks;
  }


  @JsonProperty(value = JSON_PROPERTY_GENERAL_REMARKS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGeneralRemarks(@jakarta.annotation.Nullable String generalRemarks) {
    this.generalRemarks = generalRemarks;
  }


  public InspectionReport photoCount(@jakarta.annotation.Nonnull Integer photoCount) {
    this.photoCount = photoCount;
    return this;
  }

  /**
   * How many photos are attached to the report as a whole, not tied to one pallet. The photos themselves are not served.
   * @return photoCount
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PHOTO_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getPhotoCount() {
    return photoCount;
  }


  @JsonProperty(value = JSON_PROPERTY_PHOTO_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPhotoCount(@jakarta.annotation.Nonnull Integer photoCount) {
    this.photoCount = photoCount;
  }


  public InspectionReport results(@jakarta.annotation.Nonnull List<InspectionResult> results) {
    this.results = results;
    return this;
  }

  public InspectionReport addResultsItem(InspectionResult resultsItem) {
    if (this.results == null) {
      this.results = new ArrayList<>();
    }
    this.results.add(resultsItem);
    return this;
  }

  /**
   * The per-pallet results, in the order they were read.
   * @return results
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_RESULTS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<InspectionResult> getResults() {
    return results;
  }


  @JsonProperty(value = JSON_PROPERTY_RESULTS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setResults(@jakarta.annotation.Nonnull List<InspectionResult> results) {
    this.results = results;
  }


  public InspectionReport createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When Trackberry read the report.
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


  public InspectionReport updatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
    return this;
  }

  /**
   * When the report last changed.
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
  public InspectionReport putAdditionalProperty(String key, Object value) {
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
   * Return true if this InspectionReport object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    InspectionReport inspectionReport = (InspectionReport) o;
    return Objects.equals(this._object, inspectionReport._object) &&
        Objects.equals(this.id, inspectionReport.id) &&
        Objects.equals(this.shipmentId, inspectionReport.shipmentId) &&
        Objects.equals(this.documentId, inspectionReport.documentId) &&
        Objects.equals(this.reportNumber, inspectionReport.reportNumber) &&
        Objects.equals(this.inspectionCompany, inspectionReport.inspectionCompany) &&
        Objects.equals(this.inspectionDate, inspectionReport.inspectionDate) &&
        Objects.equals(this.inspectionLocation, inspectionReport.inspectionLocation) &&
        Objects.equals(this.position, inspectionReport.position) &&
        Objects.equals(this.inspectorName, inspectionReport.inspectorName) &&
        Objects.equals(this.containerNumber, inspectionReport.containerNumber) &&
        Objects.equals(this.produceDescription, inspectionReport.produceDescription) &&
        Objects.equals(this.totalPallets, inspectionReport.totalPallets) &&
        Objects.equals(this.overallScore, inspectionReport.overallScore) &&
        Objects.equals(this.overallImpression, inspectionReport.overallImpression) &&
        Objects.equals(this.overallImpressionCategory, inspectionReport.overallImpressionCategory) &&
        Objects.equals(this.letterGrade, inspectionReport.letterGrade) &&
        Objects.equals(this.generalRemarks, inspectionReport.generalRemarks) &&
        Objects.equals(this.photoCount, inspectionReport.photoCount) &&
        Objects.equals(this.results, inspectionReport.results) &&
        Objects.equals(this.createdAt, inspectionReport.createdAt) &&
        Objects.equals(this.updatedAt, inspectionReport.updatedAt)&&
        Objects.equals(this.additionalProperties, inspectionReport.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, shipmentId, documentId, reportNumber, inspectionCompany, inspectionDate, inspectionLocation, position, inspectorName, containerNumber, produceDescription, totalPallets, overallScore, overallImpression, overallImpressionCategory, letterGrade, generalRemarks, photoCount, results, createdAt, updatedAt, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class InspectionReport {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    documentId: ").append(toIndentedString(documentId)).append("\n");
    sb.append("    reportNumber: ").append(toIndentedString(reportNumber)).append("\n");
    sb.append("    inspectionCompany: ").append(toIndentedString(inspectionCompany)).append("\n");
    sb.append("    inspectionDate: ").append(toIndentedString(inspectionDate)).append("\n");
    sb.append("    inspectionLocation: ").append(toIndentedString(inspectionLocation)).append("\n");
    sb.append("    position: ").append(toIndentedString(position)).append("\n");
    sb.append("    inspectorName: ").append(toIndentedString(inspectorName)).append("\n");
    sb.append("    containerNumber: ").append(toIndentedString(containerNumber)).append("\n");
    sb.append("    produceDescription: ").append(toIndentedString(produceDescription)).append("\n");
    sb.append("    totalPallets: ").append(toIndentedString(totalPallets)).append("\n");
    sb.append("    overallScore: ").append(toIndentedString(overallScore)).append("\n");
    sb.append("    overallImpression: ").append(toIndentedString(overallImpression)).append("\n");
    sb.append("    overallImpressionCategory: ").append(toIndentedString(overallImpressionCategory)).append("\n");
    sb.append("    letterGrade: ").append(toIndentedString(letterGrade)).append("\n");
    sb.append("    generalRemarks: ").append(toIndentedString(generalRemarks)).append("\n");
    sb.append("    photoCount: ").append(toIndentedString(photoCount)).append("\n");
    sb.append("    results: ").append(toIndentedString(results)).append("\n");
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

    // add `shipment_id` to the URL query string
    if (getShipmentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentId()))));
    }

    // add `document_id` to the URL query string
    if (getDocumentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdocument_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDocumentId()))));
    }

    // add `report_number` to the URL query string
    if (getReportNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreport_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReportNumber()))));
    }

    // add `inspection_company` to the URL query string
    if (getInspectionCompany() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sinspection_company%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getInspectionCompany()))));
    }

    // add `inspection_date` to the URL query string
    if (getInspectionDate() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sinspection_date%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getInspectionDate()))));
    }

    // add `inspection_location` to the URL query string
    if (getInspectionLocation() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sinspection_location%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getInspectionLocation()))));
    }

    // add `position` to the URL query string
    if (getPosition() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sposition%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPosition()))));
    }

    // add `inspector_name` to the URL query string
    if (getInspectorName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sinspector_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getInspectorName()))));
    }

    // add `container_number` to the URL query string
    if (getContainerNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontainer_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContainerNumber()))));
    }

    // add `produce_description` to the URL query string
    if (getProduceDescription() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sproduce_description%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getProduceDescription()))));
    }

    // add `total_pallets` to the URL query string
    if (getTotalPallets() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stotal_pallets%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTotalPallets()))));
    }

    // add `overall_score` to the URL query string
    if (getOverallScore() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soverall_score%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOverallScore()))));
    }

    // add `overall_impression` to the URL query string
    if (getOverallImpression() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soverall_impression%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOverallImpression()))));
    }

    // add `overall_impression_category` to the URL query string
    if (getOverallImpressionCategory() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soverall_impression_category%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOverallImpressionCategory()))));
    }

    // add `letter_grade` to the URL query string
    if (getLetterGrade() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sletter_grade%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLetterGrade()))));
    }

    // add `general_remarks` to the URL query string
    if (getGeneralRemarks() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgeneral_remarks%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGeneralRemarks()))));
    }

    // add `photo_count` to the URL query string
    if (getPhotoCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sphoto_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPhotoCount()))));
    }

    // add `results` to the URL query string
    if (getResults() != null) {
      for (int i = 0; i < getResults().size(); i++) {
        if (getResults().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sresults%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getResults().get(i)))));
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

