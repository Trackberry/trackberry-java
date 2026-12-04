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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * What an inspection report found on one pallet or lot.
 */
@JsonPropertyOrder({
  InspectionResult.JSON_PROPERTY_OBJECT,
  InspectionResult.JSON_PROPERTY_ID,
  InspectionResult.JSON_PROPERTY_INSPECTION_REPORT_ID,
  InspectionResult.JSON_PROPERTY_PALLET_ID,
  InspectionResult.JSON_PROPERTY_PALLET_NUMBER,
  InspectionResult.JSON_PROPERTY_LOT_CODE,
  InspectionResult.JSON_PROPERTY_PRODUCE_NAME,
  InspectionResult.JSON_PROPERTY_VARIETY,
  InspectionResult.JSON_PROPERTY_CALIBRE,
  InspectionResult.JSON_PROPERTY_SCORE,
  InspectionResult.JSON_PROPERTY_RECOMMENDATION,
  InspectionResult.JSON_PROPERTY_DEFECTS,
  InspectionResult.JSON_PROPERTY_REMARKS,
  InspectionResult.JSON_PROPERTY_PHOTO_NUMBERS,
  InspectionResult.JSON_PROPERTY_PALLET_MATCH_APPROXIMATE,
  InspectionResult.JSON_PROPERTY_PHOTO_COUNT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class InspectionResult {
  /**
   * Always &#x60;inspection_result&#x60;.
   */
  public enum ObjectEnum {
    INSPECTION_RESULT(String.valueOf("inspection_result")),
    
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

  public static final String JSON_PROPERTY_INSPECTION_REPORT_ID = "inspection_report_id";
  @jakarta.annotation.Nonnull
  private String inspectionReportId;

  public static final String JSON_PROPERTY_PALLET_ID = "pallet_id";
  @jakarta.annotation.Nullable
  private String palletId;

  public static final String JSON_PROPERTY_PALLET_NUMBER = "pallet_number";
  @jakarta.annotation.Nullable
  private String palletNumber;

  public static final String JSON_PROPERTY_LOT_CODE = "lot_code";
  @jakarta.annotation.Nullable
  private String lotCode;

  public static final String JSON_PROPERTY_PRODUCE_NAME = "produce_name";
  @jakarta.annotation.Nullable
  private String produceName;

  public static final String JSON_PROPERTY_VARIETY = "variety";
  @jakarta.annotation.Nullable
  private String variety;

  public static final String JSON_PROPERTY_CALIBRE = "calibre";
  @jakarta.annotation.Nullable
  private String calibre;

  public static final String JSON_PROPERTY_SCORE = "score";
  @jakarta.annotation.Nullable
  private BigDecimal score;

  public static final String JSON_PROPERTY_RECOMMENDATION = "recommendation";
  @jakarta.annotation.Nullable
  private String recommendation;

  public static final String JSON_PROPERTY_DEFECTS = "defects";
  @jakarta.annotation.Nonnull
  private Map<String, Object> defects = new HashMap<>();

  public static final String JSON_PROPERTY_REMARKS = "remarks";
  @jakarta.annotation.Nullable
  private String remarks;

  public static final String JSON_PROPERTY_PHOTO_NUMBERS = "photo_numbers";
  @jakarta.annotation.Nonnull
  private List<Integer> photoNumbers = new ArrayList<>();

  public static final String JSON_PROPERTY_PALLET_MATCH_APPROXIMATE = "pallet_match_approximate";
  @jakarta.annotation.Nonnull
  private Boolean palletMatchApproximate;

  public static final String JSON_PROPERTY_PHOTO_COUNT = "photo_count";
  @jakarta.annotation.Nonnull
  private Integer photoCount;

  public InspectionResult() { 
  }

  public InspectionResult _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;inspection_result&#x60;.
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


  public InspectionResult id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The inspection result id.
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


  public InspectionResult inspectionReportId(@jakarta.annotation.Nonnull String inspectionReportId) {
    this.inspectionReportId = inspectionReportId;
    return this;
  }

  /**
   * The inspection report this result belongs to.
   * @return inspectionReportId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_INSPECTION_REPORT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getInspectionReportId() {
    return inspectionReportId;
  }


  @JsonProperty(value = JSON_PROPERTY_INSPECTION_REPORT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setInspectionReportId(@jakarta.annotation.Nonnull String inspectionReportId) {
    this.inspectionReportId = inspectionReportId;
  }


  public InspectionResult palletId(@jakarta.annotation.Nullable String palletId) {
    this.palletId = palletId;
    return this;
  }

  /**
   * The pallet Trackberry matched the result to. Null when it matched none.
   * @return palletId
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PALLET_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPalletId() {
    return palletId;
  }


  @JsonProperty(value = JSON_PROPERTY_PALLET_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPalletId(@jakarta.annotation.Nullable String palletId) {
    this.palletId = palletId;
  }


  public InspectionResult palletNumber(@jakarta.annotation.Nullable String palletNumber) {
    this.palletNumber = palletNumber;
    return this;
  }

  /**
   * The pallet number as written on the report.
   * @return palletNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PALLET_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPalletNumber() {
    return palletNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_PALLET_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPalletNumber(@jakarta.annotation.Nullable String palletNumber) {
    this.palletNumber = palletNumber;
  }


  public InspectionResult lotCode(@jakarta.annotation.Nullable String lotCode) {
    this.lotCode = lotCode;
    return this;
  }

  /**
   * The lot code as written on the report.
   * @return lotCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LOT_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getLotCode() {
    return lotCode;
  }


  @JsonProperty(value = JSON_PROPERTY_LOT_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLotCode(@jakarta.annotation.Nullable String lotCode) {
    this.lotCode = lotCode;
  }


  public InspectionResult produceName(@jakarta.annotation.Nullable String produceName) {
    this.produceName = produceName;
    return this;
  }

  /**
   * The produce inspected.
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


  public InspectionResult variety(@jakarta.annotation.Nullable String variety) {
    this.variety = variety;
    return this;
  }

  /**
   * The variety inspected.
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


  public InspectionResult calibre(@jakarta.annotation.Nullable String calibre) {
    this.calibre = calibre;
    return this;
  }

  /**
   * The calibre inspected.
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


  public InspectionResult score(@jakarta.annotation.Nullable BigDecimal score) {
    this.score = score;
    return this;
  }

  /**
   * The score for this pallet on the 1 (discard) to 9 (excellent) scale. Null when none was given.
   * @return score
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SCORE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getScore() {
    return score;
  }


  @JsonProperty(value = JSON_PROPERTY_SCORE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setScore(@jakarta.annotation.Nullable BigDecimal score) {
    this.score = score;
  }


  public InspectionResult recommendation(@jakarta.annotation.Nullable String recommendation) {
    this.recommendation = recommendation;
    return this;
  }

  /**
   * The inspector&#39;s recommendation for this pallet, as written on the report.
   * @return recommendation
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_RECOMMENDATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getRecommendation() {
    return recommendation;
  }


  @JsonProperty(value = JSON_PROPERTY_RECOMMENDATION, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRecommendation(@jakarta.annotation.Nullable String recommendation) {
    this.recommendation = recommendation;
  }


  public InspectionResult defects(@jakarta.annotation.Nonnull Map<String, Object> defects) {
    this.defects = defects;
    return this;
  }

  public InspectionResult putDefectsItem(String key, Object defectsItem) {
    if (this.defects == null) {
      this.defects = new HashMap<>();
    }
    this.defects.put(key, defectsItem);
    return this;
  }

  /**
   * The defects found, as defect name to the amount written on the report. Empty when none were listed.
   * @return defects
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DEFECTS, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public Map<String, Object> getDefects() {
    return defects;
  }


  @JsonProperty(value = JSON_PROPERTY_DEFECTS, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public void setDefects(@jakarta.annotation.Nonnull Map<String, Object> defects) {
    this.defects = defects;
  }


  public InspectionResult remarks(@jakarta.annotation.Nullable String remarks) {
    this.remarks = remarks;
    return this;
  }

  /**
   * The inspector&#39;s remarks on this pallet.
   * @return remarks
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_REMARKS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getRemarks() {
    return remarks;
  }


  @JsonProperty(value = JSON_PROPERTY_REMARKS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRemarks(@jakarta.annotation.Nullable String remarks) {
    this.remarks = remarks;
  }


  public InspectionResult photoNumbers(@jakarta.annotation.Nonnull List<Integer> photoNumbers) {
    this.photoNumbers = photoNumbers;
    return this;
  }

  public InspectionResult addPhotoNumbersItem(Integer photoNumbersItem) {
    if (this.photoNumbers == null) {
      this.photoNumbers = new ArrayList<>();
    }
    this.photoNumbers.add(photoNumbersItem);
    return this;
  }

  /**
   * The numbers the report gives to this pallet&#39;s photos.
   * @return photoNumbers
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PHOTO_NUMBERS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<Integer> getPhotoNumbers() {
    return photoNumbers;
  }


  @JsonProperty(value = JSON_PROPERTY_PHOTO_NUMBERS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPhotoNumbers(@jakarta.annotation.Nonnull List<Integer> photoNumbers) {
    this.photoNumbers = photoNumbers;
  }


  public InspectionResult palletMatchApproximate(@jakarta.annotation.Nonnull Boolean palletMatchApproximate) {
    this.palletMatchApproximate = palletMatchApproximate;
    return this;
  }

  /**
   * True when the pallet match was a best guess rather than an exact pallet number.
   * @return palletMatchApproximate
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PALLET_MATCH_APPROXIMATE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getPalletMatchApproximate() {
    return palletMatchApproximate;
  }


  @JsonProperty(value = JSON_PROPERTY_PALLET_MATCH_APPROXIMATE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPalletMatchApproximate(@jakarta.annotation.Nonnull Boolean palletMatchApproximate) {
    this.palletMatchApproximate = palletMatchApproximate;
  }


  public InspectionResult photoCount(@jakarta.annotation.Nonnull Integer photoCount) {
    this.photoCount = photoCount;
    return this;
  }

  /**
   * How many photos are attached to this result. The photos themselves are not served.
   * @return photoCount
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PHOTO_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getPhotoCount() {
    return photoCount;
  }


  @JsonProperty(value = JSON_PROPERTY_PHOTO_COUNT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPhotoCount(@jakarta.annotation.Nonnull Integer photoCount) {
    this.photoCount = photoCount;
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
  public InspectionResult putAdditionalProperty(String key, Object value) {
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
   * Return true if this InspectionResult object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    InspectionResult inspectionResult = (InspectionResult) o;
    return Objects.equals(this._object, inspectionResult._object) &&
        Objects.equals(this.id, inspectionResult.id) &&
        Objects.equals(this.inspectionReportId, inspectionResult.inspectionReportId) &&
        Objects.equals(this.palletId, inspectionResult.palletId) &&
        Objects.equals(this.palletNumber, inspectionResult.palletNumber) &&
        Objects.equals(this.lotCode, inspectionResult.lotCode) &&
        Objects.equals(this.produceName, inspectionResult.produceName) &&
        Objects.equals(this.variety, inspectionResult.variety) &&
        Objects.equals(this.calibre, inspectionResult.calibre) &&
        Objects.equals(this.score, inspectionResult.score) &&
        Objects.equals(this.recommendation, inspectionResult.recommendation) &&
        Objects.equals(this.defects, inspectionResult.defects) &&
        Objects.equals(this.remarks, inspectionResult.remarks) &&
        Objects.equals(this.photoNumbers, inspectionResult.photoNumbers) &&
        Objects.equals(this.palletMatchApproximate, inspectionResult.palletMatchApproximate) &&
        Objects.equals(this.photoCount, inspectionResult.photoCount)&&
        Objects.equals(this.additionalProperties, inspectionResult.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, inspectionReportId, palletId, palletNumber, lotCode, produceName, variety, calibre, score, recommendation, defects, remarks, photoNumbers, palletMatchApproximate, photoCount, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class InspectionResult {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    inspectionReportId: ").append(toIndentedString(inspectionReportId)).append("\n");
    sb.append("    palletId: ").append(toIndentedString(palletId)).append("\n");
    sb.append("    palletNumber: ").append(toIndentedString(palletNumber)).append("\n");
    sb.append("    lotCode: ").append(toIndentedString(lotCode)).append("\n");
    sb.append("    produceName: ").append(toIndentedString(produceName)).append("\n");
    sb.append("    variety: ").append(toIndentedString(variety)).append("\n");
    sb.append("    calibre: ").append(toIndentedString(calibre)).append("\n");
    sb.append("    score: ").append(toIndentedString(score)).append("\n");
    sb.append("    recommendation: ").append(toIndentedString(recommendation)).append("\n");
    sb.append("    defects: ").append(toIndentedString(defects)).append("\n");
    sb.append("    remarks: ").append(toIndentedString(remarks)).append("\n");
    sb.append("    photoNumbers: ").append(toIndentedString(photoNumbers)).append("\n");
    sb.append("    palletMatchApproximate: ").append(toIndentedString(palletMatchApproximate)).append("\n");
    sb.append("    photoCount: ").append(toIndentedString(photoCount)).append("\n");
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

    // add `inspection_report_id` to the URL query string
    if (getInspectionReportId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sinspection_report_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getInspectionReportId()))));
    }

    // add `pallet_id` to the URL query string
    if (getPalletId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spallet_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPalletId()))));
    }

    // add `pallet_number` to the URL query string
    if (getPalletNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spallet_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPalletNumber()))));
    }

    // add `lot_code` to the URL query string
    if (getLotCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slot_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLotCode()))));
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

    // add `score` to the URL query string
    if (getScore() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sscore%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getScore()))));
    }

    // add `recommendation` to the URL query string
    if (getRecommendation() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%srecommendation%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getRecommendation()))));
    }

    // add `defects` to the URL query string
    if (getDefects() != null) {
      for (String _key : getDefects().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sdefects%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getDefects().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getDefects().get(_key)))));
      }
    }

    // add `remarks` to the URL query string
    if (getRemarks() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sremarks%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getRemarks()))));
    }

    // add `photo_numbers` to the URL query string
    if (getPhotoNumbers() != null) {
      for (int i = 0; i < getPhotoNumbers().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sphoto_numbers%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getPhotoNumbers().get(i)))));
      }
    }

    // add `pallet_match_approximate` to the URL query string
    if (getPalletMatchApproximate() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spallet_match_approximate%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPalletMatchApproximate()))));
    }

    // add `photo_count` to the URL query string
    if (getPhotoCount() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sphoto_count%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPhotoCount()))));
    }

    return joiner.toString();
  }
}

