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
import java.time.LocalDate;
import java.util.Arrays;
import org.openapitools.jackson.nullable.JsonNullable;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.openapitools.jackson.nullable.JsonNullable;
import java.util.NoSuchElementException;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * The fields to change; the ones left out keep their value. Send at least one.
 */
@JsonPropertyOrder({
  UpdateShipmentRequest.JSON_PROPERTY_REFERENCE,
  UpdateShipmentRequest.JSON_PROPERTY_ERP_REFERENCE,
  UpdateShipmentRequest.JSON_PROPERTY_CONSIGNOR,
  UpdateShipmentRequest.JSON_PROPERTY_DELIVERY_PLACE,
  UpdateShipmentRequest.JSON_PROPERTY_ETA,
  UpdateShipmentRequest.JSON_PROPERTY_ETD,
  UpdateShipmentRequest.JSON_PROPERTY_LOAD_TYPE,
  UpdateShipmentRequest.JSON_PROPERTY_HOUSE_BL,
  UpdateShipmentRequest.JSON_PROPERTY_FORWARDER_REFERENCE,
  UpdateShipmentRequest.JSON_PROPERTY_FORWARDER_ETA,
  UpdateShipmentRequest.JSON_PROPERTY_WAREHOUSE_ID,
  UpdateShipmentRequest.JSON_PROPERTY_SUPPLIER_ERP_CODE,
  UpdateShipmentRequest.JSON_PROPERTY_SUPPLIER_ERP_CODE_ID,
  UpdateShipmentRequest.JSON_PROPERTY_DEAL_TYPE
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class UpdateShipmentRequest {
  public static final String JSON_PROPERTY_REFERENCE = "reference";
  @jakarta.annotation.Nullable
  private String reference;

  public static final String JSON_PROPERTY_ERP_REFERENCE = "erp_reference";
  private JsonNullable<String> erpReference = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_CONSIGNOR = "consignor";
  private JsonNullable<String> consignor = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_DELIVERY_PLACE = "delivery_place";
  private JsonNullable<String> deliveryPlace = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_ETA = "eta";
  private JsonNullable<LocalDate> eta = JsonNullable.<LocalDate>undefined();

  public static final String JSON_PROPERTY_ETD = "etd";
  private JsonNullable<LocalDate> etd = JsonNullable.<LocalDate>undefined();

  /**
   * A full container load (&#x60;fcl&#x60;) or less than a container load (&#x60;lcl&#x60;).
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
  private JsonNullable<LoadTypeEnum> loadType = JsonNullable.<LoadTypeEnum>undefined();

  public static final String JSON_PROPERTY_HOUSE_BL = "house_bl";
  private JsonNullable<String> houseBl = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_FORWARDER_REFERENCE = "forwarder_reference";
  private JsonNullable<String> forwarderReference = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_FORWARDER_ETA = "forwarder_eta";
  private JsonNullable<LocalDate> forwarderEta = JsonNullable.<LocalDate>undefined();

  public static final String JSON_PROPERTY_WAREHOUSE_ID = "warehouse_id";
  private JsonNullable<String> warehouseId = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_SUPPLIER_ERP_CODE = "supplier_erp_code";
  private JsonNullable<String> supplierErpCode = JsonNullable.<String>undefined();

  public static final String JSON_PROPERTY_SUPPLIER_ERP_CODE_ID = "supplier_erp_code_id";
  private JsonNullable<String> supplierErpCodeId = JsonNullable.<String>undefined();

  /**
   * The shipment&#39;s own deal type, &#x60;fixed_price&#x60; or &#x60;commission&#x60;. Null clears it, and the shipment follows its supplier&#39;s default, then the organization&#39;s; the answer&#39;s &#x60;deal_type&#x60; shows the one that applies. A deal type set here is never changed by an automation. The change is recorded in the audit log as &#x60;shipment.deal_type_changed&#x60;; on a shipment the ERP received it is a change since export.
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
  private JsonNullable<DealTypeEnum> dealType = JsonNullable.<DealTypeEnum>undefined();

  public UpdateShipmentRequest() { 
  }

  public UpdateShipmentRequest reference(@jakarta.annotation.Nullable String reference) {
    this.reference = reference;
    return this;
  }

  /**
   * Trackberry&#39;s reference for the shipment. Unique in the organization; cannot be blank.
   * @return reference
   */
  @jakarta.annotation.Nullable
  @JsonProperty(value = JSON_PROPERTY_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public String getReference() {
    return reference;
  }


  @JsonProperty(value = JSON_PROPERTY_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)
  public void setReference(@jakarta.annotation.Nullable String reference) {
    this.reference = reference;
  }


  public UpdateShipmentRequest erpReference(@jakarta.annotation.Nullable String erpReference) {
    this.erpReference = JsonNullable.<String>of(erpReference);
    return this;
  }

  /**
   * The reference in your ERP or purchasing system.
   * @return erpReference
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getErpReference() {
        return erpReference.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ERP_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getErpReference_JsonNullable() {
    return erpReference;
  }
  
  @JsonProperty(JSON_PROPERTY_ERP_REFERENCE)
  public void setErpReference_JsonNullable(JsonNullable<String> erpReference) {
    this.erpReference = erpReference;
  }

  public void setErpReference(@jakarta.annotation.Nullable String erpReference) {
    this.erpReference = JsonNullable.<String>of(erpReference);
  }


  public UpdateShipmentRequest consignor(@jakarta.annotation.Nullable String consignor) {
    this.consignor = JsonNullable.<String>of(consignor);
    return this;
  }

  /**
   * The consignor (shipper) as named on the shipment.
   * @return consignor
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getConsignor() {
        return consignor.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_CONSIGNOR, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getConsignor_JsonNullable() {
    return consignor;
  }
  
  @JsonProperty(JSON_PROPERTY_CONSIGNOR)
  public void setConsignor_JsonNullable(JsonNullable<String> consignor) {
    this.consignor = consignor;
  }

  public void setConsignor(@jakarta.annotation.Nullable String consignor) {
    this.consignor = JsonNullable.<String>of(consignor);
  }


  public UpdateShipmentRequest deliveryPlace(@jakarta.annotation.Nullable String deliveryPlace) {
    this.deliveryPlace = JsonNullable.<String>of(deliveryPlace);
    return this;
  }

  /**
   * Where the goods are delivered to, as an address or a place (\&quot;Industriestr. 5, 40213 Düsseldorf, Germany\&quot;). Its postal code, city and country are read from it again, and the answer&#39;s &#x60;delivery_place&#x60; shows them.
   * @return deliveryPlace
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getDeliveryPlace() {
        return deliveryPlace.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_DELIVERY_PLACE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getDeliveryPlace_JsonNullable() {
    return deliveryPlace;
  }
  
  @JsonProperty(JSON_PROPERTY_DELIVERY_PLACE)
  public void setDeliveryPlace_JsonNullable(JsonNullable<String> deliveryPlace) {
    this.deliveryPlace = deliveryPlace;
  }

  public void setDeliveryPlace(@jakarta.annotation.Nullable String deliveryPlace) {
    this.deliveryPlace = JsonNullable.<String>of(deliveryPlace);
  }


  public UpdateShipmentRequest eta(@jakarta.annotation.Nullable LocalDate eta) {
    this.eta = JsonNullable.<LocalDate>of(eta);
    return this;
  }

  /**
   * Estimated arrival as a day, on the destination port&#39;s clock.
   * @return eta
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public LocalDate getEta() {
        return eta.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<LocalDate> getEta_JsonNullable() {
    return eta;
  }
  
  @JsonProperty(JSON_PROPERTY_ETA)
  public void setEta_JsonNullable(JsonNullable<LocalDate> eta) {
    this.eta = eta;
  }

  public void setEta(@jakarta.annotation.Nullable LocalDate eta) {
    this.eta = JsonNullable.<LocalDate>of(eta);
  }


  public UpdateShipmentRequest etd(@jakarta.annotation.Nullable LocalDate etd) {
    this.etd = JsonNullable.<LocalDate>of(etd);
    return this;
  }

  /**
   * Estimated departure as a day, on the origin port&#39;s clock.
   * @return etd
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public LocalDate getEtd() {
        return etd.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_ETD, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<LocalDate> getEtd_JsonNullable() {
    return etd;
  }
  
  @JsonProperty(JSON_PROPERTY_ETD)
  public void setEtd_JsonNullable(JsonNullable<LocalDate> etd) {
    this.etd = etd;
  }

  public void setEtd(@jakarta.annotation.Nullable LocalDate etd) {
    this.etd = JsonNullable.<LocalDate>of(etd);
  }


  public UpdateShipmentRequest loadType(@jakarta.annotation.Nullable LoadTypeEnum loadType) {
    this.loadType = JsonNullable.<LoadTypeEnum>of(loadType);
    return this;
  }

  /**
   * A full container load (&#x60;fcl&#x60;) or less than a container load (&#x60;lcl&#x60;).
   * @return loadType
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public LoadTypeEnum getLoadType() {
        return loadType.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_LOAD_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<LoadTypeEnum> getLoadType_JsonNullable() {
    return loadType;
  }
  
  @JsonProperty(JSON_PROPERTY_LOAD_TYPE)
  public void setLoadType_JsonNullable(JsonNullable<LoadTypeEnum> loadType) {
    this.loadType = loadType;
  }

  public void setLoadType(@jakarta.annotation.Nullable LoadTypeEnum loadType) {
    this.loadType = JsonNullable.<LoadTypeEnum>of(loadType);
  }


  public UpdateShipmentRequest houseBl(@jakarta.annotation.Nullable String houseBl) {
    this.houseBl = JsonNullable.<String>of(houseBl);
    return this;
  }

  /**
   * The forwarder&#39;s house bill of lading number.
   * @return houseBl
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getHouseBl() {
        return houseBl.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_HOUSE_BL, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getHouseBl_JsonNullable() {
    return houseBl;
  }
  
  @JsonProperty(JSON_PROPERTY_HOUSE_BL)
  public void setHouseBl_JsonNullable(JsonNullable<String> houseBl) {
    this.houseBl = houseBl;
  }

  public void setHouseBl(@jakarta.annotation.Nullable String houseBl) {
    this.houseBl = JsonNullable.<String>of(houseBl);
  }


  public UpdateShipmentRequest forwarderReference(@jakarta.annotation.Nullable String forwarderReference) {
    this.forwarderReference = JsonNullable.<String>of(forwarderReference);
    return this;
  }

  /**
   * The forwarder&#39;s own reference for the shipment.
   * @return forwarderReference
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getForwarderReference() {
        return forwarderReference.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_FORWARDER_REFERENCE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getForwarderReference_JsonNullable() {
    return forwarderReference;
  }
  
  @JsonProperty(JSON_PROPERTY_FORWARDER_REFERENCE)
  public void setForwarderReference_JsonNullable(JsonNullable<String> forwarderReference) {
    this.forwarderReference = forwarderReference;
  }

  public void setForwarderReference(@jakarta.annotation.Nullable String forwarderReference) {
    this.forwarderReference = JsonNullable.<String>of(forwarderReference);
  }


  public UpdateShipmentRequest forwarderEta(@jakarta.annotation.Nullable LocalDate forwarderEta) {
    this.forwarderEta = JsonNullable.<LocalDate>of(forwarderEta);
    return this;
  }

  /**
   * The forwarder&#39;s estimated arrival as a day.
   * @return forwarderEta
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public LocalDate getForwarderEta() {
        return forwarderEta.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_FORWARDER_ETA, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<LocalDate> getForwarderEta_JsonNullable() {
    return forwarderEta;
  }
  
  @JsonProperty(JSON_PROPERTY_FORWARDER_ETA)
  public void setForwarderEta_JsonNullable(JsonNullable<LocalDate> forwarderEta) {
    this.forwarderEta = forwarderEta;
  }

  public void setForwarderEta(@jakarta.annotation.Nullable LocalDate forwarderEta) {
    this.forwarderEta = JsonNullable.<LocalDate>of(forwarderEta);
  }


  public UpdateShipmentRequest warehouseId(@jakarta.annotation.Nullable String warehouseId) {
    this.warehouseId = JsonNullable.<String>of(warehouseId);
    return this;
  }

  /**
   * The warehouse the shipment is delivered to, a warehouse id (&#x60;whs_&#x60; prefix) of an active warehouse of the organization. Null goes back to the organization&#39;s default. The change is recorded in the audit log.
   * @return warehouseId
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getWarehouseId() {
        return warehouseId.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_WAREHOUSE_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getWarehouseId_JsonNullable() {
    return warehouseId;
  }
  
  @JsonProperty(JSON_PROPERTY_WAREHOUSE_ID)
  public void setWarehouseId_JsonNullable(JsonNullable<String> warehouseId) {
    this.warehouseId = warehouseId;
  }

  public void setWarehouseId(@jakarta.annotation.Nullable String warehouseId) {
    this.warehouseId = JsonNullable.<String>of(warehouseId);
  }


  public UpdateShipmentRequest supplierErpCode(@jakarta.annotation.Nullable String supplierErpCode) {
    this.supplierErpCode = JsonNullable.<String>of(supplierErpCode);
    return this;
  }

  /**
   * Which of the supplier&#39;s ERP codes the shipment goes to the ERP with, as the code (case aside): one of the supplier&#39;s &#x60;erp_codes&#x60; (&#x60;get_company&#x60;). Any other code, or a shipment with no supplier, is a 400. Null goes back to the supplier&#39;s default code. Trackberry never picks one from the invoice currency. Another supplier clears the choice, and so does deleting the code. The change is recorded in the audit log as &#x60;shipment.supplier_erp_code_changed&#x60;; on a shipment the ERP received it is a change since export.
   * @return supplierErpCode
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getSupplierErpCode() {
        return supplierErpCode.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_ERP_CODE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getSupplierErpCode_JsonNullable() {
    return supplierErpCode;
  }
  
  @JsonProperty(JSON_PROPERTY_SUPPLIER_ERP_CODE)
  public void setSupplierErpCode_JsonNullable(JsonNullable<String> supplierErpCode) {
    this.supplierErpCode = supplierErpCode;
  }

  public void setSupplierErpCode(@jakarta.annotation.Nullable String supplierErpCode) {
    this.supplierErpCode = JsonNullable.<String>of(supplierErpCode);
  }


  public UpdateShipmentRequest supplierErpCodeId(@jakarta.annotation.Nullable String supplierErpCodeId) {
    this.supplierErpCodeId = JsonNullable.<String>of(supplierErpCodeId);
    return this;
  }

  /**
   * The same choice by the code&#39;s id (&#x60;erc_&#x60; prefix). Send this or &#x60;supplier_erp_code&#x60;, not both.
   * @return supplierErpCodeId
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public String getSupplierErpCodeId() {
        return supplierErpCodeId.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_SUPPLIER_ERP_CODE_ID, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<String> getSupplierErpCodeId_JsonNullable() {
    return supplierErpCodeId;
  }
  
  @JsonProperty(JSON_PROPERTY_SUPPLIER_ERP_CODE_ID)
  public void setSupplierErpCodeId_JsonNullable(JsonNullable<String> supplierErpCodeId) {
    this.supplierErpCodeId = supplierErpCodeId;
  }

  public void setSupplierErpCodeId(@jakarta.annotation.Nullable String supplierErpCodeId) {
    this.supplierErpCodeId = JsonNullable.<String>of(supplierErpCodeId);
  }


  public UpdateShipmentRequest dealType(@jakarta.annotation.Nullable DealTypeEnum dealType) {
    this.dealType = JsonNullable.<DealTypeEnum>of(dealType);
    return this;
  }

  /**
   * The shipment&#39;s own deal type, &#x60;fixed_price&#x60; or &#x60;commission&#x60;. Null clears it, and the shipment follows its supplier&#39;s default, then the organization&#39;s; the answer&#39;s &#x60;deal_type&#x60; shows the one that applies. A deal type set here is never changed by an automation. The change is recorded in the audit log as &#x60;shipment.deal_type_changed&#x60;; on a shipment the ERP received it is a change since export.
   * @return dealType
   */
  @jakarta.annotation.Nullable
  @JsonIgnore
  public DealTypeEnum getDealType() {
        return dealType.orElse(null);
  }

  @JsonProperty(value = JSON_PROPERTY_DEAL_TYPE, required = false)
  @JsonInclude(value = JsonInclude.Include.USE_DEFAULTS)

  public JsonNullable<DealTypeEnum> getDealType_JsonNullable() {
    return dealType;
  }
  
  @JsonProperty(JSON_PROPERTY_DEAL_TYPE)
  public void setDealType_JsonNullable(JsonNullable<DealTypeEnum> dealType) {
    this.dealType = dealType;
  }

  public void setDealType(@jakarta.annotation.Nullable DealTypeEnum dealType) {
    this.dealType = JsonNullable.<DealTypeEnum>of(dealType);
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
  public UpdateShipmentRequest putAdditionalProperty(String key, Object value) {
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
   * Return true if this update_shipment_request object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    UpdateShipmentRequest updateShipmentRequest = (UpdateShipmentRequest) o;
    return Objects.equals(this.reference, updateShipmentRequest.reference) &&
        equalsNullable(this.erpReference, updateShipmentRequest.erpReference) &&
        equalsNullable(this.consignor, updateShipmentRequest.consignor) &&
        equalsNullable(this.deliveryPlace, updateShipmentRequest.deliveryPlace) &&
        equalsNullable(this.eta, updateShipmentRequest.eta) &&
        equalsNullable(this.etd, updateShipmentRequest.etd) &&
        equalsNullable(this.loadType, updateShipmentRequest.loadType) &&
        equalsNullable(this.houseBl, updateShipmentRequest.houseBl) &&
        equalsNullable(this.forwarderReference, updateShipmentRequest.forwarderReference) &&
        equalsNullable(this.forwarderEta, updateShipmentRequest.forwarderEta) &&
        equalsNullable(this.warehouseId, updateShipmentRequest.warehouseId) &&
        equalsNullable(this.supplierErpCode, updateShipmentRequest.supplierErpCode) &&
        equalsNullable(this.supplierErpCodeId, updateShipmentRequest.supplierErpCodeId) &&
        equalsNullable(this.dealType, updateShipmentRequest.dealType)&&
        Objects.equals(this.additionalProperties, updateShipmentRequest.additionalProperties);
  }

  private static <T> boolean equalsNullable(JsonNullable<T> a, JsonNullable<T> b) {
    return a == b || (a != null && b != null && a.isPresent() && b.isPresent() && Objects.deepEquals(a.get(), b.get()));
  }

  @Override
  public int hashCode() {
    return Objects.hash(reference, hashCodeNullable(erpReference), hashCodeNullable(consignor), hashCodeNullable(deliveryPlace), hashCodeNullable(eta), hashCodeNullable(etd), hashCodeNullable(loadType), hashCodeNullable(houseBl), hashCodeNullable(forwarderReference), hashCodeNullable(forwarderEta), hashCodeNullable(warehouseId), hashCodeNullable(supplierErpCode), hashCodeNullable(supplierErpCodeId), hashCodeNullable(dealType), additionalProperties);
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
    sb.append("class UpdateShipmentRequest {\n");
    sb.append("    reference: ").append(toIndentedString(reference)).append("\n");
    sb.append("    erpReference: ").append(toIndentedString(erpReference)).append("\n");
    sb.append("    consignor: ").append(toIndentedString(consignor)).append("\n");
    sb.append("    deliveryPlace: ").append(toIndentedString(deliveryPlace)).append("\n");
    sb.append("    eta: ").append(toIndentedString(eta)).append("\n");
    sb.append("    etd: ").append(toIndentedString(etd)).append("\n");
    sb.append("    loadType: ").append(toIndentedString(loadType)).append("\n");
    sb.append("    houseBl: ").append(toIndentedString(houseBl)).append("\n");
    sb.append("    forwarderReference: ").append(toIndentedString(forwarderReference)).append("\n");
    sb.append("    forwarderEta: ").append(toIndentedString(forwarderEta)).append("\n");
    sb.append("    warehouseId: ").append(toIndentedString(warehouseId)).append("\n");
    sb.append("    supplierErpCode: ").append(toIndentedString(supplierErpCode)).append("\n");
    sb.append("    supplierErpCodeId: ").append(toIndentedString(supplierErpCodeId)).append("\n");
    sb.append("    dealType: ").append(toIndentedString(dealType)).append("\n");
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

    // add `reference` to the URL query string
    if (getReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sreference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getReference()))));
    }

    // add `erp_reference` to the URL query string
    if (getErpReference() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%serp_reference%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getErpReference()))));
    }

    // add `consignor` to the URL query string
    if (getConsignor() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sconsignor%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getConsignor()))));
    }

    // add `delivery_place` to the URL query string
    if (getDeliveryPlace() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdelivery_place%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDeliveryPlace()))));
    }

    // add `eta` to the URL query string
    if (getEta() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%seta%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEta()))));
    }

    // add `etd` to the URL query string
    if (getEtd() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%setd%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getEtd()))));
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

    // add `warehouse_id` to the URL query string
    if (getWarehouseId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%swarehouse_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getWarehouseId()))));
    }

    // add `supplier_erp_code` to the URL query string
    if (getSupplierErpCode() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier_erp_code%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupplierErpCode()))));
    }

    // add `supplier_erp_code_id` to the URL query string
    if (getSupplierErpCodeId() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssupplier_erp_code_id%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSupplierErpCodeId()))));
    }

    // add `deal_type` to the URL query string
    if (getDealType() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sdeal_type%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getDealType()))));
    }

    return joiner.toString();
  }
}

