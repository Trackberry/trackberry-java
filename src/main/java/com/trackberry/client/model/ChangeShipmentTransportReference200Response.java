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
import com.trackberry.client.model.Container;
import com.trackberry.client.model.Label;
import com.trackberry.client.model.Place;
import com.trackberry.client.model.ShipmentCargo;
import com.trackberry.client.model.ShipmentCarrier;
import com.trackberry.client.model.ShipmentChecks;
import com.trackberry.client.model.ShipmentCompany;
import com.trackberry.client.model.ShipmentDeliveryPlace;
import com.trackberry.client.model.ShipmentParties;
import com.trackberry.client.model.ShipmentSupplier;
import com.trackberry.client.model.ShipmentTracking;
import com.trackberry.client.model.ShipmentWarehouse;
import com.trackberry.client.model.VesselTracking;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * ChangeShipmentTransportReference200Response
 */
@JsonPropertyOrder({
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_OBJECT,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ID,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_REFERENCE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ERP_REFERENCE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ERP_STATUS,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_TRANSPORT_REFERENCE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_TRANSPORT_REFERENCE_TYPE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_TRANSPORT_TYPE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_LOAD_TYPE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_HOUSE_BL,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_FORWARDER_REFERENCE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_FORWARDER_ETA,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_CARGO_TYPE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_TEMPERATURE_CELSIUS,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_STATUS,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ARCHIVED,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ARCHIVED_AT,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_VALIDATED_AT,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_APPROVED_AT,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ORIGIN,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_DESTINATION,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ETD,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ETA,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_EFFECTIVE_ETA,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ORIGINAL_ETA,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_PREDICTED_ETA,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_AVAILABILITY_DATE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_CARRIER,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_TRACKING,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_VESSEL_TRACKING,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_PARTIES,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_DELIVERY_PLACE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_SUPPLIER,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_FORWARDER,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_CUSTOMER,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_WAREHOUSE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_DEAL_TYPE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_DEAL_TYPE_SOURCE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_PRODUCE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_ORGANIC,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_CARGO,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_CONTAINERS,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_LABELS,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_CHECKS,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_NOTES,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_PUBLIC_TRACKING_URL,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_CREATED_AT,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_UPDATED_AT,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_CHANGED,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_PREVIOUS_TRANSPORT_REFERENCE,
  ChangeShipmentTransportReference200Response.JSON_PROPERTY_TRACKING_RESTARTED
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class ChangeShipmentTransportReference200Response {
  /**
   * Always &#x60;shipment&#x60;.
   */
  public enum ObjectEnum {
    SHIPMENT(String.valueOf("shipment")),
    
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

  public static final String JSON_PROPERTY_REFERENCE = "reference";
  @jakarta.annotation.Nonnull
  private String reference;

  public static final String JSON_PROPERTY_ERP_REFERENCE = "erp_reference";
  @jakarta.annotation.Nullable
  private String erpReference;

  /**
   * Where the shipment stands for the ERP, the value the &#x60;erp_status&#x60; filter of &#x60;list_shipments&#x60; matches and &#x60;get_erp_consignment&#x60; gives as &#x60;review_status&#x60;: &#x60;needs_review&#x60; (a blocking check, or an admin&#39;s confirmation, holds it back), &#x60;ready&#x60; (import it), &#x60;exported&#x60; (the ERP has it as it is), &#x60;changed_since_export&#x60; (the ERP has it, and its figures changed since) or &#x60;erp_failed&#x60; (the ERP reported it could not import it, and an error is still open). A poll over several statuses can tell them apart from the list, without one &#x60;get_erp_consignment&#x60; call per shipment.
   */
  public enum ErpStatusEnum {
    NEEDS_REVIEW(String.valueOf("needs_review")),
    
    READY(String.valueOf("ready")),
    
    EXPORTED(String.valueOf("exported")),
    
    CHANGED_SINCE_EXPORT(String.valueOf("changed_since_export")),
    
    ERP_FAILED(String.valueOf("erp_failed")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    ErpStatusEnum(String value) {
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
    public static ErpStatusEnum fromValue(String value) {
      for (ErpStatusEnum b : ErpStatusEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_ERP_STATUS = "erp_status";
  @jakarta.annotation.Nonnull
  private ErpStatusEnum erpStatus;

  public static final String JSON_PROPERTY_TRANSPORT_REFERENCE = "transport_reference";
  @jakarta.annotation.Nullable
  private String transportReference;

  /**
   * What kind of number &#x60;transport_reference&#x60; is (a container number, an air waybill or a bill of lading), or null when it is blank or matches none of them.
   */
  public enum TransportReferenceTypeEnum {
    CONTAINER(String.valueOf("container")),
    
    AWB(String.valueOf("awb")),
    
    BILL_OF_LADING(String.valueOf("bill_of_lading")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    TransportReferenceTypeEnum(String value) {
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
    public static TransportReferenceTypeEnum fromValue(String value) {
      for (TransportReferenceTypeEnum b : TransportReferenceTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_TRANSPORT_REFERENCE_TYPE = "transport_reference_type";
  @jakarta.annotation.Nullable
  private TransportReferenceTypeEnum transportReferenceType;

  /**
   * How the cargo travels. Only ocean and air shipments are tracked with a carrier feed. Null when not yet known.
   */
  public enum TransportTypeEnum {
    OCEAN(String.valueOf("ocean")),
    
    AIR(String.valueOf("air")),
    
    ROAD(String.valueOf("road")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    TransportTypeEnum(String value) {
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
    public static TransportTypeEnum fromValue(String value) {
      for (TransportTypeEnum b : TransportTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_TRANSPORT_TYPE = "transport_type";
  @jakarta.annotation.Nullable
  private TransportTypeEnum transportType;

  /**
   * Whether an ocean shipment fills its own container (&#x60;fcl&#x60;) or shares one with other cargo (&#x60;lcl&#x60;). An LCL shipment travels in the forwarder&#39;s consolidation container, so it has no free time of its own and its &#x60;house_bl&#x60; is never used for carrier tracking. Null when not set, and for air and road.
   */
  public enum LoadTypeEnum {
    FCL(String.valueOf("fcl")),
    
    LCL(String.valueOf("lcl")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    LoadTypeEnum(String value) {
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
    public static LoadTypeEnum fromValue(String value) {
      for (LoadTypeEnum b : LoadTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_LOAD_TYPE = "load_type";
  @jakarta.annotation.Nullable
  private LoadTypeEnum loadType;

  public static final String JSON_PROPERTY_HOUSE_BL = "house_bl";
  @jakarta.annotation.Nullable
  private String houseBl;

  public static final String JSON_PROPERTY_FORWARDER_REFERENCE = "forwarder_reference";
  @jakarta.annotation.Nullable
  private String forwarderReference;

  public static final String JSON_PROPERTY_FORWARDER_ETA = "forwarder_eta";
  @jakarta.annotation.Nullable
  private LocalDate forwarderEta;

  /**
   * The temperature regime of the cargo. Null when not yet known.
   */
  public enum CargoTypeEnum {
    AMBIENT(String.valueOf("ambient")),
    
    REEFER(String.valueOf("reefer")),
    
    FROZEN(String.valueOf("frozen")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    CargoTypeEnum(String value) {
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
    public static CargoTypeEnum fromValue(String value) {
      for (CargoTypeEnum b : CargoTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_CARGO_TYPE = "cargo_type";
  @jakarta.annotation.Nullable
  private CargoTypeEnum cargoType;

  public static final String JSON_PROPERTY_TEMPERATURE_CELSIUS = "temperature_celsius";
  @jakarta.annotation.Nullable
  private BigDecimal temperatureCelsius;

  /**
   * Where the shipment is in its life. &#x60;draft&#x60; is data read from documents that nobody has confirmed; &#x60;validated&#x60; means a person or the automatic checks confirmed the key facts; &#x60;in_transit&#x60; means the cargo is moving; &#x60;arrived&#x60; means it reached the port or airport; &#x60;in_warehouse&#x60; means it was received at the warehouse; &#x60;error&#x60; means processing failed (rarely used). Shipments waiting for approval are not exposed.
   */
  public enum StatusEnum {
    DRAFT(String.valueOf("draft")),
    
    VALIDATED(String.valueOf("validated")),
    
    IN_TRANSIT(String.valueOf("in_transit")),
    
    ARRIVED(String.valueOf("arrived")),
    
    ERROR(String.valueOf("error")),
    
    IN_WAREHOUSE(String.valueOf("in_warehouse")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    StatusEnum(String value) {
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
    public static StatusEnum fromValue(String value) {
      for (StatusEnum b : StatusEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_STATUS = "status";
  @jakarta.annotation.Nonnull
  private StatusEnum status;

  public static final String JSON_PROPERTY_ARCHIVED = "archived";
  @jakarta.annotation.Nonnull
  private Boolean archived;

  public static final String JSON_PROPERTY_ARCHIVED_AT = "archived_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime archivedAt;

  public static final String JSON_PROPERTY_VALIDATED_AT = "validated_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime validatedAt;

  public static final String JSON_PROPERTY_APPROVED_AT = "approved_at";
  @jakarta.annotation.Nullable
  private OffsetDateTime approvedAt;

  public static final String JSON_PROPERTY_ORIGIN = "origin";
  @jakarta.annotation.Nonnull
  private Place origin;

  public static final String JSON_PROPERTY_DESTINATION = "destination";
  @jakarta.annotation.Nonnull
  private Place destination;

  public static final String JSON_PROPERTY_ETD = "etd";
  @jakarta.annotation.Nullable
  private OffsetDateTime etd;

  public static final String JSON_PROPERTY_ETA = "eta";
  @jakarta.annotation.Nullable
  private OffsetDateTime eta;

  public static final String JSON_PROPERTY_EFFECTIVE_ETA = "effective_eta";
  @jakarta.annotation.Nullable
  private OffsetDateTime effectiveEta;

  public static final String JSON_PROPERTY_ORIGINAL_ETA = "original_eta";
  @jakarta.annotation.Nullable
  private OffsetDateTime originalEta;

  public static final String JSON_PROPERTY_PREDICTED_ETA = "predicted_eta";
  @jakarta.annotation.Nullable
  private OffsetDateTime predictedEta;

  public static final String JSON_PROPERTY_AVAILABILITY_DATE = "availability_date";
  @jakarta.annotation.Nullable
  private LocalDate availabilityDate;

  public static final String JSON_PROPERTY_CARRIER = "carrier";
  @jakarta.annotation.Nonnull
  private ShipmentCarrier carrier;

  public static final String JSON_PROPERTY_TRACKING = "tracking";
  @jakarta.annotation.Nonnull
  private ShipmentTracking tracking;

  public static final String JSON_PROPERTY_VESSEL_TRACKING = "vessel_tracking";
  @jakarta.annotation.Nullable
  private VesselTracking vesselTracking;

  public static final String JSON_PROPERTY_PARTIES = "parties";
  @jakarta.annotation.Nonnull
  private ShipmentParties parties;

  public static final String JSON_PROPERTY_DELIVERY_PLACE = "delivery_place";
  @jakarta.annotation.Nonnull
  private ShipmentDeliveryPlace deliveryPlace;

  public static final String JSON_PROPERTY_SUPPLIER = "supplier";
  @jakarta.annotation.Nullable
  private ShipmentSupplier supplier;

  public static final String JSON_PROPERTY_FORWARDER = "forwarder";
  @jakarta.annotation.Nullable
  private ShipmentCompany forwarder;

  public static final String JSON_PROPERTY_CUSTOMER = "customer";
  @jakarta.annotation.Nullable
  private ShipmentCompany customer;

  public static final String JSON_PROPERTY_WAREHOUSE = "warehouse";
  @jakarta.annotation.Nullable
  private ShipmentWarehouse warehouse;

  /**
   * How the shipment was bought: &#x60;fixed_price&#x60;, where the supplier&#39;s invoice sets the price, or &#x60;commission&#x60;, where the goods are sold on the supplier&#39;s behalf and an account sale replaces the invoice. The shipment&#39;s own deal type, else its supplier&#39;s default (&#x60;default_deal_type&#x60; on the company), else the organization&#39;s default. Null when none of them says. Only a &#x60;fixed_price&#x60; shipment carries prices in its ERP consignment. Filter on it with &#x60;deal_type&#x60;; set the shipment&#39;s own with &#x60;update_shipment&#x60;.
   */
  public enum DealTypeEnum {
    FIXED_PRICE(String.valueOf("fixed_price")),
    
    COMMISSION(String.valueOf("commission")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    DealTypeEnum(String value) {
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
    public static DealTypeEnum fromValue(String value) {
      for (DealTypeEnum b : DealTypeEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_DEAL_TYPE = "deal_type";
  @jakarta.annotation.Nullable
  private DealTypeEnum dealType;

  /**
   * Where &#x60;deal_type&#x60; comes from: &#x60;shipment&#x60; (a person set it on the shipment), &#x60;automation&#x60; (an automation&#39;s &#x60;set_deal_type&#x60; action did), &#x60;supplier&#x60; (the supplier&#39;s default) or &#x60;organization&#x60; (the organization&#39;s default). Null when &#x60;deal_type&#x60; is.
   */
  public enum DealTypeSourceEnum {
    SHIPMENT(String.valueOf("shipment")),
    
    AUTOMATION(String.valueOf("automation")),
    
    SUPPLIER(String.valueOf("supplier")),
    
    ORGANIZATION(String.valueOf("organization")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    DealTypeSourceEnum(String value) {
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
    public static DealTypeSourceEnum fromValue(String value) {
      for (DealTypeSourceEnum b : DealTypeSourceEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return null;
    }
  }

  public static final String JSON_PROPERTY_DEAL_TYPE_SOURCE = "deal_type_source";
  @jakarta.annotation.Nullable
  private DealTypeSourceEnum dealTypeSource;

  public static final String JSON_PROPERTY_PRODUCE = "produce";
  @jakarta.annotation.Nonnull
  private List<String> produce = new ArrayList<>();

  public static final String JSON_PROPERTY_ORGANIC = "organic";
  @jakarta.annotation.Nonnull
  private Boolean organic;

  public static final String JSON_PROPERTY_CARGO = "cargo";
  @jakarta.annotation.Nonnull
  private ShipmentCargo cargo;

  public static final String JSON_PROPERTY_CONTAINERS = "containers";
  @jakarta.annotation.Nonnull
  private List<Container> containers = new ArrayList<>();

  public static final String JSON_PROPERTY_LABELS = "labels";
  @jakarta.annotation.Nonnull
  private List<Label> labels = new ArrayList<>();

  public static final String JSON_PROPERTY_CHECKS = "checks";
  @jakarta.annotation.Nonnull
  private ShipmentChecks checks;

  public static final String JSON_PROPERTY_NOTES = "notes";
  @jakarta.annotation.Nullable
  private String notes;

  public static final String JSON_PROPERTY_PUBLIC_TRACKING_URL = "public_tracking_url";
  @jakarta.annotation.Nullable
  private URI publicTrackingUrl;

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_UPDATED_AT = "updated_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime updatedAt;

  public static final String JSON_PROPERTY_CHANGED = "changed";
  @jakarta.annotation.Nonnull
  private Boolean changed;

  public static final String JSON_PROPERTY_PREVIOUS_TRANSPORT_REFERENCE = "previous_transport_reference";
  @jakarta.annotation.Nullable
  private String previousTransportReference;

  public static final String JSON_PROPERTY_TRACKING_RESTARTED = "tracking_restarted";
  @jakarta.annotation.Nonnull
  private Boolean trackingRestarted;

  public ChangeShipmentTransportReference200Response() { 
  }

  public ChangeShipmentTransportReference200Response _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;shipment&#x60;.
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


  public ChangeShipmentTransportReference200Response id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The shipment id.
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


  public ChangeShipmentTransportReference200Response reference(@jakarta.annotation.Nonnull String reference) {
    this.reference = reference;
    return this;
  }

  /**
   * Trackberry&#39;s reference for the shipment, unique within the organization. Generated (like SHIP-20260915-K7QX) unless a person set one.
   * @return reference
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_REFERENCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getReference() {
    return reference;
  }


  @JsonProperty(value = JSON_PROPERTY_REFERENCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setReference(@jakarta.annotation.Nonnull String reference) {
    this.reference = reference;
  }


  public ChangeShipmentTransportReference200Response erpReference(@jakarta.annotation.Nullable String erpReference) {
    this.erpReference = erpReference;
    return this;
  }

  /**
   * The organization&#39;s own reference for the shipment (for example a purchase order number), when one was recorded.
   * @return erpReference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ERP_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getErpReference() {
    return erpReference;
  }


  @JsonProperty(value = JSON_PROPERTY_ERP_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setErpReference(@jakarta.annotation.Nullable String erpReference) {
    this.erpReference = erpReference;
  }


  public ChangeShipmentTransportReference200Response erpStatus(@jakarta.annotation.Nonnull ErpStatusEnum erpStatus) {
    this.erpStatus = erpStatus;
    return this;
  }

  /**
   * Where the shipment stands for the ERP, the value the &#x60;erp_status&#x60; filter of &#x60;list_shipments&#x60; matches and &#x60;get_erp_consignment&#x60; gives as &#x60;review_status&#x60;: &#x60;needs_review&#x60; (a blocking check, or an admin&#39;s confirmation, holds it back), &#x60;ready&#x60; (import it), &#x60;exported&#x60; (the ERP has it as it is), &#x60;changed_since_export&#x60; (the ERP has it, and its figures changed since) or &#x60;erp_failed&#x60; (the ERP reported it could not import it, and an error is still open). A poll over several statuses can tell them apart from the list, without one &#x60;get_erp_consignment&#x60; call per shipment.
   * @return erpStatus
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ERP_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ErpStatusEnum getErpStatus() {
    return erpStatus;
  }


  @JsonProperty(value = JSON_PROPERTY_ERP_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setErpStatus(@jakarta.annotation.Nonnull ErpStatusEnum erpStatus) {
    this.erpStatus = erpStatus;
  }


  public ChangeShipmentTransportReference200Response transportReference(@jakarta.annotation.Nullable String transportReference) {
    this.transportReference = transportReference;
    return this;
  }

  /**
   * The number the cargo is tracked by, taken from the transport document. An ocean bill of lading number, an air waybill number or a container number. Ocean and road references are upper-cased with spaces and dashes removed; air waybills use the canonical 3-digit-prefix format.
   * @return transportReference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getTransportReference() {
    return transportReference;
  }


  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTransportReference(@jakarta.annotation.Nullable String transportReference) {
    this.transportReference = transportReference;
  }


  public ChangeShipmentTransportReference200Response transportReferenceType(@jakarta.annotation.Nullable TransportReferenceTypeEnum transportReferenceType) {
    this.transportReferenceType = transportReferenceType;
    return this;
  }

  /**
   * What kind of number &#x60;transport_reference&#x60; is (a container number, an air waybill or a bill of lading), or null when it is blank or matches none of them.
   * @return transportReferenceType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_REFERENCE_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TransportReferenceTypeEnum getTransportReferenceType() {
    return transportReferenceType;
  }


  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_REFERENCE_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTransportReferenceType(@jakarta.annotation.Nullable TransportReferenceTypeEnum transportReferenceType) {
    this.transportReferenceType = transportReferenceType;
  }


  public ChangeShipmentTransportReference200Response transportType(@jakarta.annotation.Nullable TransportTypeEnum transportType) {
    this.transportType = transportType;
    return this;
  }

  /**
   * How the cargo travels. Only ocean and air shipments are tracked with a carrier feed. Null when not yet known.
   * @return transportType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TransportTypeEnum getTransportType() {
    return transportType;
  }


  @JsonProperty(value = JSON_PROPERTY_TRANSPORT_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTransportType(@jakarta.annotation.Nullable TransportTypeEnum transportType) {
    this.transportType = transportType;
  }


  public ChangeShipmentTransportReference200Response loadType(@jakarta.annotation.Nullable LoadTypeEnum loadType) {
    this.loadType = loadType;
    return this;
  }

  /**
   * Whether an ocean shipment fills its own container (&#x60;fcl&#x60;) or shares one with other cargo (&#x60;lcl&#x60;). An LCL shipment travels in the forwarder&#39;s consolidation container, so it has no free time of its own and its &#x60;house_bl&#x60; is never used for carrier tracking. Null when not set, and for air and road.
   * @return loadType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_LOAD_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LoadTypeEnum getLoadType() {
    return loadType;
  }


  @JsonProperty(value = JSON_PROPERTY_LOAD_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLoadType(@jakarta.annotation.Nullable LoadTypeEnum loadType) {
    this.loadType = loadType;
  }


  public ChangeShipmentTransportReference200Response houseBl(@jakarta.annotation.Nullable String houseBl) {
    this.houseBl = houseBl;
    return this;
  }

  /**
   * The forwarder&#39;s house bill of lading for an LCL shipment, as the forwarder wrote it. Carriers cannot resolve it, so it is never the &#x60;transport_reference&#x60;.
   * @return houseBl
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_HOUSE_BL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getHouseBl() {
    return houseBl;
  }


  @JsonProperty(value = JSON_PROPERTY_HOUSE_BL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setHouseBl(@jakarta.annotation.Nullable String houseBl) {
    this.houseBl = houseBl;
  }


  public ChangeShipmentTransportReference200Response forwarderReference(@jakarta.annotation.Nullable String forwarderReference) {
    this.forwarderReference = forwarderReference;
    return this;
  }

  /**
   * The forwarder&#39;s own job or file reference for the shipment, when one was recorded.
   * @return forwarderReference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FORWARDER_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getForwarderReference() {
    return forwarderReference;
  }


  @JsonProperty(value = JSON_PROPERTY_FORWARDER_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setForwarderReference(@jakarta.annotation.Nullable String forwarderReference) {
    this.forwarderReference = forwarderReference;
  }


  public ChangeShipmentTransportReference200Response forwarderEta(@jakarta.annotation.Nullable LocalDate forwarderEta) {
    this.forwarderEta = forwarderEta;
    return this;
  }

  /**
   * The date the forwarder says the cargo is available, which for LCL is later than &#x60;eta&#x60; because the container is unloaded at a container freight station first. Does not change &#x60;eta&#x60; or &#x60;effective_eta&#x60;.
   * @return forwarderEta
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FORWARDER_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getForwarderEta() {
    return forwarderEta;
  }


  @JsonProperty(value = JSON_PROPERTY_FORWARDER_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setForwarderEta(@jakarta.annotation.Nullable LocalDate forwarderEta) {
    this.forwarderEta = forwarderEta;
  }


  public ChangeShipmentTransportReference200Response cargoType(@jakarta.annotation.Nullable CargoTypeEnum cargoType) {
    this.cargoType = cargoType;
    return this;
  }

  /**
   * The temperature regime of the cargo. Null when not yet known.
   * @return cargoType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CARGO_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public CargoTypeEnum getCargoType() {
    return cargoType;
  }


  @JsonProperty(value = JSON_PROPERTY_CARGO_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCargoType(@jakarta.annotation.Nullable CargoTypeEnum cargoType) {
    this.cargoType = cargoType;
  }


  public ChangeShipmentTransportReference200Response temperatureCelsius(@jakarta.annotation.Nullable BigDecimal temperatureCelsius) {
    this.temperatureCelsius = temperatureCelsius;
    return this;
  }

  /**
   * The temperature set point in degrees Celsius for refrigerated cargo, when known.
   * @return temperatureCelsius
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_TEMPERATURE_CELSIUS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public BigDecimal getTemperatureCelsius() {
    return temperatureCelsius;
  }


  @JsonProperty(value = JSON_PROPERTY_TEMPERATURE_CELSIUS, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTemperatureCelsius(@jakarta.annotation.Nullable BigDecimal temperatureCelsius) {
    this.temperatureCelsius = temperatureCelsius;
  }


  public ChangeShipmentTransportReference200Response status(@jakarta.annotation.Nonnull StatusEnum status) {
    this.status = status;
    return this;
  }

  /**
   * Where the shipment is in its life. &#x60;draft&#x60; is data read from documents that nobody has confirmed; &#x60;validated&#x60; means a person or the automatic checks confirmed the key facts; &#x60;in_transit&#x60; means the cargo is moving; &#x60;arrived&#x60; means it reached the port or airport; &#x60;in_warehouse&#x60; means it was received at the warehouse; &#x60;error&#x60; means processing failed (rarely used). Shipments waiting for approval are not exposed.
   * @return status
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public StatusEnum getStatus() {
    return status;
  }


  @JsonProperty(value = JSON_PROPERTY_STATUS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setStatus(@jakarta.annotation.Nonnull StatusEnum status) {
    this.status = status;
  }


  public ChangeShipmentTransportReference200Response archived(@jakarta.annotation.Nonnull Boolean archived) {
    this.archived = archived;
    return this;
  }

  /**
   * True when the shipment was archived. Archived shipments are hidden from &#x60;list_shipments&#x60; unless &#x60;archived&#x60; asks for them.
   * @return archived
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ARCHIVED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getArchived() {
    return archived;
  }


  @JsonProperty(value = JSON_PROPERTY_ARCHIVED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setArchived(@jakarta.annotation.Nonnull Boolean archived) {
    this.archived = archived;
  }


  public ChangeShipmentTransportReference200Response archivedAt(@jakarta.annotation.Nullable OffsetDateTime archivedAt) {
    this.archivedAt = archivedAt;
    return this;
  }

  /**
   * When the shipment was archived, or null when it is not archived.
   * @return archivedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ARCHIVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getArchivedAt() {
    return archivedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_ARCHIVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setArchivedAt(@jakarta.annotation.Nullable OffsetDateTime archivedAt) {
    this.archivedAt = archivedAt;
  }


  public ChangeShipmentTransportReference200Response validatedAt(@jakarta.annotation.Nullable OffsetDateTime validatedAt) {
    this.validatedAt = validatedAt;
    return this;
  }

  /**
   * When the key facts were first confirmed. Stays set after the status moves on to &#x60;in_transit&#x60;, &#x60;arrived&#x60; or &#x60;in_warehouse&#x60;. Null for a shipment never validated.
   * @return validatedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VALIDATED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getValidatedAt() {
    return validatedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_VALIDATED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setValidatedAt(@jakarta.annotation.Nullable OffsetDateTime validatedAt) {
    this.validatedAt = validatedAt;
  }


  public ChangeShipmentTransportReference200Response approvedAt(@jakarta.annotation.Nullable OffsetDateTime approvedAt) {
    this.approvedAt = approvedAt;
    return this;
  }

  /**
   * When the shipment was approved, either by a person or automatically because it arrived from a trusted sender. Null when no approval was recorded.
   * @return approvedAt
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_APPROVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getApprovedAt() {
    return approvedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_APPROVED_AT, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setApprovedAt(@jakarta.annotation.Nullable OffsetDateTime approvedAt) {
    this.approvedAt = approvedAt;
  }


  public ChangeShipmentTransportReference200Response origin(@jakarta.annotation.Nonnull Place origin) {
    this.origin = origin;
    return this;
  }

  /**
   * Get origin
   * @return origin
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ORIGIN, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Place getOrigin() {
    return origin;
  }


  @JsonProperty(value = JSON_PROPERTY_ORIGIN, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOrigin(@jakarta.annotation.Nonnull Place origin) {
    this.origin = origin;
  }


  public ChangeShipmentTransportReference200Response destination(@jakarta.annotation.Nonnull Place destination) {
    this.destination = destination;
    return this;
  }

  /**
   * Get destination
   * @return destination
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DESTINATION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Place getDestination() {
    return destination;
  }


  @JsonProperty(value = JSON_PROPERTY_DESTINATION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDestination(@jakarta.annotation.Nonnull Place destination) {
    this.destination = destination;
  }


  public ChangeShipmentTransportReference200Response etd(@jakarta.annotation.Nullable OffsetDateTime etd) {
    this.etd = etd;
    return this;
  }

  /**
   * Estimated (later actual) time of departure, from the documents or the carrier.
   * @return etd
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ETD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getEtd() {
    return etd;
  }


  @JsonProperty(value = JSON_PROPERTY_ETD, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEtd(@jakarta.annotation.Nullable OffsetDateTime etd) {
    this.etd = etd;
  }


  public ChangeShipmentTransportReference200Response eta(@jakarta.annotation.Nullable OffsetDateTime eta) {
    this.eta = eta;
    return this;
  }

  /**
   * The estimated time of arrival at the destination as last stated by the documents, an email, a person or the carrier. It moves whenever the carrier changes it, unless a person set it. When no carrier is reporting and the ship is followed over AIS, it comes from the ship, using the ETA the crew reports for the port of discharge or else a projection along the route. A date a person set always wins. Null when unknown.
   * @return eta
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getEta() {
    return eta;
  }


  @JsonProperty(value = JSON_PROPERTY_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEta(@jakarta.annotation.Nullable OffsetDateTime eta) {
    this.eta = eta;
  }


  public ChangeShipmentTransportReference200Response effectiveEta(@jakarta.annotation.Nullable OffsetDateTime effectiveEta) {
    this.effectiveEta = effectiveEta;
    return this;
  }

  /**
   * The arrival time to plan around. It is &#x60;eta&#x60; when set, otherwise the earliest &#x60;eta&#x60; among the shipment&#39;s containers, otherwise null. The &#x60;eta_after&#x60; and &#x60;eta_before&#x60; filters of &#x60;list_shipments&#x60; compare against this.
   * @return effectiveEta
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_EFFECTIVE_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getEffectiveEta() {
    return effectiveEta;
  }


  @JsonProperty(value = JSON_PROPERTY_EFFECTIVE_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setEffectiveEta(@jakarta.annotation.Nullable OffsetDateTime effectiveEta) {
    this.effectiveEta = effectiveEta;
  }


  public ChangeShipmentTransportReference200Response originalEta(@jakarta.annotation.Nullable OffsetDateTime originalEta) {
    this.originalEta = originalEta;
    return this;
  }

  /**
   * The first arrival estimate Trackberry recorded for the documented destination. Later estimates do not overwrite it, so &#x60;eta&#x60; minus &#x60;original_eta&#x60; is the total slip. Null when no estimate was ever recorded.
   * @return originalEta
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_ORIGINAL_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getOriginalEta() {
    return originalEta;
  }


  @JsonProperty(value = JSON_PROPERTY_ORIGINAL_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOriginalEta(@jakarta.annotation.Nullable OffsetDateTime originalEta) {
    this.originalEta = originalEta;
  }


  public ChangeShipmentTransportReference200Response predictedEta(@jakarta.annotation.Nullable OffsetDateTime predictedEta) {
    this.predictedEta = predictedEta;
    return this;
  }

  /**
   * A separate arrival prediction for the port of discharge from the tracking data source, built from vessel movements, port congestion and weather. Only some sources publish one, and only when the shipment is within about three days of arrival. It is independent of &#x60;eta&#x60; and never overwrites it. Null when there is none.
   * @return predictedEta
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PREDICTED_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getPredictedEta() {
    return predictedEta;
  }


  @JsonProperty(value = JSON_PROPERTY_PREDICTED_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPredictedEta(@jakarta.annotation.Nullable OffsetDateTime predictedEta) {
    this.predictedEta = predictedEta;
  }


  public ChangeShipmentTransportReference200Response availabilityDate(@jakarta.annotation.Nullable LocalDate availabilityDate) {
    this.availabilityDate = availabilityDate;
    return this;
  }

  /**
   * The date the cargo can be picked up and sold, the ETA plus the organization&#39;s working days, skipping weekends and the destination port&#39;s public holidays. Null unless the organization uses availability dates, and for shipments by air or road, to ports the rule does not cover, or with no ETA.
   * @return availabilityDate
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_AVAILABILITY_DATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public LocalDate getAvailabilityDate() {
    return availabilityDate;
  }


  @JsonProperty(value = JSON_PROPERTY_AVAILABILITY_DATE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setAvailabilityDate(@jakarta.annotation.Nullable LocalDate availabilityDate) {
    this.availabilityDate = availabilityDate;
  }


  public ChangeShipmentTransportReference200Response carrier(@jakarta.annotation.Nonnull ShipmentCarrier carrier) {
    this.carrier = carrier;
    return this;
  }

  /**
   * Get carrier
   * @return carrier
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CARRIER, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentCarrier getCarrier() {
    return carrier;
  }


  @JsonProperty(value = JSON_PROPERTY_CARRIER, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCarrier(@jakarta.annotation.Nonnull ShipmentCarrier carrier) {
    this.carrier = carrier;
  }


  public ChangeShipmentTransportReference200Response tracking(@jakarta.annotation.Nonnull ShipmentTracking tracking) {
    this.tracking = tracking;
    return this;
  }

  /**
   * Get tracking
   * @return tracking
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TRACKING, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentTracking getTracking() {
    return tracking;
  }


  @JsonProperty(value = JSON_PROPERTY_TRACKING, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTracking(@jakarta.annotation.Nonnull ShipmentTracking tracking) {
    this.tracking = tracking;
  }


  public ChangeShipmentTransportReference200Response vesselTracking(@jakarta.annotation.Nullable VesselTracking vesselTracking) {
    this.vesselTracking = vesselTracking;
    return this;
  }

  /**
   * The ship the cargo is on and whether Trackberry follows it by its position at sea, or null when no ship is named or read from the documents. A person names or stops it with &#x60;follow_shipment_vessel&#x60; and &#x60;stop_following_shipment_vessel&#x60;.
   * @return vesselTracking
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_VESSEL_TRACKING, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public VesselTracking getVesselTracking() {
    return vesselTracking;
  }


  @JsonProperty(value = JSON_PROPERTY_VESSEL_TRACKING, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setVesselTracking(@jakarta.annotation.Nullable VesselTracking vesselTracking) {
    this.vesselTracking = vesselTracking;
  }


  public ChangeShipmentTransportReference200Response parties(@jakarta.annotation.Nonnull ShipmentParties parties) {
    this.parties = parties;
    return this;
  }

  /**
   * Get parties
   * @return parties
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PARTIES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentParties getParties() {
    return parties;
  }


  @JsonProperty(value = JSON_PROPERTY_PARTIES, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setParties(@jakarta.annotation.Nonnull ShipmentParties parties) {
    this.parties = parties;
  }


  public ChangeShipmentTransportReference200Response deliveryPlace(@jakarta.annotation.Nonnull ShipmentDeliveryPlace deliveryPlace) {
    this.deliveryPlace = deliveryPlace;
    return this;
  }

  /**
   * Get deliveryPlace
   * @return deliveryPlace
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_DELIVERY_PLACE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentDeliveryPlace getDeliveryPlace() {
    return deliveryPlace;
  }


  @JsonProperty(value = JSON_PROPERTY_DELIVERY_PLACE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDeliveryPlace(@jakarta.annotation.Nonnull ShipmentDeliveryPlace deliveryPlace) {
    this.deliveryPlace = deliveryPlace;
  }


  public ChangeShipmentTransportReference200Response supplier(@jakarta.annotation.Nullable ShipmentSupplier supplier) {
    this.supplier = supplier;
    return this;
  }

  /**
   * The company the goods come from, as Trackberry matched it. Null when none is linked. Read it with &#x60;get_company&#x60; (the REST operation and the MCP tool of the same name).
   * @return supplier
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_SUPPLIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentSupplier getSupplier() {
    return supplier;
  }


  @JsonProperty(value = JSON_PROPERTY_SUPPLIER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSupplier(@jakarta.annotation.Nullable ShipmentSupplier supplier) {
    this.supplier = supplier;
  }


  public ChangeShipmentTransportReference200Response forwarder(@jakarta.annotation.Nullable ShipmentCompany forwarder) {
    this.forwarder = forwarder;
    return this;
  }

  /**
   * The freight forwarder, as Trackberry matched it, with its default ERP code. Null when none is linked.
   * @return forwarder
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_FORWARDER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentCompany getForwarder() {
    return forwarder;
  }


  @JsonProperty(value = JSON_PROPERTY_FORWARDER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setForwarder(@jakarta.annotation.Nullable ShipmentCompany forwarder) {
    this.forwarder = forwarder;
  }


  public ChangeShipmentTransportReference200Response customer(@jakarta.annotation.Nullable ShipmentCompany customer) {
    this.customer = customer;
    return this;
  }

  /**
   * The customer the shipment is for, as Trackberry matched it, with its default ERP code. Null when none is linked.
   * @return customer
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_CUSTOMER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentCompany getCustomer() {
    return customer;
  }


  @JsonProperty(value = JSON_PROPERTY_CUSTOMER, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCustomer(@jakarta.annotation.Nullable ShipmentCompany customer) {
    this.customer = customer;
  }


  public ChangeShipmentTransportReference200Response warehouse(@jakarta.annotation.Nullable ShipmentWarehouse warehouse) {
    this.warehouse = warehouse;
    return this;
  }

  /**
   * Get warehouse
   * @return warehouse
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_WAREHOUSE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentWarehouse getWarehouse() {
    return warehouse;
  }


  @JsonProperty(value = JSON_PROPERTY_WAREHOUSE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setWarehouse(@jakarta.annotation.Nullable ShipmentWarehouse warehouse) {
    this.warehouse = warehouse;
  }


  public ChangeShipmentTransportReference200Response dealType(@jakarta.annotation.Nullable DealTypeEnum dealType) {
    this.dealType = dealType;
    return this;
  }

  /**
   * How the shipment was bought: &#x60;fixed_price&#x60;, where the supplier&#39;s invoice sets the price, or &#x60;commission&#x60;, where the goods are sold on the supplier&#39;s behalf and an account sale replaces the invoice. The shipment&#39;s own deal type, else its supplier&#39;s default (&#x60;default_deal_type&#x60; on the company), else the organization&#39;s default. Null when none of them says. Only a &#x60;fixed_price&#x60; shipment carries prices in its ERP consignment. Filter on it with &#x60;deal_type&#x60;; set the shipment&#39;s own with &#x60;update_shipment&#x60;.
   * @return dealType
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public DealTypeEnum getDealType() {
    return dealType;
  }


  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDealType(@jakarta.annotation.Nullable DealTypeEnum dealType) {
    this.dealType = dealType;
  }


  public ChangeShipmentTransportReference200Response dealTypeSource(@jakarta.annotation.Nullable DealTypeSourceEnum dealTypeSource) {
    this.dealTypeSource = dealTypeSource;
    return this;
  }

  /**
   * Where &#x60;deal_type&#x60; comes from: &#x60;shipment&#x60; (a person set it on the shipment), &#x60;automation&#x60; (an automation&#39;s &#x60;set_deal_type&#x60; action did), &#x60;supplier&#x60; (the supplier&#39;s default) or &#x60;organization&#x60; (the organization&#39;s default). Null when &#x60;deal_type&#x60; is.
   * @return dealTypeSource
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE_SOURCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public DealTypeSourceEnum getDealTypeSource() {
    return dealTypeSource;
  }


  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE_SOURCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setDealTypeSource(@jakarta.annotation.Nullable DealTypeSourceEnum dealTypeSource) {
    this.dealTypeSource = dealTypeSource;
  }


  public ChangeShipmentTransportReference200Response produce(@jakarta.annotation.Nonnull List<String> produce) {
    this.produce = produce;
    return this;
  }

  public ChangeShipmentTransportReference200Response addProduceItem(String produceItem) {
    if (this.produce == null) {
      this.produce = new ArrayList<>();
    }
    this.produce.add(produceItem);
    return this;
  }

  /**
   * The distinct produce names in the shipment, from its packing lines, or from the draft entry when no packing list has been read yet.
   * @return produce
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PRODUCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<String> getProduce() {
    return produce;
  }


  @JsonProperty(value = JSON_PROPERTY_PRODUCE, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setProduce(@jakarta.annotation.Nonnull List<String> produce) {
    this.produce = produce;
  }


  public ChangeShipmentTransportReference200Response organic(@jakarta.annotation.Nonnull Boolean organic) {
    this.organic = organic;
    return this;
  }

  /**
   * True when at least one visible packing line is marked organic.
   * @return organic
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ORGANIC, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getOrganic() {
    return organic;
  }


  @JsonProperty(value = JSON_PROPERTY_ORGANIC, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setOrganic(@jakarta.annotation.Nonnull Boolean organic) {
    this.organic = organic;
  }


  public ChangeShipmentTransportReference200Response cargo(@jakarta.annotation.Nonnull ShipmentCargo cargo) {
    this.cargo = cargo;
    return this;
  }

  /**
   * Get cargo
   * @return cargo
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CARGO, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentCargo getCargo() {
    return cargo;
  }


  @JsonProperty(value = JSON_PROPERTY_CARGO, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCargo(@jakarta.annotation.Nonnull ShipmentCargo cargo) {
    this.cargo = cargo;
  }


  public ChangeShipmentTransportReference200Response containers(@jakarta.annotation.Nonnull List<Container> containers) {
    this.containers = containers;
    return this;
  }

  public ChangeShipmentTransportReference200Response addContainersItem(Container containersItem) {
    if (this.containers == null) {
      this.containers = new ArrayList<>();
    }
    this.containers.add(containersItem);
    return this;
  }

  /**
   * The containers of the shipment, oldest first.
   * @return containers
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CONTAINERS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<Container> getContainers() {
    return containers;
  }


  @JsonProperty(value = JSON_PROPERTY_CONTAINERS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setContainers(@jakarta.annotation.Nonnull List<Container> containers) {
    this.containers = containers;
  }


  public ChangeShipmentTransportReference200Response labels(@jakarta.annotation.Nonnull List<Label> labels) {
    this.labels = labels;
    return this;
  }

  public ChangeShipmentTransportReference200Response addLabelsItem(Label labelsItem) {
    if (this.labels == null) {
      this.labels = new ArrayList<>();
    }
    this.labels.add(labelsItem);
    return this;
  }

  /**
   * The labels the organization attached to the shipment, sorted by name.
   * @return labels
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_LABELS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<Label> getLabels() {
    return labels;
  }


  @JsonProperty(value = JSON_PROPERTY_LABELS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setLabels(@jakarta.annotation.Nonnull List<Label> labels) {
    this.labels = labels;
  }


  public ChangeShipmentTransportReference200Response checks(@jakarta.annotation.Nonnull ShipmentChecks checks) {
    this.checks = checks;
    return this;
  }

  /**
   * Get checks
   * @return checks
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CHECKS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public ShipmentChecks getChecks() {
    return checks;
  }


  @JsonProperty(value = JSON_PROPERTY_CHECKS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChecks(@jakarta.annotation.Nonnull ShipmentChecks checks) {
    this.checks = checks;
  }


  public ChangeShipmentTransportReference200Response notes(@jakarta.annotation.Nullable String notes) {
    this.notes = notes;
    return this;
  }

  /**
   * Free-text notes on the shipment.
   * @return notes
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_NOTES, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getNotes() {
    return notes;
  }


  @JsonProperty(value = JSON_PROPERTY_NOTES, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setNotes(@jakarta.annotation.Nullable String notes) {
    this.notes = notes;
  }


  public ChangeShipmentTransportReference200Response publicTrackingUrl(@jakarta.annotation.Nullable URI publicTrackingUrl) {
    this.publicTrackingUrl = publicTrackingUrl;
    return this;
  }

  /**
   * The shipment&#39;s public tracking page, which anyone with the link can open without logging in, for sending to a customer or partner. The English page; put &#x60;/es&#x60; before &#x60;/track&#x60; for the Spanish one. Null when the organization has public tracking pages turned off, or the shipment is archived or not yet validated. The link is unguessable and is replaced when the shipment&#39;s link is regenerated, so read it fresh rather than storing it.
   * @return publicTrackingUrl
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PUBLIC_TRACKING_URL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public URI getPublicTrackingUrl() {
    return publicTrackingUrl;
  }


  @JsonProperty(value = JSON_PROPERTY_PUBLIC_TRACKING_URL, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPublicTrackingUrl(@jakarta.annotation.Nullable URI publicTrackingUrl) {
    this.publicTrackingUrl = publicTrackingUrl;
  }


  public ChangeShipmentTransportReference200Response createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When the shipment was created in Trackberry.
   * @return createdAt
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CREATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getCreatedAt() {
    return createdAt;
  }


  @JsonProperty(value = JSON_PROPERTY_CREATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setCreatedAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
  }


  public ChangeShipmentTransportReference200Response updatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
    return this;
  }

  /**
   * When the shipment record last changed.
   * @return updatedAt
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_UPDATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public OffsetDateTime getUpdatedAt() {
    return updatedAt;
  }


  @JsonProperty(value = JSON_PROPERTY_UPDATED_AT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setUpdatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
  }


  public ChangeShipmentTransportReference200Response changed(@jakarta.annotation.Nonnull Boolean changed) {
    this.changed = changed;
    return this;
  }

  /**
   * True when this call changed the number; false when the shipment already had it, and nothing was done.
   * @return changed
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CHANGED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getChanged() {
    return changed;
  }


  @JsonProperty(value = JSON_PROPERTY_CHANGED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setChanged(@jakarta.annotation.Nonnull Boolean changed) {
    this.changed = changed;
  }


  public ChangeShipmentTransportReference200Response previousTransportReference(@jakarta.annotation.Nullable String previousTransportReference) {
    this.previousTransportReference = previousTransportReference;
    return this;
  }

  /**
   * The number before this call. The new one is &#x60;transport_reference&#x60;.
   * @return previousTransportReference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_PREVIOUS_TRANSPORT_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getPreviousTransportReference() {
    return previousTransportReference;
  }


  @JsonProperty(value = JSON_PROPERTY_PREVIOUS_TRANSPORT_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPreviousTransportReference(@jakarta.annotation.Nullable String previousTransportReference) {
    this.previousTransportReference = previousTransportReference;
  }


  public ChangeShipmentTransportReference200Response trackingRestarted(@jakarta.annotation.Nonnull Boolean trackingRestarted) {
    this.trackingRestarted = trackingRestarted;
    return this;
  }

  /**
   * True when this call released the carrier registration and tracked again. False when the number did not change, the shipment was never tracked or is archived, or its tracking was entered by hand.
   * @return trackingRestarted
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TRACKING_RESTARTED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getTrackingRestarted() {
    return trackingRestarted;
  }


  @JsonProperty(value = JSON_PROPERTY_TRACKING_RESTARTED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTrackingRestarted(@jakarta.annotation.Nonnull Boolean trackingRestarted) {
    this.trackingRestarted = trackingRestarted;
  }


  /**
   * Return true if this change_shipment_transport_reference_200_response object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    ChangeShipmentTransportReference200Response changeShipmentTransportReference200Response = (ChangeShipmentTransportReference200Response) o;
    return Objects.equals(this._object, changeShipmentTransportReference200Response._object) &&
        Objects.equals(this.id, changeShipmentTransportReference200Response.id) &&
        Objects.equals(this.reference, changeShipmentTransportReference200Response.reference) &&
        Objects.equals(this.erpReference, changeShipmentTransportReference200Response.erpReference) &&
        Objects.equals(this.erpStatus, changeShipmentTransportReference200Response.erpStatus) &&
        Objects.equals(this.transportReference, changeShipmentTransportReference200Response.transportReference) &&
        Objects.equals(this.transportReferenceType, changeShipmentTransportReference200Response.transportReferenceType) &&
        Objects.equals(this.transportType, changeShipmentTransportReference200Response.transportType) &&
        Objects.equals(this.loadType, changeShipmentTransportReference200Response.loadType) &&
        Objects.equals(this.houseBl, changeShipmentTransportReference200Response.houseBl) &&
        Objects.equals(this.forwarderReference, changeShipmentTransportReference200Response.forwarderReference) &&
        Objects.equals(this.forwarderEta, changeShipmentTransportReference200Response.forwarderEta) &&
        Objects.equals(this.cargoType, changeShipmentTransportReference200Response.cargoType) &&
        Objects.equals(this.temperatureCelsius, changeShipmentTransportReference200Response.temperatureCelsius) &&
        Objects.equals(this.status, changeShipmentTransportReference200Response.status) &&
        Objects.equals(this.archived, changeShipmentTransportReference200Response.archived) &&
        Objects.equals(this.archivedAt, changeShipmentTransportReference200Response.archivedAt) &&
        Objects.equals(this.validatedAt, changeShipmentTransportReference200Response.validatedAt) &&
        Objects.equals(this.approvedAt, changeShipmentTransportReference200Response.approvedAt) &&
        Objects.equals(this.origin, changeShipmentTransportReference200Response.origin) &&
        Objects.equals(this.destination, changeShipmentTransportReference200Response.destination) &&
        Objects.equals(this.etd, changeShipmentTransportReference200Response.etd) &&
        Objects.equals(this.eta, changeShipmentTransportReference200Response.eta) &&
        Objects.equals(this.effectiveEta, changeShipmentTransportReference200Response.effectiveEta) &&
        Objects.equals(this.originalEta, changeShipmentTransportReference200Response.originalEta) &&
        Objects.equals(this.predictedEta, changeShipmentTransportReference200Response.predictedEta) &&
        Objects.equals(this.availabilityDate, changeShipmentTransportReference200Response.availabilityDate) &&
        Objects.equals(this.carrier, changeShipmentTransportReference200Response.carrier) &&
        Objects.equals(this.tracking, changeShipmentTransportReference200Response.tracking) &&
        Objects.equals(this.vesselTracking, changeShipmentTransportReference200Response.vesselTracking) &&
        Objects.equals(this.parties, changeShipmentTransportReference200Response.parties) &&
        Objects.equals(this.deliveryPlace, changeShipmentTransportReference200Response.deliveryPlace) &&
        Objects.equals(this.supplier, changeShipmentTransportReference200Response.supplier) &&
        Objects.equals(this.forwarder, changeShipmentTransportReference200Response.forwarder) &&
        Objects.equals(this.customer, changeShipmentTransportReference200Response.customer) &&
        Objects.equals(this.warehouse, changeShipmentTransportReference200Response.warehouse) &&
        Objects.equals(this.dealType, changeShipmentTransportReference200Response.dealType) &&
        Objects.equals(this.dealTypeSource, changeShipmentTransportReference200Response.dealTypeSource) &&
        Objects.equals(this.produce, changeShipmentTransportReference200Response.produce) &&
        Objects.equals(this.organic, changeShipmentTransportReference200Response.organic) &&
        Objects.equals(this.cargo, changeShipmentTransportReference200Response.cargo) &&
        Objects.equals(this.containers, changeShipmentTransportReference200Response.containers) &&
        Objects.equals(this.labels, changeShipmentTransportReference200Response.labels) &&
        Objects.equals(this.checks, changeShipmentTransportReference200Response.checks) &&
        Objects.equals(this.notes, changeShipmentTransportReference200Response.notes) &&
        Objects.equals(this.publicTrackingUrl, changeShipmentTransportReference200Response.publicTrackingUrl) &&
        Objects.equals(this.createdAt, changeShipmentTransportReference200Response.createdAt) &&
        Objects.equals(this.updatedAt, changeShipmentTransportReference200Response.updatedAt) &&
        Objects.equals(this.changed, changeShipmentTransportReference200Response.changed) &&
        Objects.equals(this.previousTransportReference, changeShipmentTransportReference200Response.previousTransportReference) &&
        Objects.equals(this.trackingRestarted, changeShipmentTransportReference200Response.trackingRestarted);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, reference, erpReference, erpStatus, transportReference, transportReferenceType, transportType, loadType, houseBl, forwarderReference, forwarderEta, cargoType, temperatureCelsius, status, archived, archivedAt, validatedAt, approvedAt, origin, destination, etd, eta, effectiveEta, originalEta, predictedEta, availabilityDate, carrier, tracking, vesselTracking, parties, deliveryPlace, supplier, forwarder, customer, warehouse, dealType, dealTypeSource, produce, organic, cargo, containers, labels, checks, notes, publicTrackingUrl, createdAt, updatedAt, changed, previousTransportReference, trackingRestarted);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class ChangeShipmentTransportReference200Response {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    reference: ").append(toIndentedString(reference)).append("\n");
    sb.append("    erpReference: ").append(toIndentedString(erpReference)).append("\n");
    sb.append("    erpStatus: ").append(toIndentedString(erpStatus)).append("\n");
    sb.append("    transportReference: ").append(toIndentedString(transportReference)).append("\n");
    sb.append("    transportReferenceType: ").append(toIndentedString(transportReferenceType)).append("\n");
    sb.append("    transportType: ").append(toIndentedString(transportType)).append("\n");
    sb.append("    loadType: ").append(toIndentedString(loadType)).append("\n");
    sb.append("    houseBl: ").append(toIndentedString(houseBl)).append("\n");
    sb.append("    forwarderReference: ").append(toIndentedString(forwarderReference)).append("\n");
    sb.append("    forwarderEta: ").append(toIndentedString(forwarderEta)).append("\n");
    sb.append("    cargoType: ").append(toIndentedString(cargoType)).append("\n");
    sb.append("    temperatureCelsius: ").append(toIndentedString(temperatureCelsius)).append("\n");
    sb.append("    status: ").append(toIndentedString(status)).append("\n");
    sb.append("    archived: ").append(toIndentedString(archived)).append("\n");
    sb.append("    archivedAt: ").append(toIndentedString(archivedAt)).append("\n");
    sb.append("    validatedAt: ").append(toIndentedString(validatedAt)).append("\n");
    sb.append("    approvedAt: ").append(toIndentedString(approvedAt)).append("\n");
    sb.append("    origin: ").append(toIndentedString(origin)).append("\n");
    sb.append("    destination: ").append(toIndentedString(destination)).append("\n");
    sb.append("    etd: ").append(toIndentedString(etd)).append("\n");
    sb.append("    eta: ").append(toIndentedString(eta)).append("\n");
    sb.append("    effectiveEta: ").append(toIndentedString(effectiveEta)).append("\n");
    sb.append("    originalEta: ").append(toIndentedString(originalEta)).append("\n");
    sb.append("    predictedEta: ").append(toIndentedString(predictedEta)).append("\n");
    sb.append("    availabilityDate: ").append(toIndentedString(availabilityDate)).append("\n");
    sb.append("    carrier: ").append(toIndentedString(carrier)).append("\n");
    sb.append("    tracking: ").append(toIndentedString(tracking)).append("\n");
    sb.append("    vesselTracking: ").append(toIndentedString(vesselTracking)).append("\n");
    sb.append("    parties: ").append(toIndentedString(parties)).append("\n");
    sb.append("    deliveryPlace: ").append(toIndentedString(deliveryPlace)).append("\n");
    sb.append("    supplier: ").append(toIndentedString(supplier)).append("\n");
    sb.append("    forwarder: ").append(toIndentedString(forwarder)).append("\n");
    sb.append("    customer: ").append(toIndentedString(customer)).append("\n");
    sb.append("    warehouse: ").append(toIndentedString(warehouse)).append("\n");
    sb.append("    dealType: ").append(toIndentedString(dealType)).append("\n");
    sb.append("    dealTypeSource: ").append(toIndentedString(dealTypeSource)).append("\n");
    sb.append("    produce: ").append(toIndentedString(produce)).append("\n");
    sb.append("    organic: ").append(toIndentedString(organic)).append("\n");
    sb.append("    cargo: ").append(toIndentedString(cargo)).append("\n");
    sb.append("    containers: ").append(toIndentedString(containers)).append("\n");
    sb.append("    labels: ").append(toIndentedString(labels)).append("\n");
    sb.append("    checks: ").append(toIndentedString(checks)).append("\n");
    sb.append("    notes: ").append(toIndentedString(notes)).append("\n");
    sb.append("    publicTrackingUrl: ").append(toIndentedString(publicTrackingUrl)).append("\n");
    sb.append("    createdAt: ").append(toIndentedString(createdAt)).append("\n");
    sb.append("    updatedAt: ").append(toIndentedString(updatedAt)).append("\n");
    sb.append("    changed: ").append(toIndentedString(changed)).append("\n");
    sb.append("    previousTransportReference: ").append(toIndentedString(previousTransportReference)).append("\n");
    sb.append("    trackingRestarted: ").append(toIndentedString(trackingRestarted)).append("\n");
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

    // add `reference` to the URL query string
    if (getReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReference()))));
    }

    // add `erp_reference` to the URL query string
    if (getErpReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpReference()))));
    }

    // add `erp_status` to the URL query string
    if (getErpStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_status%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpStatus()))));
    }

    // add `transport_reference` to the URL query string
    if (getTransportReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stransport_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTransportReference()))));
    }

    // add `transport_reference_type` to the URL query string
    if (getTransportReferenceType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stransport_reference_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTransportReferenceType()))));
    }

    // add `transport_type` to the URL query string
    if (getTransportType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stransport_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTransportType()))));
    }

    // add `load_type` to the URL query string
    if (getLoadType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sload_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getLoadType()))));
    }

    // add `house_bl` to the URL query string
    if (getHouseBl() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%shouse_bl%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getHouseBl()))));
    }

    // add `forwarder_reference` to the URL query string
    if (getForwarderReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sforwarder_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getForwarderReference()))));
    }

    // add `forwarder_eta` to the URL query string
    if (getForwarderEta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sforwarder_eta%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getForwarderEta()))));
    }

    // add `cargo_type` to the URL query string
    if (getCargoType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scargo_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCargoType()))));
    }

    // add `temperature_celsius` to the URL query string
    if (getTemperatureCelsius() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stemperature_celsius%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTemperatureCelsius()))));
    }

    // add `status` to the URL query string
    if (getStatus() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sstatus%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getStatus()))));
    }

    // add `archived` to the URL query string
    if (getArchived() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarchived%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArchived()))));
    }

    // add `archived_at` to the URL query string
    if (getArchivedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarchived_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArchivedAt()))));
    }

    // add `validated_at` to the URL query string
    if (getValidatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svalidated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getValidatedAt()))));
    }

    // add `approved_at` to the URL query string
    if (getApprovedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sapproved_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getApprovedAt()))));
    }

    // add `origin` to the URL query string
    if (getOrigin() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorigin%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOrigin()))));
    }

    // add `destination` to the URL query string
    if (getDestination() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdestination%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDestination()))));
    }

    // add `etd` to the URL query string
    if (getEtd() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%setd%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEtd()))));
    }

    // add `eta` to the URL query string
    if (getEta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%seta%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEta()))));
    }

    // add `effective_eta` to the URL query string
    if (getEffectiveEta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%seffective_eta%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEffectiveEta()))));
    }

    // add `original_eta` to the URL query string
    if (getOriginalEta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%soriginal_eta%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOriginalEta()))));
    }

    // add `predicted_eta` to the URL query string
    if (getPredictedEta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spredicted_eta%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPredictedEta()))));
    }

    // add `availability_date` to the URL query string
    if (getAvailabilityDate() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%savailability_date%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getAvailabilityDate()))));
    }

    // add `carrier` to the URL query string
    if (getCarrier() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scarrier%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCarrier()))));
    }

    // add `tracking` to the URL query string
    if (getTracking() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stracking%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTracking()))));
    }

    // add `vessel_tracking` to the URL query string
    if (getVesselTracking() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%svessel_tracking%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getVesselTracking()))));
    }

    // add `parties` to the URL query string
    if (getParties() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sparties%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getParties()))));
    }

    // add `delivery_place` to the URL query string
    if (getDeliveryPlace() != null) {
      joiner.add(getDeliveryPlace().toUrlQueryString(prefix + "delivery_place" + suffix));
    }

    // add `supplier` to the URL query string
    if (getSupplier() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupplier()))));
    }

    // add `forwarder` to the URL query string
    if (getForwarder() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sforwarder%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getForwarder()))));
    }

    // add `customer` to the URL query string
    if (getCustomer() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scustomer%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCustomer()))));
    }

    // add `warehouse` to the URL query string
    if (getWarehouse() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%swarehouse%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getWarehouse()))));
    }

    // add `deal_type` to the URL query string
    if (getDealType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdeal_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDealType()))));
    }

    // add `deal_type_source` to the URL query string
    if (getDealTypeSource() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdeal_type_source%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDealTypeSource()))));
    }

    // add `produce` to the URL query string
    if (getProduce() != null) {
      for (int i = 0; i < getProduce().size(); i++) {
        joiner.add(String.format(java.util.Locale.ROOT, "%sproduce%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
            ApiClient.urlEncode(ApiClient.valueToString(getProduce().get(i)))));
      }
    }

    // add `organic` to the URL query string
    if (getOrganic() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sorganic%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getOrganic()))));
    }

    // add `cargo` to the URL query string
    if (getCargo() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%scargo%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCargo()))));
    }

    // add `containers` to the URL query string
    if (getContainers() != null) {
      for (int i = 0; i < getContainers().size(); i++) {
        if (getContainers().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%scontainers%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getContainers().get(i)))));
        }
      }
    }

    // add `labels` to the URL query string
    if (getLabels() != null) {
      for (int i = 0; i < getLabels().size(); i++) {
        if (getLabels().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%slabels%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getLabels().get(i)))));
        }
      }
    }

    // add `checks` to the URL query string
    if (getChecks() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%schecks%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getChecks()))));
    }

    // add `notes` to the URL query string
    if (getNotes() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%snotes%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getNotes()))));
    }

    // add `public_tracking_url` to the URL query string
    if (getPublicTrackingUrl() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spublic_tracking_url%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPublicTrackingUrl()))));
    }

    // add `created_at` to the URL query string
    if (getCreatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%screated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCreatedAt()))));
    }

    // add `updated_at` to the URL query string
    if (getUpdatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%supdated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUpdatedAt()))));
    }

    // add `changed` to the URL query string
    if (getChanged() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%schanged%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getChanged()))));
    }

    // add `previous_transport_reference` to the URL query string
    if (getPreviousTransportReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sprevious_transport_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPreviousTransportReference()))));
    }

    // add `tracking_restarted` to the URL query string
    if (getTrackingRestarted() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%stracking_restarted%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTrackingRestarted()))));
    }

    return joiner.toString();
  }
}

