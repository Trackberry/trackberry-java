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

import com.trackberry.client.model.CreateWarehouseClosureRequest;
import com.trackberry.client.model.Error;
import java.time.LocalDate;
import com.trackberry.client.model.WarehouseClosure;
import com.trackberry.client.model.WarehouseClosureList;
import com.trackberry.client.model.WarehouseDeliveryDays;
import com.trackberry.client.model.WarehouseList;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.http.HttpEntity;
import org.apache.http.NameValuePair;
import org.apache.http.entity.mime.MultipartEntityBuilder;
import org.apache.http.message.BasicNameValuePair;
import org.apache.http.client.entity.UrlEncodedFormEntity;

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
public class WarehouseApi {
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

  public WarehouseApi() {
    this(Configuration.getDefaultApiClient());
  }

  public WarehouseApi(ApiClient apiClient) {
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
   * Close the warehouse for some days, or open it against its calendar
   * Use this when the warehouse is shut for stock-taking or another reason, or works through a day its calendar says is shut (a public holiday). It adds a run of days to the warehouse&#39;s calendar and moves the &#x60;collect_by&#x60; dates and delivery days for everyone in the organization straight away. &#x60;starts_on&#x60; is required; leave &#x60;ends_on&#x60; out for a single day. &#x60;open: true&#x60; marks the days as open instead of shut. Opening a weekend day does not make truckers collect: weekend days (and, in Germany, public holidays) stay unusable for collection and delivery dates, but the opening is still saved. The same checks as the settings page apply: &#x60;ends_on&#x60; not before &#x60;starts_on&#x60;, a run of at most 366 days, a &#x60;note&#x60; of at most 255 characters (a 400 naming the field otherwise), and an archived warehouse cannot be changed (code &#x60;warehouse_archived&#x60;). Not idempotent: sending it twice adds two closures; list them first with &#x60;list_warehouse_closures&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_created&#x60;, made through the API.
   * @param apiRequest {@link APICreateWarehouseClosureRequest}
   * @return WarehouseClosure
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosure createWarehouseClosure(APICreateWarehouseClosureRequest apiRequest) throws ApiException {
    return createWarehouseClosure(apiRequest, null);
  }

  /**
   * Close the warehouse for some days, or open it against its calendar
   * Use this when the warehouse is shut for stock-taking or another reason, or works through a day its calendar says is shut (a public holiday). It adds a run of days to the warehouse&#39;s calendar and moves the &#x60;collect_by&#x60; dates and delivery days for everyone in the organization straight away. &#x60;starts_on&#x60; is required; leave &#x60;ends_on&#x60; out for a single day. &#x60;open: true&#x60; marks the days as open instead of shut. Opening a weekend day does not make truckers collect: weekend days (and, in Germany, public holidays) stay unusable for collection and delivery dates, but the opening is still saved. The same checks as the settings page apply: &#x60;ends_on&#x60; not before &#x60;starts_on&#x60;, a run of at most 366 days, a &#x60;note&#x60; of at most 255 characters (a 400 naming the field otherwise), and an archived warehouse cannot be changed (code &#x60;warehouse_archived&#x60;). Not idempotent: sending it twice adds two closures; list them first with &#x60;list_warehouse_closures&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_created&#x60;, made through the API.
   * @param apiRequest {@link APICreateWarehouseClosureRequest}
   * @param headers Optional headers to include in the request
   * @return WarehouseClosure
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosure createWarehouseClosure(APICreateWarehouseClosureRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    CreateWarehouseClosureRequest createWarehouseClosureRequest = apiRequest.createWarehouseClosureRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return createWarehouseClosure(id, createWarehouseClosureRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Close the warehouse for some days, or open it against its calendar
   * Use this when the warehouse is shut for stock-taking or another reason, or works through a day its calendar says is shut (a public holiday). It adds a run of days to the warehouse&#39;s calendar and moves the &#x60;collect_by&#x60; dates and delivery days for everyone in the organization straight away. &#x60;starts_on&#x60; is required; leave &#x60;ends_on&#x60; out for a single day. &#x60;open: true&#x60; marks the days as open instead of shut. Opening a weekend day does not make truckers collect: weekend days (and, in Germany, public holidays) stay unusable for collection and delivery dates, but the opening is still saved. The same checks as the settings page apply: &#x60;ends_on&#x60; not before &#x60;starts_on&#x60;, a run of at most 366 days, a &#x60;note&#x60; of at most 255 characters (a 400 naming the field otherwise), and an archived warehouse cannot be changed (code &#x60;warehouse_archived&#x60;). Not idempotent: sending it twice adds two closures; list them first with &#x60;list_warehouse_closures&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_created&#x60;, made through the API.
   * @param apiRequest {@link APICreateWarehouseClosureRequest}
   * @return ApiResponse&lt;WarehouseClosure&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosure> createWarehouseClosureWithHttpInfo(APICreateWarehouseClosureRequest apiRequest) throws ApiException {
    return createWarehouseClosureWithHttpInfo(apiRequest, null);
  }

  /**
   * Close the warehouse for some days, or open it against its calendar
   * Use this when the warehouse is shut for stock-taking or another reason, or works through a day its calendar says is shut (a public holiday). It adds a run of days to the warehouse&#39;s calendar and moves the &#x60;collect_by&#x60; dates and delivery days for everyone in the organization straight away. &#x60;starts_on&#x60; is required; leave &#x60;ends_on&#x60; out for a single day. &#x60;open: true&#x60; marks the days as open instead of shut. Opening a weekend day does not make truckers collect: weekend days (and, in Germany, public holidays) stay unusable for collection and delivery dates, but the opening is still saved. The same checks as the settings page apply: &#x60;ends_on&#x60; not before &#x60;starts_on&#x60;, a run of at most 366 days, a &#x60;note&#x60; of at most 255 characters (a 400 naming the field otherwise), and an archived warehouse cannot be changed (code &#x60;warehouse_archived&#x60;). Not idempotent: sending it twice adds two closures; list them first with &#x60;list_warehouse_closures&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_created&#x60;, made through the API.
   * @param apiRequest {@link APICreateWarehouseClosureRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseClosure&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosure> createWarehouseClosureWithHttpInfo(APICreateWarehouseClosureRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    CreateWarehouseClosureRequest createWarehouseClosureRequest = apiRequest.createWarehouseClosureRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return createWarehouseClosureWithHttpInfo(id, createWarehouseClosureRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Close the warehouse for some days, or open it against its calendar
   * Use this when the warehouse is shut for stock-taking or another reason, or works through a day its calendar says is shut (a public holiday). It adds a run of days to the warehouse&#39;s calendar and moves the &#x60;collect_by&#x60; dates and delivery days for everyone in the organization straight away. &#x60;starts_on&#x60; is required; leave &#x60;ends_on&#x60; out for a single day. &#x60;open: true&#x60; marks the days as open instead of shut. Opening a weekend day does not make truckers collect: weekend days (and, in Germany, public holidays) stay unusable for collection and delivery dates, but the opening is still saved. The same checks as the settings page apply: &#x60;ends_on&#x60; not before &#x60;starts_on&#x60;, a run of at most 366 days, a &#x60;note&#x60; of at most 255 characters (a 400 naming the field otherwise), and an archived warehouse cannot be changed (code &#x60;warehouse_archived&#x60;). Not idempotent: sending it twice adds two closures; list them first with &#x60;list_warehouse_closures&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_created&#x60;, made through the API.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param createWarehouseClosureRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return WarehouseClosure
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosure createWarehouseClosure(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull CreateWarehouseClosureRequest createWarehouseClosureRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return createWarehouseClosure(id, createWarehouseClosureRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Close the warehouse for some days, or open it against its calendar
   * Use this when the warehouse is shut for stock-taking or another reason, or works through a day its calendar says is shut (a public holiday). It adds a run of days to the warehouse&#39;s calendar and moves the &#x60;collect_by&#x60; dates and delivery days for everyone in the organization straight away. &#x60;starts_on&#x60; is required; leave &#x60;ends_on&#x60; out for a single day. &#x60;open: true&#x60; marks the days as open instead of shut. Opening a weekend day does not make truckers collect: weekend days (and, in Germany, public holidays) stay unusable for collection and delivery dates, but the opening is still saved. The same checks as the settings page apply: &#x60;ends_on&#x60; not before &#x60;starts_on&#x60;, a run of at most 366 days, a &#x60;note&#x60; of at most 255 characters (a 400 naming the field otherwise), and an archived warehouse cannot be changed (code &#x60;warehouse_archived&#x60;). Not idempotent: sending it twice adds two closures; list them first with &#x60;list_warehouse_closures&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_created&#x60;, made through the API.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param createWarehouseClosureRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return WarehouseClosure
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosure createWarehouseClosure(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull CreateWarehouseClosureRequest createWarehouseClosureRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<WarehouseClosure> localVarResponse = createWarehouseClosureWithHttpInfo(id, createWarehouseClosureRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Close the warehouse for some days, or open it against its calendar
   * Use this when the warehouse is shut for stock-taking or another reason, or works through a day its calendar says is shut (a public holiday). It adds a run of days to the warehouse&#39;s calendar and moves the &#x60;collect_by&#x60; dates and delivery days for everyone in the organization straight away. &#x60;starts_on&#x60; is required; leave &#x60;ends_on&#x60; out for a single day. &#x60;open: true&#x60; marks the days as open instead of shut. Opening a weekend day does not make truckers collect: weekend days (and, in Germany, public holidays) stay unusable for collection and delivery dates, but the opening is still saved. The same checks as the settings page apply: &#x60;ends_on&#x60; not before &#x60;starts_on&#x60;, a run of at most 366 days, a &#x60;note&#x60; of at most 255 characters (a 400 naming the field otherwise), and an archived warehouse cannot be changed (code &#x60;warehouse_archived&#x60;). Not idempotent: sending it twice adds two closures; list them first with &#x60;list_warehouse_closures&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_created&#x60;, made through the API.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param createWarehouseClosureRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;WarehouseClosure&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosure> createWarehouseClosureWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull CreateWarehouseClosureRequest createWarehouseClosureRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return createWarehouseClosureWithHttpInfo(id, createWarehouseClosureRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Close the warehouse for some days, or open it against its calendar
   * Use this when the warehouse is shut for stock-taking or another reason, or works through a day its calendar says is shut (a public holiday). It adds a run of days to the warehouse&#39;s calendar and moves the &#x60;collect_by&#x60; dates and delivery days for everyone in the organization straight away. &#x60;starts_on&#x60; is required; leave &#x60;ends_on&#x60; out for a single day. &#x60;open: true&#x60; marks the days as open instead of shut. Opening a weekend day does not make truckers collect: weekend days (and, in Germany, public holidays) stay unusable for collection and delivery dates, but the opening is still saved. The same checks as the settings page apply: &#x60;ends_on&#x60; not before &#x60;starts_on&#x60;, a run of at most 366 days, a &#x60;note&#x60; of at most 255 characters (a 400 naming the field otherwise), and an archived warehouse cannot be changed (code &#x60;warehouse_archived&#x60;). Not idempotent: sending it twice adds two closures; list them first with &#x60;list_warehouse_closures&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_created&#x60;, made through the API.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param createWarehouseClosureRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseClosure&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosure> createWarehouseClosureWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull CreateWarehouseClosureRequest createWarehouseClosureRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = createWarehouseClosureRequestBuilder(id, createWarehouseClosureRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("createWarehouseClosure", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WarehouseClosure>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WarehouseClosure responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WarehouseClosure>() {});
        

        return new ApiResponse<WarehouseClosure>(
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

  private HttpRequest.Builder createWarehouseClosureRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull CreateWarehouseClosureRequest createWarehouseClosureRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling createWarehouseClosure");
    }
    // verify the required parameter 'createWarehouseClosureRequest' is set
    if (createWarehouseClosureRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'createWarehouseClosureRequest' when calling createWarehouseClosure");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/warehouses/{id}/closures"
        .replace("{id}", ApiClient.urlEncode(id.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(createWarehouseClosureRequest);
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


  public static final class APICreateWarehouseClosureRequest {
    @jakarta.annotation.Nonnull
    private String id; // The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private CreateWarehouseClosureRequest createWarehouseClosureRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APICreateWarehouseClosureRequest(Builder builder) {
      this.id = builder.id;
      this.createWarehouseClosureRequest = builder.createWarehouseClosureRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public CreateWarehouseClosureRequest createWarehouseClosureRequest() {
      return createWarehouseClosureRequest;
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
      private String id;
      private CreateWarehouseClosureRequest createWarehouseClosureRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder createWarehouseClosureRequest(@jakarta.annotation.Nonnull CreateWarehouseClosureRequest createWarehouseClosureRequest) {
        this.createWarehouseClosureRequest = createWarehouseClosureRequest;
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
      public APICreateWarehouseClosureRequest build() {
        return new APICreateWarehouseClosureRequest(this);
      }
    }
  }

  /**
   * Remove a warehouse closure
   * Use this to take a closure (or an opening) off the warehouse&#39;s calendar: its days follow the weekly schedule and the public holidays again, which moves the &#x60;collect_by&#x60; dates for everyone in the organization. It is a hard delete: the closure is returned one last time, as it was, and is gone afterwards (a second delete is a 404). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_removed&#x60;, made through the API.
   * @param apiRequest {@link APIDeleteWarehouseClosureRequest}
   * @return WarehouseClosure
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosure deleteWarehouseClosure(APIDeleteWarehouseClosureRequest apiRequest) throws ApiException {
    return deleteWarehouseClosure(apiRequest, null);
  }

  /**
   * Remove a warehouse closure
   * Use this to take a closure (or an opening) off the warehouse&#39;s calendar: its days follow the weekly schedule and the public holidays again, which moves the &#x60;collect_by&#x60; dates for everyone in the organization. It is a hard delete: the closure is returned one last time, as it was, and is gone afterwards (a second delete is a 404). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_removed&#x60;, made through the API.
   * @param apiRequest {@link APIDeleteWarehouseClosureRequest}
   * @param headers Optional headers to include in the request
   * @return WarehouseClosure
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosure deleteWarehouseClosure(APIDeleteWarehouseClosureRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return deleteWarehouseClosure(id, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Remove a warehouse closure
   * Use this to take a closure (or an opening) off the warehouse&#39;s calendar: its days follow the weekly schedule and the public holidays again, which moves the &#x60;collect_by&#x60; dates for everyone in the organization. It is a hard delete: the closure is returned one last time, as it was, and is gone afterwards (a second delete is a 404). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_removed&#x60;, made through the API.
   * @param apiRequest {@link APIDeleteWarehouseClosureRequest}
   * @return ApiResponse&lt;WarehouseClosure&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosure> deleteWarehouseClosureWithHttpInfo(APIDeleteWarehouseClosureRequest apiRequest) throws ApiException {
    return deleteWarehouseClosureWithHttpInfo(apiRequest, null);
  }

  /**
   * Remove a warehouse closure
   * Use this to take a closure (or an opening) off the warehouse&#39;s calendar: its days follow the weekly schedule and the public holidays again, which moves the &#x60;collect_by&#x60; dates for everyone in the organization. It is a hard delete: the closure is returned one last time, as it was, and is gone afterwards (a second delete is a 404). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_removed&#x60;, made through the API.
   * @param apiRequest {@link APIDeleteWarehouseClosureRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseClosure&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosure> deleteWarehouseClosureWithHttpInfo(APIDeleteWarehouseClosureRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return deleteWarehouseClosureWithHttpInfo(id, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Remove a warehouse closure
   * Use this to take a closure (or an opening) off the warehouse&#39;s calendar: its days follow the weekly schedule and the public holidays again, which moves the &#x60;collect_by&#x60; dates for everyone in the organization. It is a hard delete: the closure is returned one last time, as it was, and is gone afterwards (a second delete is a 404). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_removed&#x60;, made through the API.
   * @param id The warehouse closure id (&#x60;wcl_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return WarehouseClosure
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosure deleteWarehouseClosure(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return deleteWarehouseClosure(id, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Remove a warehouse closure
   * Use this to take a closure (or an opening) off the warehouse&#39;s calendar: its days follow the weekly schedule and the public holidays again, which moves the &#x60;collect_by&#x60; dates for everyone in the organization. It is a hard delete: the closure is returned one last time, as it was, and is gone afterwards (a second delete is a 404). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_removed&#x60;, made through the API.
   * @param id The warehouse closure id (&#x60;wcl_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return WarehouseClosure
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosure deleteWarehouseClosure(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<WarehouseClosure> localVarResponse = deleteWarehouseClosureWithHttpInfo(id, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Remove a warehouse closure
   * Use this to take a closure (or an opening) off the warehouse&#39;s calendar: its days follow the weekly schedule and the public holidays again, which moves the &#x60;collect_by&#x60; dates for everyone in the organization. It is a hard delete: the closure is returned one last time, as it was, and is gone afterwards (a second delete is a 404). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_removed&#x60;, made through the API.
   * @param id The warehouse closure id (&#x60;wcl_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;WarehouseClosure&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosure> deleteWarehouseClosureWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return deleteWarehouseClosureWithHttpInfo(id, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Remove a warehouse closure
   * Use this to take a closure (or an opening) off the warehouse&#39;s calendar: its days follow the weekly schedule and the public holidays again, which moves the &#x60;collect_by&#x60; dates for everyone in the organization. It is a hard delete: the closure is returned one last time, as it was, and is gone afterwards (a second delete is a 404). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;warehouse.closure_removed&#x60;, made through the API.
   * @param id The warehouse closure id (&#x60;wcl_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseClosure&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosure> deleteWarehouseClosureWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = deleteWarehouseClosureRequestBuilder(id, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("deleteWarehouseClosure", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WarehouseClosure>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WarehouseClosure responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WarehouseClosure>() {});
        

        return new ApiResponse<WarehouseClosure>(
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

  private HttpRequest.Builder deleteWarehouseClosureRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling deleteWarehouseClosure");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/warehouse_closures/{id}"
        .replace("{id}", ApiClient.urlEncode(id.toString()));

    localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath));

    if (trackberryVersion != null) {
      localVarRequestBuilder.header("Trackberry-Version", trackberryVersion.toString());
    }
    if (idempotencyKey != null) {
      localVarRequestBuilder.header("Idempotency-Key", idempotencyKey.toString());
    }
    localVarRequestBuilder.header("Accept", "application/json");

    localVarRequestBuilder.method("DELETE", HttpRequest.BodyPublishers.noBody());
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


  public static final class APIDeleteWarehouseClosureRequest {
    @jakarta.annotation.Nonnull
    private String id; // The warehouse closure id (&#x60;wcl_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIDeleteWarehouseClosureRequest(Builder builder) {
      this.id = builder.id;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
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
      private String id;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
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
      public APIDeleteWarehouseClosureRequest build() {
        return new APIDeleteWarehouseClosureRequest(this);
      }
    }
  }

  /**
   * Get which days a warehouse can receive containers, and why not
   * Use this to answer \&quot;is the warehouse open on the 26th\&quot; or \&quot;why is the collect-by date Tuesday and not Monday\&quot;. Each day in the range is &#x60;usable&#x60; or not, with the &#x60;reason&#x60;: &#x60;open&#x60; (an ordinary open day), &#x60;closure_open&#x60; (a closure opens it), &#x60;closure&#x60; (a closure shuts it), &#x60;weekend&#x60; (a Sunday, or a Saturday its truckers do not collect), &#x60;truck_ban&#x60; (a German public holiday that a closure opens: the truck driving ban overrules the opening), &#x60;weekday&#x60; (not one of &#x60;open_days&#x60;), &#x60;warehouse_holiday&#x60; (a public holiday where the warehouse is) or &#x60;port_holiday&#x60; (a public holiday at the port). The first reason that applies wins, in the order closure, weekend, &#x60;closure_open&#x60; or &#x60;truck_ban&#x60;, weekday, warehouse holiday, port holiday. A closure that opens a day does not overrule the weekend or the truck ban: the warehouse cannot open its truckers. The weekend is the port&#39;s country&#39;s and the warehouse&#39;s (Saturday and Sunday, Friday and Saturday in some countries). Port holidays need a shipment, because the port is the one its free-time clock runs at (the same calendar &#x60;collect_by&#x60; uses): without &#x60;shipment&#x60; they are not counted. The range defaults to 14 days from today and is at most 62 days. Not paged.
   * @param apiRequest {@link APIGetWarehouseDeliveryDaysRequest}
   * @return WarehouseDeliveryDays
   * @throws ApiException if fails to make API call
   */
  public WarehouseDeliveryDays getWarehouseDeliveryDays(APIGetWarehouseDeliveryDaysRequest apiRequest) throws ApiException {
    return getWarehouseDeliveryDays(apiRequest, null);
  }

  /**
   * Get which days a warehouse can receive containers, and why not
   * Use this to answer \&quot;is the warehouse open on the 26th\&quot; or \&quot;why is the collect-by date Tuesday and not Monday\&quot;. Each day in the range is &#x60;usable&#x60; or not, with the &#x60;reason&#x60;: &#x60;open&#x60; (an ordinary open day), &#x60;closure_open&#x60; (a closure opens it), &#x60;closure&#x60; (a closure shuts it), &#x60;weekend&#x60; (a Sunday, or a Saturday its truckers do not collect), &#x60;truck_ban&#x60; (a German public holiday that a closure opens: the truck driving ban overrules the opening), &#x60;weekday&#x60; (not one of &#x60;open_days&#x60;), &#x60;warehouse_holiday&#x60; (a public holiday where the warehouse is) or &#x60;port_holiday&#x60; (a public holiday at the port). The first reason that applies wins, in the order closure, weekend, &#x60;closure_open&#x60; or &#x60;truck_ban&#x60;, weekday, warehouse holiday, port holiday. A closure that opens a day does not overrule the weekend or the truck ban: the warehouse cannot open its truckers. The weekend is the port&#39;s country&#39;s and the warehouse&#39;s (Saturday and Sunday, Friday and Saturday in some countries). Port holidays need a shipment, because the port is the one its free-time clock runs at (the same calendar &#x60;collect_by&#x60; uses): without &#x60;shipment&#x60; they are not counted. The range defaults to 14 days from today and is at most 62 days. Not paged.
   * @param apiRequest {@link APIGetWarehouseDeliveryDaysRequest}
   * @param headers Optional headers to include in the request
   * @return WarehouseDeliveryDays
   * @throws ApiException if fails to make API call
   */
  public WarehouseDeliveryDays getWarehouseDeliveryDays(APIGetWarehouseDeliveryDaysRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    LocalDate from = apiRequest.from();
    @jakarta.annotation.Nullable
    LocalDate to = apiRequest.to();
    @jakarta.annotation.Nullable
    String shipment = apiRequest.shipment();
    return getWarehouseDeliveryDays(id, trackberryVersion, from, to, shipment, headers);
  }

  /**
   * Get which days a warehouse can receive containers, and why not
   * Use this to answer \&quot;is the warehouse open on the 26th\&quot; or \&quot;why is the collect-by date Tuesday and not Monday\&quot;. Each day in the range is &#x60;usable&#x60; or not, with the &#x60;reason&#x60;: &#x60;open&#x60; (an ordinary open day), &#x60;closure_open&#x60; (a closure opens it), &#x60;closure&#x60; (a closure shuts it), &#x60;weekend&#x60; (a Sunday, or a Saturday its truckers do not collect), &#x60;truck_ban&#x60; (a German public holiday that a closure opens: the truck driving ban overrules the opening), &#x60;weekday&#x60; (not one of &#x60;open_days&#x60;), &#x60;warehouse_holiday&#x60; (a public holiday where the warehouse is) or &#x60;port_holiday&#x60; (a public holiday at the port). The first reason that applies wins, in the order closure, weekend, &#x60;closure_open&#x60; or &#x60;truck_ban&#x60;, weekday, warehouse holiday, port holiday. A closure that opens a day does not overrule the weekend or the truck ban: the warehouse cannot open its truckers. The weekend is the port&#39;s country&#39;s and the warehouse&#39;s (Saturday and Sunday, Friday and Saturday in some countries). Port holidays need a shipment, because the port is the one its free-time clock runs at (the same calendar &#x60;collect_by&#x60; uses): without &#x60;shipment&#x60; they are not counted. The range defaults to 14 days from today and is at most 62 days. Not paged.
   * @param apiRequest {@link APIGetWarehouseDeliveryDaysRequest}
   * @return ApiResponse&lt;WarehouseDeliveryDays&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseDeliveryDays> getWarehouseDeliveryDaysWithHttpInfo(APIGetWarehouseDeliveryDaysRequest apiRequest) throws ApiException {
    return getWarehouseDeliveryDaysWithHttpInfo(apiRequest, null);
  }

  /**
   * Get which days a warehouse can receive containers, and why not
   * Use this to answer \&quot;is the warehouse open on the 26th\&quot; or \&quot;why is the collect-by date Tuesday and not Monday\&quot;. Each day in the range is &#x60;usable&#x60; or not, with the &#x60;reason&#x60;: &#x60;open&#x60; (an ordinary open day), &#x60;closure_open&#x60; (a closure opens it), &#x60;closure&#x60; (a closure shuts it), &#x60;weekend&#x60; (a Sunday, or a Saturday its truckers do not collect), &#x60;truck_ban&#x60; (a German public holiday that a closure opens: the truck driving ban overrules the opening), &#x60;weekday&#x60; (not one of &#x60;open_days&#x60;), &#x60;warehouse_holiday&#x60; (a public holiday where the warehouse is) or &#x60;port_holiday&#x60; (a public holiday at the port). The first reason that applies wins, in the order closure, weekend, &#x60;closure_open&#x60; or &#x60;truck_ban&#x60;, weekday, warehouse holiday, port holiday. A closure that opens a day does not overrule the weekend or the truck ban: the warehouse cannot open its truckers. The weekend is the port&#39;s country&#39;s and the warehouse&#39;s (Saturday and Sunday, Friday and Saturday in some countries). Port holidays need a shipment, because the port is the one its free-time clock runs at (the same calendar &#x60;collect_by&#x60; uses): without &#x60;shipment&#x60; they are not counted. The range defaults to 14 days from today and is at most 62 days. Not paged.
   * @param apiRequest {@link APIGetWarehouseDeliveryDaysRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseDeliveryDays&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseDeliveryDays> getWarehouseDeliveryDaysWithHttpInfo(APIGetWarehouseDeliveryDaysRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    LocalDate from = apiRequest.from();
    LocalDate to = apiRequest.to();
    String shipment = apiRequest.shipment();
    return getWarehouseDeliveryDaysWithHttpInfo(id, trackberryVersion, from, to, shipment, headers);
  }

  /**
   * Get which days a warehouse can receive containers, and why not
   * Use this to answer \&quot;is the warehouse open on the 26th\&quot; or \&quot;why is the collect-by date Tuesday and not Monday\&quot;. Each day in the range is &#x60;usable&#x60; or not, with the &#x60;reason&#x60;: &#x60;open&#x60; (an ordinary open day), &#x60;closure_open&#x60; (a closure opens it), &#x60;closure&#x60; (a closure shuts it), &#x60;weekend&#x60; (a Sunday, or a Saturday its truckers do not collect), &#x60;truck_ban&#x60; (a German public holiday that a closure opens: the truck driving ban overrules the opening), &#x60;weekday&#x60; (not one of &#x60;open_days&#x60;), &#x60;warehouse_holiday&#x60; (a public holiday where the warehouse is) or &#x60;port_holiday&#x60; (a public holiday at the port). The first reason that applies wins, in the order closure, weekend, &#x60;closure_open&#x60; or &#x60;truck_ban&#x60;, weekday, warehouse holiday, port holiday. A closure that opens a day does not overrule the weekend or the truck ban: the warehouse cannot open its truckers. The weekend is the port&#39;s country&#39;s and the warehouse&#39;s (Saturday and Sunday, Friday and Saturday in some countries). Port holidays need a shipment, because the port is the one its free-time clock runs at (the same calendar &#x60;collect_by&#x60; uses): without &#x60;shipment&#x60; they are not counted. The range defaults to 14 days from today and is at most 62 days. Not paged.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from First day of the range, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
   * @param to Last day of the range (included), as &#x60;YYYY-MM-DD&#x60;. Defaults to 13 days after &#x60;from&#x60;. A date before &#x60;from&#x60;, or a range of more than 62 days, is a 400. (optional)
   * @param shipment Count the public holidays of this shipment&#39;s discharge port too. Must start with &#x60;shp_&#x60;; a malformed id or one that is not in this organization is a 404. (optional)
   * @return WarehouseDeliveryDays
   * @throws ApiException if fails to make API call
   */
  public WarehouseDeliveryDays getWarehouseDeliveryDays(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable LocalDate to, @jakarta.annotation.Nullable String shipment) throws ApiException {
    return getWarehouseDeliveryDays(id, trackberryVersion, from, to, shipment, null);
  }

  /**
   * Get which days a warehouse can receive containers, and why not
   * Use this to answer \&quot;is the warehouse open on the 26th\&quot; or \&quot;why is the collect-by date Tuesday and not Monday\&quot;. Each day in the range is &#x60;usable&#x60; or not, with the &#x60;reason&#x60;: &#x60;open&#x60; (an ordinary open day), &#x60;closure_open&#x60; (a closure opens it), &#x60;closure&#x60; (a closure shuts it), &#x60;weekend&#x60; (a Sunday, or a Saturday its truckers do not collect), &#x60;truck_ban&#x60; (a German public holiday that a closure opens: the truck driving ban overrules the opening), &#x60;weekday&#x60; (not one of &#x60;open_days&#x60;), &#x60;warehouse_holiday&#x60; (a public holiday where the warehouse is) or &#x60;port_holiday&#x60; (a public holiday at the port). The first reason that applies wins, in the order closure, weekend, &#x60;closure_open&#x60; or &#x60;truck_ban&#x60;, weekday, warehouse holiday, port holiday. A closure that opens a day does not overrule the weekend or the truck ban: the warehouse cannot open its truckers. The weekend is the port&#39;s country&#39;s and the warehouse&#39;s (Saturday and Sunday, Friday and Saturday in some countries). Port holidays need a shipment, because the port is the one its free-time clock runs at (the same calendar &#x60;collect_by&#x60; uses): without &#x60;shipment&#x60; they are not counted. The range defaults to 14 days from today and is at most 62 days. Not paged.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from First day of the range, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
   * @param to Last day of the range (included), as &#x60;YYYY-MM-DD&#x60;. Defaults to 13 days after &#x60;from&#x60;. A date before &#x60;from&#x60;, or a range of more than 62 days, is a 400. (optional)
   * @param shipment Count the public holidays of this shipment&#39;s discharge port too. Must start with &#x60;shp_&#x60;; a malformed id or one that is not in this organization is a 404. (optional)
   * @param headers Optional headers to include in the request
   * @return WarehouseDeliveryDays
   * @throws ApiException if fails to make API call
   */
  public WarehouseDeliveryDays getWarehouseDeliveryDays(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable LocalDate to, @jakarta.annotation.Nullable String shipment, Map<String, String> headers) throws ApiException {
    ApiResponse<WarehouseDeliveryDays> localVarResponse = getWarehouseDeliveryDaysWithHttpInfo(id, trackberryVersion, from, to, shipment, headers);
    return localVarResponse.getData();
  }

  /**
   * Get which days a warehouse can receive containers, and why not
   * Use this to answer \&quot;is the warehouse open on the 26th\&quot; or \&quot;why is the collect-by date Tuesday and not Monday\&quot;. Each day in the range is &#x60;usable&#x60; or not, with the &#x60;reason&#x60;: &#x60;open&#x60; (an ordinary open day), &#x60;closure_open&#x60; (a closure opens it), &#x60;closure&#x60; (a closure shuts it), &#x60;weekend&#x60; (a Sunday, or a Saturday its truckers do not collect), &#x60;truck_ban&#x60; (a German public holiday that a closure opens: the truck driving ban overrules the opening), &#x60;weekday&#x60; (not one of &#x60;open_days&#x60;), &#x60;warehouse_holiday&#x60; (a public holiday where the warehouse is) or &#x60;port_holiday&#x60; (a public holiday at the port). The first reason that applies wins, in the order closure, weekend, &#x60;closure_open&#x60; or &#x60;truck_ban&#x60;, weekday, warehouse holiday, port holiday. A closure that opens a day does not overrule the weekend or the truck ban: the warehouse cannot open its truckers. The weekend is the port&#39;s country&#39;s and the warehouse&#39;s (Saturday and Sunday, Friday and Saturday in some countries). Port holidays need a shipment, because the port is the one its free-time clock runs at (the same calendar &#x60;collect_by&#x60; uses): without &#x60;shipment&#x60; they are not counted. The range defaults to 14 days from today and is at most 62 days. Not paged.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from First day of the range, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
   * @param to Last day of the range (included), as &#x60;YYYY-MM-DD&#x60;. Defaults to 13 days after &#x60;from&#x60;. A date before &#x60;from&#x60;, or a range of more than 62 days, is a 400. (optional)
   * @param shipment Count the public holidays of this shipment&#39;s discharge port too. Must start with &#x60;shp_&#x60;; a malformed id or one that is not in this organization is a 404. (optional)
   * @return ApiResponse&lt;WarehouseDeliveryDays&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseDeliveryDays> getWarehouseDeliveryDaysWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable LocalDate to, @jakarta.annotation.Nullable String shipment) throws ApiException {
    return getWarehouseDeliveryDaysWithHttpInfo(id, trackberryVersion, from, to, shipment, null);
  }

  /**
   * Get which days a warehouse can receive containers, and why not
   * Use this to answer \&quot;is the warehouse open on the 26th\&quot; or \&quot;why is the collect-by date Tuesday and not Monday\&quot;. Each day in the range is &#x60;usable&#x60; or not, with the &#x60;reason&#x60;: &#x60;open&#x60; (an ordinary open day), &#x60;closure_open&#x60; (a closure opens it), &#x60;closure&#x60; (a closure shuts it), &#x60;weekend&#x60; (a Sunday, or a Saturday its truckers do not collect), &#x60;truck_ban&#x60; (a German public holiday that a closure opens: the truck driving ban overrules the opening), &#x60;weekday&#x60; (not one of &#x60;open_days&#x60;), &#x60;warehouse_holiday&#x60; (a public holiday where the warehouse is) or &#x60;port_holiday&#x60; (a public holiday at the port). The first reason that applies wins, in the order closure, weekend, &#x60;closure_open&#x60; or &#x60;truck_ban&#x60;, weekday, warehouse holiday, port holiday. A closure that opens a day does not overrule the weekend or the truck ban: the warehouse cannot open its truckers. The weekend is the port&#39;s country&#39;s and the warehouse&#39;s (Saturday and Sunday, Friday and Saturday in some countries). Port holidays need a shipment, because the port is the one its free-time clock runs at (the same calendar &#x60;collect_by&#x60; uses): without &#x60;shipment&#x60; they are not counted. The range defaults to 14 days from today and is at most 62 days. Not paged.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from First day of the range, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
   * @param to Last day of the range (included), as &#x60;YYYY-MM-DD&#x60;. Defaults to 13 days after &#x60;from&#x60;. A date before &#x60;from&#x60;, or a range of more than 62 days, is a 400. (optional)
   * @param shipment Count the public holidays of this shipment&#39;s discharge port too. Must start with &#x60;shp_&#x60;; a malformed id or one that is not in this organization is a 404. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseDeliveryDays&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseDeliveryDays> getWarehouseDeliveryDaysWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable LocalDate to, @jakarta.annotation.Nullable String shipment, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getWarehouseDeliveryDaysRequestBuilder(id, trackberryVersion, from, to, shipment, headers);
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
          throw getApiException("getWarehouseDeliveryDays", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WarehouseDeliveryDays>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WarehouseDeliveryDays responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WarehouseDeliveryDays>() {});
        

        return new ApiResponse<WarehouseDeliveryDays>(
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

  private HttpRequest.Builder getWarehouseDeliveryDaysRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable LocalDate to, @jakarta.annotation.Nullable String shipment, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling getWarehouseDeliveryDays");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/warehouses/{id}/delivery_days"
        .replace("{id}", ApiClient.urlEncode(id.toString()));

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "from";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("from", from));
    localVarQueryParameterBaseName = "to";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("to", to));
    localVarQueryParameterBaseName = "shipment";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("shipment", shipment));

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


  public static final class APIGetWarehouseDeliveryDaysRequest {
    @jakarta.annotation.Nonnull
    private String id; // The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private LocalDate from; // First day of the range, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private LocalDate to; // Last day of the range (included), as &#x60;YYYY-MM-DD&#x60;. Defaults to 13 days after &#x60;from&#x60;. A date before &#x60;from&#x60;, or a range of more than 62 days, is a 400. (optional)
    @jakarta.annotation.Nullable
    private String shipment; // Count the public holidays of this shipment&#39;s discharge port too. Must start with &#x60;shp_&#x60;; a malformed id or one that is not in this organization is a 404. (optional)

    private APIGetWarehouseDeliveryDaysRequest(Builder builder) {
      this.id = builder.id;
      this.trackberryVersion = builder.trackberryVersion;
      this.from = builder.from;
      this.to = builder.to;
      this.shipment = builder.shipment;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public LocalDate from() {
      return from;
    }
    @jakarta.annotation.Nullable
    public LocalDate to() {
      return to;
    }
    @jakarta.annotation.Nullable
    public String shipment() {
      return shipment;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String id;
      private String trackberryVersion;
      private LocalDate from;
      private LocalDate to;
      private String shipment;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder from(@jakarta.annotation.Nullable LocalDate from) {
        this.from = from;
        return this;
      }
      public Builder to(@jakarta.annotation.Nullable LocalDate to) {
        this.to = to;
        return this;
      }
      public Builder shipment(@jakarta.annotation.Nullable String shipment) {
        this.shipment = shipment;
        return this;
      }
      public APIGetWarehouseDeliveryDaysRequest build() {
        return new APIGetWarehouseDeliveryDaysRequest(this);
      }
    }
  }

  /**
   * List a warehouse&#39;s closures
   * Use this to see the days the warehouse has been marked shut (stock-taking, the week between Christmas and New Year) or marked open against its calendar (a public holiday it works through). A closure&#39;s word beats the weekly schedule and the holidays alike. By default only closures ending today or later are listed; pass &#x60;from&#x60; for earlier ones. Listed in date order, the closure that ends first leading, keyset paged. For a day-by-day answer use the delivery days of the warehouse instead.
   * @param apiRequest {@link APIListWarehouseClosuresRequest}
   * @return WarehouseClosureList
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosureList listWarehouseClosures(APIListWarehouseClosuresRequest apiRequest) throws ApiException {
    return listWarehouseClosures(apiRequest, null);
  }

  /**
   * List a warehouse&#39;s closures
   * Use this to see the days the warehouse has been marked shut (stock-taking, the week between Christmas and New Year) or marked open against its calendar (a public holiday it works through). A closure&#39;s word beats the weekly schedule and the holidays alike. By default only closures ending today or later are listed; pass &#x60;from&#x60; for earlier ones. Listed in date order, the closure that ends first leading, keyset paged. For a day-by-day answer use the delivery days of the warehouse instead.
   * @param apiRequest {@link APIListWarehouseClosuresRequest}
   * @param headers Optional headers to include in the request
   * @return WarehouseClosureList
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosureList listWarehouseClosures(APIListWarehouseClosuresRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    LocalDate from = apiRequest.from();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listWarehouseClosures(id, trackberryVersion, from, limit, startingAfter, headers);
  }

  /**
   * List a warehouse&#39;s closures
   * Use this to see the days the warehouse has been marked shut (stock-taking, the week between Christmas and New Year) or marked open against its calendar (a public holiday it works through). A closure&#39;s word beats the weekly schedule and the holidays alike. By default only closures ending today or later are listed; pass &#x60;from&#x60; for earlier ones. Listed in date order, the closure that ends first leading, keyset paged. For a day-by-day answer use the delivery days of the warehouse instead.
   * @param apiRequest {@link APIListWarehouseClosuresRequest}
   * @return ApiResponse&lt;WarehouseClosureList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosureList> listWarehouseClosuresWithHttpInfo(APIListWarehouseClosuresRequest apiRequest) throws ApiException {
    return listWarehouseClosuresWithHttpInfo(apiRequest, null);
  }

  /**
   * List a warehouse&#39;s closures
   * Use this to see the days the warehouse has been marked shut (stock-taking, the week between Christmas and New Year) or marked open against its calendar (a public holiday it works through). A closure&#39;s word beats the weekly schedule and the holidays alike. By default only closures ending today or later are listed; pass &#x60;from&#x60; for earlier ones. Listed in date order, the closure that ends first leading, keyset paged. For a day-by-day answer use the delivery days of the warehouse instead.
   * @param apiRequest {@link APIListWarehouseClosuresRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseClosureList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosureList> listWarehouseClosuresWithHttpInfo(APIListWarehouseClosuresRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    LocalDate from = apiRequest.from();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listWarehouseClosuresWithHttpInfo(id, trackberryVersion, from, limit, startingAfter, headers);
  }

  /**
   * List a warehouse&#39;s closures
   * Use this to see the days the warehouse has been marked shut (stock-taking, the week between Christmas and New Year) or marked open against its calendar (a public holiday it works through). A closure&#39;s word beats the weekly schedule and the holidays alike. By default only closures ending today or later are listed; pass &#x60;from&#x60; for earlier ones. Listed in date order, the closure that ends first leading, keyset paged. For a day-by-day answer use the delivery days of the warehouse instead.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only closures ending on or after this date, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last closure of the previous page. Must start with &#x60;wcl_&#x60;; anything else is a 400. (optional)
   * @return WarehouseClosureList
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosureList listWarehouseClosures(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listWarehouseClosures(id, trackberryVersion, from, limit, startingAfter, null);
  }

  /**
   * List a warehouse&#39;s closures
   * Use this to see the days the warehouse has been marked shut (stock-taking, the week between Christmas and New Year) or marked open against its calendar (a public holiday it works through). A closure&#39;s word beats the weekly schedule and the holidays alike. By default only closures ending today or later are listed; pass &#x60;from&#x60; for earlier ones. Listed in date order, the closure that ends first leading, keyset paged. For a day-by-day answer use the delivery days of the warehouse instead.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only closures ending on or after this date, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last closure of the previous page. Must start with &#x60;wcl_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return WarehouseClosureList
   * @throws ApiException if fails to make API call
   */
  public WarehouseClosureList listWarehouseClosures(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<WarehouseClosureList> localVarResponse = listWarehouseClosuresWithHttpInfo(id, trackberryVersion, from, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List a warehouse&#39;s closures
   * Use this to see the days the warehouse has been marked shut (stock-taking, the week between Christmas and New Year) or marked open against its calendar (a public holiday it works through). A closure&#39;s word beats the weekly schedule and the holidays alike. By default only closures ending today or later are listed; pass &#x60;from&#x60; for earlier ones. Listed in date order, the closure that ends first leading, keyset paged. For a day-by-day answer use the delivery days of the warehouse instead.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only closures ending on or after this date, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last closure of the previous page. Must start with &#x60;wcl_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;WarehouseClosureList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosureList> listWarehouseClosuresWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listWarehouseClosuresWithHttpInfo(id, trackberryVersion, from, limit, startingAfter, null);
  }

  /**
   * List a warehouse&#39;s closures
   * Use this to see the days the warehouse has been marked shut (stock-taking, the week between Christmas and New Year) or marked open against its calendar (a public holiday it works through). A closure&#39;s word beats the weekly schedule and the holidays alike. By default only closures ending today or later are listed; pass &#x60;from&#x60; for earlier ones. Listed in date order, the closure that ends first leading, keyset paged. For a day-by-day answer use the delivery days of the warehouse instead.
   * @param id The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only closures ending on or after this date, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last closure of the previous page. Must start with &#x60;wcl_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseClosureList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseClosureList> listWarehouseClosuresWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listWarehouseClosuresRequestBuilder(id, trackberryVersion, from, limit, startingAfter, headers);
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
          throw getApiException("listWarehouseClosures", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WarehouseClosureList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WarehouseClosureList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WarehouseClosureList>() {});
        

        return new ApiResponse<WarehouseClosureList>(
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

  private HttpRequest.Builder listWarehouseClosuresRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable LocalDate from, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling listWarehouseClosures");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/warehouses/{id}/closures"
        .replace("{id}", ApiClient.urlEncode(id.toString()));

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "from";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("from", from));
    localVarQueryParameterBaseName = "limit";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("limit", limit));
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


  public static final class APIListWarehouseClosuresRequest {
    @jakarta.annotation.Nonnull
    private String id; // The warehouse id (&#x60;whs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private LocalDate from; // Only closures ending on or after this date, as &#x60;YYYY-MM-DD&#x60;. Defaults to today. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last closure of the previous page. Must start with &#x60;wcl_&#x60;; anything else is a 400. (optional)

    private APIListWarehouseClosuresRequest(Builder builder) {
      this.id = builder.id;
      this.trackberryVersion = builder.trackberryVersion;
      this.from = builder.from;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public LocalDate from() {
      return from;
    }
    @jakarta.annotation.Nullable
    public Integer limit() {
      return limit;
    }
    @jakarta.annotation.Nullable
    public String startingAfter() {
      return startingAfter;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String id;
      private String trackberryVersion;
      private LocalDate from;
      private Integer limit;
      private String startingAfter;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder from(@jakarta.annotation.Nullable LocalDate from) {
        this.from = from;
        return this;
      }
      public Builder limit(@jakarta.annotation.Nullable Integer limit) {
        this.limit = limit;
        return this;
      }
      public Builder startingAfter(@jakarta.annotation.Nullable String startingAfter) {
        this.startingAfter = startingAfter;
        return this;
      }
      public APIListWarehouseClosuresRequest build() {
        return new APIListWarehouseClosuresRequest(this);
      }
    }
  }

  /**
   * List the organization&#39;s warehouses
   * Use this to learn where the organization receives containers and which weekdays and public-holiday calendar that site works to. A warehouse exists so delivery and collect-by dates skip the days nobody is there. Today there is one per organization, but this is a list. Archived (retired) warehouses are left out unless &#x60;include_archived&#x3D;true&#x60;. Newest first, keyset paged. Opening hours are not recorded, only the weekdays in &#x60;open_days&#x60;.
   * @param apiRequest {@link APIListWarehousesRequest}
   * @return WarehouseList
   * @throws ApiException if fails to make API call
   */
  public WarehouseList listWarehouses(APIListWarehousesRequest apiRequest) throws ApiException {
    return listWarehouses(apiRequest, null);
  }

  /**
   * List the organization&#39;s warehouses
   * Use this to learn where the organization receives containers and which weekdays and public-holiday calendar that site works to. A warehouse exists so delivery and collect-by dates skip the days nobody is there. Today there is one per organization, but this is a list. Archived (retired) warehouses are left out unless &#x60;include_archived&#x3D;true&#x60;. Newest first, keyset paged. Opening hours are not recorded, only the weekdays in &#x60;open_days&#x60;.
   * @param apiRequest {@link APIListWarehousesRequest}
   * @param headers Optional headers to include in the request
   * @return WarehouseList
   * @throws ApiException if fails to make API call
   */
  public WarehouseList listWarehouses(APIListWarehousesRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String includeArchived = apiRequest.includeArchived();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listWarehouses(trackberryVersion, includeArchived, limit, startingAfter, headers);
  }

  /**
   * List the organization&#39;s warehouses
   * Use this to learn where the organization receives containers and which weekdays and public-holiday calendar that site works to. A warehouse exists so delivery and collect-by dates skip the days nobody is there. Today there is one per organization, but this is a list. Archived (retired) warehouses are left out unless &#x60;include_archived&#x3D;true&#x60;. Newest first, keyset paged. Opening hours are not recorded, only the weekdays in &#x60;open_days&#x60;.
   * @param apiRequest {@link APIListWarehousesRequest}
   * @return ApiResponse&lt;WarehouseList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseList> listWarehousesWithHttpInfo(APIListWarehousesRequest apiRequest) throws ApiException {
    return listWarehousesWithHttpInfo(apiRequest, null);
  }

  /**
   * List the organization&#39;s warehouses
   * Use this to learn where the organization receives containers and which weekdays and public-holiday calendar that site works to. A warehouse exists so delivery and collect-by dates skip the days nobody is there. Today there is one per organization, but this is a list. Archived (retired) warehouses are left out unless &#x60;include_archived&#x3D;true&#x60;. Newest first, keyset paged. Opening hours are not recorded, only the weekdays in &#x60;open_days&#x60;.
   * @param apiRequest {@link APIListWarehousesRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseList> listWarehousesWithHttpInfo(APIListWarehousesRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String includeArchived = apiRequest.includeArchived();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listWarehousesWithHttpInfo(trackberryVersion, includeArchived, limit, startingAfter, headers);
  }

  /**
   * List the organization&#39;s warehouses
   * Use this to learn where the organization receives containers and which weekdays and public-holiday calendar that site works to. A warehouse exists so delivery and collect-by dates skip the days nobody is there. Today there is one per organization, but this is a list. Archived (retired) warehouses are left out unless &#x60;include_archived&#x3D;true&#x60;. Newest first, keyset paged. Opening hours are not recorded, only the weekdays in &#x60;open_days&#x60;.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param includeArchived &#x60;true&#x60; to list archived warehouses too. Defaults to &#x60;false&#x60;. Anything but &#x60;true&#x60; or &#x60;false&#x60; is a 400. (optional, default to false)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last warehouse of the previous page. Must start with &#x60;whs_&#x60;; anything else is a 400. (optional)
   * @return WarehouseList
   * @throws ApiException if fails to make API call
   */
  public WarehouseList listWarehouses(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String includeArchived, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listWarehouses(trackberryVersion, includeArchived, limit, startingAfter, null);
  }

  /**
   * List the organization&#39;s warehouses
   * Use this to learn where the organization receives containers and which weekdays and public-holiday calendar that site works to. A warehouse exists so delivery and collect-by dates skip the days nobody is there. Today there is one per organization, but this is a list. Archived (retired) warehouses are left out unless &#x60;include_archived&#x3D;true&#x60;. Newest first, keyset paged. Opening hours are not recorded, only the weekdays in &#x60;open_days&#x60;.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param includeArchived &#x60;true&#x60; to list archived warehouses too. Defaults to &#x60;false&#x60;. Anything but &#x60;true&#x60; or &#x60;false&#x60; is a 400. (optional, default to false)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last warehouse of the previous page. Must start with &#x60;whs_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return WarehouseList
   * @throws ApiException if fails to make API call
   */
  public WarehouseList listWarehouses(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String includeArchived, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<WarehouseList> localVarResponse = listWarehousesWithHttpInfo(trackberryVersion, includeArchived, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List the organization&#39;s warehouses
   * Use this to learn where the organization receives containers and which weekdays and public-holiday calendar that site works to. A warehouse exists so delivery and collect-by dates skip the days nobody is there. Today there is one per organization, but this is a list. Archived (retired) warehouses are left out unless &#x60;include_archived&#x3D;true&#x60;. Newest first, keyset paged. Opening hours are not recorded, only the weekdays in &#x60;open_days&#x60;.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param includeArchived &#x60;true&#x60; to list archived warehouses too. Defaults to &#x60;false&#x60;. Anything but &#x60;true&#x60; or &#x60;false&#x60; is a 400. (optional, default to false)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last warehouse of the previous page. Must start with &#x60;whs_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;WarehouseList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseList> listWarehousesWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String includeArchived, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listWarehousesWithHttpInfo(trackberryVersion, includeArchived, limit, startingAfter, null);
  }

  /**
   * List the organization&#39;s warehouses
   * Use this to learn where the organization receives containers and which weekdays and public-holiday calendar that site works to. A warehouse exists so delivery and collect-by dates skip the days nobody is there. Today there is one per organization, but this is a list. Archived (retired) warehouses are left out unless &#x60;include_archived&#x3D;true&#x60;. Newest first, keyset paged. Opening hours are not recorded, only the weekdays in &#x60;open_days&#x60;.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param includeArchived &#x60;true&#x60; to list archived warehouses too. Defaults to &#x60;false&#x60;. Anything but &#x60;true&#x60; or &#x60;false&#x60; is a 400. (optional, default to false)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last warehouse of the previous page. Must start with &#x60;whs_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WarehouseList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WarehouseList> listWarehousesWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String includeArchived, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listWarehousesRequestBuilder(trackberryVersion, includeArchived, limit, startingAfter, headers);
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
          throw getApiException("listWarehouses", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WarehouseList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WarehouseList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WarehouseList>() {});
        

        return new ApiResponse<WarehouseList>(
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

  private HttpRequest.Builder listWarehousesRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String includeArchived, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/warehouses";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "include_archived";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("include_archived", includeArchived));
    localVarQueryParameterBaseName = "limit";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("limit", limit));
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


  public static final class APIListWarehousesRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String includeArchived; // &#x60;true&#x60; to list archived warehouses too. Defaults to &#x60;false&#x60;. Anything but &#x60;true&#x60; or &#x60;false&#x60; is a 400. (optional, default to false)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last warehouse of the previous page. Must start with &#x60;whs_&#x60;; anything else is a 400. (optional)

    private APIListWarehousesRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.includeArchived = builder.includeArchived;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String includeArchived() {
      return includeArchived;
    }
    @jakarta.annotation.Nullable
    public Integer limit() {
      return limit;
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
      private String includeArchived;
      private Integer limit;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder includeArchived(@jakarta.annotation.Nullable String includeArchived) {
        this.includeArchived = includeArchived;
        return this;
      }
      public Builder limit(@jakarta.annotation.Nullable Integer limit) {
        this.limit = limit;
        return this;
      }
      public Builder startingAfter(@jakarta.annotation.Nullable String startingAfter) {
        this.startingAfter = startingAfter;
        return this;
      }
      public APIListWarehousesRequest build() {
        return new APIListWarehousesRequest(this);
      }
    }
  }

}
