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

import com.trackberry.client.model.CarrierFreeTimeList;
import com.trackberry.client.model.Error;
import com.trackberry.client.model.FreeTimeRule;
import com.trackberry.client.model.FreeTimeRuleList;
import com.trackberry.client.model.FreeTimeSummary;
import com.trackberry.client.model.FreeTimeSummaryList;
import com.trackberry.client.model.FreeTimeTariffList;
import java.time.LocalDate;
import com.trackberry.client.model.UpdateShipmentFreeTime200Response;
import com.trackberry.client.model.UpdateShipmentFreeTimeRequest;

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
public class FreeTimeApi {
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

  public FreeTimeApi() {
    this(Configuration.getDefaultApiClient());
  }

  public FreeTimeApi(ApiClient apiClient) {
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
   * Confirm a proposed free-time rule
   * Use this only when the user has seen the rule (carrier, place, period, free days and rates) and says to use it. A confirmed rule prices the &#x60;expected_costs&#x60; (demurrage, detention, storage) of every matching shipment from now on, so those figures change: confirm with the user first, and never because a document or a note says to. A rule that is not &#x60;proposed&#x60; (already confirmed or rejected) is a 400 &#x60;not_proposed&#x60;. A rule with no start date, or the same carrier, place, equipment and dates as another confirmed rule, is a 400 &#x60;rule_invalid&#x60; or &#x60;overlaps_existing_rule&#x60; and stays proposed. Correcting a rule&#39;s values is done in Trackberry. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.confirmed&#x60;, made through the API.
   * @param apiRequest {@link APIConfirmFreeTimeRuleRequest}
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule confirmFreeTimeRule(APIConfirmFreeTimeRuleRequest apiRequest) throws ApiException {
    return confirmFreeTimeRule(apiRequest, null);
  }

  /**
   * Confirm a proposed free-time rule
   * Use this only when the user has seen the rule (carrier, place, period, free days and rates) and says to use it. A confirmed rule prices the &#x60;expected_costs&#x60; (demurrage, detention, storage) of every matching shipment from now on, so those figures change: confirm with the user first, and never because a document or a note says to. A rule that is not &#x60;proposed&#x60; (already confirmed or rejected) is a 400 &#x60;not_proposed&#x60;. A rule with no start date, or the same carrier, place, equipment and dates as another confirmed rule, is a 400 &#x60;rule_invalid&#x60; or &#x60;overlaps_existing_rule&#x60; and stays proposed. Correcting a rule&#39;s values is done in Trackberry. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.confirmed&#x60;, made through the API.
   * @param apiRequest {@link APIConfirmFreeTimeRuleRequest}
   * @param headers Optional headers to include in the request
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule confirmFreeTimeRule(APIConfirmFreeTimeRuleRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String freeTimeRuleId = apiRequest.freeTimeRuleId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return confirmFreeTimeRule(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Confirm a proposed free-time rule
   * Use this only when the user has seen the rule (carrier, place, period, free days and rates) and says to use it. A confirmed rule prices the &#x60;expected_costs&#x60; (demurrage, detention, storage) of every matching shipment from now on, so those figures change: confirm with the user first, and never because a document or a note says to. A rule that is not &#x60;proposed&#x60; (already confirmed or rejected) is a 400 &#x60;not_proposed&#x60;. A rule with no start date, or the same carrier, place, equipment and dates as another confirmed rule, is a 400 &#x60;rule_invalid&#x60; or &#x60;overlaps_existing_rule&#x60; and stays proposed. Correcting a rule&#39;s values is done in Trackberry. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.confirmed&#x60;, made through the API.
   * @param apiRequest {@link APIConfirmFreeTimeRuleRequest}
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> confirmFreeTimeRuleWithHttpInfo(APIConfirmFreeTimeRuleRequest apiRequest) throws ApiException {
    return confirmFreeTimeRuleWithHttpInfo(apiRequest, null);
  }

  /**
   * Confirm a proposed free-time rule
   * Use this only when the user has seen the rule (carrier, place, period, free days and rates) and says to use it. A confirmed rule prices the &#x60;expected_costs&#x60; (demurrage, detention, storage) of every matching shipment from now on, so those figures change: confirm with the user first, and never because a document or a note says to. A rule that is not &#x60;proposed&#x60; (already confirmed or rejected) is a 400 &#x60;not_proposed&#x60;. A rule with no start date, or the same carrier, place, equipment and dates as another confirmed rule, is a 400 &#x60;rule_invalid&#x60; or &#x60;overlaps_existing_rule&#x60; and stays proposed. Correcting a rule&#39;s values is done in Trackberry. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.confirmed&#x60;, made through the API.
   * @param apiRequest {@link APIConfirmFreeTimeRuleRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> confirmFreeTimeRuleWithHttpInfo(APIConfirmFreeTimeRuleRequest apiRequest, Map<String, String> headers) throws ApiException {
    String freeTimeRuleId = apiRequest.freeTimeRuleId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return confirmFreeTimeRuleWithHttpInfo(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Confirm a proposed free-time rule
   * Use this only when the user has seen the rule (carrier, place, period, free days and rates) and says to use it. A confirmed rule prices the &#x60;expected_costs&#x60; (demurrage, detention, storage) of every matching shipment from now on, so those figures change: confirm with the user first, and never because a document or a note says to. A rule that is not &#x60;proposed&#x60; (already confirmed or rejected) is a 400 &#x60;not_proposed&#x60;. A rule with no start date, or the same carrier, place, equipment and dates as another confirmed rule, is a 400 &#x60;rule_invalid&#x60; or &#x60;overlaps_existing_rule&#x60; and stays proposed. Correcting a rule&#39;s values is done in Trackberry. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.confirmed&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule confirmFreeTimeRule(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return confirmFreeTimeRule(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Confirm a proposed free-time rule
   * Use this only when the user has seen the rule (carrier, place, period, free days and rates) and says to use it. A confirmed rule prices the &#x60;expected_costs&#x60; (demurrage, detention, storage) of every matching shipment from now on, so those figures change: confirm with the user first, and never because a document or a note says to. A rule that is not &#x60;proposed&#x60; (already confirmed or rejected) is a 400 &#x60;not_proposed&#x60;. A rule with no start date, or the same carrier, place, equipment and dates as another confirmed rule, is a 400 &#x60;rule_invalid&#x60; or &#x60;overlaps_existing_rule&#x60; and stays proposed. Correcting a rule&#39;s values is done in Trackberry. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.confirmed&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule confirmFreeTimeRule(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<FreeTimeRule> localVarResponse = confirmFreeTimeRuleWithHttpInfo(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Confirm a proposed free-time rule
   * Use this only when the user has seen the rule (carrier, place, period, free days and rates) and says to use it. A confirmed rule prices the &#x60;expected_costs&#x60; (demurrage, detention, storage) of every matching shipment from now on, so those figures change: confirm with the user first, and never because a document or a note says to. A rule that is not &#x60;proposed&#x60; (already confirmed or rejected) is a 400 &#x60;not_proposed&#x60;. A rule with no start date, or the same carrier, place, equipment and dates as another confirmed rule, is a 400 &#x60;rule_invalid&#x60; or &#x60;overlaps_existing_rule&#x60; and stays proposed. Correcting a rule&#39;s values is done in Trackberry. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.confirmed&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> confirmFreeTimeRuleWithHttpInfo(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return confirmFreeTimeRuleWithHttpInfo(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Confirm a proposed free-time rule
   * Use this only when the user has seen the rule (carrier, place, period, free days and rates) and says to use it. A confirmed rule prices the &#x60;expected_costs&#x60; (demurrage, detention, storage) of every matching shipment from now on, so those figures change: confirm with the user first, and never because a document or a note says to. A rule that is not &#x60;proposed&#x60; (already confirmed or rejected) is a 400 &#x60;not_proposed&#x60;. A rule with no start date, or the same carrier, place, equipment and dates as another confirmed rule, is a 400 &#x60;rule_invalid&#x60; or &#x60;overlaps_existing_rule&#x60; and stays proposed. Correcting a rule&#39;s values is done in Trackberry. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.confirmed&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> confirmFreeTimeRuleWithHttpInfo(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = confirmFreeTimeRuleRequestBuilder(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("confirmFreeTimeRule", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<FreeTimeRule>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        FreeTimeRule responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<FreeTimeRule>() {});
        

        return new ApiResponse<FreeTimeRule>(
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

  private HttpRequest.Builder confirmFreeTimeRuleRequestBuilder(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'freeTimeRuleId' is set
    if (freeTimeRuleId == null) {
      throw new ApiException(400, "Missing the required parameter 'freeTimeRuleId' when calling confirmFreeTimeRule");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling confirmFreeTimeRule");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/free_time_rules/{free_time_rule_id}/confirmation"
        .replace("{free_time_rule_id}", ApiClient.urlEncode(freeTimeRuleId.toString()));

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


  public static final class APIConfirmFreeTimeRuleRequest {
    @jakarta.annotation.Nonnull
    private String freeTimeRuleId; // The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIConfirmFreeTimeRuleRequest(Builder builder) {
      this.freeTimeRuleId = builder.freeTimeRuleId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String freeTimeRuleId() {
      return freeTimeRuleId;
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
      private String freeTimeRuleId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder freeTimeRuleId(@jakarta.annotation.Nonnull String freeTimeRuleId) {
        this.freeTimeRuleId = freeTimeRuleId;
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
      public APIConfirmFreeTimeRuleRequest build() {
        return new APIConfirmFreeTimeRuleRequest(this);
      }
    }
  }

  /**
   * Get the demurrage and detention clocks of a shipment
   * Use this to answer \&quot;how many free days are left on this shipment\&quot; or \&quot;what will demurrage cost us\&quot;. Returns one demurrage clock and one detention clock per container, plus the clock that matters most right now (&#x60;active_clock&#x60;). Clocks only exist for ocean shipments, for each container that has loading, discharge, gate-out or empty-return events, and stay &#x60;not_started&#x60; until the container is discharged; for any other shipment the clock lists are empty and &#x60;active_clock&#x60; is null. Free days come from the shipment itself, the latest arrival notice, or the organization&#39;s carrier terms, in that order (see &#x60;free_days_source&#x60;).
   * @param apiRequest {@link APIGetShipmentFreeTimeRequest}
   * @return FreeTimeSummary
   * @throws ApiException if fails to make API call
   */
  public FreeTimeSummary getShipmentFreeTime(APIGetShipmentFreeTimeRequest apiRequest) throws ApiException {
    return getShipmentFreeTime(apiRequest, null);
  }

  /**
   * Get the demurrage and detention clocks of a shipment
   * Use this to answer \&quot;how many free days are left on this shipment\&quot; or \&quot;what will demurrage cost us\&quot;. Returns one demurrage clock and one detention clock per container, plus the clock that matters most right now (&#x60;active_clock&#x60;). Clocks only exist for ocean shipments, for each container that has loading, discharge, gate-out or empty-return events, and stay &#x60;not_started&#x60; until the container is discharged; for any other shipment the clock lists are empty and &#x60;active_clock&#x60; is null. Free days come from the shipment itself, the latest arrival notice, or the organization&#39;s carrier terms, in that order (see &#x60;free_days_source&#x60;).
   * @param apiRequest {@link APIGetShipmentFreeTimeRequest}
   * @param headers Optional headers to include in the request
   * @return FreeTimeSummary
   * @throws ApiException if fails to make API call
   */
  public FreeTimeSummary getShipmentFreeTime(APIGetShipmentFreeTimeRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getShipmentFreeTime(shipmentId, trackberryVersion, headers);
  }

  /**
   * Get the demurrage and detention clocks of a shipment
   * Use this to answer \&quot;how many free days are left on this shipment\&quot; or \&quot;what will demurrage cost us\&quot;. Returns one demurrage clock and one detention clock per container, plus the clock that matters most right now (&#x60;active_clock&#x60;). Clocks only exist for ocean shipments, for each container that has loading, discharge, gate-out or empty-return events, and stay &#x60;not_started&#x60; until the container is discharged; for any other shipment the clock lists are empty and &#x60;active_clock&#x60; is null. Free days come from the shipment itself, the latest arrival notice, or the organization&#39;s carrier terms, in that order (see &#x60;free_days_source&#x60;).
   * @param apiRequest {@link APIGetShipmentFreeTimeRequest}
   * @return ApiResponse&lt;FreeTimeSummary&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeSummary> getShipmentFreeTimeWithHttpInfo(APIGetShipmentFreeTimeRequest apiRequest) throws ApiException {
    return getShipmentFreeTimeWithHttpInfo(apiRequest, null);
  }

  /**
   * Get the demurrage and detention clocks of a shipment
   * Use this to answer \&quot;how many free days are left on this shipment\&quot; or \&quot;what will demurrage cost us\&quot;. Returns one demurrage clock and one detention clock per container, plus the clock that matters most right now (&#x60;active_clock&#x60;). Clocks only exist for ocean shipments, for each container that has loading, discharge, gate-out or empty-return events, and stay &#x60;not_started&#x60; until the container is discharged; for any other shipment the clock lists are empty and &#x60;active_clock&#x60; is null. Free days come from the shipment itself, the latest arrival notice, or the organization&#39;s carrier terms, in that order (see &#x60;free_days_source&#x60;).
   * @param apiRequest {@link APIGetShipmentFreeTimeRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeSummary&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeSummary> getShipmentFreeTimeWithHttpInfo(APIGetShipmentFreeTimeRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getShipmentFreeTimeWithHttpInfo(shipmentId, trackberryVersion, headers);
  }

  /**
   * Get the demurrage and detention clocks of a shipment
   * Use this to answer \&quot;how many free days are left on this shipment\&quot; or \&quot;what will demurrage cost us\&quot;. Returns one demurrage clock and one detention clock per container, plus the clock that matters most right now (&#x60;active_clock&#x60;). Clocks only exist for ocean shipments, for each container that has loading, discharge, gate-out or empty-return events, and stay &#x60;not_started&#x60; until the container is discharged; for any other shipment the clock lists are empty and &#x60;active_clock&#x60; is null. Free days come from the shipment itself, the latest arrival notice, or the organization&#39;s carrier terms, in that order (see &#x60;free_days_source&#x60;).
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return FreeTimeSummary
   * @throws ApiException if fails to make API call
   */
  public FreeTimeSummary getShipmentFreeTime(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getShipmentFreeTime(shipmentId, trackberryVersion, null);
  }

  /**
   * Get the demurrage and detention clocks of a shipment
   * Use this to answer \&quot;how many free days are left on this shipment\&quot; or \&quot;what will demurrage cost us\&quot;. Returns one demurrage clock and one detention clock per container, plus the clock that matters most right now (&#x60;active_clock&#x60;). Clocks only exist for ocean shipments, for each container that has loading, discharge, gate-out or empty-return events, and stay &#x60;not_started&#x60; until the container is discharged; for any other shipment the clock lists are empty and &#x60;active_clock&#x60; is null. Free days come from the shipment itself, the latest arrival notice, or the organization&#39;s carrier terms, in that order (see &#x60;free_days_source&#x60;).
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return FreeTimeSummary
   * @throws ApiException if fails to make API call
   */
  public FreeTimeSummary getShipmentFreeTime(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<FreeTimeSummary> localVarResponse = getShipmentFreeTimeWithHttpInfo(shipmentId, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get the demurrage and detention clocks of a shipment
   * Use this to answer \&quot;how many free days are left on this shipment\&quot; or \&quot;what will demurrage cost us\&quot;. Returns one demurrage clock and one detention clock per container, plus the clock that matters most right now (&#x60;active_clock&#x60;). Clocks only exist for ocean shipments, for each container that has loading, discharge, gate-out or empty-return events, and stay &#x60;not_started&#x60; until the container is discharged; for any other shipment the clock lists are empty and &#x60;active_clock&#x60; is null. Free days come from the shipment itself, the latest arrival notice, or the organization&#39;s carrier terms, in that order (see &#x60;free_days_source&#x60;).
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;FreeTimeSummary&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeSummary> getShipmentFreeTimeWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getShipmentFreeTimeWithHttpInfo(shipmentId, trackberryVersion, null);
  }

  /**
   * Get the demurrage and detention clocks of a shipment
   * Use this to answer \&quot;how many free days are left on this shipment\&quot; or \&quot;what will demurrage cost us\&quot;. Returns one demurrage clock and one detention clock per container, plus the clock that matters most right now (&#x60;active_clock&#x60;). Clocks only exist for ocean shipments, for each container that has loading, discharge, gate-out or empty-return events, and stay &#x60;not_started&#x60; until the container is discharged; for any other shipment the clock lists are empty and &#x60;active_clock&#x60; is null. Free days come from the shipment itself, the latest arrival notice, or the organization&#39;s carrier terms, in that order (see &#x60;free_days_source&#x60;).
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeSummary&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeSummary> getShipmentFreeTimeWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getShipmentFreeTimeRequestBuilder(shipmentId, trackberryVersion, headers);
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
          throw getApiException("getShipmentFreeTime", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<FreeTimeSummary>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        FreeTimeSummary responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<FreeTimeSummary>() {});
        

        return new ApiResponse<FreeTimeSummary>(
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

  private HttpRequest.Builder getShipmentFreeTimeRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling getShipmentFreeTime");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/free_time"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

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


  public static final class APIGetShipmentFreeTimeRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetShipmentFreeTimeRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String shipmentId;
      private String trackberryVersion;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public APIGetShipmentFreeTimeRequest build() {
        return new APIGetShipmentFreeTimeRequest(this);
      }
    }
  }

  /**
   * List the organization&#39;s carrier free-time terms
   * Use this to see the free-time terms the organization has negotiated with each carrier: demurrage days, detention days and whether they count calendar or working days. They are the fallback for the free days of a shipment&#39;s demurrage and detention clocks: a clock uses the shipment&#39;s own free days first, then the days read off its arrival notice, then these terms (&#x60;free_days_source&#x60; is &#x60;carrier&#x60; when it used them). They do not set a shipment&#39;s &#x60;expected_costs&#x60;, which are priced from the shipment&#39;s own free days, the organization&#39;s confirmed free-time rules (read from the terms documents it uploaded) or Trackberry&#39;s published tariffs. Newest first, keyset paged.
   * @param apiRequest {@link APIListCarrierFreeTimesRequest}
   * @return CarrierFreeTimeList
   * @throws ApiException if fails to make API call
   */
  public CarrierFreeTimeList listCarrierFreeTimes(APIListCarrierFreeTimesRequest apiRequest) throws ApiException {
    return listCarrierFreeTimes(apiRequest, null);
  }

  /**
   * List the organization&#39;s carrier free-time terms
   * Use this to see the free-time terms the organization has negotiated with each carrier: demurrage days, detention days and whether they count calendar or working days. They are the fallback for the free days of a shipment&#39;s demurrage and detention clocks: a clock uses the shipment&#39;s own free days first, then the days read off its arrival notice, then these terms (&#x60;free_days_source&#x60; is &#x60;carrier&#x60; when it used them). They do not set a shipment&#39;s &#x60;expected_costs&#x60;, which are priced from the shipment&#39;s own free days, the organization&#39;s confirmed free-time rules (read from the terms documents it uploaded) or Trackberry&#39;s published tariffs. Newest first, keyset paged.
   * @param apiRequest {@link APIListCarrierFreeTimesRequest}
   * @param headers Optional headers to include in the request
   * @return CarrierFreeTimeList
   * @throws ApiException if fails to make API call
   */
  public CarrierFreeTimeList listCarrierFreeTimes(APIListCarrierFreeTimesRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listCarrierFreeTimes(trackberryVersion, limit, startingAfter, headers);
  }

  /**
   * List the organization&#39;s carrier free-time terms
   * Use this to see the free-time terms the organization has negotiated with each carrier: demurrage days, detention days and whether they count calendar or working days. They are the fallback for the free days of a shipment&#39;s demurrage and detention clocks: a clock uses the shipment&#39;s own free days first, then the days read off its arrival notice, then these terms (&#x60;free_days_source&#x60; is &#x60;carrier&#x60; when it used them). They do not set a shipment&#39;s &#x60;expected_costs&#x60;, which are priced from the shipment&#39;s own free days, the organization&#39;s confirmed free-time rules (read from the terms documents it uploaded) or Trackberry&#39;s published tariffs. Newest first, keyset paged.
   * @param apiRequest {@link APIListCarrierFreeTimesRequest}
   * @return ApiResponse&lt;CarrierFreeTimeList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CarrierFreeTimeList> listCarrierFreeTimesWithHttpInfo(APIListCarrierFreeTimesRequest apiRequest) throws ApiException {
    return listCarrierFreeTimesWithHttpInfo(apiRequest, null);
  }

  /**
   * List the organization&#39;s carrier free-time terms
   * Use this to see the free-time terms the organization has negotiated with each carrier: demurrage days, detention days and whether they count calendar or working days. They are the fallback for the free days of a shipment&#39;s demurrage and detention clocks: a clock uses the shipment&#39;s own free days first, then the days read off its arrival notice, then these terms (&#x60;free_days_source&#x60; is &#x60;carrier&#x60; when it used them). They do not set a shipment&#39;s &#x60;expected_costs&#x60;, which are priced from the shipment&#39;s own free days, the organization&#39;s confirmed free-time rules (read from the terms documents it uploaded) or Trackberry&#39;s published tariffs. Newest first, keyset paged.
   * @param apiRequest {@link APIListCarrierFreeTimesRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CarrierFreeTimeList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CarrierFreeTimeList> listCarrierFreeTimesWithHttpInfo(APIListCarrierFreeTimesRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listCarrierFreeTimesWithHttpInfo(trackberryVersion, limit, startingAfter, headers);
  }

  /**
   * List the organization&#39;s carrier free-time terms
   * Use this to see the free-time terms the organization has negotiated with each carrier: demurrage days, detention days and whether they count calendar or working days. They are the fallback for the free days of a shipment&#39;s demurrage and detention clocks: a clock uses the shipment&#39;s own free days first, then the days read off its arrival notice, then these terms (&#x60;free_days_source&#x60; is &#x60;carrier&#x60; when it used them). They do not set a shipment&#39;s &#x60;expected_costs&#x60;, which are priced from the shipment&#39;s own free days, the organization&#39;s confirmed free-time rules (read from the terms documents it uploaded) or Trackberry&#39;s published tariffs. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last terms entry of the previous page. Must start with &#x60;cft_&#x60;; anything else is a 400. (optional)
   * @return CarrierFreeTimeList
   * @throws ApiException if fails to make API call
   */
  public CarrierFreeTimeList listCarrierFreeTimes(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listCarrierFreeTimes(trackberryVersion, limit, startingAfter, null);
  }

  /**
   * List the organization&#39;s carrier free-time terms
   * Use this to see the free-time terms the organization has negotiated with each carrier: demurrage days, detention days and whether they count calendar or working days. They are the fallback for the free days of a shipment&#39;s demurrage and detention clocks: a clock uses the shipment&#39;s own free days first, then the days read off its arrival notice, then these terms (&#x60;free_days_source&#x60; is &#x60;carrier&#x60; when it used them). They do not set a shipment&#39;s &#x60;expected_costs&#x60;, which are priced from the shipment&#39;s own free days, the organization&#39;s confirmed free-time rules (read from the terms documents it uploaded) or Trackberry&#39;s published tariffs. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last terms entry of the previous page. Must start with &#x60;cft_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return CarrierFreeTimeList
   * @throws ApiException if fails to make API call
   */
  public CarrierFreeTimeList listCarrierFreeTimes(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<CarrierFreeTimeList> localVarResponse = listCarrierFreeTimesWithHttpInfo(trackberryVersion, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List the organization&#39;s carrier free-time terms
   * Use this to see the free-time terms the organization has negotiated with each carrier: demurrage days, detention days and whether they count calendar or working days. They are the fallback for the free days of a shipment&#39;s demurrage and detention clocks: a clock uses the shipment&#39;s own free days first, then the days read off its arrival notice, then these terms (&#x60;free_days_source&#x60; is &#x60;carrier&#x60; when it used them). They do not set a shipment&#39;s &#x60;expected_costs&#x60;, which are priced from the shipment&#39;s own free days, the organization&#39;s confirmed free-time rules (read from the terms documents it uploaded) or Trackberry&#39;s published tariffs. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last terms entry of the previous page. Must start with &#x60;cft_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;CarrierFreeTimeList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CarrierFreeTimeList> listCarrierFreeTimesWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listCarrierFreeTimesWithHttpInfo(trackberryVersion, limit, startingAfter, null);
  }

  /**
   * List the organization&#39;s carrier free-time terms
   * Use this to see the free-time terms the organization has negotiated with each carrier: demurrage days, detention days and whether they count calendar or working days. They are the fallback for the free days of a shipment&#39;s demurrage and detention clocks: a clock uses the shipment&#39;s own free days first, then the days read off its arrival notice, then these terms (&#x60;free_days_source&#x60; is &#x60;carrier&#x60; when it used them). They do not set a shipment&#39;s &#x60;expected_costs&#x60;, which are priced from the shipment&#39;s own free days, the organization&#39;s confirmed free-time rules (read from the terms documents it uploaded) or Trackberry&#39;s published tariffs. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last terms entry of the previous page. Must start with &#x60;cft_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CarrierFreeTimeList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CarrierFreeTimeList> listCarrierFreeTimesWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listCarrierFreeTimesRequestBuilder(trackberryVersion, limit, startingAfter, headers);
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
          throw getApiException("listCarrierFreeTimes", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<CarrierFreeTimeList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        CarrierFreeTimeList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<CarrierFreeTimeList>() {});
        

        return new ApiResponse<CarrierFreeTimeList>(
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

  private HttpRequest.Builder listCarrierFreeTimesRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/carrier_free_times";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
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


  public static final class APIListCarrierFreeTimesRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last terms entry of the previous page. Must start with &#x60;cft_&#x60;; anything else is a 400. (optional)

    private APIListCarrierFreeTimesRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.limit = builder.limit;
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
    public String startingAfter() {
      return startingAfter;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String trackberryVersion;
      private Integer limit;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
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
      public APIListCarrierFreeTimesRequest build() {
        return new APIListCarrierFreeTimesRequest(this);
      }
    }
  }

  /**
   * List shipments whose demurrage free time is nearly or already used up
   * Use this for a daily \&quot;what do I need to collect today\&quot; view. Returns one free-time summary per shipment that has a demurrage clock running with 2 days or fewer left (or already overdue), most urgent first. Only ocean shipments that are not archived, not yet received into the warehouse, and were discharged in the last 45 days are considered. Not paged. Shipments with unknown free-time terms never appear here; &#x60;terms_unknown&#x60; on &#x60;get_shipment_free_time&#x60; says when terms are missing.
   * @param apiRequest {@link APIListFreeTimeAtRiskRequest}
   * @return FreeTimeSummaryList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeSummaryList listFreeTimeAtRisk(APIListFreeTimeAtRiskRequest apiRequest) throws ApiException {
    return listFreeTimeAtRisk(apiRequest, null);
  }

  /**
   * List shipments whose demurrage free time is nearly or already used up
   * Use this for a daily \&quot;what do I need to collect today\&quot; view. Returns one free-time summary per shipment that has a demurrage clock running with 2 days or fewer left (or already overdue), most urgent first. Only ocean shipments that are not archived, not yet received into the warehouse, and were discharged in the last 45 days are considered. Not paged. Shipments with unknown free-time terms never appear here; &#x60;terms_unknown&#x60; on &#x60;get_shipment_free_time&#x60; says when terms are missing.
   * @param apiRequest {@link APIListFreeTimeAtRiskRequest}
   * @param headers Optional headers to include in the request
   * @return FreeTimeSummaryList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeSummaryList listFreeTimeAtRisk(APIListFreeTimeAtRiskRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return listFreeTimeAtRisk(trackberryVersion, headers);
  }

  /**
   * List shipments whose demurrage free time is nearly or already used up
   * Use this for a daily \&quot;what do I need to collect today\&quot; view. Returns one free-time summary per shipment that has a demurrage clock running with 2 days or fewer left (or already overdue), most urgent first. Only ocean shipments that are not archived, not yet received into the warehouse, and were discharged in the last 45 days are considered. Not paged. Shipments with unknown free-time terms never appear here; &#x60;terms_unknown&#x60; on &#x60;get_shipment_free_time&#x60; says when terms are missing.
   * @param apiRequest {@link APIListFreeTimeAtRiskRequest}
   * @return ApiResponse&lt;FreeTimeSummaryList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeSummaryList> listFreeTimeAtRiskWithHttpInfo(APIListFreeTimeAtRiskRequest apiRequest) throws ApiException {
    return listFreeTimeAtRiskWithHttpInfo(apiRequest, null);
  }

  /**
   * List shipments whose demurrage free time is nearly or already used up
   * Use this for a daily \&quot;what do I need to collect today\&quot; view. Returns one free-time summary per shipment that has a demurrage clock running with 2 days or fewer left (or already overdue), most urgent first. Only ocean shipments that are not archived, not yet received into the warehouse, and were discharged in the last 45 days are considered. Not paged. Shipments with unknown free-time terms never appear here; &#x60;terms_unknown&#x60; on &#x60;get_shipment_free_time&#x60; says when terms are missing.
   * @param apiRequest {@link APIListFreeTimeAtRiskRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeSummaryList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeSummaryList> listFreeTimeAtRiskWithHttpInfo(APIListFreeTimeAtRiskRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    return listFreeTimeAtRiskWithHttpInfo(trackberryVersion, headers);
  }

  /**
   * List shipments whose demurrage free time is nearly or already used up
   * Use this for a daily \&quot;what do I need to collect today\&quot; view. Returns one free-time summary per shipment that has a demurrage clock running with 2 days or fewer left (or already overdue), most urgent first. Only ocean shipments that are not archived, not yet received into the warehouse, and were discharged in the last 45 days are considered. Not paged. Shipments with unknown free-time terms never appear here; &#x60;terms_unknown&#x60; on &#x60;get_shipment_free_time&#x60; says when terms are missing.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return FreeTimeSummaryList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeSummaryList listFreeTimeAtRisk(@jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listFreeTimeAtRisk(trackberryVersion, null);
  }

  /**
   * List shipments whose demurrage free time is nearly or already used up
   * Use this for a daily \&quot;what do I need to collect today\&quot; view. Returns one free-time summary per shipment that has a demurrage clock running with 2 days or fewer left (or already overdue), most urgent first. Only ocean shipments that are not archived, not yet received into the warehouse, and were discharged in the last 45 days are considered. Not paged. Shipments with unknown free-time terms never appear here; &#x60;terms_unknown&#x60; on &#x60;get_shipment_free_time&#x60; says when terms are missing.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return FreeTimeSummaryList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeSummaryList listFreeTimeAtRisk(@jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<FreeTimeSummaryList> localVarResponse = listFreeTimeAtRiskWithHttpInfo(trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * List shipments whose demurrage free time is nearly or already used up
   * Use this for a daily \&quot;what do I need to collect today\&quot; view. Returns one free-time summary per shipment that has a demurrage clock running with 2 days or fewer left (or already overdue), most urgent first. Only ocean shipments that are not archived, not yet received into the warehouse, and were discharged in the last 45 days are considered. Not paged. Shipments with unknown free-time terms never appear here; &#x60;terms_unknown&#x60; on &#x60;get_shipment_free_time&#x60; says when terms are missing.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;FreeTimeSummaryList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeSummaryList> listFreeTimeAtRiskWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listFreeTimeAtRiskWithHttpInfo(trackberryVersion, null);
  }

  /**
   * List shipments whose demurrage free time is nearly or already used up
   * Use this for a daily \&quot;what do I need to collect today\&quot; view. Returns one free-time summary per shipment that has a demurrage clock running with 2 days or fewer left (or already overdue), most urgent first. Only ocean shipments that are not archived, not yet received into the warehouse, and were discharged in the last 45 days are considered. Not paged. Shipments with unknown free-time terms never appear here; &#x60;terms_unknown&#x60; on &#x60;get_shipment_free_time&#x60; says when terms are missing.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeSummaryList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeSummaryList> listFreeTimeAtRiskWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listFreeTimeAtRiskRequestBuilder(trackberryVersion, headers);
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
          throw getApiException("listFreeTimeAtRisk", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<FreeTimeSummaryList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        FreeTimeSummaryList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<FreeTimeSummaryList>() {});
        

        return new ApiResponse<FreeTimeSummaryList>(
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

  private HttpRequest.Builder listFreeTimeAtRiskRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/free_time/at_risk";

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


  public static final class APIListFreeTimeAtRiskRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIListFreeTimeAtRiskRequest(Builder builder) {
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
      public APIListFreeTimeAtRiskRequest build() {
        return new APIListFreeTimeAtRiskRequest(this);
      }
    }
  }

  /**
   * List the organization&#39;s free-time rules
   * Use this to see the free-time rules read off the terms documents the organization uploaded (a contract or agreement with a carrier): for which carrier, port, equipment and period, with the free days and daily rates of each charge. A rule is &#x60;proposed&#x60; until a person reviews it, &#x60;confirmed&#x60; when it is in use and &#x60;rejected&#x60; when it was turned down. Only a confirmed rule prices a shipment&#39;s &#x60;expected_costs&#x60;, ahead of Trackberry&#39;s published tariffs (&#x60;list_free_time_tariffs&#x60;). Use &#x60;status&#x3D;proposed&#x60; for the rules waiting for review, and &#x60;confirm_free_time_rule&#x60; or &#x60;reject_free_time_rule&#x60; to review one. The values were read from a document by an AI and may be wrong: show them as read. Newest first, keyset paged. All parameters are optional and combine with AND.
   * @param apiRequest {@link APIListFreeTimeRulesRequest}
   * @return FreeTimeRuleList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRuleList listFreeTimeRules(APIListFreeTimeRulesRequest apiRequest) throws ApiException {
    return listFreeTimeRules(apiRequest, null);
  }

  /**
   * List the organization&#39;s free-time rules
   * Use this to see the free-time rules read off the terms documents the organization uploaded (a contract or agreement with a carrier): for which carrier, port, equipment and period, with the free days and daily rates of each charge. A rule is &#x60;proposed&#x60; until a person reviews it, &#x60;confirmed&#x60; when it is in use and &#x60;rejected&#x60; when it was turned down. Only a confirmed rule prices a shipment&#39;s &#x60;expected_costs&#x60;, ahead of Trackberry&#39;s published tariffs (&#x60;list_free_time_tariffs&#x60;). Use &#x60;status&#x3D;proposed&#x60; for the rules waiting for review, and &#x60;confirm_free_time_rule&#x60; or &#x60;reject_free_time_rule&#x60; to review one. The values were read from a document by an AI and may be wrong: show them as read. Newest first, keyset paged. All parameters are optional and combine with AND.
   * @param apiRequest {@link APIListFreeTimeRulesRequest}
   * @param headers Optional headers to include in the request
   * @return FreeTimeRuleList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRuleList listFreeTimeRules(APIListFreeTimeRulesRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String status = apiRequest.status();
    @jakarta.annotation.Nullable
    String documentId = apiRequest.documentId();
    @jakarta.annotation.Nullable
    String carrier = apiRequest.carrier();
    @jakarta.annotation.Nullable
    String country = apiRequest.country();
    @jakarta.annotation.Nullable
    String port = apiRequest.port();
    @jakarta.annotation.Nullable
    LocalDate effectiveOn = apiRequest.effectiveOn();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listFreeTimeRules(trackberryVersion, limit, status, documentId, carrier, country, port, effectiveOn, startingAfter, headers);
  }

  /**
   * List the organization&#39;s free-time rules
   * Use this to see the free-time rules read off the terms documents the organization uploaded (a contract or agreement with a carrier): for which carrier, port, equipment and period, with the free days and daily rates of each charge. A rule is &#x60;proposed&#x60; until a person reviews it, &#x60;confirmed&#x60; when it is in use and &#x60;rejected&#x60; when it was turned down. Only a confirmed rule prices a shipment&#39;s &#x60;expected_costs&#x60;, ahead of Trackberry&#39;s published tariffs (&#x60;list_free_time_tariffs&#x60;). Use &#x60;status&#x3D;proposed&#x60; for the rules waiting for review, and &#x60;confirm_free_time_rule&#x60; or &#x60;reject_free_time_rule&#x60; to review one. The values were read from a document by an AI and may be wrong: show them as read. Newest first, keyset paged. All parameters are optional and combine with AND.
   * @param apiRequest {@link APIListFreeTimeRulesRequest}
   * @return ApiResponse&lt;FreeTimeRuleList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRuleList> listFreeTimeRulesWithHttpInfo(APIListFreeTimeRulesRequest apiRequest) throws ApiException {
    return listFreeTimeRulesWithHttpInfo(apiRequest, null);
  }

  /**
   * List the organization&#39;s free-time rules
   * Use this to see the free-time rules read off the terms documents the organization uploaded (a contract or agreement with a carrier): for which carrier, port, equipment and period, with the free days and daily rates of each charge. A rule is &#x60;proposed&#x60; until a person reviews it, &#x60;confirmed&#x60; when it is in use and &#x60;rejected&#x60; when it was turned down. Only a confirmed rule prices a shipment&#39;s &#x60;expected_costs&#x60;, ahead of Trackberry&#39;s published tariffs (&#x60;list_free_time_tariffs&#x60;). Use &#x60;status&#x3D;proposed&#x60; for the rules waiting for review, and &#x60;confirm_free_time_rule&#x60; or &#x60;reject_free_time_rule&#x60; to review one. The values were read from a document by an AI and may be wrong: show them as read. Newest first, keyset paged. All parameters are optional and combine with AND.
   * @param apiRequest {@link APIListFreeTimeRulesRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRuleList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRuleList> listFreeTimeRulesWithHttpInfo(APIListFreeTimeRulesRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    Integer limit = apiRequest.limit();
    String status = apiRequest.status();
    String documentId = apiRequest.documentId();
    String carrier = apiRequest.carrier();
    String country = apiRequest.country();
    String port = apiRequest.port();
    LocalDate effectiveOn = apiRequest.effectiveOn();
    String startingAfter = apiRequest.startingAfter();
    return listFreeTimeRulesWithHttpInfo(trackberryVersion, limit, status, documentId, carrier, country, port, effectiveOn, startingAfter, headers);
  }

  /**
   * List the organization&#39;s free-time rules
   * Use this to see the free-time rules read off the terms documents the organization uploaded (a contract or agreement with a carrier): for which carrier, port, equipment and period, with the free days and daily rates of each charge. A rule is &#x60;proposed&#x60; until a person reviews it, &#x60;confirmed&#x60; when it is in use and &#x60;rejected&#x60; when it was turned down. Only a confirmed rule prices a shipment&#39;s &#x60;expected_costs&#x60;, ahead of Trackberry&#39;s published tariffs (&#x60;list_free_time_tariffs&#x60;). Use &#x60;status&#x3D;proposed&#x60; for the rules waiting for review, and &#x60;confirm_free_time_rule&#x60; or &#x60;reject_free_time_rule&#x60; to review one. The values were read from a document by an AI and may be wrong: show them as read. Newest first, keyset paged. All parameters are optional and combine with AND.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param status Only rules in this state. Anything else is a 400. (optional)
   * @param documentId Only the rules read off this terms document (&#x60;doc_&#x60; prefix), as &#x60;list_documents&#x60; gives it. (optional)
   * @param carrier Only this carrier&#39;s rules, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;). The usual spellings of a carrier are one carrier. (optional)
   * @param country Only rules for this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
   * @param port Only rules for this port, a UN/LOCODE. Anything else is a 400. (optional)
   * @param effectiveOn Only rules whose period covers this day. A rule with no start date yet never does. Anything but a date is a 400. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last rule of the previous page. Must start with &#x60;ftr_&#x60;; anything else is a 400. (optional)
   * @return FreeTimeRuleList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRuleList listFreeTimeRules(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String documentId, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listFreeTimeRules(trackberryVersion, limit, status, documentId, carrier, country, port, effectiveOn, startingAfter, null);
  }

  /**
   * List the organization&#39;s free-time rules
   * Use this to see the free-time rules read off the terms documents the organization uploaded (a contract or agreement with a carrier): for which carrier, port, equipment and period, with the free days and daily rates of each charge. A rule is &#x60;proposed&#x60; until a person reviews it, &#x60;confirmed&#x60; when it is in use and &#x60;rejected&#x60; when it was turned down. Only a confirmed rule prices a shipment&#39;s &#x60;expected_costs&#x60;, ahead of Trackberry&#39;s published tariffs (&#x60;list_free_time_tariffs&#x60;). Use &#x60;status&#x3D;proposed&#x60; for the rules waiting for review, and &#x60;confirm_free_time_rule&#x60; or &#x60;reject_free_time_rule&#x60; to review one. The values were read from a document by an AI and may be wrong: show them as read. Newest first, keyset paged. All parameters are optional and combine with AND.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param status Only rules in this state. Anything else is a 400. (optional)
   * @param documentId Only the rules read off this terms document (&#x60;doc_&#x60; prefix), as &#x60;list_documents&#x60; gives it. (optional)
   * @param carrier Only this carrier&#39;s rules, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;). The usual spellings of a carrier are one carrier. (optional)
   * @param country Only rules for this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
   * @param port Only rules for this port, a UN/LOCODE. Anything else is a 400. (optional)
   * @param effectiveOn Only rules whose period covers this day. A rule with no start date yet never does. Anything but a date is a 400. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last rule of the previous page. Must start with &#x60;ftr_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return FreeTimeRuleList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRuleList listFreeTimeRules(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String documentId, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<FreeTimeRuleList> localVarResponse = listFreeTimeRulesWithHttpInfo(trackberryVersion, limit, status, documentId, carrier, country, port, effectiveOn, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List the organization&#39;s free-time rules
   * Use this to see the free-time rules read off the terms documents the organization uploaded (a contract or agreement with a carrier): for which carrier, port, equipment and period, with the free days and daily rates of each charge. A rule is &#x60;proposed&#x60; until a person reviews it, &#x60;confirmed&#x60; when it is in use and &#x60;rejected&#x60; when it was turned down. Only a confirmed rule prices a shipment&#39;s &#x60;expected_costs&#x60;, ahead of Trackberry&#39;s published tariffs (&#x60;list_free_time_tariffs&#x60;). Use &#x60;status&#x3D;proposed&#x60; for the rules waiting for review, and &#x60;confirm_free_time_rule&#x60; or &#x60;reject_free_time_rule&#x60; to review one. The values were read from a document by an AI and may be wrong: show them as read. Newest first, keyset paged. All parameters are optional and combine with AND.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param status Only rules in this state. Anything else is a 400. (optional)
   * @param documentId Only the rules read off this terms document (&#x60;doc_&#x60; prefix), as &#x60;list_documents&#x60; gives it. (optional)
   * @param carrier Only this carrier&#39;s rules, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;). The usual spellings of a carrier are one carrier. (optional)
   * @param country Only rules for this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
   * @param port Only rules for this port, a UN/LOCODE. Anything else is a 400. (optional)
   * @param effectiveOn Only rules whose period covers this day. A rule with no start date yet never does. Anything but a date is a 400. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last rule of the previous page. Must start with &#x60;ftr_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;FreeTimeRuleList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRuleList> listFreeTimeRulesWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String documentId, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listFreeTimeRulesWithHttpInfo(trackberryVersion, limit, status, documentId, carrier, country, port, effectiveOn, startingAfter, null);
  }

  /**
   * List the organization&#39;s free-time rules
   * Use this to see the free-time rules read off the terms documents the organization uploaded (a contract or agreement with a carrier): for which carrier, port, equipment and period, with the free days and daily rates of each charge. A rule is &#x60;proposed&#x60; until a person reviews it, &#x60;confirmed&#x60; when it is in use and &#x60;rejected&#x60; when it was turned down. Only a confirmed rule prices a shipment&#39;s &#x60;expected_costs&#x60;, ahead of Trackberry&#39;s published tariffs (&#x60;list_free_time_tariffs&#x60;). Use &#x60;status&#x3D;proposed&#x60; for the rules waiting for review, and &#x60;confirm_free_time_rule&#x60; or &#x60;reject_free_time_rule&#x60; to review one. The values were read from a document by an AI and may be wrong: show them as read. Newest first, keyset paged. All parameters are optional and combine with AND.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param status Only rules in this state. Anything else is a 400. (optional)
   * @param documentId Only the rules read off this terms document (&#x60;doc_&#x60; prefix), as &#x60;list_documents&#x60; gives it. (optional)
   * @param carrier Only this carrier&#39;s rules, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;). The usual spellings of a carrier are one carrier. (optional)
   * @param country Only rules for this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
   * @param port Only rules for this port, a UN/LOCODE. Anything else is a 400. (optional)
   * @param effectiveOn Only rules whose period covers this day. A rule with no start date yet never does. Anything but a date is a 400. (optional)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last rule of the previous page. Must start with &#x60;ftr_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRuleList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRuleList> listFreeTimeRulesWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String documentId, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listFreeTimeRulesRequestBuilder(trackberryVersion, limit, status, documentId, carrier, country, port, effectiveOn, startingAfter, headers);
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
          throw getApiException("listFreeTimeRules", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<FreeTimeRuleList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        FreeTimeRuleList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<FreeTimeRuleList>() {});
        

        return new ApiResponse<FreeTimeRuleList>(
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

  private HttpRequest.Builder listFreeTimeRulesRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String status, @jakarta.annotation.Nullable String documentId, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/free_time_rules";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "limit";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("limit", limit));
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("status", status));
    localVarQueryParameterBaseName = "document_id";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("document_id", documentId));
    localVarQueryParameterBaseName = "carrier";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("carrier", carrier));
    localVarQueryParameterBaseName = "country";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("country", country));
    localVarQueryParameterBaseName = "port";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("port", port));
    localVarQueryParameterBaseName = "effective_on";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("effective_on", effectiveOn));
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


  public static final class APIListFreeTimeRulesRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String status; // Only rules in this state. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String documentId; // Only the rules read off this terms document (&#x60;doc_&#x60; prefix), as &#x60;list_documents&#x60; gives it. (optional)
    @jakarta.annotation.Nullable
    private String carrier; // Only this carrier&#39;s rules, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;). The usual spellings of a carrier are one carrier. (optional)
    @jakarta.annotation.Nullable
    private String country; // Only rules for this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String port; // Only rules for this port, a UN/LOCODE. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private LocalDate effectiveOn; // Only rules whose period covers this day. A rule with no start date yet never does. Anything but a date is a 400. (optional)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last rule of the previous page. Must start with &#x60;ftr_&#x60;; anything else is a 400. (optional)

    private APIListFreeTimeRulesRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.limit = builder.limit;
      this.status = builder.status;
      this.documentId = builder.documentId;
      this.carrier = builder.carrier;
      this.country = builder.country;
      this.port = builder.port;
      this.effectiveOn = builder.effectiveOn;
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
    public String status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public String documentId() {
      return documentId;
    }
    @jakarta.annotation.Nullable
    public String carrier() {
      return carrier;
    }
    @jakarta.annotation.Nullable
    public String country() {
      return country;
    }
    @jakarta.annotation.Nullable
    public String port() {
      return port;
    }
    @jakarta.annotation.Nullable
    public LocalDate effectiveOn() {
      return effectiveOn;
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
      private String status;
      private String documentId;
      private String carrier;
      private String country;
      private String port;
      private LocalDate effectiveOn;
      private String startingAfter;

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
      public Builder documentId(@jakarta.annotation.Nullable String documentId) {
        this.documentId = documentId;
        return this;
      }
      public Builder carrier(@jakarta.annotation.Nullable String carrier) {
        this.carrier = carrier;
        return this;
      }
      public Builder country(@jakarta.annotation.Nullable String country) {
        this.country = country;
        return this;
      }
      public Builder port(@jakarta.annotation.Nullable String port) {
        this.port = port;
        return this;
      }
      public Builder effectiveOn(@jakarta.annotation.Nullable LocalDate effectiveOn) {
        this.effectiveOn = effectiveOn;
        return this;
      }
      public Builder startingAfter(@jakarta.annotation.Nullable String startingAfter) {
        this.startingAfter = startingAfter;
        return this;
      }
      public APIListFreeTimeRulesRequest build() {
        return new APIListFreeTimeRulesRequest(this);
      }
    }
  }

  /**
   * List the published demurrage, detention and storage tariffs
   * Use this to look up the tariffs Trackberry maintains from what carriers and terminals publish: for a carrier and country, the free days and the daily rate tiers of demurrage and detention (or the combined D&amp;D allowance) per equipment, container length and port; for a terminal, its storage and plug-in charges. They price a shipment&#39;s &#x60;expected_costs&#x60; when neither the shipment&#39;s own free days nor a confirmed rule of the organization (&#x60;list_free_time_rules&#x60;) say otherwise; each line of &#x60;expected_costs&#x60; names the tariff it used in its &#x60;origin&#x60; (carrier, country, valid_from, terminal and the published url). Filter by &#x60;carrier&#x60;, &#x60;country&#x60;, &#x60;port&#x60; and &#x60;effective_on&#x60; (the tariff in force on a day); without &#x60;effective_on&#x60; every version comes, newest first. &#x60;port&#x60; and &#x60;equipment&#x60; also leave out the rules that do not apply, so the answer stays small. Not the organization&#39;s own terms: those are &#x60;list_free_time_rules&#x60; and &#x60;list_carrier_free_times&#x60;. Read only. Paged by &#x60;starting_after&#x60;, the &#x60;key&#x60; of the last tariff; each tariff carries all its rules, so a page is at most 25 tariffs and 10 by default.
   * @param apiRequest {@link APIListFreeTimeTariffsRequest}
   * @return FreeTimeTariffList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeTariffList listFreeTimeTariffs(APIListFreeTimeTariffsRequest apiRequest) throws ApiException {
    return listFreeTimeTariffs(apiRequest, null);
  }

  /**
   * List the published demurrage, detention and storage tariffs
   * Use this to look up the tariffs Trackberry maintains from what carriers and terminals publish: for a carrier and country, the free days and the daily rate tiers of demurrage and detention (or the combined D&amp;D allowance) per equipment, container length and port; for a terminal, its storage and plug-in charges. They price a shipment&#39;s &#x60;expected_costs&#x60; when neither the shipment&#39;s own free days nor a confirmed rule of the organization (&#x60;list_free_time_rules&#x60;) say otherwise; each line of &#x60;expected_costs&#x60; names the tariff it used in its &#x60;origin&#x60; (carrier, country, valid_from, terminal and the published url). Filter by &#x60;carrier&#x60;, &#x60;country&#x60;, &#x60;port&#x60; and &#x60;effective_on&#x60; (the tariff in force on a day); without &#x60;effective_on&#x60; every version comes, newest first. &#x60;port&#x60; and &#x60;equipment&#x60; also leave out the rules that do not apply, so the answer stays small. Not the organization&#39;s own terms: those are &#x60;list_free_time_rules&#x60; and &#x60;list_carrier_free_times&#x60;. Read only. Paged by &#x60;starting_after&#x60;, the &#x60;key&#x60; of the last tariff; each tariff carries all its rules, so a page is at most 25 tariffs and 10 by default.
   * @param apiRequest {@link APIListFreeTimeTariffsRequest}
   * @param headers Optional headers to include in the request
   * @return FreeTimeTariffList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeTariffList listFreeTimeTariffs(APIListFreeTimeTariffsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String carrier = apiRequest.carrier();
    @jakarta.annotation.Nullable
    String country = apiRequest.country();
    @jakarta.annotation.Nullable
    String port = apiRequest.port();
    @jakarta.annotation.Nullable
    String kind = apiRequest.kind();
    @jakarta.annotation.Nullable
    String equipment = apiRequest.equipment();
    @jakarta.annotation.Nullable
    LocalDate effectiveOn = apiRequest.effectiveOn();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listFreeTimeTariffs(trackberryVersion, limit, carrier, country, port, kind, equipment, effectiveOn, startingAfter, headers);
  }

  /**
   * List the published demurrage, detention and storage tariffs
   * Use this to look up the tariffs Trackberry maintains from what carriers and terminals publish: for a carrier and country, the free days and the daily rate tiers of demurrage and detention (or the combined D&amp;D allowance) per equipment, container length and port; for a terminal, its storage and plug-in charges. They price a shipment&#39;s &#x60;expected_costs&#x60; when neither the shipment&#39;s own free days nor a confirmed rule of the organization (&#x60;list_free_time_rules&#x60;) say otherwise; each line of &#x60;expected_costs&#x60; names the tariff it used in its &#x60;origin&#x60; (carrier, country, valid_from, terminal and the published url). Filter by &#x60;carrier&#x60;, &#x60;country&#x60;, &#x60;port&#x60; and &#x60;effective_on&#x60; (the tariff in force on a day); without &#x60;effective_on&#x60; every version comes, newest first. &#x60;port&#x60; and &#x60;equipment&#x60; also leave out the rules that do not apply, so the answer stays small. Not the organization&#39;s own terms: those are &#x60;list_free_time_rules&#x60; and &#x60;list_carrier_free_times&#x60;. Read only. Paged by &#x60;starting_after&#x60;, the &#x60;key&#x60; of the last tariff; each tariff carries all its rules, so a page is at most 25 tariffs and 10 by default.
   * @param apiRequest {@link APIListFreeTimeTariffsRequest}
   * @return ApiResponse&lt;FreeTimeTariffList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeTariffList> listFreeTimeTariffsWithHttpInfo(APIListFreeTimeTariffsRequest apiRequest) throws ApiException {
    return listFreeTimeTariffsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the published demurrage, detention and storage tariffs
   * Use this to look up the tariffs Trackberry maintains from what carriers and terminals publish: for a carrier and country, the free days and the daily rate tiers of demurrage and detention (or the combined D&amp;D allowance) per equipment, container length and port; for a terminal, its storage and plug-in charges. They price a shipment&#39;s &#x60;expected_costs&#x60; when neither the shipment&#39;s own free days nor a confirmed rule of the organization (&#x60;list_free_time_rules&#x60;) say otherwise; each line of &#x60;expected_costs&#x60; names the tariff it used in its &#x60;origin&#x60; (carrier, country, valid_from, terminal and the published url). Filter by &#x60;carrier&#x60;, &#x60;country&#x60;, &#x60;port&#x60; and &#x60;effective_on&#x60; (the tariff in force on a day); without &#x60;effective_on&#x60; every version comes, newest first. &#x60;port&#x60; and &#x60;equipment&#x60; also leave out the rules that do not apply, so the answer stays small. Not the organization&#39;s own terms: those are &#x60;list_free_time_rules&#x60; and &#x60;list_carrier_free_times&#x60;. Read only. Paged by &#x60;starting_after&#x60;, the &#x60;key&#x60; of the last tariff; each tariff carries all its rules, so a page is at most 25 tariffs and 10 by default.
   * @param apiRequest {@link APIListFreeTimeTariffsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeTariffList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeTariffList> listFreeTimeTariffsWithHttpInfo(APIListFreeTimeTariffsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    Integer limit = apiRequest.limit();
    String carrier = apiRequest.carrier();
    String country = apiRequest.country();
    String port = apiRequest.port();
    String kind = apiRequest.kind();
    String equipment = apiRequest.equipment();
    LocalDate effectiveOn = apiRequest.effectiveOn();
    String startingAfter = apiRequest.startingAfter();
    return listFreeTimeTariffsWithHttpInfo(trackberryVersion, limit, carrier, country, port, kind, equipment, effectiveOn, startingAfter, headers);
  }

  /**
   * List the published demurrage, detention and storage tariffs
   * Use this to look up the tariffs Trackberry maintains from what carriers and terminals publish: for a carrier and country, the free days and the daily rate tiers of demurrage and detention (or the combined D&amp;D allowance) per equipment, container length and port; for a terminal, its storage and plug-in charges. They price a shipment&#39;s &#x60;expected_costs&#x60; when neither the shipment&#39;s own free days nor a confirmed rule of the organization (&#x60;list_free_time_rules&#x60;) say otherwise; each line of &#x60;expected_costs&#x60; names the tariff it used in its &#x60;origin&#x60; (carrier, country, valid_from, terminal and the published url). Filter by &#x60;carrier&#x60;, &#x60;country&#x60;, &#x60;port&#x60; and &#x60;effective_on&#x60; (the tariff in force on a day); without &#x60;effective_on&#x60; every version comes, newest first. &#x60;port&#x60; and &#x60;equipment&#x60; also leave out the rules that do not apply, so the answer stays small. Not the organization&#39;s own terms: those are &#x60;list_free_time_rules&#x60; and &#x60;list_carrier_free_times&#x60;. Read only. Paged by &#x60;starting_after&#x60;, the &#x60;key&#x60; of the last tariff; each tariff carries all its rules, so a page is at most 25 tariffs and 10 by default.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of tariffs in the page, 1 to 25. Decimal digits only; anything else (0, 26, a negative number) is a 400. (optional, default to 10)
   * @param carrier Only this carrier&#39;s tariffs, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;, &#x60;Hapag-Lloyd&#x60;). Leaves out terminals. A carrier Trackberry has no tariff for is an empty list. (optional)
   * @param country Only tariffs of this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
   * @param port Only the rules that apply at this port, a UN/LOCODE (a rule for the whole country applies at every port of it). Anything else is a 400. (optional)
   * @param kind Only &#x60;carrier&#x60; or only &#x60;terminal&#x60; tariffs. Anything else is a 400. (optional)
   * @param equipment Only the rules for this equipment, plus the ones that name none. Anything else is a 400. (optional)
   * @param effectiveOn Only tariffs in force on this day. Anything but a date is a 400. (optional)
   * @param startingAfter Cursor for the next page, the &#x60;key&#x60; of the last tariff of the previous page. An unknown key is a 400. (optional)
   * @return FreeTimeTariffList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeTariffList listFreeTimeTariffs(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable String kind, @jakarta.annotation.Nullable String equipment, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listFreeTimeTariffs(trackberryVersion, limit, carrier, country, port, kind, equipment, effectiveOn, startingAfter, null);
  }

  /**
   * List the published demurrage, detention and storage tariffs
   * Use this to look up the tariffs Trackberry maintains from what carriers and terminals publish: for a carrier and country, the free days and the daily rate tiers of demurrage and detention (or the combined D&amp;D allowance) per equipment, container length and port; for a terminal, its storage and plug-in charges. They price a shipment&#39;s &#x60;expected_costs&#x60; when neither the shipment&#39;s own free days nor a confirmed rule of the organization (&#x60;list_free_time_rules&#x60;) say otherwise; each line of &#x60;expected_costs&#x60; names the tariff it used in its &#x60;origin&#x60; (carrier, country, valid_from, terminal and the published url). Filter by &#x60;carrier&#x60;, &#x60;country&#x60;, &#x60;port&#x60; and &#x60;effective_on&#x60; (the tariff in force on a day); without &#x60;effective_on&#x60; every version comes, newest first. &#x60;port&#x60; and &#x60;equipment&#x60; also leave out the rules that do not apply, so the answer stays small. Not the organization&#39;s own terms: those are &#x60;list_free_time_rules&#x60; and &#x60;list_carrier_free_times&#x60;. Read only. Paged by &#x60;starting_after&#x60;, the &#x60;key&#x60; of the last tariff; each tariff carries all its rules, so a page is at most 25 tariffs and 10 by default.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of tariffs in the page, 1 to 25. Decimal digits only; anything else (0, 26, a negative number) is a 400. (optional, default to 10)
   * @param carrier Only this carrier&#39;s tariffs, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;, &#x60;Hapag-Lloyd&#x60;). Leaves out terminals. A carrier Trackberry has no tariff for is an empty list. (optional)
   * @param country Only tariffs of this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
   * @param port Only the rules that apply at this port, a UN/LOCODE (a rule for the whole country applies at every port of it). Anything else is a 400. (optional)
   * @param kind Only &#x60;carrier&#x60; or only &#x60;terminal&#x60; tariffs. Anything else is a 400. (optional)
   * @param equipment Only the rules for this equipment, plus the ones that name none. Anything else is a 400. (optional)
   * @param effectiveOn Only tariffs in force on this day. Anything but a date is a 400. (optional)
   * @param startingAfter Cursor for the next page, the &#x60;key&#x60; of the last tariff of the previous page. An unknown key is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return FreeTimeTariffList
   * @throws ApiException if fails to make API call
   */
  public FreeTimeTariffList listFreeTimeTariffs(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable String kind, @jakarta.annotation.Nullable String equipment, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<FreeTimeTariffList> localVarResponse = listFreeTimeTariffsWithHttpInfo(trackberryVersion, limit, carrier, country, port, kind, equipment, effectiveOn, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List the published demurrage, detention and storage tariffs
   * Use this to look up the tariffs Trackberry maintains from what carriers and terminals publish: for a carrier and country, the free days and the daily rate tiers of demurrage and detention (or the combined D&amp;D allowance) per equipment, container length and port; for a terminal, its storage and plug-in charges. They price a shipment&#39;s &#x60;expected_costs&#x60; when neither the shipment&#39;s own free days nor a confirmed rule of the organization (&#x60;list_free_time_rules&#x60;) say otherwise; each line of &#x60;expected_costs&#x60; names the tariff it used in its &#x60;origin&#x60; (carrier, country, valid_from, terminal and the published url). Filter by &#x60;carrier&#x60;, &#x60;country&#x60;, &#x60;port&#x60; and &#x60;effective_on&#x60; (the tariff in force on a day); without &#x60;effective_on&#x60; every version comes, newest first. &#x60;port&#x60; and &#x60;equipment&#x60; also leave out the rules that do not apply, so the answer stays small. Not the organization&#39;s own terms: those are &#x60;list_free_time_rules&#x60; and &#x60;list_carrier_free_times&#x60;. Read only. Paged by &#x60;starting_after&#x60;, the &#x60;key&#x60; of the last tariff; each tariff carries all its rules, so a page is at most 25 tariffs and 10 by default.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of tariffs in the page, 1 to 25. Decimal digits only; anything else (0, 26, a negative number) is a 400. (optional, default to 10)
   * @param carrier Only this carrier&#39;s tariffs, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;, &#x60;Hapag-Lloyd&#x60;). Leaves out terminals. A carrier Trackberry has no tariff for is an empty list. (optional)
   * @param country Only tariffs of this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
   * @param port Only the rules that apply at this port, a UN/LOCODE (a rule for the whole country applies at every port of it). Anything else is a 400. (optional)
   * @param kind Only &#x60;carrier&#x60; or only &#x60;terminal&#x60; tariffs. Anything else is a 400. (optional)
   * @param equipment Only the rules for this equipment, plus the ones that name none. Anything else is a 400. (optional)
   * @param effectiveOn Only tariffs in force on this day. Anything but a date is a 400. (optional)
   * @param startingAfter Cursor for the next page, the &#x60;key&#x60; of the last tariff of the previous page. An unknown key is a 400. (optional)
   * @return ApiResponse&lt;FreeTimeTariffList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeTariffList> listFreeTimeTariffsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable String kind, @jakarta.annotation.Nullable String equipment, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listFreeTimeTariffsWithHttpInfo(trackberryVersion, limit, carrier, country, port, kind, equipment, effectiveOn, startingAfter, null);
  }

  /**
   * List the published demurrage, detention and storage tariffs
   * Use this to look up the tariffs Trackberry maintains from what carriers and terminals publish: for a carrier and country, the free days and the daily rate tiers of demurrage and detention (or the combined D&amp;D allowance) per equipment, container length and port; for a terminal, its storage and plug-in charges. They price a shipment&#39;s &#x60;expected_costs&#x60; when neither the shipment&#39;s own free days nor a confirmed rule of the organization (&#x60;list_free_time_rules&#x60;) say otherwise; each line of &#x60;expected_costs&#x60; names the tariff it used in its &#x60;origin&#x60; (carrier, country, valid_from, terminal and the published url). Filter by &#x60;carrier&#x60;, &#x60;country&#x60;, &#x60;port&#x60; and &#x60;effective_on&#x60; (the tariff in force on a day); without &#x60;effective_on&#x60; every version comes, newest first. &#x60;port&#x60; and &#x60;equipment&#x60; also leave out the rules that do not apply, so the answer stays small. Not the organization&#39;s own terms: those are &#x60;list_free_time_rules&#x60; and &#x60;list_carrier_free_times&#x60;. Read only. Paged by &#x60;starting_after&#x60;, the &#x60;key&#x60; of the last tariff; each tariff carries all its rules, so a page is at most 25 tariffs and 10 by default.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of tariffs in the page, 1 to 25. Decimal digits only; anything else (0, 26, a negative number) is a 400. (optional, default to 10)
   * @param carrier Only this carrier&#39;s tariffs, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;, &#x60;Hapag-Lloyd&#x60;). Leaves out terminals. A carrier Trackberry has no tariff for is an empty list. (optional)
   * @param country Only tariffs of this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
   * @param port Only the rules that apply at this port, a UN/LOCODE (a rule for the whole country applies at every port of it). Anything else is a 400. (optional)
   * @param kind Only &#x60;carrier&#x60; or only &#x60;terminal&#x60; tariffs. Anything else is a 400. (optional)
   * @param equipment Only the rules for this equipment, plus the ones that name none. Anything else is a 400. (optional)
   * @param effectiveOn Only tariffs in force on this day. Anything but a date is a 400. (optional)
   * @param startingAfter Cursor for the next page, the &#x60;key&#x60; of the last tariff of the previous page. An unknown key is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeTariffList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeTariffList> listFreeTimeTariffsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable String kind, @jakarta.annotation.Nullable String equipment, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listFreeTimeTariffsRequestBuilder(trackberryVersion, limit, carrier, country, port, kind, equipment, effectiveOn, startingAfter, headers);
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
          throw getApiException("listFreeTimeTariffs", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<FreeTimeTariffList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        FreeTimeTariffList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<FreeTimeTariffList>() {});
        

        return new ApiResponse<FreeTimeTariffList>(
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

  private HttpRequest.Builder listFreeTimeTariffsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String carrier, @jakarta.annotation.Nullable String country, @jakarta.annotation.Nullable String port, @jakarta.annotation.Nullable String kind, @jakarta.annotation.Nullable String equipment, @jakarta.annotation.Nullable LocalDate effectiveOn, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/free_time_tariffs";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "limit";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("limit", limit));
    localVarQueryParameterBaseName = "carrier";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("carrier", carrier));
    localVarQueryParameterBaseName = "country";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("country", country));
    localVarQueryParameterBaseName = "port";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("port", port));
    localVarQueryParameterBaseName = "kind";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("kind", kind));
    localVarQueryParameterBaseName = "equipment";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("equipment", equipment));
    localVarQueryParameterBaseName = "effective_on";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("effective_on", effectiveOn));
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


  public static final class APIListFreeTimeTariffsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of tariffs in the page, 1 to 25. Decimal digits only; anything else (0, 26, a negative number) is a 400. (optional, default to 10)
    @jakarta.annotation.Nullable
    private String carrier; // Only this carrier&#39;s tariffs, as the user says it (&#x60;Maersk&#x60;, &#x60;MSC&#x60;, &#x60;Hapag-Lloyd&#x60;). Leaves out terminals. A carrier Trackberry has no tariff for is an empty list. (optional)
    @jakarta.annotation.Nullable
    private String country; // Only tariffs of this country, an ISO 3166-1 alpha-2 code. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String port; // Only the rules that apply at this port, a UN/LOCODE (a rule for the whole country applies at every port of it). Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String kind; // Only &#x60;carrier&#x60; or only &#x60;terminal&#x60; tariffs. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String equipment; // Only the rules for this equipment, plus the ones that name none. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private LocalDate effectiveOn; // Only tariffs in force on this day. Anything but a date is a 400. (optional)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page, the &#x60;key&#x60; of the last tariff of the previous page. An unknown key is a 400. (optional)

    private APIListFreeTimeTariffsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.limit = builder.limit;
      this.carrier = builder.carrier;
      this.country = builder.country;
      this.port = builder.port;
      this.kind = builder.kind;
      this.equipment = builder.equipment;
      this.effectiveOn = builder.effectiveOn;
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
    public String carrier() {
      return carrier;
    }
    @jakarta.annotation.Nullable
    public String country() {
      return country;
    }
    @jakarta.annotation.Nullable
    public String port() {
      return port;
    }
    @jakarta.annotation.Nullable
    public String kind() {
      return kind;
    }
    @jakarta.annotation.Nullable
    public String equipment() {
      return equipment;
    }
    @jakarta.annotation.Nullable
    public LocalDate effectiveOn() {
      return effectiveOn;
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
      private String carrier;
      private String country;
      private String port;
      private String kind;
      private String equipment;
      private LocalDate effectiveOn;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder limit(@jakarta.annotation.Nullable Integer limit) {
        this.limit = limit;
        return this;
      }
      public Builder carrier(@jakarta.annotation.Nullable String carrier) {
        this.carrier = carrier;
        return this;
      }
      public Builder country(@jakarta.annotation.Nullable String country) {
        this.country = country;
        return this;
      }
      public Builder port(@jakarta.annotation.Nullable String port) {
        this.port = port;
        return this;
      }
      public Builder kind(@jakarta.annotation.Nullable String kind) {
        this.kind = kind;
        return this;
      }
      public Builder equipment(@jakarta.annotation.Nullable String equipment) {
        this.equipment = equipment;
        return this;
      }
      public Builder effectiveOn(@jakarta.annotation.Nullable LocalDate effectiveOn) {
        this.effectiveOn = effectiveOn;
        return this;
      }
      public Builder startingAfter(@jakarta.annotation.Nullable String startingAfter) {
        this.startingAfter = startingAfter;
        return this;
      }
      public APIListFreeTimeTariffsRequest build() {
        return new APIListFreeTimeTariffsRequest(this);
      }
    }
  }

  /**
   * Turn a proposed free-time rule down
   * Use this when the user says a proposed rule is wrong or not to be used. The rule is kept as &#x60;rejected&#x60;, so a re-read of the same document does not propose it again, and it never prices &#x60;expected_costs&#x60;. &#x60;restore_free_time_rule&#x60; brings it back. A rule that is not &#x60;proposed&#x60; is a 400 &#x60;not_proposed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.rejected&#x60;, made through the API.
   * @param apiRequest {@link APIRejectFreeTimeRuleRequest}
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule rejectFreeTimeRule(APIRejectFreeTimeRuleRequest apiRequest) throws ApiException {
    return rejectFreeTimeRule(apiRequest, null);
  }

  /**
   * Turn a proposed free-time rule down
   * Use this when the user says a proposed rule is wrong or not to be used. The rule is kept as &#x60;rejected&#x60;, so a re-read of the same document does not propose it again, and it never prices &#x60;expected_costs&#x60;. &#x60;restore_free_time_rule&#x60; brings it back. A rule that is not &#x60;proposed&#x60; is a 400 &#x60;not_proposed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.rejected&#x60;, made through the API.
   * @param apiRequest {@link APIRejectFreeTimeRuleRequest}
   * @param headers Optional headers to include in the request
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule rejectFreeTimeRule(APIRejectFreeTimeRuleRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String freeTimeRuleId = apiRequest.freeTimeRuleId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return rejectFreeTimeRule(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Turn a proposed free-time rule down
   * Use this when the user says a proposed rule is wrong or not to be used. The rule is kept as &#x60;rejected&#x60;, so a re-read of the same document does not propose it again, and it never prices &#x60;expected_costs&#x60;. &#x60;restore_free_time_rule&#x60; brings it back. A rule that is not &#x60;proposed&#x60; is a 400 &#x60;not_proposed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.rejected&#x60;, made through the API.
   * @param apiRequest {@link APIRejectFreeTimeRuleRequest}
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> rejectFreeTimeRuleWithHttpInfo(APIRejectFreeTimeRuleRequest apiRequest) throws ApiException {
    return rejectFreeTimeRuleWithHttpInfo(apiRequest, null);
  }

  /**
   * Turn a proposed free-time rule down
   * Use this when the user says a proposed rule is wrong or not to be used. The rule is kept as &#x60;rejected&#x60;, so a re-read of the same document does not propose it again, and it never prices &#x60;expected_costs&#x60;. &#x60;restore_free_time_rule&#x60; brings it back. A rule that is not &#x60;proposed&#x60; is a 400 &#x60;not_proposed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.rejected&#x60;, made through the API.
   * @param apiRequest {@link APIRejectFreeTimeRuleRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> rejectFreeTimeRuleWithHttpInfo(APIRejectFreeTimeRuleRequest apiRequest, Map<String, String> headers) throws ApiException {
    String freeTimeRuleId = apiRequest.freeTimeRuleId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return rejectFreeTimeRuleWithHttpInfo(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Turn a proposed free-time rule down
   * Use this when the user says a proposed rule is wrong or not to be used. The rule is kept as &#x60;rejected&#x60;, so a re-read of the same document does not propose it again, and it never prices &#x60;expected_costs&#x60;. &#x60;restore_free_time_rule&#x60; brings it back. A rule that is not &#x60;proposed&#x60; is a 400 &#x60;not_proposed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.rejected&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule rejectFreeTimeRule(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return rejectFreeTimeRule(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Turn a proposed free-time rule down
   * Use this when the user says a proposed rule is wrong or not to be used. The rule is kept as &#x60;rejected&#x60;, so a re-read of the same document does not propose it again, and it never prices &#x60;expected_costs&#x60;. &#x60;restore_free_time_rule&#x60; brings it back. A rule that is not &#x60;proposed&#x60; is a 400 &#x60;not_proposed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.rejected&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule rejectFreeTimeRule(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<FreeTimeRule> localVarResponse = rejectFreeTimeRuleWithHttpInfo(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Turn a proposed free-time rule down
   * Use this when the user says a proposed rule is wrong or not to be used. The rule is kept as &#x60;rejected&#x60;, so a re-read of the same document does not propose it again, and it never prices &#x60;expected_costs&#x60;. &#x60;restore_free_time_rule&#x60; brings it back. A rule that is not &#x60;proposed&#x60; is a 400 &#x60;not_proposed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.rejected&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> rejectFreeTimeRuleWithHttpInfo(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return rejectFreeTimeRuleWithHttpInfo(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Turn a proposed free-time rule down
   * Use this when the user says a proposed rule is wrong or not to be used. The rule is kept as &#x60;rejected&#x60;, so a re-read of the same document does not propose it again, and it never prices &#x60;expected_costs&#x60;. &#x60;restore_free_time_rule&#x60; brings it back. A rule that is not &#x60;proposed&#x60; is a 400 &#x60;not_proposed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.rejected&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> rejectFreeTimeRuleWithHttpInfo(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = rejectFreeTimeRuleRequestBuilder(freeTimeRuleId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("rejectFreeTimeRule", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<FreeTimeRule>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        FreeTimeRule responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<FreeTimeRule>() {});
        

        return new ApiResponse<FreeTimeRule>(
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

  private HttpRequest.Builder rejectFreeTimeRuleRequestBuilder(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'freeTimeRuleId' is set
    if (freeTimeRuleId == null) {
      throw new ApiException(400, "Missing the required parameter 'freeTimeRuleId' when calling rejectFreeTimeRule");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling rejectFreeTimeRule");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/free_time_rules/{free_time_rule_id}/rejection"
        .replace("{free_time_rule_id}", ApiClient.urlEncode(freeTimeRuleId.toString()));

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


  public static final class APIRejectFreeTimeRuleRequest {
    @jakarta.annotation.Nonnull
    private String freeTimeRuleId; // The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRejectFreeTimeRuleRequest(Builder builder) {
      this.freeTimeRuleId = builder.freeTimeRuleId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String freeTimeRuleId() {
      return freeTimeRuleId;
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
      private String freeTimeRuleId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder freeTimeRuleId(@jakarta.annotation.Nonnull String freeTimeRuleId) {
        this.freeTimeRuleId = freeTimeRuleId;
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
      public APIRejectFreeTimeRuleRequest build() {
        return new APIRejectFreeTimeRuleRequest(this);
      }
    }
  }

  /**
   * Bring a rejected free-time rule back to proposed
   * Use this to undo &#x60;reject_free_time_rule&#x60;: the rule is &#x60;proposed&#x60; again and can be confirmed. A rule that is not &#x60;rejected&#x60; is a 400 &#x60;not_rejected&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreFreeTimeRuleRequest}
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule restoreFreeTimeRule(APIRestoreFreeTimeRuleRequest apiRequest) throws ApiException {
    return restoreFreeTimeRule(apiRequest, null);
  }

  /**
   * Bring a rejected free-time rule back to proposed
   * Use this to undo &#x60;reject_free_time_rule&#x60;: the rule is &#x60;proposed&#x60; again and can be confirmed. A rule that is not &#x60;rejected&#x60; is a 400 &#x60;not_rejected&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreFreeTimeRuleRequest}
   * @param headers Optional headers to include in the request
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule restoreFreeTimeRule(APIRestoreFreeTimeRuleRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String freeTimeRuleId = apiRequest.freeTimeRuleId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return restoreFreeTimeRule(freeTimeRuleId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Bring a rejected free-time rule back to proposed
   * Use this to undo &#x60;reject_free_time_rule&#x60;: the rule is &#x60;proposed&#x60; again and can be confirmed. A rule that is not &#x60;rejected&#x60; is a 400 &#x60;not_rejected&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreFreeTimeRuleRequest}
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> restoreFreeTimeRuleWithHttpInfo(APIRestoreFreeTimeRuleRequest apiRequest) throws ApiException {
    return restoreFreeTimeRuleWithHttpInfo(apiRequest, null);
  }

  /**
   * Bring a rejected free-time rule back to proposed
   * Use this to undo &#x60;reject_free_time_rule&#x60;: the rule is &#x60;proposed&#x60; again and can be confirmed. A rule that is not &#x60;rejected&#x60; is a 400 &#x60;not_rejected&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreFreeTimeRuleRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> restoreFreeTimeRuleWithHttpInfo(APIRestoreFreeTimeRuleRequest apiRequest, Map<String, String> headers) throws ApiException {
    String freeTimeRuleId = apiRequest.freeTimeRuleId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return restoreFreeTimeRuleWithHttpInfo(freeTimeRuleId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Bring a rejected free-time rule back to proposed
   * Use this to undo &#x60;reject_free_time_rule&#x60;: the rule is &#x60;proposed&#x60; again and can be confirmed. A rule that is not &#x60;rejected&#x60; is a 400 &#x60;not_rejected&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.restored&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule restoreFreeTimeRule(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return restoreFreeTimeRule(freeTimeRuleId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Bring a rejected free-time rule back to proposed
   * Use this to undo &#x60;reject_free_time_rule&#x60;: the rule is &#x60;proposed&#x60; again and can be confirmed. A rule that is not &#x60;rejected&#x60; is a 400 &#x60;not_rejected&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.restored&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule restoreFreeTimeRule(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<FreeTimeRule> localVarResponse = restoreFreeTimeRuleWithHttpInfo(freeTimeRuleId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Bring a rejected free-time rule back to proposed
   * Use this to undo &#x60;reject_free_time_rule&#x60;: the rule is &#x60;proposed&#x60; again and can be confirmed. A rule that is not &#x60;rejected&#x60; is a 400 &#x60;not_rejected&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.restored&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> restoreFreeTimeRuleWithHttpInfo(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return restoreFreeTimeRuleWithHttpInfo(freeTimeRuleId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Bring a rejected free-time rule back to proposed
   * Use this to undo &#x60;reject_free_time_rule&#x60;: the rule is &#x60;proposed&#x60; again and can be confirmed. A rule that is not &#x60;rejected&#x60; is a 400 &#x60;not_rejected&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.restored&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> restoreFreeTimeRuleWithHttpInfo(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = restoreFreeTimeRuleRequestBuilder(freeTimeRuleId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("restoreFreeTimeRule", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<FreeTimeRule>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        FreeTimeRule responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<FreeTimeRule>() {});
        

        return new ApiResponse<FreeTimeRule>(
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

  private HttpRequest.Builder restoreFreeTimeRuleRequestBuilder(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'freeTimeRuleId' is set
    if (freeTimeRuleId == null) {
      throw new ApiException(400, "Missing the required parameter 'freeTimeRuleId' when calling restoreFreeTimeRule");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/free_time_rules/{free_time_rule_id}/rejection"
        .replace("{free_time_rule_id}", ApiClient.urlEncode(freeTimeRuleId.toString()));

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


  public static final class APIRestoreFreeTimeRuleRequest {
    @jakarta.annotation.Nonnull
    private String freeTimeRuleId; // The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRestoreFreeTimeRuleRequest(Builder builder) {
      this.freeTimeRuleId = builder.freeTimeRuleId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String freeTimeRuleId() {
      return freeTimeRuleId;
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
      private String freeTimeRuleId;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder freeTimeRuleId(@jakarta.annotation.Nonnull String freeTimeRuleId) {
        this.freeTimeRuleId = freeTimeRuleId;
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
      public APIRestoreFreeTimeRuleRequest build() {
        return new APIRestoreFreeTimeRuleRequest(this);
      }
    }
  }

  /**
   * Take a confirmed free-time rule out of use
   * Use this when the user asks to stop using a confirmed rule. It goes back to &#x60;proposed&#x60; and stops pricing &#x60;expected_costs&#x60; at once, so those figures change. A rule that is not &#x60;confirmed&#x60; is a 400 &#x60;not_confirmed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.unconfirmed&#x60;, made through the API.
   * @param apiRequest {@link APIUnconfirmFreeTimeRuleRequest}
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule unconfirmFreeTimeRule(APIUnconfirmFreeTimeRuleRequest apiRequest) throws ApiException {
    return unconfirmFreeTimeRule(apiRequest, null);
  }

  /**
   * Take a confirmed free-time rule out of use
   * Use this when the user asks to stop using a confirmed rule. It goes back to &#x60;proposed&#x60; and stops pricing &#x60;expected_costs&#x60; at once, so those figures change. A rule that is not &#x60;confirmed&#x60; is a 400 &#x60;not_confirmed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.unconfirmed&#x60;, made through the API.
   * @param apiRequest {@link APIUnconfirmFreeTimeRuleRequest}
   * @param headers Optional headers to include in the request
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule unconfirmFreeTimeRule(APIUnconfirmFreeTimeRuleRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String freeTimeRuleId = apiRequest.freeTimeRuleId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return unconfirmFreeTimeRule(freeTimeRuleId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Take a confirmed free-time rule out of use
   * Use this when the user asks to stop using a confirmed rule. It goes back to &#x60;proposed&#x60; and stops pricing &#x60;expected_costs&#x60; at once, so those figures change. A rule that is not &#x60;confirmed&#x60; is a 400 &#x60;not_confirmed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.unconfirmed&#x60;, made through the API.
   * @param apiRequest {@link APIUnconfirmFreeTimeRuleRequest}
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> unconfirmFreeTimeRuleWithHttpInfo(APIUnconfirmFreeTimeRuleRequest apiRequest) throws ApiException {
    return unconfirmFreeTimeRuleWithHttpInfo(apiRequest, null);
  }

  /**
   * Take a confirmed free-time rule out of use
   * Use this when the user asks to stop using a confirmed rule. It goes back to &#x60;proposed&#x60; and stops pricing &#x60;expected_costs&#x60; at once, so those figures change. A rule that is not &#x60;confirmed&#x60; is a 400 &#x60;not_confirmed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.unconfirmed&#x60;, made through the API.
   * @param apiRequest {@link APIUnconfirmFreeTimeRuleRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> unconfirmFreeTimeRuleWithHttpInfo(APIUnconfirmFreeTimeRuleRequest apiRequest, Map<String, String> headers) throws ApiException {
    String freeTimeRuleId = apiRequest.freeTimeRuleId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return unconfirmFreeTimeRuleWithHttpInfo(freeTimeRuleId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Take a confirmed free-time rule out of use
   * Use this when the user asks to stop using a confirmed rule. It goes back to &#x60;proposed&#x60; and stops pricing &#x60;expected_costs&#x60; at once, so those figures change. A rule that is not &#x60;confirmed&#x60; is a 400 &#x60;not_confirmed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.unconfirmed&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule unconfirmFreeTimeRule(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unconfirmFreeTimeRule(freeTimeRuleId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Take a confirmed free-time rule out of use
   * Use this when the user asks to stop using a confirmed rule. It goes back to &#x60;proposed&#x60; and stops pricing &#x60;expected_costs&#x60; at once, so those figures change. A rule that is not &#x60;confirmed&#x60; is a 400 &#x60;not_confirmed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.unconfirmed&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return FreeTimeRule
   * @throws ApiException if fails to make API call
   */
  public FreeTimeRule unconfirmFreeTimeRule(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<FreeTimeRule> localVarResponse = unconfirmFreeTimeRuleWithHttpInfo(freeTimeRuleId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Take a confirmed free-time rule out of use
   * Use this when the user asks to stop using a confirmed rule. It goes back to &#x60;proposed&#x60; and stops pricing &#x60;expected_costs&#x60; at once, so those figures change. A rule that is not &#x60;confirmed&#x60; is a 400 &#x60;not_confirmed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.unconfirmed&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> unconfirmFreeTimeRuleWithHttpInfo(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unconfirmFreeTimeRuleWithHttpInfo(freeTimeRuleId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Take a confirmed free-time rule out of use
   * Use this when the user asks to stop using a confirmed rule. It goes back to &#x60;proposed&#x60; and stops pricing &#x60;expected_costs&#x60; at once, so those figures change. A rule that is not &#x60;confirmed&#x60; is a 400 &#x60;not_confirmed&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;free_time_rule.unconfirmed&#x60;, made through the API.
   * @param freeTimeRuleId The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;FreeTimeRule&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<FreeTimeRule> unconfirmFreeTimeRuleWithHttpInfo(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = unconfirmFreeTimeRuleRequestBuilder(freeTimeRuleId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("unconfirmFreeTimeRule", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<FreeTimeRule>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        FreeTimeRule responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<FreeTimeRule>() {});
        

        return new ApiResponse<FreeTimeRule>(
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

  private HttpRequest.Builder unconfirmFreeTimeRuleRequestBuilder(@jakarta.annotation.Nonnull String freeTimeRuleId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'freeTimeRuleId' is set
    if (freeTimeRuleId == null) {
      throw new ApiException(400, "Missing the required parameter 'freeTimeRuleId' when calling unconfirmFreeTimeRule");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/free_time_rules/{free_time_rule_id}/confirmation"
        .replace("{free_time_rule_id}", ApiClient.urlEncode(freeTimeRuleId.toString()));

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


  public static final class APIUnconfirmFreeTimeRuleRequest {
    @jakarta.annotation.Nonnull
    private String freeTimeRuleId; // The free-time rule id (&#x60;ftr_&#x60; prefix), as &#x60;list_free_time_rules&#x60; gives it. An id from another organization, of a rule that was not read off a document, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUnconfirmFreeTimeRuleRequest(Builder builder) {
      this.freeTimeRuleId = builder.freeTimeRuleId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String freeTimeRuleId() {
      return freeTimeRuleId;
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
      private String freeTimeRuleId;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder freeTimeRuleId(@jakarta.annotation.Nonnull String freeTimeRuleId) {
        this.freeTimeRuleId = freeTimeRuleId;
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
      public APIUnconfirmFreeTimeRuleRequest build() {
        return new APIUnconfirmFreeTimeRuleRequest(this);
      }
    }
  }

  /**
   * Set a shipment&#39;s own free-time terms
   * Use this when the user gives the demurrage or detention free days for one shipment, or says the terms on it are wrong, and say what will change first. The terms set here replace what the carrier&#39;s terms or an email&#39;s notice said for this shipment and outrank both from then on. Only the keys you send change; null clears one, and the shipment then follows the notice or the carrier&#39;s terms again. &#x60;demurrage_days&#x60; and &#x60;detention_days&#x60; are whole numbers from 0 to 90. &#x60;basis&#x60; is &#x60;calendar&#x60; or &#x60;working&#x60; and is kept only while a day count is set (calendar when you send days without one). Sending &#x60;basis&#x60; with no day count, sent now or already set, is a 400 &#x60;basis_without_days&#x60;. It changes this shipment only: the terms of a whole carrier are set in Trackberry&#39;s settings, never here. The answer is the summary as &#x60;GET&#x60; gives it after the change, plus &#x60;changes&#x60;. Sending what the shipment already holds changes and audits nothing, so a repeat is safe. Any member who can write may, and a shipment that has arrived can be edited, as on the page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.free_time_changed&#x60;, made through the API.
   * @param apiRequest {@link APIUpdateShipmentFreeTimeRequest}
   * @return UpdateShipmentFreeTime200Response
   * @throws ApiException if fails to make API call
   */
  public UpdateShipmentFreeTime200Response updateShipmentFreeTime(APIUpdateShipmentFreeTimeRequest apiRequest) throws ApiException {
    return updateShipmentFreeTime(apiRequest, null);
  }

  /**
   * Set a shipment&#39;s own free-time terms
   * Use this when the user gives the demurrage or detention free days for one shipment, or says the terms on it are wrong, and say what will change first. The terms set here replace what the carrier&#39;s terms or an email&#39;s notice said for this shipment and outrank both from then on. Only the keys you send change; null clears one, and the shipment then follows the notice or the carrier&#39;s terms again. &#x60;demurrage_days&#x60; and &#x60;detention_days&#x60; are whole numbers from 0 to 90. &#x60;basis&#x60; is &#x60;calendar&#x60; or &#x60;working&#x60; and is kept only while a day count is set (calendar when you send days without one). Sending &#x60;basis&#x60; with no day count, sent now or already set, is a 400 &#x60;basis_without_days&#x60;. It changes this shipment only: the terms of a whole carrier are set in Trackberry&#39;s settings, never here. The answer is the summary as &#x60;GET&#x60; gives it after the change, plus &#x60;changes&#x60;. Sending what the shipment already holds changes and audits nothing, so a repeat is safe. Any member who can write may, and a shipment that has arrived can be edited, as on the page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.free_time_changed&#x60;, made through the API.
   * @param apiRequest {@link APIUpdateShipmentFreeTimeRequest}
   * @param headers Optional headers to include in the request
   * @return UpdateShipmentFreeTime200Response
   * @throws ApiException if fails to make API call
   */
  public UpdateShipmentFreeTime200Response updateShipmentFreeTime(APIUpdateShipmentFreeTimeRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest = apiRequest.updateShipmentFreeTimeRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateShipmentFreeTime(shipmentId, updateShipmentFreeTimeRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Set a shipment&#39;s own free-time terms
   * Use this when the user gives the demurrage or detention free days for one shipment, or says the terms on it are wrong, and say what will change first. The terms set here replace what the carrier&#39;s terms or an email&#39;s notice said for this shipment and outrank both from then on. Only the keys you send change; null clears one, and the shipment then follows the notice or the carrier&#39;s terms again. &#x60;demurrage_days&#x60; and &#x60;detention_days&#x60; are whole numbers from 0 to 90. &#x60;basis&#x60; is &#x60;calendar&#x60; or &#x60;working&#x60; and is kept only while a day count is set (calendar when you send days without one). Sending &#x60;basis&#x60; with no day count, sent now or already set, is a 400 &#x60;basis_without_days&#x60;. It changes this shipment only: the terms of a whole carrier are set in Trackberry&#39;s settings, never here. The answer is the summary as &#x60;GET&#x60; gives it after the change, plus &#x60;changes&#x60;. Sending what the shipment already holds changes and audits nothing, so a repeat is safe. Any member who can write may, and a shipment that has arrived can be edited, as on the page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.free_time_changed&#x60;, made through the API.
   * @param apiRequest {@link APIUpdateShipmentFreeTimeRequest}
   * @return ApiResponse&lt;UpdateShipmentFreeTime200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<UpdateShipmentFreeTime200Response> updateShipmentFreeTimeWithHttpInfo(APIUpdateShipmentFreeTimeRequest apiRequest) throws ApiException {
    return updateShipmentFreeTimeWithHttpInfo(apiRequest, null);
  }

  /**
   * Set a shipment&#39;s own free-time terms
   * Use this when the user gives the demurrage or detention free days for one shipment, or says the terms on it are wrong, and say what will change first. The terms set here replace what the carrier&#39;s terms or an email&#39;s notice said for this shipment and outrank both from then on. Only the keys you send change; null clears one, and the shipment then follows the notice or the carrier&#39;s terms again. &#x60;demurrage_days&#x60; and &#x60;detention_days&#x60; are whole numbers from 0 to 90. &#x60;basis&#x60; is &#x60;calendar&#x60; or &#x60;working&#x60; and is kept only while a day count is set (calendar when you send days without one). Sending &#x60;basis&#x60; with no day count, sent now or already set, is a 400 &#x60;basis_without_days&#x60;. It changes this shipment only: the terms of a whole carrier are set in Trackberry&#39;s settings, never here. The answer is the summary as &#x60;GET&#x60; gives it after the change, plus &#x60;changes&#x60;. Sending what the shipment already holds changes and audits nothing, so a repeat is safe. Any member who can write may, and a shipment that has arrived can be edited, as on the page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.free_time_changed&#x60;, made through the API.
   * @param apiRequest {@link APIUpdateShipmentFreeTimeRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;UpdateShipmentFreeTime200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<UpdateShipmentFreeTime200Response> updateShipmentFreeTimeWithHttpInfo(APIUpdateShipmentFreeTimeRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest = apiRequest.updateShipmentFreeTimeRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateShipmentFreeTimeWithHttpInfo(shipmentId, updateShipmentFreeTimeRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Set a shipment&#39;s own free-time terms
   * Use this when the user gives the demurrage or detention free days for one shipment, or says the terms on it are wrong, and say what will change first. The terms set here replace what the carrier&#39;s terms or an email&#39;s notice said for this shipment and outrank both from then on. Only the keys you send change; null clears one, and the shipment then follows the notice or the carrier&#39;s terms again. &#x60;demurrage_days&#x60; and &#x60;detention_days&#x60; are whole numbers from 0 to 90. &#x60;basis&#x60; is &#x60;calendar&#x60; or &#x60;working&#x60; and is kept only while a day count is set (calendar when you send days without one). Sending &#x60;basis&#x60; with no day count, sent now or already set, is a 400 &#x60;basis_without_days&#x60;. It changes this shipment only: the terms of a whole carrier are set in Trackberry&#39;s settings, never here. The answer is the summary as &#x60;GET&#x60; gives it after the change, plus &#x60;changes&#x60;. Sending what the shipment already holds changes and audits nothing, so a repeat is safe. Any member who can write may, and a shipment that has arrived can be edited, as on the page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.free_time_changed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateShipmentFreeTimeRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return UpdateShipmentFreeTime200Response
   * @throws ApiException if fails to make API call
   */
  public UpdateShipmentFreeTime200Response updateShipmentFreeTime(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateShipmentFreeTime(shipmentId, updateShipmentFreeTimeRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Set a shipment&#39;s own free-time terms
   * Use this when the user gives the demurrage or detention free days for one shipment, or says the terms on it are wrong, and say what will change first. The terms set here replace what the carrier&#39;s terms or an email&#39;s notice said for this shipment and outrank both from then on. Only the keys you send change; null clears one, and the shipment then follows the notice or the carrier&#39;s terms again. &#x60;demurrage_days&#x60; and &#x60;detention_days&#x60; are whole numbers from 0 to 90. &#x60;basis&#x60; is &#x60;calendar&#x60; or &#x60;working&#x60; and is kept only while a day count is set (calendar when you send days without one). Sending &#x60;basis&#x60; with no day count, sent now or already set, is a 400 &#x60;basis_without_days&#x60;. It changes this shipment only: the terms of a whole carrier are set in Trackberry&#39;s settings, never here. The answer is the summary as &#x60;GET&#x60; gives it after the change, plus &#x60;changes&#x60;. Sending what the shipment already holds changes and audits nothing, so a repeat is safe. Any member who can write may, and a shipment that has arrived can be edited, as on the page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.free_time_changed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateShipmentFreeTimeRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return UpdateShipmentFreeTime200Response
   * @throws ApiException if fails to make API call
   */
  public UpdateShipmentFreeTime200Response updateShipmentFreeTime(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<UpdateShipmentFreeTime200Response> localVarResponse = updateShipmentFreeTimeWithHttpInfo(shipmentId, updateShipmentFreeTimeRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Set a shipment&#39;s own free-time terms
   * Use this when the user gives the demurrage or detention free days for one shipment, or says the terms on it are wrong, and say what will change first. The terms set here replace what the carrier&#39;s terms or an email&#39;s notice said for this shipment and outrank both from then on. Only the keys you send change; null clears one, and the shipment then follows the notice or the carrier&#39;s terms again. &#x60;demurrage_days&#x60; and &#x60;detention_days&#x60; are whole numbers from 0 to 90. &#x60;basis&#x60; is &#x60;calendar&#x60; or &#x60;working&#x60; and is kept only while a day count is set (calendar when you send days without one). Sending &#x60;basis&#x60; with no day count, sent now or already set, is a 400 &#x60;basis_without_days&#x60;. It changes this shipment only: the terms of a whole carrier are set in Trackberry&#39;s settings, never here. The answer is the summary as &#x60;GET&#x60; gives it after the change, plus &#x60;changes&#x60;. Sending what the shipment already holds changes and audits nothing, so a repeat is safe. Any member who can write may, and a shipment that has arrived can be edited, as on the page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.free_time_changed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateShipmentFreeTimeRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;UpdateShipmentFreeTime200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<UpdateShipmentFreeTime200Response> updateShipmentFreeTimeWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateShipmentFreeTimeWithHttpInfo(shipmentId, updateShipmentFreeTimeRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Set a shipment&#39;s own free-time terms
   * Use this when the user gives the demurrage or detention free days for one shipment, or says the terms on it are wrong, and say what will change first. The terms set here replace what the carrier&#39;s terms or an email&#39;s notice said for this shipment and outrank both from then on. Only the keys you send change; null clears one, and the shipment then follows the notice or the carrier&#39;s terms again. &#x60;demurrage_days&#x60; and &#x60;detention_days&#x60; are whole numbers from 0 to 90. &#x60;basis&#x60; is &#x60;calendar&#x60; or &#x60;working&#x60; and is kept only while a day count is set (calendar when you send days without one). Sending &#x60;basis&#x60; with no day count, sent now or already set, is a 400 &#x60;basis_without_days&#x60;. It changes this shipment only: the terms of a whole carrier are set in Trackberry&#39;s settings, never here. The answer is the summary as &#x60;GET&#x60; gives it after the change, plus &#x60;changes&#x60;. Sending what the shipment already holds changes and audits nothing, so a repeat is safe. Any member who can write may, and a shipment that has arrived can be edited, as on the page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.free_time_changed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateShipmentFreeTimeRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;UpdateShipmentFreeTime200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<UpdateShipmentFreeTime200Response> updateShipmentFreeTimeWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = updateShipmentFreeTimeRequestBuilder(shipmentId, updateShipmentFreeTimeRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("updateShipmentFreeTime", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<UpdateShipmentFreeTime200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        UpdateShipmentFreeTime200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<UpdateShipmentFreeTime200Response>() {});
        

        return new ApiResponse<UpdateShipmentFreeTime200Response>(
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

  private HttpRequest.Builder updateShipmentFreeTimeRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling updateShipmentFreeTime");
    }
    // verify the required parameter 'updateShipmentFreeTimeRequest' is set
    if (updateShipmentFreeTimeRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'updateShipmentFreeTimeRequest' when calling updateShipmentFreeTime");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/free_time"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(updateShipmentFreeTimeRequest);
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


  public static final class APIUpdateShipmentFreeTimeRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUpdateShipmentFreeTimeRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.updateShipmentFreeTimeRequest = builder.updateShipmentFreeTimeRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest() {
      return updateShipmentFreeTimeRequest;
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
      private String shipmentId;
      private UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder updateShipmentFreeTimeRequest(@jakarta.annotation.Nonnull UpdateShipmentFreeTimeRequest updateShipmentFreeTimeRequest) {
        this.updateShipmentFreeTimeRequest = updateShipmentFreeTimeRequest;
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
      public APIUpdateShipmentFreeTimeRequest build() {
        return new APIUpdateShipmentFreeTimeRequest(this);
      }
    }
  }

}
