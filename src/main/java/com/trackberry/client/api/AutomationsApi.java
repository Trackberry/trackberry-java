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

package com.trackberry.client.api;

import com.trackberry.client.ApiClient;
import com.trackberry.client.ApiException;
import com.trackberry.client.ApiResponse;
import com.trackberry.client.Configuration;
import com.trackberry.client.Pair;

import com.trackberry.client.model.AutomationBackfill;
import com.trackberry.client.model.AutomationList;
import com.trackberry.client.model.AutomationRunList;
import com.trackberry.client.model.Error;
import com.trackberry.client.model.RunAutomationOnExistingRequest;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.http.HttpRequest;
import java.nio.channels.Channels;
import java.nio.channels.Pipe;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import java.util.ArrayList;
import java.util.StringJoiner;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

@jakarta.annotation.Generated(value = "org.openapitools.codegen.languages.JavaClientCodegen", comments = "Generator version: 7.28.0")
public class AutomationsApi {
  /**
   * Utility class for extending HttpRequest.Builder functionality.
   */
  private static class HttpRequestBuilderExtensions {
    /**
     * Adds additional headers to the provided HttpRequest.Builder. Useful for adding method/endpoint specific headers.
     *
     * @param builder the HttpRequest.Builder to which headers will be added
     * @param headers a map of header names and values to add; may be null
     * @return the same HttpRequest.Builder instance with the additional headers set
     */
    static HttpRequest.Builder withAdditionalHeaders(HttpRequest.Builder builder, Map<String, String> headers) {
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                builder.header(entry.getKey(), entry.getValue());
            }
        }
        return builder;
    }
  }
  private final HttpClient memberVarHttpClient;
  private final ObjectMapper memberVarObjectMapper;
  private final String memberVarBaseUri;
  private final Consumer<HttpRequest.Builder> memberVarInterceptor;
  private final Duration memberVarReadTimeout;
  private final Consumer<HttpResponse<InputStream>> memberVarResponseInterceptor;
  private final Consumer<HttpResponse<InputStream>> memberVarAsyncResponseInterceptor;

  public AutomationsApi() {
    this(Configuration.getDefaultApiClient());
  }

  public AutomationsApi(ApiClient apiClient) {
    memberVarHttpClient = apiClient.getHttpClient();
    memberVarObjectMapper = apiClient.getObjectMapper();
    memberVarBaseUri = apiClient.getBaseUri();
    memberVarInterceptor = apiClient.getRequestInterceptor();
    memberVarReadTimeout = apiClient.getReadTimeout();
    memberVarResponseInterceptor = apiClient.getResponseInterceptor();
    memberVarAsyncResponseInterceptor = apiClient.getAsyncResponseInterceptor();
  }


  protected ApiException getApiException(String operationId, HttpResponse<InputStream> response) throws IOException {
    InputStream responseBody = ApiClient.getResponseBody(response);
    String body = null;
    try {
      body = responseBody == null ? null : new String(responseBody.readAllBytes());
    } finally {
      if (responseBody != null) {
        responseBody.close();
      }
    }
    String message = formatExceptionMessage(operationId, response.statusCode(), body);
    return new ApiException(response.statusCode(), message, response.headers(), body);
  }

  private String formatExceptionMessage(String operationId, int statusCode, String body) {
    if (body == null || body.isEmpty()) {
      body = "[no body]";
    }
    return operationId + " call failed with: " + statusCode + " - " + body;
  }

  /**
   * Download file from the given response.
   *
   * @param response Response
   * @return File
   * @throws ApiException If fail to read file content from response and write to disk
   */
  public File downloadFileFromResponse(HttpResponse<InputStream> response, InputStream responseBody) throws ApiException {
    if (responseBody == null) {
      throw new ApiException(new IOException("Response body is empty"));
    }
    try {
      File file = prepareDownloadFile(response);
      java.nio.file.Files.copy(responseBody, file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      return file;
    } catch (IOException e) {
      throw new ApiException(e);
    }
  }

  /**
   * <p>Prepare the file for download from the response.</p>
   *
   * @param response a {@link java.net.http.HttpResponse} object.
   * @return a {@link java.io.File} object.
   * @throws java.io.IOException if any.
   */
  private File prepareDownloadFile(HttpResponse<InputStream> response) throws IOException {
    String filename = null;
    java.util.Optional<String> contentDisposition = response.headers().firstValue("Content-Disposition");
    if (contentDisposition.isPresent() && !"".equals(contentDisposition.get())) {
      // Get filename from the Content-Disposition header.
      java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("filename=['\"]?([^'\"\\s]+)['\"]?");
      java.util.regex.Matcher matcher = pattern.matcher(contentDisposition.get());
      if (matcher.find())
        filename = matcher.group(1);
    }
    File file = null;
    if (filename != null) {
      java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("swagger-gen-native");
      java.nio.file.Path filePath = java.nio.file.Files.createFile(tempDir.resolve(filename));
      file = filePath.toFile();
      tempDir.toFile().deleteOnExit();   // best effort cleanup
      file.deleteOnExit(); // best effort cleanup
    } else {
      file = java.nio.file.Files.createTempFile("download-", "").toFile();
      file.deleteOnExit(); // best effort cleanup
    }
    return file;
  }

  /**
   * List what the automations did
   * Use this for \&quot;why did this container go to Hamburg\&quot;, \&quot;what did the automations do to this shipment\&quot; or \&quot;which automations are failing\&quot;. It is the activity log of the organization&#39;s automations: each entry is one thing an automation did to one shipment (or one pallet line of it), decided not to do (&#x60;skipped&#x60;, with a &#x60;reason&#x60;), or failed to do, with the &#x60;changes&#x60; as data and a &#x60;summary&#x60; in words. A failed entry carries &#x60;error&#x60; and &#x60;error_message&#x60; only for admins and owners; for anybody else it says only that it failed. Newest first, keyset paged. All filters are optional and combine with AND. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListAutomationRunsRequest}
   * @return AutomationRunList
   * @throws ApiException if fails to make API call
   */
  public AutomationRunList listAutomationRuns(APIListAutomationRunsRequest apiRequest) throws ApiException {
    return listAutomationRuns(apiRequest, null);
  }

  /**
   * List what the automations did
   * Use this for \&quot;why did this container go to Hamburg\&quot;, \&quot;what did the automations do to this shipment\&quot; or \&quot;which automations are failing\&quot;. It is the activity log of the organization&#39;s automations: each entry is one thing an automation did to one shipment (or one pallet line of it), decided not to do (&#x60;skipped&#x60;, with a &#x60;reason&#x60;), or failed to do, with the &#x60;changes&#x60; as data and a &#x60;summary&#x60; in words. A failed entry carries &#x60;error&#x60; and &#x60;error_message&#x60; only for admins and owners; for anybody else it says only that it failed. Newest first, keyset paged. All filters are optional and combine with AND. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListAutomationRunsRequest}
   * @param headers Optional headers to include in the request
   * @return AutomationRunList
   * @throws ApiException if fails to make API call
   */
  public AutomationRunList listAutomationRuns(APIListAutomationRunsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String automationId = apiRequest.automationId();
    @jakarta.annotation.Nullable
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String status = apiRequest.status();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listAutomationRuns(trackberryVersion, limit, automationId, shipmentId, status, startingAfter, headers);
  }

  /**
   * List what the automations did
   * Use this for \&quot;why did this container go to Hamburg\&quot;, \&quot;what did the automations do to this shipment\&quot; or \&quot;which automations are failing\&quot;. It is the activity log of the organization&#39;s automations: each entry is one thing an automation did to one shipment (or one pallet line of it), decided not to do (&#x60;skipped&#x60;, with a &#x60;reason&#x60;), or failed to do, with the &#x60;changes&#x60; as data and a &#x60;summary&#x60; in words. A failed entry carries &#x60;error&#x60; and &#x60;error_message&#x60; only for admins and owners; for anybody else it says only that it failed. Newest first, keyset paged. All filters are optional and combine with AND. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListAutomationRunsRequest}
   * @return ApiResponse&lt;AutomationRunList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationRunList> listAutomationRunsWithHttpInfo(APIListAutomationRunsRequest apiRequest) throws ApiException {
    return listAutomationRunsWithHttpInfo(apiRequest, null);
  }

  /**
   * List what the automations did
   * Use this for \&quot;why did this container go to Hamburg\&quot;, \&quot;what did the automations do to this shipment\&quot; or \&quot;which automations are failing\&quot;. It is the activity log of the organization&#39;s automations: each entry is one thing an automation did to one shipment (or one pallet line of it), decided not to do (&#x60;skipped&#x60;, with a &#x60;reason&#x60;), or failed to do, with the &#x60;changes&#x60; as data and a &#x60;summary&#x60; in words. A failed entry carries &#x60;error&#x60; and &#x60;error_message&#x60; only for admins and owners; for anybody else it says only that it failed. Newest first, keyset paged. All filters are optional and combine with AND. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListAutomationRunsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;AutomationRunList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationRunList> listAutomationRunsWithHttpInfo(APIListAutomationRunsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    Integer limit = apiRequest.limit();
    String automationId = apiRequest.automationId();
    String shipmentId = apiRequest.shipmentId();
    String status = apiRequest.status();
    String startingAfter = apiRequest.startingAfter();
    return listAutomationRunsWithHttpInfo(trackberryVersion, limit, automationId, shipmentId, status, startingAfter, headers);
  }

  /**
   * List what the automations did
   * Use this for \&quot;why did this container go to Hamburg\&quot;, \&quot;what did the automations do to this shipment\&quot; or \&quot;which automations are failing\&quot;. It is the activity log of the organization&#39;s automations: each entry is one thing an automation did to one shipment (or one pallet line of it), decided not to do (&#x60;skipped&#x60;, with a &#x60;reason&#x60;), or failed to do, with the &#x60;changes&#x60; as data and a &#x60;summary&#x60; in words. A failed entry carries &#x60;error&#x60; and &#x60;error_message&#x60; only for admins and owners; for anybody else it says only that it failed. Newest first, keyset paged. All filters are optional and combine with AND. Needs the &#x60;read&#x60; scope.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param automationId Only this automation&#39;s entries (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. Another prefix is a 400; one from another organization matches nothing. (optional)
   * @param shipmentId Only the entries about this shipment (&#x60;shp_&#x60; prefix). Another prefix is a 400; one from another organization matches nothing. (optional)
   * @param status Only entries with this status. Anything else is a 400. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last entry of the previous page. Must start with &#x60;aur_&#x60;; anything else is a 400. (optional)
   * @return AutomationRunList
   * @throws ApiException if fails to make API call
   */
  public AutomationRunList listAutomationRuns(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String automationId, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listAutomationRuns(trackberryVersion, limit, automationId, shipmentId, status, startingAfter, null);
  }

  /**
   * List what the automations did
   * Use this for \&quot;why did this container go to Hamburg\&quot;, \&quot;what did the automations do to this shipment\&quot; or \&quot;which automations are failing\&quot;. It is the activity log of the organization&#39;s automations: each entry is one thing an automation did to one shipment (or one pallet line of it), decided not to do (&#x60;skipped&#x60;, with a &#x60;reason&#x60;), or failed to do, with the &#x60;changes&#x60; as data and a &#x60;summary&#x60; in words. A failed entry carries &#x60;error&#x60; and &#x60;error_message&#x60; only for admins and owners; for anybody else it says only that it failed. Newest first, keyset paged. All filters are optional and combine with AND. Needs the &#x60;read&#x60; scope.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param automationId Only this automation&#39;s entries (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. Another prefix is a 400; one from another organization matches nothing. (optional)
   * @param shipmentId Only the entries about this shipment (&#x60;shp_&#x60; prefix). Another prefix is a 400; one from another organization matches nothing. (optional)
   * @param status Only entries with this status. Anything else is a 400. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last entry of the previous page. Must start with &#x60;aur_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return AutomationRunList
   * @throws ApiException if fails to make API call
   */
  public AutomationRunList listAutomationRuns(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String automationId, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<AutomationRunList> localVarResponse = listAutomationRunsWithHttpInfo(trackberryVersion, limit, automationId, shipmentId, status, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List what the automations did
   * Use this for \&quot;why did this container go to Hamburg\&quot;, \&quot;what did the automations do to this shipment\&quot; or \&quot;which automations are failing\&quot;. It is the activity log of the organization&#39;s automations: each entry is one thing an automation did to one shipment (or one pallet line of it), decided not to do (&#x60;skipped&#x60;, with a &#x60;reason&#x60;), or failed to do, with the &#x60;changes&#x60; as data and a &#x60;summary&#x60; in words. A failed entry carries &#x60;error&#x60; and &#x60;error_message&#x60; only for admins and owners; for anybody else it says only that it failed. Newest first, keyset paged. All filters are optional and combine with AND. Needs the &#x60;read&#x60; scope.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param automationId Only this automation&#39;s entries (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. Another prefix is a 400; one from another organization matches nothing. (optional)
   * @param shipmentId Only the entries about this shipment (&#x60;shp_&#x60; prefix). Another prefix is a 400; one from another organization matches nothing. (optional)
   * @param status Only entries with this status. Anything else is a 400. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last entry of the previous page. Must start with &#x60;aur_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;AutomationRunList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationRunList> listAutomationRunsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String automationId, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listAutomationRunsWithHttpInfo(trackberryVersion, limit, automationId, shipmentId, status, startingAfter, null);
  }

  /**
   * List what the automations did
   * Use this for \&quot;why did this container go to Hamburg\&quot;, \&quot;what did the automations do to this shipment\&quot; or \&quot;which automations are failing\&quot;. It is the activity log of the organization&#39;s automations: each entry is one thing an automation did to one shipment (or one pallet line of it), decided not to do (&#x60;skipped&#x60;, with a &#x60;reason&#x60;), or failed to do, with the &#x60;changes&#x60; as data and a &#x60;summary&#x60; in words. A failed entry carries &#x60;error&#x60; and &#x60;error_message&#x60; only for admins and owners; for anybody else it says only that it failed. Newest first, keyset paged. All filters are optional and combine with AND. Needs the &#x60;read&#x60; scope.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param automationId Only this automation&#39;s entries (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. Another prefix is a 400; one from another organization matches nothing. (optional)
   * @param shipmentId Only the entries about this shipment (&#x60;shp_&#x60; prefix). Another prefix is a 400; one from another organization matches nothing. (optional)
   * @param status Only entries with this status. Anything else is a 400. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last entry of the previous page. Must start with &#x60;aur_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;AutomationRunList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationRunList> listAutomationRunsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String automationId, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listAutomationRunsRequestBuilder(trackberryVersion, limit, automationId, shipmentId, status, startingAfter, headers);
    try {
      HttpResponse<InputStream> localVarResponse = memberVarHttpClient.send(
          localVarRequestBuilder.build(),
          HttpResponse.BodyHandlers.ofInputStream());
      if (memberVarResponseInterceptor != null) {
        memberVarResponseInterceptor.accept(localVarResponse);
      }
      InputStream localVarResponseBody = null;
      try {
        if (localVarResponse.statusCode()/ 100 != 2) {
          throw getApiException("listAutomationRuns", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<AutomationRunList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        AutomationRunList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<AutomationRunList>() {});
        

        return new ApiResponse<AutomationRunList>(
            localVarResponse.statusCode(),
            localVarResponse.headers().map(),
            responseValue
        );
      } finally {
        if (localVarResponseBody != null) {
          localVarResponseBody.close();
        }
      }
    } catch (IOException e) {
      throw new ApiException(e);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ApiException(e);
    }
  }

  private HttpRequest.Builder listAutomationRunsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String automationId, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/automation_runs";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "limit";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("limit", limit));
    localVarQueryParameterBaseName = "automation_id";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("automation_id", automationId));
    localVarQueryParameterBaseName = "shipment_id";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("shipment_id", shipmentId));
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("status", status));
    localVarQueryParameterBaseName = "starting_after";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("starting_after", startingAfter));

    if (!localVarQueryParams.isEmpty() || localVarQueryStringJoiner.length() != 0) {
      StringJoiner queryJoiner = new StringJoiner("&");
      localVarQueryParams.forEach(p -> queryJoiner.add(p.getName() + '=' + p.getValue()));
      if (localVarQueryStringJoiner.length() != 0) {
        queryJoiner.add(localVarQueryStringJoiner.toString());
      }
      localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath + '?' + queryJoiner.toString()));
    } else {
      localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath));
    }

    if (trackberryVersion != null) {
      localVarRequestBuilder.header("Trackberry-Version", trackberryVersion.toString());
    }
    localVarRequestBuilder.header("Accept", "application/json");

    localVarRequestBuilder.method("GET", HttpRequest.BodyPublishers.noBody());
    if (memberVarReadTimeout != null) {
      localVarRequestBuilder.timeout(memberVarReadTimeout);
    }
    // Add custom headers if provided
    localVarRequestBuilder = HttpRequestBuilderExtensions.withAdditionalHeaders(localVarRequestBuilder, headers);
    if (memberVarInterceptor != null) {
      memberVarInterceptor.accept(localVarRequestBuilder);
    }
    return localVarRequestBuilder;
  }


  public static final class APIListAutomationRunsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String automationId; // Only this automation&#39;s entries (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. Another prefix is a 400; one from another organization matches nothing. (optional)
    @jakarta.annotation.Nullable
    private String shipmentId; // Only the entries about this shipment (&#x60;shp_&#x60; prefix). Another prefix is a 400; one from another organization matches nothing. (optional)
    @jakarta.annotation.Nullable
    private String status; // Only entries with this status. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last entry of the previous page. Must start with &#x60;aur_&#x60;; anything else is a 400. (optional)

    private APIListAutomationRunsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.limit = builder.limit;
      this.automationId = builder.automationId;
      this.shipmentId = builder.shipmentId;
      this.status = builder.status;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public Integer limit() {
      return limit;
    }
    @jakarta.annotation.Nullable
    public String automationId() {
      return automationId;
    }
    @jakarta.annotation.Nullable
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nullable
    public String status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public String startingAfter() {
      return startingAfter;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String trackberryVersion;
      private Integer limit;
      private String automationId;
      private String shipmentId;
      private String status;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder limit(@jakarta.annotation.Nullable Integer limit) {
        this.limit = limit;
        return this;
      }
      public Builder automationId(@jakarta.annotation.Nullable String automationId) {
        this.automationId = automationId;
        return this;
      }
      public Builder shipmentId(@jakarta.annotation.Nullable String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder status(@jakarta.annotation.Nullable String status) {
        this.status = status;
        return this;
      }
      public Builder startingAfter(@jakarta.annotation.Nullable String startingAfter) {
        this.startingAfter = startingAfter;
        return this;
      }
      public APIListAutomationRunsRequest build() {
        return new APIListAutomationRunsRequest(this);
      }
    }
  }

  /**
   * List the organization&#39;s automations
   * Use this to see the rules the organization programmed its shipments with, in the order they run: when something happens to a shipment (&#x60;trigger&#x60;), if its &#x60;conditions&#x60; all hold, then its &#x60;actions&#x60; happen (one to five, at most one of each; setters before one-shots). For &#x60;set_warehouse&#x60; the first matching automation by &#x60;position&#x60; wins, and a warehouse a person picked is never overruled; each value is decided on its own, so a higher automation can set the warehouse while a lower one&#39;s &#x60;add_label&#x60; still happens; &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; happen once per shipment, or once per event on a moment or event trigger; &#x60;preallocate&#x60; acts on each packing line (&#x60;subject&#x60; is &#x60;packing_line&#x60;: it runs by itself on what comes after it was turned on, or only when an administrator confirms \&quot;Run now\&quot; with the trigger &#x60;manual&#x60;) and happens once per line. A &#x60;trigger&#x60; can also be a moment (\&quot;3 days before arrival\&quot;) or an event (\&quot;when a check fails\&quot;), with its settings in &#x60;trigger_parameters&#x60;; only &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; run on those. A shipment&#39;s &#x60;warehouse.automation&#x60; says which automation chose its warehouse, a pre-allocation&#39;s &#x60;automation&#x60; which one made it, and a share link&#39;s &#x60;automation&#x60; which one made that link. Automations are edited in the web app by an admin, never through the API. Archived ones only with &#x60;include_archived&#x60;. An organization has at most 50, so this is one page.
   * @param apiRequest {@link APIListAutomationsRequest}
   * @return AutomationList
   * @throws ApiException if fails to make API call
   */
  public AutomationList listAutomations(APIListAutomationsRequest apiRequest) throws ApiException {
    return listAutomations(apiRequest, null);
  }

  /**
   * List the organization&#39;s automations
   * Use this to see the rules the organization programmed its shipments with, in the order they run: when something happens to a shipment (&#x60;trigger&#x60;), if its &#x60;conditions&#x60; all hold, then its &#x60;actions&#x60; happen (one to five, at most one of each; setters before one-shots). For &#x60;set_warehouse&#x60; the first matching automation by &#x60;position&#x60; wins, and a warehouse a person picked is never overruled; each value is decided on its own, so a higher automation can set the warehouse while a lower one&#39;s &#x60;add_label&#x60; still happens; &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; happen once per shipment, or once per event on a moment or event trigger; &#x60;preallocate&#x60; acts on each packing line (&#x60;subject&#x60; is &#x60;packing_line&#x60;: it runs by itself on what comes after it was turned on, or only when an administrator confirms \&quot;Run now\&quot; with the trigger &#x60;manual&#x60;) and happens once per line. A &#x60;trigger&#x60; can also be a moment (\&quot;3 days before arrival\&quot;) or an event (\&quot;when a check fails\&quot;), with its settings in &#x60;trigger_parameters&#x60;; only &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; run on those. A shipment&#39;s &#x60;warehouse.automation&#x60; says which automation chose its warehouse, a pre-allocation&#39;s &#x60;automation&#x60; which one made it, and a share link&#39;s &#x60;automation&#x60; which one made that link. Automations are edited in the web app by an admin, never through the API. Archived ones only with &#x60;include_archived&#x60;. An organization has at most 50, so this is one page.
   * @param apiRequest {@link APIListAutomationsRequest}
   * @param headers Optional headers to include in the request
   * @return AutomationList
   * @throws ApiException if fails to make API call
   */
  public AutomationList listAutomations(APIListAutomationsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Boolean includeArchived = apiRequest.includeArchived();
    return listAutomations(trackberryVersion, includeArchived, headers);
  }

  /**
   * List the organization&#39;s automations
   * Use this to see the rules the organization programmed its shipments with, in the order they run: when something happens to a shipment (&#x60;trigger&#x60;), if its &#x60;conditions&#x60; all hold, then its &#x60;actions&#x60; happen (one to five, at most one of each; setters before one-shots). For &#x60;set_warehouse&#x60; the first matching automation by &#x60;position&#x60; wins, and a warehouse a person picked is never overruled; each value is decided on its own, so a higher automation can set the warehouse while a lower one&#39;s &#x60;add_label&#x60; still happens; &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; happen once per shipment, or once per event on a moment or event trigger; &#x60;preallocate&#x60; acts on each packing line (&#x60;subject&#x60; is &#x60;packing_line&#x60;: it runs by itself on what comes after it was turned on, or only when an administrator confirms \&quot;Run now\&quot; with the trigger &#x60;manual&#x60;) and happens once per line. A &#x60;trigger&#x60; can also be a moment (\&quot;3 days before arrival\&quot;) or an event (\&quot;when a check fails\&quot;), with its settings in &#x60;trigger_parameters&#x60;; only &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; run on those. A shipment&#39;s &#x60;warehouse.automation&#x60; says which automation chose its warehouse, a pre-allocation&#39;s &#x60;automation&#x60; which one made it, and a share link&#39;s &#x60;automation&#x60; which one made that link. Automations are edited in the web app by an admin, never through the API. Archived ones only with &#x60;include_archived&#x60;. An organization has at most 50, so this is one page.
   * @param apiRequest {@link APIListAutomationsRequest}
   * @return ApiResponse&lt;AutomationList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationList> listAutomationsWithHttpInfo(APIListAutomationsRequest apiRequest) throws ApiException {
    return listAutomationsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the organization&#39;s automations
   * Use this to see the rules the organization programmed its shipments with, in the order they run: when something happens to a shipment (&#x60;trigger&#x60;), if its &#x60;conditions&#x60; all hold, then its &#x60;actions&#x60; happen (one to five, at most one of each; setters before one-shots). For &#x60;set_warehouse&#x60; the first matching automation by &#x60;position&#x60; wins, and a warehouse a person picked is never overruled; each value is decided on its own, so a higher automation can set the warehouse while a lower one&#39;s &#x60;add_label&#x60; still happens; &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; happen once per shipment, or once per event on a moment or event trigger; &#x60;preallocate&#x60; acts on each packing line (&#x60;subject&#x60; is &#x60;packing_line&#x60;: it runs by itself on what comes after it was turned on, or only when an administrator confirms \&quot;Run now\&quot; with the trigger &#x60;manual&#x60;) and happens once per line. A &#x60;trigger&#x60; can also be a moment (\&quot;3 days before arrival\&quot;) or an event (\&quot;when a check fails\&quot;), with its settings in &#x60;trigger_parameters&#x60;; only &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; run on those. A shipment&#39;s &#x60;warehouse.automation&#x60; says which automation chose its warehouse, a pre-allocation&#39;s &#x60;automation&#x60; which one made it, and a share link&#39;s &#x60;automation&#x60; which one made that link. Automations are edited in the web app by an admin, never through the API. Archived ones only with &#x60;include_archived&#x60;. An organization has at most 50, so this is one page.
   * @param apiRequest {@link APIListAutomationsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;AutomationList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationList> listAutomationsWithHttpInfo(APIListAutomationsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    Boolean includeArchived = apiRequest.includeArchived();
    return listAutomationsWithHttpInfo(trackberryVersion, includeArchived, headers);
  }

  /**
   * List the organization&#39;s automations
   * Use this to see the rules the organization programmed its shipments with, in the order they run: when something happens to a shipment (&#x60;trigger&#x60;), if its &#x60;conditions&#x60; all hold, then its &#x60;actions&#x60; happen (one to five, at most one of each; setters before one-shots). For &#x60;set_warehouse&#x60; the first matching automation by &#x60;position&#x60; wins, and a warehouse a person picked is never overruled; each value is decided on its own, so a higher automation can set the warehouse while a lower one&#39;s &#x60;add_label&#x60; still happens; &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; happen once per shipment, or once per event on a moment or event trigger; &#x60;preallocate&#x60; acts on each packing line (&#x60;subject&#x60; is &#x60;packing_line&#x60;: it runs by itself on what comes after it was turned on, or only when an administrator confirms \&quot;Run now\&quot; with the trigger &#x60;manual&#x60;) and happens once per line. A &#x60;trigger&#x60; can also be a moment (\&quot;3 days before arrival\&quot;) or an event (\&quot;when a check fails\&quot;), with its settings in &#x60;trigger_parameters&#x60;; only &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; run on those. A shipment&#39;s &#x60;warehouse.automation&#x60; says which automation chose its warehouse, a pre-allocation&#39;s &#x60;automation&#x60; which one made it, and a share link&#39;s &#x60;automation&#x60; which one made that link. Automations are edited in the web app by an admin, never through the API. Archived ones only with &#x60;include_archived&#x60;. An organization has at most 50, so this is one page.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param includeArchived Also list archived automations. &#x60;true&#x60; or &#x60;false&#x60;; anything else is a 400. (optional, default to false)
   * @return AutomationList
   * @throws ApiException if fails to make API call
   */
  public AutomationList listAutomations(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Boolean includeArchived) throws ApiException {
    return listAutomations(trackberryVersion, includeArchived, null);
  }

  /**
   * List the organization&#39;s automations
   * Use this to see the rules the organization programmed its shipments with, in the order they run: when something happens to a shipment (&#x60;trigger&#x60;), if its &#x60;conditions&#x60; all hold, then its &#x60;actions&#x60; happen (one to five, at most one of each; setters before one-shots). For &#x60;set_warehouse&#x60; the first matching automation by &#x60;position&#x60; wins, and a warehouse a person picked is never overruled; each value is decided on its own, so a higher automation can set the warehouse while a lower one&#39;s &#x60;add_label&#x60; still happens; &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; happen once per shipment, or once per event on a moment or event trigger; &#x60;preallocate&#x60; acts on each packing line (&#x60;subject&#x60; is &#x60;packing_line&#x60;: it runs by itself on what comes after it was turned on, or only when an administrator confirms \&quot;Run now\&quot; with the trigger &#x60;manual&#x60;) and happens once per line. A &#x60;trigger&#x60; can also be a moment (\&quot;3 days before arrival\&quot;) or an event (\&quot;when a check fails\&quot;), with its settings in &#x60;trigger_parameters&#x60;; only &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; run on those. A shipment&#39;s &#x60;warehouse.automation&#x60; says which automation chose its warehouse, a pre-allocation&#39;s &#x60;automation&#x60; which one made it, and a share link&#39;s &#x60;automation&#x60; which one made that link. Automations are edited in the web app by an admin, never through the API. Archived ones only with &#x60;include_archived&#x60;. An organization has at most 50, so this is one page.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param includeArchived Also list archived automations. &#x60;true&#x60; or &#x60;false&#x60;; anything else is a 400. (optional, default to false)
   * @param headers Optional headers to include in the request
   * @return AutomationList
   * @throws ApiException if fails to make API call
   */
  public AutomationList listAutomations(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Boolean includeArchived, Map<String, String> headers) throws ApiException {
    ApiResponse<AutomationList> localVarResponse = listAutomationsWithHttpInfo(trackberryVersion, includeArchived, headers);
    return localVarResponse.getData();
  }

  /**
   * List the organization&#39;s automations
   * Use this to see the rules the organization programmed its shipments with, in the order they run: when something happens to a shipment (&#x60;trigger&#x60;), if its &#x60;conditions&#x60; all hold, then its &#x60;actions&#x60; happen (one to five, at most one of each; setters before one-shots). For &#x60;set_warehouse&#x60; the first matching automation by &#x60;position&#x60; wins, and a warehouse a person picked is never overruled; each value is decided on its own, so a higher automation can set the warehouse while a lower one&#39;s &#x60;add_label&#x60; still happens; &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; happen once per shipment, or once per event on a moment or event trigger; &#x60;preallocate&#x60; acts on each packing line (&#x60;subject&#x60; is &#x60;packing_line&#x60;: it runs by itself on what comes after it was turned on, or only when an administrator confirms \&quot;Run now\&quot; with the trigger &#x60;manual&#x60;) and happens once per line. A &#x60;trigger&#x60; can also be a moment (\&quot;3 days before arrival\&quot;) or an event (\&quot;when a check fails\&quot;), with its settings in &#x60;trigger_parameters&#x60;; only &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; run on those. A shipment&#39;s &#x60;warehouse.automation&#x60; says which automation chose its warehouse, a pre-allocation&#39;s &#x60;automation&#x60; which one made it, and a share link&#39;s &#x60;automation&#x60; which one made that link. Automations are edited in the web app by an admin, never through the API. Archived ones only with &#x60;include_archived&#x60;. An organization has at most 50, so this is one page.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param includeArchived Also list archived automations. &#x60;true&#x60; or &#x60;false&#x60;; anything else is a 400. (optional, default to false)
   * @return ApiResponse&lt;AutomationList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationList> listAutomationsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Boolean includeArchived) throws ApiException {
    return listAutomationsWithHttpInfo(trackberryVersion, includeArchived, null);
  }

  /**
   * List the organization&#39;s automations
   * Use this to see the rules the organization programmed its shipments with, in the order they run: when something happens to a shipment (&#x60;trigger&#x60;), if its &#x60;conditions&#x60; all hold, then its &#x60;actions&#x60; happen (one to five, at most one of each; setters before one-shots). For &#x60;set_warehouse&#x60; the first matching automation by &#x60;position&#x60; wins, and a warehouse a person picked is never overruled; each value is decided on its own, so a higher automation can set the warehouse while a lower one&#39;s &#x60;add_label&#x60; still happens; &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; happen once per shipment, or once per event on a moment or event trigger; &#x60;preallocate&#x60; acts on each packing line (&#x60;subject&#x60; is &#x60;packing_line&#x60;: it runs by itself on what comes after it was turned on, or only when an administrator confirms \&quot;Run now\&quot; with the trigger &#x60;manual&#x60;) and happens once per line. A &#x60;trigger&#x60; can also be a moment (\&quot;3 days before arrival\&quot;) or an event (\&quot;when a check fails\&quot;), with its settings in &#x60;trigger_parameters&#x60;; only &#x60;add_label&#x60;, &#x60;notify&#x60; and &#x60;create_share_link&#x60; run on those. A shipment&#39;s &#x60;warehouse.automation&#x60; says which automation chose its warehouse, a pre-allocation&#39;s &#x60;automation&#x60; which one made it, and a share link&#39;s &#x60;automation&#x60; which one made that link. Automations are edited in the web app by an admin, never through the API. Archived ones only with &#x60;include_archived&#x60;. An organization has at most 50, so this is one page.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param includeArchived Also list archived automations. &#x60;true&#x60; or &#x60;false&#x60;; anything else is a 400. (optional, default to false)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;AutomationList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationList> listAutomationsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Boolean includeArchived, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listAutomationsRequestBuilder(trackberryVersion, includeArchived, headers);
    try {
      HttpResponse<InputStream> localVarResponse = memberVarHttpClient.send(
          localVarRequestBuilder.build(),
          HttpResponse.BodyHandlers.ofInputStream());
      if (memberVarResponseInterceptor != null) {
        memberVarResponseInterceptor.accept(localVarResponse);
      }
      InputStream localVarResponseBody = null;
      try {
        if (localVarResponse.statusCode()/ 100 != 2) {
          throw getApiException("listAutomations", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<AutomationList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        AutomationList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<AutomationList>() {});
        

        return new ApiResponse<AutomationList>(
            localVarResponse.statusCode(),
            localVarResponse.headers().map(),
            responseValue
        );
      } finally {
        if (localVarResponseBody != null) {
          localVarResponseBody.close();
        }
      }
    } catch (IOException e) {
      throw new ApiException(e);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ApiException(e);
    }
  }

  private HttpRequest.Builder listAutomationsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Boolean includeArchived, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/automations";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "include_archived";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("include_archived", includeArchived));

    if (!localVarQueryParams.isEmpty() || localVarQueryStringJoiner.length() != 0) {
      StringJoiner queryJoiner = new StringJoiner("&");
      localVarQueryParams.forEach(p -> queryJoiner.add(p.getName() + '=' + p.getValue()));
      if (localVarQueryStringJoiner.length() != 0) {
        queryJoiner.add(localVarQueryStringJoiner.toString());
      }
      localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath + '?' + queryJoiner.toString()));
    } else {
      localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath));
    }

    if (trackberryVersion != null) {
      localVarRequestBuilder.header("Trackberry-Version", trackberryVersion.toString());
    }
    localVarRequestBuilder.header("Accept", "application/json");

    localVarRequestBuilder.method("GET", HttpRequest.BodyPublishers.noBody());
    if (memberVarReadTimeout != null) {
      localVarRequestBuilder.timeout(memberVarReadTimeout);
    }
    // Add custom headers if provided
    localVarRequestBuilder = HttpRequestBuilderExtensions.withAdditionalHeaders(localVarRequestBuilder, headers);
    if (memberVarInterceptor != null) {
      memberVarInterceptor.accept(localVarRequestBuilder);
    }
    return localVarRequestBuilder;
  }


  public static final class APIListAutomationsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Boolean includeArchived; // Also list archived automations. &#x60;true&#x60; or &#x60;false&#x60;; anything else is a 400. (optional, default to false)

    private APIListAutomationsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.includeArchived = builder.includeArchived;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public Boolean includeArchived() {
      return includeArchived;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String trackberryVersion;
      private Boolean includeArchived;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder includeArchived(@jakarta.annotation.Nullable Boolean includeArchived) {
        this.includeArchived = includeArchived;
        return this;
      }
      public APIListAutomationsRequest build() {
        return new APIListAutomationsRequest(this);
      }
    }
  }

  /**
   * Count what running an automation on the existing shipments would do
   * Use this before &#x60;run_automation_on_existing&#x60;, to tell the user how many shipments the run would reach. It counts and changes nothing. For a shipment rule &#x60;count&#x60; is the shipments it would change (&#x60;capped&#x60; is true when there are more than 500); for a pallet-line rule (&#x60;subject&#x60; &#x60;packing_line&#x60;) it is the lines it would give boxes on, with the &#x60;boxes&#x60; and the &#x60;shipments&#x60; they are on, and the &#x60;cutoff&#x60; to send back to run it. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A paused or archived automation, or one that acts only on shipments that come after it (a moment or an event trigger, or only &#x60;notify&#x60;), is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60; or &#x60;not_allowed&#x60;. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIPreviewAutomationRunRequest}
   * @return AutomationBackfill
   * @throws ApiException if fails to make API call
   */
  public AutomationBackfill previewAutomationRun(APIPreviewAutomationRunRequest apiRequest) throws ApiException {
    return previewAutomationRun(apiRequest, null);
  }

  /**
   * Count what running an automation on the existing shipments would do
   * Use this before &#x60;run_automation_on_existing&#x60;, to tell the user how many shipments the run would reach. It counts and changes nothing. For a shipment rule &#x60;count&#x60; is the shipments it would change (&#x60;capped&#x60; is true when there are more than 500); for a pallet-line rule (&#x60;subject&#x60; &#x60;packing_line&#x60;) it is the lines it would give boxes on, with the &#x60;boxes&#x60; and the &#x60;shipments&#x60; they are on, and the &#x60;cutoff&#x60; to send back to run it. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A paused or archived automation, or one that acts only on shipments that come after it (a moment or an event trigger, or only &#x60;notify&#x60;), is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60; or &#x60;not_allowed&#x60;. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIPreviewAutomationRunRequest}
   * @param headers Optional headers to include in the request
   * @return AutomationBackfill
   * @throws ApiException if fails to make API call
   */
  public AutomationBackfill previewAutomationRun(APIPreviewAutomationRunRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String automationId = apiRequest.automationId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return previewAutomationRun(automationId, trackberryVersion, headers);
  }

  /**
   * Count what running an automation on the existing shipments would do
   * Use this before &#x60;run_automation_on_existing&#x60;, to tell the user how many shipments the run would reach. It counts and changes nothing. For a shipment rule &#x60;count&#x60; is the shipments it would change (&#x60;capped&#x60; is true when there are more than 500); for a pallet-line rule (&#x60;subject&#x60; &#x60;packing_line&#x60;) it is the lines it would give boxes on, with the &#x60;boxes&#x60; and the &#x60;shipments&#x60; they are on, and the &#x60;cutoff&#x60; to send back to run it. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A paused or archived automation, or one that acts only on shipments that come after it (a moment or an event trigger, or only &#x60;notify&#x60;), is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60; or &#x60;not_allowed&#x60;. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIPreviewAutomationRunRequest}
   * @return ApiResponse&lt;AutomationBackfill&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationBackfill> previewAutomationRunWithHttpInfo(APIPreviewAutomationRunRequest apiRequest) throws ApiException {
    return previewAutomationRunWithHttpInfo(apiRequest, null);
  }

  /**
   * Count what running an automation on the existing shipments would do
   * Use this before &#x60;run_automation_on_existing&#x60;, to tell the user how many shipments the run would reach. It counts and changes nothing. For a shipment rule &#x60;count&#x60; is the shipments it would change (&#x60;capped&#x60; is true when there are more than 500); for a pallet-line rule (&#x60;subject&#x60; &#x60;packing_line&#x60;) it is the lines it would give boxes on, with the &#x60;boxes&#x60; and the &#x60;shipments&#x60; they are on, and the &#x60;cutoff&#x60; to send back to run it. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A paused or archived automation, or one that acts only on shipments that come after it (a moment or an event trigger, or only &#x60;notify&#x60;), is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60; or &#x60;not_allowed&#x60;. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIPreviewAutomationRunRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;AutomationBackfill&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationBackfill> previewAutomationRunWithHttpInfo(APIPreviewAutomationRunRequest apiRequest, Map<String, String> headers) throws ApiException {
    String automationId = apiRequest.automationId();
    String trackberryVersion = apiRequest.trackberryVersion();
    return previewAutomationRunWithHttpInfo(automationId, trackberryVersion, headers);
  }

  /**
   * Count what running an automation on the existing shipments would do
   * Use this before &#x60;run_automation_on_existing&#x60;, to tell the user how many shipments the run would reach. It counts and changes nothing. For a shipment rule &#x60;count&#x60; is the shipments it would change (&#x60;capped&#x60; is true when there are more than 500); for a pallet-line rule (&#x60;subject&#x60; &#x60;packing_line&#x60;) it is the lines it would give boxes on, with the &#x60;boxes&#x60; and the &#x60;shipments&#x60; they are on, and the &#x60;cutoff&#x60; to send back to run it. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A paused or archived automation, or one that acts only on shipments that come after it (a moment or an event trigger, or only &#x60;notify&#x60;), is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60; or &#x60;not_allowed&#x60;. Needs the &#x60;read&#x60; scope.
   * @param automationId The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return AutomationBackfill
   * @throws ApiException if fails to make API call
   */
  public AutomationBackfill previewAutomationRun(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return previewAutomationRun(automationId, trackberryVersion, null);
  }

  /**
   * Count what running an automation on the existing shipments would do
   * Use this before &#x60;run_automation_on_existing&#x60;, to tell the user how many shipments the run would reach. It counts and changes nothing. For a shipment rule &#x60;count&#x60; is the shipments it would change (&#x60;capped&#x60; is true when there are more than 500); for a pallet-line rule (&#x60;subject&#x60; &#x60;packing_line&#x60;) it is the lines it would give boxes on, with the &#x60;boxes&#x60; and the &#x60;shipments&#x60; they are on, and the &#x60;cutoff&#x60; to send back to run it. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A paused or archived automation, or one that acts only on shipments that come after it (a moment or an event trigger, or only &#x60;notify&#x60;), is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60; or &#x60;not_allowed&#x60;. Needs the &#x60;read&#x60; scope.
   * @param automationId The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return AutomationBackfill
   * @throws ApiException if fails to make API call
   */
  public AutomationBackfill previewAutomationRun(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<AutomationBackfill> localVarResponse = previewAutomationRunWithHttpInfo(automationId, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Count what running an automation on the existing shipments would do
   * Use this before &#x60;run_automation_on_existing&#x60;, to tell the user how many shipments the run would reach. It counts and changes nothing. For a shipment rule &#x60;count&#x60; is the shipments it would change (&#x60;capped&#x60; is true when there are more than 500); for a pallet-line rule (&#x60;subject&#x60; &#x60;packing_line&#x60;) it is the lines it would give boxes on, with the &#x60;boxes&#x60; and the &#x60;shipments&#x60; they are on, and the &#x60;cutoff&#x60; to send back to run it. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A paused or archived automation, or one that acts only on shipments that come after it (a moment or an event trigger, or only &#x60;notify&#x60;), is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60; or &#x60;not_allowed&#x60;. Needs the &#x60;read&#x60; scope.
   * @param automationId The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;AutomationBackfill&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationBackfill> previewAutomationRunWithHttpInfo(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return previewAutomationRunWithHttpInfo(automationId, trackberryVersion, null);
  }

  /**
   * Count what running an automation on the existing shipments would do
   * Use this before &#x60;run_automation_on_existing&#x60;, to tell the user how many shipments the run would reach. It counts and changes nothing. For a shipment rule &#x60;count&#x60; is the shipments it would change (&#x60;capped&#x60; is true when there are more than 500); for a pallet-line rule (&#x60;subject&#x60; &#x60;packing_line&#x60;) it is the lines it would give boxes on, with the &#x60;boxes&#x60; and the &#x60;shipments&#x60; they are on, and the &#x60;cutoff&#x60; to send back to run it. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A paused or archived automation, or one that acts only on shipments that come after it (a moment or an event trigger, or only &#x60;notify&#x60;), is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60; or &#x60;not_allowed&#x60;. Needs the &#x60;read&#x60; scope.
   * @param automationId The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;AutomationBackfill&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationBackfill> previewAutomationRunWithHttpInfo(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = previewAutomationRunRequestBuilder(automationId, trackberryVersion, headers);
    try {
      HttpResponse<InputStream> localVarResponse = memberVarHttpClient.send(
          localVarRequestBuilder.build(),
          HttpResponse.BodyHandlers.ofInputStream());
      if (memberVarResponseInterceptor != null) {
        memberVarResponseInterceptor.accept(localVarResponse);
      }
      InputStream localVarResponseBody = null;
      try {
        if (localVarResponse.statusCode()/ 100 != 2) {
          throw getApiException("previewAutomationRun", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<AutomationBackfill>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        AutomationBackfill responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<AutomationBackfill>() {});
        

        return new ApiResponse<AutomationBackfill>(
            localVarResponse.statusCode(),
            localVarResponse.headers().map(),
            responseValue
        );
      } finally {
        if (localVarResponseBody != null) {
          localVarResponseBody.close();
        }
      }
    } catch (IOException e) {
      throw new ApiException(e);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ApiException(e);
    }
  }

  private HttpRequest.Builder previewAutomationRunRequestBuilder(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'automationId' is set
    if (automationId == null) {
      throw new ApiException(400, "Missing the required parameter 'automationId' when calling previewAutomationRun");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/automations/{automation_id}/backfill"
        .replace("{automation_id}", ApiClient.urlEncode(automationId.toString()));

    localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath));

    if (trackberryVersion != null) {
      localVarRequestBuilder.header("Trackberry-Version", trackberryVersion.toString());
    }
    localVarRequestBuilder.header("Accept", "application/json");

    localVarRequestBuilder.method("GET", HttpRequest.BodyPublishers.noBody());
    if (memberVarReadTimeout != null) {
      localVarRequestBuilder.timeout(memberVarReadTimeout);
    }
    // Add custom headers if provided
    localVarRequestBuilder = HttpRequestBuilderExtensions.withAdditionalHeaders(localVarRequestBuilder, headers);
    if (memberVarInterceptor != null) {
      memberVarInterceptor.accept(localVarRequestBuilder);
    }
    return localVarRequestBuilder;
  }


  public static final class APIPreviewAutomationRunRequest {
    @jakarta.annotation.Nonnull
    private String automationId; // The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIPreviewAutomationRunRequest(Builder builder) {
      this.automationId = builder.automationId;
      this.trackberryVersion = builder.trackberryVersion;
    }
    @jakarta.annotation.Nonnull
    public String automationId() {
      return automationId;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String automationId;
      private String trackberryVersion;

      public Builder automationId(@jakarta.annotation.Nonnull String automationId) {
        this.automationId = automationId;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public APIPreviewAutomationRunRequest build() {
        return new APIPreviewAutomationRunRequest(this);
      }
    }
  }

  /**
   * Run an automation on the existing shipments
   * Use this when an admin wants an automation to reach the shipments that already exist, the same as \&quot;Run on existing shipments\&quot; (or \&quot;Run now\&quot; for a pallet-line rule) on the automation&#39;s page. It acts on every shipment it matches, not on one: depending on the automation it adds a label, creates a customer tracking link (public) or pre-allocates boxes on each, and none of that is undone in one step. It sends no email to anyone outside the organization, and a &#x60;notify&#x60; action is left out. Confirm with the user first: name the automation, say it acts on all matching shipments, give the count from &#x60;preview_automation_run&#x60; and act only when they say so. The run is queued and goes on in the background, filling &#x60;list_automation_runs&#x60; as it goes; a shipment or line the automation has already handled is not handled twice, so a repeat does nothing more. For a pallet-line rule send the &#x60;cutoff&#x60; the preview answered with. Admins and owners only (403 &#x60;admin_required&#x60;). A paused or archived automation, one that acts only on shipments that come after it, or a pallet-line rule already running is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60;, &#x60;not_allowed&#x60; or &#x60;already_running&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;automation.run_on_existing&#x60;, made through the API.
   * @param apiRequest {@link APIRunAutomationOnExistingRequest}
   * @return AutomationBackfill
   * @throws ApiException if fails to make API call
   */
  public AutomationBackfill runAutomationOnExisting(APIRunAutomationOnExistingRequest apiRequest) throws ApiException {
    return runAutomationOnExisting(apiRequest, null);
  }

  /**
   * Run an automation on the existing shipments
   * Use this when an admin wants an automation to reach the shipments that already exist, the same as \&quot;Run on existing shipments\&quot; (or \&quot;Run now\&quot; for a pallet-line rule) on the automation&#39;s page. It acts on every shipment it matches, not on one: depending on the automation it adds a label, creates a customer tracking link (public) or pre-allocates boxes on each, and none of that is undone in one step. It sends no email to anyone outside the organization, and a &#x60;notify&#x60; action is left out. Confirm with the user first: name the automation, say it acts on all matching shipments, give the count from &#x60;preview_automation_run&#x60; and act only when they say so. The run is queued and goes on in the background, filling &#x60;list_automation_runs&#x60; as it goes; a shipment or line the automation has already handled is not handled twice, so a repeat does nothing more. For a pallet-line rule send the &#x60;cutoff&#x60; the preview answered with. Admins and owners only (403 &#x60;admin_required&#x60;). A paused or archived automation, one that acts only on shipments that come after it, or a pallet-line rule already running is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60;, &#x60;not_allowed&#x60; or &#x60;already_running&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;automation.run_on_existing&#x60;, made through the API.
   * @param apiRequest {@link APIRunAutomationOnExistingRequest}
   * @param headers Optional headers to include in the request
   * @return AutomationBackfill
   * @throws ApiException if fails to make API call
   */
  public AutomationBackfill runAutomationOnExisting(APIRunAutomationOnExistingRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String automationId = apiRequest.automationId();
    @jakarta.annotation.Nonnull
    RunAutomationOnExistingRequest runAutomationOnExistingRequest = apiRequest.runAutomationOnExistingRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return runAutomationOnExisting(automationId, runAutomationOnExistingRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Run an automation on the existing shipments
   * Use this when an admin wants an automation to reach the shipments that already exist, the same as \&quot;Run on existing shipments\&quot; (or \&quot;Run now\&quot; for a pallet-line rule) on the automation&#39;s page. It acts on every shipment it matches, not on one: depending on the automation it adds a label, creates a customer tracking link (public) or pre-allocates boxes on each, and none of that is undone in one step. It sends no email to anyone outside the organization, and a &#x60;notify&#x60; action is left out. Confirm with the user first: name the automation, say it acts on all matching shipments, give the count from &#x60;preview_automation_run&#x60; and act only when they say so. The run is queued and goes on in the background, filling &#x60;list_automation_runs&#x60; as it goes; a shipment or line the automation has already handled is not handled twice, so a repeat does nothing more. For a pallet-line rule send the &#x60;cutoff&#x60; the preview answered with. Admins and owners only (403 &#x60;admin_required&#x60;). A paused or archived automation, one that acts only on shipments that come after it, or a pallet-line rule already running is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60;, &#x60;not_allowed&#x60; or &#x60;already_running&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;automation.run_on_existing&#x60;, made through the API.
   * @param apiRequest {@link APIRunAutomationOnExistingRequest}
   * @return ApiResponse&lt;AutomationBackfill&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationBackfill> runAutomationOnExistingWithHttpInfo(APIRunAutomationOnExistingRequest apiRequest) throws ApiException {
    return runAutomationOnExistingWithHttpInfo(apiRequest, null);
  }

  /**
   * Run an automation on the existing shipments
   * Use this when an admin wants an automation to reach the shipments that already exist, the same as \&quot;Run on existing shipments\&quot; (or \&quot;Run now\&quot; for a pallet-line rule) on the automation&#39;s page. It acts on every shipment it matches, not on one: depending on the automation it adds a label, creates a customer tracking link (public) or pre-allocates boxes on each, and none of that is undone in one step. It sends no email to anyone outside the organization, and a &#x60;notify&#x60; action is left out. Confirm with the user first: name the automation, say it acts on all matching shipments, give the count from &#x60;preview_automation_run&#x60; and act only when they say so. The run is queued and goes on in the background, filling &#x60;list_automation_runs&#x60; as it goes; a shipment or line the automation has already handled is not handled twice, so a repeat does nothing more. For a pallet-line rule send the &#x60;cutoff&#x60; the preview answered with. Admins and owners only (403 &#x60;admin_required&#x60;). A paused or archived automation, one that acts only on shipments that come after it, or a pallet-line rule already running is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60;, &#x60;not_allowed&#x60; or &#x60;already_running&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;automation.run_on_existing&#x60;, made through the API.
   * @param apiRequest {@link APIRunAutomationOnExistingRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;AutomationBackfill&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationBackfill> runAutomationOnExistingWithHttpInfo(APIRunAutomationOnExistingRequest apiRequest, Map<String, String> headers) throws ApiException {
    String automationId = apiRequest.automationId();
    RunAutomationOnExistingRequest runAutomationOnExistingRequest = apiRequest.runAutomationOnExistingRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return runAutomationOnExistingWithHttpInfo(automationId, runAutomationOnExistingRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Run an automation on the existing shipments
   * Use this when an admin wants an automation to reach the shipments that already exist, the same as \&quot;Run on existing shipments\&quot; (or \&quot;Run now\&quot; for a pallet-line rule) on the automation&#39;s page. It acts on every shipment it matches, not on one: depending on the automation it adds a label, creates a customer tracking link (public) or pre-allocates boxes on each, and none of that is undone in one step. It sends no email to anyone outside the organization, and a &#x60;notify&#x60; action is left out. Confirm with the user first: name the automation, say it acts on all matching shipments, give the count from &#x60;preview_automation_run&#x60; and act only when they say so. The run is queued and goes on in the background, filling &#x60;list_automation_runs&#x60; as it goes; a shipment or line the automation has already handled is not handled twice, so a repeat does nothing more. For a pallet-line rule send the &#x60;cutoff&#x60; the preview answered with. Admins and owners only (403 &#x60;admin_required&#x60;). A paused or archived automation, one that acts only on shipments that come after it, or a pallet-line rule already running is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60;, &#x60;not_allowed&#x60; or &#x60;already_running&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;automation.run_on_existing&#x60;, made through the API.
   * @param automationId The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param runAutomationOnExistingRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return AutomationBackfill
   * @throws ApiException if fails to make API call
   */
  public AutomationBackfill runAutomationOnExisting(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nonnull RunAutomationOnExistingRequest runAutomationOnExistingRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return runAutomationOnExisting(automationId, runAutomationOnExistingRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Run an automation on the existing shipments
   * Use this when an admin wants an automation to reach the shipments that already exist, the same as \&quot;Run on existing shipments\&quot; (or \&quot;Run now\&quot; for a pallet-line rule) on the automation&#39;s page. It acts on every shipment it matches, not on one: depending on the automation it adds a label, creates a customer tracking link (public) or pre-allocates boxes on each, and none of that is undone in one step. It sends no email to anyone outside the organization, and a &#x60;notify&#x60; action is left out. Confirm with the user first: name the automation, say it acts on all matching shipments, give the count from &#x60;preview_automation_run&#x60; and act only when they say so. The run is queued and goes on in the background, filling &#x60;list_automation_runs&#x60; as it goes; a shipment or line the automation has already handled is not handled twice, so a repeat does nothing more. For a pallet-line rule send the &#x60;cutoff&#x60; the preview answered with. Admins and owners only (403 &#x60;admin_required&#x60;). A paused or archived automation, one that acts only on shipments that come after it, or a pallet-line rule already running is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60;, &#x60;not_allowed&#x60; or &#x60;already_running&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;automation.run_on_existing&#x60;, made through the API.
   * @param automationId The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param runAutomationOnExistingRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return AutomationBackfill
   * @throws ApiException if fails to make API call
   */
  public AutomationBackfill runAutomationOnExisting(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nonnull RunAutomationOnExistingRequest runAutomationOnExistingRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<AutomationBackfill> localVarResponse = runAutomationOnExistingWithHttpInfo(automationId, runAutomationOnExistingRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Run an automation on the existing shipments
   * Use this when an admin wants an automation to reach the shipments that already exist, the same as \&quot;Run on existing shipments\&quot; (or \&quot;Run now\&quot; for a pallet-line rule) on the automation&#39;s page. It acts on every shipment it matches, not on one: depending on the automation it adds a label, creates a customer tracking link (public) or pre-allocates boxes on each, and none of that is undone in one step. It sends no email to anyone outside the organization, and a &#x60;notify&#x60; action is left out. Confirm with the user first: name the automation, say it acts on all matching shipments, give the count from &#x60;preview_automation_run&#x60; and act only when they say so. The run is queued and goes on in the background, filling &#x60;list_automation_runs&#x60; as it goes; a shipment or line the automation has already handled is not handled twice, so a repeat does nothing more. For a pallet-line rule send the &#x60;cutoff&#x60; the preview answered with. Admins and owners only (403 &#x60;admin_required&#x60;). A paused or archived automation, one that acts only on shipments that come after it, or a pallet-line rule already running is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60;, &#x60;not_allowed&#x60; or &#x60;already_running&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;automation.run_on_existing&#x60;, made through the API.
   * @param automationId The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param runAutomationOnExistingRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;AutomationBackfill&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationBackfill> runAutomationOnExistingWithHttpInfo(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nonnull RunAutomationOnExistingRequest runAutomationOnExistingRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return runAutomationOnExistingWithHttpInfo(automationId, runAutomationOnExistingRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Run an automation on the existing shipments
   * Use this when an admin wants an automation to reach the shipments that already exist, the same as \&quot;Run on existing shipments\&quot; (or \&quot;Run now\&quot; for a pallet-line rule) on the automation&#39;s page. It acts on every shipment it matches, not on one: depending on the automation it adds a label, creates a customer tracking link (public) or pre-allocates boxes on each, and none of that is undone in one step. It sends no email to anyone outside the organization, and a &#x60;notify&#x60; action is left out. Confirm with the user first: name the automation, say it acts on all matching shipments, give the count from &#x60;preview_automation_run&#x60; and act only when they say so. The run is queued and goes on in the background, filling &#x60;list_automation_runs&#x60; as it goes; a shipment or line the automation has already handled is not handled twice, so a repeat does nothing more. For a pallet-line rule send the &#x60;cutoff&#x60; the preview answered with. Admins and owners only (403 &#x60;admin_required&#x60;). A paused or archived automation, one that acts only on shipments that come after it, or a pallet-line rule already running is a 400 with the &#x60;code&#x60; &#x60;not_running&#x60;, &#x60;not_allowed&#x60; or &#x60;already_running&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;automation.run_on_existing&#x60;, made through the API.
   * @param automationId The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param runAutomationOnExistingRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;AutomationBackfill&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<AutomationBackfill> runAutomationOnExistingWithHttpInfo(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nonnull RunAutomationOnExistingRequest runAutomationOnExistingRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = runAutomationOnExistingRequestBuilder(automationId, runAutomationOnExistingRequest, trackberryVersion, idempotencyKey, headers);
    try {
      HttpResponse<InputStream> localVarResponse = memberVarHttpClient.send(
          localVarRequestBuilder.build(),
          HttpResponse.BodyHandlers.ofInputStream());
      if (memberVarResponseInterceptor != null) {
        memberVarResponseInterceptor.accept(localVarResponse);
      }
      InputStream localVarResponseBody = null;
      try {
        if (localVarResponse.statusCode()/ 100 != 2) {
          throw getApiException("runAutomationOnExisting", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<AutomationBackfill>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        AutomationBackfill responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<AutomationBackfill>() {});
        

        return new ApiResponse<AutomationBackfill>(
            localVarResponse.statusCode(),
            localVarResponse.headers().map(),
            responseValue
        );
      } finally {
        if (localVarResponseBody != null) {
          localVarResponseBody.close();
        }
      }
    } catch (IOException e) {
      throw new ApiException(e);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ApiException(e);
    }
  }

  private HttpRequest.Builder runAutomationOnExistingRequestBuilder(@jakarta.annotation.Nonnull String automationId, @jakarta.annotation.Nonnull RunAutomationOnExistingRequest runAutomationOnExistingRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'automationId' is set
    if (automationId == null) {
      throw new ApiException(400, "Missing the required parameter 'automationId' when calling runAutomationOnExisting");
    }
    // verify the required parameter 'runAutomationOnExistingRequest' is set
    if (runAutomationOnExistingRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'runAutomationOnExistingRequest' when calling runAutomationOnExisting");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/automations/{automation_id}/backfill"
        .replace("{automation_id}", ApiClient.urlEncode(automationId.toString()));

    localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath));

    if (trackberryVersion != null) {
      localVarRequestBuilder.header("Trackberry-Version", trackberryVersion.toString());
    }
    if (idempotencyKey != null) {
      localVarRequestBuilder.header("Idempotency-Key", idempotencyKey.toString());
    }
    localVarRequestBuilder.header("Content-Type", "application/json");
    localVarRequestBuilder.header("Accept", "application/json");

    try {
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(runAutomationOnExistingRequest);
      localVarRequestBuilder.method("POST", HttpRequest.BodyPublishers.ofByteArray(localVarPostBody));
    } catch (IOException e) {
      throw new ApiException(e);
    }
    if (memberVarReadTimeout != null) {
      localVarRequestBuilder.timeout(memberVarReadTimeout);
    }
    // Add custom headers if provided
    localVarRequestBuilder = HttpRequestBuilderExtensions.withAdditionalHeaders(localVarRequestBuilder, headers);
    if (memberVarInterceptor != null) {
      memberVarInterceptor.accept(localVarRequestBuilder);
    }
    return localVarRequestBuilder;
  }


  public static final class APIRunAutomationOnExistingRequest {
    @jakarta.annotation.Nonnull
    private String automationId; // The automation id (&#x60;aut_&#x60; prefix), as &#x60;list_automations&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private RunAutomationOnExistingRequest runAutomationOnExistingRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRunAutomationOnExistingRequest(Builder builder) {
      this.automationId = builder.automationId;
      this.runAutomationOnExistingRequest = builder.runAutomationOnExistingRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String automationId() {
      return automationId;
    }
    @jakarta.annotation.Nonnull
    public RunAutomationOnExistingRequest runAutomationOnExistingRequest() {
      return runAutomationOnExistingRequest;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String idempotencyKey() {
      return idempotencyKey;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String automationId;
      private RunAutomationOnExistingRequest runAutomationOnExistingRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder automationId(@jakarta.annotation.Nonnull String automationId) {
        this.automationId = automationId;
        return this;
      }
      public Builder runAutomationOnExistingRequest(@jakarta.annotation.Nonnull RunAutomationOnExistingRequest runAutomationOnExistingRequest) {
        this.runAutomationOnExistingRequest = runAutomationOnExistingRequest;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder idempotencyKey(@jakarta.annotation.Nullable String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
        return this;
      }
      public APIRunAutomationOnExistingRequest build() {
        return new APIRunAutomationOnExistingRequest(this);
      }
    }
  }

}
