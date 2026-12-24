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
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * The details of what went wrong.
 */
@JsonPropertyOrder({
  ErrorError.JSON_PROPERTY_TYPE,
  ErrorError.JSON_PROPERTY_CODE,
  ErrorError.JSON_PROPERTY_MESSAGE,
  ErrorError.JSON_PROPERTY_PARAM
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ErrorError {
  /**
   * The broad class of the error.
   */
  public enum TypeEnum {
    AUTHENTICATION_ERROR(String.valueOf("authentication_error")),
    
    PERMISSION_ERROR(String.valueOf("permission_error")),
    
    NOT_FOUND_ERROR(String.valueOf("not_found_error")),
    
    INVALID_REQUEST_ERROR(String.valueOf("invalid_request_error")),
    
    RATE_LIMIT_ERROR(String.valueOf("rate_limit_error")),
    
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

  /**
   * A stable machine-readable reason. Branch on this. An endpoint&#39;s description names the codes particular to it; &#x60;x-enumDescriptions&#x60; says what each one means. New codes may be added, so treat an unknown one by its HTTP status and &#x60;type&#x60;.
   */
  public enum CodeEnum {
    ADMIN_REQUIRED(String.valueOf("admin_required")),
    
    ALIAS_TAKEN(String.valueOf("alias_taken")),
    
    ALREADY_EXPORTED(String.valueOf("already_exported")),
    
    ALREADY_REQUESTED(String.valueOf("already_requested")),
    
    ALREADY_RESERVED(String.valueOf("already_reserved")),
    
    ALREADY_RUNNING(String.valueOf("already_running")),
    
    ALREADY_SENT(String.valueOf("already_sent")),
    
    AMBIGUOUS_CONTAINER(String.valueOf("ambiguous_container")),
    
    AMBIGUOUS_LABEL(String.valueOf("ambiguous_label")),
    
    AMBIGUOUS_REFERENCE(String.valueOf("ambiguous_reference")),
    
    BASIS_WITHOUT_DAYS(String.valueOf("basis_without_days")),
    
    BEFORE_DEPARTURE(String.valueOf("before_departure")),
    
    BILLING_BLOCKED(String.valueOf("billing_blocked")),
    
    BOXES_ALLOCATED(String.valueOf("boxes_allocated")),
    
    BOXES_PREALLOCATED(String.valueOf("boxes_preallocated")),
    
    BUSY(String.valueOf("busy")),
    
    CANNOT_APPLY(String.valueOf("cannot_apply")),
    
    CANNOT_MARK_ARRIVED(String.valueOf("cannot_mark_arrived")),
    
    CANNOT_MARK_IN_WAREHOUSE(String.valueOf("cannot_mark_in_warehouse")),
    
    CATALOGUE_NOT_ARTICLE_SOURCE(String.valueOf("catalogue_not_article_source")),
    
    CLAIM_PACK_NOT_READY(String.valueOf("claim_pack_not_ready")),
    
    COMPANY_EXISTS(String.valueOf("company_exists")),
    
    CONFIRMATION_INVALID(String.valueOf("confirmation_invalid")),
    
    CONFIRMATION_TOO_SOON(String.valueOf("confirmation_too_soon")),
    
    CONFIRMATION_USED(String.valueOf("confirmation_used")),
    
    CORRECTION_IN_PROGRESS(String.valueOf("correction_in_progress")),
    
    DELETE_FAILED(String.valueOf("delete_failed")),
    
    DELIVERY_FAILED(String.valueOf("delivery_failed")),
    
    DOCS_CONSOLE_SANDBOX_ONLY(String.valueOf("docs_console_sandbox_only")),
    
    DOCUMENT_PROCESSING(String.valueOf("document_processing")),
    
    DOCUMENT_SUPERSEDED(String.valueOf("document_superseded")),
    
    DUPLICATE_ERP_NUMBER(String.valueOf("duplicate_erp_number")),
    
    EMAIL_RELEASE_RATE_LIMITED(String.valueOf("email_release_rate_limited")),
    
    EMAIL_RETRY_RATE_LIMITED(String.valueOf("email_retry_rate_limited")),
    
    ERP_ATTRIBUTES_INCOMPLETE(String.valueOf("erp_attributes_incomplete")),
    
    ERP_BLOCKED(String.valueOf("erp_blocked")),
    
    ERP_NOT_READY(String.valueOf("erp_not_ready")),
    
    ERP_NUMBER_INCOMPLETE(String.valueOf("erp_number_incomplete")),
    
    ERP_SIGNOFF_NOT_EXPLICIT(String.valueOf("erp_signoff_not_explicit")),
    
    FEED_IN_PROGRESS(String.valueOf("feed_in_progress")),
    
    FIGURES_VERSION_REQUIRED(String.valueOf("figures_version_required")),
    
    FILE_EMPTY(String.valueOf("file_empty")),
    
    FILE_MISSING(String.valueOf("file_missing")),
    
    FILE_TOO_LARGE(String.valueOf("file_too_large")),
    
    FUTURE_DATE(String.valueOf("future_date")),
    
    HOUSE_BL_REFERENCE(String.valueOf("house_bl_reference")),
    
    IDEMPOTENCY_KEY_IN_PROGRESS(String.valueOf("idempotency_key_in_progress")),
    
    IDEMPOTENCY_KEY_REQUIRED(String.valueOf("idempotency_key_required")),
    
    IDEMPOTENCY_KEY_REUSED(String.valueOf("idempotency_key_reused")),
    
    IDEMPOTENCY_RESPONSE_TOO_LARGE(String.valueOf("idempotency_response_too_large")),
    
    INSUFFICIENT_SCOPE(String.valueOf("insufficient_scope")),
    
    INVALID_ALERT_IDS(String.valueOf("invalid_alert_ids")),
    
    INVALID_CODE(String.valueOf("invalid_code")),
    
    INVALID_DATE(String.valueOf("invalid_date")),
    
    INVALID_GGN(String.valueOf("invalid_ggn")),
    
    INVALID_GROUP(String.valueOf("invalid_group")),
    
    INVALID_PACKING_LINE(String.valueOf("invalid_packing_line")),
    
    INVALID_PARAMETER(String.valueOf("invalid_parameter")),
    
    INVALID_SCHEDULE(String.valueOf("invalid_schedule")),
    
    INVALID_TOKEN(String.valueOf("invalid_token")),
    
    INVALID_TRANSPORT_REFERENCE(String.valueOf("invalid_transport_reference")),
    
    INVALID_VERSION(String.valueOf("invalid_version")),
    
    INVALID_VESSEL(String.valueOf("invalid_vessel")),
    
    INVALID_WEEK(String.valueOf("invalid_week")),
    
    ISSUE_NO_LONGER_FIRING(String.valueOf("issue_no_longer_firing")),
    
    LINE_NOT_MAPPABLE(String.valueOf("line_not_mappable")),
    
    MISSING_TOKEN(String.valueOf("missing_token")),
    
    MOVE_FAILED(String.valueOf("move_failed")),
    
    MULTIPLE_CONTAINERS(String.valueOf("multiple_containers")),
    
    MULTIPLE_PACKING_LISTS(String.valueOf("multiple_packing_lists")),
    
    NO_ALERT(String.valueOf("no_alert")),
    
    NO_DOCUMENT(String.valueOf("no_document")),
    
    NO_PACKING_LINES(String.valueOf("no_packing_lines")),
    
    NO_SANDBOX(String.valueOf("no_sandbox")),
    
    NO_SHIPMENT(String.valueOf("no_shipment")),
    
    NO_SUGGESTION(String.valueOf("no_suggestion")),
    
    NOT_A_SIBLING(String.valueOf("not_a_sibling")),
    
    NOT_A_SUB_ARTICLE(String.valueOf("not_a_sub_article")),
    
    NOT_A_SUPPLIER(String.valueOf("not_a_supplier")),
    
    NOT_ALLOWED(String.valueOf("not_allowed")),
    
    NOT_CONFIRMED(String.valueOf("not_confirmed")),
    
    NOT_FAILED(String.valueOf("not_failed")),
    
    NOT_FOLLOWABLE(String.valueOf("not_followable")),
    
    NOT_GOODS_RECEIPT(String.valueOf("not_goods_receipt")),
    
    NOT_HELD(String.valueOf("not_held")),
    
    NOT_IMPORTED(String.valueOf("not_imported")),
    
    NOT_LCL(String.valueOf("not_lcl")),
    
    NOT_MATCHED(String.valueOf("not_matched")),
    
    NOT_PLANNED(String.valueOf("not_planned")),
    
    NOT_PROPOSED(String.valueOf("not_proposed")),
    
    NOT_REJECTED(String.valueOf("not_rejected")),
    
    NOT_RESTORABLE(String.valueOf("not_restorable")),
    
    NOT_RUNNING(String.valueOf("not_running")),
    
    NOT_SHAREABLE(String.valueOf("not_shareable")),
    
    NOT_TRACKABLE(String.valueOf("not_trackable")),
    
    NOT_TRUSTED(String.valueOf("not_trusted")),
    
    NOTHING_TO_ACKNOWLEDGE(String.valueOf("nothing_to_acknowledge")),
    
    NOTHING_TO_MAP(String.valueOf("nothing_to_map")),
    
    ORGANIC_MISMATCH(String.valueOf("organic_mismatch")),
    
    OVERLAPS_EXISTING_RULE(String.valueOf("overlaps_existing_rule")),
    
    OWN_NAME(String.valueOf("own_name")),
    
    PACKING_LINE_NOT_ON_SHIPMENT(String.valueOf("packing_line_not_on_shipment")),
    
    PENDING_APPROVAL(String.valueOf("pending_approval")),
    
    PREVIEW_CHANGED(String.valueOf("preview_changed")),
    
    PRODUCE_MISMATCH(String.valueOf("produce_mismatch")),
    
    PRODUCT_CATALOGUE_DISABLED(String.valueOf("product_catalogue_disabled")),
    
    PRODUCT_DISCONTINUED(String.valueOf("product_discontinued")),
    
    PRODUCT_EXISTS(String.valueOf("product_exists")),
    
    PRODUCT_NOT_FOUND(String.valueOf("product_not_found")),
    
    RACE_LOST(String.valueOf("race_lost")),
    
    RATE_LIMITED(String.valueOf("rate_limited")),
    
    READ_ONLY_MEMBER(String.valueOf("read_only_member")),
    
    REEXTRACT_RATE_LIMITED(String.valueOf("reextract_rate_limited")),
    
    REFERENCE_EXISTS(String.valueOf("reference_exists")),
    
    REFERENCE_TAKEN(String.valueOf("reference_taken")),
    
    REFRESH_TOO_SOON(String.valueOf("refresh_too_soon")),
    
    RESERVATION_ENDED(String.valueOf("reservation_ended")),
    
    RESOURCE_MISSING(String.valueOf("resource_missing")),
    
    REVOKE_NOT_ALLOWED(String.valueOf("revoke_not_allowed")),
    
    RULE_INVALID(String.valueOf("rule_invalid")),
    
    SANDBOX_ONLY(String.valueOf("sandbox_only")),
    
    SANDBOX_UNAVAILABLE(String.valueOf("sandbox_unavailable")),
    
    SCAN_BLOCKED(String.valueOf("scan_blocked")),
    
    SHARED_DOCUMENT(String.valueOf("shared_document")),
    
    SHIPMENT_FROZEN(String.valueOf("shipment_frozen")),
    
    SHIPMENT_FULL(String.valueOf("shipment_full")),
    
    SHIPMENT_IN_WAREHOUSE(String.valueOf("shipment_in_warehouse")),
    
    SHIPMENT_IS_A_COPY(String.valueOf("shipment_is_a_copy")),
    
    SIMULATION_IN_PROGRESS(String.valueOf("simulation_in_progress")),
    
    SIMULATION_RATE_LIMITED(String.valueOf("simulation_rate_limited")),
    
    SUGGESTION_DISMISSED(String.valueOf("suggestion_dismissed")),
    
    TOKEN_EXPIRED(String.valueOf("token_expired")),
    
    TOO_MANY_PENDING_PACKS(String.valueOf("too_many_pending_packs")),
    
    UNKNOWN_CATEGORY(String.valueOf("unknown_category")),
    
    UNKNOWN_FIGURES_VERSION(String.valueOf("unknown_figures_version")),
    
    UNKNOWN_PARAMETER(String.valueOf("unknown_parameter")),
    
    UNKNOWN_PORT(String.valueOf("unknown_port")),
    
    UNKNOWN_SUPPLIER(String.valueOf("unknown_supplier")),
    
    UNREADABLE_GOODS_RECEIPT(String.valueOf("unreadable_goods_receipt")),
    
    UNSUPPORTED_FILE_TYPE(String.valueOf("unsupported_file_type")),
    
    USE_TRANSPORT_REFERENCE_ENDPOINT(String.valueOf("use_transport_reference_endpoint")),
    
    VESSEL_RATE_LIMITED(String.valueOf("vessel_rate_limited")),
    
    WAREHOUSE_ARCHIVED(String.valueOf("warehouse_archived")),
    
    WEBHOOK_ENDPOINT_DISABLED(String.valueOf("webhook_endpoint_disabled")),
    
    WEBHOOK_RATE_LIMITED(String.valueOf("webhook_rate_limited")),
    
    WOULD_MERGE(String.valueOf("would_merge")),
    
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

  public static final String JSON_PROPERTY_PARAM = "param";
  @jakarta.annotation.Nullable
  private String param;

  public ErrorError() { 
  }

  public ErrorError type(@jakarta.annotation.Nonnull TypeEnum type) {
    this.type = type;
    return this;
  }

  /**
   * The broad class of the error.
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


  public ErrorError code(@jakarta.annotation.Nonnull CodeEnum code) {
    this.code = code;
    return this;
  }

  /**
   * A stable machine-readable reason. Branch on this. An endpoint&#39;s description names the codes particular to it; &#x60;x-enumDescriptions&#x60; says what each one means. New codes may be added, so treat an unknown one by its HTTP status and &#x60;type&#x60;.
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


  public ErrorError message(@jakarta.annotation.Nonnull String message) {
    this.message = message;
    return this;
  }

  /**
   * An English sentence for people. Do not parse it.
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


  public ErrorError param(@jakarta.annotation.Nullable String param) {
    this.param = param;
    return this;
  }

  /**
   * The query parameter or header at fault, or null when the error is not about one.
   * @return param
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PARAM, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getParam() {
    return param;
  }


  @JsonProperty(value = JSON_PROPERTY_PARAM, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setParam(@jakarta.annotation.Nullable String param) {
    this.param = param;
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
  public ErrorError putAdditionalProperty(String key, Object value) {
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
   * Return true if this Error_error object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ErrorError errorError = (ErrorError) o;
    return Objects.equals(this.type, errorError.type) &&
        Objects.equals(this.code, errorError.code) &&
        Objects.equals(this.message, errorError.message) &&
        Objects.equals(this.param, errorError.param)&&
        Objects.equals(this.additionalProperties, errorError.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(type, code, message, param, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ErrorError {\n");
    sb.append("    type: ").append(toIndentedString(type)).append("\n");
    sb.append("    code: ").append(toIndentedString(code)).append("\n");
    sb.append("    message: ").append(toIndentedString(message)).append("\n");
    sb.append("    param: ").append(toIndentedString(param)).append("\n");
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

    // add `type` to the URL query string
    if (getType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stype%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getType()))));
    }

    // add `code` to the URL query string
    if (getCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scode%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCode()))));
    }

    // add `message` to the URL query string
    if (getMessage() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smessage%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMessage()))));
    }

    // add `param` to the URL query string
    if (getParam() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sparam%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getParam()))));
    }

    return joiner.toString();
  }
}

