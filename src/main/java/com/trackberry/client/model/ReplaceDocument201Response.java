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
import java.time.OffsetDateTime;
import java.util.Arrays;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * ReplaceDocument201Response
 */
@JsonPropertyOrder({
  ReplaceDocument201Response.JSON_PROPERTY_OBJECT,
  ReplaceDocument201Response.JSON_PROPERTY_ID,
  ReplaceDocument201Response.JSON_PROPERTY_SHIPMENT_ID,
  ReplaceDocument201Response.JSON_PROPERTY_TYPE,
  ReplaceDocument201Response.JSON_PROPERTY_GOODS_RECEIPT,
  ReplaceDocument201Response.JSON_PROPERTY_FILENAME,
  ReplaceDocument201Response.JSON_PROPERTY_CONTENT_TYPE,
  ReplaceDocument201Response.JSON_PROPERTY_BYTE_SIZE,
  ReplaceDocument201Response.JSON_PROPERTY_SOURCE,
  ReplaceDocument201Response.JSON_PROPERTY_PARSE_STATUS,
  ReplaceDocument201Response.JSON_PROPERTY_RELEVANCE,
  ReplaceDocument201Response.JSON_PROPERTY_SUPERSEDED_BY,
  ReplaceDocument201Response.JSON_PROPERTY_DOWNLOADABLE,
  ReplaceDocument201Response.JSON_PROPERTY_PAGE_RANGE,
  ReplaceDocument201Response.JSON_PROPERTY_DATA_AVAILABLE,
  ReplaceDocument201Response.JSON_PROPERTY_CREATED_AT,
  ReplaceDocument201Response.JSON_PROPERTY_UPDATED_AT,
  ReplaceDocument201Response.JSON_PROPERTY_REPLACES
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ReplaceDocument201Response {
  /**
   * Always &#x60;document&#x60;.
   */
  public enum ObjectEnum {
    DOCUMENT(String.valueOf("document")),
    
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

  /**
   * What kind of document Trackberry decided it is. &#x60;transport_document&#x60; covers bills of lading, air waybills and road consignment notes; &#x60;merged_document&#x60; is a single file holding several kinds; &#x60;unknown&#x60; means it could not be classified.
   */
  public enum TypeEnum {
    UNKNOWN(String.valueOf("unknown")),
    
    PACKING_LIST(String.valueOf("packing_list")),
    
    TRANSPORT_DOCUMENT(String.valueOf("transport_document")),
    
    INVOICE(String.valueOf("invoice")),
    
    PHYTOSANITARY_CERT(String.valueOf("phytosanitary_cert")),
    
    MERGED_DOCUMENT(String.valueOf("merged_document")),
    
    CERTIFICATE_OF_ORIGIN(String.valueOf("certificate_of_origin")),
    
    WAREHOUSE_RECEIPT(String.valueOf("warehouse_receipt")),
    
    INSPECTION_REPORT(String.valueOf("inspection_report")),
    
    COURIER_DOCUMENT(String.valueOf("courier_document")),
    
    OTHER_CERTIFICATE(String.valueOf("other_certificate")),
    
    ARRIVAL_NOTICE(String.valueOf("arrival_notice")),
    
    BOOKING(String.valueOf("booking")),
    
    PRE_ALERT(String.valueOf("pre_alert")),
    
    FREE_TIME_TERMS(String.valueOf("free_time_terms")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    TypeEnum(String value) {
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
    public static TypeEnum fromValue(String value) {
      for (TypeEnum b : TypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_TYPE = "type";
  @jakarta.annotation.Nonnull
  private TypeEnum type;

  public static final String JSON_PROPERTY_GOODS_RECEIPT = "goods_receipt";
  @jakarta.annotation.Nonnull
  private Boolean goodsReceipt;

  public static final String JSON_PROPERTY_FILENAME = "filename";
  @jakarta.annotation.Nullable
  private String filename;

  public static final String JSON_PROPERTY_CONTENT_TYPE = "content_type";
  @jakarta.annotation.Nullable
  private String contentType;

  public static final String JSON_PROPERTY_BYTE_SIZE = "byte_size";
  @jakarta.annotation.Nullable
  private Integer byteSize;

  /**
   * How the document reached Trackberry. &#x60;manual_upload&#x60; was uploaded in the app; &#x60;email_upload&#x60; arrived by email; &#x60;api&#x60; came in through an integration; &#x60;correction_link&#x60; was sent in answer to a correction request; &#x60;shared_link&#x60; was copied from another organization&#39;s public tracking page when the shipment was saved from it.
   */
  public enum SourceEnum {
    MANUAL_UPLOAD(String.valueOf("manual_upload")),
    
    EMAIL_UPLOAD(String.valueOf("email_upload")),
    
    API(String.valueOf("api")),
    
    CORRECTION_LINK(String.valueOf("correction_link")),
    
    SHARED_LINK(String.valueOf("shared_link")),
    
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

  /**
   * Whether Trackberry has read the document. &#x60;pending&#x60; and &#x60;processing&#x60; are in progress; &#x60;parsed&#x60; means data was extracted; &#x60;failed&#x60; means reading failed.
   */
  public enum ParseStatusEnum {
    PENDING(String.valueOf("pending")),
    
    PROCESSING(String.valueOf("processing")),
    
    PARSED(String.valueOf("parsed")),
    
    FAILED(String.valueOf("failed")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    ParseStatusEnum(String value) {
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
    public static ParseStatusEnum fromValue(String value) {
      for (ParseStatusEnum b : ParseStatusEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_PARSE_STATUS = "parse_status";
  @jakarta.annotation.Nonnull
  private ParseStatusEnum parseStatus;

  /**
   * Whether the document is part of the shipment&#39;s paperwork. &#x60;filed&#x60; is; &#x60;awaiting_triage&#x60; is waiting for Trackberry to decide whether an emailed attachment belongs to the shipment; &#x60;reference_only&#x60; is held out of the paperwork, as reference material (&#x60;set_document_relevance&#x60; files it).
   */
  public enum RelevanceEnum {
    FILED(String.valueOf("filed")),
    
    AWAITING_TRIAGE(String.valueOf("awaiting_triage")),
    
    REFERENCE_ONLY(String.valueOf("reference_only")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    RelevanceEnum(String value) {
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
    public static RelevanceEnum fromValue(String value) {
      for (RelevanceEnum b : RelevanceEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_RELEVANCE = "relevance";
  @jakarta.annotation.Nonnull
  private RelevanceEnum relevance;

  public static final String JSON_PROPERTY_SUPERSEDED_BY = "superseded_by";
  @jakarta.annotation.Nullable
  private String supersededBy;

  public static final String JSON_PROPERTY_DOWNLOADABLE = "downloadable";
  @jakarta.annotation.Nonnull
  private Boolean downloadable;

  public static final String JSON_PROPERTY_PAGE_RANGE = "page_range";
  @jakarta.annotation.Nullable
  private String pageRange;

  public static final String JSON_PROPERTY_DATA_AVAILABLE = "data_available";
  @jakarta.annotation.Nonnull
  private Boolean dataAvailable;

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_UPDATED_AT = "updated_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime updatedAt;

  public static final String JSON_PROPERTY_REPLACES = "replaces";
  @jakarta.annotation.Nullable
  private String replaces;

  public ReplaceDocument201Response() { 
  }

  public ReplaceDocument201Response _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;document&#x60;.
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


  public ReplaceDocument201Response id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The document id.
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


  public ReplaceDocument201Response shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The shipment the document belongs to.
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


  public ReplaceDocument201Response type(@jakarta.annotation.Nonnull TypeEnum type) {
    this.type = type;
    return this;
  }

  /**
   * What kind of document Trackberry decided it is. &#x60;transport_document&#x60; covers bills of lading, air waybills and road consignment notes; &#x60;merged_document&#x60; is a single file holding several kinds; &#x60;unknown&#x60; means it could not be classified.
   * @return type
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TYPE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TypeEnum getType() {
    return type;
  }


  @JsonProperty(value = JSON_PROPERTY_TYPE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setType(@jakarta.annotation.Nonnull TypeEnum type) {
    this.type = type;
  }


  public ReplaceDocument201Response goodsReceipt(@jakarta.annotation.Nonnull Boolean goodsReceipt) {
    this.goodsReceipt = goodsReceipt;
    return this;
  }

  /**
   * True when the document is the buyer&#39;s own goods receipt (a pre-albaran spreadsheet) rather than a supplier&#39;s paper. &#x60;apply_goods_receipt&#x60; reads it and maps the invoice lines it pairs with. Such a document has &#x60;type&#x60; &#x60;unknown&#x60;.
   * @return goodsReceipt
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_GOODS_RECEIPT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getGoodsReceipt() {
    return goodsReceipt;
  }


  @JsonProperty(value = JSON_PROPERTY_GOODS_RECEIPT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGoodsReceipt(@jakarta.annotation.Nonnull Boolean goodsReceipt) {
    this.goodsReceipt = goodsReceipt;
  }


  public ReplaceDocument201Response filename(@jakarta.annotation.Nullable String filename) {
    this.filename = filename;
    return this;
  }

  /**
   * The file&#39;s name. Null when no file is attached.
   * @return filename
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FILENAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getFilename() {
    return filename;
  }


  @JsonProperty(value = JSON_PROPERTY_FILENAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFilename(@jakarta.annotation.Nullable String filename) {
    this.filename = filename;
  }


  public ReplaceDocument201Response contentType(@jakarta.annotation.Nullable String contentType) {
    this.contentType = contentType;
    return this;
  }

  /**
   * The file&#39;s MIME type. Null when no file is attached.
   * @return contentType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CONTENT_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getContentType() {
    return contentType;
  }


  @JsonProperty(value = JSON_PROPERTY_CONTENT_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setContentType(@jakarta.annotation.Nullable String contentType) {
    this.contentType = contentType;
  }


  public ReplaceDocument201Response byteSize(@jakarta.annotation.Nullable Integer byteSize) {
    this.byteSize = byteSize;
    return this;
  }

  /**
   * The file size in bytes. Null when no file is attached.
   * @return byteSize
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BYTE_SIZE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getByteSize() {
    return byteSize;
  }


  @JsonProperty(value = JSON_PROPERTY_BYTE_SIZE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setByteSize(@jakarta.annotation.Nullable Integer byteSize) {
    this.byteSize = byteSize;
  }


  public ReplaceDocument201Response source(@jakarta.annotation.Nonnull SourceEnum source) {
    this.source = source;
    return this;
  }

  /**
   * How the document reached Trackberry. &#x60;manual_upload&#x60; was uploaded in the app; &#x60;email_upload&#x60; arrived by email; &#x60;api&#x60; came in through an integration; &#x60;correction_link&#x60; was sent in answer to a correction request; &#x60;shared_link&#x60; was copied from another organization&#39;s public tracking page when the shipment was saved from it.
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


  public ReplaceDocument201Response parseStatus(@jakarta.annotation.Nonnull ParseStatusEnum parseStatus) {
    this.parseStatus = parseStatus;
    return this;
  }

  /**
   * Whether Trackberry has read the document. &#x60;pending&#x60; and &#x60;processing&#x60; are in progress; &#x60;parsed&#x60; means data was extracted; &#x60;failed&#x60; means reading failed.
   * @return parseStatus
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PARSE_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ParseStatusEnum getParseStatus() {
    return parseStatus;
  }


  @JsonProperty(value = JSON_PROPERTY_PARSE_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setParseStatus(@jakarta.annotation.Nonnull ParseStatusEnum parseStatus) {
    this.parseStatus = parseStatus;
  }


  public ReplaceDocument201Response relevance(@jakarta.annotation.Nonnull RelevanceEnum relevance) {
    this.relevance = relevance;
    return this;
  }

  /**
   * Whether the document is part of the shipment&#39;s paperwork. &#x60;filed&#x60; is; &#x60;awaiting_triage&#x60; is waiting for Trackberry to decide whether an emailed attachment belongs to the shipment; &#x60;reference_only&#x60; is held out of the paperwork, as reference material (&#x60;set_document_relevance&#x60; files it).
   * @return relevance
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_RELEVANCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public RelevanceEnum getRelevance() {
    return relevance;
  }


  @JsonProperty(value = JSON_PROPERTY_RELEVANCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRelevance(@jakarta.annotation.Nonnull RelevanceEnum relevance) {
    this.relevance = relevance;
  }


  public ReplaceDocument201Response supersededBy(@jakarta.annotation.Nullable String supersededBy) {
    this.supersededBy = supersededBy;
    return this;
  }

  /**
   * The document that replaced this one, or null when it is current. Only listed with &#x60;view&#x3D;superseded&#x60;; &#x60;restore_document&#x60; brings a replaced version back.
   * @return supersededBy
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUPERSEDED_BY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSupersededBy() {
    return supersededBy;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPERSEDED_BY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupersededBy(@jakarta.annotation.Nullable String supersededBy) {
    this.supersededBy = supersededBy;
  }


  public ReplaceDocument201Response downloadable(@jakarta.annotation.Nonnull Boolean downloadable) {
    this.downloadable = downloadable;
    return this;
  }

  /**
   * True when a file is attached and passed the security scan, so &#x60;GET /documents/{id}/file&#x60; serves it.
   * @return downloadable
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DOWNLOADABLE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getDownloadable() {
    return downloadable;
  }


  @JsonProperty(value = JSON_PROPERTY_DOWNLOADABLE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDownloadable(@jakarta.annotation.Nonnull Boolean downloadable) {
    this.downloadable = downloadable;
  }


  public ReplaceDocument201Response pageRange(@jakarta.annotation.Nullable String pageRange) {
    this.pageRange = pageRange;
    return this;
  }

  /**
   * For a document split out of a larger multi-document PDF, the pages of the original file it covers, like &#x60;3-5&#x60; or &#x60;7&#x60;. Null for documents that are whole files.
   * @return pageRange
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PAGE_RANGE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPageRange() {
    return pageRange;
  }


  @JsonProperty(value = JSON_PROPERTY_PAGE_RANGE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPageRange(@jakarta.annotation.Nullable String pageRange) {
    this.pageRange = pageRange;
  }


  public ReplaceDocument201Response dataAvailable(@jakarta.annotation.Nonnull Boolean dataAvailable) {
    this.dataAvailable = dataAvailable;
    return this;
  }

  /**
   * True when &#x60;get_document_data&#x60; will return extracted fields for this document.
   * @return dataAvailable
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DATA_AVAILABLE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getDataAvailable() {
    return dataAvailable;
  }


  @JsonProperty(value = JSON_PROPERTY_DATA_AVAILABLE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDataAvailable(@jakarta.annotation.Nonnull Boolean dataAvailable) {
    this.dataAvailable = dataAvailable;
  }


  public ReplaceDocument201Response createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When the document was added to Trackberry.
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


  public ReplaceDocument201Response updatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
    return this;
  }

  /**
   * When the document record last changed.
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


  public ReplaceDocument201Response replaces(@jakarta.annotation.Nullable String replaces) {
    this.replaces = replaces;
    return this;
  }

  /**
   * The document this one replaced.
   * @return replaces
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_REPLACES, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public String getReplaces() {
    return replaces;
  }


  @JsonProperty(value = JSON_PROPERTY_REPLACES, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public void setReplaces(@jakarta.annotation.Nullable String replaces) {
    this.replaces = replaces;
  }


  /**
   * Return true if this replace_document_201_response object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ReplaceDocument201Response replaceDocument201Response = (ReplaceDocument201Response) o;
    return Objects.equals(this._object, replaceDocument201Response._object) &&
        Objects.equals(this.id, replaceDocument201Response.id) &&
        Objects.equals(this.shipmentId, replaceDocument201Response.shipmentId) &&
        Objects.equals(this.type, replaceDocument201Response.type) &&
        Objects.equals(this.goodsReceipt, replaceDocument201Response.goodsReceipt) &&
        Objects.equals(this.filename, replaceDocument201Response.filename) &&
        Objects.equals(this.contentType, replaceDocument201Response.contentType) &&
        Objects.equals(this.byteSize, replaceDocument201Response.byteSize) &&
        Objects.equals(this.source, replaceDocument201Response.source) &&
        Objects.equals(this.parseStatus, replaceDocument201Response.parseStatus) &&
        Objects.equals(this.relevance, replaceDocument201Response.relevance) &&
        Objects.equals(this.supersededBy, replaceDocument201Response.supersededBy) &&
        Objects.equals(this.downloadable, replaceDocument201Response.downloadable) &&
        Objects.equals(this.pageRange, replaceDocument201Response.pageRange) &&
        Objects.equals(this.dataAvailable, replaceDocument201Response.dataAvailable) &&
        Objects.equals(this.createdAt, replaceDocument201Response.createdAt) &&
        Objects.equals(this.updatedAt, replaceDocument201Response.updatedAt) &&
        Objects.equals(this.replaces, replaceDocument201Response.replaces);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, shipmentId, type, goodsReceipt, filename, contentType, byteSize, source, parseStatus, relevance, supersededBy, downloadable, pageRange, dataAvailable, createdAt, updatedAt, replaces);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ReplaceDocument201Response {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    type: ").append(toIndentedString(type)).append("\n");
    sb.append("    goodsReceipt: ").append(toIndentedString(goodsReceipt)).append("\n");
    sb.append("    filename: ").append(toIndentedString(filename)).append("\n");
    sb.append("    contentType: ").append(toIndentedString(contentType)).append("\n");
    sb.append("    byteSize: ").append(toIndentedString(byteSize)).append("\n");
    sb.append("    source: ").append(toIndentedString(source)).append("\n");
    sb.append("    parseStatus: ").append(toIndentedString(parseStatus)).append("\n");
    sb.append("    relevance: ").append(toIndentedString(relevance)).append("\n");
    sb.append("    supersededBy: ").append(toIndentedString(supersededBy)).append("\n");
    sb.append("    downloadable: ").append(toIndentedString(downloadable)).append("\n");
    sb.append("    pageRange: ").append(toIndentedString(pageRange)).append("\n");
    sb.append("    dataAvailable: ").append(toIndentedString(dataAvailable)).append("\n");
    sb.append("    createdAt: ").append(toIndentedString(createdAt)).append("\n");
    sb.append("    updatedAt: ").append(toIndentedString(updatedAt)).append("\n");
    sb.append("    replaces: ").append(toIndentedString(replaces)).append("\n");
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

    // add `type` to the URL query string
    if (getType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stype%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getType()))));
    }

    // add `goods_receipt` to the URL query string
    if (getGoodsReceipt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgoods_receipt%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGoodsReceipt()))));
    }

    // add `filename` to the URL query string
    if (getFilename() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sfilename%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFilename()))));
    }

    // add `content_type` to the URL query string
    if (getContentType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontent_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContentType()))));
    }

    // add `byte_size` to the URL query string
    if (getByteSize() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbyte_size%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getByteSize()))));
    }

    // add `source` to the URL query string
    if (getSource() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssource%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSource()))));
    }

    // add `parse_status` to the URL query string
    if (getParseStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sparse_status%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getParseStatus()))));
    }

    // add `relevance` to the URL query string
    if (getRelevance() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%srelevance%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getRelevance()))));
    }

    // add `superseded_by` to the URL query string
    if (getSupersededBy() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssuperseded_by%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupersededBy()))));
    }

    // add `downloadable` to the URL query string
    if (getDownloadable() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdownloadable%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDownloadable()))));
    }

    // add `page_range` to the URL query string
    if (getPageRange() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spage_range%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPageRange()))));
    }

    // add `data_available` to the URL query string
    if (getDataAvailable() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdata_available%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDataAvailable()))));
    }

    // add `created_at` to the URL query string
    if (getCreatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%screated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCreatedAt()))));
    }

    // add `updated_at` to the URL query string
    if (getUpdatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%supdated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUpdatedAt()))));
    }

    // add `replaces` to the URL query string
    if (getReplaces() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreplaces%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReplaces()))));
    }

    return joiner.toString();
  }
}

