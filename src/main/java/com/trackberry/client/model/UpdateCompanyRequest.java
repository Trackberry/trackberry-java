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
import com.trackberry.client.model.UpdateCompanyRequestErpCodesInner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
  UpdateCompanyRequest.JSON_PROPERTY_NAME,
  UpdateCompanyRequest.JSON_PROPERTY_ROLES,
  UpdateCompanyRequest.JSON_PROPERTY_COUNTRY,
  UpdateCompanyRequest.JSON_PROPERTY_ERP_CODE,
  UpdateCompanyRequest.JSON_PROPERTY_DEFAULT_DEAL_TYPE,
  UpdateCompanyRequest.JSON_PROPERTY_ERP_CODES
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class UpdateCompanyRequest {
  public static final String JSON_PROPERTY_NAME = "name";
  @jakarta.annotation.Nullable
  private String name;

  /**
   * Gets or Sets roles
   */
  public enum RolesEnum {
    SUPPLIER(String.valueOf("supplier")),
    
    FORWARDER(String.valueOf("forwarder")),
    
    CUSTOMER(String.valueOf("customer")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    RolesEnum(String value) {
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
    public static RolesEnum fromValue(String value) {
      for (RolesEnum b : RolesEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_ROLES = "roles";
  @jakarta.annotation.Nullable
  private List<RolesEnum> roles = new ArrayList<>();

  public static final String JSON_PROPERTY_COUNTRY = "country";
  private JsonNullable<String> country = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_ERP_CODE = "erp_code";
  private JsonNullable<String> erpCode = JsonNullable.<String>undefined();

  /**
   * How the organization buys from this supplier, &#x60;fixed_price&#x60; or &#x60;commission&#x60;, for the shipments it supplies that set none of their own. Null clears it. Shipments the ERP received that follow it may become changed since export.
   */
  public enum DefaultDealTypeEnum {
    FIXED_PRICE(String.valueOf("fixed_price")),
    
    COMMISSION(String.valueOf("commission")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    DefaultDealTypeEnum(String value) {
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
    public static DefaultDealTypeEnum fromValue(String value) {
      for (DefaultDealTypeEnum b : DefaultDealTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_DEFAULT_DEAL_TYPE = "default_deal_type";
  private JsonNullable<DefaultDealTypeEnum> defaultDealType = JsonNullable.<DefaultDealTypeEnum>undefined();

  public static final String JSON_PROPERTY_ERP_CODES = "erp_codes";
  private JsonNullable<List<UpdateCompanyRequestErpCodesInner>> erpCodes = JsonNullable.<List<UpdateCompanyRequestErpCodesInner>>undefined();

  public UpdateCompanyRequest() { 
  }

  public UpdateCompanyRequest name(@jakarta.annotation.Nullable String name) {
    this.name = name;
    return this;
  }

  /**
   * The company&#39;s name as its documents write it.
   * @return name
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public String getName() {
    return name;
  }


  @JsonProperty(value = JSON_PROPERTY_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public void setName(@jakarta.annotation.Nullable String name) {
    this.name = name;
  }


  public UpdateCompanyRequest roles(@jakarta.annotation.Nullable List<RolesEnum> roles) {
    this.roles = roles;
    return this;
  }

  public UpdateCompanyRequest addRolesItem(RolesEnum rolesItem) {
    if (this.roles == null) {
      this.roles = new ArrayList<>();
    }
    this.roles.add(rolesItem);
    return this;
  }

  /**
   * What the company is to the organization, replacing the list it has. Ignored for an own company.
   * @return roles
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ROLES, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public List<RolesEnum> getRoles() {
    return roles;
  }


  @JsonProperty(value = JSON_PROPERTY_ROLES, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public void setRoles(@jakarta.annotation.Nullable List<RolesEnum> roles) {
    this.roles = roles;
  }


  public UpdateCompanyRequest country(@jakarta.annotation.Nullable String country) {
    this.country = JsonNullable.<String>of(country);
    return this;
  }

  /**
   * Two-letter ISO 3166 country code, such as &#x60;PE&#x60;. Null clears it.
   * @return country
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getCountry() {
        return country.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_COUNTRY, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getCountry_JsonNullable() {
    return country;
  }
  
  @JsonProperty(JSON_PROPERTY_COUNTRY)
  public void setCountry_JsonNullable(JsonNullable<String> country) {
    this.country = country;
  }

  public void setCountry(@jakarta.annotation.Nullable String country) {
    this.country = JsonNullable.<String>of(country);
  }


  public UpdateCompanyRequest erpCode(@jakarta.annotation.Nullable String erpCode) {
    this.erpCode = JsonNullable.<String>of(erpCode);
    return this;
  }

  /**
   * The company&#39;s default code in the organization&#39;s ERP. Null deletes the default code. Send this or &#x60;erp_codes&#x60;, not both.
   * @return erpCode
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getErpCode() {
        return erpCode.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ERP_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getErpCode_JsonNullable() {
    return erpCode;
  }
  
  @JsonProperty(JSON_PROPERTY_ERP_CODE)
  public void setErpCode_JsonNullable(JsonNullable<String> erpCode) {
    this.erpCode = erpCode;
  }

  public void setErpCode(@jakarta.annotation.Nullable String erpCode) {
    this.erpCode = JsonNullable.<String>of(erpCode);
  }


  public UpdateCompanyRequest defaultDealType(@jakarta.annotation.Nullable DefaultDealTypeEnum defaultDealType) {
    this.defaultDealType = JsonNullable.<DefaultDealTypeEnum>of(defaultDealType);
    return this;
  }

  /**
   * How the organization buys from this supplier, &#x60;fixed_price&#x60; or &#x60;commission&#x60;, for the shipments it supplies that set none of their own. Null clears it. Shipments the ERP received that follow it may become changed since export.
   * @return defaultDealType
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public DefaultDealTypeEnum getDefaultDealType() {
        return defaultDealType.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_DEFAULT_DEAL_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<DefaultDealTypeEnum> getDefaultDealType_JsonNullable() {
    return defaultDealType;
  }
  
  @JsonProperty(JSON_PROPERTY_DEFAULT_DEAL_TYPE)
  public void setDefaultDealType_JsonNullable(JsonNullable<DefaultDealTypeEnum> defaultDealType) {
    this.defaultDealType = defaultDealType;
  }

  public void setDefaultDealType(@jakarta.annotation.Nullable DefaultDealTypeEnum defaultDealType) {
    this.defaultDealType = JsonNullable.<DefaultDealTypeEnum>of(defaultDealType);
  }


  public UpdateCompanyRequest erpCodes(@jakarta.annotation.Nullable List<UpdateCompanyRequestErpCodesInner> erpCodes) {
    this.erpCodes = JsonNullable.<List<UpdateCompanyRequestErpCodesInner>>of(erpCodes);
    return this;
  }

  public UpdateCompanyRequest addErpCodesItem(UpdateCompanyRequestErpCodesInner erpCodesItem) {
    if (this.erpCodes == null || !this.erpCodes.isPresent() || this.erpCodes.get() == null) {
      this.erpCodes = JsonNullable.<List<UpdateCompanyRequestErpCodesInner>>of(new ArrayList<>());
    }
    try {
      this.erpCodes.get().add(erpCodesItem);
    } catch (java.util.NoSuchElementException e) {
      // this can never happen, as we make sure above that the value is present
    }
    return this;
  }

  /**
   * Every code of the company, replacing the list it has. Null or empty deletes them all.
   * @return erpCodes
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public List<UpdateCompanyRequestErpCodesInner> getErpCodes() {
        return erpCodes.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ERP_CODES, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<List<UpdateCompanyRequestErpCodesInner>> getErpCodes_JsonNullable() {
    return erpCodes;
  }
  
  @JsonProperty(JSON_PROPERTY_ERP_CODES)
  public void setErpCodes_JsonNullable(JsonNullable<List<UpdateCompanyRequestErpCodesInner>> erpCodes) {
    this.erpCodes = erpCodes;
  }

  public void setErpCodes(@jakarta.annotation.Nullable List<UpdateCompanyRequestErpCodesInner> erpCodes) {
    this.erpCodes = JsonNullable.<List<UpdateCompanyRequestErpCodesInner>>of(erpCodes);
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
  public UpdateCompanyRequest putAdditionalProperty(String key, Object value) {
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
   * Return true if this update_company_request object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    UpdateCompanyRequest updateCompanyRequest = (UpdateCompanyRequest) o;
    return Objects.equals(this.name, updateCompanyRequest.name) &&
        Objects.equals(this.roles, updateCompanyRequest.roles) &&
        equalsNullable(this.country, updateCompanyRequest.country) &&
        equalsNullable(this.erpCode, updateCompanyRequest.erpCode) &&
        equalsNullable(this.defaultDealType, updateCompanyRequest.defaultDealType) &&
        equalsNullable(this.erpCodes, updateCompanyRequest.erpCodes)&&
        Objects.equals(this.additionalProperties, updateCompanyRequest.additionalProperties);
  }

  private static <T> boolean equalsNullable(JsonNullable<T> a, JsonNullable<T> b) {
    return a == b || (a != null && b != null && a.isPresent() && b.isPresent() && Objects.deepEquals(a.get(), b.get()));
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, roles, hashCodeNullable(country), hashCodeNullable(erpCode), hashCodeNullable(defaultDealType), hashCodeNullable(erpCodes), additionalProperties);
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
    sb.append("class UpdateCompanyRequest {\n");
    sb.append("    name: ").append(toIndentedString(name)).append("\n");
    sb.append("    roles: ").append(toIndentedString(roles)).append("\n");
    sb.append("    country: ").append(toIndentedString(country)).append("\n");
    sb.append("    erpCode: ").append(toIndentedString(erpCode)).append("\n");
    sb.append("    defaultDealType: ").append(toIndentedString(defaultDealType)).append("\n");
    sb.append("    erpCodes: ").append(toIndentedString(erpCodes)).append("\n");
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

    // add `name` to the URL query string
    if (getName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sname%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getName()))));
    }

    // add `roles` to the URL query string
    if (getRoles() != null) {
      for (int i = 0; i < getRoles().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sroles%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getRoles().get(i)))));
      }
    }

    // add `country` to the URL query string
    if (getCountry() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scountry%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCountry()))));
    }

    // add `erp_code` to the URL query string
    if (getErpCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpCode()))));
    }

    // add `default_deal_type` to the URL query string
    if (getDefaultDealType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdefault_deal_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDefaultDealType()))));
    }

    // add `erp_codes` to the URL query string
    if (getErpCodes() != null) {
      for (int i = 0; i < getErpCodes().size(); i++) {
        if (getErpCodes().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%serp_codes%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getErpCodes().get(i)))));
        }
      }
    }

    return joiner.toString();
  }
}

