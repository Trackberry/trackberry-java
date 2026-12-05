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

import com.trackberry.client.model.AddProductSupplierReferenceRequest;
import com.trackberry.client.model.CreateExpectedShipmentsRequest;
import com.trackberry.client.model.CreateProductRequest;
import com.trackberry.client.model.Error;
import com.trackberry.client.model.ExpectedShipment;
import com.trackberry.client.model.ExpectedShipmentList;
import com.trackberry.client.model.MatchExpectedShipmentRequest;
import com.trackberry.client.model.Product;
import com.trackberry.client.model.ProductList;
import com.trackberry.client.model.PurchaseOrderList;
import com.trackberry.client.model.UpdateExpectedShipmentRequest;
import com.trackberry.client.model.UpdateProductRequest;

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
public class ProductsAndOrdersApi {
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

  public ProductsAndOrdersApi() {
    this(Configuration.getDefaultApiClient());
  }

  public ProductsAndOrdersApi(ApiClient apiClient) {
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
   * Accept a suggested match for an expected container
   * Use this when the user agrees that a shipment Trackberry suggested (see &#x60;suggestions&#x60; on the container) is the expected container. It matches the container to that shipment, as &#x60;match_expected_shipment&#x60; does. The suggestions of a container go when it is matched, so accepting twice is a 404 the second time. A suggestion somebody set aside is a 400 &#x60;suggestion_dismissed&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, made through the API.
   * @param apiRequest {@link APIAcceptExpectedShipmentSuggestionRequest}
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment acceptExpectedShipmentSuggestion(APIAcceptExpectedShipmentSuggestionRequest apiRequest) throws ApiException {
    return acceptExpectedShipmentSuggestion(apiRequest, null);
  }

  /**
   * Accept a suggested match for an expected container
   * Use this when the user agrees that a shipment Trackberry suggested (see &#x60;suggestions&#x60; on the container) is the expected container. It matches the container to that shipment, as &#x60;match_expected_shipment&#x60; does. The suggestions of a container go when it is matched, so accepting twice is a 404 the second time. A suggestion somebody set aside is a 400 &#x60;suggestion_dismissed&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, made through the API.
   * @param apiRequest {@link APIAcceptExpectedShipmentSuggestionRequest}
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment acceptExpectedShipmentSuggestion(APIAcceptExpectedShipmentSuggestionRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String expectedShipmentId = apiRequest.expectedShipmentId();
    @jakarta.annotation.Nonnull
    String suggestionId = apiRequest.suggestionId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return acceptExpectedShipmentSuggestion(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Accept a suggested match for an expected container
   * Use this when the user agrees that a shipment Trackberry suggested (see &#x60;suggestions&#x60; on the container) is the expected container. It matches the container to that shipment, as &#x60;match_expected_shipment&#x60; does. The suggestions of a container go when it is matched, so accepting twice is a 404 the second time. A suggestion somebody set aside is a 400 &#x60;suggestion_dismissed&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, made through the API.
   * @param apiRequest {@link APIAcceptExpectedShipmentSuggestionRequest}
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> acceptExpectedShipmentSuggestionWithHttpInfo(APIAcceptExpectedShipmentSuggestionRequest apiRequest) throws ApiException {
    return acceptExpectedShipmentSuggestionWithHttpInfo(apiRequest, null);
  }

  /**
   * Accept a suggested match for an expected container
   * Use this when the user agrees that a shipment Trackberry suggested (see &#x60;suggestions&#x60; on the container) is the expected container. It matches the container to that shipment, as &#x60;match_expected_shipment&#x60; does. The suggestions of a container go when it is matched, so accepting twice is a 404 the second time. A suggestion somebody set aside is a 400 &#x60;suggestion_dismissed&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, made through the API.
   * @param apiRequest {@link APIAcceptExpectedShipmentSuggestionRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> acceptExpectedShipmentSuggestionWithHttpInfo(APIAcceptExpectedShipmentSuggestionRequest apiRequest, Map<String, String> headers) throws ApiException {
    String expectedShipmentId = apiRequest.expectedShipmentId();
    String suggestionId = apiRequest.suggestionId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return acceptExpectedShipmentSuggestionWithHttpInfo(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Accept a suggested match for an expected container
   * Use this when the user agrees that a shipment Trackberry suggested (see &#x60;suggestions&#x60; on the container) is the expected container. It matches the container to that shipment, as &#x60;match_expected_shipment&#x60; does. The suggestions of a container go when it is matched, so accepting twice is a 404 the second time. A suggestion somebody set aside is a 400 &#x60;suggestion_dismissed&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param suggestionId The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment acceptExpectedShipmentSuggestion(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return acceptExpectedShipmentSuggestion(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Accept a suggested match for an expected container
   * Use this when the user agrees that a shipment Trackberry suggested (see &#x60;suggestions&#x60; on the container) is the expected container. It matches the container to that shipment, as &#x60;match_expected_shipment&#x60; does. The suggestions of a container go when it is matched, so accepting twice is a 404 the second time. A suggestion somebody set aside is a 400 &#x60;suggestion_dismissed&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param suggestionId The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment acceptExpectedShipmentSuggestion(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ExpectedShipment> localVarResponse = acceptExpectedShipmentSuggestionWithHttpInfo(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Accept a suggested match for an expected container
   * Use this when the user agrees that a shipment Trackberry suggested (see &#x60;suggestions&#x60; on the container) is the expected container. It matches the container to that shipment, as &#x60;match_expected_shipment&#x60; does. The suggestions of a container go when it is matched, so accepting twice is a 404 the second time. A suggestion somebody set aside is a 400 &#x60;suggestion_dismissed&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param suggestionId The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> acceptExpectedShipmentSuggestionWithHttpInfo(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return acceptExpectedShipmentSuggestionWithHttpInfo(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Accept a suggested match for an expected container
   * Use this when the user agrees that a shipment Trackberry suggested (see &#x60;suggestions&#x60; on the container) is the expected container. It matches the container to that shipment, as &#x60;match_expected_shipment&#x60; does. The suggestions of a container go when it is matched, so accepting twice is a 404 the second time. A suggestion somebody set aside is a 400 &#x60;suggestion_dismissed&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param suggestionId The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> acceptExpectedShipmentSuggestionWithHttpInfo(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = acceptExpectedShipmentSuggestionRequestBuilder(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("acceptExpectedShipmentSuggestion", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ExpectedShipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ExpectedShipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ExpectedShipment>() {});
        

        return new ApiResponse<ExpectedShipment>(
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

  private HttpRequest.Builder acceptExpectedShipmentSuggestionRequestBuilder(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'expectedShipmentId' is set
    if (expectedShipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'expectedShipmentId' when calling acceptExpectedShipmentSuggestion");
    }
    // verify the required parameter 'suggestionId' is set
    if (suggestionId == null) {
      throw new ApiException(400, "Missing the required parameter 'suggestionId' when calling acceptExpectedShipmentSuggestion");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling acceptExpectedShipmentSuggestion");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/expected_shipments/{expected_shipment_id}/suggestions/{suggestion_id}/acceptance"
        .replace("{expected_shipment_id}", ApiClient.urlEncode(expectedShipmentId.toString()))
        .replace("{suggestion_id}", ApiClient.urlEncode(suggestionId.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(requestBody);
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


  public static final class APIAcceptExpectedShipmentSuggestionRequest {
    @jakarta.annotation.Nonnull
    private String expectedShipmentId; // The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private String suggestionId; // The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIAcceptExpectedShipmentSuggestionRequest(Builder builder) {
      this.expectedShipmentId = builder.expectedShipmentId;
      this.suggestionId = builder.suggestionId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String expectedShipmentId() {
      return expectedShipmentId;
    }
    @jakarta.annotation.Nonnull
    public String suggestionId() {
      return suggestionId;
    }
    @jakarta.annotation.Nonnull
    public Map<String, Object> requestBody() {
      return requestBody;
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
      private String expectedShipmentId;
      private String suggestionId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder expectedShipmentId(@jakarta.annotation.Nonnull String expectedShipmentId) {
        this.expectedShipmentId = expectedShipmentId;
        return this;
      }
      public Builder suggestionId(@jakarta.annotation.Nonnull String suggestionId) {
        this.suggestionId = suggestionId;
        return this;
      }
      public Builder requestBody(@jakarta.annotation.Nonnull Map<String, Object> requestBody) {
        this.requestBody = requestBody;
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
      public APIAcceptExpectedShipmentSuggestionRequest build() {
        return new APIAcceptExpectedShipmentSuggestionRequest(this);
      }
    }
  }

  /**
   * Record what a supplier calls a product
   * Use this to map a supplier&#39;s own code for an item to one of the organization&#39;s products, so a line of that supplier&#39;s invoice or packing list with that code is read as the product (lines already on shipments are matched again). It is saved as confirmed, as when a person adds it on the Products page, and a catalogue import never replaces it. Idempotent: the same supplier and code on the same product is the reference that exists, answered with &#x60;200&#x60; and nothing recorded (a suggested one is confirmed). The same code on another product is a 400 with code &#x60;reference_taken&#x60;, naming it; the same code with another &#x60;conversion_factor&#x60; is a 400 with code &#x60;reference_exists&#x60;: change those in Trackberry. The supplier must be a supplier of the organization (&#x60;not_a_supplier&#x60; for an own company or one that is only a customer or forwarder); another organization&#39;s company is a 404. Answers with the product and its &#x60;supplier_references&#x60;. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.created&#x60;, made through the API.
   * @param apiRequest {@link APIAddProductSupplierReferenceRequest}
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product addProductSupplierReference(APIAddProductSupplierReferenceRequest apiRequest) throws ApiException {
    return addProductSupplierReference(apiRequest, null);
  }

  /**
   * Record what a supplier calls a product
   * Use this to map a supplier&#39;s own code for an item to one of the organization&#39;s products, so a line of that supplier&#39;s invoice or packing list with that code is read as the product (lines already on shipments are matched again). It is saved as confirmed, as when a person adds it on the Products page, and a catalogue import never replaces it. Idempotent: the same supplier and code on the same product is the reference that exists, answered with &#x60;200&#x60; and nothing recorded (a suggested one is confirmed). The same code on another product is a 400 with code &#x60;reference_taken&#x60;, naming it; the same code with another &#x60;conversion_factor&#x60; is a 400 with code &#x60;reference_exists&#x60;: change those in Trackberry. The supplier must be a supplier of the organization (&#x60;not_a_supplier&#x60; for an own company or one that is only a customer or forwarder); another organization&#39;s company is a 404. Answers with the product and its &#x60;supplier_references&#x60;. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.created&#x60;, made through the API.
   * @param apiRequest {@link APIAddProductSupplierReferenceRequest}
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product addProductSupplierReference(APIAddProductSupplierReferenceRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String productId = apiRequest.productId();
    @jakarta.annotation.Nonnull
    AddProductSupplierReferenceRequest addProductSupplierReferenceRequest = apiRequest.addProductSupplierReferenceRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return addProductSupplierReference(productId, addProductSupplierReferenceRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Record what a supplier calls a product
   * Use this to map a supplier&#39;s own code for an item to one of the organization&#39;s products, so a line of that supplier&#39;s invoice or packing list with that code is read as the product (lines already on shipments are matched again). It is saved as confirmed, as when a person adds it on the Products page, and a catalogue import never replaces it. Idempotent: the same supplier and code on the same product is the reference that exists, answered with &#x60;200&#x60; and nothing recorded (a suggested one is confirmed). The same code on another product is a 400 with code &#x60;reference_taken&#x60;, naming it; the same code with another &#x60;conversion_factor&#x60; is a 400 with code &#x60;reference_exists&#x60;: change those in Trackberry. The supplier must be a supplier of the organization (&#x60;not_a_supplier&#x60; for an own company or one that is only a customer or forwarder); another organization&#39;s company is a 404. Answers with the product and its &#x60;supplier_references&#x60;. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.created&#x60;, made through the API.
   * @param apiRequest {@link APIAddProductSupplierReferenceRequest}
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> addProductSupplierReferenceWithHttpInfo(APIAddProductSupplierReferenceRequest apiRequest) throws ApiException {
    return addProductSupplierReferenceWithHttpInfo(apiRequest, null);
  }

  /**
   * Record what a supplier calls a product
   * Use this to map a supplier&#39;s own code for an item to one of the organization&#39;s products, so a line of that supplier&#39;s invoice or packing list with that code is read as the product (lines already on shipments are matched again). It is saved as confirmed, as when a person adds it on the Products page, and a catalogue import never replaces it. Idempotent: the same supplier and code on the same product is the reference that exists, answered with &#x60;200&#x60; and nothing recorded (a suggested one is confirmed). The same code on another product is a 400 with code &#x60;reference_taken&#x60;, naming it; the same code with another &#x60;conversion_factor&#x60; is a 400 with code &#x60;reference_exists&#x60;: change those in Trackberry. The supplier must be a supplier of the organization (&#x60;not_a_supplier&#x60; for an own company or one that is only a customer or forwarder); another organization&#39;s company is a 404. Answers with the product and its &#x60;supplier_references&#x60;. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.created&#x60;, made through the API.
   * @param apiRequest {@link APIAddProductSupplierReferenceRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> addProductSupplierReferenceWithHttpInfo(APIAddProductSupplierReferenceRequest apiRequest, Map<String, String> headers) throws ApiException {
    String productId = apiRequest.productId();
    AddProductSupplierReferenceRequest addProductSupplierReferenceRequest = apiRequest.addProductSupplierReferenceRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return addProductSupplierReferenceWithHttpInfo(productId, addProductSupplierReferenceRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Record what a supplier calls a product
   * Use this to map a supplier&#39;s own code for an item to one of the organization&#39;s products, so a line of that supplier&#39;s invoice or packing list with that code is read as the product (lines already on shipments are matched again). It is saved as confirmed, as when a person adds it on the Products page, and a catalogue import never replaces it. Idempotent: the same supplier and code on the same product is the reference that exists, answered with &#x60;200&#x60; and nothing recorded (a suggested one is confirmed). The same code on another product is a 400 with code &#x60;reference_taken&#x60;, naming it; the same code with another &#x60;conversion_factor&#x60; is a 400 with code &#x60;reference_exists&#x60;: change those in Trackberry. The supplier must be a supplier of the organization (&#x60;not_a_supplier&#x60; for an own company or one that is only a customer or forwarder); another organization&#39;s company is a 404. Answers with the product and its &#x60;supplier_references&#x60;. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.created&#x60;, made through the API.
   * @param productId The product id, starting with &#x60;prd_&#x60;. (required)
   * @param addProductSupplierReferenceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product addProductSupplierReference(@jakarta.annotation.Nonnull String productId, @jakarta.annotation.Nonnull AddProductSupplierReferenceRequest addProductSupplierReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return addProductSupplierReference(productId, addProductSupplierReferenceRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Record what a supplier calls a product
   * Use this to map a supplier&#39;s own code for an item to one of the organization&#39;s products, so a line of that supplier&#39;s invoice or packing list with that code is read as the product (lines already on shipments are matched again). It is saved as confirmed, as when a person adds it on the Products page, and a catalogue import never replaces it. Idempotent: the same supplier and code on the same product is the reference that exists, answered with &#x60;200&#x60; and nothing recorded (a suggested one is confirmed). The same code on another product is a 400 with code &#x60;reference_taken&#x60;, naming it; the same code with another &#x60;conversion_factor&#x60; is a 400 with code &#x60;reference_exists&#x60;: change those in Trackberry. The supplier must be a supplier of the organization (&#x60;not_a_supplier&#x60; for an own company or one that is only a customer or forwarder); another organization&#39;s company is a 404. Answers with the product and its &#x60;supplier_references&#x60;. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.created&#x60;, made through the API.
   * @param productId The product id, starting with &#x60;prd_&#x60;. (required)
   * @param addProductSupplierReferenceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product addProductSupplierReference(@jakarta.annotation.Nonnull String productId, @jakarta.annotation.Nonnull AddProductSupplierReferenceRequest addProductSupplierReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Product> localVarResponse = addProductSupplierReferenceWithHttpInfo(productId, addProductSupplierReferenceRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Record what a supplier calls a product
   * Use this to map a supplier&#39;s own code for an item to one of the organization&#39;s products, so a line of that supplier&#39;s invoice or packing list with that code is read as the product (lines already on shipments are matched again). It is saved as confirmed, as when a person adds it on the Products page, and a catalogue import never replaces it. Idempotent: the same supplier and code on the same product is the reference that exists, answered with &#x60;200&#x60; and nothing recorded (a suggested one is confirmed). The same code on another product is a 400 with code &#x60;reference_taken&#x60;, naming it; the same code with another &#x60;conversion_factor&#x60; is a 400 with code &#x60;reference_exists&#x60;: change those in Trackberry. The supplier must be a supplier of the organization (&#x60;not_a_supplier&#x60; for an own company or one that is only a customer or forwarder); another organization&#39;s company is a 404. Answers with the product and its &#x60;supplier_references&#x60;. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.created&#x60;, made through the API.
   * @param productId The product id, starting with &#x60;prd_&#x60;. (required)
   * @param addProductSupplierReferenceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> addProductSupplierReferenceWithHttpInfo(@jakarta.annotation.Nonnull String productId, @jakarta.annotation.Nonnull AddProductSupplierReferenceRequest addProductSupplierReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return addProductSupplierReferenceWithHttpInfo(productId, addProductSupplierReferenceRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Record what a supplier calls a product
   * Use this to map a supplier&#39;s own code for an item to one of the organization&#39;s products, so a line of that supplier&#39;s invoice or packing list with that code is read as the product (lines already on shipments are matched again). It is saved as confirmed, as when a person adds it on the Products page, and a catalogue import never replaces it. Idempotent: the same supplier and code on the same product is the reference that exists, answered with &#x60;200&#x60; and nothing recorded (a suggested one is confirmed). The same code on another product is a 400 with code &#x60;reference_taken&#x60;, naming it; the same code with another &#x60;conversion_factor&#x60; is a 400 with code &#x60;reference_exists&#x60;: change those in Trackberry. The supplier must be a supplier of the organization (&#x60;not_a_supplier&#x60; for an own company or one that is only a customer or forwarder); another organization&#39;s company is a 404. Answers with the product and its &#x60;supplier_references&#x60;. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.created&#x60;, made through the API.
   * @param productId The product id, starting with &#x60;prd_&#x60;. (required)
   * @param addProductSupplierReferenceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> addProductSupplierReferenceWithHttpInfo(@jakarta.annotation.Nonnull String productId, @jakarta.annotation.Nonnull AddProductSupplierReferenceRequest addProductSupplierReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = addProductSupplierReferenceRequestBuilder(productId, addProductSupplierReferenceRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("addProductSupplierReference", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Product>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Product responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Product>() {});
        

        return new ApiResponse<Product>(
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

  private HttpRequest.Builder addProductSupplierReferenceRequestBuilder(@jakarta.annotation.Nonnull String productId, @jakarta.annotation.Nonnull AddProductSupplierReferenceRequest addProductSupplierReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'productId' is set
    if (productId == null) {
      throw new ApiException(400, "Missing the required parameter 'productId' when calling addProductSupplierReference");
    }
    // verify the required parameter 'addProductSupplierReferenceRequest' is set
    if (addProductSupplierReferenceRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'addProductSupplierReferenceRequest' when calling addProductSupplierReference");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/products/{product_id}/supplier_references"
        .replace("{product_id}", ApiClient.urlEncode(productId.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(addProductSupplierReferenceRequest);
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


  public static final class APIAddProductSupplierReferenceRequest {
    @jakarta.annotation.Nonnull
    private String productId; // The product id, starting with &#x60;prd_&#x60;. (required)
    @jakarta.annotation.Nonnull
    private AddProductSupplierReferenceRequest addProductSupplierReferenceRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIAddProductSupplierReferenceRequest(Builder builder) {
      this.productId = builder.productId;
      this.addProductSupplierReferenceRequest = builder.addProductSupplierReferenceRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String productId() {
      return productId;
    }
    @jakarta.annotation.Nonnull
    public AddProductSupplierReferenceRequest addProductSupplierReferenceRequest() {
      return addProductSupplierReferenceRequest;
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
      private String productId;
      private AddProductSupplierReferenceRequest addProductSupplierReferenceRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder productId(@jakarta.annotation.Nonnull String productId) {
        this.productId = productId;
        return this;
      }
      public Builder addProductSupplierReferenceRequest(@jakarta.annotation.Nonnull AddProductSupplierReferenceRequest addProductSupplierReferenceRequest) {
        this.addProductSupplierReferenceRequest = addProductSupplierReferenceRequest;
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
      public APIAddProductSupplierReferenceRequest build() {
        return new APIAddProductSupplierReferenceRequest(this);
      }
    }
  }

  /**
   * Plan expected containers
   * Use this to plan what a supplier has agreed to send, as the Expected containers page&#39;s form does: one container, or a schedule such as \&quot;5 a week for 2 weeks, then 3 a week for 5\&quot; (&#x60;phases&#x60;, up to 6 of them and 200 containers in all), every container with the same fields and its week one after the last. Only &#x60;expected_week_start&#x60; is required (any day of the ETD week; it is moved to that week&#39;s Monday). A price needs its &#x60;price_basis&#x60;: &#x60;box&#x60;, &#x60;container&#x60;, or &#x60;total&#x60; for the line&#39;s boxes (which needs &#x60;boxes&#x60;). Answers with the containers made, oldest week first. A supplier must be a supplier, or a company with no role yet, of this organization (never its own company), or it is a 400 &#x60;unknown_supplier&#x60;; the week must be within 4 weeks back and 52 weeks ahead of this one, or it is a 400 &#x60;invalid_week&#x60;; a schedule out of range is a 400 &#x60;invalid_schedule&#x60;. Nothing is read by AI and nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log once, as &#x60;expected_shipment.created&#x60;, made through the API. Matching, canceling and reopening a container are other calls or stay in Trackberry.
   * @param apiRequest {@link APICreateExpectedShipmentsRequest}
   * @return ExpectedShipmentList
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipmentList createExpectedShipments(APICreateExpectedShipmentsRequest apiRequest) throws ApiException {
    return createExpectedShipments(apiRequest, null);
  }

  /**
   * Plan expected containers
   * Use this to plan what a supplier has agreed to send, as the Expected containers page&#39;s form does: one container, or a schedule such as \&quot;5 a week for 2 weeks, then 3 a week for 5\&quot; (&#x60;phases&#x60;, up to 6 of them and 200 containers in all), every container with the same fields and its week one after the last. Only &#x60;expected_week_start&#x60; is required (any day of the ETD week; it is moved to that week&#39;s Monday). A price needs its &#x60;price_basis&#x60;: &#x60;box&#x60;, &#x60;container&#x60;, or &#x60;total&#x60; for the line&#39;s boxes (which needs &#x60;boxes&#x60;). Answers with the containers made, oldest week first. A supplier must be a supplier, or a company with no role yet, of this organization (never its own company), or it is a 400 &#x60;unknown_supplier&#x60;; the week must be within 4 weeks back and 52 weeks ahead of this one, or it is a 400 &#x60;invalid_week&#x60;; a schedule out of range is a 400 &#x60;invalid_schedule&#x60;. Nothing is read by AI and nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log once, as &#x60;expected_shipment.created&#x60;, made through the API. Matching, canceling and reopening a container are other calls or stay in Trackberry.
   * @param apiRequest {@link APICreateExpectedShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ExpectedShipmentList
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipmentList createExpectedShipments(APICreateExpectedShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    CreateExpectedShipmentsRequest createExpectedShipmentsRequest = apiRequest.createExpectedShipmentsRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return createExpectedShipments(createExpectedShipmentsRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Plan expected containers
   * Use this to plan what a supplier has agreed to send, as the Expected containers page&#39;s form does: one container, or a schedule such as \&quot;5 a week for 2 weeks, then 3 a week for 5\&quot; (&#x60;phases&#x60;, up to 6 of them and 200 containers in all), every container with the same fields and its week one after the last. Only &#x60;expected_week_start&#x60; is required (any day of the ETD week; it is moved to that week&#39;s Monday). A price needs its &#x60;price_basis&#x60;: &#x60;box&#x60;, &#x60;container&#x60;, or &#x60;total&#x60; for the line&#39;s boxes (which needs &#x60;boxes&#x60;). Answers with the containers made, oldest week first. A supplier must be a supplier, or a company with no role yet, of this organization (never its own company), or it is a 400 &#x60;unknown_supplier&#x60;; the week must be within 4 weeks back and 52 weeks ahead of this one, or it is a 400 &#x60;invalid_week&#x60;; a schedule out of range is a 400 &#x60;invalid_schedule&#x60;. Nothing is read by AI and nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log once, as &#x60;expected_shipment.created&#x60;, made through the API. Matching, canceling and reopening a container are other calls or stay in Trackberry.
   * @param apiRequest {@link APICreateExpectedShipmentsRequest}
   * @return ApiResponse&lt;ExpectedShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipmentList> createExpectedShipmentsWithHttpInfo(APICreateExpectedShipmentsRequest apiRequest) throws ApiException {
    return createExpectedShipmentsWithHttpInfo(apiRequest, null);
  }

  /**
   * Plan expected containers
   * Use this to plan what a supplier has agreed to send, as the Expected containers page&#39;s form does: one container, or a schedule such as \&quot;5 a week for 2 weeks, then 3 a week for 5\&quot; (&#x60;phases&#x60;, up to 6 of them and 200 containers in all), every container with the same fields and its week one after the last. Only &#x60;expected_week_start&#x60; is required (any day of the ETD week; it is moved to that week&#39;s Monday). A price needs its &#x60;price_basis&#x60;: &#x60;box&#x60;, &#x60;container&#x60;, or &#x60;total&#x60; for the line&#39;s boxes (which needs &#x60;boxes&#x60;). Answers with the containers made, oldest week first. A supplier must be a supplier, or a company with no role yet, of this organization (never its own company), or it is a 400 &#x60;unknown_supplier&#x60;; the week must be within 4 weeks back and 52 weeks ahead of this one, or it is a 400 &#x60;invalid_week&#x60;; a schedule out of range is a 400 &#x60;invalid_schedule&#x60;. Nothing is read by AI and nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log once, as &#x60;expected_shipment.created&#x60;, made through the API. Matching, canceling and reopening a container are other calls or stay in Trackberry.
   * @param apiRequest {@link APICreateExpectedShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipmentList> createExpectedShipmentsWithHttpInfo(APICreateExpectedShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    CreateExpectedShipmentsRequest createExpectedShipmentsRequest = apiRequest.createExpectedShipmentsRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return createExpectedShipmentsWithHttpInfo(createExpectedShipmentsRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Plan expected containers
   * Use this to plan what a supplier has agreed to send, as the Expected containers page&#39;s form does: one container, or a schedule such as \&quot;5 a week for 2 weeks, then 3 a week for 5\&quot; (&#x60;phases&#x60;, up to 6 of them and 200 containers in all), every container with the same fields and its week one after the last. Only &#x60;expected_week_start&#x60; is required (any day of the ETD week; it is moved to that week&#39;s Monday). A price needs its &#x60;price_basis&#x60;: &#x60;box&#x60;, &#x60;container&#x60;, or &#x60;total&#x60; for the line&#39;s boxes (which needs &#x60;boxes&#x60;). Answers with the containers made, oldest week first. A supplier must be a supplier, or a company with no role yet, of this organization (never its own company), or it is a 400 &#x60;unknown_supplier&#x60;; the week must be within 4 weeks back and 52 weeks ahead of this one, or it is a 400 &#x60;invalid_week&#x60;; a schedule out of range is a 400 &#x60;invalid_schedule&#x60;. Nothing is read by AI and nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log once, as &#x60;expected_shipment.created&#x60;, made through the API. Matching, canceling and reopening a container are other calls or stay in Trackberry.
   * @param createExpectedShipmentsRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ExpectedShipmentList
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipmentList createExpectedShipments(@jakarta.annotation.Nonnull CreateExpectedShipmentsRequest createExpectedShipmentsRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return createExpectedShipments(createExpectedShipmentsRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Plan expected containers
   * Use this to plan what a supplier has agreed to send, as the Expected containers page&#39;s form does: one container, or a schedule such as \&quot;5 a week for 2 weeks, then 3 a week for 5\&quot; (&#x60;phases&#x60;, up to 6 of them and 200 containers in all), every container with the same fields and its week one after the last. Only &#x60;expected_week_start&#x60; is required (any day of the ETD week; it is moved to that week&#39;s Monday). A price needs its &#x60;price_basis&#x60;: &#x60;box&#x60;, &#x60;container&#x60;, or &#x60;total&#x60; for the line&#39;s boxes (which needs &#x60;boxes&#x60;). Answers with the containers made, oldest week first. A supplier must be a supplier, or a company with no role yet, of this organization (never its own company), or it is a 400 &#x60;unknown_supplier&#x60;; the week must be within 4 weeks back and 52 weeks ahead of this one, or it is a 400 &#x60;invalid_week&#x60;; a schedule out of range is a 400 &#x60;invalid_schedule&#x60;. Nothing is read by AI and nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log once, as &#x60;expected_shipment.created&#x60;, made through the API. Matching, canceling and reopening a container are other calls or stay in Trackberry.
   * @param createExpectedShipmentsRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ExpectedShipmentList
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipmentList createExpectedShipments(@jakarta.annotation.Nonnull CreateExpectedShipmentsRequest createExpectedShipmentsRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ExpectedShipmentList> localVarResponse = createExpectedShipmentsWithHttpInfo(createExpectedShipmentsRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Plan expected containers
   * Use this to plan what a supplier has agreed to send, as the Expected containers page&#39;s form does: one container, or a schedule such as \&quot;5 a week for 2 weeks, then 3 a week for 5\&quot; (&#x60;phases&#x60;, up to 6 of them and 200 containers in all), every container with the same fields and its week one after the last. Only &#x60;expected_week_start&#x60; is required (any day of the ETD week; it is moved to that week&#39;s Monday). A price needs its &#x60;price_basis&#x60;: &#x60;box&#x60;, &#x60;container&#x60;, or &#x60;total&#x60; for the line&#39;s boxes (which needs &#x60;boxes&#x60;). Answers with the containers made, oldest week first. A supplier must be a supplier, or a company with no role yet, of this organization (never its own company), or it is a 400 &#x60;unknown_supplier&#x60;; the week must be within 4 weeks back and 52 weeks ahead of this one, or it is a 400 &#x60;invalid_week&#x60;; a schedule out of range is a 400 &#x60;invalid_schedule&#x60;. Nothing is read by AI and nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log once, as &#x60;expected_shipment.created&#x60;, made through the API. Matching, canceling and reopening a container are other calls or stay in Trackberry.
   * @param createExpectedShipmentsRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ExpectedShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipmentList> createExpectedShipmentsWithHttpInfo(@jakarta.annotation.Nonnull CreateExpectedShipmentsRequest createExpectedShipmentsRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return createExpectedShipmentsWithHttpInfo(createExpectedShipmentsRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Plan expected containers
   * Use this to plan what a supplier has agreed to send, as the Expected containers page&#39;s form does: one container, or a schedule such as \&quot;5 a week for 2 weeks, then 3 a week for 5\&quot; (&#x60;phases&#x60;, up to 6 of them and 200 containers in all), every container with the same fields and its week one after the last. Only &#x60;expected_week_start&#x60; is required (any day of the ETD week; it is moved to that week&#39;s Monday). A price needs its &#x60;price_basis&#x60;: &#x60;box&#x60;, &#x60;container&#x60;, or &#x60;total&#x60; for the line&#39;s boxes (which needs &#x60;boxes&#x60;). Answers with the containers made, oldest week first. A supplier must be a supplier, or a company with no role yet, of this organization (never its own company), or it is a 400 &#x60;unknown_supplier&#x60;; the week must be within 4 weeks back and 52 weeks ahead of this one, or it is a 400 &#x60;invalid_week&#x60;; a schedule out of range is a 400 &#x60;invalid_schedule&#x60;. Nothing is read by AI and nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log once, as &#x60;expected_shipment.created&#x60;, made through the API. Matching, canceling and reopening a container are other calls or stay in Trackberry.
   * @param createExpectedShipmentsRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipmentList> createExpectedShipmentsWithHttpInfo(@jakarta.annotation.Nonnull CreateExpectedShipmentsRequest createExpectedShipmentsRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = createExpectedShipmentsRequestBuilder(createExpectedShipmentsRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("createExpectedShipments", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ExpectedShipmentList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ExpectedShipmentList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ExpectedShipmentList>() {});
        

        return new ApiResponse<ExpectedShipmentList>(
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

  private HttpRequest.Builder createExpectedShipmentsRequestBuilder(@jakarta.annotation.Nonnull CreateExpectedShipmentsRequest createExpectedShipmentsRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'createExpectedShipmentsRequest' is set
    if (createExpectedShipmentsRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'createExpectedShipmentsRequest' when calling createExpectedShipments");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/expected_shipments";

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(createExpectedShipmentsRequest);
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


  public static final class APICreateExpectedShipmentsRequest {
    @jakarta.annotation.Nonnull
    private CreateExpectedShipmentsRequest createExpectedShipmentsRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APICreateExpectedShipmentsRequest(Builder builder) {
      this.createExpectedShipmentsRequest = builder.createExpectedShipmentsRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public CreateExpectedShipmentsRequest createExpectedShipmentsRequest() {
      return createExpectedShipmentsRequest;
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
      private CreateExpectedShipmentsRequest createExpectedShipmentsRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder createExpectedShipmentsRequest(@jakarta.annotation.Nonnull CreateExpectedShipmentsRequest createExpectedShipmentsRequest) {
        this.createExpectedShipmentsRequest = createExpectedShipmentsRequest;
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
      public APICreateExpectedShipmentsRequest build() {
        return new APICreateExpectedShipmentsRequest(this);
      }
    }
  }

  /**
   * Create a product
   * Use this to add a product to the catalogue, for instance when an ERP creates a new item. Look it up first with &#x60;list_products&#x60; (&#x60;sku&#x60; for an exact SKU): a SKU the catalogue already has, in any case, is a 400 with code &#x60;product_exists&#x60;, and its message names the existing product and its id. Nothing is created then, so the call is not idempotent. Only &#x60;sku&#x60; is required. For an ERP that numbers products in two levels, send &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; with all five of &#x60;produce&#x60;, &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60; and &#x60;origin_country&#x60;. Use &#x60;null&#x60; for an attribute the product covers every value of: a null attribute matches any line, so leaving one out is a 400 with code &#x60;erp_attributes_incomplete&#x60;, naming what is missing. The numbers drive matching only once the organization takes its ERP article codes from the catalogue (a setting in Trackberry); until then they are stored and change nothing. Each value is stored normalized, and the response shows what was stored. Only for an organization that keeps a product catalogue (Settings, Products); for the others it is a 400 with code &#x60;product_catalogue_disabled&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Products page. Recorded in the audit log as &#x60;article.created&#x60;, made through the API. Deleting a product stays in Trackberry.
   * @param apiRequest {@link APICreateProductRequest}
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product createProduct(APICreateProductRequest apiRequest) throws ApiException {
    return createProduct(apiRequest, null);
  }

  /**
   * Create a product
   * Use this to add a product to the catalogue, for instance when an ERP creates a new item. Look it up first with &#x60;list_products&#x60; (&#x60;sku&#x60; for an exact SKU): a SKU the catalogue already has, in any case, is a 400 with code &#x60;product_exists&#x60;, and its message names the existing product and its id. Nothing is created then, so the call is not idempotent. Only &#x60;sku&#x60; is required. For an ERP that numbers products in two levels, send &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; with all five of &#x60;produce&#x60;, &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60; and &#x60;origin_country&#x60;. Use &#x60;null&#x60; for an attribute the product covers every value of: a null attribute matches any line, so leaving one out is a 400 with code &#x60;erp_attributes_incomplete&#x60;, naming what is missing. The numbers drive matching only once the organization takes its ERP article codes from the catalogue (a setting in Trackberry); until then they are stored and change nothing. Each value is stored normalized, and the response shows what was stored. Only for an organization that keeps a product catalogue (Settings, Products); for the others it is a 400 with code &#x60;product_catalogue_disabled&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Products page. Recorded in the audit log as &#x60;article.created&#x60;, made through the API. Deleting a product stays in Trackberry.
   * @param apiRequest {@link APICreateProductRequest}
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product createProduct(APICreateProductRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    CreateProductRequest createProductRequest = apiRequest.createProductRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return createProduct(createProductRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Create a product
   * Use this to add a product to the catalogue, for instance when an ERP creates a new item. Look it up first with &#x60;list_products&#x60; (&#x60;sku&#x60; for an exact SKU): a SKU the catalogue already has, in any case, is a 400 with code &#x60;product_exists&#x60;, and its message names the existing product and its id. Nothing is created then, so the call is not idempotent. Only &#x60;sku&#x60; is required. For an ERP that numbers products in two levels, send &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; with all five of &#x60;produce&#x60;, &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60; and &#x60;origin_country&#x60;. Use &#x60;null&#x60; for an attribute the product covers every value of: a null attribute matches any line, so leaving one out is a 400 with code &#x60;erp_attributes_incomplete&#x60;, naming what is missing. The numbers drive matching only once the organization takes its ERP article codes from the catalogue (a setting in Trackberry); until then they are stored and change nothing. Each value is stored normalized, and the response shows what was stored. Only for an organization that keeps a product catalogue (Settings, Products); for the others it is a 400 with code &#x60;product_catalogue_disabled&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Products page. Recorded in the audit log as &#x60;article.created&#x60;, made through the API. Deleting a product stays in Trackberry.
   * @param apiRequest {@link APICreateProductRequest}
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> createProductWithHttpInfo(APICreateProductRequest apiRequest) throws ApiException {
    return createProductWithHttpInfo(apiRequest, null);
  }

  /**
   * Create a product
   * Use this to add a product to the catalogue, for instance when an ERP creates a new item. Look it up first with &#x60;list_products&#x60; (&#x60;sku&#x60; for an exact SKU): a SKU the catalogue already has, in any case, is a 400 with code &#x60;product_exists&#x60;, and its message names the existing product and its id. Nothing is created then, so the call is not idempotent. Only &#x60;sku&#x60; is required. For an ERP that numbers products in two levels, send &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; with all five of &#x60;produce&#x60;, &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60; and &#x60;origin_country&#x60;. Use &#x60;null&#x60; for an attribute the product covers every value of: a null attribute matches any line, so leaving one out is a 400 with code &#x60;erp_attributes_incomplete&#x60;, naming what is missing. The numbers drive matching only once the organization takes its ERP article codes from the catalogue (a setting in Trackberry); until then they are stored and change nothing. Each value is stored normalized, and the response shows what was stored. Only for an organization that keeps a product catalogue (Settings, Products); for the others it is a 400 with code &#x60;product_catalogue_disabled&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Products page. Recorded in the audit log as &#x60;article.created&#x60;, made through the API. Deleting a product stays in Trackberry.
   * @param apiRequest {@link APICreateProductRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> createProductWithHttpInfo(APICreateProductRequest apiRequest, Map<String, String> headers) throws ApiException {
    CreateProductRequest createProductRequest = apiRequest.createProductRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return createProductWithHttpInfo(createProductRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Create a product
   * Use this to add a product to the catalogue, for instance when an ERP creates a new item. Look it up first with &#x60;list_products&#x60; (&#x60;sku&#x60; for an exact SKU): a SKU the catalogue already has, in any case, is a 400 with code &#x60;product_exists&#x60;, and its message names the existing product and its id. Nothing is created then, so the call is not idempotent. Only &#x60;sku&#x60; is required. For an ERP that numbers products in two levels, send &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; with all five of &#x60;produce&#x60;, &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60; and &#x60;origin_country&#x60;. Use &#x60;null&#x60; for an attribute the product covers every value of: a null attribute matches any line, so leaving one out is a 400 with code &#x60;erp_attributes_incomplete&#x60;, naming what is missing. The numbers drive matching only once the organization takes its ERP article codes from the catalogue (a setting in Trackberry); until then they are stored and change nothing. Each value is stored normalized, and the response shows what was stored. Only for an organization that keeps a product catalogue (Settings, Products); for the others it is a 400 with code &#x60;product_catalogue_disabled&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Products page. Recorded in the audit log as &#x60;article.created&#x60;, made through the API. Deleting a product stays in Trackberry.
   * @param createProductRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product createProduct(@jakarta.annotation.Nonnull CreateProductRequest createProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return createProduct(createProductRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Create a product
   * Use this to add a product to the catalogue, for instance when an ERP creates a new item. Look it up first with &#x60;list_products&#x60; (&#x60;sku&#x60; for an exact SKU): a SKU the catalogue already has, in any case, is a 400 with code &#x60;product_exists&#x60;, and its message names the existing product and its id. Nothing is created then, so the call is not idempotent. Only &#x60;sku&#x60; is required. For an ERP that numbers products in two levels, send &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; with all five of &#x60;produce&#x60;, &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60; and &#x60;origin_country&#x60;. Use &#x60;null&#x60; for an attribute the product covers every value of: a null attribute matches any line, so leaving one out is a 400 with code &#x60;erp_attributes_incomplete&#x60;, naming what is missing. The numbers drive matching only once the organization takes its ERP article codes from the catalogue (a setting in Trackberry); until then they are stored and change nothing. Each value is stored normalized, and the response shows what was stored. Only for an organization that keeps a product catalogue (Settings, Products); for the others it is a 400 with code &#x60;product_catalogue_disabled&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Products page. Recorded in the audit log as &#x60;article.created&#x60;, made through the API. Deleting a product stays in Trackberry.
   * @param createProductRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product createProduct(@jakarta.annotation.Nonnull CreateProductRequest createProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Product> localVarResponse = createProductWithHttpInfo(createProductRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Create a product
   * Use this to add a product to the catalogue, for instance when an ERP creates a new item. Look it up first with &#x60;list_products&#x60; (&#x60;sku&#x60; for an exact SKU): a SKU the catalogue already has, in any case, is a 400 with code &#x60;product_exists&#x60;, and its message names the existing product and its id. Nothing is created then, so the call is not idempotent. Only &#x60;sku&#x60; is required. For an ERP that numbers products in two levels, send &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; with all five of &#x60;produce&#x60;, &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60; and &#x60;origin_country&#x60;. Use &#x60;null&#x60; for an attribute the product covers every value of: a null attribute matches any line, so leaving one out is a 400 with code &#x60;erp_attributes_incomplete&#x60;, naming what is missing. The numbers drive matching only once the organization takes its ERP article codes from the catalogue (a setting in Trackberry); until then they are stored and change nothing. Each value is stored normalized, and the response shows what was stored. Only for an organization that keeps a product catalogue (Settings, Products); for the others it is a 400 with code &#x60;product_catalogue_disabled&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Products page. Recorded in the audit log as &#x60;article.created&#x60;, made through the API. Deleting a product stays in Trackberry.
   * @param createProductRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> createProductWithHttpInfo(@jakarta.annotation.Nonnull CreateProductRequest createProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return createProductWithHttpInfo(createProductRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Create a product
   * Use this to add a product to the catalogue, for instance when an ERP creates a new item. Look it up first with &#x60;list_products&#x60; (&#x60;sku&#x60; for an exact SKU): a SKU the catalogue already has, in any case, is a 400 with code &#x60;product_exists&#x60;, and its message names the existing product and its id. Nothing is created then, so the call is not idempotent. Only &#x60;sku&#x60; is required. For an ERP that numbers products in two levels, send &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; with all five of &#x60;produce&#x60;, &#x60;variety&#x60;, &#x60;calibre&#x60;, &#x60;pack_format&#x60; and &#x60;origin_country&#x60;. Use &#x60;null&#x60; for an attribute the product covers every value of: a null attribute matches any line, so leaving one out is a 400 with code &#x60;erp_attributes_incomplete&#x60;, naming what is missing. The numbers drive matching only once the organization takes its ERP article codes from the catalogue (a setting in Trackberry); until then they are stored and change nothing. Each value is stored normalized, and the response shows what was stored. Only for an organization that keeps a product catalogue (Settings, Products); for the others it is a 400 with code &#x60;product_catalogue_disabled&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Products page. Recorded in the audit log as &#x60;article.created&#x60;, made through the API. Deleting a product stays in Trackberry.
   * @param createProductRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> createProductWithHttpInfo(@jakarta.annotation.Nonnull CreateProductRequest createProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = createProductRequestBuilder(createProductRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("createProduct", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Product>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Product responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Product>() {});
        

        return new ApiResponse<Product>(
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

  private HttpRequest.Builder createProductRequestBuilder(@jakarta.annotation.Nonnull CreateProductRequest createProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'createProductRequest' is set
    if (createProductRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'createProductRequest' when calling createProduct");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/products";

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(createProductRequest);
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


  public static final class APICreateProductRequest {
    @jakarta.annotation.Nonnull
    private CreateProductRequest createProductRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APICreateProductRequest(Builder builder) {
      this.createProductRequest = builder.createProductRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public CreateProductRequest createProductRequest() {
      return createProductRequest;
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
      private CreateProductRequest createProductRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder createProductRequest(@jakarta.annotation.Nonnull CreateProductRequest createProductRequest) {
        this.createProductRequest = createProductRequest;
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
      public APICreateProductRequest build() {
        return new APICreateProductRequest(this);
      }
    }
  }

  /**
   * Get one product
   * Use this to read one product with every supplier reference and description for it. The &#x60;id&#x60; comes from &#x60;list_products&#x60;, or from a purchase order line&#39;s &#x60;product_id&#x60;.
   * @param apiRequest {@link APIGetProductRequest}
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product getProduct(APIGetProductRequest apiRequest) throws ApiException {
    return getProduct(apiRequest, null);
  }

  /**
   * Get one product
   * Use this to read one product with every supplier reference and description for it. The &#x60;id&#x60; comes from &#x60;list_products&#x60;, or from a purchase order line&#39;s &#x60;product_id&#x60;.
   * @param apiRequest {@link APIGetProductRequest}
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product getProduct(APIGetProductRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getProduct(id, trackberryVersion, headers);
  }

  /**
   * Get one product
   * Use this to read one product with every supplier reference and description for it. The &#x60;id&#x60; comes from &#x60;list_products&#x60;, or from a purchase order line&#39;s &#x60;product_id&#x60;.
   * @param apiRequest {@link APIGetProductRequest}
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> getProductWithHttpInfo(APIGetProductRequest apiRequest) throws ApiException {
    return getProductWithHttpInfo(apiRequest, null);
  }

  /**
   * Get one product
   * Use this to read one product with every supplier reference and description for it. The &#x60;id&#x60; comes from &#x60;list_products&#x60;, or from a purchase order line&#39;s &#x60;product_id&#x60;.
   * @param apiRequest {@link APIGetProductRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> getProductWithHttpInfo(APIGetProductRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getProductWithHttpInfo(id, trackberryVersion, headers);
  }

  /**
   * Get one product
   * Use this to read one product with every supplier reference and description for it. The &#x60;id&#x60; comes from &#x60;list_products&#x60;, or from a purchase order line&#39;s &#x60;product_id&#x60;.
   * @param id The product id, starting with &#x60;prd_&#x60;. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product getProduct(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getProduct(id, trackberryVersion, null);
  }

  /**
   * Get one product
   * Use this to read one product with every supplier reference and description for it. The &#x60;id&#x60; comes from &#x60;list_products&#x60;, or from a purchase order line&#39;s &#x60;product_id&#x60;.
   * @param id The product id, starting with &#x60;prd_&#x60;. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product getProduct(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<Product> localVarResponse = getProductWithHttpInfo(id, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get one product
   * Use this to read one product with every supplier reference and description for it. The &#x60;id&#x60; comes from &#x60;list_products&#x60;, or from a purchase order line&#39;s &#x60;product_id&#x60;.
   * @param id The product id, starting with &#x60;prd_&#x60;. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> getProductWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getProductWithHttpInfo(id, trackberryVersion, null);
  }

  /**
   * Get one product
   * Use this to read one product with every supplier reference and description for it. The &#x60;id&#x60; comes from &#x60;list_products&#x60;, or from a purchase order line&#39;s &#x60;product_id&#x60;.
   * @param id The product id, starting with &#x60;prd_&#x60;. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> getProductWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getProductRequestBuilder(id, trackberryVersion, headers);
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
          throw getApiException("getProduct", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Product>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Product responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Product>() {});
        

        return new ApiResponse<Product>(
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

  private HttpRequest.Builder getProductRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling getProduct");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/products/{id}"
        .replace("{id}", ApiClient.urlEncode(id.toString()));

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


  public static final class APIGetProductRequest {
    @jakarta.annotation.Nonnull
    private String id; // The product id, starting with &#x60;prd_&#x60;. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetProductRequest(Builder builder) {
      this.id = builder.id;
      this.trackberryVersion = builder.trackberryVersion;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String id;
      private String trackberryVersion;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public APIGetProductRequest build() {
        return new APIGetProductRequest(this);
      }
    }
  }

  /**
   * List expected containers
   * Use this to see the containers suppliers have agreed to send, including ones that have no shipping document and are not tracked yet. Answers \&quot;what is expected from Supplier X in the coming weeks\&quot; and \&quot;which expected containers are overdue\&quot;. Each has the supplier, order number, produce, boxes, the expected week, the documents received for it (proformas and others) and, once Trackberry matched it to a tracked shipment, that shipment&#39;s id. Planned containers by default; pass &#x60;status&#x60; for matched or cancelled ones. Newest first, keyset paged.
   * @param apiRequest {@link APIListExpectedShipmentsRequest}
   * @return ExpectedShipmentList
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipmentList listExpectedShipments(APIListExpectedShipmentsRequest apiRequest) throws ApiException {
    return listExpectedShipments(apiRequest, null);
  }

  /**
   * List expected containers
   * Use this to see the containers suppliers have agreed to send, including ones that have no shipping document and are not tracked yet. Answers \&quot;what is expected from Supplier X in the coming weeks\&quot; and \&quot;which expected containers are overdue\&quot;. Each has the supplier, order number, produce, boxes, the expected week, the documents received for it (proformas and others) and, once Trackberry matched it to a tracked shipment, that shipment&#39;s id. Planned containers by default; pass &#x60;status&#x60; for matched or cancelled ones. Newest first, keyset paged.
   * @param apiRequest {@link APIListExpectedShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ExpectedShipmentList
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipmentList listExpectedShipments(APIListExpectedShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String status = apiRequest.status();
    @jakarta.annotation.Nullable
    String q = apiRequest.q();
    @jakarta.annotation.Nullable
    String supplier = apiRequest.supplier();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listExpectedShipments(trackberryVersion, status, q, supplier, limit, startingAfter, headers);
  }

  /**
   * List expected containers
   * Use this to see the containers suppliers have agreed to send, including ones that have no shipping document and are not tracked yet. Answers \&quot;what is expected from Supplier X in the coming weeks\&quot; and \&quot;which expected containers are overdue\&quot;. Each has the supplier, order number, produce, boxes, the expected week, the documents received for it (proformas and others) and, once Trackberry matched it to a tracked shipment, that shipment&#39;s id. Planned containers by default; pass &#x60;status&#x60; for matched or cancelled ones. Newest first, keyset paged.
   * @param apiRequest {@link APIListExpectedShipmentsRequest}
   * @return ApiResponse&lt;ExpectedShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipmentList> listExpectedShipmentsWithHttpInfo(APIListExpectedShipmentsRequest apiRequest) throws ApiException {
    return listExpectedShipmentsWithHttpInfo(apiRequest, null);
  }

  /**
   * List expected containers
   * Use this to see the containers suppliers have agreed to send, including ones that have no shipping document and are not tracked yet. Answers \&quot;what is expected from Supplier X in the coming weeks\&quot; and \&quot;which expected containers are overdue\&quot;. Each has the supplier, order number, produce, boxes, the expected week, the documents received for it (proformas and others) and, once Trackberry matched it to a tracked shipment, that shipment&#39;s id. Planned containers by default; pass &#x60;status&#x60; for matched or cancelled ones. Newest first, keyset paged.
   * @param apiRequest {@link APIListExpectedShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipmentList> listExpectedShipmentsWithHttpInfo(APIListExpectedShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String status = apiRequest.status();
    String q = apiRequest.q();
    String supplier = apiRequest.supplier();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listExpectedShipmentsWithHttpInfo(trackberryVersion, status, q, supplier, limit, startingAfter, headers);
  }

  /**
   * List expected containers
   * Use this to see the containers suppliers have agreed to send, including ones that have no shipping document and are not tracked yet. Answers \&quot;what is expected from Supplier X in the coming weeks\&quot; and \&quot;which expected containers are overdue\&quot;. Each has the supplier, order number, produce, boxes, the expected week, the documents received for it (proformas and others) and, once Trackberry matched it to a tracked shipment, that shipment&#39;s id. Planned containers by default; pass &#x60;status&#x60; for matched or cancelled ones. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status &#x60;planned&#x60; (the default: still to come), &#x60;matched&#x60; (now a tracked shipment), &#x60;cancelled&#x60; or &#x60;all&#x60;. Anything else is a 400. (optional, default to planned)
   * @param q Only containers whose order number, produce, variety or supplier contains this text. (optional)
   * @param supplier Only this supplier&#39;s containers. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last expected container of the previous page. Must start with &#x60;exs_&#x60;; anything else is a 400. (optional)
   * @return ExpectedShipmentList
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipmentList listExpectedShipments(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listExpectedShipments(trackberryVersion, status, q, supplier, limit, startingAfter, null);
  }

  /**
   * List expected containers
   * Use this to see the containers suppliers have agreed to send, including ones that have no shipping document and are not tracked yet. Answers \&quot;what is expected from Supplier X in the coming weeks\&quot; and \&quot;which expected containers are overdue\&quot;. Each has the supplier, order number, produce, boxes, the expected week, the documents received for it (proformas and others) and, once Trackberry matched it to a tracked shipment, that shipment&#39;s id. Planned containers by default; pass &#x60;status&#x60; for matched or cancelled ones. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status &#x60;planned&#x60; (the default: still to come), &#x60;matched&#x60; (now a tracked shipment), &#x60;cancelled&#x60; or &#x60;all&#x60;. Anything else is a 400. (optional, default to planned)
   * @param q Only containers whose order number, produce, variety or supplier contains this text. (optional)
   * @param supplier Only this supplier&#39;s containers. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last expected container of the previous page. Must start with &#x60;exs_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ExpectedShipmentList
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipmentList listExpectedShipments(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<ExpectedShipmentList> localVarResponse = listExpectedShipmentsWithHttpInfo(trackberryVersion, status, q, supplier, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List expected containers
   * Use this to see the containers suppliers have agreed to send, including ones that have no shipping document and are not tracked yet. Answers \&quot;what is expected from Supplier X in the coming weeks\&quot; and \&quot;which expected containers are overdue\&quot;. Each has the supplier, order number, produce, boxes, the expected week, the documents received for it (proformas and others) and, once Trackberry matched it to a tracked shipment, that shipment&#39;s id. Planned containers by default; pass &#x60;status&#x60; for matched or cancelled ones. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status &#x60;planned&#x60; (the default: still to come), &#x60;matched&#x60; (now a tracked shipment), &#x60;cancelled&#x60; or &#x60;all&#x60;. Anything else is a 400. (optional, default to planned)
   * @param q Only containers whose order number, produce, variety or supplier contains this text. (optional)
   * @param supplier Only this supplier&#39;s containers. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last expected container of the previous page. Must start with &#x60;exs_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;ExpectedShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipmentList> listExpectedShipmentsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listExpectedShipmentsWithHttpInfo(trackberryVersion, status, q, supplier, limit, startingAfter, null);
  }

  /**
   * List expected containers
   * Use this to see the containers suppliers have agreed to send, including ones that have no shipping document and are not tracked yet. Answers \&quot;what is expected from Supplier X in the coming weeks\&quot; and \&quot;which expected containers are overdue\&quot;. Each has the supplier, order number, produce, boxes, the expected week, the documents received for it (proformas and others) and, once Trackberry matched it to a tracked shipment, that shipment&#39;s id. Planned containers by default; pass &#x60;status&#x60; for matched or cancelled ones. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status &#x60;planned&#x60; (the default: still to come), &#x60;matched&#x60; (now a tracked shipment), &#x60;cancelled&#x60; or &#x60;all&#x60;. Anything else is a 400. (optional, default to planned)
   * @param q Only containers whose order number, produce, variety or supplier contains this text. (optional)
   * @param supplier Only this supplier&#39;s containers. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last expected container of the previous page. Must start with &#x60;exs_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipmentList> listExpectedShipmentsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listExpectedShipmentsRequestBuilder(trackberryVersion, status, q, supplier, limit, startingAfter, headers);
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
          throw getApiException("listExpectedShipments", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ExpectedShipmentList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ExpectedShipmentList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ExpectedShipmentList>() {});
        

        return new ApiResponse<ExpectedShipmentList>(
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

  private HttpRequest.Builder listExpectedShipmentsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/expected_shipments";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("status", status));
    localVarQueryParameterBaseName = "q";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("q", q));
    localVarQueryParameterBaseName = "supplier";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("supplier", supplier));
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


  public static final class APIListExpectedShipmentsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String status; // &#x60;planned&#x60; (the default: still to come), &#x60;matched&#x60; (now a tracked shipment), &#x60;cancelled&#x60; or &#x60;all&#x60;. Anything else is a 400. (optional, default to planned)
    @jakarta.annotation.Nullable
    private String q; // Only containers whose order number, produce, variety or supplier contains this text. (optional)
    @jakarta.annotation.Nullable
    private String supplier; // Only this supplier&#39;s containers. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last expected container of the previous page. Must start with &#x60;exs_&#x60;; anything else is a 400. (optional)

    private APIListExpectedShipmentsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.status = builder.status;
      this.q = builder.q;
      this.supplier = builder.supplier;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public String q() {
      return q;
    }
    @jakarta.annotation.Nullable
    public String supplier() {
      return supplier;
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
      private String status;
      private String q;
      private String supplier;
      private Integer limit;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder status(@jakarta.annotation.Nullable String status) {
        this.status = status;
        return this;
      }
      public Builder q(@jakarta.annotation.Nullable String q) {
        this.q = q;
        return this;
      }
      public Builder supplier(@jakarta.annotation.Nullable String supplier) {
        this.supplier = supplier;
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
      public APIListExpectedShipmentsRequest build() {
        return new APIListExpectedShipmentsRequest(this);
      }
    }
  }

  /**
   * List the product catalogue
   * Use this to look up the organization&#39;s own products (the item master loaded from its ERP) and what each supplier calls them: the supplier&#39;s reference and description, and the factor that converts the supplier&#39;s quantity into the organization&#39;s unit. Answers \&quot;what is our SKU for the code printed on this supplier&#39;s document\&quot; and \&quot;which products does this supplier ship us\&quot;. Newest first, keyset paged. &#x60;q&#x60; searches the SKU, the description and any supplier&#39;s reference (ignoring case, spaces and punctuation in a reference). An ERP sync finds one product with &#x60;sku&#x60;, or with &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; together.
   * @param apiRequest {@link APIListProductsRequest}
   * @return ProductList
   * @throws ApiException if fails to make API call
   */
  public ProductList listProducts(APIListProductsRequest apiRequest) throws ApiException {
    return listProducts(apiRequest, null);
  }

  /**
   * List the product catalogue
   * Use this to look up the organization&#39;s own products (the item master loaded from its ERP) and what each supplier calls them: the supplier&#39;s reference and description, and the factor that converts the supplier&#39;s quantity into the organization&#39;s unit. Answers \&quot;what is our SKU for the code printed on this supplier&#39;s document\&quot; and \&quot;which products does this supplier ship us\&quot;. Newest first, keyset paged. &#x60;q&#x60; searches the SKU, the description and any supplier&#39;s reference (ignoring case, spaces and punctuation in a reference). An ERP sync finds one product with &#x60;sku&#x60;, or with &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; together.
   * @param apiRequest {@link APIListProductsRequest}
   * @param headers Optional headers to include in the request
   * @return ProductList
   * @throws ApiException if fails to make API call
   */
  public ProductList listProducts(APIListProductsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String q = apiRequest.q();
    @jakarta.annotation.Nullable
    String sku = apiRequest.sku();
    @jakarta.annotation.Nullable
    String erpArticleNumber = apiRequest.erpArticleNumber();
    @jakarta.annotation.Nullable
    String erpSubArticleNumber = apiRequest.erpSubArticleNumber();
    @jakarta.annotation.Nullable
    String status = apiRequest.status();
    @jakarta.annotation.Nullable
    String supplier = apiRequest.supplier();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listProducts(trackberryVersion, q, sku, erpArticleNumber, erpSubArticleNumber, status, supplier, limit, startingAfter, headers);
  }

  /**
   * List the product catalogue
   * Use this to look up the organization&#39;s own products (the item master loaded from its ERP) and what each supplier calls them: the supplier&#39;s reference and description, and the factor that converts the supplier&#39;s quantity into the organization&#39;s unit. Answers \&quot;what is our SKU for the code printed on this supplier&#39;s document\&quot; and \&quot;which products does this supplier ship us\&quot;. Newest first, keyset paged. &#x60;q&#x60; searches the SKU, the description and any supplier&#39;s reference (ignoring case, spaces and punctuation in a reference). An ERP sync finds one product with &#x60;sku&#x60;, or with &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; together.
   * @param apiRequest {@link APIListProductsRequest}
   * @return ApiResponse&lt;ProductList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ProductList> listProductsWithHttpInfo(APIListProductsRequest apiRequest) throws ApiException {
    return listProductsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the product catalogue
   * Use this to look up the organization&#39;s own products (the item master loaded from its ERP) and what each supplier calls them: the supplier&#39;s reference and description, and the factor that converts the supplier&#39;s quantity into the organization&#39;s unit. Answers \&quot;what is our SKU for the code printed on this supplier&#39;s document\&quot; and \&quot;which products does this supplier ship us\&quot;. Newest first, keyset paged. &#x60;q&#x60; searches the SKU, the description and any supplier&#39;s reference (ignoring case, spaces and punctuation in a reference). An ERP sync finds one product with &#x60;sku&#x60;, or with &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; together.
   * @param apiRequest {@link APIListProductsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ProductList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ProductList> listProductsWithHttpInfo(APIListProductsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String q = apiRequest.q();
    String sku = apiRequest.sku();
    String erpArticleNumber = apiRequest.erpArticleNumber();
    String erpSubArticleNumber = apiRequest.erpSubArticleNumber();
    String status = apiRequest.status();
    String supplier = apiRequest.supplier();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listProductsWithHttpInfo(trackberryVersion, q, sku, erpArticleNumber, erpSubArticleNumber, status, supplier, limit, startingAfter, headers);
  }

  /**
   * List the product catalogue
   * Use this to look up the organization&#39;s own products (the item master loaded from its ERP) and what each supplier calls them: the supplier&#39;s reference and description, and the factor that converts the supplier&#39;s quantity into the organization&#39;s unit. Answers \&quot;what is our SKU for the code printed on this supplier&#39;s document\&quot; and \&quot;which products does this supplier ship us\&quot;. Newest first, keyset paged. &#x60;q&#x60; searches the SKU, the description and any supplier&#39;s reference (ignoring case, spaces and punctuation in a reference). An ERP sync finds one product with &#x60;sku&#x60;, or with &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; together.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param q Only products whose SKU, description or any supplier reference contains this text, for example the code printed on a supplier&#39;s packing list. (optional)
   * @param sku Only the product with exactly this SKU, without regard to case. How an ERP sync finds the product a record of its own belongs to. (optional)
   * @param erpArticleNumber Only products with this article number in the ERP, case aside. With &#x60;erp_sub_article_number&#x60; it finds one product; alone, every sub-article of the article. (optional)
   * @param erpSubArticleNumber Only products with this sub-article number in the ERP, case aside. Send it with &#x60;erp_article_number&#x60;: a sub-article number means little without its article. (optional)
   * @param status &#x60;active&#x60; for products the ERP still carries, &#x60;discontinued&#x60; for those it no longer does (flagged by an import or with &#x60;discontinued&#x60; on &#x60;update_product&#x60;). Without it both are listed. Anything else is a 400. (optional)
   * @param supplier Only products this supplier has a reference or a description for. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last product of the previous page. Must start with &#x60;prd_&#x60;; anything else is a 400. (optional)
   * @return ProductList
   * @throws ApiException if fails to make API call
   */
  public ProductList listProducts(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String sku, @jakarta.annotation.Nullable String erpArticleNumber, @jakarta.annotation.Nullable String erpSubArticleNumber, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listProducts(trackberryVersion, q, sku, erpArticleNumber, erpSubArticleNumber, status, supplier, limit, startingAfter, null);
  }

  /**
   * List the product catalogue
   * Use this to look up the organization&#39;s own products (the item master loaded from its ERP) and what each supplier calls them: the supplier&#39;s reference and description, and the factor that converts the supplier&#39;s quantity into the organization&#39;s unit. Answers \&quot;what is our SKU for the code printed on this supplier&#39;s document\&quot; and \&quot;which products does this supplier ship us\&quot;. Newest first, keyset paged. &#x60;q&#x60; searches the SKU, the description and any supplier&#39;s reference (ignoring case, spaces and punctuation in a reference). An ERP sync finds one product with &#x60;sku&#x60;, or with &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; together.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param q Only products whose SKU, description or any supplier reference contains this text, for example the code printed on a supplier&#39;s packing list. (optional)
   * @param sku Only the product with exactly this SKU, without regard to case. How an ERP sync finds the product a record of its own belongs to. (optional)
   * @param erpArticleNumber Only products with this article number in the ERP, case aside. With &#x60;erp_sub_article_number&#x60; it finds one product; alone, every sub-article of the article. (optional)
   * @param erpSubArticleNumber Only products with this sub-article number in the ERP, case aside. Send it with &#x60;erp_article_number&#x60;: a sub-article number means little without its article. (optional)
   * @param status &#x60;active&#x60; for products the ERP still carries, &#x60;discontinued&#x60; for those it no longer does (flagged by an import or with &#x60;discontinued&#x60; on &#x60;update_product&#x60;). Without it both are listed. Anything else is a 400. (optional)
   * @param supplier Only products this supplier has a reference or a description for. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last product of the previous page. Must start with &#x60;prd_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ProductList
   * @throws ApiException if fails to make API call
   */
  public ProductList listProducts(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String sku, @jakarta.annotation.Nullable String erpArticleNumber, @jakarta.annotation.Nullable String erpSubArticleNumber, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<ProductList> localVarResponse = listProductsWithHttpInfo(trackberryVersion, q, sku, erpArticleNumber, erpSubArticleNumber, status, supplier, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List the product catalogue
   * Use this to look up the organization&#39;s own products (the item master loaded from its ERP) and what each supplier calls them: the supplier&#39;s reference and description, and the factor that converts the supplier&#39;s quantity into the organization&#39;s unit. Answers \&quot;what is our SKU for the code printed on this supplier&#39;s document\&quot; and \&quot;which products does this supplier ship us\&quot;. Newest first, keyset paged. &#x60;q&#x60; searches the SKU, the description and any supplier&#39;s reference (ignoring case, spaces and punctuation in a reference). An ERP sync finds one product with &#x60;sku&#x60;, or with &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; together.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param q Only products whose SKU, description or any supplier reference contains this text, for example the code printed on a supplier&#39;s packing list. (optional)
   * @param sku Only the product with exactly this SKU, without regard to case. How an ERP sync finds the product a record of its own belongs to. (optional)
   * @param erpArticleNumber Only products with this article number in the ERP, case aside. With &#x60;erp_sub_article_number&#x60; it finds one product; alone, every sub-article of the article. (optional)
   * @param erpSubArticleNumber Only products with this sub-article number in the ERP, case aside. Send it with &#x60;erp_article_number&#x60;: a sub-article number means little without its article. (optional)
   * @param status &#x60;active&#x60; for products the ERP still carries, &#x60;discontinued&#x60; for those it no longer does (flagged by an import or with &#x60;discontinued&#x60; on &#x60;update_product&#x60;). Without it both are listed. Anything else is a 400. (optional)
   * @param supplier Only products this supplier has a reference or a description for. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last product of the previous page. Must start with &#x60;prd_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;ProductList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ProductList> listProductsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String sku, @jakarta.annotation.Nullable String erpArticleNumber, @jakarta.annotation.Nullable String erpSubArticleNumber, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listProductsWithHttpInfo(trackberryVersion, q, sku, erpArticleNumber, erpSubArticleNumber, status, supplier, limit, startingAfter, null);
  }

  /**
   * List the product catalogue
   * Use this to look up the organization&#39;s own products (the item master loaded from its ERP) and what each supplier calls them: the supplier&#39;s reference and description, and the factor that converts the supplier&#39;s quantity into the organization&#39;s unit. Answers \&quot;what is our SKU for the code printed on this supplier&#39;s document\&quot; and \&quot;which products does this supplier ship us\&quot;. Newest first, keyset paged. &#x60;q&#x60; searches the SKU, the description and any supplier&#39;s reference (ignoring case, spaces and punctuation in a reference). An ERP sync finds one product with &#x60;sku&#x60;, or with &#x60;erp_article_number&#x60; and &#x60;erp_sub_article_number&#x60; together.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param q Only products whose SKU, description or any supplier reference contains this text, for example the code printed on a supplier&#39;s packing list. (optional)
   * @param sku Only the product with exactly this SKU, without regard to case. How an ERP sync finds the product a record of its own belongs to. (optional)
   * @param erpArticleNumber Only products with this article number in the ERP, case aside. With &#x60;erp_sub_article_number&#x60; it finds one product; alone, every sub-article of the article. (optional)
   * @param erpSubArticleNumber Only products with this sub-article number in the ERP, case aside. Send it with &#x60;erp_article_number&#x60;: a sub-article number means little without its article. (optional)
   * @param status &#x60;active&#x60; for products the ERP still carries, &#x60;discontinued&#x60; for those it no longer does (flagged by an import or with &#x60;discontinued&#x60; on &#x60;update_product&#x60;). Without it both are listed. Anything else is a 400. (optional)
   * @param supplier Only products this supplier has a reference or a description for. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last product of the previous page. Must start with &#x60;prd_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ProductList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ProductList> listProductsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String sku, @jakarta.annotation.Nullable String erpArticleNumber, @jakarta.annotation.Nullable String erpSubArticleNumber, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listProductsRequestBuilder(trackberryVersion, q, sku, erpArticleNumber, erpSubArticleNumber, status, supplier, limit, startingAfter, headers);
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
          throw getApiException("listProducts", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ProductList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ProductList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ProductList>() {});
        

        return new ApiResponse<ProductList>(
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

  private HttpRequest.Builder listProductsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String sku, @jakarta.annotation.Nullable String erpArticleNumber, @jakarta.annotation.Nullable String erpSubArticleNumber, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/products";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "q";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("q", q));
    localVarQueryParameterBaseName = "sku";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("sku", sku));
    localVarQueryParameterBaseName = "erp_article_number";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("erp_article_number", erpArticleNumber));
    localVarQueryParameterBaseName = "erp_sub_article_number";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("erp_sub_article_number", erpSubArticleNumber));
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("status", status));
    localVarQueryParameterBaseName = "supplier";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("supplier", supplier));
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


  public static final class APIListProductsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String q; // Only products whose SKU, description or any supplier reference contains this text, for example the code printed on a supplier&#39;s packing list. (optional)
    @jakarta.annotation.Nullable
    private String sku; // Only the product with exactly this SKU, without regard to case. How an ERP sync finds the product a record of its own belongs to. (optional)
    @jakarta.annotation.Nullable
    private String erpArticleNumber; // Only products with this article number in the ERP, case aside. With &#x60;erp_sub_article_number&#x60; it finds one product; alone, every sub-article of the article. (optional)
    @jakarta.annotation.Nullable
    private String erpSubArticleNumber; // Only products with this sub-article number in the ERP, case aside. Send it with &#x60;erp_article_number&#x60;: a sub-article number means little without its article. (optional)
    @jakarta.annotation.Nullable
    private String status; // &#x60;active&#x60; for products the ERP still carries, &#x60;discontinued&#x60; for those it no longer does (flagged by an import or with &#x60;discontinued&#x60; on &#x60;update_product&#x60;). Without it both are listed. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String supplier; // Only products this supplier has a reference or a description for. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last product of the previous page. Must start with &#x60;prd_&#x60;; anything else is a 400. (optional)

    private APIListProductsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.q = builder.q;
      this.sku = builder.sku;
      this.erpArticleNumber = builder.erpArticleNumber;
      this.erpSubArticleNumber = builder.erpSubArticleNumber;
      this.status = builder.status;
      this.supplier = builder.supplier;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String q() {
      return q;
    }
    @jakarta.annotation.Nullable
    public String sku() {
      return sku;
    }
    @jakarta.annotation.Nullable
    public String erpArticleNumber() {
      return erpArticleNumber;
    }
    @jakarta.annotation.Nullable
    public String erpSubArticleNumber() {
      return erpSubArticleNumber;
    }
    @jakarta.annotation.Nullable
    public String status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public String supplier() {
      return supplier;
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
      private String q;
      private String sku;
      private String erpArticleNumber;
      private String erpSubArticleNumber;
      private String status;
      private String supplier;
      private Integer limit;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder q(@jakarta.annotation.Nullable String q) {
        this.q = q;
        return this;
      }
      public Builder sku(@jakarta.annotation.Nullable String sku) {
        this.sku = sku;
        return this;
      }
      public Builder erpArticleNumber(@jakarta.annotation.Nullable String erpArticleNumber) {
        this.erpArticleNumber = erpArticleNumber;
        return this;
      }
      public Builder erpSubArticleNumber(@jakarta.annotation.Nullable String erpSubArticleNumber) {
        this.erpSubArticleNumber = erpSubArticleNumber;
        return this;
      }
      public Builder status(@jakarta.annotation.Nullable String status) {
        this.status = status;
        return this;
      }
      public Builder supplier(@jakarta.annotation.Nullable String supplier) {
        this.supplier = supplier;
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
      public APIListProductsRequest build() {
        return new APIListProductsRequest(this);
      }
    }
  }

  /**
   * List purchase orders with their lines
   * Use this to see what the organization has ordered from its suppliers and how much of it has arrived or been matched to paperwork. Answers \&quot;what is still to come from Supplier X\&quot; and \&quot;has PO 4512 shipped\&quot;. Lines are grouped by supplier and order number, newest order first, keyset paged by order. Only orders with an open line are listed by default (lines the latest ERP export still carries), each with all its lines; pass &#x60;status&#x60; for closed ones or all. Each line has the ERP&#39;s ordered and received quantities, the quantity still remaining, and what has since been matched to supplier invoices and packing lists on shipments, so a line with nothing invoiced or packed has not been seen on a shipment yet.
   * @param apiRequest {@link APIListPurchaseOrdersRequest}
   * @return PurchaseOrderList
   * @throws ApiException if fails to make API call
   */
  public PurchaseOrderList listPurchaseOrders(APIListPurchaseOrdersRequest apiRequest) throws ApiException {
    return listPurchaseOrders(apiRequest, null);
  }

  /**
   * List purchase orders with their lines
   * Use this to see what the organization has ordered from its suppliers and how much of it has arrived or been matched to paperwork. Answers \&quot;what is still to come from Supplier X\&quot; and \&quot;has PO 4512 shipped\&quot;. Lines are grouped by supplier and order number, newest order first, keyset paged by order. Only orders with an open line are listed by default (lines the latest ERP export still carries), each with all its lines; pass &#x60;status&#x60; for closed ones or all. Each line has the ERP&#39;s ordered and received quantities, the quantity still remaining, and what has since been matched to supplier invoices and packing lists on shipments, so a line with nothing invoiced or packed has not been seen on a shipment yet.
   * @param apiRequest {@link APIListPurchaseOrdersRequest}
   * @param headers Optional headers to include in the request
   * @return PurchaseOrderList
   * @throws ApiException if fails to make API call
   */
  public PurchaseOrderList listPurchaseOrders(APIListPurchaseOrdersRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String status = apiRequest.status();
    @jakarta.annotation.Nullable
    String q = apiRequest.q();
    @jakarta.annotation.Nullable
    String supplier = apiRequest.supplier();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listPurchaseOrders(trackberryVersion, status, q, supplier, limit, startingAfter, headers);
  }

  /**
   * List purchase orders with their lines
   * Use this to see what the organization has ordered from its suppliers and how much of it has arrived or been matched to paperwork. Answers \&quot;what is still to come from Supplier X\&quot; and \&quot;has PO 4512 shipped\&quot;. Lines are grouped by supplier and order number, newest order first, keyset paged by order. Only orders with an open line are listed by default (lines the latest ERP export still carries), each with all its lines; pass &#x60;status&#x60; for closed ones or all. Each line has the ERP&#39;s ordered and received quantities, the quantity still remaining, and what has since been matched to supplier invoices and packing lists on shipments, so a line with nothing invoiced or packed has not been seen on a shipment yet.
   * @param apiRequest {@link APIListPurchaseOrdersRequest}
   * @return ApiResponse&lt;PurchaseOrderList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PurchaseOrderList> listPurchaseOrdersWithHttpInfo(APIListPurchaseOrdersRequest apiRequest) throws ApiException {
    return listPurchaseOrdersWithHttpInfo(apiRequest, null);
  }

  /**
   * List purchase orders with their lines
   * Use this to see what the organization has ordered from its suppliers and how much of it has arrived or been matched to paperwork. Answers \&quot;what is still to come from Supplier X\&quot; and \&quot;has PO 4512 shipped\&quot;. Lines are grouped by supplier and order number, newest order first, keyset paged by order. Only orders with an open line are listed by default (lines the latest ERP export still carries), each with all its lines; pass &#x60;status&#x60; for closed ones or all. Each line has the ERP&#39;s ordered and received quantities, the quantity still remaining, and what has since been matched to supplier invoices and packing lists on shipments, so a line with nothing invoiced or packed has not been seen on a shipment yet.
   * @param apiRequest {@link APIListPurchaseOrdersRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;PurchaseOrderList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PurchaseOrderList> listPurchaseOrdersWithHttpInfo(APIListPurchaseOrdersRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String status = apiRequest.status();
    String q = apiRequest.q();
    String supplier = apiRequest.supplier();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listPurchaseOrdersWithHttpInfo(trackberryVersion, status, q, supplier, limit, startingAfter, headers);
  }

  /**
   * List purchase orders with their lines
   * Use this to see what the organization has ordered from its suppliers and how much of it has arrived or been matched to paperwork. Answers \&quot;what is still to come from Supplier X\&quot; and \&quot;has PO 4512 shipped\&quot;. Lines are grouped by supplier and order number, newest order first, keyset paged by order. Only orders with an open line are listed by default (lines the latest ERP export still carries), each with all its lines; pass &#x60;status&#x60; for closed ones or all. Each line has the ERP&#39;s ordered and received quantities, the quantity still remaining, and what has since been matched to supplier invoices and packing lists on shipments, so a line with nothing invoiced or packed has not been seen on a shipment yet.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status Which lines to list: &#x60;open&#x60; (the default), &#x60;closed&#x60; (no longer in the latest ERP export, usually fully received) or &#x60;all&#x60;. An order is listed when any of its lines matches, and then with all its lines. Anything else is a 400. (optional, default to open)
   * @param q Only lines whose order number, article code, supplier or description contains this text. An order number matches however it is punctuated (&#x60;AA/35.264&#x60;, &#x60;35264&#x60;). (optional)
   * @param supplier Only this supplier&#39;s lines. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. Lines whose supplier Trackberry does not know yet (only a name from the ERP export) have no id and are never matched. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last order of the previous page. Must start with &#x60;por_&#x60;; anything else is a 400. (optional)
   * @return PurchaseOrderList
   * @throws ApiException if fails to make API call
   */
  public PurchaseOrderList listPurchaseOrders(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listPurchaseOrders(trackberryVersion, status, q, supplier, limit, startingAfter, null);
  }

  /**
   * List purchase orders with their lines
   * Use this to see what the organization has ordered from its suppliers and how much of it has arrived or been matched to paperwork. Answers \&quot;what is still to come from Supplier X\&quot; and \&quot;has PO 4512 shipped\&quot;. Lines are grouped by supplier and order number, newest order first, keyset paged by order. Only orders with an open line are listed by default (lines the latest ERP export still carries), each with all its lines; pass &#x60;status&#x60; for closed ones or all. Each line has the ERP&#39;s ordered and received quantities, the quantity still remaining, and what has since been matched to supplier invoices and packing lists on shipments, so a line with nothing invoiced or packed has not been seen on a shipment yet.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status Which lines to list: &#x60;open&#x60; (the default), &#x60;closed&#x60; (no longer in the latest ERP export, usually fully received) or &#x60;all&#x60;. An order is listed when any of its lines matches, and then with all its lines. Anything else is a 400. (optional, default to open)
   * @param q Only lines whose order number, article code, supplier or description contains this text. An order number matches however it is punctuated (&#x60;AA/35.264&#x60;, &#x60;35264&#x60;). (optional)
   * @param supplier Only this supplier&#39;s lines. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. Lines whose supplier Trackberry does not know yet (only a name from the ERP export) have no id and are never matched. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last order of the previous page. Must start with &#x60;por_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return PurchaseOrderList
   * @throws ApiException if fails to make API call
   */
  public PurchaseOrderList listPurchaseOrders(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<PurchaseOrderList> localVarResponse = listPurchaseOrdersWithHttpInfo(trackberryVersion, status, q, supplier, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List purchase orders with their lines
   * Use this to see what the organization has ordered from its suppliers and how much of it has arrived or been matched to paperwork. Answers \&quot;what is still to come from Supplier X\&quot; and \&quot;has PO 4512 shipped\&quot;. Lines are grouped by supplier and order number, newest order first, keyset paged by order. Only orders with an open line are listed by default (lines the latest ERP export still carries), each with all its lines; pass &#x60;status&#x60; for closed ones or all. Each line has the ERP&#39;s ordered and received quantities, the quantity still remaining, and what has since been matched to supplier invoices and packing lists on shipments, so a line with nothing invoiced or packed has not been seen on a shipment yet.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status Which lines to list: &#x60;open&#x60; (the default), &#x60;closed&#x60; (no longer in the latest ERP export, usually fully received) or &#x60;all&#x60;. An order is listed when any of its lines matches, and then with all its lines. Anything else is a 400. (optional, default to open)
   * @param q Only lines whose order number, article code, supplier or description contains this text. An order number matches however it is punctuated (&#x60;AA/35.264&#x60;, &#x60;35264&#x60;). (optional)
   * @param supplier Only this supplier&#39;s lines. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. Lines whose supplier Trackberry does not know yet (only a name from the ERP export) have no id and are never matched. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last order of the previous page. Must start with &#x60;por_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;PurchaseOrderList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PurchaseOrderList> listPurchaseOrdersWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listPurchaseOrdersWithHttpInfo(trackberryVersion, status, q, supplier, limit, startingAfter, null);
  }

  /**
   * List purchase orders with their lines
   * Use this to see what the organization has ordered from its suppliers and how much of it has arrived or been matched to paperwork. Answers \&quot;what is still to come from Supplier X\&quot; and \&quot;has PO 4512 shipped\&quot;. Lines are grouped by supplier and order number, newest order first, keyset paged by order. Only orders with an open line are listed by default (lines the latest ERP export still carries), each with all its lines; pass &#x60;status&#x60; for closed ones or all. Each line has the ERP&#39;s ordered and received quantities, the quantity still remaining, and what has since been matched to supplier invoices and packing lists on shipments, so a line with nothing invoiced or packed has not been seen on a shipment yet.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status Which lines to list: &#x60;open&#x60; (the default), &#x60;closed&#x60; (no longer in the latest ERP export, usually fully received) or &#x60;all&#x60;. An order is listed when any of its lines matches, and then with all its lines. Anything else is a 400. (optional, default to open)
   * @param q Only lines whose order number, article code, supplier or description contains this text. An order number matches however it is punctuated (&#x60;AA/35.264&#x60;, &#x60;35264&#x60;). (optional)
   * @param supplier Only this supplier&#39;s lines. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. Lines whose supplier Trackberry does not know yet (only a name from the ERP export) have no id and are never matched. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last order of the previous page. Must start with &#x60;por_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;PurchaseOrderList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PurchaseOrderList> listPurchaseOrdersWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listPurchaseOrdersRequestBuilder(trackberryVersion, status, q, supplier, limit, startingAfter, headers);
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
          throw getApiException("listPurchaseOrders", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<PurchaseOrderList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        PurchaseOrderList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<PurchaseOrderList>() {});
        

        return new ApiResponse<PurchaseOrderList>(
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

  private HttpRequest.Builder listPurchaseOrdersRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/purchase_orders";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("status", status));
    localVarQueryParameterBaseName = "q";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("q", q));
    localVarQueryParameterBaseName = "supplier";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("supplier", supplier));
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


  public static final class APIListPurchaseOrdersRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String status; // Which lines to list: &#x60;open&#x60; (the default), &#x60;closed&#x60; (no longer in the latest ERP export, usually fully received) or &#x60;all&#x60;. An order is listed when any of its lines matches, and then with all its lines. Anything else is a 400. (optional, default to open)
    @jakarta.annotation.Nullable
    private String q; // Only lines whose order number, article code, supplier or description contains this text. An order number matches however it is punctuated (&#x60;AA/35.264&#x60;, &#x60;35264&#x60;). (optional)
    @jakarta.annotation.Nullable
    private String supplier; // Only this supplier&#39;s lines. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. Lines whose supplier Trackberry does not know yet (only a name from the ERP export) have no id and are never matched. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last order of the previous page. Must start with &#x60;por_&#x60;; anything else is a 400. (optional)

    private APIListPurchaseOrdersRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.status = builder.status;
      this.q = builder.q;
      this.supplier = builder.supplier;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public String q() {
      return q;
    }
    @jakarta.annotation.Nullable
    public String supplier() {
      return supplier;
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
      private String status;
      private String q;
      private String supplier;
      private Integer limit;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder status(@jakarta.annotation.Nullable String status) {
        this.status = status;
        return this;
      }
      public Builder q(@jakarta.annotation.Nullable String q) {
        this.q = q;
        return this;
      }
      public Builder supplier(@jakarta.annotation.Nullable String supplier) {
        this.supplier = supplier;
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
      public APIListPurchaseOrdersRequest build() {
        return new APIListPurchaseOrdersRequest(this);
      }
    }
  }

  /**
   * Match an expected container to its shipment
   * Use this when a planned expected container turned out to be a tracked shipment. The container becomes &#x60;matched&#x60;, the proformas held on it are copied onto the shipment as documents (the originals stay on the container) and the other suggestions for it are discarded for good. A &#x60;shipment_id&#x60; that is malformed is a 400. Nothing is read by AI and nothing is sent. Matching a container to the shipment it is already matched to is the same answer. A container matched to another shipment, or cancelled, is a 400 &#x60;not_planned&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60; (the page lets a person pick it anyway; the API does not); a proforma gone from storage is a 400 &#x60;file_missing&#x60; and nothing changes. A shipment from another organization, or one waiting for approval, is a 404. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, on the shipment, made through the API. &#x60;unmatch_expected_shipment&#x60; undoes it.
   * @param apiRequest {@link APIMatchExpectedShipmentRequest}
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment matchExpectedShipment(APIMatchExpectedShipmentRequest apiRequest) throws ApiException {
    return matchExpectedShipment(apiRequest, null);
  }

  /**
   * Match an expected container to its shipment
   * Use this when a planned expected container turned out to be a tracked shipment. The container becomes &#x60;matched&#x60;, the proformas held on it are copied onto the shipment as documents (the originals stay on the container) and the other suggestions for it are discarded for good. A &#x60;shipment_id&#x60; that is malformed is a 400. Nothing is read by AI and nothing is sent. Matching a container to the shipment it is already matched to is the same answer. A container matched to another shipment, or cancelled, is a 400 &#x60;not_planned&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60; (the page lets a person pick it anyway; the API does not); a proforma gone from storage is a 400 &#x60;file_missing&#x60; and nothing changes. A shipment from another organization, or one waiting for approval, is a 404. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, on the shipment, made through the API. &#x60;unmatch_expected_shipment&#x60; undoes it.
   * @param apiRequest {@link APIMatchExpectedShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment matchExpectedShipment(APIMatchExpectedShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String expectedShipmentId = apiRequest.expectedShipmentId();
    @jakarta.annotation.Nonnull
    MatchExpectedShipmentRequest matchExpectedShipmentRequest = apiRequest.matchExpectedShipmentRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return matchExpectedShipment(expectedShipmentId, matchExpectedShipmentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Match an expected container to its shipment
   * Use this when a planned expected container turned out to be a tracked shipment. The container becomes &#x60;matched&#x60;, the proformas held on it are copied onto the shipment as documents (the originals stay on the container) and the other suggestions for it are discarded for good. A &#x60;shipment_id&#x60; that is malformed is a 400. Nothing is read by AI and nothing is sent. Matching a container to the shipment it is already matched to is the same answer. A container matched to another shipment, or cancelled, is a 400 &#x60;not_planned&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60; (the page lets a person pick it anyway; the API does not); a proforma gone from storage is a 400 &#x60;file_missing&#x60; and nothing changes. A shipment from another organization, or one waiting for approval, is a 404. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, on the shipment, made through the API. &#x60;unmatch_expected_shipment&#x60; undoes it.
   * @param apiRequest {@link APIMatchExpectedShipmentRequest}
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> matchExpectedShipmentWithHttpInfo(APIMatchExpectedShipmentRequest apiRequest) throws ApiException {
    return matchExpectedShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Match an expected container to its shipment
   * Use this when a planned expected container turned out to be a tracked shipment. The container becomes &#x60;matched&#x60;, the proformas held on it are copied onto the shipment as documents (the originals stay on the container) and the other suggestions for it are discarded for good. A &#x60;shipment_id&#x60; that is malformed is a 400. Nothing is read by AI and nothing is sent. Matching a container to the shipment it is already matched to is the same answer. A container matched to another shipment, or cancelled, is a 400 &#x60;not_planned&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60; (the page lets a person pick it anyway; the API does not); a proforma gone from storage is a 400 &#x60;file_missing&#x60; and nothing changes. A shipment from another organization, or one waiting for approval, is a 404. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, on the shipment, made through the API. &#x60;unmatch_expected_shipment&#x60; undoes it.
   * @param apiRequest {@link APIMatchExpectedShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> matchExpectedShipmentWithHttpInfo(APIMatchExpectedShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String expectedShipmentId = apiRequest.expectedShipmentId();
    MatchExpectedShipmentRequest matchExpectedShipmentRequest = apiRequest.matchExpectedShipmentRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return matchExpectedShipmentWithHttpInfo(expectedShipmentId, matchExpectedShipmentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Match an expected container to its shipment
   * Use this when a planned expected container turned out to be a tracked shipment. The container becomes &#x60;matched&#x60;, the proformas held on it are copied onto the shipment as documents (the originals stay on the container) and the other suggestions for it are discarded for good. A &#x60;shipment_id&#x60; that is malformed is a 400. Nothing is read by AI and nothing is sent. Matching a container to the shipment it is already matched to is the same answer. A container matched to another shipment, or cancelled, is a 400 &#x60;not_planned&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60; (the page lets a person pick it anyway; the API does not); a proforma gone from storage is a 400 &#x60;file_missing&#x60; and nothing changes. A shipment from another organization, or one waiting for approval, is a 404. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, on the shipment, made through the API. &#x60;unmatch_expected_shipment&#x60; undoes it.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param matchExpectedShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment matchExpectedShipment(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull MatchExpectedShipmentRequest matchExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return matchExpectedShipment(expectedShipmentId, matchExpectedShipmentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Match an expected container to its shipment
   * Use this when a planned expected container turned out to be a tracked shipment. The container becomes &#x60;matched&#x60;, the proformas held on it are copied onto the shipment as documents (the originals stay on the container) and the other suggestions for it are discarded for good. A &#x60;shipment_id&#x60; that is malformed is a 400. Nothing is read by AI and nothing is sent. Matching a container to the shipment it is already matched to is the same answer. A container matched to another shipment, or cancelled, is a 400 &#x60;not_planned&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60; (the page lets a person pick it anyway; the API does not); a proforma gone from storage is a 400 &#x60;file_missing&#x60; and nothing changes. A shipment from another organization, or one waiting for approval, is a 404. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, on the shipment, made through the API. &#x60;unmatch_expected_shipment&#x60; undoes it.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param matchExpectedShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment matchExpectedShipment(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull MatchExpectedShipmentRequest matchExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ExpectedShipment> localVarResponse = matchExpectedShipmentWithHttpInfo(expectedShipmentId, matchExpectedShipmentRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Match an expected container to its shipment
   * Use this when a planned expected container turned out to be a tracked shipment. The container becomes &#x60;matched&#x60;, the proformas held on it are copied onto the shipment as documents (the originals stay on the container) and the other suggestions for it are discarded for good. A &#x60;shipment_id&#x60; that is malformed is a 400. Nothing is read by AI and nothing is sent. Matching a container to the shipment it is already matched to is the same answer. A container matched to another shipment, or cancelled, is a 400 &#x60;not_planned&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60; (the page lets a person pick it anyway; the API does not); a proforma gone from storage is a 400 &#x60;file_missing&#x60; and nothing changes. A shipment from another organization, or one waiting for approval, is a 404. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, on the shipment, made through the API. &#x60;unmatch_expected_shipment&#x60; undoes it.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param matchExpectedShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> matchExpectedShipmentWithHttpInfo(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull MatchExpectedShipmentRequest matchExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return matchExpectedShipmentWithHttpInfo(expectedShipmentId, matchExpectedShipmentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Match an expected container to its shipment
   * Use this when a planned expected container turned out to be a tracked shipment. The container becomes &#x60;matched&#x60;, the proformas held on it are copied onto the shipment as documents (the originals stay on the container) and the other suggestions for it are discarded for good. A &#x60;shipment_id&#x60; that is malformed is a 400. Nothing is read by AI and nothing is sent. Matching a container to the shipment it is already matched to is the same answer. A container matched to another shipment, or cancelled, is a 400 &#x60;not_planned&#x60;; a shipment that already holds all the containers it can is a 400 &#x60;shipment_full&#x60; (the page lets a person pick it anyway; the API does not); a proforma gone from storage is a 400 &#x60;file_missing&#x60; and nothing changes. A shipment from another organization, or one waiting for approval, is a 404. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.matched&#x60;, on the shipment, made through the API. &#x60;unmatch_expected_shipment&#x60; undoes it.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param matchExpectedShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> matchExpectedShipmentWithHttpInfo(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull MatchExpectedShipmentRequest matchExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = matchExpectedShipmentRequestBuilder(expectedShipmentId, matchExpectedShipmentRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("matchExpectedShipment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ExpectedShipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ExpectedShipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ExpectedShipment>() {});
        

        return new ApiResponse<ExpectedShipment>(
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

  private HttpRequest.Builder matchExpectedShipmentRequestBuilder(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull MatchExpectedShipmentRequest matchExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'expectedShipmentId' is set
    if (expectedShipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'expectedShipmentId' when calling matchExpectedShipment");
    }
    // verify the required parameter 'matchExpectedShipmentRequest' is set
    if (matchExpectedShipmentRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'matchExpectedShipmentRequest' when calling matchExpectedShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/expected_shipments/{expected_shipment_id}/match"
        .replace("{expected_shipment_id}", ApiClient.urlEncode(expectedShipmentId.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(matchExpectedShipmentRequest);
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


  public static final class APIMatchExpectedShipmentRequest {
    @jakarta.annotation.Nonnull
    private String expectedShipmentId; // The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private MatchExpectedShipmentRequest matchExpectedShipmentRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIMatchExpectedShipmentRequest(Builder builder) {
      this.expectedShipmentId = builder.expectedShipmentId;
      this.matchExpectedShipmentRequest = builder.matchExpectedShipmentRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String expectedShipmentId() {
      return expectedShipmentId;
    }
    @jakarta.annotation.Nonnull
    public MatchExpectedShipmentRequest matchExpectedShipmentRequest() {
      return matchExpectedShipmentRequest;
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
      private String expectedShipmentId;
      private MatchExpectedShipmentRequest matchExpectedShipmentRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder expectedShipmentId(@jakarta.annotation.Nonnull String expectedShipmentId) {
        this.expectedShipmentId = expectedShipmentId;
        return this;
      }
      public Builder matchExpectedShipmentRequest(@jakarta.annotation.Nonnull MatchExpectedShipmentRequest matchExpectedShipmentRequest) {
        this.matchExpectedShipmentRequest = matchExpectedShipmentRequest;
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
      public APIMatchExpectedShipmentRequest build() {
        return new APIMatchExpectedShipmentRequest(this);
      }
    }
  }

  /**
   * Reject a suggested match for an expected container
   * Use this when the user says a shipment Trackberry suggested is not the expected container. The suggestion is set aside for good and is not offered for this container again; the container stays planned. A suggestion already set aside is the same answer. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.suggestion_dismissed&#x60;, on the shipment, made through the API.
   * @param apiRequest {@link APIRejectExpectedShipmentSuggestionRequest}
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment rejectExpectedShipmentSuggestion(APIRejectExpectedShipmentSuggestionRequest apiRequest) throws ApiException {
    return rejectExpectedShipmentSuggestion(apiRequest, null);
  }

  /**
   * Reject a suggested match for an expected container
   * Use this when the user says a shipment Trackberry suggested is not the expected container. The suggestion is set aside for good and is not offered for this container again; the container stays planned. A suggestion already set aside is the same answer. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.suggestion_dismissed&#x60;, on the shipment, made through the API.
   * @param apiRequest {@link APIRejectExpectedShipmentSuggestionRequest}
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment rejectExpectedShipmentSuggestion(APIRejectExpectedShipmentSuggestionRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String expectedShipmentId = apiRequest.expectedShipmentId();
    @jakarta.annotation.Nonnull
    String suggestionId = apiRequest.suggestionId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return rejectExpectedShipmentSuggestion(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Reject a suggested match for an expected container
   * Use this when the user says a shipment Trackberry suggested is not the expected container. The suggestion is set aside for good and is not offered for this container again; the container stays planned. A suggestion already set aside is the same answer. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.suggestion_dismissed&#x60;, on the shipment, made through the API.
   * @param apiRequest {@link APIRejectExpectedShipmentSuggestionRequest}
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> rejectExpectedShipmentSuggestionWithHttpInfo(APIRejectExpectedShipmentSuggestionRequest apiRequest) throws ApiException {
    return rejectExpectedShipmentSuggestionWithHttpInfo(apiRequest, null);
  }

  /**
   * Reject a suggested match for an expected container
   * Use this when the user says a shipment Trackberry suggested is not the expected container. The suggestion is set aside for good and is not offered for this container again; the container stays planned. A suggestion already set aside is the same answer. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.suggestion_dismissed&#x60;, on the shipment, made through the API.
   * @param apiRequest {@link APIRejectExpectedShipmentSuggestionRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> rejectExpectedShipmentSuggestionWithHttpInfo(APIRejectExpectedShipmentSuggestionRequest apiRequest, Map<String, String> headers) throws ApiException {
    String expectedShipmentId = apiRequest.expectedShipmentId();
    String suggestionId = apiRequest.suggestionId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return rejectExpectedShipmentSuggestionWithHttpInfo(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Reject a suggested match for an expected container
   * Use this when the user says a shipment Trackberry suggested is not the expected container. The suggestion is set aside for good and is not offered for this container again; the container stays planned. A suggestion already set aside is the same answer. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.suggestion_dismissed&#x60;, on the shipment, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param suggestionId The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment rejectExpectedShipmentSuggestion(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return rejectExpectedShipmentSuggestion(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Reject a suggested match for an expected container
   * Use this when the user says a shipment Trackberry suggested is not the expected container. The suggestion is set aside for good and is not offered for this container again; the container stays planned. A suggestion already set aside is the same answer. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.suggestion_dismissed&#x60;, on the shipment, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param suggestionId The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment rejectExpectedShipmentSuggestion(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ExpectedShipment> localVarResponse = rejectExpectedShipmentSuggestionWithHttpInfo(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Reject a suggested match for an expected container
   * Use this when the user says a shipment Trackberry suggested is not the expected container. The suggestion is set aside for good and is not offered for this container again; the container stays planned. A suggestion already set aside is the same answer. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.suggestion_dismissed&#x60;, on the shipment, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param suggestionId The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> rejectExpectedShipmentSuggestionWithHttpInfo(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return rejectExpectedShipmentSuggestionWithHttpInfo(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Reject a suggested match for an expected container
   * Use this when the user says a shipment Trackberry suggested is not the expected container. The suggestion is set aside for good and is not offered for this container again; the container stays planned. A suggestion already set aside is the same answer. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.suggestion_dismissed&#x60;, on the shipment, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param suggestionId The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> rejectExpectedShipmentSuggestionWithHttpInfo(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = rejectExpectedShipmentSuggestionRequestBuilder(expectedShipmentId, suggestionId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("rejectExpectedShipmentSuggestion", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ExpectedShipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ExpectedShipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ExpectedShipment>() {});
        

        return new ApiResponse<ExpectedShipment>(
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

  private HttpRequest.Builder rejectExpectedShipmentSuggestionRequestBuilder(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nonnull String suggestionId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'expectedShipmentId' is set
    if (expectedShipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'expectedShipmentId' when calling rejectExpectedShipmentSuggestion");
    }
    // verify the required parameter 'suggestionId' is set
    if (suggestionId == null) {
      throw new ApiException(400, "Missing the required parameter 'suggestionId' when calling rejectExpectedShipmentSuggestion");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling rejectExpectedShipmentSuggestion");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/expected_shipments/{expected_shipment_id}/suggestions/{suggestion_id}/rejection"
        .replace("{expected_shipment_id}", ApiClient.urlEncode(expectedShipmentId.toString()))
        .replace("{suggestion_id}", ApiClient.urlEncode(suggestionId.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(requestBody);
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


  public static final class APIRejectExpectedShipmentSuggestionRequest {
    @jakarta.annotation.Nonnull
    private String expectedShipmentId; // The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private String suggestionId; // The suggestion id (&#x60;esg_&#x60; prefix), from the container&#39;s &#x60;suggestions&#x60;. One of another container, another organization or a shipment the API cannot show is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRejectExpectedShipmentSuggestionRequest(Builder builder) {
      this.expectedShipmentId = builder.expectedShipmentId;
      this.suggestionId = builder.suggestionId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String expectedShipmentId() {
      return expectedShipmentId;
    }
    @jakarta.annotation.Nonnull
    public String suggestionId() {
      return suggestionId;
    }
    @jakarta.annotation.Nonnull
    public Map<String, Object> requestBody() {
      return requestBody;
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
      private String expectedShipmentId;
      private String suggestionId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder expectedShipmentId(@jakarta.annotation.Nonnull String expectedShipmentId) {
        this.expectedShipmentId = expectedShipmentId;
        return this;
      }
      public Builder suggestionId(@jakarta.annotation.Nonnull String suggestionId) {
        this.suggestionId = suggestionId;
        return this;
      }
      public Builder requestBody(@jakarta.annotation.Nonnull Map<String, Object> requestBody) {
        this.requestBody = requestBody;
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
      public APIRejectExpectedShipmentSuggestionRequest build() {
        return new APIRejectExpectedShipmentSuggestionRequest(this);
      }
    }
  }

  /**
   * Remove what a supplier calls a product
   * Use this to unmap a supplier&#39;s code from a product: a line with that code is then no longer read as the product, and lines already on shipments that it had confirmed are matched again. It is a hard delete (a second delete is a 404); add it again with &#x60;add_product_supplier_reference&#x60;. Answers with the product as it is now. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.deleted&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveProductSupplierReferenceRequest}
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product removeProductSupplierReference(APIRemoveProductSupplierReferenceRequest apiRequest) throws ApiException {
    return removeProductSupplierReference(apiRequest, null);
  }

  /**
   * Remove what a supplier calls a product
   * Use this to unmap a supplier&#39;s code from a product: a line with that code is then no longer read as the product, and lines already on shipments that it had confirmed are matched again. It is a hard delete (a second delete is a 404); add it again with &#x60;add_product_supplier_reference&#x60;. Answers with the product as it is now. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.deleted&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveProductSupplierReferenceRequest}
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product removeProductSupplierReference(APIRemoveProductSupplierReferenceRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return removeProductSupplierReference(id, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Remove what a supplier calls a product
   * Use this to unmap a supplier&#39;s code from a product: a line with that code is then no longer read as the product, and lines already on shipments that it had confirmed are matched again. It is a hard delete (a second delete is a 404); add it again with &#x60;add_product_supplier_reference&#x60;. Answers with the product as it is now. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.deleted&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveProductSupplierReferenceRequest}
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> removeProductSupplierReferenceWithHttpInfo(APIRemoveProductSupplierReferenceRequest apiRequest) throws ApiException {
    return removeProductSupplierReferenceWithHttpInfo(apiRequest, null);
  }

  /**
   * Remove what a supplier calls a product
   * Use this to unmap a supplier&#39;s code from a product: a line with that code is then no longer read as the product, and lines already on shipments that it had confirmed are matched again. It is a hard delete (a second delete is a 404); add it again with &#x60;add_product_supplier_reference&#x60;. Answers with the product as it is now. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.deleted&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveProductSupplierReferenceRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> removeProductSupplierReferenceWithHttpInfo(APIRemoveProductSupplierReferenceRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return removeProductSupplierReferenceWithHttpInfo(id, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Remove what a supplier calls a product
   * Use this to unmap a supplier&#39;s code from a product: a line with that code is then no longer read as the product, and lines already on shipments that it had confirmed are matched again. It is a hard delete (a second delete is a 404); add it again with &#x60;add_product_supplier_reference&#x60;. Answers with the product as it is now. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.deleted&#x60;, made through the API.
   * @param id The supplier reference id, starting with &#x60;prf_&#x60;, from a product&#39;s &#x60;supplier_references&#x60;. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product removeProductSupplierReference(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return removeProductSupplierReference(id, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Remove what a supplier calls a product
   * Use this to unmap a supplier&#39;s code from a product: a line with that code is then no longer read as the product, and lines already on shipments that it had confirmed are matched again. It is a hard delete (a second delete is a 404); add it again with &#x60;add_product_supplier_reference&#x60;. Answers with the product as it is now. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.deleted&#x60;, made through the API.
   * @param id The supplier reference id, starting with &#x60;prf_&#x60;, from a product&#39;s &#x60;supplier_references&#x60;. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product removeProductSupplierReference(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Product> localVarResponse = removeProductSupplierReferenceWithHttpInfo(id, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Remove what a supplier calls a product
   * Use this to unmap a supplier&#39;s code from a product: a line with that code is then no longer read as the product, and lines already on shipments that it had confirmed are matched again. It is a hard delete (a second delete is a 404); add it again with &#x60;add_product_supplier_reference&#x60;. Answers with the product as it is now. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.deleted&#x60;, made through the API.
   * @param id The supplier reference id, starting with &#x60;prf_&#x60;, from a product&#39;s &#x60;supplier_references&#x60;. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> removeProductSupplierReferenceWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return removeProductSupplierReferenceWithHttpInfo(id, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Remove what a supplier calls a product
   * Use this to unmap a supplier&#39;s code from a product: a line with that code is then no longer read as the product, and lines already on shipments that it had confirmed are matched again. It is a hard delete (a second delete is a 404); add it again with &#x60;add_product_supplier_reference&#x60;. Answers with the product as it is now. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;product_reference.deleted&#x60;, made through the API.
   * @param id The supplier reference id, starting with &#x60;prf_&#x60;, from a product&#39;s &#x60;supplier_references&#x60;. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> removeProductSupplierReferenceWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = removeProductSupplierReferenceRequestBuilder(id, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("removeProductSupplierReference", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Product>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Product responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Product>() {});
        

        return new ApiResponse<Product>(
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

  private HttpRequest.Builder removeProductSupplierReferenceRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling removeProductSupplierReference");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/supplier_references/{id}"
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


  public static final class APIRemoveProductSupplierReferenceRequest {
    @jakarta.annotation.Nonnull
    private String id; // The supplier reference id, starting with &#x60;prf_&#x60;, from a product&#39;s &#x60;supplier_references&#x60;. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRemoveProductSupplierReferenceRequest(Builder builder) {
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
      public APIRemoveProductSupplierReferenceRequest build() {
        return new APIRemoveProductSupplierReferenceRequest(this);
      }
    }
  }

  /**
   * Undo the match of an expected container
   * Use this when a container was matched to the wrong shipment. The container goes back to &#x60;planned&#x60; and forgets its shipment; the proformas copied onto the shipment stay there as documents, and the container can be matched again. A container that is not matched changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.unmatched&#x60;, on the shipment, made through the API.
   * @param apiRequest {@link APIUnmatchExpectedShipmentRequest}
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment unmatchExpectedShipment(APIUnmatchExpectedShipmentRequest apiRequest) throws ApiException {
    return unmatchExpectedShipment(apiRequest, null);
  }

  /**
   * Undo the match of an expected container
   * Use this when a container was matched to the wrong shipment. The container goes back to &#x60;planned&#x60; and forgets its shipment; the proformas copied onto the shipment stay there as documents, and the container can be matched again. A container that is not matched changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.unmatched&#x60;, on the shipment, made through the API.
   * @param apiRequest {@link APIUnmatchExpectedShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment unmatchExpectedShipment(APIUnmatchExpectedShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String expectedShipmentId = apiRequest.expectedShipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return unmatchExpectedShipment(expectedShipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Undo the match of an expected container
   * Use this when a container was matched to the wrong shipment. The container goes back to &#x60;planned&#x60; and forgets its shipment; the proformas copied onto the shipment stay there as documents, and the container can be matched again. A container that is not matched changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.unmatched&#x60;, on the shipment, made through the API.
   * @param apiRequest {@link APIUnmatchExpectedShipmentRequest}
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> unmatchExpectedShipmentWithHttpInfo(APIUnmatchExpectedShipmentRequest apiRequest) throws ApiException {
    return unmatchExpectedShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Undo the match of an expected container
   * Use this when a container was matched to the wrong shipment. The container goes back to &#x60;planned&#x60; and forgets its shipment; the proformas copied onto the shipment stay there as documents, and the container can be matched again. A container that is not matched changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.unmatched&#x60;, on the shipment, made through the API.
   * @param apiRequest {@link APIUnmatchExpectedShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> unmatchExpectedShipmentWithHttpInfo(APIUnmatchExpectedShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String expectedShipmentId = apiRequest.expectedShipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return unmatchExpectedShipmentWithHttpInfo(expectedShipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Undo the match of an expected container
   * Use this when a container was matched to the wrong shipment. The container goes back to &#x60;planned&#x60; and forgets its shipment; the proformas copied onto the shipment stay there as documents, and the container can be matched again. A container that is not matched changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.unmatched&#x60;, on the shipment, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment unmatchExpectedShipment(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unmatchExpectedShipment(expectedShipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Undo the match of an expected container
   * Use this when a container was matched to the wrong shipment. The container goes back to &#x60;planned&#x60; and forgets its shipment; the proformas copied onto the shipment stay there as documents, and the container can be matched again. A container that is not matched changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.unmatched&#x60;, on the shipment, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment unmatchExpectedShipment(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ExpectedShipment> localVarResponse = unmatchExpectedShipmentWithHttpInfo(expectedShipmentId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Undo the match of an expected container
   * Use this when a container was matched to the wrong shipment. The container goes back to &#x60;planned&#x60; and forgets its shipment; the proformas copied onto the shipment stay there as documents, and the container can be matched again. A container that is not matched changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.unmatched&#x60;, on the shipment, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> unmatchExpectedShipmentWithHttpInfo(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unmatchExpectedShipmentWithHttpInfo(expectedShipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Undo the match of an expected container
   * Use this when a container was matched to the wrong shipment. The container goes back to &#x60;planned&#x60; and forgets its shipment; the proformas copied onto the shipment stay there as documents, and the container can be matched again. A container that is not matched changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.unmatched&#x60;, on the shipment, made through the API.
   * @param expectedShipmentId The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> unmatchExpectedShipmentWithHttpInfo(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = unmatchExpectedShipmentRequestBuilder(expectedShipmentId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("unmatchExpectedShipment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ExpectedShipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ExpectedShipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ExpectedShipment>() {});
        

        return new ApiResponse<ExpectedShipment>(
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

  private HttpRequest.Builder unmatchExpectedShipmentRequestBuilder(@jakarta.annotation.Nonnull String expectedShipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'expectedShipmentId' is set
    if (expectedShipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'expectedShipmentId' when calling unmatchExpectedShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/expected_shipments/{expected_shipment_id}/match"
        .replace("{expected_shipment_id}", ApiClient.urlEncode(expectedShipmentId.toString()));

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


  public static final class APIUnmatchExpectedShipmentRequest {
    @jakarta.annotation.Nonnull
    private String expectedShipmentId; // The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUnmatchExpectedShipmentRequest(Builder builder) {
      this.expectedShipmentId = builder.expectedShipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String expectedShipmentId() {
      return expectedShipmentId;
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
      private String expectedShipmentId;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder expectedShipmentId(@jakarta.annotation.Nonnull String expectedShipmentId) {
        this.expectedShipmentId = expectedShipmentId;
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
      public APIUnmatchExpectedShipmentRequest build() {
        return new APIUnmatchExpectedShipmentRequest(this);
      }
    }
  }

  /**
   * Change an expected container
   * Use this to correct what was planned: the supplier, order number, produce, variety, calibre, boxes, pallets, week, origin, destination, price or notes. Send only the fields to change; the rest stay. What it replaces is gone, and &#x60;null&#x60; clears a field that can be empty (&#x60;expected_week_start&#x60; and &#x60;price_basis&#x60; cannot be). It works on a container in any status, as the page&#39;s edit form does, and does not match or cancel it. Sending the values it already has changes nothing and records nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.updated&#x60;, naming the fields, made through the API.
   * @param apiRequest {@link APIUpdateExpectedShipmentRequest}
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment updateExpectedShipment(APIUpdateExpectedShipmentRequest apiRequest) throws ApiException {
    return updateExpectedShipment(apiRequest, null);
  }

  /**
   * Change an expected container
   * Use this to correct what was planned: the supplier, order number, produce, variety, calibre, boxes, pallets, week, origin, destination, price or notes. Send only the fields to change; the rest stay. What it replaces is gone, and &#x60;null&#x60; clears a field that can be empty (&#x60;expected_week_start&#x60; and &#x60;price_basis&#x60; cannot be). It works on a container in any status, as the page&#39;s edit form does, and does not match or cancel it. Sending the values it already has changes nothing and records nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.updated&#x60;, naming the fields, made through the API.
   * @param apiRequest {@link APIUpdateExpectedShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment updateExpectedShipment(APIUpdateExpectedShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    UpdateExpectedShipmentRequest updateExpectedShipmentRequest = apiRequest.updateExpectedShipmentRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateExpectedShipment(id, updateExpectedShipmentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change an expected container
   * Use this to correct what was planned: the supplier, order number, produce, variety, calibre, boxes, pallets, week, origin, destination, price or notes. Send only the fields to change; the rest stay. What it replaces is gone, and &#x60;null&#x60; clears a field that can be empty (&#x60;expected_week_start&#x60; and &#x60;price_basis&#x60; cannot be). It works on a container in any status, as the page&#39;s edit form does, and does not match or cancel it. Sending the values it already has changes nothing and records nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.updated&#x60;, naming the fields, made through the API.
   * @param apiRequest {@link APIUpdateExpectedShipmentRequest}
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> updateExpectedShipmentWithHttpInfo(APIUpdateExpectedShipmentRequest apiRequest) throws ApiException {
    return updateExpectedShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Change an expected container
   * Use this to correct what was planned: the supplier, order number, produce, variety, calibre, boxes, pallets, week, origin, destination, price or notes. Send only the fields to change; the rest stay. What it replaces is gone, and &#x60;null&#x60; clears a field that can be empty (&#x60;expected_week_start&#x60; and &#x60;price_basis&#x60; cannot be). It works on a container in any status, as the page&#39;s edit form does, and does not match or cancel it. Sending the values it already has changes nothing and records nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.updated&#x60;, naming the fields, made through the API.
   * @param apiRequest {@link APIUpdateExpectedShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> updateExpectedShipmentWithHttpInfo(APIUpdateExpectedShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    UpdateExpectedShipmentRequest updateExpectedShipmentRequest = apiRequest.updateExpectedShipmentRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateExpectedShipmentWithHttpInfo(id, updateExpectedShipmentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change an expected container
   * Use this to correct what was planned: the supplier, order number, produce, variety, calibre, boxes, pallets, week, origin, destination, price or notes. Send only the fields to change; the rest stay. What it replaces is gone, and &#x60;null&#x60; clears a field that can be empty (&#x60;expected_week_start&#x60; and &#x60;price_basis&#x60; cannot be). It works on a container in any status, as the page&#39;s edit form does, and does not match or cancel it. Sending the values it already has changes nothing and records nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.updated&#x60;, naming the fields, made through the API.
   * @param id The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateExpectedShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment updateExpectedShipment(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateExpectedShipmentRequest updateExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateExpectedShipment(id, updateExpectedShipmentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change an expected container
   * Use this to correct what was planned: the supplier, order number, produce, variety, calibre, boxes, pallets, week, origin, destination, price or notes. Send only the fields to change; the rest stay. What it replaces is gone, and &#x60;null&#x60; clears a field that can be empty (&#x60;expected_week_start&#x60; and &#x60;price_basis&#x60; cannot be). It works on a container in any status, as the page&#39;s edit form does, and does not match or cancel it. Sending the values it already has changes nothing and records nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.updated&#x60;, naming the fields, made through the API.
   * @param id The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateExpectedShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ExpectedShipment
   * @throws ApiException if fails to make API call
   */
  public ExpectedShipment updateExpectedShipment(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateExpectedShipmentRequest updateExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ExpectedShipment> localVarResponse = updateExpectedShipmentWithHttpInfo(id, updateExpectedShipmentRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Change an expected container
   * Use this to correct what was planned: the supplier, order number, produce, variety, calibre, boxes, pallets, week, origin, destination, price or notes. Send only the fields to change; the rest stay. What it replaces is gone, and &#x60;null&#x60; clears a field that can be empty (&#x60;expected_week_start&#x60; and &#x60;price_basis&#x60; cannot be). It works on a container in any status, as the page&#39;s edit form does, and does not match or cancel it. Sending the values it already has changes nothing and records nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.updated&#x60;, naming the fields, made through the API.
   * @param id The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateExpectedShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> updateExpectedShipmentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateExpectedShipmentRequest updateExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateExpectedShipmentWithHttpInfo(id, updateExpectedShipmentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change an expected container
   * Use this to correct what was planned: the supplier, order number, produce, variety, calibre, boxes, pallets, week, origin, destination, price or notes. Send only the fields to change; the rest stay. What it replaces is gone, and &#x60;null&#x60; clears a field that can be empty (&#x60;expected_week_start&#x60; and &#x60;price_basis&#x60; cannot be). It works on a container in any status, as the page&#39;s edit form does, and does not match or cancel it. Sending the values it already has changes nothing and records nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;expected_shipment.updated&#x60;, naming the fields, made through the API.
   * @param id The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateExpectedShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ExpectedShipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ExpectedShipment> updateExpectedShipmentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateExpectedShipmentRequest updateExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = updateExpectedShipmentRequestBuilder(id, updateExpectedShipmentRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("updateExpectedShipment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ExpectedShipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ExpectedShipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ExpectedShipment>() {});
        

        return new ApiResponse<ExpectedShipment>(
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

  private HttpRequest.Builder updateExpectedShipmentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateExpectedShipmentRequest updateExpectedShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling updateExpectedShipment");
    }
    // verify the required parameter 'updateExpectedShipmentRequest' is set
    if (updateExpectedShipmentRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'updateExpectedShipmentRequest' when calling updateExpectedShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/expected_shipments/{id}"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(updateExpectedShipmentRequest);
      localVarRequestBuilder.method("PATCH", HttpRequest.BodyPublishers.ofByteArray(localVarPostBody));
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


  public static final class APIUpdateExpectedShipmentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The expected container id (&#x60;exs_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private UpdateExpectedShipmentRequest updateExpectedShipmentRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUpdateExpectedShipmentRequest(Builder builder) {
      this.id = builder.id;
      this.updateExpectedShipmentRequest = builder.updateExpectedShipmentRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public UpdateExpectedShipmentRequest updateExpectedShipmentRequest() {
      return updateExpectedShipmentRequest;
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
      private UpdateExpectedShipmentRequest updateExpectedShipmentRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder updateExpectedShipmentRequest(@jakarta.annotation.Nonnull UpdateExpectedShipmentRequest updateExpectedShipmentRequest) {
        this.updateExpectedShipmentRequest = updateExpectedShipmentRequest;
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
      public APIUpdateExpectedShipmentRequest build() {
        return new APIUpdateExpectedShipmentRequest(this);
      }
    }
  }

  /**
   * Change a product
   * Use this to change a product&#39;s SKU, description or unit, its ERP numbers, the attributes pallet lines are matched to it by, or whether it is discontinued. Send only the fields to change; the rest stay. What it replaces is gone, and null clears a description, a unit, a number or an attribute. A cleared attribute matches any value, so the product then covers more lines. Sending the values it already has changes nothing and records nothing. A new SKU that another product already has is a 400 with code &#x60;product_exists&#x60;, naming that product; ERP numbers another active product has are a 400 with code &#x60;duplicate_erp_number&#x60;. Giving ERP numbers to a product that had none needs all five attributes in the same request (&#x60;erp_attributes_incomplete&#x60; otherwise). &#x60;discontinued: true&#x60; flags a product the ERP no longer carries: it stays in the catalogue, and pallet lines are no longer matched to it by its attributes or by a size in its description. A supplier&#39;s reference to it still resolves to it, and a later product import that still lists its SKU reinstates it. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;article.updated&#x60;, with the names of what changed and the previous SKU when it changed, made through the API.
   * @param apiRequest {@link APIUpdateProductRequest}
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product updateProduct(APIUpdateProductRequest apiRequest) throws ApiException {
    return updateProduct(apiRequest, null);
  }

  /**
   * Change a product
   * Use this to change a product&#39;s SKU, description or unit, its ERP numbers, the attributes pallet lines are matched to it by, or whether it is discontinued. Send only the fields to change; the rest stay. What it replaces is gone, and null clears a description, a unit, a number or an attribute. A cleared attribute matches any value, so the product then covers more lines. Sending the values it already has changes nothing and records nothing. A new SKU that another product already has is a 400 with code &#x60;product_exists&#x60;, naming that product; ERP numbers another active product has are a 400 with code &#x60;duplicate_erp_number&#x60;. Giving ERP numbers to a product that had none needs all five attributes in the same request (&#x60;erp_attributes_incomplete&#x60; otherwise). &#x60;discontinued: true&#x60; flags a product the ERP no longer carries: it stays in the catalogue, and pallet lines are no longer matched to it by its attributes or by a size in its description. A supplier&#39;s reference to it still resolves to it, and a later product import that still lists its SKU reinstates it. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;article.updated&#x60;, with the names of what changed and the previous SKU when it changed, made through the API.
   * @param apiRequest {@link APIUpdateProductRequest}
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product updateProduct(APIUpdateProductRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    UpdateProductRequest updateProductRequest = apiRequest.updateProductRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateProduct(id, updateProductRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change a product
   * Use this to change a product&#39;s SKU, description or unit, its ERP numbers, the attributes pallet lines are matched to it by, or whether it is discontinued. Send only the fields to change; the rest stay. What it replaces is gone, and null clears a description, a unit, a number or an attribute. A cleared attribute matches any value, so the product then covers more lines. Sending the values it already has changes nothing and records nothing. A new SKU that another product already has is a 400 with code &#x60;product_exists&#x60;, naming that product; ERP numbers another active product has are a 400 with code &#x60;duplicate_erp_number&#x60;. Giving ERP numbers to a product that had none needs all five attributes in the same request (&#x60;erp_attributes_incomplete&#x60; otherwise). &#x60;discontinued: true&#x60; flags a product the ERP no longer carries: it stays in the catalogue, and pallet lines are no longer matched to it by its attributes or by a size in its description. A supplier&#39;s reference to it still resolves to it, and a later product import that still lists its SKU reinstates it. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;article.updated&#x60;, with the names of what changed and the previous SKU when it changed, made through the API.
   * @param apiRequest {@link APIUpdateProductRequest}
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> updateProductWithHttpInfo(APIUpdateProductRequest apiRequest) throws ApiException {
    return updateProductWithHttpInfo(apiRequest, null);
  }

  /**
   * Change a product
   * Use this to change a product&#39;s SKU, description or unit, its ERP numbers, the attributes pallet lines are matched to it by, or whether it is discontinued. Send only the fields to change; the rest stay. What it replaces is gone, and null clears a description, a unit, a number or an attribute. A cleared attribute matches any value, so the product then covers more lines. Sending the values it already has changes nothing and records nothing. A new SKU that another product already has is a 400 with code &#x60;product_exists&#x60;, naming that product; ERP numbers another active product has are a 400 with code &#x60;duplicate_erp_number&#x60;. Giving ERP numbers to a product that had none needs all five attributes in the same request (&#x60;erp_attributes_incomplete&#x60; otherwise). &#x60;discontinued: true&#x60; flags a product the ERP no longer carries: it stays in the catalogue, and pallet lines are no longer matched to it by its attributes or by a size in its description. A supplier&#39;s reference to it still resolves to it, and a later product import that still lists its SKU reinstates it. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;article.updated&#x60;, with the names of what changed and the previous SKU when it changed, made through the API.
   * @param apiRequest {@link APIUpdateProductRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> updateProductWithHttpInfo(APIUpdateProductRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    UpdateProductRequest updateProductRequest = apiRequest.updateProductRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateProductWithHttpInfo(id, updateProductRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change a product
   * Use this to change a product&#39;s SKU, description or unit, its ERP numbers, the attributes pallet lines are matched to it by, or whether it is discontinued. Send only the fields to change; the rest stay. What it replaces is gone, and null clears a description, a unit, a number or an attribute. A cleared attribute matches any value, so the product then covers more lines. Sending the values it already has changes nothing and records nothing. A new SKU that another product already has is a 400 with code &#x60;product_exists&#x60;, naming that product; ERP numbers another active product has are a 400 with code &#x60;duplicate_erp_number&#x60;. Giving ERP numbers to a product that had none needs all five attributes in the same request (&#x60;erp_attributes_incomplete&#x60; otherwise). &#x60;discontinued: true&#x60; flags a product the ERP no longer carries: it stays in the catalogue, and pallet lines are no longer matched to it by its attributes or by a size in its description. A supplier&#39;s reference to it still resolves to it, and a later product import that still lists its SKU reinstates it. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;article.updated&#x60;, with the names of what changed and the previous SKU when it changed, made through the API.
   * @param id The product id, starting with &#x60;prd_&#x60;. (required)
   * @param updateProductRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product updateProduct(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateProductRequest updateProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateProduct(id, updateProductRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change a product
   * Use this to change a product&#39;s SKU, description or unit, its ERP numbers, the attributes pallet lines are matched to it by, or whether it is discontinued. Send only the fields to change; the rest stay. What it replaces is gone, and null clears a description, a unit, a number or an attribute. A cleared attribute matches any value, so the product then covers more lines. Sending the values it already has changes nothing and records nothing. A new SKU that another product already has is a 400 with code &#x60;product_exists&#x60;, naming that product; ERP numbers another active product has are a 400 with code &#x60;duplicate_erp_number&#x60;. Giving ERP numbers to a product that had none needs all five attributes in the same request (&#x60;erp_attributes_incomplete&#x60; otherwise). &#x60;discontinued: true&#x60; flags a product the ERP no longer carries: it stays in the catalogue, and pallet lines are no longer matched to it by its attributes or by a size in its description. A supplier&#39;s reference to it still resolves to it, and a later product import that still lists its SKU reinstates it. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;article.updated&#x60;, with the names of what changed and the previous SKU when it changed, made through the API.
   * @param id The product id, starting with &#x60;prd_&#x60;. (required)
   * @param updateProductRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Product
   * @throws ApiException if fails to make API call
   */
  public Product updateProduct(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateProductRequest updateProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Product> localVarResponse = updateProductWithHttpInfo(id, updateProductRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Change a product
   * Use this to change a product&#39;s SKU, description or unit, its ERP numbers, the attributes pallet lines are matched to it by, or whether it is discontinued. Send only the fields to change; the rest stay. What it replaces is gone, and null clears a description, a unit, a number or an attribute. A cleared attribute matches any value, so the product then covers more lines. Sending the values it already has changes nothing and records nothing. A new SKU that another product already has is a 400 with code &#x60;product_exists&#x60;, naming that product; ERP numbers another active product has are a 400 with code &#x60;duplicate_erp_number&#x60;. Giving ERP numbers to a product that had none needs all five attributes in the same request (&#x60;erp_attributes_incomplete&#x60; otherwise). &#x60;discontinued: true&#x60; flags a product the ERP no longer carries: it stays in the catalogue, and pallet lines are no longer matched to it by its attributes or by a size in its description. A supplier&#39;s reference to it still resolves to it, and a later product import that still lists its SKU reinstates it. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;article.updated&#x60;, with the names of what changed and the previous SKU when it changed, made through the API.
   * @param id The product id, starting with &#x60;prd_&#x60;. (required)
   * @param updateProductRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> updateProductWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateProductRequest updateProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateProductWithHttpInfo(id, updateProductRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change a product
   * Use this to change a product&#39;s SKU, description or unit, its ERP numbers, the attributes pallet lines are matched to it by, or whether it is discontinued. Send only the fields to change; the rest stay. What it replaces is gone, and null clears a description, a unit, a number or an attribute. A cleared attribute matches any value, so the product then covers more lines. Sending the values it already has changes nothing and records nothing. A new SKU that another product already has is a 400 with code &#x60;product_exists&#x60;, naming that product; ERP numbers another active product has are a 400 with code &#x60;duplicate_erp_number&#x60;. Giving ERP numbers to a product that had none needs all five attributes in the same request (&#x60;erp_attributes_incomplete&#x60; otherwise). &#x60;discontinued: true&#x60; flags a product the ERP no longer carries: it stays in the catalogue, and pallet lines are no longer matched to it by its attributes or by a size in its description. A supplier&#39;s reference to it still resolves to it, and a later product import that still lists its SKU reinstates it. Only for an organization that keeps a product catalogue (&#x60;product_catalogue_disabled&#x60; otherwise). Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;article.updated&#x60;, with the names of what changed and the previous SKU when it changed, made through the API.
   * @param id The product id, starting with &#x60;prd_&#x60;. (required)
   * @param updateProductRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Product&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Product> updateProductWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateProductRequest updateProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = updateProductRequestBuilder(id, updateProductRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("updateProduct", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Product>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Product responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Product>() {});
        

        return new ApiResponse<Product>(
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

  private HttpRequest.Builder updateProductRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateProductRequest updateProductRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling updateProduct");
    }
    // verify the required parameter 'updateProductRequest' is set
    if (updateProductRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'updateProductRequest' when calling updateProduct");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/products/{id}"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(updateProductRequest);
      localVarRequestBuilder.method("PATCH", HttpRequest.BodyPublishers.ofByteArray(localVarPostBody));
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


  public static final class APIUpdateProductRequest {
    @jakarta.annotation.Nonnull
    private String id; // The product id, starting with &#x60;prd_&#x60;. (required)
    @jakarta.annotation.Nonnull
    private UpdateProductRequest updateProductRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUpdateProductRequest(Builder builder) {
      this.id = builder.id;
      this.updateProductRequest = builder.updateProductRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public UpdateProductRequest updateProductRequest() {
      return updateProductRequest;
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
      private UpdateProductRequest updateProductRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder updateProductRequest(@jakarta.annotation.Nonnull UpdateProductRequest updateProductRequest) {
        this.updateProductRequest = updateProductRequest;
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
      public APIUpdateProductRequest build() {
        return new APIUpdateProductRequest(this);
      }
    }
  }

}
