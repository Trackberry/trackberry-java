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
import com.trackberry.client.model.AutomationActionsInner;
import com.trackberry.client.model.AutomationConditionsInner;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;


import com.trackberry.client.ApiClient;
/**
 * A rule the organization programmed its shipments with: when the shipment changes (or arrives, or reaches the warehouse), if every condition holds, then its actions happen (setters before one-shots), once for the shipment or once for each of its packing lines that fits (&#x60;subject&#x60;). Read-only.
 */
@JsonPropertyOrder({
  Automation.JSON_PROPERTY_OBJECT,
  Automation.JSON_PROPERTY_ID,
  Automation.JSON_PROPERTY_NAME,
  Automation.JSON_PROPERTY_SUBJECT,
  Automation.JSON_PROPERTY_TRIGGER,
  Automation.JSON_PROPERTY_TRIGGER_PARAMETERS,
  Automation.JSON_PROPERTY_CONDITIONS,
  Automation.JSON_PROPERTY_ACTIONS,
  Automation.JSON_PROPERTY_PAUSED,
  Automation.JSON_PROPERTY_ARCHIVED,
  Automation.JSON_PROPERTY_POSITION,
  Automation.JSON_PROPERTY_CREATED_AT,
  Automation.JSON_PROPERTY_UPDATED_AT
})
@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class Automation {
  /**
   * Always &#x60;automation&#x60;.
   */
  public enum ObjectEnum {
    AUTOMATION(String.valueOf("automation")),
    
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

  public static final String JSON_PROPERTY_NAME = "name";
  @jakarta.annotation.Nonnull
  private String name;

  /**
   * What it acts on: the &#x60;shipment&#x60;, or each visible packing line of a shipment (&#x60;packing_line&#x60;, a \&quot;pallet line\&quot; in the app). On a packing line, the conditions on a line column (produce, variety, calibre, quality category, pack format, box brand) read that one line, the others the shipment it is on.
   */
  public enum SubjectEnum {
    SHIPMENT(String.valueOf("shipment")),
    
    PACKING_LINE(String.valueOf("packing_line")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    SubjectEnum(String value) {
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
    public static SubjectEnum fromValue(String value) {
      for (SubjectEnum b : SubjectEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_SUBJECT = "subject";
  @jakarta.annotation.Nonnull
  private SubjectEnum subject;

  /**
   * When it is looked at: &#x60;updated&#x60; whenever the shipment&#39;s data changes, &#x60;arrived&#x60; once the shipment has arrived, &#x60;in_warehouse&#x60; once it is in the warehouse. A rule on a &#x60;packing_line&#x60; waits for &#x60;packing_list_ready&#x60; (a packing list received since the rule was turned on has finished its checks), &#x60;arrived&#x60; or &#x60;in_warehouse&#x60; (the shipment got there since the rule was turned on), or &#x60;manual&#x60; (it runs only when an administrator confirms \&quot;Run now\&quot; in the app, which also reaches the lists from before). The rest are moments and events, and only actions done once run on them: &#x60;before_arrival&#x60; (N days before the ETA), &#x60;after_departure&#x60; (N days after the shipment sailed), &#x60;stuck_at_port&#x60; (N days after it arrived, while it is not in the warehouse), &#x60;before_free_time_ends&#x60; (N days before the last free day), &#x60;tracking_silent&#x60; (the carrier has said nothing new for N days), &#x60;eta_moved&#x60; (the ETA moved by N days or more), &#x60;check_failed&#x60; (a check fails) and &#x60;document_arrived&#x60; (a document of a type arrives). Their settings are in &#x60;trigger_parameters&#x60;.
   */
  public enum TriggerEnum {
    UPDATED(String.valueOf("updated")),
    
    ARRIVED(String.valueOf("arrived")),
    
    IN_WAREHOUSE(String.valueOf("in_warehouse")),
    
    PACKING_LIST_READY(String.valueOf("packing_list_ready")),
    
    MANUAL(String.valueOf("manual")),
    
    BEFORE_ARRIVAL(String.valueOf("before_arrival")),
    
    AFTER_DEPARTURE(String.valueOf("after_departure")),
    
    STUCK_AT_PORT(String.valueOf("stuck_at_port")),
    
    BEFORE_FREE_TIME_ENDS(String.valueOf("before_free_time_ends")),
    
    TRACKING_SILENT(String.valueOf("tracking_silent")),
    
    ETA_MOVED(String.valueOf("eta_moved")),
    
    CHECK_FAILED(String.valueOf("check_failed")),
    
    DOCUMENT_ARRIVED(String.valueOf("document_arrived")),
    
    UNKNOWN_DEFAULT_OPEN_API(String.valueOf("unknown_default_open_api"));

    private String value;

    TriggerEnum(String value) {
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
    public static TriggerEnum fromValue(String value) {
      for (TriggerEnum b : TriggerEnum.values()) {
        if (b.value.equals(value)) {
          return b;
        }
      }
      return UNKNOWN_DEFAULT_OPEN_API;
    }
  }

  public static final String JSON_PROPERTY_TRIGGER = "trigger";
  @jakarta.annotation.Nonnull
  private TriggerEnum trigger;

  public static final String JSON_PROPERTY_TRIGGER_PARAMETERS = "trigger_parameters";
  @jakarta.annotation.Nonnull
  private Map<String, Object> triggerParameters = new HashMap<>();

  public static final String JSON_PROPERTY_CONDITIONS = "conditions";
  @jakarta.annotation.Nonnull
  private List<AutomationConditionsInner> conditions = new ArrayList<>();

  public static final String JSON_PROPERTY_ACTIONS = "actions";
  @jakarta.annotation.Nonnull
  private List<AutomationActionsInner> actions = new ArrayList<>();

  public static final String JSON_PROPERTY_PAUSED = "paused";
  @jakarta.annotation.Nonnull
  private Boolean paused;

  public static final String JSON_PROPERTY_ARCHIVED = "archived";
  @jakarta.annotation.Nonnull
  private Boolean archived;

  public static final String JSON_PROPERTY_POSITION = "position";
  @jakarta.annotation.Nonnull
  private Integer position;

  public static final String JSON_PROPERTY_CREATED_AT = "created_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime createdAt;

  public static final String JSON_PROPERTY_UPDATED_AT = "updated_at";
  @jakarta.annotation.Nonnull
  private OffsetDateTime updatedAt;

  public Automation() { 
  }

  public Automation _object(@jakarta.annotation.Nonnull ObjectEnum _object) {
    this._object = _object;
    return this;
  }

  /**
   * Always &#x60;automation&#x60;.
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


  public Automation id(@jakarta.annotation.Nonnull String id) {
    this.id = id;
    return this;
  }

  /**
   * The automation id.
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


  public Automation name(@jakarta.annotation.Nonnull String name) {
    this.name = name;
    return this;
  }

  /**
   * The name the organization gave it.
   * @return name
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_NAME, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public String getName() {
    return name;
  }


  @JsonProperty(value = JSON_PROPERTY_NAME, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setName(@jakarta.annotation.Nonnull String name) {
    this.name = name;
  }


  public Automation subject(@jakarta.annotation.Nonnull SubjectEnum subject) {
    this.subject = subject;
    return this;
  }

  /**
   * What it acts on: the &#x60;shipment&#x60;, or each visible packing line of a shipment (&#x60;packing_line&#x60;, a \&quot;pallet line\&quot; in the app). On a packing line, the conditions on a line column (produce, variety, calibre, quality category, pack format, box brand) read that one line, the others the shipment it is on.
   * @return subject
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_SUBJECT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public SubjectEnum getSubject() {
    return subject;
  }


  @JsonProperty(value = JSON_PROPERTY_SUBJECT, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setSubject(@jakarta.annotation.Nonnull SubjectEnum subject) {
    this.subject = subject;
  }


  public Automation trigger(@jakarta.annotation.Nonnull TriggerEnum trigger) {
    this.trigger = trigger;
    return this;
  }

  /**
   * When it is looked at: &#x60;updated&#x60; whenever the shipment&#39;s data changes, &#x60;arrived&#x60; once the shipment has arrived, &#x60;in_warehouse&#x60; once it is in the warehouse. A rule on a &#x60;packing_line&#x60; waits for &#x60;packing_list_ready&#x60; (a packing list received since the rule was turned on has finished its checks), &#x60;arrived&#x60; or &#x60;in_warehouse&#x60; (the shipment got there since the rule was turned on), or &#x60;manual&#x60; (it runs only when an administrator confirms \&quot;Run now\&quot; in the app, which also reaches the lists from before). The rest are moments and events, and only actions done once run on them: &#x60;before_arrival&#x60; (N days before the ETA), &#x60;after_departure&#x60; (N days after the shipment sailed), &#x60;stuck_at_port&#x60; (N days after it arrived, while it is not in the warehouse), &#x60;before_free_time_ends&#x60; (N days before the last free day), &#x60;tracking_silent&#x60; (the carrier has said nothing new for N days), &#x60;eta_moved&#x60; (the ETA moved by N days or more), &#x60;check_failed&#x60; (a check fails) and &#x60;document_arrived&#x60; (a document of a type arrives). Their settings are in &#x60;trigger_parameters&#x60;.
   * @return trigger
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TRIGGER, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public TriggerEnum getTrigger() {
    return trigger;
  }


  @JsonProperty(value = JSON_PROPERTY_TRIGGER, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setTrigger(@jakarta.annotation.Nonnull TriggerEnum trigger) {
    this.trigger = trigger;
  }


  public Automation triggerParameters(@jakarta.annotation.Nonnull Map<String, Object> triggerParameters) {
    this.triggerParameters = triggerParameters;
    return this;
  }

  public Automation putTriggerParametersItem(String key, Object triggerParametersItem) {
    if (this.triggerParameters == null) {
      this.triggerParameters = new HashMap<>();
    }
    this.triggerParameters.put(key, triggerParametersItem);
    return this;
  }

  /**
   * What a moment or an event trigger waits for. Empty for the other triggers, and only the keys the trigger uses are present: &#x60;days&#x60; (an integer, for every trigger but &#x60;check_failed&#x60; and &#x60;document_arrived&#x60;), &#x60;direction&#x60; (&#x60;any&#x60;, &#x60;later&#x60; or &#x60;earlier&#x60;, for &#x60;eta_moved&#x60;), &#x60;check_type&#x60; (for &#x60;check_failed&#x60;, the key of the check as a shipment&#39;s checks name it; absent for any check) and &#x60;document_type&#x60; (for &#x60;document_arrived&#x60;, as a document&#39;s &#x60;document_type&#x60; names it).
   * @return triggerParameters
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_TRIGGER_PARAMETERS, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public Map<String, Object> getTriggerParameters() {
    return triggerParameters;
  }


  @JsonProperty(value = JSON_PROPERTY_TRIGGER_PARAMETERS, required = true)
  @JsonInclude(content = JsonInclude.Include.ALWAYS, value = JsonInclude.Include.ALWAYS)
  public void setTriggerParameters(@jakarta.annotation.Nonnull Map<String, Object> triggerParameters) {
    this.triggerParameters = triggerParameters;
  }


  public Automation conditions(@jakarta.annotation.Nonnull List<AutomationConditionsInner> conditions) {
    this.conditions = conditions;
    return this;
  }

  public Automation addConditionsItem(AutomationConditionsInner conditionsItem) {
    if (this.conditions == null) {
      this.conditions = new ArrayList<>();
    }
    this.conditions.add(conditionsItem);
    return this;
  }

  /**
   * What must hold, all of it. The values of one condition are alternatives. An empty list matches every shipment.
   * @return conditions
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_CONDITIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<AutomationConditionsInner> getConditions() {
    return conditions;
  }


  @JsonProperty(value = JSON_PROPERTY_CONDITIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setConditions(@jakarta.annotation.Nonnull List<AutomationConditionsInner> conditions) {
    this.conditions = conditions;
  }


  public Automation actions(@jakarta.annotation.Nonnull List<AutomationActionsInner> actions) {
    this.actions = actions;
    return this;
  }

  public Automation addActionsItem(AutomationActionsInner actionsItem) {
    if (this.actions == null) {
      this.actions = new ArrayList<>();
    }
    this.actions.add(actionsItem);
    return this;
  }

  /**
   * What happens, once the conditions hold, in the order they are done: one to five, at most one of each action. A rule on a &#x60;packing_line&#x60; has exactly one, &#x60;preallocate&#x60;.
   * @return actions
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_ACTIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public List<AutomationActionsInner> getActions() {
    return actions;
  }


  @JsonProperty(value = JSON_PROPERTY_ACTIONS, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setActions(@jakarta.annotation.Nonnull List<AutomationActionsInner> actions) {
    this.actions = actions;
  }


  public Automation paused(@jakarta.annotation.Nonnull Boolean paused) {
    this.paused = paused;
    return this;
  }

  /**
   * Whether it is switched off. A paused &#x60;set_warehouse&#x60; keeps the values it already set.
   * @return paused
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_PAUSED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Boolean getPaused() {
    return paused;
  }


  @JsonProperty(value = JSON_PROPERTY_PAUSED, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPaused(@jakarta.annotation.Nonnull Boolean paused) {
    this.paused = paused;
  }


  public Automation archived(@jakarta.annotation.Nonnull Boolean archived) {
    this.archived = archived;
    return this;
  }

  /**
   * Whether it was retired.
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


  public Automation position(@jakarta.annotation.Nonnull Integer position) {
    this.position = position;
    return this;
  }

  /**
   * Its place in the order of the organization&#39;s automations; lower runs first.
   * @return position
   */
  @jakarta.annotation.Nonnull
  @JsonProperty(value = JSON_PROPERTY_POSITION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public Integer getPosition() {
    return position;
  }


  @JsonProperty(value = JSON_PROPERTY_POSITION, required = true)
  @JsonInclude(value = JsonInclude.Include.ALWAYS)
  public void setPosition(@jakarta.annotation.Nonnull Integer position) {
    this.position = position;
  }


  public Automation createdAt(@jakarta.annotation.Nonnull OffsetDateTime createdAt) {
    this.createdAt = createdAt;
    return this;
  }

  /**
   * When it was created.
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


  public Automation updatedAt(@jakarta.annotation.Nonnull OffsetDateTime updatedAt) {
    this.updatedAt = updatedAt;
    return this;
  }

  /**
   * When it last changed.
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
  public Automation putAdditionalProperty(String key, Object value) {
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
   * Return true if this Automation object is equal to o.
   */
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    Automation automation = (Automation) o;
    return Objects.equals(this._object, automation._object) &&
        Objects.equals(this.id, automation.id) &&
        Objects.equals(this.name, automation.name) &&
        Objects.equals(this.subject, automation.subject) &&
        Objects.equals(this.trigger, automation.trigger) &&
        Objects.equals(this.triggerParameters, automation.triggerParameters) &&
        Objects.equals(this.conditions, automation.conditions) &&
        Objects.equals(this.actions, automation.actions) &&
        Objects.equals(this.paused, automation.paused) &&
        Objects.equals(this.archived, automation.archived) &&
        Objects.equals(this.position, automation.position) &&
        Objects.equals(this.createdAt, automation.createdAt) &&
        Objects.equals(this.updatedAt, automation.updatedAt)&&
        Objects.equals(this.additionalProperties, automation.additionalProperties);
  }

  @Override
  public int hashCode() {
    return Objects.hash(_object, id, name, subject, trigger, triggerParameters, conditions, actions, paused, archived, position, createdAt, updatedAt, additionalProperties);
  }

  @Override
  public String toString() {
    StringBuilder sb = new StringBuilder();
    sb.append("class Automation {\n");
    sb.append("    _object: ").append(toIndentedString(_object)).append("\n");
    sb.append("    id: ").append(toIndentedString(id)).append("\n");
    sb.append("    name: ").append(toIndentedString(name)).append("\n");
    sb.append("    subject: ").append(toIndentedString(subject)).append("\n");
    sb.append("    trigger: ").append(toIndentedString(trigger)).append("\n");
    sb.append("    triggerParameters: ").append(toIndentedString(triggerParameters)).append("\n");
    sb.append("    conditions: ").append(toIndentedString(conditions)).append("\n");
    sb.append("    actions: ").append(toIndentedString(actions)).append("\n");
    sb.append("    paused: ").append(toIndentedString(paused)).append("\n");
    sb.append("    archived: ").append(toIndentedString(archived)).append("\n");
    sb.append("    position: ").append(toIndentedString(position)).append("\n");
    sb.append("    createdAt: ").append(toIndentedString(createdAt)).append("\n");
    sb.append("    updatedAt: ").append(toIndentedString(updatedAt)).append("\n");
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

    // add `name` to the URL query string
    if (getName() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sname%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getName()))));
    }

    // add `subject` to the URL query string
    if (getSubject() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%ssubject%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getSubject()))));
    }

    // add `trigger` to the URL query string
    if (getTrigger() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%strigger%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getTrigger()))));
    }

    // add `trigger_parameters` to the URL query string
    if (getTriggerParameters() != null) {
      for (String _key : getTriggerParameters().keySet()) {
        joiner.add(String.format(java.util.Locale.ROOT, "%strigger_parameters%s%s=%s", prefix, suffix,
            "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, _key, containerSuffix),
            getTriggerParameters().get(_key), ApiClient.urlEncode(ApiClient.valueToString(getTriggerParameters().get(_key)))));
      }
    }

    // add `conditions` to the URL query string
    if (getConditions() != null) {
      for (int i = 0; i < getConditions().size(); i++) {
        if (getConditions().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sconditions%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getConditions().get(i)))));
        }
      }
    }

    // add `actions` to the URL query string
    if (getActions() != null) {
      for (int i = 0; i < getActions().size(); i++) {
        if (getActions().get(i) != null) {
          joiner.add(String.format(java.util.Locale.ROOT, "%sactions%s%s=%s", prefix, suffix,
              "".equals(suffix) ? "" : String.format(java.util.Locale.ROOT, "%s%d%s", containerPrefix, i, containerSuffix),
              ApiClient.urlEncode(ApiClient.valueToString(getActions().get(i)))));
        }
      }
    }

    // add `paused` to the URL query string
    if (getPaused() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%spaused%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPaused()))));
    }

    // add `archived` to the URL query string
    if (getArchived() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sarchived%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getArchived()))));
    }

    // add `position` to the URL query string
    if (getPosition() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%sposition%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getPosition()))));
    }

    // add `created_at` to the URL query string
    if (getCreatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%screated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getCreatedAt()))));
    }

    // add `updated_at` to the URL query string
    if (getUpdatedAt() != null) {
      joiner.add(String.format(java.util.Locale.ROOT, "%supdated_at%s=%s", prefix, suffix, ApiClient.urlEncode(ApiClient.valueToString(getUpdatedAt()))));
    }

    return joiner.toString();
  }
}

