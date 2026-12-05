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
import java.time.OffsetDateTime;
import java.util.Arrays;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * One row of the events feed: a tracking event flattened for a BI tool, with its shipment&#39;s id and reference.
 */
@JsonPropertyOrder({
  EventFeedRow.JSON_PROPERTY_ID,
  EventFeedRow.JSON_PROPERTY_SHIPMENT_ID,
  EventFeedRow.JSON_PROPERTY_SHIPMENT_REFERENCE,
  EventFeedRow.JSON_PROPERTY_CONTAINER_NUMBER,
  EventFeedRow.JSON_PROPERTY_MILESTONE,
  EventFeedRow.JSON_PROPERTY_ACTUAL,
  EventFeedRow.JSON_PROPERTY_OCCURRED_AT,
  EventFeedRow.JSON_PROPERTY_LOCATION_NAME,
  EventFeedRow.JSON_PROPERTY_LOCATION_CODE,
  EventFeedRow.JSON_PROPERTY_LOCATION_COUNTRY_CODE,
  EventFeedRow.JSON_PROPERTY_VESSEL_NAME,
  EventFeedRow.JSON_PROPERTY_VESSEL_IMO,
  EventFeedRow.JSON_PROPERTY_VOYAGE,
  EventFeedRow.JSON_PROPERTY_FLIGHT_NUMBER,
  EventFeedRow.JSON_PROPERTY_LATITUDE,
  EventFeedRow.JSON_PROPERTY_LONGITUDE
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class EventFeedRow {
  public static final String JSON_PROPERTY_ID = "id";
  @jakarta.annotation.Nonnull
  private String id;

  public static final String JSON_PROPERTY_SHIPMENT_ID = "shipment_id";
  @jakarta.annotation.Nonnull
  private String shipmentId;

  public static final String JSON_PROPERTY_SHIPMENT_REFERENCE = "shipment_reference";
  @jakarta.annotation.Nonnull
  private String shipmentReference;

  public static final String JSON_PROPERTY_CONTAINER_NUMBER = "container_number";
  @jakarta.annotation.Nullable
  private String containerNumber;

  public static final String JSON_PROPERTY_MILESTONE = "milestone";
  @jakarta.annotation.Nonnull
  private String milestone;

  public static final String JSON_PROPERTY_ACTUAL = "actual";
  @jakarta.annotation.Nonnull
  private Boolean actual;

  public static final String JSON_PROPERTY_OCCURRED_AT = "occurred_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime occurredAt;

  public static final String JSON_PROPERTY_LOCATION_NAME = "location_name";
  @jakarta.annotation.Nullable
  private String locationName;

  public static final String JSON_PROPERTY_LOCATION_CODE = "location_code";
  @jakarta.annotation.Nullable
  private String locationCode;

  public static final String JSON_PROPERTY_LOCATION_COUNTRY_CODE = "location_country_code";
  @jakarta.annotation.Nullable
  private String locationCountryCode;

  public static final String JSON_PROPERTY_VESSEL_NAME = "vessel_name";
  @jakarta.annotation.Nullable
  private String vesselName;

  public static final String JSON_PROPERTY_VESSEL_IMO = "vessel_imo";
  @jakarta.annotation.Nullable
  private String vesselImo;

  public static final String JSON_PROPERTY_VOYAGE = "voyage";
  @jakarta.annotation.Nullable
  private String voyage;

  public static final String JSON_PROPERTY_FLIGHT_NUMBER = "flight_number";
  @jakarta.annotation.Nullable
  private String flightNumber;

  public static final String JSON_PROPERTY_LATITUDE = "latitude";
  @jakarta.annotation.Nullable
  private BigDecimal latitude;

  public static final String JSON_PROPERTY_LONGITUDE = "longitude";
  @jakarta.annotation.Nullable
  private BigDecimal longitude;

  public EventFeedRow() { 
  }

  public EventFeedRow id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The event id.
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


  public EventFeedRow shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
    return this;
  }

  /**
   * The shipment the event belongs to. Join to the shipments feed on &#x60;id&#x60;.
   * @return shipmentId
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getShipmentId() {
    return shipmentId;
  }


  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_ID, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setShipmentId(@jakarta.annotation.Nonnull String shipmentId) {
    this.shipmentId = shipmentId;
  }


  public EventFeedRow shipmentReference(@jakarta.annotation.Nonnull String shipmentReference) {
    this.shipmentReference = shipmentReference;
    return this;
  }

  /**
   * That shipment&#39;s Trackberry reference.
   * @return shipmentReference
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_REFERENCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getShipmentReference() {
    return shipmentReference;
  }


  @JsonProperty(value = JSON_PROPERTY_SHIPMENT_REFERENCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setShipmentReference(@jakarta.annotation.Nonnull String shipmentReference) {
    this.shipmentReference = shipmentReference;
  }


  public EventFeedRow containerNumber(@jakarta.annotation.Nullable String containerNumber) {
    this.containerNumber = containerNumber;
    return this;
  }

  /**
   * The container the event is about. Null for events on the whole shipment, and for air.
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


  public EventFeedRow milestone(@jakarta.annotation.Nonnull String milestone) {
    this.milestone = milestone;
    return this;
  }

  /**
   * What happened, for example &#x60;loaded&#x60;, &#x60;departed&#x60;, &#x60;arrived&#x60;, &#x60;discharged&#x60;, &#x60;gate_out&#x60;, &#x60;empty_return&#x60;. New milestones may be added.
   * @return milestone
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_MILESTONE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getMilestone() {
    return milestone;
  }


  @JsonProperty(value = JSON_PROPERTY_MILESTONE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setMilestone(@jakarta.annotation.Nonnull String milestone) {
    this.milestone = milestone;
  }


  public EventFeedRow actual(@jakarta.annotation.Nonnull Boolean actual) {
    this.actual = actual;
    return this;
  }

  /**
   * True when it happened, false when it is an estimate.
   * @return actual
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ACTUAL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getActual() {
    return actual;
  }


  @JsonProperty(value = JSON_PROPERTY_ACTUAL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setActual(@jakarta.annotation.Nonnull Boolean actual) {
    this.actual = actual;
  }


  public EventFeedRow occurredAt(@jakarta.annotation.Nullable OffsetDateTime occurredAt) {
    this.occurredAt = occurredAt;
    return this;
  }

  /**
   * When it happened or is expected, in UTC.
   * @return occurredAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_OCCURRED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getOccurredAt() {
    return occurredAt;
  }


  @JsonProperty(value = JSON_PROPERTY_OCCURRED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOccurredAt(@jakarta.annotation.Nullable OffsetDateTime occurredAt) {
    this.occurredAt = occurredAt;
  }


  public EventFeedRow locationName(@jakarta.annotation.Nullable String locationName) {
    this.locationName = locationName;
    return this;
  }

  /**
   * Where it happened, as the carrier names the place.
   * @return locationName
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LOCATION_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getLocationName() {
    return locationName;
  }


  @JsonProperty(value = JSON_PROPERTY_LOCATION_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLocationName(@jakarta.annotation.Nullable String locationName) {
    this.locationName = locationName;
  }


  public EventFeedRow locationCode(@jakarta.annotation.Nullable String locationCode) {
    this.locationCode = locationCode;
    return this;
  }

  /**
   * The UN/LOCODE or airport code of the place, when known.
   * @return locationCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LOCATION_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getLocationCode() {
    return locationCode;
  }


  @JsonProperty(value = JSON_PROPERTY_LOCATION_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLocationCode(@jakarta.annotation.Nullable String locationCode) {
    this.locationCode = locationCode;
  }


  public EventFeedRow locationCountryCode(@jakarta.annotation.Nullable String locationCountryCode) {
    this.locationCountryCode = locationCountryCode;
    return this;
  }

  /**
   * The two-letter country code of the place.
   * @return locationCountryCode
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LOCATION_COUNTRY_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getLocationCountryCode() {
    return locationCountryCode;
  }


  @JsonProperty(value = JSON_PROPERTY_LOCATION_COUNTRY_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLocationCountryCode(@jakarta.annotation.Nullable String locationCountryCode) {
    this.locationCountryCode = locationCountryCode;
  }


  public EventFeedRow vesselName(@jakarta.annotation.Nullable String vesselName) {
    this.vesselName = vesselName;
    return this;
  }

  /**
   * The vessel involved, for ocean events.
   * @return vesselName
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VESSEL_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getVesselName() {
    return vesselName;
  }


  @JsonProperty(value = JSON_PROPERTY_VESSEL_NAME, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setVesselName(@jakarta.annotation.Nullable String vesselName) {
    this.vesselName = vesselName;
  }


  public EventFeedRow vesselImo(@jakarta.annotation.Nullable String vesselImo) {
    this.vesselImo = vesselImo;
    return this;
  }

  /**
   * The vessel&#39;s IMO number.
   * @return vesselImo
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VESSEL_IMO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getVesselImo() {
    return vesselImo;
  }


  @JsonProperty(value = JSON_PROPERTY_VESSEL_IMO, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setVesselImo(@jakarta.annotation.Nullable String vesselImo) {
    this.vesselImo = vesselImo;
  }


  public EventFeedRow voyage(@jakarta.annotation.Nullable String voyage) {
    this.voyage = voyage;
    return this;
  }

  /**
   * The voyage number.
   * @return voyage
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VOYAGE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getVoyage() {
    return voyage;
  }


  @JsonProperty(value = JSON_PROPERTY_VOYAGE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setVoyage(@jakarta.annotation.Nullable String voyage) {
    this.voyage = voyage;
  }


  public EventFeedRow flightNumber(@jakarta.annotation.Nullable String flightNumber) {
    this.flightNumber = flightNumber;
    return this;
  }

  /**
   * The flight number, for air events.
   * @return flightNumber
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FLIGHT_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getFlightNumber() {
    return flightNumber;
  }


  @JsonProperty(value = JSON_PROPERTY_FLIGHT_NUMBER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setFlightNumber(@jakarta.annotation.Nullable String flightNumber) {
    this.flightNumber = flightNumber;
  }


  public EventFeedRow latitude(@jakarta.annotation.Nullable BigDecimal latitude) {
    this.latitude = latitude;
    return this;
  }

  /**
   * Latitude of the event, when the carrier gave a position.
   * @return latitude
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LATITUDE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getLatitude() {
    return latitude;
  }


  @JsonProperty(value = JSON_PROPERTY_LATITUDE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLatitude(@jakarta.annotation.Nullable BigDecimal latitude) {
    this.latitude = latitude;
  }


  public EventFeedRow longitude(@jakarta.annotation.Nullable BigDecimal longitude) {
    this.longitude = longitude;
    return this;
  }

  /**
   * Longitude of the event, when the carrier gave a position.
   * @return longitude
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LONGITUDE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getLongitude() {
    return longitude;
  }


  @JsonProperty(value = JSON_PROPERTY_LONGITUDE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLongitude(@jakarta.annotation.Nullable BigDecimal longitude) {
    this.longitude = longitude;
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
  public EventFeedRow putAdditionalProperty(String key, Object value) {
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
   * Return true if this EventFeedRow object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    EventFeedRow eventFeedRow = (EventFeedRow) o;
    return Objects.equals(this.id, eventFeedRow.id) &&
        Objects.equals(this.shipmentId, eventFeedRow.shipmentId) &&
        Objects.equals(this.shipmentReference, eventFeedRow.shipmentReference) &&
        Objects.equals(this.containerNumber, eventFeedRow.containerNumber) &&
        Objects.equals(this.milestone, eventFeedRow.milestone) &&
        Objects.equals(this.actual, eventFeedRow.actual) &&
        Objects.equals(this.occurredAt, eventFeedRow.occurredAt) &&
        Objects.equals(this.locationName, eventFeedRow.locationName) &&
        Objects.equals(this.locationCode, eventFeedRow.locationCode) &&
        Objects.equals(this.locationCountryCode, eventFeedRow.locationCountryCode) &&
        Objects.equals(this.vesselName, eventFeedRow.vesselName) &&
        Objects.equals(this.vesselImo, eventFeedRow.vesselImo) &&
        Objects.equals(this.voyage, eventFeedRow.voyage) &&
        Objects.equals(this.flightNumber, eventFeedRow.flightNumber) &&
        Objects.equals(this.latitude, eventFeedRow.latitude) &&
        Objects.equals(this.longitude, eventFeedRow.longitude)&&
        Objects.equals(this.additionalProperties, eventFeedRow.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, shipmentId, shipmentReference, containerNumber, milestone, actual, occurredAt, locationName, locationCode, locationCountryCode, vesselName, vesselImo, voyage, flightNumber, latitude, longitude, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class EventFeedRow {\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    shipmentId: ").append(toIndentedString(shipmentId)).append("\n");
    sb.append("    shipmentReference: ").append(toIndentedString(shipmentReference)).append("\n");
    sb.append("    containerNumber: ").append(toIndentedString(containerNumber)).append("\n");
    sb.append("    milestone: ").append(toIndentedString(milestone)).append("\n");
    sb.append("    actual: ").append(toIndentedString(actual)).append("\n");
    sb.append("    occurredAt: ").append(toIndentedString(occurredAt)).append("\n");
    sb.append("    locationName: ").append(toIndentedString(locationName)).append("\n");
    sb.append("    locationCode: ").append(toIndentedString(locationCode)).append("\n");
    sb.append("    locationCountryCode: ").append(toIndentedString(locationCountryCode)).append("\n");
    sb.append("    vesselName: ").append(toIndentedString(vesselName)).append("\n");
    sb.append("    vesselImo: ").append(toIndentedString(vesselImo)).append("\n");
    sb.append("    voyage: ").append(toIndentedString(voyage)).append("\n");
    sb.append("    flightNumber: ").append(toIndentedString(flightNumber)).append("\n");
    sb.append("    latitude: ").append(toIndentedString(latitude)).append("\n");
    sb.append("    longitude: ").append(toIndentedString(longitude)).append("\n");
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

    // add `id` to the URL query string
    if (getId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sid%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getId()))));
    }

    // add `shipment_id` to the URL query string
    if (getShipmentId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentId()))));
    }

    // add `shipment_reference` to the URL query string
    if (getShipmentReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sshipment_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getShipmentReference()))));
    }

    // add `container_number` to the URL query string
    if (getContainerNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scontainer_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getContainerNumber()))));
    }

    // add `milestone` to the URL query string
    if (getMilestone() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%smilestone%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getMilestone()))));
    }

    // add `actual` to the URL query string
    if (getActual() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sactual%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getActual()))));
    }

    // add `occurred_at` to the URL query string
    if (getOccurredAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soccurred_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOccurredAt()))));
    }

    // add `location_name` to the URL query string
    if (getLocationName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slocation_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLocationName()))));
    }

    // add `location_code` to the URL query string
    if (getLocationCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slocation_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLocationCode()))));
    }

    // add `location_country_code` to the URL query string
    if (getLocationCountryCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slocation_country_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLocationCountryCode()))));
    }

    // add `vessel_name` to the URL query string
    if (getVesselName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svessel_name%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getVesselName()))));
    }

    // add `vessel_imo` to the URL query string
    if (getVesselImo() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svessel_imo%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getVesselImo()))));
    }

    // add `voyage` to the URL query string
    if (getVoyage() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svoyage%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getVoyage()))));
    }

    // add `flight_number` to the URL query string
    if (getFlightNumber() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sflight_number%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getFlightNumber()))));
    }

    // add `latitude` to the URL query string
    if (getLatitude() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slatitude%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLatitude()))));
    }

    // add `longitude` to the URL query string
    if (getLongitude() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%slongitude%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLongitude()))));
    }

    return joiner.toString();
  }
}

