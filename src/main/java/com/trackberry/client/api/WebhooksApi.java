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
import com.trackberry.client.model.SendWebhookTestEventRequest;
import com.trackberry.client.model.WebhookDelivery;
import com.trackberry.client.model.WebhookDeliveryList;
import com.trackberry.client.model.WebhookEndpointList;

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
public class WebhooksApi {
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

  public WebhooksApi() {
    this(Configuration.getDefaultApiClient());
  }

  public WebhooksApi(ApiClient apiClient) {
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
   * Get a delivery, with what was sent
   * One delivery of an endpoint&#39;s log, as &#x60;list_webhook_deliveries&#x60; gives it, with &#x60;request_body&#x60;: the event as it was sent (signed headers aside), with anything that looks like a secret masked as in the API request log. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIGetWebhookDeliveryRequest}
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery getWebhookDelivery(APIGetWebhookDeliveryRequest apiRequest) throws ApiException {
    return getWebhookDelivery(apiRequest, null);
  }

  /**
   * Get a delivery, with what was sent
   * One delivery of an endpoint&#39;s log, as &#x60;list_webhook_deliveries&#x60; gives it, with &#x60;request_body&#x60;: the event as it was sent (signed headers aside), with anything that looks like a secret masked as in the API request log. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIGetWebhookDeliveryRequest}
   * @param headers Optional headers to include in the request
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery getWebhookDelivery(APIGetWebhookDeliveryRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String webhookEndpointId = apiRequest.webhookEndpointId();
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getWebhookDelivery(webhookEndpointId, id, trackberryVersion, headers);
  }

  /**
   * Get a delivery, with what was sent
   * One delivery of an endpoint&#39;s log, as &#x60;list_webhook_deliveries&#x60; gives it, with &#x60;request_body&#x60;: the event as it was sent (signed headers aside), with anything that looks like a secret masked as in the API request log. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIGetWebhookDeliveryRequest}
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> getWebhookDeliveryWithHttpInfo(APIGetWebhookDeliveryRequest apiRequest) throws ApiException {
    return getWebhookDeliveryWithHttpInfo(apiRequest, null);
  }

  /**
   * Get a delivery, with what was sent
   * One delivery of an endpoint&#39;s log, as &#x60;list_webhook_deliveries&#x60; gives it, with &#x60;request_body&#x60;: the event as it was sent (signed headers aside), with anything that looks like a secret masked as in the API request log. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIGetWebhookDeliveryRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> getWebhookDeliveryWithHttpInfo(APIGetWebhookDeliveryRequest apiRequest, Map<String, String> headers) throws ApiException {
    String webhookEndpointId = apiRequest.webhookEndpointId();
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getWebhookDeliveryWithHttpInfo(webhookEndpointId, id, trackberryVersion, headers);
  }

  /**
   * Get a delivery, with what was sent
   * One delivery of an endpoint&#39;s log, as &#x60;list_webhook_deliveries&#x60; gives it, with &#x60;request_body&#x60;: the event as it was sent (signed headers aside), with anything that looks like a secret masked as in the API request log. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param id The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery getWebhookDelivery(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getWebhookDelivery(webhookEndpointId, id, trackberryVersion, null);
  }

  /**
   * Get a delivery, with what was sent
   * One delivery of an endpoint&#39;s log, as &#x60;list_webhook_deliveries&#x60; gives it, with &#x60;request_body&#x60;: the event as it was sent (signed headers aside), with anything that looks like a secret masked as in the API request log. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param id The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery getWebhookDelivery(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<WebhookDelivery> localVarResponse = getWebhookDeliveryWithHttpInfo(webhookEndpointId, id, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get a delivery, with what was sent
   * One delivery of an endpoint&#39;s log, as &#x60;list_webhook_deliveries&#x60; gives it, with &#x60;request_body&#x60;: the event as it was sent (signed headers aside), with anything that looks like a secret masked as in the API request log. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param id The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> getWebhookDeliveryWithHttpInfo(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getWebhookDeliveryWithHttpInfo(webhookEndpointId, id, trackberryVersion, null);
  }

  /**
   * Get a delivery, with what was sent
   * One delivery of an endpoint&#39;s log, as &#x60;list_webhook_deliveries&#x60; gives it, with &#x60;request_body&#x60;: the event as it was sent (signed headers aside), with anything that looks like a secret masked as in the API request log. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param id The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> getWebhookDeliveryWithHttpInfo(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getWebhookDeliveryRequestBuilder(webhookEndpointId, id, trackberryVersion, headers);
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
          throw getApiException("getWebhookDelivery", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WebhookDelivery>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WebhookDelivery responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WebhookDelivery>() {});
        

        return new ApiResponse<WebhookDelivery>(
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

  private HttpRequest.Builder getWebhookDeliveryRequestBuilder(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'webhookEndpointId' is set
    if (webhookEndpointId == null) {
      throw new ApiException(400, "Missing the required parameter 'webhookEndpointId' when calling getWebhookDelivery");
    }
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling getWebhookDelivery");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/webhook_endpoints/{webhook_endpoint_id}/deliveries/{id}"
        .replace("{webhook_endpoint_id}", ApiClient.urlEncode(webhookEndpointId.toString()))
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


  public static final class APIGetWebhookDeliveryRequest {
    @jakarta.annotation.Nonnull
    private String webhookEndpointId; // The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private String id; // The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetWebhookDeliveryRequest(Builder builder) {
      this.webhookEndpointId = builder.webhookEndpointId;
      this.id = builder.id;
      this.trackberryVersion = builder.trackberryVersion;
    }
    @jakarta.annotation.Nonnull
    public String webhookEndpointId() {
      return webhookEndpointId;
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
      private String webhookEndpointId;
      private String id;
      private String trackberryVersion;

      public Builder webhookEndpointId(@jakarta.annotation.Nonnull String webhookEndpointId) {
        this.webhookEndpointId = webhookEndpointId;
        return this;
      }
      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public APIGetWebhookDeliveryRequest build() {
        return new APIGetWebhookDeliveryRequest(this);
      }
    }
  }

  /**
   * List an endpoint&#39;s deliveries
   * The delivery log of one endpoint, newest first, keyset paged, over the last 30 days: every event sent to it, test events and redeliveries included, each with its status (&#x60;pending&#x60; while attempts remain, &#x60;succeeded&#x60;, &#x60;failed&#x60;), how many attempts were made, the last response&#39;s status, the start of its body (2 KB, with anything that looks like a secret masked) and how long the last attempt took. Without the request bodies: &#x60;get_webhook_delivery&#x60; gives one. A delivery whose &#x60;event_id&#x60; you already handled is a retry or a redelivery of that event. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListWebhookDeliveriesRequest}
   * @return WebhookDeliveryList
   * @throws ApiException if fails to make API call
   */
  public WebhookDeliveryList listWebhookDeliveries(APIListWebhookDeliveriesRequest apiRequest) throws ApiException {
    return listWebhookDeliveries(apiRequest, null);
  }

  /**
   * List an endpoint&#39;s deliveries
   * The delivery log of one endpoint, newest first, keyset paged, over the last 30 days: every event sent to it, test events and redeliveries included, each with its status (&#x60;pending&#x60; while attempts remain, &#x60;succeeded&#x60;, &#x60;failed&#x60;), how many attempts were made, the last response&#39;s status, the start of its body (2 KB, with anything that looks like a secret masked) and how long the last attempt took. Without the request bodies: &#x60;get_webhook_delivery&#x60; gives one. A delivery whose &#x60;event_id&#x60; you already handled is a retry or a redelivery of that event. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListWebhookDeliveriesRequest}
   * @param headers Optional headers to include in the request
   * @return WebhookDeliveryList
   * @throws ApiException if fails to make API call
   */
  public WebhookDeliveryList listWebhookDeliveries(APIListWebhookDeliveriesRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String webhookEndpointId = apiRequest.webhookEndpointId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String status = apiRequest.status();
    @jakarta.annotation.Nullable
    String eventId = apiRequest.eventId();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listWebhookDeliveries(webhookEndpointId, trackberryVersion, limit, status, eventId, startingAfter, headers);
  }

  /**
   * List an endpoint&#39;s deliveries
   * The delivery log of one endpoint, newest first, keyset paged, over the last 30 days: every event sent to it, test events and redeliveries included, each with its status (&#x60;pending&#x60; while attempts remain, &#x60;succeeded&#x60;, &#x60;failed&#x60;), how many attempts were made, the last response&#39;s status, the start of its body (2 KB, with anything that looks like a secret masked) and how long the last attempt took. Without the request bodies: &#x60;get_webhook_delivery&#x60; gives one. A delivery whose &#x60;event_id&#x60; you already handled is a retry or a redelivery of that event. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListWebhookDeliveriesRequest}
   * @return ApiResponse&lt;WebhookDeliveryList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDeliveryList> listWebhookDeliveriesWithHttpInfo(APIListWebhookDeliveriesRequest apiRequest) throws ApiException {
    return listWebhookDeliveriesWithHttpInfo(apiRequest, null);
  }

  /**
   * List an endpoint&#39;s deliveries
   * The delivery log of one endpoint, newest first, keyset paged, over the last 30 days: every event sent to it, test events and redeliveries included, each with its status (&#x60;pending&#x60; while attempts remain, &#x60;succeeded&#x60;, &#x60;failed&#x60;), how many attempts were made, the last response&#39;s status, the start of its body (2 KB, with anything that looks like a secret masked) and how long the last attempt took. Without the request bodies: &#x60;get_webhook_delivery&#x60; gives one. A delivery whose &#x60;event_id&#x60; you already handled is a retry or a redelivery of that event. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListWebhookDeliveriesRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookDeliveryList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDeliveryList> listWebhookDeliveriesWithHttpInfo(APIListWebhookDeliveriesRequest apiRequest, Map<String, String> headers) throws ApiException {
    String webhookEndpointId = apiRequest.webhookEndpointId();
    String trackberryVersion = apiRequest.trackberryVersion();
    Integer limit = apiRequest.limit();
    String status = apiRequest.status();
    String eventId = apiRequest.eventId();
    String startingAfter = apiRequest.startingAfter();
    return listWebhookDeliveriesWithHttpInfo(webhookEndpointId, trackberryVersion, limit, status, eventId, startingAfter, headers);
  }

  /**
   * List an endpoint&#39;s deliveries
   * The delivery log of one endpoint, newest first, keyset paged, over the last 30 days: every event sent to it, test events and redeliveries included, each with its status (&#x60;pending&#x60; while attempts remain, &#x60;succeeded&#x60;, &#x60;failed&#x60;), how many attempts were made, the last response&#39;s status, the start of its body (2 KB, with anything that looks like a secret masked) and how long the last attempt took. Without the request bodies: &#x60;get_webhook_delivery&#x60; gives one. A delivery whose &#x60;event_id&#x60; you already handled is a retry or a redelivery of that event. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param status Only deliveries with this status. Anything else is a 400. (optional)
   * @param eventId Only the deliveries of this event (&#x60;evt_...&#x60;), its redeliveries included. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last delivery of the previous page. Must start with &#x60;whd_&#x60;; anything else is a 400. (optional)
   * @return WebhookDeliveryList
   * @throws ApiException if fails to make API call
   */
  public WebhookDeliveryList listWebhookDeliveries(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String eventId, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listWebhookDeliveries(webhookEndpointId, trackberryVersion, limit, status, eventId, startingAfter, null);
  }

  /**
   * List an endpoint&#39;s deliveries
   * The delivery log of one endpoint, newest first, keyset paged, over the last 30 days: every event sent to it, test events and redeliveries included, each with its status (&#x60;pending&#x60; while attempts remain, &#x60;succeeded&#x60;, &#x60;failed&#x60;), how many attempts were made, the last response&#39;s status, the start of its body (2 KB, with anything that looks like a secret masked) and how long the last attempt took. Without the request bodies: &#x60;get_webhook_delivery&#x60; gives one. A delivery whose &#x60;event_id&#x60; you already handled is a retry or a redelivery of that event. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param status Only deliveries with this status. Anything else is a 400. (optional)
   * @param eventId Only the deliveries of this event (&#x60;evt_...&#x60;), its redeliveries included. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last delivery of the previous page. Must start with &#x60;whd_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return WebhookDeliveryList
   * @throws ApiException if fails to make API call
   */
  public WebhookDeliveryList listWebhookDeliveries(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String eventId, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<WebhookDeliveryList> localVarResponse = listWebhookDeliveriesWithHttpInfo(webhookEndpointId, trackberryVersion, limit, status, eventId, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List an endpoint&#39;s deliveries
   * The delivery log of one endpoint, newest first, keyset paged, over the last 30 days: every event sent to it, test events and redeliveries included, each with its status (&#x60;pending&#x60; while attempts remain, &#x60;succeeded&#x60;, &#x60;failed&#x60;), how many attempts were made, the last response&#39;s status, the start of its body (2 KB, with anything that looks like a secret masked) and how long the last attempt took. Without the request bodies: &#x60;get_webhook_delivery&#x60; gives one. A delivery whose &#x60;event_id&#x60; you already handled is a retry or a redelivery of that event. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param status Only deliveries with this status. Anything else is a 400. (optional)
   * @param eventId Only the deliveries of this event (&#x60;evt_...&#x60;), its redeliveries included. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last delivery of the previous page. Must start with &#x60;whd_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;WebhookDeliveryList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDeliveryList> listWebhookDeliveriesWithHttpInfo(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String eventId, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listWebhookDeliveriesWithHttpInfo(webhookEndpointId, trackberryVersion, limit, status, eventId, startingAfter, null);
  }

  /**
   * List an endpoint&#39;s deliveries
   * The delivery log of one endpoint, newest first, keyset paged, over the last 30 days: every event sent to it, test events and redeliveries included, each with its status (&#x60;pending&#x60; while attempts remain, &#x60;succeeded&#x60;, &#x60;failed&#x60;), how many attempts were made, the last response&#39;s status, the start of its body (2 KB, with anything that looks like a secret masked) and how long the last attempt took. Without the request bodies: &#x60;get_webhook_delivery&#x60; gives one. A delivery whose &#x60;event_id&#x60; you already handled is a retry or a redelivery of that event. Admins and owners only. Needs the &#x60;read&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param status Only deliveries with this status. Anything else is a 400. (optional)
   * @param eventId Only the deliveries of this event (&#x60;evt_...&#x60;), its redeliveries included. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last delivery of the previous page. Must start with &#x60;whd_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookDeliveryList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDeliveryList> listWebhookDeliveriesWithHttpInfo(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String eventId, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listWebhookDeliveriesRequestBuilder(webhookEndpointId, trackberryVersion, limit, status, eventId, startingAfter, headers);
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
          throw getApiException("listWebhookDeliveries", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WebhookDeliveryList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WebhookDeliveryList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WebhookDeliveryList>() {});
        

        return new ApiResponse<WebhookDeliveryList>(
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

  private HttpRequest.Builder listWebhookDeliveriesRequestBuilder(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String eventId, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'webhookEndpointId' is set
    if (webhookEndpointId == null) {
      throw new ApiException(400, "Missing the required parameter 'webhookEndpointId' when calling listWebhookDeliveries");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/webhook_endpoints/{webhook_endpoint_id}/deliveries"
        .replace("{webhook_endpoint_id}", ApiClient.urlEncode(webhookEndpointId.toString()));

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "limit";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("limit", limit));
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("status", status));
    localVarQueryParameterBaseName = "event_id";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("event_id", eventId));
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


  public static final class APIListWebhookDeliveriesRequest {
    @jakarta.annotation.Nonnull
    private String webhookEndpointId; // The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String status; // Only deliveries with this status. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String eventId; // Only the deliveries of this event (&#x60;evt_...&#x60;), its redeliveries included. (optional)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last delivery of the previous page. Must start with &#x60;whd_&#x60;; anything else is a 400. (optional)

    private APIListWebhookDeliveriesRequest(Builder builder) {
      this.webhookEndpointId = builder.webhookEndpointId;
      this.trackberryVersion = builder.trackberryVersion;
      this.limit = builder.limit;
      this.status = builder.status;
      this.eventId = builder.eventId;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nonnull
    public String webhookEndpointId() {
      return webhookEndpointId;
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
    public String status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public String eventId() {
      return eventId;
    }
    @jakarta.annotation.Nullable
    public String startingAfter() {
      return startingAfter;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String webhookEndpointId;
      private String trackberryVersion;
      private Integer limit;
      private String status;
      private String eventId;
      private String startingAfter;

      public Builder webhookEndpointId(@jakarta.annotation.Nonnull String webhookEndpointId) {
        this.webhookEndpointId = webhookEndpointId;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder limit(@jakarta.annotation.Nullable Integer limit) {
        this.limit = limit;
        return this;
      }
      public Builder status(@jakarta.annotation.Nullable String status) {
        this.status = status;
        return this;
      }
      public Builder eventId(@jakarta.annotation.Nullable String eventId) {
        this.eventId = eventId;
        return this;
      }
      public Builder startingAfter(@jakarta.annotation.Nullable String startingAfter) {
        this.startingAfter = startingAfter;
        return this;
      }
      public APIListWebhookDeliveriesRequest build() {
        return new APIListWebhookDeliveriesRequest(this);
      }
    }
  }

  /**
   * List the webhook endpoints
   * The organization&#39;s webhook endpoints, oldest first, at most five, so always one page. Use this to find the &#x60;id&#x60; of the endpoint to send a test event to or to read the delivery log of. Endpoints are added, edited and deleted in Trackberry, under Settings, API &amp; webhooks; their signing secret is shown only there. Admins and owners only: any other member&#39;s token is a 403 &#x60;admin_required&#x60;, reads included. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListWebhookEndpointsRequest}
   * @return WebhookEndpointList
   * @throws ApiException if fails to make API call
   */
  public WebhookEndpointList listWebhookEndpoints(APIListWebhookEndpointsRequest apiRequest) throws ApiException {
    return listWebhookEndpoints(apiRequest, null);
  }

  /**
   * List the webhook endpoints
   * The organization&#39;s webhook endpoints, oldest first, at most five, so always one page. Use this to find the &#x60;id&#x60; of the endpoint to send a test event to or to read the delivery log of. Endpoints are added, edited and deleted in Trackberry, under Settings, API &amp; webhooks; their signing secret is shown only there. Admins and owners only: any other member&#39;s token is a 403 &#x60;admin_required&#x60;, reads included. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListWebhookEndpointsRequest}
   * @param headers Optional headers to include in the request
   * @return WebhookEndpointList
   * @throws ApiException if fails to make API call
   */
  public WebhookEndpointList listWebhookEndpoints(APIListWebhookEndpointsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return listWebhookEndpoints(trackberryVersion, headers);
  }

  /**
   * List the webhook endpoints
   * The organization&#39;s webhook endpoints, oldest first, at most five, so always one page. Use this to find the &#x60;id&#x60; of the endpoint to send a test event to or to read the delivery log of. Endpoints are added, edited and deleted in Trackberry, under Settings, API &amp; webhooks; their signing secret is shown only there. Admins and owners only: any other member&#39;s token is a 403 &#x60;admin_required&#x60;, reads included. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListWebhookEndpointsRequest}
   * @return ApiResponse&lt;WebhookEndpointList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookEndpointList> listWebhookEndpointsWithHttpInfo(APIListWebhookEndpointsRequest apiRequest) throws ApiException {
    return listWebhookEndpointsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the webhook endpoints
   * The organization&#39;s webhook endpoints, oldest first, at most five, so always one page. Use this to find the &#x60;id&#x60; of the endpoint to send a test event to or to read the delivery log of. Endpoints are added, edited and deleted in Trackberry, under Settings, API &amp; webhooks; their signing secret is shown only there. Admins and owners only: any other member&#39;s token is a 403 &#x60;admin_required&#x60;, reads included. Needs the &#x60;read&#x60; scope.
   * @param apiRequest {@link APIListWebhookEndpointsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookEndpointList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookEndpointList> listWebhookEndpointsWithHttpInfo(APIListWebhookEndpointsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    return listWebhookEndpointsWithHttpInfo(trackberryVersion, headers);
  }

  /**
   * List the webhook endpoints
   * The organization&#39;s webhook endpoints, oldest first, at most five, so always one page. Use this to find the &#x60;id&#x60; of the endpoint to send a test event to or to read the delivery log of. Endpoints are added, edited and deleted in Trackberry, under Settings, API &amp; webhooks; their signing secret is shown only there. Admins and owners only: any other member&#39;s token is a 403 &#x60;admin_required&#x60;, reads included. Needs the &#x60;read&#x60; scope.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return WebhookEndpointList
   * @throws ApiException if fails to make API call
   */
  public WebhookEndpointList listWebhookEndpoints(@jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listWebhookEndpoints(trackberryVersion, null);
  }

  /**
   * List the webhook endpoints
   * The organization&#39;s webhook endpoints, oldest first, at most five, so always one page. Use this to find the &#x60;id&#x60; of the endpoint to send a test event to or to read the delivery log of. Endpoints are added, edited and deleted in Trackberry, under Settings, API &amp; webhooks; their signing secret is shown only there. Admins and owners only: any other member&#39;s token is a 403 &#x60;admin_required&#x60;, reads included. Needs the &#x60;read&#x60; scope.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return WebhookEndpointList
   * @throws ApiException if fails to make API call
   */
  public WebhookEndpointList listWebhookEndpoints(@jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<WebhookEndpointList> localVarResponse = listWebhookEndpointsWithHttpInfo(trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * List the webhook endpoints
   * The organization&#39;s webhook endpoints, oldest first, at most five, so always one page. Use this to find the &#x60;id&#x60; of the endpoint to send a test event to or to read the delivery log of. Endpoints are added, edited and deleted in Trackberry, under Settings, API &amp; webhooks; their signing secret is shown only there. Admins and owners only: any other member&#39;s token is a 403 &#x60;admin_required&#x60;, reads included. Needs the &#x60;read&#x60; scope.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;WebhookEndpointList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookEndpointList> listWebhookEndpointsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listWebhookEndpointsWithHttpInfo(trackberryVersion, null);
  }

  /**
   * List the webhook endpoints
   * The organization&#39;s webhook endpoints, oldest first, at most five, so always one page. Use this to find the &#x60;id&#x60; of the endpoint to send a test event to or to read the delivery log of. Endpoints are added, edited and deleted in Trackberry, under Settings, API &amp; webhooks; their signing secret is shown only there. Admins and owners only: any other member&#39;s token is a 403 &#x60;admin_required&#x60;, reads included. Needs the &#x60;read&#x60; scope.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookEndpointList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookEndpointList> listWebhookEndpointsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listWebhookEndpointsRequestBuilder(trackberryVersion, headers);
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
          throw getApiException("listWebhookEndpoints", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WebhookEndpointList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WebhookEndpointList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WebhookEndpointList>() {});
        

        return new ApiResponse<WebhookEndpointList>(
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

  private HttpRequest.Builder listWebhookEndpointsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/webhook_endpoints";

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


  public static final class APIListWebhookEndpointsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIListWebhookEndpointsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String trackberryVersion;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public APIListWebhookEndpointsRequest build() {
        return new APIListWebhookEndpointsRequest(this);
      }
    }
  }

  /**
   * Send a delivery&#39;s event again
   * Sends this delivery&#39;s event to the endpoint again, as Resend does in Trackberry: a new delivery with the same event &#x60;id&#x60; and the same body (only the signature headers and &#x60;webhook-timestamp&#x60; are new), so a receiver that dedupes on the event id handles it once, and its own attempts and retries. A redelivered test event is attempted once, as the test was. Use it once your receiver is fixed, for an event it missed or failed on. The answer is the new delivery, queued, with &#x60;redelivery_of&#x60; naming this one. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key for another delivery is a 400 &#x60;idempotency_key_reused&#x60;. A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 60 redeliveries an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param apiRequest {@link APIRedeliverWebhookDeliveryRequest}
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery redeliverWebhookDelivery(APIRedeliverWebhookDeliveryRequest apiRequest) throws ApiException {
    return redeliverWebhookDelivery(apiRequest, null);
  }

  /**
   * Send a delivery&#39;s event again
   * Sends this delivery&#39;s event to the endpoint again, as Resend does in Trackberry: a new delivery with the same event &#x60;id&#x60; and the same body (only the signature headers and &#x60;webhook-timestamp&#x60; are new), so a receiver that dedupes on the event id handles it once, and its own attempts and retries. A redelivered test event is attempted once, as the test was. Use it once your receiver is fixed, for an event it missed or failed on. The answer is the new delivery, queued, with &#x60;redelivery_of&#x60; naming this one. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key for another delivery is a 400 &#x60;idempotency_key_reused&#x60;. A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 60 redeliveries an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param apiRequest {@link APIRedeliverWebhookDeliveryRequest}
   * @param headers Optional headers to include in the request
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery redeliverWebhookDelivery(APIRedeliverWebhookDeliveryRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String webhookEndpointId = apiRequest.webhookEndpointId();
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    @jakarta.annotation.Nullable
    Map<String, Object> requestBody = apiRequest.requestBody();
    return redeliverWebhookDelivery(webhookEndpointId, id, trackberryVersion, idempotencyKey, requestBody, headers);
  }

  /**
   * Send a delivery&#39;s event again
   * Sends this delivery&#39;s event to the endpoint again, as Resend does in Trackberry: a new delivery with the same event &#x60;id&#x60; and the same body (only the signature headers and &#x60;webhook-timestamp&#x60; are new), so a receiver that dedupes on the event id handles it once, and its own attempts and retries. A redelivered test event is attempted once, as the test was. Use it once your receiver is fixed, for an event it missed or failed on. The answer is the new delivery, queued, with &#x60;redelivery_of&#x60; naming this one. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key for another delivery is a 400 &#x60;idempotency_key_reused&#x60;. A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 60 redeliveries an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param apiRequest {@link APIRedeliverWebhookDeliveryRequest}
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> redeliverWebhookDeliveryWithHttpInfo(APIRedeliverWebhookDeliveryRequest apiRequest) throws ApiException {
    return redeliverWebhookDeliveryWithHttpInfo(apiRequest, null);
  }

  /**
   * Send a delivery&#39;s event again
   * Sends this delivery&#39;s event to the endpoint again, as Resend does in Trackberry: a new delivery with the same event &#x60;id&#x60; and the same body (only the signature headers and &#x60;webhook-timestamp&#x60; are new), so a receiver that dedupes on the event id handles it once, and its own attempts and retries. A redelivered test event is attempted once, as the test was. Use it once your receiver is fixed, for an event it missed or failed on. The answer is the new delivery, queued, with &#x60;redelivery_of&#x60; naming this one. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key for another delivery is a 400 &#x60;idempotency_key_reused&#x60;. A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 60 redeliveries an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param apiRequest {@link APIRedeliverWebhookDeliveryRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> redeliverWebhookDeliveryWithHttpInfo(APIRedeliverWebhookDeliveryRequest apiRequest, Map<String, String> headers) throws ApiException {
    String webhookEndpointId = apiRequest.webhookEndpointId();
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    Map<String, Object> requestBody = apiRequest.requestBody();
    return redeliverWebhookDeliveryWithHttpInfo(webhookEndpointId, id, trackberryVersion, idempotencyKey, requestBody, headers);
  }

  /**
   * Send a delivery&#39;s event again
   * Sends this delivery&#39;s event to the endpoint again, as Resend does in Trackberry: a new delivery with the same event &#x60;id&#x60; and the same body (only the signature headers and &#x60;webhook-timestamp&#x60; are new), so a receiver that dedupes on the event id handles it once, and its own attempts and retries. A redelivered test event is attempted once, as the test was. Use it once your receiver is fixed, for an event it missed or failed on. The answer is the new delivery, queued, with &#x60;redelivery_of&#x60; naming this one. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key for another delivery is a 400 &#x60;idempotency_key_reused&#x60;. A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 60 redeliveries an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param id The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
   * @param requestBody  (optional)
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery redeliverWebhookDelivery(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable Map<String, Object> requestBody) throws ApiException {
    return redeliverWebhookDelivery(webhookEndpointId, id, trackberryVersion, idempotencyKey, requestBody, null);
  }

  /**
   * Send a delivery&#39;s event again
   * Sends this delivery&#39;s event to the endpoint again, as Resend does in Trackberry: a new delivery with the same event &#x60;id&#x60; and the same body (only the signature headers and &#x60;webhook-timestamp&#x60; are new), so a receiver that dedupes on the event id handles it once, and its own attempts and retries. A redelivered test event is attempted once, as the test was. Use it once your receiver is fixed, for an event it missed or failed on. The answer is the new delivery, queued, with &#x60;redelivery_of&#x60; naming this one. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key for another delivery is a 400 &#x60;idempotency_key_reused&#x60;. A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 60 redeliveries an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param id The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
   * @param requestBody  (optional)
   * @param headers Optional headers to include in the request
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery redeliverWebhookDelivery(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable Map<String, Object> requestBody, Map<String, String> headers) throws ApiException {
    ApiResponse<WebhookDelivery> localVarResponse = redeliverWebhookDeliveryWithHttpInfo(webhookEndpointId, id, trackberryVersion, idempotencyKey, requestBody, headers);
    return localVarResponse.getData();
  }

  /**
   * Send a delivery&#39;s event again
   * Sends this delivery&#39;s event to the endpoint again, as Resend does in Trackberry: a new delivery with the same event &#x60;id&#x60; and the same body (only the signature headers and &#x60;webhook-timestamp&#x60; are new), so a receiver that dedupes on the event id handles it once, and its own attempts and retries. A redelivered test event is attempted once, as the test was. Use it once your receiver is fixed, for an event it missed or failed on. The answer is the new delivery, queued, with &#x60;redelivery_of&#x60; naming this one. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key for another delivery is a 400 &#x60;idempotency_key_reused&#x60;. A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 60 redeliveries an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param id The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
   * @param requestBody  (optional)
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> redeliverWebhookDeliveryWithHttpInfo(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable Map<String, Object> requestBody) throws ApiException {
    return redeliverWebhookDeliveryWithHttpInfo(webhookEndpointId, id, trackberryVersion, idempotencyKey, requestBody, null);
  }

  /**
   * Send a delivery&#39;s event again
   * Sends this delivery&#39;s event to the endpoint again, as Resend does in Trackberry: a new delivery with the same event &#x60;id&#x60; and the same body (only the signature headers and &#x60;webhook-timestamp&#x60; are new), so a receiver that dedupes on the event id handles it once, and its own attempts and retries. A redelivered test event is attempted once, as the test was. Use it once your receiver is fixed, for an event it missed or failed on. The answer is the new delivery, queued, with &#x60;redelivery_of&#x60; naming this one. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key for another delivery is a 400 &#x60;idempotency_key_reused&#x60;. A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 60 redeliveries an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param webhookEndpointId The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param id The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
   * @param requestBody  (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> redeliverWebhookDeliveryWithHttpInfo(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable Map<String, Object> requestBody, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = redeliverWebhookDeliveryRequestBuilder(webhookEndpointId, id, trackberryVersion, idempotencyKey, requestBody, headers);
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
          throw getApiException("redeliverWebhookDelivery", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WebhookDelivery>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WebhookDelivery responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WebhookDelivery>() {});
        

        return new ApiResponse<WebhookDelivery>(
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

  private HttpRequest.Builder redeliverWebhookDeliveryRequestBuilder(@jakarta.annotation.Nonnull String webhookEndpointId, @jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable Map<String, Object> requestBody, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'webhookEndpointId' is set
    if (webhookEndpointId == null) {
      throw new ApiException(400, "Missing the required parameter 'webhookEndpointId' when calling redeliverWebhookDelivery");
    }
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling redeliverWebhookDelivery");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/webhook_endpoints/{webhook_endpoint_id}/deliveries/{id}/redeliver"
        .replace("{webhook_endpoint_id}", ApiClient.urlEncode(webhookEndpointId.toString()))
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


  public static final class APIRedeliverWebhookDeliveryRequest {
    @jakarta.annotation.Nonnull
    private String webhookEndpointId; // The webhook endpoint id (&#x60;whe_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private String id; // The delivery id (&#x60;whd_&#x60; prefix), one of this endpoint&#39;s. Another endpoint&#39;s, or another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
    @jakarta.annotation.Nullable
    private Map<String, Object> requestBody; //  (optional)

    private APIRedeliverWebhookDeliveryRequest(Builder builder) {
      this.webhookEndpointId = builder.webhookEndpointId;
      this.id = builder.id;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
      this.requestBody = builder.requestBody;
    }
    @jakarta.annotation.Nonnull
    public String webhookEndpointId() {
      return webhookEndpointId;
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
    @jakarta.annotation.Nullable
    public Map<String, Object> requestBody() {
      return requestBody;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String webhookEndpointId;
      private String id;
      private String trackberryVersion;
      private String idempotencyKey;
      private Map<String, Object> requestBody;

      public Builder webhookEndpointId(@jakarta.annotation.Nonnull String webhookEndpointId) {
        this.webhookEndpointId = webhookEndpointId;
        return this;
      }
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
      public Builder requestBody(@jakarta.annotation.Nullable Map<String, Object> requestBody) {
        this.requestBody = requestBody;
        return this;
      }
      public APIRedeliverWebhookDeliveryRequest build() {
        return new APIRedeliverWebhookDeliveryRequest(this);
      }
    }
  }

  /**
   * Send a test event to a webhook endpoint
   * Sends one event of &#x60;type&#x60; to this endpoint, whether or not it subscribes to that type, to check that a receiver handles it. &#x60;webhook.test&#x60; is a minimal event; any other type carries what a real event of that type would: the shipment, alert or document as the API shows it now, taken from the organization&#39;s own records (in an ERP sandbox, its seeded shipments), and the parts that describe a change that did not happen (the status or ETA before, the review status a shipment moved from, a customs hold, an ERP&#39;s error report) made up from its values. Nothing about the shipment changes, and no &#x60;figures_version&#x60; is handed out: the one in a test ERP event is shaped like any version but was never issued, so &#x60;record_erp_export&#x60; refuses it as &#x60;unknown_figures_version&#x60;. It is signed like every delivery, has &#x60;livemode&#x60; false and &#x60;test&#x60; true, and comes with a &#x60;Trackberry-Test-Event: true&#x60; header, so a receiver can tell it from a real event and should not act on it. It is attempted once, never retried, and never counts toward switching the endpoint off. The answer is the delivery, queued; read how it went with &#x60;get_webhook_delivery&#x60;. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key with another &#x60;type&#x60; is a 400 &#x60;idempotency_key_reused&#x60;. A type with nothing to build it from is a 400: &#x60;no_shipment&#x60; (no shipment the API shows), &#x60;no_alert&#x60;, &#x60;no_document&#x60; (no document read yet). A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 30 test events an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param apiRequest {@link APISendWebhookTestEventRequest}
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery sendWebhookTestEvent(APISendWebhookTestEventRequest apiRequest) throws ApiException {
    return sendWebhookTestEvent(apiRequest, null);
  }

  /**
   * Send a test event to a webhook endpoint
   * Sends one event of &#x60;type&#x60; to this endpoint, whether or not it subscribes to that type, to check that a receiver handles it. &#x60;webhook.test&#x60; is a minimal event; any other type carries what a real event of that type would: the shipment, alert or document as the API shows it now, taken from the organization&#39;s own records (in an ERP sandbox, its seeded shipments), and the parts that describe a change that did not happen (the status or ETA before, the review status a shipment moved from, a customs hold, an ERP&#39;s error report) made up from its values. Nothing about the shipment changes, and no &#x60;figures_version&#x60; is handed out: the one in a test ERP event is shaped like any version but was never issued, so &#x60;record_erp_export&#x60; refuses it as &#x60;unknown_figures_version&#x60;. It is signed like every delivery, has &#x60;livemode&#x60; false and &#x60;test&#x60; true, and comes with a &#x60;Trackberry-Test-Event: true&#x60; header, so a receiver can tell it from a real event and should not act on it. It is attempted once, never retried, and never counts toward switching the endpoint off. The answer is the delivery, queued; read how it went with &#x60;get_webhook_delivery&#x60;. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key with another &#x60;type&#x60; is a 400 &#x60;idempotency_key_reused&#x60;. A type with nothing to build it from is a 400: &#x60;no_shipment&#x60; (no shipment the API shows), &#x60;no_alert&#x60;, &#x60;no_document&#x60; (no document read yet). A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 30 test events an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param apiRequest {@link APISendWebhookTestEventRequest}
   * @param headers Optional headers to include in the request
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery sendWebhookTestEvent(APISendWebhookTestEventRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    SendWebhookTestEventRequest sendWebhookTestEventRequest = apiRequest.sendWebhookTestEventRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return sendWebhookTestEvent(id, sendWebhookTestEventRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Send a test event to a webhook endpoint
   * Sends one event of &#x60;type&#x60; to this endpoint, whether or not it subscribes to that type, to check that a receiver handles it. &#x60;webhook.test&#x60; is a minimal event; any other type carries what a real event of that type would: the shipment, alert or document as the API shows it now, taken from the organization&#39;s own records (in an ERP sandbox, its seeded shipments), and the parts that describe a change that did not happen (the status or ETA before, the review status a shipment moved from, a customs hold, an ERP&#39;s error report) made up from its values. Nothing about the shipment changes, and no &#x60;figures_version&#x60; is handed out: the one in a test ERP event is shaped like any version but was never issued, so &#x60;record_erp_export&#x60; refuses it as &#x60;unknown_figures_version&#x60;. It is signed like every delivery, has &#x60;livemode&#x60; false and &#x60;test&#x60; true, and comes with a &#x60;Trackberry-Test-Event: true&#x60; header, so a receiver can tell it from a real event and should not act on it. It is attempted once, never retried, and never counts toward switching the endpoint off. The answer is the delivery, queued; read how it went with &#x60;get_webhook_delivery&#x60;. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key with another &#x60;type&#x60; is a 400 &#x60;idempotency_key_reused&#x60;. A type with nothing to build it from is a 400: &#x60;no_shipment&#x60; (no shipment the API shows), &#x60;no_alert&#x60;, &#x60;no_document&#x60; (no document read yet). A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 30 test events an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param apiRequest {@link APISendWebhookTestEventRequest}
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> sendWebhookTestEventWithHttpInfo(APISendWebhookTestEventRequest apiRequest) throws ApiException {
    return sendWebhookTestEventWithHttpInfo(apiRequest, null);
  }

  /**
   * Send a test event to a webhook endpoint
   * Sends one event of &#x60;type&#x60; to this endpoint, whether or not it subscribes to that type, to check that a receiver handles it. &#x60;webhook.test&#x60; is a minimal event; any other type carries what a real event of that type would: the shipment, alert or document as the API shows it now, taken from the organization&#39;s own records (in an ERP sandbox, its seeded shipments), and the parts that describe a change that did not happen (the status or ETA before, the review status a shipment moved from, a customs hold, an ERP&#39;s error report) made up from its values. Nothing about the shipment changes, and no &#x60;figures_version&#x60; is handed out: the one in a test ERP event is shaped like any version but was never issued, so &#x60;record_erp_export&#x60; refuses it as &#x60;unknown_figures_version&#x60;. It is signed like every delivery, has &#x60;livemode&#x60; false and &#x60;test&#x60; true, and comes with a &#x60;Trackberry-Test-Event: true&#x60; header, so a receiver can tell it from a real event and should not act on it. It is attempted once, never retried, and never counts toward switching the endpoint off. The answer is the delivery, queued; read how it went with &#x60;get_webhook_delivery&#x60;. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key with another &#x60;type&#x60; is a 400 &#x60;idempotency_key_reused&#x60;. A type with nothing to build it from is a 400: &#x60;no_shipment&#x60; (no shipment the API shows), &#x60;no_alert&#x60;, &#x60;no_document&#x60; (no document read yet). A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 30 test events an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param apiRequest {@link APISendWebhookTestEventRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> sendWebhookTestEventWithHttpInfo(APISendWebhookTestEventRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    SendWebhookTestEventRequest sendWebhookTestEventRequest = apiRequest.sendWebhookTestEventRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return sendWebhookTestEventWithHttpInfo(id, sendWebhookTestEventRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Send a test event to a webhook endpoint
   * Sends one event of &#x60;type&#x60; to this endpoint, whether or not it subscribes to that type, to check that a receiver handles it. &#x60;webhook.test&#x60; is a minimal event; any other type carries what a real event of that type would: the shipment, alert or document as the API shows it now, taken from the organization&#39;s own records (in an ERP sandbox, its seeded shipments), and the parts that describe a change that did not happen (the status or ETA before, the review status a shipment moved from, a customs hold, an ERP&#39;s error report) made up from its values. Nothing about the shipment changes, and no &#x60;figures_version&#x60; is handed out: the one in a test ERP event is shaped like any version but was never issued, so &#x60;record_erp_export&#x60; refuses it as &#x60;unknown_figures_version&#x60;. It is signed like every delivery, has &#x60;livemode&#x60; false and &#x60;test&#x60; true, and comes with a &#x60;Trackberry-Test-Event: true&#x60; header, so a receiver can tell it from a real event and should not act on it. It is attempted once, never retried, and never counts toward switching the endpoint off. The answer is the delivery, queued; read how it went with &#x60;get_webhook_delivery&#x60;. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key with another &#x60;type&#x60; is a 400 &#x60;idempotency_key_reused&#x60;. A type with nothing to build it from is a 400: &#x60;no_shipment&#x60; (no shipment the API shows), &#x60;no_alert&#x60;, &#x60;no_document&#x60; (no document read yet). A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 30 test events an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param id The webhook endpoint id (&#x60;whe_&#x60; prefix), as &#x60;list_webhook_endpoints&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param sendWebhookTestEventRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery sendWebhookTestEvent(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SendWebhookTestEventRequest sendWebhookTestEventRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return sendWebhookTestEvent(id, sendWebhookTestEventRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Send a test event to a webhook endpoint
   * Sends one event of &#x60;type&#x60; to this endpoint, whether or not it subscribes to that type, to check that a receiver handles it. &#x60;webhook.test&#x60; is a minimal event; any other type carries what a real event of that type would: the shipment, alert or document as the API shows it now, taken from the organization&#39;s own records (in an ERP sandbox, its seeded shipments), and the parts that describe a change that did not happen (the status or ETA before, the review status a shipment moved from, a customs hold, an ERP&#39;s error report) made up from its values. Nothing about the shipment changes, and no &#x60;figures_version&#x60; is handed out: the one in a test ERP event is shaped like any version but was never issued, so &#x60;record_erp_export&#x60; refuses it as &#x60;unknown_figures_version&#x60;. It is signed like every delivery, has &#x60;livemode&#x60; false and &#x60;test&#x60; true, and comes with a &#x60;Trackberry-Test-Event: true&#x60; header, so a receiver can tell it from a real event and should not act on it. It is attempted once, never retried, and never counts toward switching the endpoint off. The answer is the delivery, queued; read how it went with &#x60;get_webhook_delivery&#x60;. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key with another &#x60;type&#x60; is a 400 &#x60;idempotency_key_reused&#x60;. A type with nothing to build it from is a 400: &#x60;no_shipment&#x60; (no shipment the API shows), &#x60;no_alert&#x60;, &#x60;no_document&#x60; (no document read yet). A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 30 test events an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param id The webhook endpoint id (&#x60;whe_&#x60; prefix), as &#x60;list_webhook_endpoints&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param sendWebhookTestEventRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
   * @param headers Optional headers to include in the request
   * @return WebhookDelivery
   * @throws ApiException if fails to make API call
   */
  public WebhookDelivery sendWebhookTestEvent(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SendWebhookTestEventRequest sendWebhookTestEventRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<WebhookDelivery> localVarResponse = sendWebhookTestEventWithHttpInfo(id, sendWebhookTestEventRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Send a test event to a webhook endpoint
   * Sends one event of &#x60;type&#x60; to this endpoint, whether or not it subscribes to that type, to check that a receiver handles it. &#x60;webhook.test&#x60; is a minimal event; any other type carries what a real event of that type would: the shipment, alert or document as the API shows it now, taken from the organization&#39;s own records (in an ERP sandbox, its seeded shipments), and the parts that describe a change that did not happen (the status or ETA before, the review status a shipment moved from, a customs hold, an ERP&#39;s error report) made up from its values. Nothing about the shipment changes, and no &#x60;figures_version&#x60; is handed out: the one in a test ERP event is shaped like any version but was never issued, so &#x60;record_erp_export&#x60; refuses it as &#x60;unknown_figures_version&#x60;. It is signed like every delivery, has &#x60;livemode&#x60; false and &#x60;test&#x60; true, and comes with a &#x60;Trackberry-Test-Event: true&#x60; header, so a receiver can tell it from a real event and should not act on it. It is attempted once, never retried, and never counts toward switching the endpoint off. The answer is the delivery, queued; read how it went with &#x60;get_webhook_delivery&#x60;. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key with another &#x60;type&#x60; is a 400 &#x60;idempotency_key_reused&#x60;. A type with nothing to build it from is a 400: &#x60;no_shipment&#x60; (no shipment the API shows), &#x60;no_alert&#x60;, &#x60;no_document&#x60; (no document read yet). A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 30 test events an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param id The webhook endpoint id (&#x60;whe_&#x60; prefix), as &#x60;list_webhook_endpoints&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param sendWebhookTestEventRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> sendWebhookTestEventWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SendWebhookTestEventRequest sendWebhookTestEventRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return sendWebhookTestEventWithHttpInfo(id, sendWebhookTestEventRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Send a test event to a webhook endpoint
   * Sends one event of &#x60;type&#x60; to this endpoint, whether or not it subscribes to that type, to check that a receiver handles it. &#x60;webhook.test&#x60; is a minimal event; any other type carries what a real event of that type would: the shipment, alert or document as the API shows it now, taken from the organization&#39;s own records (in an ERP sandbox, its seeded shipments), and the parts that describe a change that did not happen (the status or ETA before, the review status a shipment moved from, a customs hold, an ERP&#39;s error report) made up from its values. Nothing about the shipment changes, and no &#x60;figures_version&#x60; is handed out: the one in a test ERP event is shaped like any version but was never issued, so &#x60;record_erp_export&#x60; refuses it as &#x60;unknown_figures_version&#x60;. It is signed like every delivery, has &#x60;livemode&#x60; false and &#x60;test&#x60; true, and comes with a &#x60;Trackberry-Test-Event: true&#x60; header, so a receiver can tell it from a real event and should not act on it. It is attempted once, never retried, and never counts toward switching the endpoint off. The answer is the delivery, queued; read how it went with &#x60;get_webhook_delivery&#x60;. An optional &#x60;Idempotency-Key&#x60; header makes a retry of the same call answer the same delivery and send nothing more; the same key with another &#x60;type&#x60; is a 400 &#x60;idempotency_key_reused&#x60;. A type with nothing to build it from is a 400: &#x60;no_shipment&#x60; (no shipment the API shows), &#x60;no_alert&#x60;, &#x60;no_document&#x60; (no document read yet). A disabled endpoint is a 400 &#x60;webhook_endpoint_disabled&#x60;. At most 30 test events an hour per endpoint, from Trackberry and the API together (a 429 &#x60;webhook_rate_limited&#x60; with &#x60;Retry-After&#x60;). Admins and owners only. Needs the &#x60;write&#x60; scope.
   * @param id The webhook endpoint id (&#x60;whe_&#x60; prefix), as &#x60;list_webhook_endpoints&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param sendWebhookTestEventRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;WebhookDelivery&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<WebhookDelivery> sendWebhookTestEventWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SendWebhookTestEventRequest sendWebhookTestEventRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = sendWebhookTestEventRequestBuilder(id, sendWebhookTestEventRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("sendWebhookTestEvent", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<WebhookDelivery>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        WebhookDelivery responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<WebhookDelivery>() {});
        

        return new ApiResponse<WebhookDelivery>(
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

  private HttpRequest.Builder sendWebhookTestEventRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SendWebhookTestEventRequest sendWebhookTestEventRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling sendWebhookTestEvent");
    }
    // verify the required parameter 'sendWebhookTestEventRequest' is set
    if (sendWebhookTestEventRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'sendWebhookTestEventRequest' when calling sendWebhookTestEvent");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/webhook_endpoints/{id}/test_events"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(sendWebhookTestEventRequest);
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


  public static final class APISendWebhookTestEventRequest {
    @jakarta.annotation.Nonnull
    private String id; // The webhook endpoint id (&#x60;whe_&#x60; prefix), as &#x60;list_webhook_endpoints&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private SendWebhookTestEventRequest sendWebhookTestEventRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // A value you generate per click or per call, such as a UUID: 1 to 255 printable ASCII characters, or a 400. Repeating it for the same test event type, or the same delivery to redeliver, answers the delivery the first call made and sends nothing more; repeating it for another type or delivery is a 400 &#x60;idempotency_key_reused&#x60;. Scoped to this operation and endpoint, and kept as long as the delivery is (30 days). (optional)

    private APISendWebhookTestEventRequest(Builder builder) {
      this.id = builder.id;
      this.sendWebhookTestEventRequest = builder.sendWebhookTestEventRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public SendWebhookTestEventRequest sendWebhookTestEventRequest() {
      return sendWebhookTestEventRequest;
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
      private SendWebhookTestEventRequest sendWebhookTestEventRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder sendWebhookTestEventRequest(@jakarta.annotation.Nonnull SendWebhookTestEventRequest sendWebhookTestEventRequest) {
        this.sendWebhookTestEventRequest = sendWebhookTestEventRequest;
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
      public APISendWebhookTestEventRequest build() {
        return new APISendWebhookTestEventRequest(this);
      }
    }
  }

}
