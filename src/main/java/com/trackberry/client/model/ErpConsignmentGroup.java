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
import com.trackberry.client.model.ErpImportError;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One group of identical pallet lines in the grouped view: the lines that share the container and every attribute the organization chose to keep lines apart, and whose pallets each hold the same number of their boxes. By default that is every attribute the ERP reads (ERP article and sub-article, produce, variety, calibre, quality category, pack format, brand, GGN, organic status, origin); an organization can leave some out, so that lines differing only in those are one group, or add the pallet, so that a group never spans two pallets. An attribute left out is the value the group&#39;s lines share, and null when they differ. Lines of pallets with different &#x60;mixed_pallet_label&#x60;s are never one group. Lines with different prices (&#x60;unit_price&#x60;, &#x60;price_unit&#x60;, &#x60;currency&#x60;, &#x60;price_per_box&#x60;) are never one group either, whatever the organization chose; the same price merges. &#x60;box_count&#x60; is always &#x60;pallet_count&#x60; times &#x60;pallet_box_count&#x60;: pallets of the same goods with different numbers of boxes are separate groups. A mixed pallet, whose lines fall into several groups, counts as one pallet in each of them, with its share of the boxes in each.
 */
@JsonPropertyOrder({
  ErpConsignmentGroup.JSON_PROPERTY_OBJECT,
  ErpConsignmentGroup.JSON_PROPERTY_GROUP_ID,
  ErpConsignmentGroup.JSON_PROPERTY_CONTAINER_ID,
  ErpConsignmentGroup.JSON_PROPERTY_CONTAINER_NUMBER,
  ErpConsignmentGroup.JSON_PROPERTY_ARTICLE_CODE,
  ErpConsignmentGroup.JSON_PROPERTY_SUB_ARTICLE_CODE,
  ErpConsignmentGroup.JSON_PROPERTY_ARTICLE_DESCRIPTION,
  ErpConsignmentGroup.JSON_PROPERTY_PRODUCE_NAME,
  ErpConsignmentGroup.JSON_PROPERTY_VARIETY,
  ErpConsignmentGroup.JSON_PROPERTY_CALIBRE,
  ErpConsignmentGroup.JSON_PROPERTY_QUALITY_CATEGORY,
  ErpConsignmentGroup.JSON_PROPERTY_PACK_FORMAT,
  ErpConsignmentGroup.JSON_PROPERTY_BRAND,
  ErpConsignmentGroup.JSON_PROPERTY_GGN,
  ErpConsignmentGroup.JSON_PROPERTY_ORGANIC,
  ErpConsignmentGroup.JSON_PROPERTY_ORIGIN_COUNTRY,
  ErpConsignmentGroup.JSON_PROPERTY_ORIGIN_COUNTRY_NAME,
  ErpConsignmentGroup.JSON_PROPERTY_UNIT_PRICE,
  ErpConsignmentGroup.JSON_PROPERTY_PRICE_UNIT,
  ErpConsignmentGroup.JSON_PROPERTY_CURRENCY,
  ErpConsignmentGroup.JSON_PROPERTY_PRICE_PER_BOX,
  ErpConsignmentGroup.JSON_PROPERTY_PALLET_COUNT,
  ErpConsignmentGroup.JSON_PROPERTY_PALLET_BOX_COUNT,
  ErpConsignmentGroup.JSON_PROPERTY_BOX_COUNT,
  ErpConsignmentGroup.JSON_PROPERTY_NET_WEIGHT_KG,
  ErpConsignmentGroup.JSON_PROPERTY_GROSS_WEIGHT_KG,
  ErpConsignmentGroup.JSON_PROPERTY_LINE_TOTAL,
  ErpConsignmentGroup.JSON_PROPERTY_MIXED_PALLET_COUNT,
  ErpConsignmentGroup.JSON_PROPERTY_MIXED_PALLET_LABEL,
  ErpConsignmentGroup.JSON_PROPERTY_PALLET_IDS,
  ErpConsignmentGroup.JSON_PROPERTY_PACKING_LINE_IDS,
  ErpConsignmentGroup.JSON_PROPERTY_IMPORT_ERRORS
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ErpConsignmentGroup {
  /**
   * Always &#x60;erp_consignment_group&#x60;.
   */
  public enum ObjectEnum {
    ERP_CONSIGNMENT_GROUP(String.valueOf("erp_consignment_group")),
    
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

  public static final String JSON_PROPERTY_GROUP_ID = "group_id";
  @jakarta.annotation.Nonnull
  private String groupId;

  public static final String JSON_PROPERTY_CONTAINER_ID = "container_id";
  @jakarta.annotation.Nullable
  private String containerId;

  public static final String JSON_PROPERTY_CONTAINER_NUMBER = "container_number";
  @jakarta.annotation.Nullable
  private String containerNumber;

  public static final String JSON_PROPERTY_ARTICLE_CODE = "article_code";
  @jakarta.annotation.Nullable
  private String articleCode;

  public static final String JSON_PROPERTY_SUB_ARTICLE_CODE = "sub_article_code";
  @jakarta.annotation.Nullable
  private String subArticleCode;

  public static final String JSON_PROPERTY_ARTICLE_DESCRIPTION = "article_description";
  @jakarta.annotation.Nullable
  private String articleDescription;

  public static final String JSON_PROPERTY_PRODUCE_NAME = "produce_name";
  @jakarta.annotation.Nullable
  private String produceName;

  public static final String JSON_PROPERTY_VARIETY = "variety";
  @jakarta.annotation.Nullable
  private String variety;

  public static final String JSON_PROPERTY_CALIBRE = "calibre";
  @jakarta.annotation.Nullable
  private String calibre;

  public static final String JSON_PROPERTY_QUALITY_CATEGORY = "quality_category";
  @jakarta.annotation.Nullable
  private String qualityCategory;

  public static final String JSON_PROPERTY_PACK_FORMAT = "pack_format";
  @jakarta.annotation.Nullable
  private String packFormat;

  public static final String JSON_PROPERTY_BRAND = "brand";
  @jakarta.annotation.Nullable
  private String brand;

  public static final String JSON_PROPERTY_GGN = "ggn";
  @jakarta.annotation.Nullable
  private String ggn;

  public static final String JSON_PROPERTY_ORGANIC = "organic";
  @jakarta.annotation.Nullable
  private Boolean organic;

  public static final String JSON_PROPERTY_ORIGIN_COUNTRY = "origin_country";
  @jakarta.annotation.Nullable
  private String originCountry;

  public static final String JSON_PROPERTY_ORIGIN_COUNTRY_NAME = "origin_country_name";
  @jakarta.annotation.Nullable
  private String originCountryName;

  public static final String JSON_PROPERTY_UNIT_PRICE = "unit_price";
  @jakarta.annotation.Nullable
  private BigDecimal unitPrice;

  /**
   * What &#x60;unit_price&#x60; is per. Null when &#x60;unit_price&#x60; is.
   */
  public enum PriceUnitEnum {
    BOX(String.valueOf("box")),
    
    KG(String.valueOf("kg")),
    
    LB(String.valueOf("lb")),
    
    PIECE(String.valueOf("piece")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    PriceUnitEnum(String value) {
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
    public static PriceUnitEnum fromValue(String value) {
      for (PriceUnitEnum b : PriceUnitEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_PRICE_UNIT = "price_unit";
  @jakarta.annotation.Nullable
  private PriceUnitEnum priceUnit;

  public static final String JSON_PROPERTY_CURRENCY = "currency";
  @jakarta.annotation.Nullable
  private String currency;

  public static final String JSON_PROPERTY_PRICE_PER_BOX = "price_per_box";
  @jakarta.annotation.Nullable
  private BigDecimal pricePerBox;

  public static final String JSON_PROPERTY_PALLET_COUNT = "pallet_count";
  @jakarta.annotation.Nonnull
  private Integer palletCount;

  public static final String JSON_PROPERTY_PALLET_BOX_COUNT = "pallet_box_count";
  @jakarta.annotation.Nullable
  private Integer palletBoxCount;

  public static final String JSON_PROPERTY_BOX_COUNT = "box_count";
  @jakarta.annotation.Nullable
  private Integer boxCount;

  public static final String JSON_PROPERTY_NET_WEIGHT_KG = "net_weight_kg";
  @jakarta.annotation.Nullable
  private BigDecimal netWeightKg;

  public static final String JSON_PROPERTY_GROSS_WEIGHT_KG = "gross_weight_kg";
  @jakarta.annotation.Nullable
  private BigDecimal grossWeightKg;

  public static final String JSON_PROPERTY_LINE_TOTAL = "line_total";
  @jakarta.annotation.Nullable
  private BigDecimal lineTotal;

  public static final String JSON_PROPERTY_MIXED_PALLET_COUNT = "mixed_pallet_count";
  @jakarta.annotation.Nonnull
  private Integer mixedPalletCount;

  public static final String JSON_PROPERTY_MIXED_PALLET_LABEL = "mixed_pallet_label";
  @jakarta.annotation.Nullable
  private String mixedPalletLabel;

  public static final String JSON_PROPERTY_PALLET_IDS = "pallet_ids";
  @jakarta.annotation.Nonnull
  private List<String> palletIds = new ArrayList<>();

  public static final String JSON_PROPERTY_PACKING_LINE_IDS = "packing_line_ids";
  @jakarta.annotation.Nonnull
  private List<String> packingLineIds = new ArrayList<>();

  public static final String JSON_PROPERTY_IMPORT_ERRORS = "import_errors";
  @jakarta.annotation.Nonnull
  private List<ErpImportError> importErrors = new ArrayList<>();

  public ErpConsignmentGroup() { 
  }

  public ErpConsignmentGroup _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;erp_consignment_group&#x60;.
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


  public ErpConsignmentGroup groupId(@jakarta.annotation.Nonnull String groupId) {
    this.groupId = groupId;
    return this;
  }

  /**
   * The group&#39;s id, derived from the shipment, the attributes that keep the group&#39;s lines apart and its boxes per pallet, never from the pallets in it (unless the organization keeps each pallet apart, or labels its mixed pallets: the pallet, or the label, is then part of it): reading the same figures again gives the same id, and a pallet added to or taken from the group changes its counts, not its id. Another attribute or another number of boxes per pallet is another group. Send it as &#x60;group_id&#x60; to &#x60;report_erp_import_failed&#x60; to report an error on every line of the group.
   * @return groupId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_GROUP_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getGroupId() {
    return groupId;
  }


  @JsonProperty(value = JSON_PROPERTY_GROUP_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGroupId(@jakarta.annotation.Nonnull String groupId) {
    this.groupId = groupId;
  }


  public ErpConsignmentGroup containerId(@jakarta.annotation.Nullable String containerId) {
    this.containerId = containerId;
    return this;
  }

  /**
   * The container the group&#39;s pallets are in. Null when they are not placed in one.
   * @return containerId
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CONTAINER_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getContainerId() {
    return containerId;
  }


  @JsonProperty(value = JSON_PROPERTY_CONTAINER_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setContainerId(@jakarta.annotation.Nullable String containerId) {
    this.containerId = containerId;
  }


  public ErpConsignmentGroup containerNumber(@jakarta.annotation.Nullable String containerNumber) {
    this.containerNumber = containerNumber;
    return this;
  }

  /**
   * The container&#39;s number. Null when the pallets are not placed in one.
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


  public ErpConsignmentGroup articleCode(@jakarta.annotation.Nullable String articleCode) {
    this.articleCode = articleCode;
    return this;
  }

  /**
   * The ERP article number of the group&#39;s lines, as on &#x60;ErpConsignmentLine&#x60;.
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


  public ErpConsignmentGroup subArticleCode(@jakarta.annotation.Nullable String subArticleCode) {
    this.subArticleCode = subArticleCode;
    return this;
  }

  /**
   * The ERP sub-article number of the group&#39;s lines, as on &#x60;ErpConsignmentLine&#x60;.
   * @return subArticleCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUB_ARTICLE_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSubArticleCode() {
    return subArticleCode;
  }


  @JsonProperty(value = JSON_PROPERTY_SUB_ARTICLE_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSubArticleCode(@jakarta.annotation.Nullable String subArticleCode) {
    this.subArticleCode = subArticleCode;
  }


  public ErpConsignmentGroup articleDescription(@jakarta.annotation.Nullable String articleDescription) {
    this.articleDescription = articleDescription;
    return this;
  }

  /**
   * The description of that article. Null when &#x60;article_code&#x60; is.
   * @return articleDescription
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ARTICLE_DESCRIPTION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getArticleDescription() {
    return articleDescription;
  }


  @JsonProperty(value = JSON_PROPERTY_ARTICLE_DESCRIPTION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setArticleDescription(@jakarta.annotation.Nullable String articleDescription) {
    this.articleDescription = articleDescription;
  }


  public ErpConsignmentGroup produceName(@jakarta.annotation.Nullable String produceName) {
    this.produceName = produceName;
    return this;
  }

  /**
   * The produce, such as &#x60;avocado&#x60;.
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


  public ErpConsignmentGroup variety(@jakarta.annotation.Nullable String variety) {
    this.variety = variety;
    return this;
  }

  /**
   * The variety, such as &#x60;Hass&#x60;.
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


  public ErpConsignmentGroup calibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = calibre;
    return this;
  }

  /**
   * The size or calibre, as the packing list writes it.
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


  public ErpConsignmentGroup qualityCategory(@jakarta.annotation.Nullable String qualityCategory) {
    this.qualityCategory = qualityCategory;
    return this;
  }

  /**
   * The quality class, such as &#x60;Class I&#x60;.
   * @return qualityCategory
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_QUALITY_CATEGORY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getQualityCategory() {
    return qualityCategory;
  }


  @JsonProperty(value = JSON_PROPERTY_QUALITY_CATEGORY, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setQualityCategory(@jakarta.annotation.Nullable String qualityCategory) {
    this.qualityCategory = qualityCategory;
  }


  public ErpConsignmentGroup packFormat(@jakarta.annotation.Nullable String packFormat) {
    this.packFormat = packFormat;
    return this;
  }

  /**
   * The pack, such as &#x60;4 kg&#x60;.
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


  public ErpConsignmentGroup brand(@jakarta.annotation.Nullable String brand) {
    this.brand = brand;
    return this;
  }

  /**
   * The brand or label printed on the box, in the spelling of the organization&#39;s brand list when that knows it, otherwise as the packing list gives it.
   * @return brand
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BRAND, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getBrand() {
    return brand;
  }


  @JsonProperty(value = JSON_PROPERTY_BRAND, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setBrand(@jakarta.annotation.Nullable String brand) {
    this.brand = brand;
  }


  public ErpConsignmentGroup ggn(@jakarta.annotation.Nullable String ggn) {
    this.ggn = ggn;
    return this;
  }

  /**
   * The GLOBALG.A.P. number of the grower.
   * @return ggn
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_GGN, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getGgn() {
    return ggn;
  }


  @JsonProperty(value = JSON_PROPERTY_GGN, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGgn(@jakarta.annotation.Nullable String ggn) {
    this.ggn = ggn;
  }


  public ErpConsignmentGroup organic(@jakarta.annotation.Nullable Boolean organic) {
    this.organic = organic;
    return this;
  }

  /**
   * Whether the group&#39;s lines are organic, as on &#x60;ErpConsignmentLine&#x60;: organic and conventional lines are never one group. Null when that is unknown.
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


  public ErpConsignmentGroup originCountry(@jakarta.annotation.Nullable String originCountry) {
    this.originCountry = originCountry;
    return this;
  }

  /**
   * The shipment&#39;s &#x60;origin_country&#x60; code, repeated on each group for a flat import.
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


  public ErpConsignmentGroup originCountryName(@jakarta.annotation.Nullable String originCountryName) {
    this.originCountryName = originCountryName;
    return this;
  }

  /**
   * The shipment&#39;s &#x60;origin_country_name&#x60;, repeated on each group for a flat import.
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


  public ErpConsignmentGroup unitPrice(@jakarta.annotation.Nullable BigDecimal unitPrice) {
    this.unitPrice = unitPrice;
    return this;
  }

  /**
   * The price of the group&#39;s lines, as on &#x60;ErpConsignmentLine&#x60;; one group has one price.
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


  public ErpConsignmentGroup priceUnit(@jakarta.annotation.Nullable PriceUnitEnum priceUnit) {
    this.priceUnit = priceUnit;
    return this;
  }

  /**
   * What &#x60;unit_price&#x60; is per. Null when &#x60;unit_price&#x60; is.
   * @return priceUnit
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PRICE_UNIT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public PriceUnitEnum getPriceUnit() {
    return priceUnit;
  }


  @JsonProperty(value = JSON_PROPERTY_PRICE_UNIT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPriceUnit(@jakarta.annotation.Nullable PriceUnitEnum priceUnit) {
    this.priceUnit = priceUnit;
  }


  public ErpConsignmentGroup currency(@jakarta.annotation.Nullable String currency) {
    this.currency = currency;
    return this;
  }

  /**
   * The currency of the prices. Null when &#x60;unit_price&#x60; is.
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


  public ErpConsignmentGroup pricePerBox(@jakarta.annotation.Nullable BigDecimal pricePerBox) {
    this.pricePerBox = pricePerBox;
    return this;
  }

  /**
   * The price of one box, as on &#x60;ErpConsignmentLine&#x60;.
   * @return pricePerBox
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PRICE_PER_BOX, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getPricePerBox() {
    return pricePerBox;
  }


  @JsonProperty(value = JSON_PROPERTY_PRICE_PER_BOX, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPricePerBox(@jakarta.annotation.Nullable BigDecimal pricePerBox) {
    this.pricePerBox = pricePerBox;
  }


  public ErpConsignmentGroup palletCount(@jakarta.annotation.Nonnull Integer palletCount) {
    this.palletCount = palletCount;
    return this;
  }

  /**
   * How many pallets the group&#39;s lines are on. A mixed pallet counts in each group it has lines in.
   * minimum: 1
   * @return palletCount
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PALLET_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getPalletCount() {
    return palletCount;
  }


  @JsonProperty(value = JSON_PROPERTY_PALLET_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPalletCount(@jakarta.annotation.Nonnull Integer palletCount) {
    this.palletCount = palletCount;
  }


  public ErpConsignmentGroup palletBoxCount(@jakarta.annotation.Nullable Integer palletBoxCount) {
    this.palletBoxCount = palletBoxCount;
    return this;
  }

  /**
   * The group&#39;s boxes on each of its pallets, the same on every one. For a pallet that holds only this group, all its boxes; for a mixed pallet, its boxes of this group. Null when a line of the group does not say how many boxes it has.
   * @return palletBoxCount
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PALLET_BOX_COUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getPalletBoxCount() {
    return palletBoxCount;
  }


  @JsonProperty(value = JSON_PROPERTY_PALLET_BOX_COUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPalletBoxCount(@jakarta.annotation.Nullable Integer palletBoxCount) {
    this.palletBoxCount = palletBoxCount;
  }


  public ErpConsignmentGroup boxCount(@jakarta.annotation.Nullable Integer boxCount) {
    this.boxCount = boxCount;
    return this;
  }

  /**
   * The group&#39;s boxes in all, &#x60;pallet_count&#x60; times &#x60;pallet_box_count&#x60;. Null when that is.
   * @return boxCount
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BOX_COUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getBoxCount() {
    return boxCount;
  }


  @JsonProperty(value = JSON_PROPERTY_BOX_COUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setBoxCount(@jakarta.annotation.Nullable Integer boxCount) {
    this.boxCount = boxCount;
  }


  public ErpConsignmentGroup netWeightKg(@jakarta.annotation.Nullable BigDecimal netWeightKg) {
    this.netWeightKg = netWeightKg;
    return this;
  }

  /**
   * The net weight of the group&#39;s lines added up, in kilograms. Null when a line has none.
   * @return netWeightKg
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_NET_WEIGHT_KG, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getNetWeightKg() {
    return netWeightKg;
  }


  @JsonProperty(value = JSON_PROPERTY_NET_WEIGHT_KG, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNetWeightKg(@jakarta.annotation.Nullable BigDecimal netWeightKg) {
    this.netWeightKg = netWeightKg;
  }


  public ErpConsignmentGroup grossWeightKg(@jakarta.annotation.Nullable BigDecimal grossWeightKg) {
    this.grossWeightKg = grossWeightKg;
    return this;
  }

  /**
   * The gross weight of the group&#39;s lines added up, in kilograms. Null when a line has none.
   * @return grossWeightKg
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_GROSS_WEIGHT_KG, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getGrossWeightKg() {
    return grossWeightKg;
  }


  @JsonProperty(value = JSON_PROPERTY_GROSS_WEIGHT_KG, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setGrossWeightKg(@jakarta.annotation.Nullable BigDecimal grossWeightKg) {
    this.grossWeightKg = grossWeightKg;
  }


  public ErpConsignmentGroup lineTotal(@jakarta.annotation.Nullable BigDecimal lineTotal) {
    this.lineTotal = lineTotal;
    return this;
  }

  /**
   * The &#x60;line_total&#x60; of the group&#39;s lines added up. Null when a line has none.
   * @return lineTotal
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LINE_TOTAL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getLineTotal() {
    return lineTotal;
  }


  @JsonProperty(value = JSON_PROPERTY_LINE_TOTAL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLineTotal(@jakarta.annotation.Nullable BigDecimal lineTotal) {
    this.lineTotal = lineTotal;
  }


  public ErpConsignmentGroup mixedPalletCount(@jakarta.annotation.Nonnull Integer mixedPalletCount) {
    this.mixedPalletCount = mixedPalletCount;
    return this;
  }

  /**
   * How many of the group&#39;s pallets are mixed (&#x60;mixed_pallet&#x60; on their lines): pallets that also have lines in another group. 0 when none is.
   * minimum: 0
   * @return mixedPalletCount
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_MIXED_PALLET_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getMixedPalletCount() {
    return mixedPalletCount;
  }


  @JsonProperty(value = JSON_PROPERTY_MIXED_PALLET_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMixedPalletCount(@jakarta.annotation.Nonnull Integer mixedPalletCount) {
    this.mixedPalletCount = mixedPalletCount;
  }


  public ErpConsignmentGroup mixedPalletLabel(@jakarta.annotation.Nullable String mixedPalletLabel) {
    this.mixedPalletLabel = mixedPalletLabel;
    return this;
  }

  /**
   * The label of the group&#39;s mixed pallets, as &#x60;mixed_pallet_label&#x60; on their lines: one group has one label, since pallets with different labels are never merged. Null when the group&#39;s pallets are not mixed or the organization labels none.
   * @return mixedPalletLabel
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_MIXED_PALLET_LABEL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getMixedPalletLabel() {
    return mixedPalletLabel;
  }


  @JsonProperty(value = JSON_PROPERTY_MIXED_PALLET_LABEL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMixedPalletLabel(@jakarta.annotation.Nullable String mixedPalletLabel) {
    this.mixedPalletLabel = mixedPalletLabel;
  }


  public ErpConsignmentGroup palletIds(@jakarta.annotation.Nonnull List<String> palletIds) {
    this.palletIds = palletIds;
    return this;
  }

  public ErpConsignmentGroup addPalletIdsItem(String palletIdsItem) {
    if (this.palletIds == null) {
      this.palletIds = new ArrayList<>();
    }
    this.palletIds.add(palletIdsItem);
    return this;
  }

  /**
   * The pallets the group is on, in the consignment&#39;s order.
   * @return palletIds
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PALLET_IDS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<String> getPalletIds() {
    return palletIds;
  }


  @JsonProperty(value = JSON_PROPERTY_PALLET_IDS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPalletIds(@jakarta.annotation.Nonnull List<String> palletIds) {
    this.palletIds = palletIds;
  }


  public ErpConsignmentGroup packingLineIds(@jakarta.annotation.Nonnull List<String> packingLineIds) {
    this.packingLineIds = packingLineIds;
    return this;
  }

  public ErpConsignmentGroup addPackingLineIdsItem(String packingLineIdsItem) {
    if (this.packingLineIds == null) {
      this.packingLineIds = new ArrayList<>();
    }
    this.packingLineIds.add(packingLineIdsItem);
    return this;
  }

  /**
   * The packing lines in the group, in the consignment&#39;s order. An import error may be reported against any of them, or against the &#x60;group_id&#x60; for all of them.
   * @return packingLineIds
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PACKING_LINE_IDS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<String> getPackingLineIds() {
    return packingLineIds;
  }


  @JsonProperty(value = JSON_PROPERTY_PACKING_LINE_IDS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPackingLineIds(@jakarta.annotation.Nonnull List<String> packingLineIds) {
    this.packingLineIds = packingLineIds;
  }


  public ErpConsignmentGroup importErrors(@jakarta.annotation.Nonnull List<ErpImportError> importErrors) {
    this.importErrors = importErrors;
    return this;
  }

  public ErpConsignmentGroup addImportErrorsItem(ErpImportError importErrorsItem) {
    if (this.importErrors == null) {
      this.importErrors = new ArrayList<>();
    }
    this.importErrors.add(importErrorsItem);
    return this;
  }

  /**
   * The open errors of the last failed import about any line of the group. Empty when there is none.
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
  public ErpConsignmentGroup putAdditionalProperty(String key, Object value) {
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
   * Return true if this ErpConsignmentGroup object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ErpConsignmentGroup erpConsignmentGroup = (ErpConsignmentGroup) o;
    return Objects.equals(this._object, erpConsignmentGroup._object) &&
        Objects.equals(this.groupId, erpConsignmentGroup.groupId) &&
        Objects.equals(this.containerId, erpConsignmentGroup.containerId) &&
        Objects.equals(this.containerNumber, erpConsignmentGroup.containerNumber) &&
        Objects.equals(this.articleCode, erpConsignmentGroup.articleCode) &&
        Objects.equals(this.subArticleCode, erpConsignmentGroup.subArticleCode) &&
        Objects.equals(this.articleDescription, erpConsignmentGroup.articleDescription) &&
        Objects.equals(this.produceName, erpConsignmentGroup.produceName) &&
        Objects.equals(this.variety, erpConsignmentGroup.variety) &&
        Objects.equals(this.calibre, erpConsignmentGroup.calibre) &&
        Objects.equals(this.qualityCategory, erpConsignmentGroup.qualityCategory) &&
        Objects.equals(this.packFormat, erpConsignmentGroup.packFormat) &&
        Objects.equals(this.brand, erpConsignmentGroup.brand) &&
        Objects.equals(this.ggn, erpConsignmentGroup.ggn) &&
        Objects.equals(this.organic, erpConsignmentGroup.organic) &&
        Objects.equals(this.originCountry, erpConsignmentGroup.originCountry) &&
        Objects.equals(this.originCountryName, erpConsignmentGroup.originCountryName) &&
        Objects.equals(this.unitPrice, erpConsignmentGroup.unitPrice) &&
        Objects.equals(this.priceUnit, erpConsignmentGroup.priceUnit) &&
        Objects.equals(this.currency, erpConsignmentGroup.currency) &&
        Objects.equals(this.pricePerBox, erpConsignmentGroup.pricePerBox) &&
        Objects.equals(this.palletCount, erpConsignmentGroup.palletCount) &&
        Objects.equals(this.palletBoxCount, erpConsignmentGroup.palletBoxCount) &&
        Objects.equals(this.boxCount, erpConsignmentGroup.boxCount) &&
        Objects.equals(this.netWeightKg, erpConsignmentGroup.netWeightKg) &&
        Objects.equals(this.grossWeightKg, erpConsignmentGroup.grossWeightKg) &&
        Objects.equals(this.lineTotal, erpConsignmentGroup.lineTotal) &&
        Objects.equals(this.mixedPalletCount, erpConsignmentGroup.mixedPalletCount) &&
        Objects.equals(this.mixedPalletLabel, erpConsignmentGroup.mixedPalletLabel) &&
        Objects.equals(this.palletIds, erpConsignmentGroup.palletIds) &&
        Objects.equals(this.packingLineIds, erpConsignmentGroup.packingLineIds) &&
        Objects.equals(this.importErrors, erpConsignmentGroup.importErrors)&&
        Objects.equals(this.additionalProperties, erpConsignmentGroup.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, groupId, containerId, containerNumber, articleCode, subArticleCode, articleDescription, produceName, variety, calibre, qualityCategory, packFormat, brand, ggn, organic, originCountry, originCountryName, unitPrice, priceUnit, currency, pricePerBox, palletCount, palletBoxCount, boxCount, netWeightKg, grossWeightKg, lineTotal, mixedPalletCount, mixedPalletLabel, palletIds, packingLineIds, importErrors, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ErpConsignmentGroup {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    groupId: ").append(toIndentedString(groupId)).append("\n");
    sb.append("    containerId: ").append(toIndentedString(containerId)).append("\n");
    sb.append("    containerNumber: ").append(toIndentedString(containerNumber)).append("\n");
    sb.append("    articleCode: ").append(toIndentedString(articleCode)).append("\n");
    sb.append("    subArticleCode: ").append(toIndentedString(subArticleCode)).append("\n");
    sb.append("    articleDescription: ").append(toIndentedString(articleDescription)).append("\n");
    sb.append("    produceName: ").append(toIndentedString(produceName)).append("\n");
    sb.append("    variety: ").append(toIndentedString(variety)).append("\n");
    sb.append("    calibre: ").append(toIndentedString(calibre)).append("\n");
    sb.append("    qualityCategory: ").append(toIndentedString(qualityCategory)).append("\n");
    sb.append("    packFormat: ").append(toIndentedString(packFormat)).append("\n");
    sb.append("    brand: ").append(toIndentedString(brand)).append("\n");
    sb.append("    ggn: ").append(toIndentedString(ggn)).append("\n");
    sb.append("    organic: ").append(toIndentedString(organic)).append("\n");
    sb.append("    originCountry: ").append(toIndentedString(originCountry)).append("\n");
    sb.append("    originCountryName: ").append(toIndentedString(originCountryName)).append("\n");
    sb.append("    unitPrice: ").append(toIndentedString(unitPrice)).append("\n");
    sb.append("    priceUnit: ").append(toIndentedString(priceUnit)).append("\n");
    sb.append("    currency: ").append(toIndentedString(currency)).append("\n");
    sb.append("    pricePerBox: ").append(toIndentedString(pricePerBox)).append("\n");
    sb.append("    palletCount: ").append(toIndentedString(palletCount)).append("\n");
    sb.append("    palletBoxCount: ").append(toIndentedString(palletBoxCount)).append("\n");
    sb.append("    boxCount: ").append(toIndentedString(boxCount)).append("\n");
    sb.append("    netWeightKg: ").append(toIndentedString(netWeightKg)).append("\n");
    sb.append("    grossWeightKg: ").append(toIndentedString(grossWeightKg)).append("\n");
    sb.append("    lineTotal: ").append(toIndentedString(lineTotal)).append("\n");
    sb.append("    mixedPalletCount: ").append(toIndentedString(mixedPalletCount)).append("\n");
    sb.append("    mixedPalletLabel: ").append(toIndentedString(mixedPalletLabel)).append("\n");
    sb.append("    palletIds: ").append(toIndentedString(palletIds)).append("\n");
    sb.append("    packingLineIds: ").append(toIndentedString(packingLineIds)).append("\n");
    sb.append("    importErrors: ").append(toIndentedString(importErrors)).append("\n");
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

    // add `group_id` to the URL query string
    if (getGroupId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgroup_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGroupId()))));
    }

    // add `container_id` to the URL query string
    if (getContainerId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontainer_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContainerId()))));
    }

    // add `container_number` to the URL query string
    if (getContainerNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontainer_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContainerNumber()))));
    }

    // add `article_code` to the URL query string
    if (getArticleCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarticle_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArticleCode()))));
    }

    // add `sub_article_code` to the URL query string
    if (getSubArticleCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssub_article_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSubArticleCode()))));
    }

    // add `article_description` to the URL query string
    if (getArticleDescription() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarticle_description%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArticleDescription()))));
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

    // add `quality_category` to the URL query string
    if (getQualityCategory() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%squality_category%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getQualityCategory()))));
    }

    // add `pack_format` to the URL query string
    if (getPackFormat() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spack_format%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPackFormat()))));
    }

    // add `brand` to the URL query string
    if (getBrand() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbrand%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBrand()))));
    }

    // add `ggn` to the URL query string
    if (getGgn() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sggn%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGgn()))));
    }

    // add `organic` to the URL query string
    if (getOrganic() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorganic%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOrganic()))));
    }

    // add `origin_country` to the URL query string
    if (getOriginCountry() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_country%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginCountry()))));
    }

    // add `origin_country_name` to the URL query string
    if (getOriginCountryName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin_country_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginCountryName()))));
    }

    // add `unit_price` to the URL query string
    if (getUnitPrice() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sunit_price%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUnitPrice()))));
    }

    // add `price_unit` to the URL query string
    if (getPriceUnit() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sprice_unit%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPriceUnit()))));
    }

    // add `currency` to the URL query string
    if (getCurrency() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scurrency%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCurrency()))));
    }

    // add `price_per_box` to the URL query string
    if (getPricePerBox() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sprice_per_box%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPricePerBox()))));
    }

    // add `pallet_count` to the URL query string
    if (getPalletCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spallet_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPalletCount()))));
    }

    // add `pallet_box_count` to the URL query string
    if (getPalletBoxCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spallet_box_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPalletBoxCount()))));
    }

    // add `box_count` to the URL query string
    if (getBoxCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbox_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBoxCount()))));
    }

    // add `net_weight_kg` to the URL query string
    if (getNetWeightKg() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snet_weight_kg%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNetWeightKg()))));
    }

    // add `gross_weight_kg` to the URL query string
    if (getGrossWeightKg() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgross_weight_kg%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGrossWeightKg()))));
    }

    // add `line_total` to the URL query string
    if (getLineTotal() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sline_total%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLineTotal()))));
    }

    // add `mixed_pallet_count` to the URL query string
    if (getMixedPalletCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smixed_pallet_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMixedPalletCount()))));
    }

    // add `mixed_pallet_label` to the URL query string
    if (getMixedPalletLabel() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smixed_pallet_label%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMixedPalletLabel()))));
    }

    // add `pallet_ids` to the URL query string
    if (getPalletIds() != null) {
      for (int i = 0; i < getPalletIds().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%spallet_ids%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getPalletIds().get(i)))));
      }
    }

    // add `packing_line_ids` to the URL query string
    if (getPackingLineIds() != null) {
      for (int i = 0; i < getPackingLineIds().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%spacking_line_ids%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getPackingLineIds().get(i)))));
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

    return joiner.toString();
  }
}

