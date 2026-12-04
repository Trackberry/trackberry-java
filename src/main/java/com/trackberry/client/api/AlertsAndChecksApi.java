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

import com.trackberry.client.model.AcknowledgeCheckRequest;
import com.trackberry.client.model.CheckAcknowledgement;
import com.trackberry.client.model.Error;
import com.trackberry.client.model.MonitoringAlert;
import com.trackberry.client.model.MonitoringAlertList;
import com.trackberry.client.model.ShipmentCheckList;
import com.trackberry.client.model.SnoozeAlertRequest;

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
public class AlertsAndChecksApi {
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

  public AlertsAndChecksApi() {
    this(Configuration.getDefaultApiClient());
  }

  public AlertsAndChecksApi(ApiClient apiClient) {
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
   * Accept a failing check, with a reason
   * Use this when the user has looked at a failed or warning check from &#x60;list_checks&#x60; and decided it is acceptable, and tells you why. The check keeps saying what it said; it stops holding the shipment back until it says something else. &#x60;reason&#x60; is required, up to 1,000 characters. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is passed or skipped is a 400 &#x60;nothing_to_acknowledge&#x60;. Repeating the same reason changes nothing and is not audited again. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_acknowledged&#x60;, made through the API.
   * @param apiRequest {@link APIAcknowledgeCheckRequest}
   * @return CheckAcknowledgement
   * @throws ApiException if fails to make API call
   */
  public CheckAcknowledgement acknowledgeCheck(APIAcknowledgeCheckRequest apiRequest) throws ApiException {
    return acknowledgeCheck(apiRequest, null);
  }

  /**
   * Accept a failing check, with a reason
   * Use this when the user has looked at a failed or warning check from &#x60;list_checks&#x60; and decided it is acceptable, and tells you why. The check keeps saying what it said; it stops holding the shipment back until it says something else. &#x60;reason&#x60; is required, up to 1,000 characters. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is passed or skipped is a 400 &#x60;nothing_to_acknowledge&#x60;. Repeating the same reason changes nothing and is not audited again. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_acknowledged&#x60;, made through the API.
   * @param apiRequest {@link APIAcknowledgeCheckRequest}
   * @param headers Optional headers to include in the request
   * @return CheckAcknowledgement
   * @throws ApiException if fails to make API call
   */
  public CheckAcknowledgement acknowledgeCheck(APIAcknowledgeCheckRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String checkId = apiRequest.checkId();
    @jakarta.annotation.Nonnull
    AcknowledgeCheckRequest acknowledgeCheckRequest = apiRequest.acknowledgeCheckRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return acknowledgeCheck(checkId, acknowledgeCheckRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Accept a failing check, with a reason
   * Use this when the user has looked at a failed or warning check from &#x60;list_checks&#x60; and decided it is acceptable, and tells you why. The check keeps saying what it said; it stops holding the shipment back until it says something else. &#x60;reason&#x60; is required, up to 1,000 characters. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is passed or skipped is a 400 &#x60;nothing_to_acknowledge&#x60;. Repeating the same reason changes nothing and is not audited again. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_acknowledged&#x60;, made through the API.
   * @param apiRequest {@link APIAcknowledgeCheckRequest}
   * @return ApiResponse&lt;CheckAcknowledgement&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckAcknowledgement> acknowledgeCheckWithHttpInfo(APIAcknowledgeCheckRequest apiRequest) throws ApiException {
    return acknowledgeCheckWithHttpInfo(apiRequest, null);
  }

  /**
   * Accept a failing check, with a reason
   * Use this when the user has looked at a failed or warning check from &#x60;list_checks&#x60; and decided it is acceptable, and tells you why. The check keeps saying what it said; it stops holding the shipment back until it says something else. &#x60;reason&#x60; is required, up to 1,000 characters. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is passed or skipped is a 400 &#x60;nothing_to_acknowledge&#x60;. Repeating the same reason changes nothing and is not audited again. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_acknowledged&#x60;, made through the API.
   * @param apiRequest {@link APIAcknowledgeCheckRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CheckAcknowledgement&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckAcknowledgement> acknowledgeCheckWithHttpInfo(APIAcknowledgeCheckRequest apiRequest, Map<String, String> headers) throws ApiException {
    String checkId = apiRequest.checkId();
    AcknowledgeCheckRequest acknowledgeCheckRequest = apiRequest.acknowledgeCheckRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return acknowledgeCheckWithHttpInfo(checkId, acknowledgeCheckRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Accept a failing check, with a reason
   * Use this when the user has looked at a failed or warning check from &#x60;list_checks&#x60; and decided it is acceptable, and tells you why. The check keeps saying what it said; it stops holding the shipment back until it says something else. &#x60;reason&#x60; is required, up to 1,000 characters. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is passed or skipped is a 400 &#x60;nothing_to_acknowledge&#x60;. Repeating the same reason changes nothing and is not audited again. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_acknowledged&#x60;, made through the API.
   * @param checkId The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param acknowledgeCheckRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return CheckAcknowledgement
   * @throws ApiException if fails to make API call
   */
  public CheckAcknowledgement acknowledgeCheck(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nonnull AcknowledgeCheckRequest acknowledgeCheckRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return acknowledgeCheck(checkId, acknowledgeCheckRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Accept a failing check, with a reason
   * Use this when the user has looked at a failed or warning check from &#x60;list_checks&#x60; and decided it is acceptable, and tells you why. The check keeps saying what it said; it stops holding the shipment back until it says something else. &#x60;reason&#x60; is required, up to 1,000 characters. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is passed or skipped is a 400 &#x60;nothing_to_acknowledge&#x60;. Repeating the same reason changes nothing and is not audited again. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_acknowledged&#x60;, made through the API.
   * @param checkId The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param acknowledgeCheckRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return CheckAcknowledgement
   * @throws ApiException if fails to make API call
   */
  public CheckAcknowledgement acknowledgeCheck(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nonnull AcknowledgeCheckRequest acknowledgeCheckRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<CheckAcknowledgement> localVarResponse = acknowledgeCheckWithHttpInfo(checkId, acknowledgeCheckRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Accept a failing check, with a reason
   * Use this when the user has looked at a failed or warning check from &#x60;list_checks&#x60; and decided it is acceptable, and tells you why. The check keeps saying what it said; it stops holding the shipment back until it says something else. &#x60;reason&#x60; is required, up to 1,000 characters. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is passed or skipped is a 400 &#x60;nothing_to_acknowledge&#x60;. Repeating the same reason changes nothing and is not audited again. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_acknowledged&#x60;, made through the API.
   * @param checkId The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param acknowledgeCheckRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;CheckAcknowledgement&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckAcknowledgement> acknowledgeCheckWithHttpInfo(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nonnull AcknowledgeCheckRequest acknowledgeCheckRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return acknowledgeCheckWithHttpInfo(checkId, acknowledgeCheckRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Accept a failing check, with a reason
   * Use this when the user has looked at a failed or warning check from &#x60;list_checks&#x60; and decided it is acceptable, and tells you why. The check keeps saying what it said; it stops holding the shipment back until it says something else. &#x60;reason&#x60; is required, up to 1,000 characters. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is passed or skipped is a 400 &#x60;nothing_to_acknowledge&#x60;. Repeating the same reason changes nothing and is not audited again. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_acknowledged&#x60;, made through the API.
   * @param checkId The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param acknowledgeCheckRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CheckAcknowledgement&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckAcknowledgement> acknowledgeCheckWithHttpInfo(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nonnull AcknowledgeCheckRequest acknowledgeCheckRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = acknowledgeCheckRequestBuilder(checkId, acknowledgeCheckRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("acknowledgeCheck", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<CheckAcknowledgement>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        CheckAcknowledgement responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<CheckAcknowledgement>() {});
        

        return new ApiResponse<CheckAcknowledgement>(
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

  private HttpRequest.Builder acknowledgeCheckRequestBuilder(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nonnull AcknowledgeCheckRequest acknowledgeCheckRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'checkId' is set
    if (checkId == null) {
      throw new ApiException(400, "Missing the required parameter 'checkId' when calling acknowledgeCheck");
    }
    // verify the required parameter 'acknowledgeCheckRequest' is set
    if (acknowledgeCheckRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'acknowledgeCheckRequest' when calling acknowledgeCheck");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/checks/{check_id}/acknowledgement"
        .replace("{check_id}", ApiClient.urlEncode(checkId.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(acknowledgeCheckRequest);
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


  public static final class APIAcknowledgeCheckRequest {
    @jakarta.annotation.Nonnull
    private String checkId; // The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private AcknowledgeCheckRequest acknowledgeCheckRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIAcknowledgeCheckRequest(Builder builder) {
      this.checkId = builder.checkId;
      this.acknowledgeCheckRequest = builder.acknowledgeCheckRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String checkId() {
      return checkId;
    }
    @jakarta.annotation.Nonnull
    public AcknowledgeCheckRequest acknowledgeCheckRequest() {
      return acknowledgeCheckRequest;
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
      private String checkId;
      private AcknowledgeCheckRequest acknowledgeCheckRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder checkId(@jakarta.annotation.Nonnull String checkId) {
        this.checkId = checkId;
        return this;
      }
      public Builder acknowledgeCheckRequest(@jakarta.annotation.Nonnull AcknowledgeCheckRequest acknowledgeCheckRequest) {
        this.acknowledgeCheckRequest = acknowledgeCheckRequest;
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
      public APIAcknowledgeCheckRequest build() {
        return new APIAcknowledgeCheckRequest(this);
      }
    }
  }

  /**
   * Hide an alert while the problem lasts
   * Use this when the user says an alert is not worth acting on. It stays hidden on the issues page for as long as the problem persists, and does not come back as new. It is not deleted: &#x60;restore_alert&#x60; brings it back, and it is still listed by &#x60;list_alerts&#x60; with &#x60;dismissed_at&#x60;. Dismissing a dismissed alert changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.dismissed&#x60;, made through the API.
   * @param apiRequest {@link APIDismissAlertRequest}
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert dismissAlert(APIDismissAlertRequest apiRequest) throws ApiException {
    return dismissAlert(apiRequest, null);
  }

  /**
   * Hide an alert while the problem lasts
   * Use this when the user says an alert is not worth acting on. It stays hidden on the issues page for as long as the problem persists, and does not come back as new. It is not deleted: &#x60;restore_alert&#x60; brings it back, and it is still listed by &#x60;list_alerts&#x60; with &#x60;dismissed_at&#x60;. Dismissing a dismissed alert changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.dismissed&#x60;, made through the API.
   * @param apiRequest {@link APIDismissAlertRequest}
   * @param headers Optional headers to include in the request
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert dismissAlert(APIDismissAlertRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String alertId = apiRequest.alertId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return dismissAlert(alertId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Hide an alert while the problem lasts
   * Use this when the user says an alert is not worth acting on. It stays hidden on the issues page for as long as the problem persists, and does not come back as new. It is not deleted: &#x60;restore_alert&#x60; brings it back, and it is still listed by &#x60;list_alerts&#x60; with &#x60;dismissed_at&#x60;. Dismissing a dismissed alert changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.dismissed&#x60;, made through the API.
   * @param apiRequest {@link APIDismissAlertRequest}
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> dismissAlertWithHttpInfo(APIDismissAlertRequest apiRequest) throws ApiException {
    return dismissAlertWithHttpInfo(apiRequest, null);
  }

  /**
   * Hide an alert while the problem lasts
   * Use this when the user says an alert is not worth acting on. It stays hidden on the issues page for as long as the problem persists, and does not come back as new. It is not deleted: &#x60;restore_alert&#x60; brings it back, and it is still listed by &#x60;list_alerts&#x60; with &#x60;dismissed_at&#x60;. Dismissing a dismissed alert changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.dismissed&#x60;, made through the API.
   * @param apiRequest {@link APIDismissAlertRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> dismissAlertWithHttpInfo(APIDismissAlertRequest apiRequest, Map<String, String> headers) throws ApiException {
    String alertId = apiRequest.alertId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return dismissAlertWithHttpInfo(alertId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Hide an alert while the problem lasts
   * Use this when the user says an alert is not worth acting on. It stays hidden on the issues page for as long as the problem persists, and does not come back as new. It is not deleted: &#x60;restore_alert&#x60; brings it back, and it is still listed by &#x60;list_alerts&#x60; with &#x60;dismissed_at&#x60;. Dismissing a dismissed alert changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.dismissed&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert dismissAlert(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return dismissAlert(alertId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Hide an alert while the problem lasts
   * Use this when the user says an alert is not worth acting on. It stays hidden on the issues page for as long as the problem persists, and does not come back as new. It is not deleted: &#x60;restore_alert&#x60; brings it back, and it is still listed by &#x60;list_alerts&#x60; with &#x60;dismissed_at&#x60;. Dismissing a dismissed alert changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.dismissed&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert dismissAlert(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<MonitoringAlert> localVarResponse = dismissAlertWithHttpInfo(alertId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Hide an alert while the problem lasts
   * Use this when the user says an alert is not worth acting on. It stays hidden on the issues page for as long as the problem persists, and does not come back as new. It is not deleted: &#x60;restore_alert&#x60; brings it back, and it is still listed by &#x60;list_alerts&#x60; with &#x60;dismissed_at&#x60;. Dismissing a dismissed alert changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.dismissed&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> dismissAlertWithHttpInfo(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return dismissAlertWithHttpInfo(alertId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Hide an alert while the problem lasts
   * Use this when the user says an alert is not worth acting on. It stays hidden on the issues page for as long as the problem persists, and does not come back as new. It is not deleted: &#x60;restore_alert&#x60; brings it back, and it is still listed by &#x60;list_alerts&#x60; with &#x60;dismissed_at&#x60;. Dismissing a dismissed alert changes nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.dismissed&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> dismissAlertWithHttpInfo(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = dismissAlertRequestBuilder(alertId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("dismissAlert", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<MonitoringAlert>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        MonitoringAlert responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<MonitoringAlert>() {});
        

        return new ApiResponse<MonitoringAlert>(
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

  private HttpRequest.Builder dismissAlertRequestBuilder(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'alertId' is set
    if (alertId == null) {
      throw new ApiException(400, "Missing the required parameter 'alertId' when calling dismissAlert");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling dismissAlert");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/alerts/{alert_id}/dismissal"
        .replace("{alert_id}", ApiClient.urlEncode(alertId.toString()));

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


  public static final class APIDismissAlertRequest {
    @jakarta.annotation.Nonnull
    private String alertId; // The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIDismissAlertRequest(Builder builder) {
      this.alertId = builder.alertId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String alertId() {
      return alertId;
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
      private String alertId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder alertId(@jakarta.annotation.Nonnull String alertId) {
        this.alertId = alertId;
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
      public APIDismissAlertRequest build() {
        return new APIDismissAlertRequest(this);
      }
    }
  }

  /**
   * List open monitoring alerts
   * Use this to find shipments that Trackberry&#39;s monitoring says have a problem right now: tracking gone quiet, ETA overdue or slipped, cargo sitting at the terminal, and similar. Only open alerts of the kinds customers can see are listed, across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment. An alert a member snoozed or dismissed on the issues page is still open and is listed with its state (&#x60;snoozed_until&#x60;, &#x60;dismissed_at&#x60;); pass &#x60;hidden&#x60; to leave those out, as the issues page does, or to list only them.
   * @param apiRequest {@link APIListAlertsRequest}
   * @return MonitoringAlertList
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlertList listAlerts(APIListAlertsRequest apiRequest) throws ApiException {
    return listAlerts(apiRequest, null);
  }

  /**
   * List open monitoring alerts
   * Use this to find shipments that Trackberry&#39;s monitoring says have a problem right now: tracking gone quiet, ETA overdue or slipped, cargo sitting at the terminal, and similar. Only open alerts of the kinds customers can see are listed, across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment. An alert a member snoozed or dismissed on the issues page is still open and is listed with its state (&#x60;snoozed_until&#x60;, &#x60;dismissed_at&#x60;); pass &#x60;hidden&#x60; to leave those out, as the issues page does, or to list only them.
   * @param apiRequest {@link APIListAlertsRequest}
   * @param headers Optional headers to include in the request
   * @return MonitoringAlertList
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlertList listAlerts(APIListAlertsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String shipment = apiRequest.shipment();
    @jakarta.annotation.Nullable
    String hidden = apiRequest.hidden();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listAlerts(trackberryVersion, shipment, hidden, limit, startingAfter, headers);
  }

  /**
   * List open monitoring alerts
   * Use this to find shipments that Trackberry&#39;s monitoring says have a problem right now: tracking gone quiet, ETA overdue or slipped, cargo sitting at the terminal, and similar. Only open alerts of the kinds customers can see are listed, across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment. An alert a member snoozed or dismissed on the issues page is still open and is listed with its state (&#x60;snoozed_until&#x60;, &#x60;dismissed_at&#x60;); pass &#x60;hidden&#x60; to leave those out, as the issues page does, or to list only them.
   * @param apiRequest {@link APIListAlertsRequest}
   * @return ApiResponse&lt;MonitoringAlertList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlertList> listAlertsWithHttpInfo(APIListAlertsRequest apiRequest) throws ApiException {
    return listAlertsWithHttpInfo(apiRequest, null);
  }

  /**
   * List open monitoring alerts
   * Use this to find shipments that Trackberry&#39;s monitoring says have a problem right now: tracking gone quiet, ETA overdue or slipped, cargo sitting at the terminal, and similar. Only open alerts of the kinds customers can see are listed, across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment. An alert a member snoozed or dismissed on the issues page is still open and is listed with its state (&#x60;snoozed_until&#x60;, &#x60;dismissed_at&#x60;); pass &#x60;hidden&#x60; to leave those out, as the issues page does, or to list only them.
   * @param apiRequest {@link APIListAlertsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;MonitoringAlertList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlertList> listAlertsWithHttpInfo(APIListAlertsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String shipment = apiRequest.shipment();
    String hidden = apiRequest.hidden();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listAlertsWithHttpInfo(trackberryVersion, shipment, hidden, limit, startingAfter, headers);
  }

  /**
   * List open monitoring alerts
   * Use this to find shipments that Trackberry&#39;s monitoring says have a problem right now: tracking gone quiet, ETA overdue or slipped, cargo sitting at the terminal, and similar. Only open alerts of the kinds customers can see are listed, across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment. An alert a member snoozed or dismissed on the issues page is still open and is listed with its state (&#x60;snoozed_until&#x60;, &#x60;dismissed_at&#x60;); pass &#x60;hidden&#x60; to leave those out, as the issues page does, or to list only them.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param shipment Only alerts of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param hidden Whether to list alerts a member snoozed or dismissed. &#x60;include&#x60; (the default) lists them with their state, &#x60;exclude&#x60; leaves them out, &#x60;only&#x60; lists just those. Anything else is a 400. (optional, default to include)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last alert of the previous page. Must start with &#x60;alr_&#x60;; anything else is a 400. (optional)
   * @return MonitoringAlertList
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlertList listAlerts(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable String hidden, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listAlerts(trackberryVersion, shipment, hidden, limit, startingAfter, null);
  }

  /**
   * List open monitoring alerts
   * Use this to find shipments that Trackberry&#39;s monitoring says have a problem right now: tracking gone quiet, ETA overdue or slipped, cargo sitting at the terminal, and similar. Only open alerts of the kinds customers can see are listed, across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment. An alert a member snoozed or dismissed on the issues page is still open and is listed with its state (&#x60;snoozed_until&#x60;, &#x60;dismissed_at&#x60;); pass &#x60;hidden&#x60; to leave those out, as the issues page does, or to list only them.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param shipment Only alerts of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param hidden Whether to list alerts a member snoozed or dismissed. &#x60;include&#x60; (the default) lists them with their state, &#x60;exclude&#x60; leaves them out, &#x60;only&#x60; lists just those. Anything else is a 400. (optional, default to include)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last alert of the previous page. Must start with &#x60;alr_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return MonitoringAlertList
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlertList listAlerts(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable String hidden, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<MonitoringAlertList> localVarResponse = listAlertsWithHttpInfo(trackberryVersion, shipment, hidden, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List open monitoring alerts
   * Use this to find shipments that Trackberry&#39;s monitoring says have a problem right now: tracking gone quiet, ETA overdue or slipped, cargo sitting at the terminal, and similar. Only open alerts of the kinds customers can see are listed, across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment. An alert a member snoozed or dismissed on the issues page is still open and is listed with its state (&#x60;snoozed_until&#x60;, &#x60;dismissed_at&#x60;); pass &#x60;hidden&#x60; to leave those out, as the issues page does, or to list only them.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param shipment Only alerts of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param hidden Whether to list alerts a member snoozed or dismissed. &#x60;include&#x60; (the default) lists them with their state, &#x60;exclude&#x60; leaves them out, &#x60;only&#x60; lists just those. Anything else is a 400. (optional, default to include)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last alert of the previous page. Must start with &#x60;alr_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;MonitoringAlertList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlertList> listAlertsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable String hidden, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listAlertsWithHttpInfo(trackberryVersion, shipment, hidden, limit, startingAfter, null);
  }

  /**
   * List open monitoring alerts
   * Use this to find shipments that Trackberry&#39;s monitoring says have a problem right now: tracking gone quiet, ETA overdue or slipped, cargo sitting at the terminal, and similar. Only open alerts of the kinds customers can see are listed, across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment. An alert a member snoozed or dismissed on the issues page is still open and is listed with its state (&#x60;snoozed_until&#x60;, &#x60;dismissed_at&#x60;); pass &#x60;hidden&#x60; to leave those out, as the issues page does, or to list only them.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param shipment Only alerts of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param hidden Whether to list alerts a member snoozed or dismissed. &#x60;include&#x60; (the default) lists them with their state, &#x60;exclude&#x60; leaves them out, &#x60;only&#x60; lists just those. Anything else is a 400. (optional, default to include)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last alert of the previous page. Must start with &#x60;alr_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;MonitoringAlertList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlertList> listAlertsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable String hidden, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listAlertsRequestBuilder(trackberryVersion, shipment, hidden, limit, startingAfter, headers);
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
          throw getApiException("listAlerts", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<MonitoringAlertList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        MonitoringAlertList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<MonitoringAlertList>() {});
        

        return new ApiResponse<MonitoringAlertList>(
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

  private HttpRequest.Builder listAlertsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable String hidden, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/alerts";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "shipment";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("shipment", shipment));
    localVarQueryParameterBaseName = "hidden";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("hidden", hidden));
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


  public static final class APIListAlertsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String shipment; // Only alerts of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
    @jakarta.annotation.Nullable
    private String hidden; // Whether to list alerts a member snoozed or dismissed. &#x60;include&#x60; (the default) lists them with their state, &#x60;exclude&#x60; leaves them out, &#x60;only&#x60; lists just those. Anything else is a 400. (optional, default to include)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last alert of the previous page. Must start with &#x60;alr_&#x60;; anything else is a 400. (optional)

    private APIListAlertsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.shipment = builder.shipment;
      this.hidden = builder.hidden;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String shipment() {
      return shipment;
    }
    @jakarta.annotation.Nullable
    public String hidden() {
      return hidden;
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
      private String shipment;
      private String hidden;
      private Integer limit;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder shipment(@jakarta.annotation.Nullable String shipment) {
        this.shipment = shipment;
        return this;
      }
      public Builder hidden(@jakarta.annotation.Nullable String hidden) {
        this.hidden = hidden;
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
      public APIListAlertsRequest build() {
        return new APIListAlertsRequest(this);
      }
    }
  }

  /**
   * List document checks across shipments
   * Use this to find paperwork and data problems: missing documents, packing list totals that disagree with the declared ones, invalid container numbers, and similar. By default only checks that failed or warned are listed; pass &#x60;status&#x60; to see others. Across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment.
   * @param apiRequest {@link APIListChecksRequest}
   * @return ShipmentCheckList
   * @throws ApiException if fails to make API call
   */
  public ShipmentCheckList listChecks(APIListChecksRequest apiRequest) throws ApiException {
    return listChecks(apiRequest, null);
  }

  /**
   * List document checks across shipments
   * Use this to find paperwork and data problems: missing documents, packing list totals that disagree with the declared ones, invalid container numbers, and similar. By default only checks that failed or warned are listed; pass &#x60;status&#x60; to see others. Across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment.
   * @param apiRequest {@link APIListChecksRequest}
   * @param headers Optional headers to include in the request
   * @return ShipmentCheckList
   * @throws ApiException if fails to make API call
   */
  public ShipmentCheckList listChecks(APIListChecksRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    List<String> status = apiRequest.status();
    @jakarta.annotation.Nullable
    String shipment = apiRequest.shipment();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listChecks(trackberryVersion, status, shipment, limit, startingAfter, headers);
  }

  /**
   * List document checks across shipments
   * Use this to find paperwork and data problems: missing documents, packing list totals that disagree with the declared ones, invalid container numbers, and similar. By default only checks that failed or warned are listed; pass &#x60;status&#x60; to see others. Across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment.
   * @param apiRequest {@link APIListChecksRequest}
   * @return ApiResponse&lt;ShipmentCheckList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentCheckList> listChecksWithHttpInfo(APIListChecksRequest apiRequest) throws ApiException {
    return listChecksWithHttpInfo(apiRequest, null);
  }

  /**
   * List document checks across shipments
   * Use this to find paperwork and data problems: missing documents, packing list totals that disagree with the declared ones, invalid container numbers, and similar. By default only checks that failed or warned are listed; pass &#x60;status&#x60; to see others. Across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment.
   * @param apiRequest {@link APIListChecksRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentCheckList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentCheckList> listChecksWithHttpInfo(APIListChecksRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    List<String> status = apiRequest.status();
    String shipment = apiRequest.shipment();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listChecksWithHttpInfo(trackberryVersion, status, shipment, limit, startingAfter, headers);
  }

  /**
   * List document checks across shipments
   * Use this to find paperwork and data problems: missing documents, packing list totals that disagree with the declared ones, invalid container numbers, and similar. By default only checks that failed or warned are listed; pass &#x60;status&#x60; to see others. Across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status Only checks in one of these statuses. One comma-separated value. Defaults to &#x60;failed,warning&#x60; when omitted or empty. An unknown status is a 400. (optional)
   * @param shipment Only checks of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last check of the previous page. Must start with &#x60;chk_&#x60;; anything else is a 400. (optional)
   * @return ShipmentCheckList
   * @throws ApiException if fails to make API call
   */
  public ShipmentCheckList listChecks(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listChecks(trackberryVersion, status, shipment, limit, startingAfter, null);
  }

  /**
   * List document checks across shipments
   * Use this to find paperwork and data problems: missing documents, packing list totals that disagree with the declared ones, invalid container numbers, and similar. By default only checks that failed or warned are listed; pass &#x60;status&#x60; to see others. Across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status Only checks in one of these statuses. One comma-separated value. Defaults to &#x60;failed,warning&#x60; when omitted or empty. An unknown status is a 400. (optional)
   * @param shipment Only checks of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last check of the previous page. Must start with &#x60;chk_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ShipmentCheckList
   * @throws ApiException if fails to make API call
   */
  public ShipmentCheckList listChecks(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<ShipmentCheckList> localVarResponse = listChecksWithHttpInfo(trackberryVersion, status, shipment, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List document checks across shipments
   * Use this to find paperwork and data problems: missing documents, packing list totals that disagree with the declared ones, invalid container numbers, and similar. By default only checks that failed or warned are listed; pass &#x60;status&#x60; to see others. Across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status Only checks in one of these statuses. One comma-separated value. Defaults to &#x60;failed,warning&#x60; when omitted or empty. An unknown status is a 400. (optional)
   * @param shipment Only checks of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last check of the previous page. Must start with &#x60;chk_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;ShipmentCheckList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentCheckList> listChecksWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listChecksWithHttpInfo(trackberryVersion, status, shipment, limit, startingAfter, null);
  }

  /**
   * List document checks across shipments
   * Use this to find paperwork and data problems: missing documents, packing list totals that disagree with the declared ones, invalid container numbers, and similar. By default only checks that failed or warned are listed; pass &#x60;status&#x60; to see others. Across all shipments (archived ones included), newest first, keyset paged. Pass &#x60;shipment&#x60; to look at one shipment.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param status Only checks in one of these statuses. One comma-separated value. Defaults to &#x60;failed,warning&#x60; when omitted or empty. An unknown status is a 400. (optional)
   * @param shipment Only checks of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last check of the previous page. Must start with &#x60;chk_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentCheckList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentCheckList> listChecksWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listChecksRequestBuilder(trackberryVersion, status, shipment, limit, startingAfter, headers);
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
          throw getApiException("listChecks", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ShipmentCheckList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ShipmentCheckList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ShipmentCheckList>() {});
        

        return new ApiResponse<ShipmentCheckList>(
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

  private HttpRequest.Builder listChecksRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable String shipment, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/checks";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "status", status));
    localVarQueryParameterBaseName = "shipment";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("shipment", shipment));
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


  public static final class APIListChecksRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private List<String> status; // Only checks in one of these statuses. One comma-separated value. Defaults to &#x60;failed,warning&#x60; when omitted or empty. An unknown status is a 400. (optional)
    @jakarta.annotation.Nullable
    private String shipment; // Only checks of this shipment. Must start with &#x60;shp_&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last check of the previous page. Must start with &#x60;chk_&#x60;; anything else is a 400. (optional)

    private APIListChecksRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.status = builder.status;
      this.shipment = builder.shipment;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public List<String> status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public String shipment() {
      return shipment;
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
      private List<String> status;
      private String shipment;
      private Integer limit;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder status(@jakarta.annotation.Nullable List<String> status) {
        this.status = status;
        return this;
      }
      public Builder shipment(@jakarta.annotation.Nullable String shipment) {
        this.shipment = shipment;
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
      public APIListChecksRequest build() {
        return new APIListChecksRequest(this);
      }
    }
  }

  /**
   * Bring a snoozed or dismissed alert back
   * Use this to undo &#x60;snooze_alert&#x60; or &#x60;dismiss_alert&#x60;: the alert is back on the issues page. An alert that was neither answers the same. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreAlertRequest}
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert restoreAlert(APIRestoreAlertRequest apiRequest) throws ApiException {
    return restoreAlert(apiRequest, null);
  }

  /**
   * Bring a snoozed or dismissed alert back
   * Use this to undo &#x60;snooze_alert&#x60; or &#x60;dismiss_alert&#x60;: the alert is back on the issues page. An alert that was neither answers the same. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreAlertRequest}
   * @param headers Optional headers to include in the request
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert restoreAlert(APIRestoreAlertRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String alertId = apiRequest.alertId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return restoreAlert(alertId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Bring a snoozed or dismissed alert back
   * Use this to undo &#x60;snooze_alert&#x60; or &#x60;dismiss_alert&#x60;: the alert is back on the issues page. An alert that was neither answers the same. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreAlertRequest}
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> restoreAlertWithHttpInfo(APIRestoreAlertRequest apiRequest) throws ApiException {
    return restoreAlertWithHttpInfo(apiRequest, null);
  }

  /**
   * Bring a snoozed or dismissed alert back
   * Use this to undo &#x60;snooze_alert&#x60; or &#x60;dismiss_alert&#x60;: the alert is back on the issues page. An alert that was neither answers the same. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreAlertRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> restoreAlertWithHttpInfo(APIRestoreAlertRequest apiRequest, Map<String, String> headers) throws ApiException {
    String alertId = apiRequest.alertId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return restoreAlertWithHttpInfo(alertId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Bring a snoozed or dismissed alert back
   * Use this to undo &#x60;snooze_alert&#x60; or &#x60;dismiss_alert&#x60;: the alert is back on the issues page. An alert that was neither answers the same. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.restored&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert restoreAlert(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return restoreAlert(alertId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Bring a snoozed or dismissed alert back
   * Use this to undo &#x60;snooze_alert&#x60; or &#x60;dismiss_alert&#x60;: the alert is back on the issues page. An alert that was neither answers the same. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.restored&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert restoreAlert(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<MonitoringAlert> localVarResponse = restoreAlertWithHttpInfo(alertId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Bring a snoozed or dismissed alert back
   * Use this to undo &#x60;snooze_alert&#x60; or &#x60;dismiss_alert&#x60;: the alert is back on the issues page. An alert that was neither answers the same. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.restored&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> restoreAlertWithHttpInfo(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return restoreAlertWithHttpInfo(alertId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Bring a snoozed or dismissed alert back
   * Use this to undo &#x60;snooze_alert&#x60; or &#x60;dismiss_alert&#x60;: the alert is back on the issues page. An alert that was neither answers the same. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.restored&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> restoreAlertWithHttpInfo(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = restoreAlertRequestBuilder(alertId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("restoreAlert", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<MonitoringAlert>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        MonitoringAlert responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<MonitoringAlert>() {});
        

        return new ApiResponse<MonitoringAlert>(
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

  private HttpRequest.Builder restoreAlertRequestBuilder(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'alertId' is set
    if (alertId == null) {
      throw new ApiException(400, "Missing the required parameter 'alertId' when calling restoreAlert");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling restoreAlert");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/alerts/{alert_id}/restoration"
        .replace("{alert_id}", ApiClient.urlEncode(alertId.toString()));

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


  public static final class APIRestoreAlertRequest {
    @jakarta.annotation.Nonnull
    private String alertId; // The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRestoreAlertRequest(Builder builder) {
      this.alertId = builder.alertId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String alertId() {
      return alertId;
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
      private String alertId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder alertId(@jakarta.annotation.Nonnull String alertId) {
        this.alertId = alertId;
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
      public APIRestoreAlertRequest build() {
        return new APIRestoreAlertRequest(this);
      }
    }
  }

  /**
   * Hide an alert for a few days
   * Use this when the user wants an alert out of the way for now. It disappears from the issues page for &#x60;days&#x60; (1, 3 or 7) and comes back on its own, or sooner if it escalates to critical. Snoozing again replaces the earlier snooze. &#x60;restore_alert&#x60; undoes it. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.snoozed&#x60;, made through the API.
   * @param apiRequest {@link APISnoozeAlertRequest}
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert snoozeAlert(APISnoozeAlertRequest apiRequest) throws ApiException {
    return snoozeAlert(apiRequest, null);
  }

  /**
   * Hide an alert for a few days
   * Use this when the user wants an alert out of the way for now. It disappears from the issues page for &#x60;days&#x60; (1, 3 or 7) and comes back on its own, or sooner if it escalates to critical. Snoozing again replaces the earlier snooze. &#x60;restore_alert&#x60; undoes it. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.snoozed&#x60;, made through the API.
   * @param apiRequest {@link APISnoozeAlertRequest}
   * @param headers Optional headers to include in the request
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert snoozeAlert(APISnoozeAlertRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String alertId = apiRequest.alertId();
    @jakarta.annotation.Nonnull
    SnoozeAlertRequest snoozeAlertRequest = apiRequest.snoozeAlertRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return snoozeAlert(alertId, snoozeAlertRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Hide an alert for a few days
   * Use this when the user wants an alert out of the way for now. It disappears from the issues page for &#x60;days&#x60; (1, 3 or 7) and comes back on its own, or sooner if it escalates to critical. Snoozing again replaces the earlier snooze. &#x60;restore_alert&#x60; undoes it. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.snoozed&#x60;, made through the API.
   * @param apiRequest {@link APISnoozeAlertRequest}
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> snoozeAlertWithHttpInfo(APISnoozeAlertRequest apiRequest) throws ApiException {
    return snoozeAlertWithHttpInfo(apiRequest, null);
  }

  /**
   * Hide an alert for a few days
   * Use this when the user wants an alert out of the way for now. It disappears from the issues page for &#x60;days&#x60; (1, 3 or 7) and comes back on its own, or sooner if it escalates to critical. Snoozing again replaces the earlier snooze. &#x60;restore_alert&#x60; undoes it. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.snoozed&#x60;, made through the API.
   * @param apiRequest {@link APISnoozeAlertRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> snoozeAlertWithHttpInfo(APISnoozeAlertRequest apiRequest, Map<String, String> headers) throws ApiException {
    String alertId = apiRequest.alertId();
    SnoozeAlertRequest snoozeAlertRequest = apiRequest.snoozeAlertRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return snoozeAlertWithHttpInfo(alertId, snoozeAlertRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Hide an alert for a few days
   * Use this when the user wants an alert out of the way for now. It disappears from the issues page for &#x60;days&#x60; (1, 3 or 7) and comes back on its own, or sooner if it escalates to critical. Snoozing again replaces the earlier snooze. &#x60;restore_alert&#x60; undoes it. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.snoozed&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param snoozeAlertRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert snoozeAlert(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull SnoozeAlertRequest snoozeAlertRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return snoozeAlert(alertId, snoozeAlertRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Hide an alert for a few days
   * Use this when the user wants an alert out of the way for now. It disappears from the issues page for &#x60;days&#x60; (1, 3 or 7) and comes back on its own, or sooner if it escalates to critical. Snoozing again replaces the earlier snooze. &#x60;restore_alert&#x60; undoes it. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.snoozed&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param snoozeAlertRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return MonitoringAlert
   * @throws ApiException if fails to make API call
   */
  public MonitoringAlert snoozeAlert(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull SnoozeAlertRequest snoozeAlertRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<MonitoringAlert> localVarResponse = snoozeAlertWithHttpInfo(alertId, snoozeAlertRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Hide an alert for a few days
   * Use this when the user wants an alert out of the way for now. It disappears from the issues page for &#x60;days&#x60; (1, 3 or 7) and comes back on its own, or sooner if it escalates to critical. Snoozing again replaces the earlier snooze. &#x60;restore_alert&#x60; undoes it. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.snoozed&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param snoozeAlertRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> snoozeAlertWithHttpInfo(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull SnoozeAlertRequest snoozeAlertRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return snoozeAlertWithHttpInfo(alertId, snoozeAlertRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Hide an alert for a few days
   * Use this when the user wants an alert out of the way for now. It disappears from the issues page for &#x60;days&#x60; (1, 3 or 7) and comes back on its own, or sooner if it escalates to critical. Snoozing again replaces the earlier snooze. &#x60;restore_alert&#x60; undoes it. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;alert.snoozed&#x60;, made through the API.
   * @param alertId The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
   * @param snoozeAlertRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;MonitoringAlert&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<MonitoringAlert> snoozeAlertWithHttpInfo(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull SnoozeAlertRequest snoozeAlertRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = snoozeAlertRequestBuilder(alertId, snoozeAlertRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("snoozeAlert", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<MonitoringAlert>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        MonitoringAlert responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<MonitoringAlert>() {});
        

        return new ApiResponse<MonitoringAlert>(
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

  private HttpRequest.Builder snoozeAlertRequestBuilder(@jakarta.annotation.Nonnull String alertId, @jakarta.annotation.Nonnull SnoozeAlertRequest snoozeAlertRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'alertId' is set
    if (alertId == null) {
      throw new ApiException(400, "Missing the required parameter 'alertId' when calling snoozeAlert");
    }
    // verify the required parameter 'snoozeAlertRequest' is set
    if (snoozeAlertRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'snoozeAlertRequest' when calling snoozeAlert");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/alerts/{alert_id}/snooze"
        .replace("{alert_id}", ApiClient.urlEncode(alertId.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(snoozeAlertRequest);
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


  public static final class APISnoozeAlertRequest {
    @jakarta.annotation.Nonnull
    private String alertId; // The alert id (&#x60;alr_&#x60; prefix), as &#x60;list_alerts&#x60; gives it. An id from another organization, a resolved alert, or an id with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private SnoozeAlertRequest snoozeAlertRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APISnoozeAlertRequest(Builder builder) {
      this.alertId = builder.alertId;
      this.snoozeAlertRequest = builder.snoozeAlertRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String alertId() {
      return alertId;
    }
    @jakarta.annotation.Nonnull
    public SnoozeAlertRequest snoozeAlertRequest() {
      return snoozeAlertRequest;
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
      private String alertId;
      private SnoozeAlertRequest snoozeAlertRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder alertId(@jakarta.annotation.Nonnull String alertId) {
        this.alertId = alertId;
        return this;
      }
      public Builder snoozeAlertRequest(@jakarta.annotation.Nonnull SnoozeAlertRequest snoozeAlertRequest) {
        this.snoozeAlertRequest = snoozeAlertRequest;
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
      public APISnoozeAlertRequest build() {
        return new APISnoozeAlertRequest(this);
      }
    }
  }

  /**
   * Withdraw the acceptance of a check
   * Use this when the user asks to undo an acceptance made with &#x60;acknowledge_check&#x60; or in Trackberry: the failing check holds the shipment back again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is not accepted answers the same and is not audited. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_unacknowledged&#x60;, made through the API.
   * @param apiRequest {@link APIUnacknowledgeCheckRequest}
   * @return CheckAcknowledgement
   * @throws ApiException if fails to make API call
   */
  public CheckAcknowledgement unacknowledgeCheck(APIUnacknowledgeCheckRequest apiRequest) throws ApiException {
    return unacknowledgeCheck(apiRequest, null);
  }

  /**
   * Withdraw the acceptance of a check
   * Use this when the user asks to undo an acceptance made with &#x60;acknowledge_check&#x60; or in Trackberry: the failing check holds the shipment back again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is not accepted answers the same and is not audited. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_unacknowledged&#x60;, made through the API.
   * @param apiRequest {@link APIUnacknowledgeCheckRequest}
   * @param headers Optional headers to include in the request
   * @return CheckAcknowledgement
   * @throws ApiException if fails to make API call
   */
  public CheckAcknowledgement unacknowledgeCheck(APIUnacknowledgeCheckRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String checkId = apiRequest.checkId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return unacknowledgeCheck(checkId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Withdraw the acceptance of a check
   * Use this when the user asks to undo an acceptance made with &#x60;acknowledge_check&#x60; or in Trackberry: the failing check holds the shipment back again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is not accepted answers the same and is not audited. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_unacknowledged&#x60;, made through the API.
   * @param apiRequest {@link APIUnacknowledgeCheckRequest}
   * @return ApiResponse&lt;CheckAcknowledgement&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckAcknowledgement> unacknowledgeCheckWithHttpInfo(APIUnacknowledgeCheckRequest apiRequest) throws ApiException {
    return unacknowledgeCheckWithHttpInfo(apiRequest, null);
  }

  /**
   * Withdraw the acceptance of a check
   * Use this when the user asks to undo an acceptance made with &#x60;acknowledge_check&#x60; or in Trackberry: the failing check holds the shipment back again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is not accepted answers the same and is not audited. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_unacknowledged&#x60;, made through the API.
   * @param apiRequest {@link APIUnacknowledgeCheckRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CheckAcknowledgement&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckAcknowledgement> unacknowledgeCheckWithHttpInfo(APIUnacknowledgeCheckRequest apiRequest, Map<String, String> headers) throws ApiException {
    String checkId = apiRequest.checkId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return unacknowledgeCheckWithHttpInfo(checkId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Withdraw the acceptance of a check
   * Use this when the user asks to undo an acceptance made with &#x60;acknowledge_check&#x60; or in Trackberry: the failing check holds the shipment back again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is not accepted answers the same and is not audited. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_unacknowledged&#x60;, made through the API.
   * @param checkId The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return CheckAcknowledgement
   * @throws ApiException if fails to make API call
   */
  public CheckAcknowledgement unacknowledgeCheck(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unacknowledgeCheck(checkId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Withdraw the acceptance of a check
   * Use this when the user asks to undo an acceptance made with &#x60;acknowledge_check&#x60; or in Trackberry: the failing check holds the shipment back again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is not accepted answers the same and is not audited. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_unacknowledged&#x60;, made through the API.
   * @param checkId The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return CheckAcknowledgement
   * @throws ApiException if fails to make API call
   */
  public CheckAcknowledgement unacknowledgeCheck(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<CheckAcknowledgement> localVarResponse = unacknowledgeCheckWithHttpInfo(checkId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Withdraw the acceptance of a check
   * Use this when the user asks to undo an acceptance made with &#x60;acknowledge_check&#x60; or in Trackberry: the failing check holds the shipment back again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is not accepted answers the same and is not audited. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_unacknowledged&#x60;, made through the API.
   * @param checkId The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;CheckAcknowledgement&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckAcknowledgement> unacknowledgeCheckWithHttpInfo(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unacknowledgeCheckWithHttpInfo(checkId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Withdraw the acceptance of a check
   * Use this when the user asks to undo an acceptance made with &#x60;acknowledge_check&#x60; or in Trackberry: the failing check holds the shipment back again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A check that is not accepted answers the same and is not audited. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.check_unacknowledged&#x60;, made through the API.
   * @param checkId The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CheckAcknowledgement&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckAcknowledgement> unacknowledgeCheckWithHttpInfo(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = unacknowledgeCheckRequestBuilder(checkId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("unacknowledgeCheck", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<CheckAcknowledgement>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        CheckAcknowledgement responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<CheckAcknowledgement>() {});
        

        return new ApiResponse<CheckAcknowledgement>(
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

  private HttpRequest.Builder unacknowledgeCheckRequestBuilder(@jakarta.annotation.Nonnull String checkId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'checkId' is set
    if (checkId == null) {
      throw new ApiException(400, "Missing the required parameter 'checkId' when calling unacknowledgeCheck");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/checks/{check_id}/acknowledgement"
        .replace("{check_id}", ApiClient.urlEncode(checkId.toString()));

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


  public static final class APIUnacknowledgeCheckRequest {
    @jakarta.annotation.Nonnull
    private String checkId; // The check result id (&#x60;chk_&#x60; prefix), as &#x60;list_checks&#x60; gives it. An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUnacknowledgeCheckRequest(Builder builder) {
      this.checkId = builder.checkId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String checkId() {
      return checkId;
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
      private String checkId;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder checkId(@jakarta.annotation.Nonnull String checkId) {
        this.checkId = checkId;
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
      public APIUnacknowledgeCheckRequest build() {
        return new APIUnacknowledgeCheckRequest(this);
      }
    }
  }

}
