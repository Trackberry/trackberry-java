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
import com.trackberry.client.model.ShipmentMapDataPositionTrailInner;
import com.trackberry.client.model.ShipmentMapDataRouteSegmentsInner;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * What a map draws for one shipment. The keys are camelCase because they are the names the shipment page&#39;s own map reads. All longitudes share one continuous scale: they can run past 180 or below -180 when a route crosses the antimeridian, which map libraries draw correctly.
 */
@JsonPropertyOrder({
  ShipmentMapData.JSON_PROPERTY_ROUTE_SEGMENTS,
  ShipmentMapData.JSON_PROPERTY_LOCATIONS,
  ShipmentMapData.JSON_PROPERTY_VESSEL_CALLS,
  ShipmentMapData.JSON_PROPERTY_ROUTE_SPLIT,
  ShipmentMapData.JSON_PROPERTY_POSITION_TRAIL,
  ShipmentMapData.JSON_PROPERTY_VESSEL_MARKER,
  ShipmentMapData.JSON_PROPERTY_VESSEL_NAME,
  ShipmentMapData.JSON_PROPERTY_AIR_ROUTE
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ShipmentMapData {
  public static final String JSON_PROPERTY_ROUTE_SEGMENTS = "routeSegments";
  @jakarta.annotation.Nonnull
  private List<ShipmentMapDataRouteSegmentsInner> routeSegments = new ArrayList<>();

  public static final String JSON_PROPERTY_LOCATIONS = "locations";
  @jakarta.annotation.Nonnull
  private List<Map<String, Object>> locations = new ArrayList<>();

  public static final String JSON_PROPERTY_VESSEL_CALLS = "vesselCalls";
  @jakarta.annotation.Nonnull
  private List<Map<String, Object>> vesselCalls = new ArrayList<>();

  public static final String JSON_PROPERTY_ROUTE_SPLIT = "routeSplit";
  @jakarta.annotation.Nonnull
  private Map<String, Object> routeSplit = new HashMap<>();

  public static final String JSON_PROPERTY_POSITION_TRAIL = "positionTrail";
  @jakarta.annotation.Nonnull
  private List<ShipmentMapDataPositionTrailInner> positionTrail = new ArrayList<>();

  public static final String JSON_PROPERTY_VESSEL_MARKER = "vesselMarker";
  @jakarta.annotation.Nonnull
  private Map<String, Object> vesselMarker = new HashMap<>();

  public static final String JSON_PROPERTY_VESSEL_NAME = "vesselName";
  @jakarta.annotation.Nullable
  private String vesselName;

  public static final String JSON_PROPERTY_AIR_ROUTE = "airRoute";
  @jakarta.annotation.Nonnull
  private Boolean airRoute;

  public ShipmentMapData() { 
  }

  public ShipmentMapData routeSegments(@jakarta.annotation.Nonnull List<ShipmentMapDataRouteSegmentsInner> routeSegments) {
    this.routeSegments = routeSegments;
    return this;
  }

  public ShipmentMapData addRouteSegmentsItem(ShipmentMapDataRouteSegmentsInner routeSegmentsItem) {
    if (this.routeSegments == null) {
      this.routeSegments = new ArrayList<>();
    }
    this.routeSegments.add(routeSegmentsItem);
    return this;
  }

  /**
   * The route as lines, one per leg, in travel order.
   * @return routeSegments
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ROUTE_SEGMENTS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ShipmentMapDataRouteSegmentsInner> getRouteSegments() {
    return routeSegments;
  }


  @JsonProperty(value = JSON_PROPERTY_ROUTE_SEGMENTS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setRouteSegments(@jakarta.annotation.Nonnull List<ShipmentMapDataRouteSegmentsInner> routeSegments) {
    this.routeSegments = routeSegments;
  }


  public ShipmentMapData locations(@jakarta.annotation.Nonnull List<Map<String, Object>> locations) {
    this.locations = locations;
    return this;
  }

  public ShipmentMapData addLocationsItem(Map<String, Object> locationsItem) {
    if (this.locations == null) {
      this.locations = new ArrayList<>();
    }
    this.locations.add(locationsItem);
    return this;
  }

  /**
   * The carrier&#39;s ports on the route. Each item has &#x60;name&#x60;, &#x60;type&#x60; (&#x60;pol&#x60; for the port of loading, &#x60;pod&#x60; for the port of discharge, &#x60;transshipment&#x60; where the cargo changes vessel, &#x60;port_call&#x60; where the ship calls and the cargo stays aboard), &#x60;locode&#x60;, &#x60;country&#x60; and &#x60;coordinates&#x60; (a point with &#x60;lat&#x60; and &#x60;lng&#x60;). A &#x60;transshipment&#x60; whose two ships are both named also has &#x60;vesselChange&#x60;, with the &#x60;from&#x60; and &#x60;to&#x60; vessel names. A key the carrier did not publish is left out.
   * @return locations
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_LOCATIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<Map<String, Object>> getLocations() {
    return locations;
  }


  @JsonProperty(value = JSON_PROPERTY_LOCATIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLocations(@jakarta.annotation.Nonnull List<Map<String, Object>> locations) {
    this.locations = locations;
  }


  public ShipmentMapData vesselCalls(@jakarta.annotation.Nonnull List<Map<String, Object>> vesselCalls) {
    this.vesselCalls = vesselCalls;
    return this;
  }

  public ShipmentMapData addVesselCallsItem(Map<String, Object> vesselCallsItem) {
    if (this.vesselCalls == null) {
      this.vesselCalls = new ArrayList<>();
    }
    this.vesselCalls.add(vesselCallsItem);
    return this;
  }

  /**
   * Upcoming calls of the vessel at ports the carrier&#39;s route does not name. Each item has &#x60;name&#x60;, &#x60;coordinates&#x60; and, when known, &#x60;locode&#x60; and &#x60;date&#x60; (for example &#x60;Due 12 Oct&#x60;). The vessel&#39;s own schedule, not the carrier&#39;s.
   * @return vesselCalls
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_VESSEL_CALLS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<Map<String, Object>> getVesselCalls() {
    return vesselCalls;
  }


  @JsonProperty(value = JSON_PROPERTY_VESSEL_CALLS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setVesselCalls(@jakarta.annotation.Nonnull List<Map<String, Object>> vesselCalls) {
    this.vesselCalls = vesselCalls;
  }


  public ShipmentMapData routeSplit(@jakarta.annotation.Nonnull Map<String, Object> routeSplit) {
    this.routeSplit = routeSplit;
    return this;
  }

  public ShipmentMapData putRouteSplitItem(String key, Object routeSplitItem) {
    if (this.routeSplit == null) {
      this.routeSplit = new HashMap<>();
    }
    this.routeSplit.put(key, routeSplitItem);
    return this;
  }

  /**
   * Where the line stops being travelled and starts being remaining: &#x60;segmentIndex&#x60; and &#x60;pointIndex&#x60; name the point in &#x60;routeSegments&#x60;, &#x60;position&#x60; is its coordinates. An empty object when nothing says how far the cargo has come, in which case the whole route is remaining.
   * @return routeSplit
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ROUTE_SPLIT, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public Map<String, Object> getRouteSplit() {
    return routeSplit;
  }


  @JsonProperty(value = JSON_PROPERTY_ROUTE_SPLIT, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public void setRouteSplit(@jakarta.annotation.Nonnull Map<String, Object> routeSplit) {
    this.routeSplit = routeSplit;
  }


  public ShipmentMapData positionTrail(@jakarta.annotation.Nonnull List<ShipmentMapDataPositionTrailInner> positionTrail) {
    this.positionTrail = positionTrail;
    return this;
  }

  public ShipmentMapData addPositionTrailItem(ShipmentMapDataPositionTrailInner positionTrailItem) {
    if (this.positionTrail == null) {
      this.positionTrail = new ArrayList<>();
    }
    this.positionTrail.add(positionTrailItem);
    return this;
  }

  /**
   * The vessel&#39;s recorded positions, oldest first.
   * @return positionTrail
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_POSITION_TRAIL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<ShipmentMapDataPositionTrailInner> getPositionTrail() {
    return positionTrail;
  }


  @JsonProperty(value = JSON_PROPERTY_POSITION_TRAIL, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPositionTrail(@jakarta.annotation.Nonnull List<ShipmentMapDataPositionTrailInner> positionTrail) {
    this.positionTrail = positionTrail;
  }


  public ShipmentMapData vesselMarker(@jakarta.annotation.Nonnull Map<String, Object> vesselMarker) {
    this.vesselMarker = vesselMarker;
    return this;
  }

  public ShipmentMapData putVesselMarkerItem(String key, Object vesselMarkerItem) {
    if (this.vesselMarker == null) {
      this.vesselMarker = new HashMap<>();
    }
    this.vesselMarker.put(key, vesselMarkerItem);
    return this;
  }

  /**
   * Where to put the vessel (or aircraft) marker: &#x60;lat&#x60;, &#x60;lng&#x60;, &#x60;source&#x60; (&#x60;fix&#x60; for a recorded position, &#x60;reported&#x60; for the carrier&#39;s estimate along its route, &#x60;port&#x60; for the last port seen when the cargo is on land), &#x60;seenAt&#x60; (how long ago, for a recorded position) and &#x60;heading&#x60; in compass degrees (null when unknown). An empty object when there is no position.
   * @return vesselMarker
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_VESSEL_MARKER, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public Map<String, Object> getVesselMarker() {
    return vesselMarker;
  }


  @JsonProperty(value = JSON_PROPERTY_VESSEL_MARKER, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public void setVesselMarker(@jakarta.annotation.Nonnull Map<String, Object> vesselMarker) {
    this.vesselMarker = vesselMarker;
  }


  public ShipmentMapData vesselName(@jakarta.annotation.Nullable String vesselName) {
    this.vesselName = vesselName;
    return this;
  }

  /**
   * The vessel or flight the carrier names last. Null when it names none.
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


  public ShipmentMapData airRoute(@jakarta.annotation.Nonnull Boolean airRoute) {
    this.airRoute = airRoute;
    return this;
  }

  /**
   * True when every line of the route is an air leg, so the marker is an aircraft.
   * @return airRoute
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_AIR_ROUTE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getAirRoute() {
    return airRoute;
  }


  @JsonProperty(value = JSON_PROPERTY_AIR_ROUTE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAirRoute(@jakarta.annotation.Nonnull Boolean airRoute) {
    this.airRoute = airRoute;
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
  public ShipmentMapData putAdditionalProperty(String key, Object value) {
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
   * Return true if this ShipmentMapData object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ShipmentMapData shipmentMapData = (ShipmentMapData) o;
    return Objects.equals(this.routeSegments, shipmentMapData.routeSegments) &&
        Objects.equals(this.locations, shipmentMapData.locations) &&
        Objects.equals(this.vesselCalls, shipmentMapData.vesselCalls) &&
        Objects.equals(this.routeSplit, shipmentMapData.routeSplit) &&
        Objects.equals(this.positionTrail, shipmentMapData.positionTrail) &&
        Objects.equals(this.vesselMarker, shipmentMapData.vesselMarker) &&
        Objects.equals(this.vesselName, shipmentMapData.vesselName) &&
        Objects.equals(this.airRoute, shipmentMapData.airRoute)&&
        Objects.equals(this.additionalProperties, shipmentMapData.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(routeSegments, locations, vesselCalls, routeSplit, positionTrail, vesselMarker, vesselName, airRoute, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ShipmentMapData {\n");
    sb.append("    routeSegments: ").append(toIndentedString(routeSegments)).append("\n");
    sb.append("    locations: ").append(toIndentedString(locations)).append("\n");
    sb.append("    vesselCalls: ").append(toIndentedString(vesselCalls)).append("\n");
    sb.append("    routeSplit: ").append(toIndentedString(routeSplit)).append("\n");
    sb.append("    positionTrail: ").append(toIndentedString(positionTrail)).append("\n");
    sb.append("    vesselMarker: ").append(toIndentedString(vesselMarker)).append("\n");
    sb.append("    vesselName: ").append(toIndentedString(vesselName)).append("\n");
    sb.append("    airRoute: ").append(toIndentedString(airRoute)).append("\n");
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

    // add `routeSegments` to the URL query string
    if (getRouteSegments() != null) {
      for (int i = 0; i < getRouteSegments().size(); i++) {
        if (getRouteSegments().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%srouteSegments%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getRouteSegments().get(i)))));
        }
      }
    }

    // add `locations` to the URL query string
    if (getLocations() != null) {
      for (int i = 0; i < getLocations().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%slocations%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getLocations().get(i)))));
      }
    }

    // add `vesselCalls` to the URL query string
    if (getVesselCalls() != null) {
      for (int i = 0; i < getVesselCalls().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%svesselCalls%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getVesselCalls().get(i)))));
      }
    }

    // add `routeSplit` to the URL query string
    if (getRouteSplit() != null) {
      for (String _key : getRouteSplit().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%srouteSplit%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getRouteSplit().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getRouteSplit().get(_key)))));
      }
    }

    // add `positionTrail` to the URL query string
    if (getPositionTrail() != null) {
      for (int i = 0; i < getPositionTrail().size(); i++) {
        if (getPositionTrail().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%spositionTrail%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getPositionTrail().get(i)))));
        }
      }
    }

    // add `vesselMarker` to the URL query string
    if (getVesselMarker() != null) {
      for (String _key : getVesselMarker().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%svesselMarker%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getVesselMarker().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getVesselMarker().get(_key)))));
      }
    }

    // add `vesselName` to the URL query string
    if (getVesselName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svesselName%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getVesselName()))));
    }

    // add `airRoute` to the URL query string
    if (getAirRoute() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sairRoute%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAirRoute()))));
    }

    return joiner.toString();
  }
}

