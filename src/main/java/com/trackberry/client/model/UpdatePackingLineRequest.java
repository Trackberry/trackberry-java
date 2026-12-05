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
import java.util.Arrays;
import org.openapitools.jackson.nullable.JsonNullable;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.openapitools.jackson.nullable.JsonNullable;
import java.util.NoSuchElementException;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * The fields to change; the ones left out keep their value. Send at least one.
 */
@JsonPropertyOrder({
  UpdatePackingLineRequest.JSON_PROPERTY_VARIETY,
  UpdatePackingLineRequest.JSON_PROPERTY_CALIBRE,
  UpdatePackingLineRequest.JSON_PROPERTY_QUALITY_CATEGORY,
  UpdatePackingLineRequest.JSON_PROPERTY_GGN,
  UpdatePackingLineRequest.JSON_PROPERTY_LABEL,
  UpdatePackingLineRequest.JSON_PROPERTY_PACK_FORMAT,
  UpdatePackingLineRequest.JSON_PROPERTY_COMMENT,
  UpdatePackingLineRequest.JSON_PROPERTY_BOX_COUNT,
  UpdatePackingLineRequest.JSON_PROPERTY_BOX_WEIGHT_KG
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class UpdatePackingLineRequest {
  public static final String JSON_PROPERTY_VARIETY = "variety";
  private JsonNullable<String> variety = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_CALIBRE = "calibre";
  private JsonNullable<String> calibre = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_QUALITY_CATEGORY = "quality_category";
  private JsonNullable<String> qualityCategory = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_GGN = "ggn";
  private JsonNullable<String> ggn = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_LABEL = "label";
  private JsonNullable<String> label = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_PACK_FORMAT = "pack_format";
  private JsonNullable<String> packFormat = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_COMMENT = "comment";
  private JsonNullable<String> comment = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_BOX_COUNT = "box_count";
  @jakarta.annotation.Nullable
  private Integer boxCount;

  public static final String JSON_PROPERTY_BOX_WEIGHT_KG = "box_weight_kg";
  @jakarta.annotation.Nullable
  private BigDecimal boxWeightKg;

  public UpdatePackingLineRequest() { 
  }

  public UpdatePackingLineRequest variety(@jakarta.annotation.Nullable String variety) {
    this.variety = JsonNullable.<String>of(variety);
    return this;
  }

  /**
   * The variety or cultivar.
   * @return variety
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getVariety() {
        return variety.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_VARIETY, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getVariety_JsonNullable() {
    return variety;
  }
  
  @JsonProperty(JSON_PROPERTY_VARIETY)
  public void setVariety_JsonNullable(JsonNullable<String> variety) {
    this.variety = variety;
  }

  public void setVariety(@jakarta.annotation.Nullable String variety) {
    this.variety = JsonNullable.<String>of(variety);
  }


  public UpdatePackingLineRequest calibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = JsonNullable.<String>of(calibre);
    return this;
  }

  /**
   * The size grade of the produce.
   * @return calibre
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getCalibre() {
        return calibre.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_CALIBRE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getCalibre_JsonNullable() {
    return calibre;
  }
  
  @JsonProperty(JSON_PROPERTY_CALIBRE)
  public void setCalibre_JsonNullable(JsonNullable<String> calibre) {
    this.calibre = calibre;
  }

  public void setCalibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = JsonNullable.<String>of(calibre);
  }


  public UpdatePackingLineRequest qualityCategory(@jakarta.annotation.Nullable String qualityCategory) {
    this.qualityCategory = JsonNullable.<String>of(qualityCategory);
    return this;
  }

  /**
   * The quality class, such as &#x60;Class I&#x60;.
   * @return qualityCategory
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getQualityCategory() {
        return qualityCategory.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_QUALITY_CATEGORY, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getQualityCategory_JsonNullable() {
    return qualityCategory;
  }
  
  @JsonProperty(JSON_PROPERTY_QUALITY_CATEGORY)
  public void setQualityCategory_JsonNullable(JsonNullable<String> qualityCategory) {
    this.qualityCategory = qualityCategory;
  }

  public void setQualityCategory(@jakarta.annotation.Nullable String qualityCategory) {
    this.qualityCategory = JsonNullable.<String>of(qualityCategory);
  }


  public UpdatePackingLineRequest ggn(@jakarta.annotation.Nullable String ggn) {
    this.ggn = JsonNullable.<String>of(ggn);
    return this;
  }

  /**
   * The producer&#39;s GLOBALG.A.P. Number, 13 digits.
   * @return ggn
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getGgn() {
        return ggn.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_GGN, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getGgn_JsonNullable() {
    return ggn;
  }
  
  @JsonProperty(JSON_PROPERTY_GGN)
  public void setGgn_JsonNullable(JsonNullable<String> ggn) {
    this.ggn = ggn;
  }

  public void setGgn(@jakarta.annotation.Nullable String ggn) {
    this.ggn = JsonNullable.<String>of(ggn);
  }


  public UpdatePackingLineRequest label(@jakarta.annotation.Nullable String label) {
    this.label = JsonNullable.<String>of(label);
    return this;
  }

  /**
   * The brand printed on the packaging.
   * @return label
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getLabel() {
        return label.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_LABEL, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getLabel_JsonNullable() {
    return label;
  }
  
  @JsonProperty(JSON_PROPERTY_LABEL)
  public void setLabel_JsonNullable(JsonNullable<String> label) {
    this.label = label;
  }

  public void setLabel(@jakarta.annotation.Nullable String label) {
    this.label = JsonNullable.<String>of(label);
  }


  public UpdatePackingLineRequest packFormat(@jakarta.annotation.Nullable String packFormat) {
    this.packFormat = JsonNullable.<String>of(packFormat);
    return this;
  }

  /**
   * How the produce is packed, for example a carton size.
   * @return packFormat
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getPackFormat() {
        return packFormat.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_PACK_FORMAT, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getPackFormat_JsonNullable() {
    return packFormat;
  }
  
  @JsonProperty(JSON_PROPERTY_PACK_FORMAT)
  public void setPackFormat_JsonNullable(JsonNullable<String> packFormat) {
    this.packFormat = packFormat;
  }

  public void setPackFormat(@jakarta.annotation.Nullable String packFormat) {
    this.packFormat = JsonNullable.<String>of(packFormat);
  }


  public UpdatePackingLineRequest comment(@jakarta.annotation.Nullable String comment) {
    this.comment = JsonNullable.<String>of(comment);
    return this;
  }

  /**
   * A remark on the line, such as &#x60;soft, sell first&#x60;.
   * @return comment
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getComment() {
        return comment.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_COMMENT, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getComment_JsonNullable() {
    return comment;
  }
  
  @JsonProperty(JSON_PROPERTY_COMMENT)
  public void setComment_JsonNullable(JsonNullable<String> comment) {
    this.comment = comment;
  }

  public void setComment(@jakarta.annotation.Nullable String comment) {
    this.comment = JsonNullable.<String>of(comment);
  }


  public UpdatePackingLineRequest boxCount(@jakarta.annotation.Nullable Integer boxCount) {
    this.boxCount = boxCount;
    return this;
  }

  /**
   * The number of boxes on the line.
   * minimum: 0
   * @return boxCount
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BOX_COUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public Integer getBoxCount() {
    return boxCount;
  }


  @JsonProperty(value = JSON_PROPERTY_BOX_COUNT, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public void setBoxCount(@jakarta.annotation.Nullable Integer boxCount) {
    this.boxCount = boxCount;
  }


  public UpdatePackingLineRequest boxWeightKg(@jakarta.annotation.Nullable BigDecimal boxWeightKg) {
    this.boxWeightKg = boxWeightKg;
    return this;
  }

  /**
   * The weight of one box in kilograms.
   * minimum: 0
   * @return boxWeightKg
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_BOX_WEIGHT_KG, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public BigDecimal getBoxWeightKg() {
    return boxWeightKg;
  }


  @JsonProperty(value = JSON_PROPERTY_BOX_WEIGHT_KG, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public void setBoxWeightKg(@jakarta.annotation.Nullable BigDecimal boxWeightKg) {
    this.boxWeightKg = boxWeightKg;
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
  public UpdatePackingLineRequest putAdditionalProperty(String key, Object value) {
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
   * Return true if this update_packing_line_request object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    UpdatePackingLineRequest updatePackingLineRequest = (UpdatePackingLineRequest) o;
    return equalsNullable(this.variety, updatePackingLineRequest.variety) &&
        equalsNullable(this.calibre, updatePackingLineRequest.calibre) &&
        equalsNullable(this.qualityCategory, updatePackingLineRequest.qualityCategory) &&
        equalsNullable(this.ggn, updatePackingLineRequest.ggn) &&
        equalsNullable(this.label, updatePackingLineRequest.label) &&
        equalsNullable(this.packFormat, updatePackingLineRequest.packFormat) &&
        equalsNullable(this.comment, updatePackingLineRequest.comment) &&
        Objects.equals(this.boxCount, updatePackingLineRequest.boxCount) &&
        Objects.equals(this.boxWeightKg, updatePackingLineRequest.boxWeightKg)&&
        Objects.equals(this.additionalProperties, updatePackingLineRequest.additionalProperties);
  }

  private static <T> boolean equalsNullable(JsonNullable<T> a, JsonNullable<T> b) {
    return a == b || (a != null && b != null && a.isPresent() && b.isPresent() && Objects.deepEquals(a.get(), b.get()));
  }

  @Override
  public int hashCode() {
    return Objects.hash(hashCodeNullable(variety), hashCodeNullable(calibre), hashCodeNullable(qualityCategory), hashCodeNullable(ggn), hashCodeNullable(label), hashCodeNullable(packFormat), hashCodeNullable(comment), boxCount, boxWeightKg, additionalProperties);
  }

  private static <T> int hashCodeNullable(JsonNullable<T> a) {
    if (a == null) {
      return 1;
    }
    return a.isPresent() ? Arrays.deepHashCode(new Object[]{a.get()}) : 31;
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class UpdatePackingLineRequest {\n");
    sb.append("    variety: ").append(toIndentedString(variety)).append("\n");
    sb.append("    calibre: ").append(toIndentedString(calibre)).append("\n");
    sb.append("    qualityCategory: ").append(toIndentedString(qualityCategory)).append("\n");
    sb.append("    ggn: ").append(toIndentedString(ggn)).append("\n");
    sb.append("    label: ").append(toIndentedString(label)).append("\n");
    sb.append("    packFormat: ").append(toIndentedString(packFormat)).append("\n");
    sb.append("    comment: ").append(toIndentedString(comment)).append("\n");
    sb.append("    boxCount: ").append(toIndentedString(boxCount)).append("\n");
    sb.append("    boxWeightKg: ").append(toIndentedString(boxWeightKg)).append("\n");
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

    // add `ggn` to the URL query string
    if (getGgn() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sggn%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGgn()))));
    }

    // add `label` to the URL query string
    if (getLabel() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slabel%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLabel()))));
    }

    // add `pack_format` to the URL query string
    if (getPackFormat() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spack_format%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPackFormat()))));
    }

    // add `comment` to the URL query string
    if (getComment() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scomment%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getComment()))));
    }

    // add `box_count` to the URL query string
    if (getBoxCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbox_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBoxCount()))));
    }

    // add `box_weight_kg` to the URL query string
    if (getBoxWeightKg() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sbox_weight_kg%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getBoxWeightKg()))));
    }

    return joiner.toString();
  }
}

