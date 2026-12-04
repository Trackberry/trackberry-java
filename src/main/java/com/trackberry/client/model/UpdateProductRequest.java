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
import com.trackberry.client.model.UpdateProductRequestErpArticleNumber;
import com.trackberry.client.model.UpdateProductRequestErpSubArticleNumber;
import java.util.Arrays;
import org.openapitools.jackson.nullable.JsonNullable;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.openapitools.jackson.nullable.JsonNullable;
import java.util.NoSuchElementException;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * The fields to change. At least one is required.
 */
@JsonPropertyOrder({
  UpdateProductRequest.JSON_PROPERTY_SKU,
  UpdateProductRequest.JSON_PROPERTY_DESCRIPTION,
  UpdateProductRequest.JSON_PROPERTY_UNIT,
  UpdateProductRequest.JSON_PROPERTY_ERP_ARTICLE_NUMBER,
  UpdateProductRequest.JSON_PROPERTY_ERP_SUB_ARTICLE_NUMBER,
  UpdateProductRequest.JSON_PROPERTY_PRODUCE,
  UpdateProductRequest.JSON_PROPERTY_VARIETY,
  UpdateProductRequest.JSON_PROPERTY_CALIBRE,
  UpdateProductRequest.JSON_PROPERTY_PACK_FORMAT,
  UpdateProductRequest.JSON_PROPERTY_ORIGIN_COUNTRY,
  UpdateProductRequest.JSON_PROPERTY_ORGANIC,
  UpdateProductRequest.JSON_PROPERTY_DISCONTINUED
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class UpdateProductRequest {
  public static final String JSON_PROPERTY_SKU = "sku";
  @jakarta.annotation.Nullable
  private String sku;

  public static final String JSON_PROPERTY_DESCRIPTION = "description";
  private JsonNullable<String> description = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_UNIT = "unit";
  private JsonNullable<String> unit = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_ERP_ARTICLE_NUMBER = "erp_article_number";
  private JsonNullable<UpdateProductRequestErpArticleNumber> erpArticleNumber = JsonNullable.<UpdateProductRequestErpArticleNumber>undefined();

  public static final String JSON_PROPERTY_ERP_SUB_ARTICLE_NUMBER = "erp_sub_article_number";
  private JsonNullable<UpdateProductRequestErpSubArticleNumber> erpSubArticleNumber = JsonNullable.<UpdateProductRequestErpSubArticleNumber>undefined();

  public static final String JSON_PROPERTY_PRODUCE = "produce";
  private JsonNullable<String> produce = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_VARIETY = "variety";
  private JsonNullable<String> variety = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_CALIBRE = "calibre";
  private JsonNullable<String> calibre = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_PACK_FORMAT = "pack_format";
  private JsonNullable<String> packFormat = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_ORIGIN_COUNTRY = "origin_country";
  private JsonNullable<String> originCountry = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_ORGANIC = "organic";
  private JsonNullable<Boolean> organic = JsonNullable.<Boolean>undefined();

  public static final String JSON_PROPERTY_DISCONTINUED = "discontinued";
  @jakarta.annotation.Nullable
  private Boolean discontinued;

  public UpdateProductRequest() { 
  }

  public UpdateProductRequest sku(@jakarta.annotation.Nullable String sku) {
    this.sku = sku;
    return this;
  }

  /**
   * The organization&#39;s own item code for the product.
   * @return sku
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SKU, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public String getSku() {
    return sku;
  }


  @JsonProperty(value = JSON_PROPERTY_SKU, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public void setSku(@jakarta.annotation.Nullable String sku) {
    this.sku = sku;
  }


  public UpdateProductRequest description(@jakarta.annotation.Nullable String description) {
    this.description = JsonNullable.<String>of(description);
    return this;
  }

  /**
   * What the product is. Null clears it.
   * @return description
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getDescription() {
        return description.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_DESCRIPTION, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getDescription_JsonNullable() {
    return description;
  }
  
  @JsonProperty(JSON_PROPERTY_DESCRIPTION)
  public void setDescription_JsonNullable(JsonNullable<String> description) {
    this.description = description;
  }

  public void setDescription(@jakarta.annotation.Nullable String description) {
    this.description = JsonNullable.<String>of(description);
  }


  public UpdateProductRequest unit(@jakarta.annotation.Nullable String unit) {
    this.unit = JsonNullable.<String>of(unit);
    return this;
  }

  /**
   * The unit the organization counts it in. Null clears it.
   * @return unit
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getUnit() {
        return unit.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_UNIT, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getUnit_JsonNullable() {
    return unit;
  }
  
  @JsonProperty(JSON_PROPERTY_UNIT)
  public void setUnit_JsonNullable(JsonNullable<String> unit) {
    this.unit = unit;
  }

  public void setUnit(@jakarta.annotation.Nullable String unit) {
    this.unit = JsonNullable.<String>of(unit);
  }


  public UpdateProductRequest erpArticleNumber(@jakarta.annotation.Nullable UpdateProductRequestErpArticleNumber erpArticleNumber) {
    this.erpArticleNumber = JsonNullable.<UpdateProductRequestErpArticleNumber>of(erpArticleNumber);
    return this;
  }

  /**
   * Get erpArticleNumber
   * @return erpArticleNumber
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public UpdateProductRequestErpArticleNumber getErpArticleNumber() {
        return erpArticleNumber.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ERP_ARTICLE_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<UpdateProductRequestErpArticleNumber> getErpArticleNumber_JsonNullable() {
    return erpArticleNumber;
  }
  
  @JsonProperty(JSON_PROPERTY_ERP_ARTICLE_NUMBER)
  public void setErpArticleNumber_JsonNullable(JsonNullable<UpdateProductRequestErpArticleNumber> erpArticleNumber) {
    this.erpArticleNumber = erpArticleNumber;
  }

  public void setErpArticleNumber(@jakarta.annotation.Nullable UpdateProductRequestErpArticleNumber erpArticleNumber) {
    this.erpArticleNumber = JsonNullable.<UpdateProductRequestErpArticleNumber>of(erpArticleNumber);
  }


  public UpdateProductRequest erpSubArticleNumber(@jakarta.annotation.Nullable UpdateProductRequestErpSubArticleNumber erpSubArticleNumber) {
    this.erpSubArticleNumber = JsonNullable.<UpdateProductRequestErpSubArticleNumber>of(erpSubArticleNumber);
    return this;
  }

  /**
   * Get erpSubArticleNumber
   * @return erpSubArticleNumber
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public UpdateProductRequestErpSubArticleNumber getErpSubArticleNumber() {
        return erpSubArticleNumber.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ERP_SUB_ARTICLE_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<UpdateProductRequestErpSubArticleNumber> getErpSubArticleNumber_JsonNullable() {
    return erpSubArticleNumber;
  }
  
  @JsonProperty(JSON_PROPERTY_ERP_SUB_ARTICLE_NUMBER)
  public void setErpSubArticleNumber_JsonNullable(JsonNullable<UpdateProductRequestErpSubArticleNumber> erpSubArticleNumber) {
    this.erpSubArticleNumber = erpSubArticleNumber;
  }

  public void setErpSubArticleNumber(@jakarta.annotation.Nullable UpdateProductRequestErpSubArticleNumber erpSubArticleNumber) {
    this.erpSubArticleNumber = JsonNullable.<UpdateProductRequestErpSubArticleNumber>of(erpSubArticleNumber);
  }


  public UpdateProductRequest produce(@jakarta.annotation.Nullable String produce) {
    this.produce = JsonNullable.<String>of(produce);
    return this;
  }

  /**
   * What produce the product is, by its usual name in English, Spanish, French, Portuguese or German, such as &#x60;pear&#x60; or &#x60;Tafeltrauben&#x60;. Stored as the canonical English name. A text that names no produce Trackberry knows, or more than one, is a 400 naming &#x60;produce&#x60;. Null clears it.
   * @return produce
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getProduce() {
        return produce.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_PRODUCE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getProduce_JsonNullable() {
    return produce;
  }
  
  @JsonProperty(JSON_PROPERTY_PRODUCE)
  public void setProduce_JsonNullable(JsonNullable<String> produce) {
    this.produce = produce;
  }

  public void setProduce(@jakarta.annotation.Nullable String produce) {
    this.produce = JsonNullable.<String>of(produce);
  }


  public UpdateProductRequest variety(@jakarta.annotation.Nullable String variety) {
    this.variety = JsonNullable.<String>of(variety);
    return this;
  }

  /**
   * The variety, such as &#x60;Abate Fetel&#x60;. Compared with a line&#39;s variety without case, accents or punctuation. Null for a product that covers every variety. Null clears it.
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


  public UpdateProductRequest calibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = JsonNullable.<String>of(calibre);
    return this;
  }

  /**
   * The size or calibre as the ERP writes it, such as &#x60;70/75&#x60;. Compared without case or spaces. Null for a product that covers every calibre. Null clears it.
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


  public UpdateProductRequest packFormat(@jakarta.annotation.Nullable String packFormat) {
    this.packFormat = JsonNullable.<String>of(packFormat);
    return this;
  }

  /**
   * The pack, such as &#x60;6 kg&#x60; or &#x60;10x500g&#x60;. Compared by weight, so &#x60;6 kg&#x60; and &#x60;6000 g&#x60; are one pack. Null for a product that covers every pack. Null clears it.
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


  public UpdateProductRequest originCountry(@jakarta.annotation.Nullable String originCountry) {
    this.originCountry = JsonNullable.<String>of(originCountry);
    return this;
  }

  /**
   * The country of origin, as an ISO 3166-1 alpha-2 code such as &#x60;AR&#x60; or by its name. Stored as the code. A country Trackberry does not know is a 400 naming &#x60;origin_country&#x60;. Null for a product that covers every origin. Null clears it.
   * @return originCountry
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getOriginCountry() {
        return originCountry.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ORIGIN_COUNTRY, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getOriginCountry_JsonNullable() {
    return originCountry;
  }
  
  @JsonProperty(JSON_PROPERTY_ORIGIN_COUNTRY)
  public void setOriginCountry_JsonNullable(JsonNullable<String> originCountry) {
    this.originCountry = originCountry;
  }

  public void setOriginCountry(@jakarta.annotation.Nullable String originCountry) {
    this.originCountry = JsonNullable.<String>of(originCountry);
  }


  public UpdateProductRequest organic(@jakarta.annotation.Nullable Boolean organic) {
    this.organic = JsonNullable.<Boolean>of(organic);
    return this;
  }

  /**
   * &#x60;true&#x60; for a product that is organic only, &#x60;false&#x60; for one that is conventional only, null for one that is either. An organic pallet line is matched only to an organic or either product, a conventional line only to a conventional or either one, and a line whose organic status is unknown only to an either one. Null clears it: the product is then either. Anything but &#x60;true&#x60;, &#x60;false&#x60; or null is a 400 naming &#x60;organic&#x60;.
   * @return organic
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public Boolean getOrganic() {
        return organic.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ORGANIC, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<Boolean> getOrganic_JsonNullable() {
    return organic;
  }
  
  @JsonProperty(JSON_PROPERTY_ORGANIC)
  public void setOrganic_JsonNullable(JsonNullable<Boolean> organic) {
    this.organic = organic;
  }

  public void setOrganic(@jakarta.annotation.Nullable Boolean organic) {
    this.organic = JsonNullable.<Boolean>of(organic);
  }


  public UpdateProductRequest discontinued(@jakarta.annotation.Nullable Boolean discontinued) {
    this.discontinued = discontinued;
    return this;
  }

  /**
   * &#x60;true&#x60; flags the product as discontinued, as of now; &#x60;false&#x60; reinstates it. A product is not reinstated onto ERP numbers another active product has taken (&#x60;duplicate_erp_number&#x60;).
   * @return discontinued
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DISCONTINUED, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public Boolean getDiscontinued() {
    return discontinued;
  }


  @JsonProperty(value = JSON_PROPERTY_DISCONTINUED, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public void setDiscontinued(@jakarta.annotation.Nullable Boolean discontinued) {
    this.discontinued = discontinued;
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
  public UpdateProductRequest putAdditionalProperty(String key, Object value) {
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
   * Return true if this update_product_request object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    UpdateProductRequest updateProductRequest = (UpdateProductRequest) o;
    return Objects.equals(this.sku, updateProductRequest.sku) &&
        equalsNullable(this.description, updateProductRequest.description) &&
        equalsNullable(this.unit, updateProductRequest.unit) &&
        equalsNullable(this.erpArticleNumber, updateProductRequest.erpArticleNumber) &&
        equalsNullable(this.erpSubArticleNumber, updateProductRequest.erpSubArticleNumber) &&
        equalsNullable(this.produce, updateProductRequest.produce) &&
        equalsNullable(this.variety, updateProductRequest.variety) &&
        equalsNullable(this.calibre, updateProductRequest.calibre) &&
        equalsNullable(this.packFormat, updateProductRequest.packFormat) &&
        equalsNullable(this.originCountry, updateProductRequest.originCountry) &&
        equalsNullable(this.organic, updateProductRequest.organic) &&
        Objects.equals(this.discontinued, updateProductRequest.discontinued)&&
        Objects.equals(this.additionalProperties, updateProductRequest.additionalProperties);
  }

  private static <T> boolean equalsNullable(JsonNullable<T> a, JsonNullable<T> b) {
    return a == b || (a != null && b != null && a.isPresent() && b.isPresent() && Objects.deepEquals(a.get(), b.get()));
  }

  @Override
  public int hashCode() {
    return Objects.hash(sku, hashCodeNullable(description), hashCodeNullable(unit), hashCodeNullable(erpArticleNumber), hashCodeNullable(erpSubArticleNumber), hashCodeNullable(produce), hashCodeNullable(variety), hashCodeNullable(calibre), hashCodeNullable(packFormat), hashCodeNullable(originCountry), hashCodeNullable(organic), discontinued, additionalProperties);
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
    sb.append("class UpdateProductRequest {\n");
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
    sb.append("    discontinued: ").append(toIndentedString(discontinued)).append("\n");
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
      joiner.add(getErpArticleNumber().toUrlQueryString(prefix + "erp_article_number" + suffix));
    }

    // add `erp_sub_article_number` to the URL query string
    if (getErpSubArticleNumber() != null) {
      joiner.add(getErpSubArticleNumber().toUrlQueryString(prefix + "erp_sub_article_number" + suffix));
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

    // add `discontinued` to the URL query string
    if (getDiscontinued() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdiscontinued%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDiscontinued()))));
    }

    return joiner.toString();
  }
}

