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
import com.trackberry.client.model.SandboxChecklistProductionStepsInner;
import com.trackberry.client.model.SandboxChecklistSandboxStepsInner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * The ERP go-live checklist of an ERP sandbox and of the customer organization it was made for.
 */
@JsonPropertyOrder({
  SandboxChecklist.JSON_PROPERTY_OBJECT,
  SandboxChecklist.JSON_PROPERTY_SANDBOX_ORGANIZATION_ID,
  SandboxChecklist.JSON_PROPERTY_ORGANIZATION_ID,
  SandboxChecklist.JSON_PROPERTY_READY,
  SandboxChecklist.JSON_PROPERTY_SANDBOX_STEPS,
  SandboxChecklist.JSON_PROPERTY_PRODUCTION_STEPS
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class SandboxChecklist {
  /**
   * Always &#x60;sandbox_checklist&#x60;.
   */
  public enum ObjectEnum {
    SANDBOX_CHECKLIST(String.valueOf("sandbox_checklist")),
    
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

  public static final String JSON_PROPERTY_SANDBOX_ORGANIZATION_ID = "sandbox_organization_id";
  @jakarta.annotation.Nonnull
  private String sandboxOrganizationId;

  public static final String JSON_PROPERTY_ORGANIZATION_ID = "organization_id";
  @jakarta.annotation.Nonnull
  private String organizationId;

  public static final String JSON_PROPERTY_READY = "ready";
  @jakarta.annotation.Nonnull
  private Boolean ready;

  public static final String JSON_PROPERTY_SANDBOX_STEPS = "sandbox_steps";
  @jakarta.annotation.Nonnull
  private List<SandboxChecklistSandboxStepsInner> sandboxSteps = new ArrayList<>();

  public static final String JSON_PROPERTY_PRODUCTION_STEPS = "production_steps";
  @jakarta.annotation.Nonnull
  private List<SandboxChecklistProductionStepsInner> productionSteps = new ArrayList<>();

  public SandboxChecklist() { 
  }

  public SandboxChecklist _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;sandbox_checklist&#x60;.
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


  public SandboxChecklist sandboxOrganizationId(@jakarta.annotation.Nonnull String sandboxOrganizationId) {
    this.sandboxOrganizationId = sandboxOrganizationId;
    return this;
  }

  /**
   * The ERP sandbox.
   * @return sandboxOrganizationId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SANDBOX_ORGANIZATION_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getSandboxOrganizationId() {
    return sandboxOrganizationId;
  }


  @JsonProperty(value = JSON_PROPERTY_SANDBOX_ORGANIZATION_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSandboxOrganizationId(@jakarta.annotation.Nonnull String sandboxOrganizationId) {
    this.sandboxOrganizationId = sandboxOrganizationId;
  }


  public SandboxChecklist organizationId(@jakarta.annotation.Nonnull String organizationId) {
    this.organizationId = organizationId;
    return this;
  }

  /**
   * The customer organization the sandbox was made for, whose data the production steps read.
   * @return organizationId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ORGANIZATION_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getOrganizationId() {
    return organizationId;
  }


  @JsonProperty(value = JSON_PROPERTY_ORGANIZATION_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOrganizationId(@jakarta.annotation.Nonnull String organizationId) {
    this.organizationId = organizationId;
  }


  public SandboxChecklist ready(@jakarta.annotation.Nonnull Boolean ready) {
    this.ready = ready;
    return this;
  }

  /**
   * True when every sandbox step and every production step is done.
   * @return ready
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_READY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getReady() {
    return ready;
  }


  @JsonProperty(value = JSON_PROPERTY_READY, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReady(@jakarta.annotation.Nonnull Boolean ready) {
    this.ready = ready;
  }


  public SandboxChecklist sandboxSteps(@jakarta.annotation.Nonnull List<SandboxChecklistSandboxStepsInner> sandboxSteps) {
    this.sandboxSteps = sandboxSteps;
    return this;
  }

  public SandboxChecklist addSandboxStepsItem(SandboxChecklistSandboxStepsInner sandboxStepsItem) {
    if (this.sandboxSteps == null) {
      this.sandboxSteps = new ArrayList<>();
    }
    this.sandboxSteps.add(sandboxStepsItem);
    return this;
  }

  /**
   * What the integration has done against the sandbox, in the order an integration meets it. New steps may be added.
   * @return sandboxSteps
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SANDBOX_STEPS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<SandboxChecklistSandboxStepsInner> getSandboxSteps() {
    return sandboxSteps;
  }


  @JsonProperty(value = JSON_PROPERTY_SANDBOX_STEPS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSandboxSteps(@jakarta.annotation.Nonnull List<SandboxChecklistSandboxStepsInner> sandboxSteps) {
    this.sandboxSteps = sandboxSteps;
  }


  public SandboxChecklist productionSteps(@jakarta.annotation.Nonnull List<SandboxChecklistProductionStepsInner> productionSteps) {
    this.productionSteps = productionSteps;
    return this;
  }

  public SandboxChecklist addProductionStepsItem(SandboxChecklistProductionStepsInner productionStepsItem) {
    if (this.productionSteps == null) {
      this.productionSteps = new ArrayList<>();
    }
    this.productionSteps.add(productionStepsItem);
    return this;
  }

  /**
   * The customer organization&#39;s set-up for its ERP, worked out from its data now. New items may be added.
   * @return productionSteps
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PRODUCTION_STEPS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<SandboxChecklistProductionStepsInner> getProductionSteps() {
    return productionSteps;
  }


  @JsonProperty(value = JSON_PROPERTY_PRODUCTION_STEPS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setProductionSteps(@jakarta.annotation.Nonnull List<SandboxChecklistProductionStepsInner> productionSteps) {
    this.productionSteps = productionSteps;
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
  public SandboxChecklist putAdditionalProperty(String key, Object value) {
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
   * Return true if this SandboxChecklist object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    SandboxChecklist sandboxChecklist = (SandboxChecklist) o;
    return Objects.equals(this._object, sandboxChecklist._object) &&
        Objects.equals(this.sandboxOrganizationId, sandboxChecklist.sandboxOrganizationId) &&
        Objects.equals(this.organizationId, sandboxChecklist.organizationId) &&
        Objects.equals(this.ready, sandboxChecklist.ready) &&
        Objects.equals(this.sandboxSteps, sandboxChecklist.sandboxSteps) &&
        Objects.equals(this.productionSteps, sandboxChecklist.productionSteps)&&
        Objects.equals(this.additionalProperties, sandboxChecklist.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, sandboxOrganizationId, organizationId, ready, sandboxSteps, productionSteps, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class SandboxChecklist {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    sandboxOrganizationId: ").append(toIndentedString(sandboxOrganizationId)).append("\n");
    sb.append("    organizationId: ").append(toIndentedString(organizationId)).append("\n");
    sb.append("    ready: ").append(toIndentedString(ready)).append("\n");
    sb.append("    sandboxSteps: ").append(toIndentedString(sandboxSteps)).append("\n");
    sb.append("    productionSteps: ").append(toIndentedString(productionSteps)).append("\n");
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

    // add `sandbox_organization_id` to the URL query string
    if (getSandboxOrganizationId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssandbox_organization_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSandboxOrganizationId()))));
    }

    // add `organization_id` to the URL query string
    if (getOrganizationId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorganization_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOrganizationId()))));
    }

    // add `ready` to the URL query string
    if (getReady() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sready%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReady()))));
    }

    // add `sandbox_steps` to the URL query string
    if (getSandboxSteps() != null) {
      for (int i = 0; i < getSandboxSteps().size(); i++) {
        if (getSandboxSteps().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%ssandbox_steps%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getSandboxSteps().get(i)))));
        }
      }
    }

    // add `production_steps` to the URL query string
    if (getProductionSteps() != null) {
      for (int i = 0; i < getProductionSteps().size(); i++) {
        if (getProductionSteps().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sproduction_steps%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getProductionSteps().get(i)))));
        }
      }
    }

    return joiner.toString();
  }
}

