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
import com.trackberry.client.model.ProductSupplierDescriptionsInner;
import com.trackberry.client.model.ProductSupplierReferencesInner;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One product of the organization&#39;s own catalogue (its item master, as loaded from its ERP) with what each supplier calls it. The &#x60;sku&#x60; is the ERP&#39;s item code. For an ERP that numbers a product in two levels, the product also carries both numbers and the attributes Trackberry matches pallet lines to it by.
 */
@JsonPropertyOrder({
  Product.JSON_PROPERTY_OBJECT,
  Product.JSON_PROPERTY_ID,
  Product.JSON_PROPERTY_SKU,
  Product.JSON_PROPERTY_DESCRIPTION,
  Product.JSON_PROPERTY_UNIT,
  Product.JSON_PROPERTY_ERP_ARTICLE_NUMBER,
  Product.JSON_PROPERTY_ERP_SUB_ARTICLE_NUMBER,
  Product.JSON_PROPERTY_PRODUCE,
  Product.JSON_PROPERTY_VARIETY,
  Product.JSON_PROPERTY_CALIBRE,
  Product.JSON_PROPERTY_PACK_FORMAT,
  Product.JSON_PROPERTY_ORIGIN_COUNTRY,
  Product.JSON_PROPERTY_ORGANIC,
  Product.JSON_PROPERTY_WILDCARD_ATTRIBUTES,
  Product.JSON_PROPERTY_PROPERTIES,
  Product.JSON_PROPERTY_DISCONTINUED_AT,
  Product.JSON_PROPERTY_SUPPLIER_REFERENCES,
  Product.JSON_PROPERTY_SUPPLIER_DESCRIPTIONS,
  Product.JSON_PROPERTY_CREATED_AT,
  Product.JSON_PROPERTY_UPDATED_AT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class Product {
  /**
   * Always &#x60;product&#x60;.
   */
  public enum ObjectEnum {
    PRODUCT(String.valueOf("product")),
    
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

  public static final String JSON_PROPERTY_SKU = "sku";
  @jakarta.annotation.Nonnull
  private String sku;

  public static final String JSON_PROPERTY_DESCRIPTION = "description";
  @jakarta.annotation.Nullable
  private String description;

  public static final String JSON_PROPERTY_UNIT = "unit";
  @jakarta.annotation.Nullable
  private String unit;

  public static final String JSON_PROPERTY_ERP_ARTICLE_NUMBER = "erp_article_number";
  @jakarta.annotation.Nullable
  private String erpArticleNumber;

  public static final String JSON_PROPERTY_ERP_SUB_ARTICLE_NUMBER = "erp_sub_article_number";
  @jakarta.annotation.Nullable
  private String erpSubArticleNumber;

  public static final String JSON_PROPERTY_PRODUCE = "produce";
  @jakarta.annotation.Nullable
  private String produce;

  public static final String JSON_PROPERTY_VARIETY = "variety";
  @jakarta.annotation.Nullable
  private String variety;

  public static final String JSON_PROPERTY_CALIBRE = "calibre";
  @jakarta.annotation.Nullable
  private String calibre;

  public static final String JSON_PROPERTY_PACK_FORMAT = "pack_format";
  @jakarta.annotation.Nullable
  private String packFormat;

  public static final String JSON_PROPERTY_ORIGIN_COUNTRY = "origin_country";
  @jakarta.annotation.Nullable
  private String originCountry;

  public static final String JSON_PROPERTY_ORGANIC = "organic";
  @jakarta.annotation.Nullable
  private Boolean organic;

  /**
   * Gets or Sets wildcardAttributes
   */
  public enum WildcardAttributesEnum {
    VARIETY(String.valueOf("variety")),
    
    CALIBRE(String.valueOf("calibre")),
    
    PACK_FORMAT(String.valueOf("pack_format")),
    
    ORIGIN_COUNTRY(String.valueOf("origin_country")),
    
    ORGANIC(String.valueOf("organic")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    WildcardAttributesEnum(String value) {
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
    public static WildcardAttributesEnum fromValue(String value) {
      for (WildcardAttributesEnum b : WildcardAttributesEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_WILDCARD_ATTRIBUTES = "wildcard_attributes";
  @jakarta.annotation.Nonnull
  private List<WildcardAttributesEnum> wildcardAttributes = new ArrayList<>();

  public static final String JSON_PROPERTY_PROPERTIES = "properties";
  @jakarta.annotation.Nonnull
  private Map<String, Object> properties = new HashMap<>();

  public static final String JSON_PROPERTY_DISCONTINUED_AT = "discontinued_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime discontinuedAt;

  public static final String JSON_PROPERTY_SUPPLIER_REFERENCES = "supplier_references";
  @jakarta.annotation.Nonnull
  private List<ProductSupplierReferencesInner> supplierReferences = new ArrayList<>();

  public static final String JSON_PROPERTY_SUPPLIER_DESCRIPTIONS = "supplier_descriptions";
  @jakarta.annotation.Nonnull
  private List<ProductSupplierDescriptionsInner> supplierDescriptions = new ArrayList<>();

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_UPDATED_AT = "updated_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime updatedAt;

  public Product() { 
  }

  public Product _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;product&#x60;.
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


  public Product id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The product id.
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


  public Product sku(@jakarta.annotation.Nonnull String sku) {
    this.sku = sku;
    return this;
  }

  /**
   * The organization&#39;s own item code for the product, as its ERP prints it.
   * @return sku
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SKU, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSku() {
    return sku;
  }


  @JsonProperty(value = JSON_PROPERTY_SKU, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSku(@jakarta.annotation.Nonnull String sku) {
    this.sku = sku;
  }


  public Product description(@jakarta.annotation.Nullable String description) {
    this.description = description;
    return this;
  }

  /**
   * The organization&#39;s own description of the product. Null when the ERP gave none.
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


  public Product unit(@jakarta.annotation.Nullable String unit) {
    this.unit = unit;
    return this;
  }

  /**
   * The unit the organization counts the product in, such as &#x60;box&#x60; or &#x60;kg&#x60;. Null when not set.
   * @return unit
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_UNIT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getUnit() {
    return unit;
  }


  @JsonProperty(value = JSON_PROPERTY_UNIT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUnit(@jakarta.annotation.Nullable String unit) {
    this.unit = unit;
  }


  public Product erpArticleNumber(@jakarta.annotation.Nullable String erpArticleNumber) {
    this.erpArticleNumber = erpArticleNumber;
    return this;
  }

  /**
   * The product&#39;s article number in the organization&#39;s ERP, for an ERP that numbers a product in two levels (an article and a sub-article under it). It is the &#x60;article_code&#x60; of the lines &#x60;get_erp_consignment&#x60; matches to this product. Null for a product the ERP knows by its &#x60;sku&#x60; alone.
   * @return erpArticleNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ERP_ARTICLE_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getErpArticleNumber() {
    return erpArticleNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_ERP_ARTICLE_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setErpArticleNumber(@jakarta.annotation.Nullable String erpArticleNumber) {
    this.erpArticleNumber = erpArticleNumber;
  }


  public Product erpSubArticleNumber(@jakarta.annotation.Nullable String erpSubArticleNumber) {
    this.erpSubArticleNumber = erpSubArticleNumber;
    return this;
  }

  /**
   * The product&#39;s sub-article number in the organization&#39;s ERP, the &#x60;sub_article_code&#x60; of the lines matched to it. Always set together with &#x60;erp_article_number&#x60;. A product with both is one Trackberry matches pallet lines to by the attributes below; null for any other product.
   * @return erpSubArticleNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ERP_SUB_ARTICLE_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getErpSubArticleNumber() {
    return erpSubArticleNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_ERP_SUB_ARTICLE_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setErpSubArticleNumber(@jakarta.annotation.Nullable String erpSubArticleNumber) {
    this.erpSubArticleNumber = erpSubArticleNumber;
  }


  public Product produce(@jakarta.annotation.Nullable String produce) {
    this.produce = produce;
    return this;
  }

  /**
   * What produce the product is, as the canonical English name Trackberry stores (&#x60;pear&#x60;, &#x60;grape&#x60;, &#x60;sweet potato&#x60;). Null when not set: such a product is never matched to a line by its attributes.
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


  public Product variety(@jakarta.annotation.Nullable String variety) {
    this.variety = variety;
    return this;
  }

  /**
   * The variety, as it was sent, such as &#x60;Abate Fetel&#x60;. Null when not set, which for a product with ERP numbers means any variety.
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


  public Product calibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = calibre;
    return this;
  }

  /**
   * The size or calibre, as it was sent, such as &#x60;70/75&#x60;. Null when not set, which for a product with ERP numbers means any calibre.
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


  public Product packFormat(@jakarta.annotation.Nullable String packFormat) {
    this.packFormat = packFormat;
    return this;
  }

  /**
   * The pack, as it was sent, such as &#x60;6 kg&#x60;. Null when not set, which for a product with ERP numbers means any pack.
   * @return packFormat
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PACK_FORMAT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPackFormat() {
    return packFormat;
  }


  @JsonProperty(value = JSON_PROPERTY_PACK_FORMAT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPackFormat(@jakarta.annotation.Nullable String packFormat) {
    this.packFormat = packFormat;
  }


  public Product originCountry(@jakarta.annotation.Nullable String originCountry) {
    this.originCountry = originCountry;
    return this;
  }

  /**
   * The country of origin as an ISO 3166-1 alpha-2 code, such as &#x60;AR&#x60;. Null when not set, which for a product with ERP numbers means any origin.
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


  public Product organic(@jakarta.annotation.Nullable Boolean organic) {
    this.organic = organic;
    return this;
  }

  /**
   * &#x60;true&#x60; for a product that is organic only, &#x60;false&#x60; for one that is conventional only. Null when not set, which for a product with ERP numbers means either: organic and conventional lines alike. A line whose organic status is unknown is matched only to a product with null here.
   * @return organic
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ORGANIC, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getOrganic() {
    return organic;
  }


  @JsonProperty(value = JSON_PROPERTY_ORGANIC, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOrganic(@jakarta.annotation.Nullable Boolean organic) {
    this.organic = organic;
  }


  public Product wildcardAttributes(@jakarta.annotation.Nonnull List<WildcardAttributesEnum> wildcardAttributes) {
    this.wildcardAttributes = wildcardAttributes;
    return this;
  }

  public Product addWildcardAttributesItem(WildcardAttributesEnum wildcardAttributesItem) {
    if (this.wildcardAttributes == null) {
      this.wildcardAttributes = new ArrayList<>();
    }
    this.wildcardAttributes.add(wildcardAttributesItem);
    return this;
  }

  /**
   * For a product with ERP numbers, which of &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60;, &#x60;origin_country&#x60; and &#x60;organic&#x60; are null and so match any value (for &#x60;organic&#x60;, organic and conventional lines alike). Check it after a sync: an attribute listed here by oversight makes the product match lines it is not. Empty for a product without ERP numbers. It never lists &#x60;produce&#x60;: a product with ERP numbers and no produce matches no line at all, whatever this array holds.
   * @return wildcardAttributes
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_WILDCARD_ATTRIBUTES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<WildcardAttributesEnum> getWildcardAttributes() {
    return wildcardAttributes;
  }


  @JsonProperty(value = JSON_PROPERTY_WILDCARD_ATTRIBUTES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setWildcardAttributes(@jakarta.annotation.Nonnull List<WildcardAttributesEnum> wildcardAttributes) {
    this.wildcardAttributes = wildcardAttributes;
  }


  public Product properties(@jakarta.annotation.Nonnull Map<String, Object> properties) {
    this.properties = properties;
    return this;
  }

  public Product putPropertiesItem(String key, Object propertiesItem) {
    if (this.properties == null) {
      this.properties = new HashMap<>();
    }
    this.properties.put(key, propertiesItem);
    return this;
  }

  /**
   * Whatever else the ERP export carried for the product (family, material, size and so on), keyed by the export&#39;s column names. Empty when there is nothing.
   * @return properties
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PROPERTIES, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public Map<String, Object> getProperties() {
    return properties;
  }


  @JsonProperty(value = JSON_PROPERTY_PROPERTIES, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public void setProperties(@jakarta.annotation.Nonnull Map<String, Object> properties) {
    this.properties = properties;
  }


  public Product discontinuedAt(@jakarta.annotation.Nullable OffsetDateTime discontinuedAt) {
    this.discontinuedAt = discontinuedAt;
    return this;
  }

  /**
   * When the product was flagged as no longer carried, by an ERP export that left it out or by &#x60;update_product&#x60;. Null for an active product.
   * @return discontinuedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DISCONTINUED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getDiscontinuedAt() {
    return discontinuedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_DISCONTINUED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDiscontinuedAt(@jakarta.annotation.Nullable OffsetDateTime discontinuedAt) {
    this.discontinuedAt = discontinuedAt;
  }


  public Product supplierReferences(@jakarta.annotation.Nonnull List<ProductSupplierReferencesInner> supplierReferences) {
    this.supplierReferences = supplierReferences;
    return this;
  }

  public Product addSupplierReferencesItem(ProductSupplierReferencesInner supplierReferencesItem) {
    if (this.supplierReferences == null) {
      this.supplierReferences = new ArrayList<>();
    }
    this.supplierReferences.add(supplierReferencesItem);
    return this;
  }

  /**
   * What suppliers call this product: the code printed on their documents, which Trackberry uses to match document lines to the product.
   * @return supplierReferences
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_REFERENCES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ProductSupplierReferencesInner> getSupplierReferences() {
    return supplierReferences;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_REFERENCES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupplierReferences(@jakarta.annotation.Nonnull List<ProductSupplierReferencesInner> supplierReferences) {
    this.supplierReferences = supplierReferences;
  }


  public Product supplierDescriptions(@jakarta.annotation.Nonnull List<ProductSupplierDescriptionsInner> supplierDescriptions) {
    this.supplierDescriptions = supplierDescriptions;
    return this;
  }

  public Product addSupplierDescriptionsItem(ProductSupplierDescriptionsInner supplierDescriptionsItem) {
    if (this.supplierDescriptions == null) {
      this.supplierDescriptions = new ArrayList<>();
    }
    this.supplierDescriptions.add(supplierDescriptionsItem);
    return this;
  }

  /**
   * The wordings a supplier has used on documents for this product, learned from corrections and purchase orders.
   * @return supplierDescriptions
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_DESCRIPTIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ProductSupplierDescriptionsInner> getSupplierDescriptions() {
    return supplierDescriptions;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_DESCRIPTIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupplierDescriptions(@jakarta.annotation.Nonnull List<ProductSupplierDescriptionsInner> supplierDescriptions) {
    this.supplierDescriptions = supplierDescriptions;
  }


  public Product createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When the product was added to Trackberry.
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


  public Product updatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
    return this;
  }

  /**
   * When the product last changed.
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
  public Product putAdditionalProperty(String key, Object value) {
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
   * Return true if this Product object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    Product product = (Product) o;
    return Objects.equals(this._object, product._object) &&
        Objects.equals(this.id, product.id) &&
        Objects.equals(this.sku, product.sku) &&
        Objects.equals(this.description, product.description) &&
        Objects.equals(this.unit, product.unit) &&
        Objects.equals(this.erpArticleNumber, product.erpArticleNumber) &&
        Objects.equals(this.erpSubArticleNumber, product.erpSubArticleNumber) &&
        Objects.equals(this.produce, product.produce) &&
        Objects.equals(this.variety, product.variety) &&
        Objects.equals(this.calibre, product.calibre) &&
        Objects.equals(this.packFormat, product.packFormat) &&
        Objects.equals(this.originCountry, product.originCountry) &&
        Objects.equals(this.organic, product.organic) &&
        Objects.equals(this.wildcardAttributes, product.wildcardAttributes) &&
        Objects.equals(this.properties, product.properties) &&
        Objects.equals(this.discontinuedAt, product.discontinuedAt) &&
        Objects.equals(this.supplierReferences, product.supplierReferences) &&
        Objects.equals(this.supplierDescriptions, product.supplierDescriptions) &&
        Objects.equals(this.createdAt, product.createdAt) &&
        Objects.equals(this.updatedAt, product.updatedAt)&&
        Objects.equals(this.additionalProperties, product.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, sku, description, unit, erpArticleNumber, erpSubArticleNumber, produce, variety, calibre, packFormat, originCountry, organic, wildcardAttributes, properties, discontinuedAt, supplierReferences, supplierDescriptions, createdAt, updatedAt, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class Product {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    sku: ").append(toIndentedString(sku)).append("\n");
    sb.append("    description: ").append(toIndentedString(description)).append("\n");
    sb.append("    unit: ").append(toIndentedString(unit)).append("\n");
    sb.append("    erpArticleNumber: ").append(toIndentedString(erpArticleNumber)).append("\n");
    sb.append("    erpSubArticleNumber: ").append(toIndentedString(erpSubArticleNumber)).append("\n");
    sb.append("    produce: ").append(toIndentedString(produce)).append("\n");
    sb.append("    variety: ").append(toIndentedString(variety)).append("\n");
    sb.append("    calibre: ").append(toIndentedString(calibre)).append("\n");
    sb.append("    packFormat: ").append(toIndentedString(packFormat)).append("\n");
    sb.append("    originCountry: ").append(toIndentedString(originCountry)).append("\n");
    sb.append("    organic: ").append(toIndentedString(organic)).append("\n");
    sb.append("    wildcardAttributes: ").append(toIndentedString(wildcardAttributes)).append("\n");
    sb.append("    properties: ").append(toIndentedString(properties)).append("\n");
    sb.append("    discontinuedAt: ").append(toIndentedString(discontinuedAt)).append("\n");
    sb.append("    supplierReferences: ").append(toIndentedString(supplierReferences)).append("\n");
    sb.append("    supplierDescriptions: ").append(toIndentedString(supplierDescriptions)).append("\n");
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

    // add `sku` to the URL query string
    if (getSku() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssku%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSku()))));
    }

    // add `description` to the URL query string
    if (getDescription() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdescription%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDescription()))));
    }

    // add `unit` to the URL query string
    if (getUnit() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sunit%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUnit()))));
    }

    // add `erp_article_number` to the URL query string
    if (getErpArticleNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_article_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpArticleNumber()))));
    }

    // add `erp_sub_article_number` to the URL query string
    if (getErpSubArticleNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_sub_article_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpSubArticleNumber()))));
    }

    // add `produce` to the URL query string
    if (getProduce() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sproduce%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getProduce()))));
    }

    // add `variety` to the URL query string
    if (getVariety() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svariety%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getVariety()))));
    }

    // add `calibre` to the URL query string
    if (getCalibre() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scalibre%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCalibre()))));
    }

    // add `pack_format` to the URL query string
    if (getPackFormat() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spack_format%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPackFormat()))));
    }

    // add `origin_country` to the URL query string
    if (getOriginCountry() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_country%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginCountry()))));
    }

    // add `organic` to the URL query string
    if (getOrganic() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorganic%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOrganic()))));
    }

    // add `wildcard_attributes` to the URL query string
    if (getWildcardAttributes() != null) {
      for (int i = 0; i < getWildcardAttributes().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%swildcard_attributes%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getWildcardAttributes().get(i)))));
      }
    }

    // add `properties` to the URL query string
    if (getProperties() != null) {
      for (String _key : getProperties().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sproperties%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getProperties().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getProperties().get(_key)))));
      }
    }

    // add `discontinued_at` to the URL query string
    if (getDiscontinuedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdiscontinued_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDiscontinuedAt()))));
    }

    // add `supplier_references` to the URL query string
    if (getSupplierReferences() != null) {
      for (int i = 0; i < getSupplierReferences().size(); i++) {
        if (getSupplierReferences().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier_references%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getSupplierReferences().get(i)))));
        }
      }
    }

    // add `supplier_descriptions` to the URL query string
    if (getSupplierDescriptions() != null) {
      for (int i = 0; i < getSupplierDescriptions().size(); i++) {
        if (getSupplierDescriptions().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier_descriptions%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getSupplierDescriptions().get(i)))));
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

