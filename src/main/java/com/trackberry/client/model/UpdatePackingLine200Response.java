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
import com.trackberry.client.model.FieldChange;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * UpdatePackingLine200Response
 */
@JsonPropertyOrder({
  UpdatePackingLine200Response.JSON_PROPERTY_OBJECT,
  UpdatePackingLine200Response.JSON_PROPERTY_ID,
  UpdatePackingLine200Response.JSON_PROPERTY_LINE_INDEX,
  UpdatePackingLine200Response.JSON_PROPERTY_PRODUCE_NAME,
  UpdatePackingLine200Response.JSON_PROPERTY_PRODUCE_TYPE,
  UpdatePackingLine200Response.JSON_PROPERTY_VARIETY,
  UpdatePackingLine200Response.JSON_PROPERTY_CALIBRE,
  UpdatePackingLine200Response.JSON_PROPERTY_QUALITY_CATEGORY,
  UpdatePackingLine200Response.JSON_PROPERTY_PACK_FORMAT,
  UpdatePackingLine200Response.JSON_PROPERTY_LABEL,
  UpdatePackingLine200Response.JSON_PROPERTY_GGN,
  UpdatePackingLine200Response.JSON_PROPERTY_COMMENT,
  UpdatePackingLine200Response.JSON_PROPERTY_BOX_COUNT,
  UpdatePackingLine200Response.JSON_PROPERTY_PREALLOCATED_BOXES,
  UpdatePackingLine200Response.JSON_PROPERTY_BOX_WEIGHT_KG,
  UpdatePackingLine200Response.JSON_PROPERTY_NET_WEIGHT_KG,
  UpdatePackingLine200Response.JSON_PROPERTY_GROSS_WEIGHT_KG,
  UpdatePackingLine200Response.JSON_PROPERTY_MIXED_PALLET,
  UpdatePackingLine200Response.JSON_PROPERTY_MIXED_PALLET_LABEL,
  UpdatePackingLine200Response.JSON_PROPERTY_CHANGES
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class UpdatePackingLine200Response {
  /**
   * Always &#x60;packing_line&#x60;.
   */
  public enum ObjectEnum {
    PACKING_LINE(String.valueOf("packing_line")),
    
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

  public static final String JSON_PROPERTY_LINE_INDEX = "line_index";
  @jakarta.annotation.Nullable
  private Integer lineIndex;

  public static final String JSON_PROPERTY_PRODUCE_NAME = "produce_name";
  @jakarta.annotation.Nullable
  private String produceName;

  public static final String JSON_PROPERTY_PRODUCE_TYPE = "produce_type";
  @jakarta.annotation.Nullable
  private String produceType;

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

  public static final String JSON_PROPERTY_LABEL = "label";
  @jakarta.annotation.Nullable
  private String label;

  public static final String JSON_PROPERTY_GGN = "ggn";
  @jakarta.annotation.Nullable
  private String ggn;

  public static final String JSON_PROPERTY_COMMENT = "comment";
  @jakarta.annotation.Nullable
  private String comment;

  public static final String JSON_PROPERTY_BOX_COUNT = "box_count";
  @jakarta.annotation.Nullable
  private Integer boxCount;

  public static final String JSON_PROPERTY_PREALLOCATED_BOXES = "preallocated_boxes";
  @jakarta.annotation.Nonnull
  private Integer preallocatedBoxes;

  public static final String JSON_PROPERTY_BOX_WEIGHT_KG = "box_weight_kg";
  @jakarta.annotation.Nullable
  private BigDecimal boxWeightKg;

  public static final String JSON_PROPERTY_NET_WEIGHT_KG = "net_weight_kg";
  @jakarta.annotation.Nullable
  private BigDecimal netWeightKg;

  public static final String JSON_PROPERTY_GROSS_WEIGHT_KG = "gross_weight_kg";
  @jakarta.annotation.Nullable
  private BigDecimal grossWeightKg;

  public static final String JSON_PROPERTY_MIXED_PALLET = "mixed_pallet";
  @jakarta.annotation.Nonnull
  private Boolean mixedPallet;

  public static final String JSON_PROPERTY_MIXED_PALLET_LABEL = "mixed_pallet_label";
  @jakarta.annotation.Nullable
  private String mixedPalletLabel;

  public static final String JSON_PROPERTY_CHANGES = "changes";
  @jakarta.annotation.Nonnull
  private List<FieldChange> changes = new ArrayList<>();

  public UpdatePackingLine200Response() { 
  }

  public UpdatePackingLine200Response _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;packing_line&#x60;.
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


  public UpdatePackingLine200Response id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The line id.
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


  public UpdatePackingLine200Response lineIndex(@jakarta.annotation.Nullable Integer lineIndex) {
    this.lineIndex = lineIndex;
    return this;
  }

  /**
   * The line&#39;s position in the packing list, used to order lines.
   * @return lineIndex
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LINE_INDEX, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getLineIndex() {
    return lineIndex;
  }


  @JsonProperty(value = JSON_PROPERTY_LINE_INDEX, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLineIndex(@jakarta.annotation.Nullable Integer lineIndex) {
    this.lineIndex = lineIndex;
  }


  public UpdatePackingLine200Response produceName(@jakarta.annotation.Nullable String produceName) {
    this.produceName = produceName;
    return this;
  }

  /**
   * The produce, normalized (for example &#x60;Grapes&#x60;).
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


  public UpdatePackingLine200Response produceType(@jakarta.annotation.Nullable String produceType) {
    this.produceType = produceType;
    return this;
  }

  /**
   * How the produce was grown, as written on the packing list. Lines marked organic (any letter case) make the shipment &#x60;organic&#x60;.
   * @return produceType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PRODUCE_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getProduceType() {
    return produceType;
  }


  @JsonProperty(value = JSON_PROPERTY_PRODUCE_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setProduceType(@jakarta.annotation.Nullable String produceType) {
    this.produceType = produceType;
  }


  public UpdatePackingLine200Response variety(@jakarta.annotation.Nullable String variety) {
    this.variety = variety;
    return this;
  }

  /**
   * The variety or cultivar.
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


  public UpdatePackingLine200Response calibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = calibre;
    return this;
  }

  /**
   * The size grade of the produce.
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


  public UpdatePackingLine200Response qualityCategory(@jakarta.annotation.Nullable String qualityCategory) {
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


  public UpdatePackingLine200Response packFormat(@jakarta.annotation.Nullable String packFormat) {
    this.packFormat = packFormat;
    return this;
  }

  /**
   * How the produce is packed, for example a carton size.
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


  public UpdatePackingLine200Response label(@jakarta.annotation.Nullable String label) {
    this.label = label;
    return this;
  }

  /**
   * The brand or label printed on the packaging, in the spelling of the organization&#39;s brand list when that knows it.
   * @return label
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LABEL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getLabel() {
    return label;
  }


  @JsonProperty(value = JSON_PROPERTY_LABEL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLabel(@jakarta.annotation.Nullable String label) {
    this.label = label;
  }


  public UpdatePackingLine200Response ggn(@jakarta.annotation.Nullable String ggn) {
    this.ggn = ggn;
    return this;
  }

  /**
   * The GLOBALG.A.P. Number (GGN) of the producer, when stated.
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


  public UpdatePackingLine200Response comment(@jakarta.annotation.Nullable String comment) {
    this.comment = comment;
    return this;
  }

  /**
   * Remarks the packing list gives for this line, as written, often about how it is packed or labelled.
   * @return comment
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_COMMENT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getComment() {
    return comment;
  }


  @JsonProperty(value = JSON_PROPERTY_COMMENT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setComment(@jakarta.annotation.Nullable String comment) {
    this.comment = comment;
  }


  public UpdatePackingLine200Response boxCount(@jakarta.annotation.Nullable Integer boxCount) {
    this.boxCount = boxCount;
    return this;
  }

  /**
   * Number of boxes on this line.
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


  public UpdatePackingLine200Response preallocatedBoxes(@jakarta.annotation.Nonnull Integer preallocatedBoxes) {
    this.preallocatedBoxes = preallocatedBoxes;
    return this;
  }

  /**
   * Boxes of this line already set aside for customers, the sum of its pre-allocations. &#x60;box_count&#x60; minus this is what is still free. 0 when there are none.
   * @return preallocatedBoxes
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PREALLOCATED_BOXES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getPreallocatedBoxes() {
    return preallocatedBoxes;
  }


  @JsonProperty(value = JSON_PROPERTY_PREALLOCATED_BOXES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPreallocatedBoxes(@jakarta.annotation.Nonnull Integer preallocatedBoxes) {
    this.preallocatedBoxes = preallocatedBoxes;
  }


  public UpdatePackingLine200Response boxWeightKg(@jakarta.annotation.Nullable BigDecimal boxWeightKg) {
    this.boxWeightKg = boxWeightKg;
    return this;
  }

  /**
   * Net weight of one box in kilograms.
   * @return boxWeightKg
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BOX_WEIGHT_KG, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getBoxWeightKg() {
    return boxWeightKg;
  }


  @JsonProperty(value = JSON_PROPERTY_BOX_WEIGHT_KG, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setBoxWeightKg(@jakarta.annotation.Nullable BigDecimal boxWeightKg) {
    this.boxWeightKg = boxWeightKg;
  }


  public UpdatePackingLine200Response netWeightKg(@jakarta.annotation.Nullable BigDecimal netWeightKg) {
    this.netWeightKg = netWeightKg;
    return this;
  }

  /**
   * Net weight of the whole line in kilograms.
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


  public UpdatePackingLine200Response grossWeightKg(@jakarta.annotation.Nullable BigDecimal grossWeightKg) {
    this.grossWeightKg = grossWeightKg;
    return this;
  }

  /**
   * Gross weight of the whole line in kilograms, packaging included.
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


  public UpdatePackingLine200Response mixedPallet(@jakarta.annotation.Nonnull Boolean mixedPallet) {
    this.mixedPallet = mixedPallet;
    return this;
  }

  /**
   * Whether the line&#39;s pallet is mixed: it carries lines that differ in an attribute the organization keeps lines apart by (by default any of the ERP article, produce, variety, calibre, quality category, pack format, brand, GGN and organic status). The same on every line of the pallet. Lines that differ only in their boxes or weights do not make a pallet mixed, and a pallet with no number is never mixed.
   * @return mixedPallet
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_MIXED_PALLET, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getMixedPallet() {
    return mixedPallet;
  }


  @JsonProperty(value = JSON_PROPERTY_MIXED_PALLET, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMixedPallet(@jakarta.annotation.Nonnull Boolean mixedPallet) {
    this.mixedPallet = mixedPallet;
  }


  public UpdatePackingLine200Response mixedPalletLabel(@jakarta.annotation.Nullable String mixedPalletLabel) {
    this.mixedPalletLabel = mixedPalletLabel;
    return this;
  }

  /**
   * What the organization calls this mixed pallet, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;, from the pattern in its settings: a running number that stays with the pallet when the packing list is corrected, the pallet&#39;s own number, and what differs between its lines. Null when the organization labels none or the pallet is not mixed.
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


  public UpdatePackingLine200Response changes(@jakarta.annotation.Nonnull List<FieldChange> changes) {
    this.changes = changes;
    return this;
  }

  public UpdatePackingLine200Response addChangesItem(FieldChange changesItem) {
    if (this.changes == null) {
      this.changes = new ArrayList<>();
    }
    this.changes.add(changesItem);
    return this;
  }

  /**
   * Each field that changed, with the value it had and the one it has now. Net weight appears when box weight or box count moved it. Empty when nothing changed.
   * @return changes
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CHANGES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<FieldChange> getChanges() {
    return changes;
  }


  @JsonProperty(value = JSON_PROPERTY_CHANGES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChanges(@jakarta.annotation.Nonnull List<FieldChange> changes) {
    this.changes = changes;
  }


  /**
   * Return true if this update_packing_line_200_response object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    UpdatePackingLine200Response updatePackingLine200Response = (UpdatePackingLine200Response) o;
    return Objects.equals(this._object, updatePackingLine200Response._object) &&
        Objects.equals(this.id, updatePackingLine200Response.id) &&
        Objects.equals(this.lineIndex, updatePackingLine200Response.lineIndex) &&
        Objects.equals(this.produceName, updatePackingLine200Response.produceName) &&
        Objects.equals(this.produceType, updatePackingLine200Response.produceType) &&
        Objects.equals(this.variety, updatePackingLine200Response.variety) &&
        Objects.equals(this.calibre, updatePackingLine200Response.calibre) &&
        Objects.equals(this.qualityCategory, updatePackingLine200Response.qualityCategory) &&
        Objects.equals(this.packFormat, updatePackingLine200Response.packFormat) &&
        Objects.equals(this.label, updatePackingLine200Response.label) &&
        Objects.equals(this.ggn, updatePackingLine200Response.ggn) &&
        Objects.equals(this.comment, updatePackingLine200Response.comment) &&
        Objects.equals(this.boxCount, updatePackingLine200Response.boxCount) &&
        Objects.equals(this.preallocatedBoxes, updatePackingLine200Response.preallocatedBoxes) &&
        Objects.equals(this.boxWeightKg, updatePackingLine200Response.boxWeightKg) &&
        Objects.equals(this.netWeightKg, updatePackingLine200Response.netWeightKg) &&
        Objects.equals(this.grossWeightKg, updatePackingLine200Response.grossWeightKg) &&
        Objects.equals(this.mixedPallet, updatePackingLine200Response.mixedPallet) &&
        Objects.equals(this.mixedPalletLabel, updatePackingLine200Response.mixedPalletLabel) &&
        Objects.equals(this.changes, updatePackingLine200Response.changes);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, lineIndex, produceName, produceType, variety, calibre, qualityCategory, packFormat, label, ggn, comment, boxCount, preallocatedBoxes, boxWeightKg, netWeightKg, grossWeightKg, mixedPallet, mixedPalletLabel, changes);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class UpdatePackingLine200Response {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    lineIndex: ").append(toIndentedString(lineIndex)).append("\n");
    sb.append("    produceName: ").append(toIndentedString(produceName)).append("\n");
    sb.append("    produceType: ").append(toIndentedString(produceType)).append("\n");
    sb.append("    variety: ").append(toIndentedString(variety)).append("\n");
    sb.append("    calibre: ").append(toIndentedString(calibre)).append("\n");
    sb.append("    qualityCategory: ").append(toIndentedString(qualityCategory)).append("\n");
    sb.append("    packFormat: ").append(toIndentedString(packFormat)).append("\n");
    sb.append("    label: ").append(toIndentedString(label)).append("\n");
    sb.append("    ggn: ").append(toIndentedString(ggn)).append("\n");
    sb.append("    comment: ").append(toIndentedString(comment)).append("\n");
    sb.append("    boxCount: ").append(toIndentedString(boxCount)).append("\n");
    sb.append("    preallocatedBoxes: ").append(toIndentedString(preallocatedBoxes)).append("\n");
    sb.append("    boxWeightKg: ").append(toIndentedString(boxWeightKg)).append("\n");
    sb.append("    netWeightKg: ").append(toIndentedString(netWeightKg)).append("\n");
    sb.append("    grossWeightKg: ").append(toIndentedString(grossWeightKg)).append("\n");
    sb.append("    mixedPallet: ").append(toIndentedString(mixedPallet)).append("\n");
    sb.append("    mixedPalletLabel: ").append(toIndentedString(mixedPalletLabel)).append("\n");
    sb.append("    changes: ").append(toIndentedString(changes)).append("\n");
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

    // add `line_index` to the URL query string
    if (getLineIndex() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sline_index%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLineIndex()))));
    }

    // add `produce_name` to the URL query string
    if (getProduceName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sproduce_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getProduceName()))));
    }

    // add `produce_type` to the URL query string
    if (getProduceType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sproduce_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getProduceType()))));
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

    // add `label` to the URL query string
    if (getLabel() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slabel%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLabel()))));
    }

    // add `ggn` to the URL query string
    if (getGgn() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sggn%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGgn()))));
    }

    // add `comment` to the URL query string
    if (getComment() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scomment%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getComment()))));
    }

    // add `box_count` to the URL query string
    if (getBoxCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbox_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBoxCount()))));
    }

    // add `preallocated_boxes` to the URL query string
    if (getPreallocatedBoxes() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spreallocated_boxes%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPreallocatedBoxes()))));
    }

    // add `box_weight_kg` to the URL query string
    if (getBoxWeightKg() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbox_weight_kg%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBoxWeightKg()))));
    }

    // add `net_weight_kg` to the URL query string
    if (getNetWeightKg() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snet_weight_kg%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNetWeightKg()))));
    }

    // add `gross_weight_kg` to the URL query string
    if (getGrossWeightKg() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgross_weight_kg%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGrossWeightKg()))));
    }

    // add `mixed_pallet` to the URL query string
    if (getMixedPallet() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smixed_pallet%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMixedPallet()))));
    }

    // add `mixed_pallet_label` to the URL query string
    if (getMixedPalletLabel() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smixed_pallet_label%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMixedPalletLabel()))));
    }

    // add `changes` to the URL query string
    if (getChanges() != null) {
      for (int i = 0; i < getChanges().size(); i++) {
        if (getChanges().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%schanges%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getChanges().get(i)))));
        }
      }
    }

    return joiner.toString();
  }
}

