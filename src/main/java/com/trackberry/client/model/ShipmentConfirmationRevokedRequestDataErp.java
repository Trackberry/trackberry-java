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
import com.trackberry.client.model.ShipmentConfirmationRevokedRequestDataErpConsignment;
import java.time.OffsetDateTime;
import java.util.Arrays;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * Where the shipment stands at the Ready for ERP gate, and the figures the ERP receives.
 */
@JsonPropertyOrder({
  ShipmentConfirmationRevokedRequestDataErp.JSON_PROPERTY_REVIEW_STATUS,
  ShipmentConfirmationRevokedRequestDataErp.JSON_PROPERTY_PREVIOUS_REVIEW_STATUS,
  ShipmentConfirmationRevokedRequestDataErp.JSON_PROPERTY_SIGNOFF,
  ShipmentConfirmationRevokedRequestDataErp.JSON_PROPERTY_CONFIRMED_AT,
  ShipmentConfirmationRevokedRequestDataErp.JSON_PROPERTY_CONSIGNMENT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ShipmentConfirmationRevokedRequestDataErp {
  /**
   * Gets or Sets reviewStatus
   */
  public enum ReviewStatusEnum {
    NEEDS_REVIEW(String.valueOf("needs_review")),
    
    READY(String.valueOf("ready")),
    
    EXPORTED(String.valueOf("exported")),
    
    CHANGED_SINCE_EXPORT(String.valueOf("changed_since_export")),
    
    ERP_FAILED(String.valueOf("erp_failed")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    ReviewStatusEnum(String value) {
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
    public static ReviewStatusEnum fromValue(String value) {
      for (ReviewStatusEnum b : ReviewStatusEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_REVIEW_STATUS = "review_status";
  @jakarta.annotation.Nonnull
  private ReviewStatusEnum reviewStatus;

  /**
   * Gets or Sets previousReviewStatus
   */
  public enum PreviousReviewStatusEnum {
    NEEDS_REVIEW(String.valueOf("needs_review")),
    
    READY(String.valueOf("ready")),
    
    EXPORTED(String.valueOf("exported")),
    
    CHANGED_SINCE_EXPORT(String.valueOf("changed_since_export")),
    
    ERP_FAILED(String.valueOf("erp_failed")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    PreviousReviewStatusEnum(String value) {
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
    public static PreviousReviewStatusEnum fromValue(String value) {
      for (PreviousReviewStatusEnum b : PreviousReviewStatusEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_PREVIOUS_REVIEW_STATUS = "previous_review_status";
  @jakarta.annotation.Nonnull
  private PreviousReviewStatusEnum previousReviewStatus;

  /**
   * &#x60;explicit&#x60; when an admin has to confirm each shipment&#39;s figures.
   */
  public enum SignoffEnum {
    AUTOMATIC(String.valueOf("automatic")),
    
    EXPLICIT(String.valueOf("explicit")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    SignoffEnum(String value) {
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
    public static SignoffEnum fromValue(String value) {
      for (SignoffEnum b : SignoffEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_SIGNOFF = "signoff";
  @jakarta.annotation.Nonnull
  private SignoffEnum signoff;

  public static final String JSON_PROPERTY_CONFIRMED_AT = "confirmed_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime confirmedAt;

  public static final String JSON_PROPERTY_CONSIGNMENT = "consignment";
  @jakarta.annotation.Nonnull
  private ShipmentConfirmationRevokedRequestDataErpConsignment consignment;

  public ShipmentConfirmationRevokedRequestDataErp() { 
  }

  public ShipmentConfirmationRevokedRequestDataErp reviewStatus(@jakarta.annotation.Nonnull ReviewStatusEnum reviewStatus) {
    this.reviewStatus = reviewStatus;
    return this;
  }

  /**
   * Get reviewStatus
   * @return reviewStatus
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_REVIEW_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ReviewStatusEnum getReviewStatus() {
    return reviewStatus;
  }


  @JsonProperty(value = JSON_PROPERTY_REVIEW_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReviewStatus(@jakarta.annotation.Nonnull ReviewStatusEnum reviewStatus) {
    this.reviewStatus = reviewStatus;
  }


  public ShipmentConfirmationRevokedRequestDataErp previousReviewStatus(@jakarta.annotation.Nonnull PreviousReviewStatusEnum previousReviewStatus) {
    this.previousReviewStatus = previousReviewStatus;
    return this;
  }

  /**
   * Get previousReviewStatus
   * @return previousReviewStatus
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PREVIOUS_REVIEW_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public PreviousReviewStatusEnum getPreviousReviewStatus() {
    return previousReviewStatus;
  }


  @JsonProperty(value = JSON_PROPERTY_PREVIOUS_REVIEW_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPreviousReviewStatus(@jakarta.annotation.Nonnull PreviousReviewStatusEnum previousReviewStatus) {
    this.previousReviewStatus = previousReviewStatus;
  }


  public ShipmentConfirmationRevokedRequestDataErp signoff(@jakarta.annotation.Nonnull SignoffEnum signoff) {
    this.signoff = signoff;
    return this;
  }

  /**
   * &#x60;explicit&#x60; when an admin has to confirm each shipment&#39;s figures.
   * @return signoff
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SIGNOFF, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public SignoffEnum getSignoff() {
    return signoff;
  }


  @JsonProperty(value = JSON_PROPERTY_SIGNOFF, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSignoff(@jakarta.annotation.Nonnull SignoffEnum signoff) {
    this.signoff = signoff;
  }


  public ShipmentConfirmationRevokedRequestDataErp confirmedAt(@jakarta.annotation.Nonnull OffsetDateTime confirmedAt) {
    this.confirmedAt = confirmedAt;
    return this;
  }

  /**
   * When an admin confirmed the figures; null in automatic sign-off or once a confirmation lapses.
   * @return confirmedAt
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CONFIRMED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getConfirmedAt() {
    return confirmedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_CONFIRMED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setConfirmedAt(@jakarta.annotation.Nonnull OffsetDateTime confirmedAt) {
    this.confirmedAt = confirmedAt;
  }


  public ShipmentConfirmationRevokedRequestDataErp consignment(@jakarta.annotation.Nonnull ShipmentConfirmationRevokedRequestDataErpConsignment consignment) {
    this.consignment = consignment;
    return this;
  }

  /**
   * Get consignment
   * @return consignment
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CONSIGNMENT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentConfirmationRevokedRequestDataErpConsignment getConsignment() {
    return consignment;
  }


  @JsonProperty(value = JSON_PROPERTY_CONSIGNMENT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setConsignment(@jakarta.annotation.Nonnull ShipmentConfirmationRevokedRequestDataErpConsignment consignment) {
    this.consignment = consignment;
  }


  /**
   * Return true if this shipment_confirmation_revoked_request_data_erp object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ShipmentConfirmationRevokedRequestDataErp shipmentConfirmationRevokedRequestDataErp = (ShipmentConfirmationRevokedRequestDataErp) o;
    return Objects.equals(this.reviewStatus, shipmentConfirmationRevokedRequestDataErp.reviewStatus) &&
        Objects.equals(this.previousReviewStatus, shipmentConfirmationRevokedRequestDataErp.previousReviewStatus) &&
        Objects.equals(this.signoff, shipmentConfirmationRevokedRequestDataErp.signoff) &&
        Objects.equals(this.confirmedAt, shipmentConfirmationRevokedRequestDataErp.confirmedAt) &&
        Objects.equals(this.consignment, shipmentConfirmationRevokedRequestDataErp.consignment);
  }

  @Override
  public int hashCode() {
    return Objects.hash(reviewStatus, previousReviewStatus, signoff, confirmedAt, consignment);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ShipmentConfirmationRevokedRequestDataErp {\n");
    sb.append("    reviewStatus: ").append(toIndentedString(reviewStatus)).append("\n");
    sb.append("    previousReviewStatus: ").append(toIndentedString(previousReviewStatus)).append("\n");
    sb.append("    signoff: ").append(toIndentedString(signoff)).append("\n");
    sb.append("    confirmedAt: ").append(toIndentedString(confirmedAt)).append("\n");
    sb.append("    consignment: ").append(toIndentedString(consignment)).append("\n");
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

    // add `review_status` to the URL query string
    if (getReviewStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreview_status%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReviewStatus()))));
    }

    // add `previous_review_status` to the URL query string
    if (getPreviousReviewStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sprevious_review_status%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPreviousReviewStatus()))));
    }

    // add `signoff` to the URL query string
    if (getSignoff() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssignoff%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSignoff()))));
    }

    // add `confirmed_at` to the URL query string
    if (getConfirmedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sconfirmed_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getConfirmedAt()))));
    }

    // add `consignment` to the URL query string
    if (getConsignment() != null) {
      joiner.add(getConsignment().toUrlQueryString(prefix + "consignment" + suffix));
    }

    return joiner.toString();
  }
}

