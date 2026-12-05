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

import com.trackberry.client.model.Error;
import com.trackberry.client.model.ListFeedEvents200Response;
import com.trackberry.client.model.ListFeedKpis200Response;
import com.trackberry.client.model.ListFeedShipments200Response;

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
public class BiFeedsApi {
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

  public BiFeedsApi() {
    this(Configuration.getDefaultApiClient());
  }

  public BiFeedsApi(ApiClient apiClient) {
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
   * Download tracking events (milestones) as one flat table
   * Use this to analyze milestones across shipments: dwell time between discharge and gate out, port-to-port legs, on-time rates by event. One row per tracking event, with its shipment id and reference so it joins to the shipments feed. Only the last 90 days of events by default; pass &#x60;from&#x60; for more. Not paged: streamed in one response. Append &#x60;.csv&#x60; or &#x60;.json&#x60;.
   * @param apiRequest {@link APIListFeedEventsRequest}
   * @return ListFeedEvents200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedEvents200Response listFeedEvents(APIListFeedEventsRequest apiRequest) throws ApiException {
    return listFeedEvents(apiRequest, null);
  }

  /**
   * Download tracking events (milestones) as one flat table
   * Use this to analyze milestones across shipments: dwell time between discharge and gate out, port-to-port legs, on-time rates by event. One row per tracking event, with its shipment id and reference so it joins to the shipments feed. Only the last 90 days of events by default; pass &#x60;from&#x60; for more. Not paged: streamed in one response. Append &#x60;.csv&#x60; or &#x60;.json&#x60;.
   * @param apiRequest {@link APIListFeedEventsRequest}
   * @param headers Optional headers to include in the request
   * @return ListFeedEvents200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedEvents200Response listFeedEvents(APIListFeedEventsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String from = apiRequest.from();
    @jakarta.annotation.Nullable
    String to = apiRequest.to();
    return listFeedEvents(trackberryVersion, from, to, headers);
  }

  /**
   * Download tracking events (milestones) as one flat table
   * Use this to analyze milestones across shipments: dwell time between discharge and gate out, port-to-port legs, on-time rates by event. One row per tracking event, with its shipment id and reference so it joins to the shipments feed. Only the last 90 days of events by default; pass &#x60;from&#x60; for more. Not paged: streamed in one response. Append &#x60;.csv&#x60; or &#x60;.json&#x60;.
   * @param apiRequest {@link APIListFeedEventsRequest}
   * @return ApiResponse&lt;ListFeedEvents200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedEvents200Response> listFeedEventsWithHttpInfo(APIListFeedEventsRequest apiRequest) throws ApiException {
    return listFeedEventsWithHttpInfo(apiRequest, null);
  }

  /**
   * Download tracking events (milestones) as one flat table
   * Use this to analyze milestones across shipments: dwell time between discharge and gate out, port-to-port legs, on-time rates by event. One row per tracking event, with its shipment id and reference so it joins to the shipments feed. Only the last 90 days of events by default; pass &#x60;from&#x60; for more. Not paged: streamed in one response. Append &#x60;.csv&#x60; or &#x60;.json&#x60;.
   * @param apiRequest {@link APIListFeedEventsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ListFeedEvents200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedEvents200Response> listFeedEventsWithHttpInfo(APIListFeedEventsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String from = apiRequest.from();
    String to = apiRequest.to();
    return listFeedEventsWithHttpInfo(trackberryVersion, from, to, headers);
  }

  /**
   * Download tracking events (milestones) as one flat table
   * Use this to analyze milestones across shipments: dwell time between discharge and gate out, port-to-port legs, on-time rates by event. One row per tracking event, with its shipment id and reference so it joins to the shipments feed. Only the last 90 days of events by default; pass &#x60;from&#x60; for more. Not paged: streamed in one response. Append &#x60;.csv&#x60; or &#x60;.json&#x60;.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only events that happened or are expected at or after this ISO 8601 date or date-time. Defaults to 90 days ago (no lower bound when only &#x60;to&#x60; is given), so the table stays a size a refresh can finish; pass an earlier date for history. Events with no time are never returned. (optional)
   * @param to Only events at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
   * @return ListFeedEvents200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedEvents200Response listFeedEvents(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to) throws ApiException {
    return listFeedEvents(trackberryVersion, from, to, null);
  }

  /**
   * Download tracking events (milestones) as one flat table
   * Use this to analyze milestones across shipments: dwell time between discharge and gate out, port-to-port legs, on-time rates by event. One row per tracking event, with its shipment id and reference so it joins to the shipments feed. Only the last 90 days of events by default; pass &#x60;from&#x60; for more. Not paged: streamed in one response. Append &#x60;.csv&#x60; or &#x60;.json&#x60;.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only events that happened or are expected at or after this ISO 8601 date or date-time. Defaults to 90 days ago (no lower bound when only &#x60;to&#x60; is given), so the table stays a size a refresh can finish; pass an earlier date for history. Events with no time are never returned. (optional)
   * @param to Only events at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
   * @param headers Optional headers to include in the request
   * @return ListFeedEvents200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedEvents200Response listFeedEvents(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to, Map<String, String> headers) throws ApiException {
    ApiResponse<ListFeedEvents200Response> localVarResponse = listFeedEventsWithHttpInfo(trackberryVersion, from, to, headers);
    return localVarResponse.getData();
  }

  /**
   * Download tracking events (milestones) as one flat table
   * Use this to analyze milestones across shipments: dwell time between discharge and gate out, port-to-port legs, on-time rates by event. One row per tracking event, with its shipment id and reference so it joins to the shipments feed. Only the last 90 days of events by default; pass &#x60;from&#x60; for more. Not paged: streamed in one response. Append &#x60;.csv&#x60; or &#x60;.json&#x60;.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only events that happened or are expected at or after this ISO 8601 date or date-time. Defaults to 90 days ago (no lower bound when only &#x60;to&#x60; is given), so the table stays a size a refresh can finish; pass an earlier date for history. Events with no time are never returned. (optional)
   * @param to Only events at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
   * @return ApiResponse&lt;ListFeedEvents200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedEvents200Response> listFeedEventsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to) throws ApiException {
    return listFeedEventsWithHttpInfo(trackberryVersion, from, to, null);
  }

  /**
   * Download tracking events (milestones) as one flat table
   * Use this to analyze milestones across shipments: dwell time between discharge and gate out, port-to-port legs, on-time rates by event. One row per tracking event, with its shipment id and reference so it joins to the shipments feed. Only the last 90 days of events by default; pass &#x60;from&#x60; for more. Not paged: streamed in one response. Append &#x60;.csv&#x60; or &#x60;.json&#x60;.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only events that happened or are expected at or after this ISO 8601 date or date-time. Defaults to 90 days ago (no lower bound when only &#x60;to&#x60; is given), so the table stays a size a refresh can finish; pass an earlier date for history. Events with no time are never returned. (optional)
   * @param to Only events at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ListFeedEvents200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedEvents200Response> listFeedEventsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listFeedEventsRequestBuilder(trackberryVersion, from, to, headers);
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
          throw getApiException("listFeedEvents", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ListFeedEvents200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ListFeedEvents200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ListFeedEvents200Response>() {});
        

        return new ApiResponse<ListFeedEvents200Response>(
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

  private HttpRequest.Builder listFeedEventsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/feed/events";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "from";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("from", from));
    localVarQueryParameterBaseName = "to";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("to", to));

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
    localVarRequestBuilder.header("Accept", "application/json, text/csv");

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


  public static final class APIListFeedEventsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String from; // Only events that happened or are expected at or after this ISO 8601 date or date-time. Defaults to 90 days ago (no lower bound when only &#x60;to&#x60; is given), so the table stays a size a refresh can finish; pass an earlier date for history. Events with no time are never returned. (optional)
    @jakarta.annotation.Nullable
    private String to; // Only events at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)

    private APIListFeedEventsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.from = builder.from;
      this.to = builder.to;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String from() {
      return from;
    }
    @jakarta.annotation.Nullable
    public String to() {
      return to;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String trackberryVersion;
      private String from;
      private String to;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder from(@jakarta.annotation.Nullable String from) {
        this.from = from;
        return this;
      }
      public Builder to(@jakarta.annotation.Nullable String to) {
        this.to = to;
        return this;
      }
      public APIListFeedEventsRequest build() {
        return new APIListFeedEventsRequest(this);
      }
    }
  }

  /**
   * Download the statistics page&#39;s KPIs as rows of metric, period, dimension and value
   * Use this to chart the same KPIs the Statistics page shows, without rebuilding them: shipments per month, by carrier, lane and country, arrival punctuality, port dwell percentiles, on-time percentage, CO2 and produce. Metrics, with the dimension each one uses: &#x60;shipments_created&#x60; (monthly, &#x60;transport_type&#x60;: ocean or air); &#x60;shipments_by_carrier&#x60; (&#x60;carrier&#x60;), &#x60;shipments_by_lane&#x60; (&#x60;lane&#x60;), &#x60;shipments_by_origin_country&#x60; and &#x60;shipments_by_destination_country&#x60; (the country): shipments in the window; &#x60;arrivals_on_time&#x60;, &#x60;arrivals_late_up_to_5_days&#x60; and &#x60;arrivals_late_over_5_days&#x60; (by &#x60;carrier&#x60; and by &#x60;lane&#x60;): arrivals against the original ETA; &#x60;port_dwell_median_days&#x60;, &#x60;port_dwell_p10_days&#x60;, &#x60;port_dwell_p90_days&#x60;, &#x60;port_dwell_q1_days&#x60;, &#x60;port_dwell_q3_days&#x60; and &#x60;port_dwell_containers&#x60; (&#x60;destination_port&#x60;): days containers sit in the destination port; &#x60;on_time_arrival_pct&#x60; and &#x60;arrivals_measured&#x60; (monthly, no dimension); &#x60;co2_tonnes&#x60; (monthly, no dimension); &#x60;shipments_by_produce&#x60; (monthly, &#x60;produce&#x60;); &#x60;shipments_by_supplier&#x60; (monthly, &#x60;supplier&#x60;); &#x60;incidents&#x60; (monthly, &#x60;incident_type&#x60;: delay, rollover, free_time_breach, document_error or customs_hold, unit &#x60;incidents&#x60;); and for each of &#x60;carrier&#x60;, &#x60;forwarder&#x60; and &#x60;supplier&#x60;, over the window, &#x60;incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;incidents&#x60;), &#x60;shipments_with_incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;shipments&#x60;) and &#x60;incident_rate_by_&lt;dimension&gt;&#x60; (unit &#x60;per_100_shipments&#x60;). Incidents are derived from delays, rollovers, free time breaches, document corrections and customs holds, counted in the month their shipment was created. Ranked metrics keep their top entries as the page does (10 carriers, 10 lanes, 10 ports, 8 produce, 8 suppliers, 10 carriers, forwarders and suppliers by incidents); use the shipments feed for the full list. Append &#x60;.csv&#x60; or &#x60;.json&#x60;. Every period is the month a shipment was created in, not the month it sailed or arrived, and the figures include archived and orphaned shipments, exactly as the Statistics page does.
   * @param apiRequest {@link APIListFeedKpisRequest}
   * @return ListFeedKpis200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedKpis200Response listFeedKpis(APIListFeedKpisRequest apiRequest) throws ApiException {
    return listFeedKpis(apiRequest, null);
  }

  /**
   * Download the statistics page&#39;s KPIs as rows of metric, period, dimension and value
   * Use this to chart the same KPIs the Statistics page shows, without rebuilding them: shipments per month, by carrier, lane and country, arrival punctuality, port dwell percentiles, on-time percentage, CO2 and produce. Metrics, with the dimension each one uses: &#x60;shipments_created&#x60; (monthly, &#x60;transport_type&#x60;: ocean or air); &#x60;shipments_by_carrier&#x60; (&#x60;carrier&#x60;), &#x60;shipments_by_lane&#x60; (&#x60;lane&#x60;), &#x60;shipments_by_origin_country&#x60; and &#x60;shipments_by_destination_country&#x60; (the country): shipments in the window; &#x60;arrivals_on_time&#x60;, &#x60;arrivals_late_up_to_5_days&#x60; and &#x60;arrivals_late_over_5_days&#x60; (by &#x60;carrier&#x60; and by &#x60;lane&#x60;): arrivals against the original ETA; &#x60;port_dwell_median_days&#x60;, &#x60;port_dwell_p10_days&#x60;, &#x60;port_dwell_p90_days&#x60;, &#x60;port_dwell_q1_days&#x60;, &#x60;port_dwell_q3_days&#x60; and &#x60;port_dwell_containers&#x60; (&#x60;destination_port&#x60;): days containers sit in the destination port; &#x60;on_time_arrival_pct&#x60; and &#x60;arrivals_measured&#x60; (monthly, no dimension); &#x60;co2_tonnes&#x60; (monthly, no dimension); &#x60;shipments_by_produce&#x60; (monthly, &#x60;produce&#x60;); &#x60;shipments_by_supplier&#x60; (monthly, &#x60;supplier&#x60;); &#x60;incidents&#x60; (monthly, &#x60;incident_type&#x60;: delay, rollover, free_time_breach, document_error or customs_hold, unit &#x60;incidents&#x60;); and for each of &#x60;carrier&#x60;, &#x60;forwarder&#x60; and &#x60;supplier&#x60;, over the window, &#x60;incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;incidents&#x60;), &#x60;shipments_with_incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;shipments&#x60;) and &#x60;incident_rate_by_&lt;dimension&gt;&#x60; (unit &#x60;per_100_shipments&#x60;). Incidents are derived from delays, rollovers, free time breaches, document corrections and customs holds, counted in the month their shipment was created. Ranked metrics keep their top entries as the page does (10 carriers, 10 lanes, 10 ports, 8 produce, 8 suppliers, 10 carriers, forwarders and suppliers by incidents); use the shipments feed for the full list. Append &#x60;.csv&#x60; or &#x60;.json&#x60;. Every period is the month a shipment was created in, not the month it sailed or arrived, and the figures include archived and orphaned shipments, exactly as the Statistics page does.
   * @param apiRequest {@link APIListFeedKpisRequest}
   * @param headers Optional headers to include in the request
   * @return ListFeedKpis200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedKpis200Response listFeedKpis(APIListFeedKpisRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String from = apiRequest.from();
    return listFeedKpis(trackberryVersion, from, headers);
  }

  /**
   * Download the statistics page&#39;s KPIs as rows of metric, period, dimension and value
   * Use this to chart the same KPIs the Statistics page shows, without rebuilding them: shipments per month, by carrier, lane and country, arrival punctuality, port dwell percentiles, on-time percentage, CO2 and produce. Metrics, with the dimension each one uses: &#x60;shipments_created&#x60; (monthly, &#x60;transport_type&#x60;: ocean or air); &#x60;shipments_by_carrier&#x60; (&#x60;carrier&#x60;), &#x60;shipments_by_lane&#x60; (&#x60;lane&#x60;), &#x60;shipments_by_origin_country&#x60; and &#x60;shipments_by_destination_country&#x60; (the country): shipments in the window; &#x60;arrivals_on_time&#x60;, &#x60;arrivals_late_up_to_5_days&#x60; and &#x60;arrivals_late_over_5_days&#x60; (by &#x60;carrier&#x60; and by &#x60;lane&#x60;): arrivals against the original ETA; &#x60;port_dwell_median_days&#x60;, &#x60;port_dwell_p10_days&#x60;, &#x60;port_dwell_p90_days&#x60;, &#x60;port_dwell_q1_days&#x60;, &#x60;port_dwell_q3_days&#x60; and &#x60;port_dwell_containers&#x60; (&#x60;destination_port&#x60;): days containers sit in the destination port; &#x60;on_time_arrival_pct&#x60; and &#x60;arrivals_measured&#x60; (monthly, no dimension); &#x60;co2_tonnes&#x60; (monthly, no dimension); &#x60;shipments_by_produce&#x60; (monthly, &#x60;produce&#x60;); &#x60;shipments_by_supplier&#x60; (monthly, &#x60;supplier&#x60;); &#x60;incidents&#x60; (monthly, &#x60;incident_type&#x60;: delay, rollover, free_time_breach, document_error or customs_hold, unit &#x60;incidents&#x60;); and for each of &#x60;carrier&#x60;, &#x60;forwarder&#x60; and &#x60;supplier&#x60;, over the window, &#x60;incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;incidents&#x60;), &#x60;shipments_with_incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;shipments&#x60;) and &#x60;incident_rate_by_&lt;dimension&gt;&#x60; (unit &#x60;per_100_shipments&#x60;). Incidents are derived from delays, rollovers, free time breaches, document corrections and customs holds, counted in the month their shipment was created. Ranked metrics keep their top entries as the page does (10 carriers, 10 lanes, 10 ports, 8 produce, 8 suppliers, 10 carriers, forwarders and suppliers by incidents); use the shipments feed for the full list. Append &#x60;.csv&#x60; or &#x60;.json&#x60;. Every period is the month a shipment was created in, not the month it sailed or arrived, and the figures include archived and orphaned shipments, exactly as the Statistics page does.
   * @param apiRequest {@link APIListFeedKpisRequest}
   * @return ApiResponse&lt;ListFeedKpis200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedKpis200Response> listFeedKpisWithHttpInfo(APIListFeedKpisRequest apiRequest) throws ApiException {
    return listFeedKpisWithHttpInfo(apiRequest, null);
  }

  /**
   * Download the statistics page&#39;s KPIs as rows of metric, period, dimension and value
   * Use this to chart the same KPIs the Statistics page shows, without rebuilding them: shipments per month, by carrier, lane and country, arrival punctuality, port dwell percentiles, on-time percentage, CO2 and produce. Metrics, with the dimension each one uses: &#x60;shipments_created&#x60; (monthly, &#x60;transport_type&#x60;: ocean or air); &#x60;shipments_by_carrier&#x60; (&#x60;carrier&#x60;), &#x60;shipments_by_lane&#x60; (&#x60;lane&#x60;), &#x60;shipments_by_origin_country&#x60; and &#x60;shipments_by_destination_country&#x60; (the country): shipments in the window; &#x60;arrivals_on_time&#x60;, &#x60;arrivals_late_up_to_5_days&#x60; and &#x60;arrivals_late_over_5_days&#x60; (by &#x60;carrier&#x60; and by &#x60;lane&#x60;): arrivals against the original ETA; &#x60;port_dwell_median_days&#x60;, &#x60;port_dwell_p10_days&#x60;, &#x60;port_dwell_p90_days&#x60;, &#x60;port_dwell_q1_days&#x60;, &#x60;port_dwell_q3_days&#x60; and &#x60;port_dwell_containers&#x60; (&#x60;destination_port&#x60;): days containers sit in the destination port; &#x60;on_time_arrival_pct&#x60; and &#x60;arrivals_measured&#x60; (monthly, no dimension); &#x60;co2_tonnes&#x60; (monthly, no dimension); &#x60;shipments_by_produce&#x60; (monthly, &#x60;produce&#x60;); &#x60;shipments_by_supplier&#x60; (monthly, &#x60;supplier&#x60;); &#x60;incidents&#x60; (monthly, &#x60;incident_type&#x60;: delay, rollover, free_time_breach, document_error or customs_hold, unit &#x60;incidents&#x60;); and for each of &#x60;carrier&#x60;, &#x60;forwarder&#x60; and &#x60;supplier&#x60;, over the window, &#x60;incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;incidents&#x60;), &#x60;shipments_with_incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;shipments&#x60;) and &#x60;incident_rate_by_&lt;dimension&gt;&#x60; (unit &#x60;per_100_shipments&#x60;). Incidents are derived from delays, rollovers, free time breaches, document corrections and customs holds, counted in the month their shipment was created. Ranked metrics keep their top entries as the page does (10 carriers, 10 lanes, 10 ports, 8 produce, 8 suppliers, 10 carriers, forwarders and suppliers by incidents); use the shipments feed for the full list. Append &#x60;.csv&#x60; or &#x60;.json&#x60;. Every period is the month a shipment was created in, not the month it sailed or arrived, and the figures include archived and orphaned shipments, exactly as the Statistics page does.
   * @param apiRequest {@link APIListFeedKpisRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ListFeedKpis200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedKpis200Response> listFeedKpisWithHttpInfo(APIListFeedKpisRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String from = apiRequest.from();
    return listFeedKpisWithHttpInfo(trackberryVersion, from, headers);
  }

  /**
   * Download the statistics page&#39;s KPIs as rows of metric, period, dimension and value
   * Use this to chart the same KPIs the Statistics page shows, without rebuilding them: shipments per month, by carrier, lane and country, arrival punctuality, port dwell percentiles, on-time percentage, CO2 and produce. Metrics, with the dimension each one uses: &#x60;shipments_created&#x60; (monthly, &#x60;transport_type&#x60;: ocean or air); &#x60;shipments_by_carrier&#x60; (&#x60;carrier&#x60;), &#x60;shipments_by_lane&#x60; (&#x60;lane&#x60;), &#x60;shipments_by_origin_country&#x60; and &#x60;shipments_by_destination_country&#x60; (the country): shipments in the window; &#x60;arrivals_on_time&#x60;, &#x60;arrivals_late_up_to_5_days&#x60; and &#x60;arrivals_late_over_5_days&#x60; (by &#x60;carrier&#x60; and by &#x60;lane&#x60;): arrivals against the original ETA; &#x60;port_dwell_median_days&#x60;, &#x60;port_dwell_p10_days&#x60;, &#x60;port_dwell_p90_days&#x60;, &#x60;port_dwell_q1_days&#x60;, &#x60;port_dwell_q3_days&#x60; and &#x60;port_dwell_containers&#x60; (&#x60;destination_port&#x60;): days containers sit in the destination port; &#x60;on_time_arrival_pct&#x60; and &#x60;arrivals_measured&#x60; (monthly, no dimension); &#x60;co2_tonnes&#x60; (monthly, no dimension); &#x60;shipments_by_produce&#x60; (monthly, &#x60;produce&#x60;); &#x60;shipments_by_supplier&#x60; (monthly, &#x60;supplier&#x60;); &#x60;incidents&#x60; (monthly, &#x60;incident_type&#x60;: delay, rollover, free_time_breach, document_error or customs_hold, unit &#x60;incidents&#x60;); and for each of &#x60;carrier&#x60;, &#x60;forwarder&#x60; and &#x60;supplier&#x60;, over the window, &#x60;incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;incidents&#x60;), &#x60;shipments_with_incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;shipments&#x60;) and &#x60;incident_rate_by_&lt;dimension&gt;&#x60; (unit &#x60;per_100_shipments&#x60;). Incidents are derived from delays, rollovers, free time breaches, document corrections and customs holds, counted in the month their shipment was created. Ranked metrics keep their top entries as the page does (10 carriers, 10 lanes, 10 ports, 8 produce, 8 suppliers, 10 carriers, forwarders and suppliers by incidents); use the shipments feed for the full list. Append &#x60;.csv&#x60; or &#x60;.json&#x60;. Every period is the month a shipment was created in, not the month it sailed or arrived, and the figures include archived and orphaned shipments, exactly as the Statistics page does.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from The first month to report, as an ISO 8601 date; it is moved to the first day of its month, as the statistics page does. Defaults to the first day of the month eleven months ago, which is twelve calendar months including the current one. At most 24 months back; an earlier date is a 400. (optional)
   * @return ListFeedKpis200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedKpis200Response listFeedKpis(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from) throws ApiException {
    return listFeedKpis(trackberryVersion, from, null);
  }

  /**
   * Download the statistics page&#39;s KPIs as rows of metric, period, dimension and value
   * Use this to chart the same KPIs the Statistics page shows, without rebuilding them: shipments per month, by carrier, lane and country, arrival punctuality, port dwell percentiles, on-time percentage, CO2 and produce. Metrics, with the dimension each one uses: &#x60;shipments_created&#x60; (monthly, &#x60;transport_type&#x60;: ocean or air); &#x60;shipments_by_carrier&#x60; (&#x60;carrier&#x60;), &#x60;shipments_by_lane&#x60; (&#x60;lane&#x60;), &#x60;shipments_by_origin_country&#x60; and &#x60;shipments_by_destination_country&#x60; (the country): shipments in the window; &#x60;arrivals_on_time&#x60;, &#x60;arrivals_late_up_to_5_days&#x60; and &#x60;arrivals_late_over_5_days&#x60; (by &#x60;carrier&#x60; and by &#x60;lane&#x60;): arrivals against the original ETA; &#x60;port_dwell_median_days&#x60;, &#x60;port_dwell_p10_days&#x60;, &#x60;port_dwell_p90_days&#x60;, &#x60;port_dwell_q1_days&#x60;, &#x60;port_dwell_q3_days&#x60; and &#x60;port_dwell_containers&#x60; (&#x60;destination_port&#x60;): days containers sit in the destination port; &#x60;on_time_arrival_pct&#x60; and &#x60;arrivals_measured&#x60; (monthly, no dimension); &#x60;co2_tonnes&#x60; (monthly, no dimension); &#x60;shipments_by_produce&#x60; (monthly, &#x60;produce&#x60;); &#x60;shipments_by_supplier&#x60; (monthly, &#x60;supplier&#x60;); &#x60;incidents&#x60; (monthly, &#x60;incident_type&#x60;: delay, rollover, free_time_breach, document_error or customs_hold, unit &#x60;incidents&#x60;); and for each of &#x60;carrier&#x60;, &#x60;forwarder&#x60; and &#x60;supplier&#x60;, over the window, &#x60;incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;incidents&#x60;), &#x60;shipments_with_incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;shipments&#x60;) and &#x60;incident_rate_by_&lt;dimension&gt;&#x60; (unit &#x60;per_100_shipments&#x60;). Incidents are derived from delays, rollovers, free time breaches, document corrections and customs holds, counted in the month their shipment was created. Ranked metrics keep their top entries as the page does (10 carriers, 10 lanes, 10 ports, 8 produce, 8 suppliers, 10 carriers, forwarders and suppliers by incidents); use the shipments feed for the full list. Append &#x60;.csv&#x60; or &#x60;.json&#x60;. Every period is the month a shipment was created in, not the month it sailed or arrived, and the figures include archived and orphaned shipments, exactly as the Statistics page does.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from The first month to report, as an ISO 8601 date; it is moved to the first day of its month, as the statistics page does. Defaults to the first day of the month eleven months ago, which is twelve calendar months including the current one. At most 24 months back; an earlier date is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ListFeedKpis200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedKpis200Response listFeedKpis(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, Map<String, String> headers) throws ApiException {
    ApiResponse<ListFeedKpis200Response> localVarResponse = listFeedKpisWithHttpInfo(trackberryVersion, from, headers);
    return localVarResponse.getData();
  }

  /**
   * Download the statistics page&#39;s KPIs as rows of metric, period, dimension and value
   * Use this to chart the same KPIs the Statistics page shows, without rebuilding them: shipments per month, by carrier, lane and country, arrival punctuality, port dwell percentiles, on-time percentage, CO2 and produce. Metrics, with the dimension each one uses: &#x60;shipments_created&#x60; (monthly, &#x60;transport_type&#x60;: ocean or air); &#x60;shipments_by_carrier&#x60; (&#x60;carrier&#x60;), &#x60;shipments_by_lane&#x60; (&#x60;lane&#x60;), &#x60;shipments_by_origin_country&#x60; and &#x60;shipments_by_destination_country&#x60; (the country): shipments in the window; &#x60;arrivals_on_time&#x60;, &#x60;arrivals_late_up_to_5_days&#x60; and &#x60;arrivals_late_over_5_days&#x60; (by &#x60;carrier&#x60; and by &#x60;lane&#x60;): arrivals against the original ETA; &#x60;port_dwell_median_days&#x60;, &#x60;port_dwell_p10_days&#x60;, &#x60;port_dwell_p90_days&#x60;, &#x60;port_dwell_q1_days&#x60;, &#x60;port_dwell_q3_days&#x60; and &#x60;port_dwell_containers&#x60; (&#x60;destination_port&#x60;): days containers sit in the destination port; &#x60;on_time_arrival_pct&#x60; and &#x60;arrivals_measured&#x60; (monthly, no dimension); &#x60;co2_tonnes&#x60; (monthly, no dimension); &#x60;shipments_by_produce&#x60; (monthly, &#x60;produce&#x60;); &#x60;shipments_by_supplier&#x60; (monthly, &#x60;supplier&#x60;); &#x60;incidents&#x60; (monthly, &#x60;incident_type&#x60;: delay, rollover, free_time_breach, document_error or customs_hold, unit &#x60;incidents&#x60;); and for each of &#x60;carrier&#x60;, &#x60;forwarder&#x60; and &#x60;supplier&#x60;, over the window, &#x60;incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;incidents&#x60;), &#x60;shipments_with_incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;shipments&#x60;) and &#x60;incident_rate_by_&lt;dimension&gt;&#x60; (unit &#x60;per_100_shipments&#x60;). Incidents are derived from delays, rollovers, free time breaches, document corrections and customs holds, counted in the month their shipment was created. Ranked metrics keep their top entries as the page does (10 carriers, 10 lanes, 10 ports, 8 produce, 8 suppliers, 10 carriers, forwarders and suppliers by incidents); use the shipments feed for the full list. Append &#x60;.csv&#x60; or &#x60;.json&#x60;. Every period is the month a shipment was created in, not the month it sailed or arrived, and the figures include archived and orphaned shipments, exactly as the Statistics page does.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from The first month to report, as an ISO 8601 date; it is moved to the first day of its month, as the statistics page does. Defaults to the first day of the month eleven months ago, which is twelve calendar months including the current one. At most 24 months back; an earlier date is a 400. (optional)
   * @return ApiResponse&lt;ListFeedKpis200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedKpis200Response> listFeedKpisWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from) throws ApiException {
    return listFeedKpisWithHttpInfo(trackberryVersion, from, null);
  }

  /**
   * Download the statistics page&#39;s KPIs as rows of metric, period, dimension and value
   * Use this to chart the same KPIs the Statistics page shows, without rebuilding them: shipments per month, by carrier, lane and country, arrival punctuality, port dwell percentiles, on-time percentage, CO2 and produce. Metrics, with the dimension each one uses: &#x60;shipments_created&#x60; (monthly, &#x60;transport_type&#x60;: ocean or air); &#x60;shipments_by_carrier&#x60; (&#x60;carrier&#x60;), &#x60;shipments_by_lane&#x60; (&#x60;lane&#x60;), &#x60;shipments_by_origin_country&#x60; and &#x60;shipments_by_destination_country&#x60; (the country): shipments in the window; &#x60;arrivals_on_time&#x60;, &#x60;arrivals_late_up_to_5_days&#x60; and &#x60;arrivals_late_over_5_days&#x60; (by &#x60;carrier&#x60; and by &#x60;lane&#x60;): arrivals against the original ETA; &#x60;port_dwell_median_days&#x60;, &#x60;port_dwell_p10_days&#x60;, &#x60;port_dwell_p90_days&#x60;, &#x60;port_dwell_q1_days&#x60;, &#x60;port_dwell_q3_days&#x60; and &#x60;port_dwell_containers&#x60; (&#x60;destination_port&#x60;): days containers sit in the destination port; &#x60;on_time_arrival_pct&#x60; and &#x60;arrivals_measured&#x60; (monthly, no dimension); &#x60;co2_tonnes&#x60; (monthly, no dimension); &#x60;shipments_by_produce&#x60; (monthly, &#x60;produce&#x60;); &#x60;shipments_by_supplier&#x60; (monthly, &#x60;supplier&#x60;); &#x60;incidents&#x60; (monthly, &#x60;incident_type&#x60;: delay, rollover, free_time_breach, document_error or customs_hold, unit &#x60;incidents&#x60;); and for each of &#x60;carrier&#x60;, &#x60;forwarder&#x60; and &#x60;supplier&#x60;, over the window, &#x60;incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;incidents&#x60;), &#x60;shipments_with_incidents_by_&lt;dimension&gt;&#x60; (unit &#x60;shipments&#x60;) and &#x60;incident_rate_by_&lt;dimension&gt;&#x60; (unit &#x60;per_100_shipments&#x60;). Incidents are derived from delays, rollovers, free time breaches, document corrections and customs holds, counted in the month their shipment was created. Ranked metrics keep their top entries as the page does (10 carriers, 10 lanes, 10 ports, 8 produce, 8 suppliers, 10 carriers, forwarders and suppliers by incidents); use the shipments feed for the full list. Append &#x60;.csv&#x60; or &#x60;.json&#x60;. Every period is the month a shipment was created in, not the month it sailed or arrived, and the figures include archived and orphaned shipments, exactly as the Statistics page does.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from The first month to report, as an ISO 8601 date; it is moved to the first day of its month, as the statistics page does. Defaults to the first day of the month eleven months ago, which is twelve calendar months including the current one. At most 24 months back; an earlier date is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ListFeedKpis200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedKpis200Response> listFeedKpisWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listFeedKpisRequestBuilder(trackberryVersion, from, headers);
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
          throw getApiException("listFeedKpis", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ListFeedKpis200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ListFeedKpis200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ListFeedKpis200Response>() {});
        

        return new ApiResponse<ListFeedKpis200Response>(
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

  private HttpRequest.Builder listFeedKpisRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/feed/kpis";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "from";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("from", from));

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
    localVarRequestBuilder.header("Accept", "application/json, text/csv");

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


  public static final class APIListFeedKpisRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String from; // The first month to report, as an ISO 8601 date; it is moved to the first day of its month, as the statistics page does. Defaults to the first day of the month eleven months ago, which is twelve calendar months including the current one. At most 24 months back; an earlier date is a 400. (optional)

    private APIListFeedKpisRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.from = builder.from;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String from() {
      return from;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String trackberryVersion;
      private String from;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder from(@jakarta.annotation.Nullable String from) {
        this.from = from;
        return this;
      }
      public APIListFeedKpisRequest build() {
        return new APIListFeedKpisRequest(this);
      }
    }
  }

  /**
   * Download every shipment as one flat table (CSV or JSON)
   * Use this to load shipments into Power BI, Excel or another BI tool: one row per shipment with identifiers, mode, carrier, supplier, origin and destination, ports, ETD/ATD/ETA/ATA, transit and delay days, free time end, container and cargo totals, invoice value and created/archived dates. Not paged: the whole table comes back in one response, streamed. Append &#x60;.csv&#x60; for CSV or &#x60;.json&#x60; (or nothing) for JSON. Authenticated with the usual Bearer token, so a Power BI Web connector can send it as a header.
   * @param apiRequest {@link APIListFeedShipmentsRequest}
   * @return ListFeedShipments200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedShipments200Response listFeedShipments(APIListFeedShipmentsRequest apiRequest) throws ApiException {
    return listFeedShipments(apiRequest, null);
  }

  /**
   * Download every shipment as one flat table (CSV or JSON)
   * Use this to load shipments into Power BI, Excel or another BI tool: one row per shipment with identifiers, mode, carrier, supplier, origin and destination, ports, ETD/ATD/ETA/ATA, transit and delay days, free time end, container and cargo totals, invoice value and created/archived dates. Not paged: the whole table comes back in one response, streamed. Append &#x60;.csv&#x60; for CSV or &#x60;.json&#x60; (or nothing) for JSON. Authenticated with the usual Bearer token, so a Power BI Web connector can send it as a header.
   * @param apiRequest {@link APIListFeedShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ListFeedShipments200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedShipments200Response listFeedShipments(APIListFeedShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String from = apiRequest.from();
    @jakarta.annotation.Nullable
    String to = apiRequest.to();
    @jakarta.annotation.Nullable
    String status = apiRequest.status();
    @jakarta.annotation.Nullable
    String archived = apiRequest.archived();
    return listFeedShipments(trackberryVersion, from, to, status, archived, headers);
  }

  /**
   * Download every shipment as one flat table (CSV or JSON)
   * Use this to load shipments into Power BI, Excel or another BI tool: one row per shipment with identifiers, mode, carrier, supplier, origin and destination, ports, ETD/ATD/ETA/ATA, transit and delay days, free time end, container and cargo totals, invoice value and created/archived dates. Not paged: the whole table comes back in one response, streamed. Append &#x60;.csv&#x60; for CSV or &#x60;.json&#x60; (or nothing) for JSON. Authenticated with the usual Bearer token, so a Power BI Web connector can send it as a header.
   * @param apiRequest {@link APIListFeedShipmentsRequest}
   * @return ApiResponse&lt;ListFeedShipments200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedShipments200Response> listFeedShipmentsWithHttpInfo(APIListFeedShipmentsRequest apiRequest) throws ApiException {
    return listFeedShipmentsWithHttpInfo(apiRequest, null);
  }

  /**
   * Download every shipment as one flat table (CSV or JSON)
   * Use this to load shipments into Power BI, Excel or another BI tool: one row per shipment with identifiers, mode, carrier, supplier, origin and destination, ports, ETD/ATD/ETA/ATA, transit and delay days, free time end, container and cargo totals, invoice value and created/archived dates. Not paged: the whole table comes back in one response, streamed. Append &#x60;.csv&#x60; for CSV or &#x60;.json&#x60; (or nothing) for JSON. Authenticated with the usual Bearer token, so a Power BI Web connector can send it as a header.
   * @param apiRequest {@link APIListFeedShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ListFeedShipments200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedShipments200Response> listFeedShipmentsWithHttpInfo(APIListFeedShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String from = apiRequest.from();
    String to = apiRequest.to();
    String status = apiRequest.status();
    String archived = apiRequest.archived();
    return listFeedShipmentsWithHttpInfo(trackberryVersion, from, to, status, archived, headers);
  }

  /**
   * Download every shipment as one flat table (CSV or JSON)
   * Use this to load shipments into Power BI, Excel or another BI tool: one row per shipment with identifiers, mode, carrier, supplier, origin and destination, ports, ETD/ATD/ETA/ATA, transit and delay days, free time end, container and cargo totals, invoice value and created/archived dates. Not paged: the whole table comes back in one response, streamed. Append &#x60;.csv&#x60; for CSV or &#x60;.json&#x60; (or nothing) for JSON. Authenticated with the usual Bearer token, so a Power BI Web connector can send it as a header.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only shipments created at or after this ISO 8601 date or date-time (a bare date is midnight UTC). No default: every shipment is returned. (optional)
   * @param to Only shipments created at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
   * @param status Only shipments in one of these statuses, comma separated. An unknown status is a 400. (optional)
   * @param archived &#x60;any&#x60; (default) includes archived shipments, &#x60;false&#x60; leaves them out, &#x60;true&#x60; returns only them. (optional, default to any)
   * @return ListFeedShipments200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedShipments200Response listFeedShipments(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String archived) throws ApiException {
    return listFeedShipments(trackberryVersion, from, to, status, archived, null);
  }

  /**
   * Download every shipment as one flat table (CSV or JSON)
   * Use this to load shipments into Power BI, Excel or another BI tool: one row per shipment with identifiers, mode, carrier, supplier, origin and destination, ports, ETD/ATD/ETA/ATA, transit and delay days, free time end, container and cargo totals, invoice value and created/archived dates. Not paged: the whole table comes back in one response, streamed. Append &#x60;.csv&#x60; for CSV or &#x60;.json&#x60; (or nothing) for JSON. Authenticated with the usual Bearer token, so a Power BI Web connector can send it as a header.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only shipments created at or after this ISO 8601 date or date-time (a bare date is midnight UTC). No default: every shipment is returned. (optional)
   * @param to Only shipments created at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
   * @param status Only shipments in one of these statuses, comma separated. An unknown status is a 400. (optional)
   * @param archived &#x60;any&#x60; (default) includes archived shipments, &#x60;false&#x60; leaves them out, &#x60;true&#x60; returns only them. (optional, default to any)
   * @param headers Optional headers to include in the request
   * @return ListFeedShipments200Response
   * @throws ApiException if fails to make API call
   */
  public ListFeedShipments200Response listFeedShipments(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String archived, Map<String, String> headers) throws ApiException {
    ApiResponse<ListFeedShipments200Response> localVarResponse = listFeedShipmentsWithHttpInfo(trackberryVersion, from, to, status, archived, headers);
    return localVarResponse.getData();
  }

  /**
   * Download every shipment as one flat table (CSV or JSON)
   * Use this to load shipments into Power BI, Excel or another BI tool: one row per shipment with identifiers, mode, carrier, supplier, origin and destination, ports, ETD/ATD/ETA/ATA, transit and delay days, free time end, container and cargo totals, invoice value and created/archived dates. Not paged: the whole table comes back in one response, streamed. Append &#x60;.csv&#x60; for CSV or &#x60;.json&#x60; (or nothing) for JSON. Authenticated with the usual Bearer token, so a Power BI Web connector can send it as a header.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only shipments created at or after this ISO 8601 date or date-time (a bare date is midnight UTC). No default: every shipment is returned. (optional)
   * @param to Only shipments created at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
   * @param status Only shipments in one of these statuses, comma separated. An unknown status is a 400. (optional)
   * @param archived &#x60;any&#x60; (default) includes archived shipments, &#x60;false&#x60; leaves them out, &#x60;true&#x60; returns only them. (optional, default to any)
   * @return ApiResponse&lt;ListFeedShipments200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedShipments200Response> listFeedShipmentsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String archived) throws ApiException {
    return listFeedShipmentsWithHttpInfo(trackberryVersion, from, to, status, archived, null);
  }

  /**
   * Download every shipment as one flat table (CSV or JSON)
   * Use this to load shipments into Power BI, Excel or another BI tool: one row per shipment with identifiers, mode, carrier, supplier, origin and destination, ports, ETD/ATD/ETA/ATA, transit and delay days, free time end, container and cargo totals, invoice value and created/archived dates. Not paged: the whole table comes back in one response, streamed. Append &#x60;.csv&#x60; for CSV or &#x60;.json&#x60; (or nothing) for JSON. Authenticated with the usual Bearer token, so a Power BI Web connector can send it as a header.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param from Only shipments created at or after this ISO 8601 date or date-time (a bare date is midnight UTC). No default: every shipment is returned. (optional)
   * @param to Only shipments created at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
   * @param status Only shipments in one of these statuses, comma separated. An unknown status is a 400. (optional)
   * @param archived &#x60;any&#x60; (default) includes archived shipments, &#x60;false&#x60; leaves them out, &#x60;true&#x60; returns only them. (optional, default to any)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ListFeedShipments200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ListFeedShipments200Response> listFeedShipmentsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String archived, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listFeedShipmentsRequestBuilder(trackberryVersion, from, to, status, archived, headers);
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
          throw getApiException("listFeedShipments", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ListFeedShipments200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ListFeedShipments200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ListFeedShipments200Response>() {});
        

        return new ApiResponse<ListFeedShipments200Response>(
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

  private HttpRequest.Builder listFeedShipmentsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String from, @jakarta.annotation.Nullable String to, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String archived, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/feed/shipments";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "from";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("from", from));
    localVarQueryParameterBaseName = "to";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("to", to));
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("status", status));
    localVarQueryParameterBaseName = "archived";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("archived", archived));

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
    localVarRequestBuilder.header("Accept", "application/json, text/csv");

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


  public static final class APIListFeedShipmentsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String from; // Only shipments created at or after this ISO 8601 date or date-time (a bare date is midnight UTC). No default: every shipment is returned. (optional)
    @jakarta.annotation.Nullable
    private String to; // Only shipments created at or before this ISO 8601 date or date-time. A bare date includes that whole day. (optional)
    @jakarta.annotation.Nullable
    private String status; // Only shipments in one of these statuses, comma separated. An unknown status is a 400. (optional)
    @jakarta.annotation.Nullable
    private String archived; // &#x60;any&#x60; (default) includes archived shipments, &#x60;false&#x60; leaves them out, &#x60;true&#x60; returns only them. (optional, default to any)

    private APIListFeedShipmentsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.from = builder.from;
      this.to = builder.to;
      this.status = builder.status;
      this.archived = builder.archived;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String from() {
      return from;
    }
    @jakarta.annotation.Nullable
    public String to() {
      return to;
    }
    @jakarta.annotation.Nullable
    public String status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public String archived() {
      return archived;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String trackberryVersion;
      private String from;
      private String to;
      private String status;
      private String archived;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder from(@jakarta.annotation.Nullable String from) {
        this.from = from;
        return this;
      }
      public Builder to(@jakarta.annotation.Nullable String to) {
        this.to = to;
        return this;
      }
      public Builder status(@jakarta.annotation.Nullable String status) {
        this.status = status;
        return this;
      }
      public Builder archived(@jakarta.annotation.Nullable String archived) {
        this.archived = archived;
        return this;
      }
      public APIListFeedShipmentsRequest build() {
        return new APIListFeedShipmentsRequest(this);
      }
    }
  }

}
