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
import java.util.Arrays;
import org.openapitools.jackson.nullable.JsonNullable;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.openapitools.jackson.nullable.JsonNullable;
import java.util.NoSuchElementException;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One error.
 */
@JsonPropertyOrder({
  ReportErpImportFailedRequestErrorsInner.JSON_PROPERTY_CODE,
  ReportErpImportFailedRequestErrorsInner.JSON_PROPERTY_MESSAGE,
  ReportErpImportFailedRequestErrorsInner.JSON_PROPERTY_PACKING_LINE_ID,
  ReportErpImportFailedRequestErrorsInner.JSON_PROPERTY_GROUP_ID,
  ReportErpImportFailedRequestErrorsInner.JSON_PROPERTY_ARTICLE_CODE,
  ReportErpImportFailedRequestErrorsInner.JSON_PROPERTY_SUB_ARTICLE_CODE
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ReportErpImportFailedRequestErrorsInner {
  /**
   * What kind of error it is. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; are the ones a person resolves by mapping the line to a sub-article. &#x60;unknown_company&#x60; is for the buying company, when the ERP holds several and cannot tell which one the shipment is for.
   */
  public enum CodeEnum {
    UNKNOWN_ARTICLE(String.valueOf("unknown_article")),
    
    UNKNOWN_SUB_ARTICLE(String.valueOf("unknown_sub_article")),
    
    UNKNOWN_SUPPLIER(String.valueOf("unknown_supplier")),
    
    UNKNOWN_COMPANY(String.valueOf("unknown_company")),
    
    INVALID_VALUE(String.valueOf("invalid_value")),
    
    OTHER(String.valueOf("other")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    CodeEnum(String value) {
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
    public static CodeEnum fromValue(String value) {
      for (CodeEnum b : CodeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_CODE = "code";
  @jakarta.annotation.Nonnull
  private CodeEnum code;

  public static final String JSON_PROPERTY_MESSAGE = "message";
  @jakarta.annotation.Nonnull
  private String message;

  public static final String JSON_PROPERTY_PACKING_LINE_ID = "packing_line_id";
  private JsonNullable<String> packingLineId = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_GROUP_ID = "group_id";
  private JsonNullable<String> groupId = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_ARTICLE_CODE = "article_code";
  private JsonNullable<String> articleCode = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_SUB_ARTICLE_CODE = "sub_article_code";
  private JsonNullable<String> subArticleCode = JsonNullable.<String>undefined();

  public ReportErpImportFailedRequestErrorsInner() { 
  }

  public ReportErpImportFailedRequestErrorsInner code(@jakarta.annotation.Nonnull CodeEnum code) {
    this.code = code;
    return this;
  }

  /**
   * What kind of error it is. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; are the ones a person resolves by mapping the line to a sub-article. &#x60;unknown_company&#x60; is for the buying company, when the ERP holds several and cannot tell which one the shipment is for.
   * @return code
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CODE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public CodeEnum getCode() {
    return code;
  }


  @JsonProperty(value = JSON_PROPERTY_CODE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCode(@jakarta.annotation.Nonnull CodeEnum code) {
    this.code = code;
  }


  public ReportErpImportFailedRequestErrorsInner message(@jakarta.annotation.Nonnull String message) {
    this.message = message;
    return this;
  }

  /**
   * The error in the ERP&#39;s own words, up to 500 characters. Shown to people as it is.
   * @return message
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_MESSAGE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getMessage() {
    return message;
  }


  @JsonProperty(value = JSON_PROPERTY_MESSAGE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMessage(@jakarta.annotation.Nonnull String message) {
    this.message = message;
  }


  public ReportErpImportFailedRequestErrorsInner packingLineId(@jakarta.annotation.Nullable String packingLineId) {
    this.packingLineId = JsonNullable.<String>of(packingLineId);
    return this;
  }

  /**
   * The pallet line the error is about, a &#x60;packing_line_id&#x60; of this shipment&#39;s &#x60;get_erp_consignment&#x60;. Leave it out, or send null, for an error about the whole shipment.
   * @return packingLineId
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getPackingLineId() {
        return packingLineId.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_PACKING_LINE_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getPackingLineId_JsonNullable() {
    return packingLineId;
  }
  
  @JsonProperty(JSON_PROPERTY_PACKING_LINE_ID)
  public void setPackingLineId_JsonNullable(JsonNullable<String> packingLineId) {
    this.packingLineId = packingLineId;
  }

  public void setPackingLineId(@jakarta.annotation.Nullable String packingLineId) {
    this.packingLineId = JsonNullable.<String>of(packingLineId);
  }


  public ReportErpImportFailedRequestErrorsInner groupId(@jakarta.annotation.Nullable String groupId) {
    this.groupId = JsonNullable.<String>of(groupId);
    return this;
  }

  /**
   * A &#x60;group_id&#x60; of this shipment&#39;s grouped &#x60;get_erp_consignment&#x60;, instead of a &#x60;packing_line_id&#x60;: the error is recorded on every line of the group. Not with a &#x60;packing_line_id&#x60; (a 400).
   * @return groupId
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getGroupId() {
        return groupId.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_GROUP_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getGroupId_JsonNullable() {
    return groupId;
  }
  
  @JsonProperty(JSON_PROPERTY_GROUP_ID)
  public void setGroupId_JsonNullable(JsonNullable<String> groupId) {
    this.groupId = groupId;
  }

  public void setGroupId(@jakarta.annotation.Nullable String groupId) {
    this.groupId = JsonNullable.<String>of(groupId);
  }


  public ReportErpImportFailedRequestErrorsInner articleCode(@jakarta.annotation.Nullable String articleCode) {
    this.articleCode = JsonNullable.<String>of(articleCode);
    return this;
  }

  /**
   * The article code the ERP received for this line, the &#x60;article_code&#x60; of the &#x60;get_erp_consignment&#x60; it read. Optional, and only used for &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60;: with it, Trackberry knows what was refused and clears the error once the catalogue gives the line other codes. Without it, Trackberry assumes the codes the line has when the report arrives.
   * @return articleCode
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getArticleCode() {
        return articleCode.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ARTICLE_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getArticleCode_JsonNullable() {
    return articleCode;
  }
  
  @JsonProperty(JSON_PROPERTY_ARTICLE_CODE)
  public void setArticleCode_JsonNullable(JsonNullable<String> articleCode) {
    this.articleCode = articleCode;
  }

  public void setArticleCode(@jakarta.annotation.Nullable String articleCode) {
    this.articleCode = JsonNullable.<String>of(articleCode);
  }


  public ReportErpImportFailedRequestErrorsInner subArticleCode(@jakarta.annotation.Nullable String subArticleCode) {
    this.subArticleCode = JsonNullable.<String>of(subArticleCode);
    return this;
  }

  /**
   * The sub-article code the ERP received for this line, the &#x60;sub_article_code&#x60; of the &#x60;get_erp_consignment&#x60; it read. Optional; see &#x60;article_code&#x60;. Send both, null where the line had none.
   * @return subArticleCode
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getSubArticleCode() {
        return subArticleCode.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_SUB_ARTICLE_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getSubArticleCode_JsonNullable() {
    return subArticleCode;
  }
  
  @JsonProperty(JSON_PROPERTY_SUB_ARTICLE_CODE)
  public void setSubArticleCode_JsonNullable(JsonNullable<String> subArticleCode) {
    this.subArticleCode = subArticleCode;
  }

  public void setSubArticleCode(@jakarta.annotation.Nullable String subArticleCode) {
    this.subArticleCode = JsonNullable.<String>of(subArticleCode);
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
  public ReportErpImportFailedRequestErrorsInner putAdditionalProperty(String key, Object value) {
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
   * Return true if this report_erp_import_failed_request_errors_inner object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ReportErpImportFailedRequestErrorsInner reportErpImportFailedRequestErrorsInner = (ReportErpImportFailedRequestErrorsInner) o;
    return Objects.equals(this.code, reportErpImportFailedRequestErrorsInner.code) &&
        Objects.equals(this.message, reportErpImportFailedRequestErrorsInner.message) &&
        equalsNullable(this.packingLineId, reportErpImportFailedRequestErrorsInner.packingLineId) &&
        equalsNullable(this.groupId, reportErpImportFailedRequestErrorsInner.groupId) &&
        equalsNullable(this.articleCode, reportErpImportFailedRequestErrorsInner.articleCode) &&
        equalsNullable(this.subArticleCode, reportErpImportFailedRequestErrorsInner.subArticleCode)&&
        Objects.equals(this.additionalProperties, reportErpImportFailedRequestErrorsInner.additionalProperties);
  }

  private static <T> boolean equalsNullable(JsonNullable<T> a, JsonNullable<T> b) {
    return a == b || (a != null && b != null && a.isPresent() && b.isPresent() && Objects.deepEquals(a.get(), b.get()));
  }

  @Override
  public int hashCode() {
    return Objects.hash(code, message, hashCodeNullable(packingLineId), hashCodeNullable(groupId), hashCodeNullable(articleCode), hashCodeNullable(subArticleCode), additionalProperties);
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
    sb.append("class ReportErpImportFailedRequestErrorsInner {\n");
    sb.append("    code: ").append(toIndentedString(code)).append("\n");
    sb.append("    message: ").append(toIndentedString(message)).append("\n");
    sb.append("    packingLineId: ").append(toIndentedString(packingLineId)).append("\n");
    sb.append("    groupId: ").append(toIndentedString(groupId)).append("\n");
    sb.append("    articleCode: ").append(toIndentedString(articleCode)).append("\n");
    sb.append("    subArticleCode: ").append(toIndentedString(subArticleCode)).append("\n");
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

    // add `code` to the URL query string
    if (getCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scode%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCode()))));
    }

    // add `message` to the URL query string
    if (getMessage() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smessage%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMessage()))));
    }

    // add `packing_line_id` to the URL query string
    if (getPackingLineId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spacking_line_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPackingLineId()))));
    }

    // add `group_id` to the URL query string
    if (getGroupId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sgroup_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getGroupId()))));
    }

    // add `article_code` to the URL query string
    if (getArticleCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarticle_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArticleCode()))));
    }

    // add `sub_article_code` to the URL query string
    if (getSubArticleCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssub_article_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSubArticleCode()))));
    }

    return joiner.toString();
  }
}

