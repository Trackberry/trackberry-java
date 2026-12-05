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
 * PurchaseOrderLinesInner
 */
@JsonPropertyOrder({
  PurchaseOrderLinesInner.JSON_PROPERTY_ID,
  PurchaseOrderLinesInner.JSON_PROPERTY_LINE_NUMBER,
  PurchaseOrderLinesInner.JSON_PROPERTY_PRODUCT_ID,
  PurchaseOrderLinesInner.JSON_PROPERTY_ARTICLE_CODE,
  PurchaseOrderLinesInner.JSON_PROPERTY_SUPPLIER_REFERENCE,
  PurchaseOrderLinesInner.JSON_PROPERTY_DESCRIPTION,
  PurchaseOrderLinesInner.JSON_PROPERTY_QUANTITY_ORDERED,
  PurchaseOrderLinesInner.JSON_PROPERTY_QUANTITY_RECEIVED,
  PurchaseOrderLinesInner.JSON_PROPERTY_QUANTITY_REMAINING,
  PurchaseOrderLinesInner.JSON_PROPERTY_QUANTITY_INVOICED,
  PurchaseOrderLinesInner.JSON_PROPERTY_QUANTITY_PACKED,
  PurchaseOrderLinesInner.JSON_PROPERTY_UNIT_PRICE,
  PurchaseOrderLinesInner.JSON_PROPERTY_CURRENCY,
  PurchaseOrderLinesInner.JSON_PROPERTY_EXPECTED_ON,
  PurchaseOrderLinesInner.JSON_PROPERTY_STATUS,
  PurchaseOrderLinesInner.JSON_PROPERTY_CLOSED_AT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class PurchaseOrderLinesInner {
  public static final String JSON_PROPERTY_ID = "id";
  @jakarta.annotation.Nonnull
  private String id;

  public static final String JSON_PROPERTY_LINE_NUMBER = "line_number";
  @jakarta.annotation.Nullable
  private String lineNumber;

  public static final String JSON_PROPERTY_PRODUCT_ID = "product_id";
  @jakarta.annotation.Nullable
  private String productId;

  public static final String JSON_PROPERTY_ARTICLE_CODE = "article_code";
  @jakarta.annotation.Nullable
  private String articleCode;

  public static final String JSON_PROPERTY_SUPPLIER_REFERENCE = "supplier_reference";
  @jakarta.annotation.Nullable
  private String supplierReference;

  public static final String JSON_PROPERTY_DESCRIPTION = "description";
  @jakarta.annotation.Nullable
  private String description;

  public static final String JSON_PROPERTY_QUANTITY_ORDERED = "quantity_ordered";
  @jakarta.annotation.Nullable
  private BigDecimal quantityOrdered;

  public static final String JSON_PROPERTY_QUANTITY_RECEIVED = "quantity_received";
  @jakarta.annotation.Nullable
  private BigDecimal quantityReceived;

  public static final String JSON_PROPERTY_QUANTITY_REMAINING = "quantity_remaining";
  @jakarta.annotation.Nullable
  private BigDecimal quantityRemaining;

  public static final String JSON_PROPERTY_QUANTITY_INVOICED = "quantity_invoiced";
  @jakarta.annotation.Nonnull
  private BigDecimal quantityInvoiced;

  public static final String JSON_PROPERTY_QUANTITY_PACKED = "quantity_packed";
  @jakarta.annotation.Nonnull
  private BigDecimal quantityPacked;

  public static final String JSON_PROPERTY_UNIT_PRICE = "unit_price";
  @jakarta.annotation.Nullable
  private BigDecimal unitPrice;

  public static final String JSON_PROPERTY_CURRENCY = "currency";
  @jakarta.annotation.Nullable
  private String currency;

  public static final String JSON_PROPERTY_EXPECTED_ON = "expected_on";
  @jakarta.annotation.Nullable
  private LocalDate expectedOn;

  /**
   * &#x60;open&#x60; while the latest ERP export still carries the line, &#x60;closed&#x60; once it no longer does.
   */
  public enum StatusEnum {
    OPEN(String.valueOf("open")),
    
    CLOSED(String.valueOf("closed")),
    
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

  public static final String JSON_PROPERTY_CLOSED_AT = "closed_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime closedAt;

  public PurchaseOrderLinesInner() { 
  }

  public PurchaseOrderLinesInner id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The order line id.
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


  public PurchaseOrderLinesInner lineNumber(@jakarta.annotation.Nullable String lineNumber) {
    this.lineNumber = lineNumber;
    return this;
  }

  /**
   * The line&#39;s number within the order, as the ERP prints it.
   * @return lineNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LINE_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getLineNumber() {
    return lineNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_LINE_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLineNumber(@jakarta.annotation.Nullable String lineNumber) {
    this.lineNumber = lineNumber;
  }


  public PurchaseOrderLinesInner productId(@jakarta.annotation.Nullable String productId) {
    this.productId = productId;
    return this;
  }

  /**
   * The product ordered. Null while the ERP&#39;s article code is not one in the catalogue.
   * @return productId
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PRODUCT_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getProductId() {
    return productId;
  }


  @JsonProperty(value = JSON_PROPERTY_PRODUCT_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setProductId(@jakarta.annotation.Nullable String productId) {
    this.productId = productId;
  }


  public PurchaseOrderLinesInner articleCode(@jakarta.annotation.Nullable String articleCode) {
    this.articleCode = articleCode;
    return this;
  }

  /**
   * The article code the ERP export gave for the line.
   * @return articleCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ARTICLE_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getArticleCode() {
    return articleCode;
  }


  @JsonProperty(value = JSON_PROPERTY_ARTICLE_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setArticleCode(@jakarta.annotation.Nullable String articleCode) {
    this.articleCode = articleCode;
  }


  public PurchaseOrderLinesInner supplierReference(@jakarta.annotation.Nullable String supplierReference) {
    this.supplierReference = supplierReference;
    return this;
  }

  /**
   * The supplier&#39;s own code for the article, when the export carried one.
   * @return supplierReference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSupplierReference() {
    return supplierReference;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupplierReference(@jakarta.annotation.Nullable String supplierReference) {
    this.supplierReference = supplierReference;
  }


  public PurchaseOrderLinesInner description(@jakarta.annotation.Nullable String description) {
    this.description = description;
    return this;
  }

  /**
   * The line&#39;s description from the ERP.
   * @return description
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DESCRIPTION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getDescription() {
    return description;
  }


  @JsonProperty(value = JSON_PROPERTY_DESCRIPTION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDescription(@jakarta.annotation.Nullable String description) {
    this.description = description;
  }


  public PurchaseOrderLinesInner quantityOrdered(@jakarta.annotation.Nullable BigDecimal quantityOrdered) {
    this.quantityOrdered = quantityOrdered;
    return this;
  }

  /**
   * How much was ordered, in the ERP&#39;s unit. Null when the export did not say.
   * @return quantityOrdered
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_QUANTITY_ORDERED, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getQuantityOrdered() {
    return quantityOrdered;
  }


  @JsonProperty(value = JSON_PROPERTY_QUANTITY_ORDERED, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setQuantityOrdered(@jakarta.annotation.Nullable BigDecimal quantityOrdered) {
    this.quantityOrdered = quantityOrdered;
  }


  public PurchaseOrderLinesInner quantityReceived(@jakarta.annotation.Nullable BigDecimal quantityReceived) {
    this.quantityReceived = quantityReceived;
    return this;
  }

  /**
   * How much the ERP says has been received so far. Null when the export did not say.
   * @return quantityReceived
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_QUANTITY_RECEIVED, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getQuantityReceived() {
    return quantityReceived;
  }


  @JsonProperty(value = JSON_PROPERTY_QUANTITY_RECEIVED, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setQuantityReceived(@jakarta.annotation.Nullable BigDecimal quantityReceived) {
    this.quantityReceived = quantityReceived;
  }


  public PurchaseOrderLinesInner quantityRemaining(@jakarta.annotation.Nullable BigDecimal quantityRemaining) {
    this.quantityRemaining = quantityRemaining;
    return this;
  }

  /**
   * How much is still to arrive according to the ERP: ordered minus received, never below zero. Null when the order quantity is unknown.
   * @return quantityRemaining
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_QUANTITY_REMAINING, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getQuantityRemaining() {
    return quantityRemaining;
  }


  @JsonProperty(value = JSON_PROPERTY_QUANTITY_REMAINING, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setQuantityRemaining(@jakarta.annotation.Nullable BigDecimal quantityRemaining) {
    this.quantityRemaining = quantityRemaining;
  }


  public PurchaseOrderLinesInner quantityInvoiced(@jakarta.annotation.Nonnull BigDecimal quantityInvoiced) {
    this.quantityInvoiced = quantityInvoiced;
    return this;
  }

  /**
   * How much supplier invoices on shipments have billed against this line so far, in the ERP&#39;s unit (the invoice quantity times the matched supplier reference&#39;s conversion factor). Zero when no invoice has been matched to the line.
   * @return quantityInvoiced
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_QUANTITY_INVOICED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getQuantityInvoiced() {
    return quantityInvoiced;
  }


  @JsonProperty(value = JSON_PROPERTY_QUANTITY_INVOICED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setQuantityInvoiced(@jakarta.annotation.Nonnull BigDecimal quantityInvoiced) {
    this.quantityInvoiced = quantityInvoiced;
  }


  public PurchaseOrderLinesInner quantityPacked(@jakarta.annotation.Nonnull BigDecimal quantityPacked) {
    this.quantityPacked = quantityPacked;
    return this;
  }

  /**
   * How many pieces the current packing lists of shipments list against this line. Zero when none has.
   * @return quantityPacked
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_QUANTITY_PACKED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getQuantityPacked() {
    return quantityPacked;
  }


  @JsonProperty(value = JSON_PROPERTY_QUANTITY_PACKED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setQuantityPacked(@jakarta.annotation.Nonnull BigDecimal quantityPacked) {
    this.quantityPacked = quantityPacked;
  }


  public PurchaseOrderLinesInner unitPrice(@jakarta.annotation.Nullable BigDecimal unitPrice) {
    this.unitPrice = unitPrice;
    return this;
  }

  /**
   * The ordered unit price. Null when the export gave none.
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


  public PurchaseOrderLinesInner currency(@jakarta.annotation.Nullable String currency) {
    this.currency = currency;
    return this;
  }

  /**
   * The three-letter currency code of the price. Null when none was given.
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


  public PurchaseOrderLinesInner expectedOn(@jakarta.annotation.Nullable LocalDate expectedOn) {
    this.expectedOn = expectedOn;
    return this;
  }

  /**
   * The date the ERP expects the goods. Null when it gave none.
   * @return expectedOn
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_EXPECTED_ON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getExpectedOn() {
    return expectedOn;
  }


  @JsonProperty(value = JSON_PROPERTY_EXPECTED_ON, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setExpectedOn(@jakarta.annotation.Nullable LocalDate expectedOn) {
    this.expectedOn = expectedOn;
  }


  public PurchaseOrderLinesInner status(@jakarta.annotation.Nonnull StatusEnum status) {
    this.status = status;
    return this;
  }

  /**
   * &#x60;open&#x60; while the latest ERP export still carries the line, &#x60;closed&#x60; once it no longer does.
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


  public PurchaseOrderLinesInner closedAt(@jakarta.annotation.Nullable OffsetDateTime closedAt) {
    this.closedAt = closedAt;
    return this;
  }

  /**
   * When the line stopped being in the ERP export. Null for an open line.
   * @return closedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CLOSED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getClosedAt() {
    return closedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_CLOSED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setClosedAt(@jakarta.annotation.Nullable OffsetDateTime closedAt) {
    this.closedAt = closedAt;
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
  public PurchaseOrderLinesInner putAdditionalProperty(String key, Object value) {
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
   * Return true if this PurchaseOrder_lines_inner object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    PurchaseOrderLinesInner purchaseOrderLinesInner = (PurchaseOrderLinesInner) o;
    return Objects.equals(this.id, purchaseOrderLinesInner.id) &&
        Objects.equals(this.lineNumber, purchaseOrderLinesInner.lineNumber) &&
        Objects.equals(this.productId, purchaseOrderLinesInner.productId) &&
        Objects.equals(this.articleCode, purchaseOrderLinesInner.articleCode) &&
        Objects.equals(this.supplierReference, purchaseOrderLinesInner.supplierReference) &&
        Objects.equals(this.description, purchaseOrderLinesInner.description) &&
        Objects.equals(this.quantityOrdered, purchaseOrderLinesInner.quantityOrdered) &&
        Objects.equals(this.quantityReceived, purchaseOrderLinesInner.quantityReceived) &&
        Objects.equals(this.quantityRemaining, purchaseOrderLinesInner.quantityRemaining) &&
        Objects.equals(this.quantityInvoiced, purchaseOrderLinesInner.quantityInvoiced) &&
        Objects.equals(this.quantityPacked, purchaseOrderLinesInner.quantityPacked) &&
        Objects.equals(this.unitPrice, purchaseOrderLinesInner.unitPrice) &&
        Objects.equals(this.currency, purchaseOrderLinesInner.currency) &&
        Objects.equals(this.expectedOn, purchaseOrderLinesInner.expectedOn) &&
        Objects.equals(this.status, purchaseOrderLinesInner.status) &&
        Objects.equals(this.closedAt, purchaseOrderLinesInner.closedAt)&&
        Objects.equals(this.additionalProperties, purchaseOrderLinesInner.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, lineNumber, productId, articleCode, supplierReference, description, quantityOrdered, quantityReceived, quantityRemaining, quantityInvoiced, quantityPacked, unitPrice, currency, expectedOn, status, closedAt, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class PurchaseOrderLinesInner {\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    lineNumber: ").append(toIndentedString(lineNumber)).append("\n");
    sb.append("    productId: ").append(toIndentedString(productId)).append("\n");
    sb.append("    articleCode: ").append(toIndentedString(articleCode)).append("\n");
    sb.append("    supplierReference: ").append(toIndentedString(supplierReference)).append("\n");
    sb.append("    description: ").append(toIndentedString(description)).append("\n");
    sb.append("    quantityOrdered: ").append(toIndentedString(quantityOrdered)).append("\n");
    sb.append("    quantityReceived: ").append(toIndentedString(quantityReceived)).append("\n");
    sb.append("    quantityRemaining: ").append(toIndentedString(quantityRemaining)).append("\n");
    sb.append("    quantityInvoiced: ").append(toIndentedString(quantityInvoiced)).append("\n");
    sb.append("    quantityPacked: ").append(toIndentedString(quantityPacked)).append("\n");
    sb.append("    unitPrice: ").append(toIndentedString(unitPrice)).append("\n");
    sb.append("    currency: ").append(toIndentedString(currency)).append("\n");
    sb.append("    expectedOn: ").append(toIndentedString(expectedOn)).append("\n");
    sb.append("    status: ").append(toIndentedString(status)).append("\n");
    sb.append("    closedAt: ").append(toIndentedString(closedAt)).append("\n");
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

    // add `line_number` to the URL query string
    if (getLineNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sline_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLineNumber()))));
    }

    // add `product_id` to the URL query string
    if (getProductId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sproduct_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getProductId()))));
    }

    // add `article_code` to the URL query string
    if (getArticleCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarticle_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArticleCode()))));
    }

    // add `supplier_reference` to the URL query string
    if (getSupplierReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupplierReference()))));
    }

    // add `description` to the URL query string
    if (getDescription() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdescription%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDescription()))));
    }

    // add `quantity_ordered` to the URL query string
    if (getQuantityOrdered() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%squantity_ordered%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getQuantityOrdered()))));
    }

    // add `quantity_received` to the URL query string
    if (getQuantityReceived() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%squantity_received%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getQuantityReceived()))));
    }

    // add `quantity_remaining` to the URL query string
    if (getQuantityRemaining() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%squantity_remaining%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getQuantityRemaining()))));
    }

    // add `quantity_invoiced` to the URL query string
    if (getQuantityInvoiced() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%squantity_invoiced%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getQuantityInvoiced()))));
    }

    // add `quantity_packed` to the URL query string
    if (getQuantityPacked() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%squantity_packed%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getQuantityPacked()))));
    }

    // add `unit_price` to the URL query string
    if (getUnitPrice() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sunit_price%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUnitPrice()))));
    }

    // add `currency` to the URL query string
    if (getCurrency() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scurrency%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCurrency()))));
    }

    // add `expected_on` to the URL query string
    if (getExpectedOn() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sexpected_on%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getExpectedOn()))));
    }

    // add `status` to the URL query string
    if (getStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstatus%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStatus()))));
    }

    // add `closed_at` to the URL query string
    if (getClosedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sclosed_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getClosedAt()))));
    }

    return joiner.toString();
  }
}

