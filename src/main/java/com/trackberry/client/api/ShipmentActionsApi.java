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

import com.trackberry.client.model.AddShipmentLabelRequest;
import com.trackberry.client.model.CfsRelease;
import com.trackberry.client.model.ChangeShipmentTransportReference200Response;
import com.trackberry.client.model.ChangeShipmentTransportReferenceRequest;
import com.trackberry.client.model.CheckRun;
import com.trackberry.client.model.ErpConfirmation;
import com.trackberry.client.model.ErpExport;
import com.trackberry.client.model.ErpImportReport;
import com.trackberry.client.model.ErpImportRetry;
import com.trackberry.client.model.ErpReservation;
import com.trackberry.client.model.Error;
import com.trackberry.client.model.FollowShipmentVesselRequest;
import com.trackberry.client.model.MarkShipmentArrivedRequest;
import com.trackberry.client.model.RecordCfsReleaseRequest;
import com.trackberry.client.model.RecordErpExportRequest;
import com.trackberry.client.model.ReportErpImportFailedRequest;
import com.trackberry.client.model.ReserveShipmentForErpRequest;
import com.trackberry.client.model.Shipment;
import com.trackberry.client.model.ShipmentLabels;
import com.trackberry.client.model.StartShipmentTracking200Response;
import com.trackberry.client.model.TrackingRefresh;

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
public class ShipmentActionsApi {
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

  public ShipmentActionsApi() {
    this(Configuration.getDefaultApiClient());
  }

  public ShipmentActionsApi(ApiClient apiClient) {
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
   * Put a label on a shipment
   * Use this to tag a shipment with one of the organization&#39;s labels, for example \&quot;Urgent\&quot;. Pass the label as &#x60;label&#x60;: its &#x60;id&#x60; (&#x60;lbl_&#x60; prefix) or the words a person would use. The id wins; then the exact name (case and spaces ignored); then the name with emoji, punctuation and case set aside, so \&quot;urgent\&quot; finds \&quot;🔥 Urgent\&quot;; then a name that holds every word given. The first step that finds exactly one label is used. Several at the same step is a 400 &#x60;ambiguous_label&#x60; naming them with their ids: pick one by id. Nothing found is a 404 whose message lists the organization&#39;s label names. Labels are never created here. &#x60;list_labels&#x60; (with &#x60;q&#x60;) is only needed to show what exists. Idempotent: a shipment that already has the label answers the same and is not audited a second time. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_added&#x60;, made through the API.
   * @param apiRequest {@link APIAddShipmentLabelRequest}
   * @return ShipmentLabels
   * @throws ApiException if fails to make API call
   */
  public ShipmentLabels addShipmentLabel(APIAddShipmentLabelRequest apiRequest) throws ApiException {
    return addShipmentLabel(apiRequest, null);
  }

  /**
   * Put a label on a shipment
   * Use this to tag a shipment with one of the organization&#39;s labels, for example \&quot;Urgent\&quot;. Pass the label as &#x60;label&#x60;: its &#x60;id&#x60; (&#x60;lbl_&#x60; prefix) or the words a person would use. The id wins; then the exact name (case and spaces ignored); then the name with emoji, punctuation and case set aside, so \&quot;urgent\&quot; finds \&quot;🔥 Urgent\&quot;; then a name that holds every word given. The first step that finds exactly one label is used. Several at the same step is a 400 &#x60;ambiguous_label&#x60; naming them with their ids: pick one by id. Nothing found is a 404 whose message lists the organization&#39;s label names. Labels are never created here. &#x60;list_labels&#x60; (with &#x60;q&#x60;) is only needed to show what exists. Idempotent: a shipment that already has the label answers the same and is not audited a second time. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_added&#x60;, made through the API.
   * @param apiRequest {@link APIAddShipmentLabelRequest}
   * @param headers Optional headers to include in the request
   * @return ShipmentLabels
   * @throws ApiException if fails to make API call
   */
  public ShipmentLabels addShipmentLabel(APIAddShipmentLabelRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    AddShipmentLabelRequest addShipmentLabelRequest = apiRequest.addShipmentLabelRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return addShipmentLabel(shipmentId, addShipmentLabelRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Put a label on a shipment
   * Use this to tag a shipment with one of the organization&#39;s labels, for example \&quot;Urgent\&quot;. Pass the label as &#x60;label&#x60;: its &#x60;id&#x60; (&#x60;lbl_&#x60; prefix) or the words a person would use. The id wins; then the exact name (case and spaces ignored); then the name with emoji, punctuation and case set aside, so \&quot;urgent\&quot; finds \&quot;🔥 Urgent\&quot;; then a name that holds every word given. The first step that finds exactly one label is used. Several at the same step is a 400 &#x60;ambiguous_label&#x60; naming them with their ids: pick one by id. Nothing found is a 404 whose message lists the organization&#39;s label names. Labels are never created here. &#x60;list_labels&#x60; (with &#x60;q&#x60;) is only needed to show what exists. Idempotent: a shipment that already has the label answers the same and is not audited a second time. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_added&#x60;, made through the API.
   * @param apiRequest {@link APIAddShipmentLabelRequest}
   * @return ApiResponse&lt;ShipmentLabels&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentLabels> addShipmentLabelWithHttpInfo(APIAddShipmentLabelRequest apiRequest) throws ApiException {
    return addShipmentLabelWithHttpInfo(apiRequest, null);
  }

  /**
   * Put a label on a shipment
   * Use this to tag a shipment with one of the organization&#39;s labels, for example \&quot;Urgent\&quot;. Pass the label as &#x60;label&#x60;: its &#x60;id&#x60; (&#x60;lbl_&#x60; prefix) or the words a person would use. The id wins; then the exact name (case and spaces ignored); then the name with emoji, punctuation and case set aside, so \&quot;urgent\&quot; finds \&quot;🔥 Urgent\&quot;; then a name that holds every word given. The first step that finds exactly one label is used. Several at the same step is a 400 &#x60;ambiguous_label&#x60; naming them with their ids: pick one by id. Nothing found is a 404 whose message lists the organization&#39;s label names. Labels are never created here. &#x60;list_labels&#x60; (with &#x60;q&#x60;) is only needed to show what exists. Idempotent: a shipment that already has the label answers the same and is not audited a second time. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_added&#x60;, made through the API.
   * @param apiRequest {@link APIAddShipmentLabelRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentLabels&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentLabels> addShipmentLabelWithHttpInfo(APIAddShipmentLabelRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    AddShipmentLabelRequest addShipmentLabelRequest = apiRequest.addShipmentLabelRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return addShipmentLabelWithHttpInfo(shipmentId, addShipmentLabelRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Put a label on a shipment
   * Use this to tag a shipment with one of the organization&#39;s labels, for example \&quot;Urgent\&quot;. Pass the label as &#x60;label&#x60;: its &#x60;id&#x60; (&#x60;lbl_&#x60; prefix) or the words a person would use. The id wins; then the exact name (case and spaces ignored); then the name with emoji, punctuation and case set aside, so \&quot;urgent\&quot; finds \&quot;🔥 Urgent\&quot;; then a name that holds every word given. The first step that finds exactly one label is used. Several at the same step is a 400 &#x60;ambiguous_label&#x60; naming them with their ids: pick one by id. Nothing found is a 404 whose message lists the organization&#39;s label names. Labels are never created here. &#x60;list_labels&#x60; (with &#x60;q&#x60;) is only needed to show what exists. Idempotent: a shipment that already has the label answers the same and is not audited a second time. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_added&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param addShipmentLabelRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ShipmentLabels
   * @throws ApiException if fails to make API call
   */
  public ShipmentLabels addShipmentLabel(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull AddShipmentLabelRequest addShipmentLabelRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return addShipmentLabel(shipmentId, addShipmentLabelRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Put a label on a shipment
   * Use this to tag a shipment with one of the organization&#39;s labels, for example \&quot;Urgent\&quot;. Pass the label as &#x60;label&#x60;: its &#x60;id&#x60; (&#x60;lbl_&#x60; prefix) or the words a person would use. The id wins; then the exact name (case and spaces ignored); then the name with emoji, punctuation and case set aside, so \&quot;urgent\&quot; finds \&quot;🔥 Urgent\&quot;; then a name that holds every word given. The first step that finds exactly one label is used. Several at the same step is a 400 &#x60;ambiguous_label&#x60; naming them with their ids: pick one by id. Nothing found is a 404 whose message lists the organization&#39;s label names. Labels are never created here. &#x60;list_labels&#x60; (with &#x60;q&#x60;) is only needed to show what exists. Idempotent: a shipment that already has the label answers the same and is not audited a second time. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_added&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param addShipmentLabelRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ShipmentLabels
   * @throws ApiException if fails to make API call
   */
  public ShipmentLabels addShipmentLabel(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull AddShipmentLabelRequest addShipmentLabelRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ShipmentLabels> localVarResponse = addShipmentLabelWithHttpInfo(shipmentId, addShipmentLabelRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Put a label on a shipment
   * Use this to tag a shipment with one of the organization&#39;s labels, for example \&quot;Urgent\&quot;. Pass the label as &#x60;label&#x60;: its &#x60;id&#x60; (&#x60;lbl_&#x60; prefix) or the words a person would use. The id wins; then the exact name (case and spaces ignored); then the name with emoji, punctuation and case set aside, so \&quot;urgent\&quot; finds \&quot;🔥 Urgent\&quot;; then a name that holds every word given. The first step that finds exactly one label is used. Several at the same step is a 400 &#x60;ambiguous_label&#x60; naming them with their ids: pick one by id. Nothing found is a 404 whose message lists the organization&#39;s label names. Labels are never created here. &#x60;list_labels&#x60; (with &#x60;q&#x60;) is only needed to show what exists. Idempotent: a shipment that already has the label answers the same and is not audited a second time. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_added&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param addShipmentLabelRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ShipmentLabels&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentLabels> addShipmentLabelWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull AddShipmentLabelRequest addShipmentLabelRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return addShipmentLabelWithHttpInfo(shipmentId, addShipmentLabelRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Put a label on a shipment
   * Use this to tag a shipment with one of the organization&#39;s labels, for example \&quot;Urgent\&quot;. Pass the label as &#x60;label&#x60;: its &#x60;id&#x60; (&#x60;lbl_&#x60; prefix) or the words a person would use. The id wins; then the exact name (case and spaces ignored); then the name with emoji, punctuation and case set aside, so \&quot;urgent\&quot; finds \&quot;🔥 Urgent\&quot;; then a name that holds every word given. The first step that finds exactly one label is used. Several at the same step is a 400 &#x60;ambiguous_label&#x60; naming them with their ids: pick one by id. Nothing found is a 404 whose message lists the organization&#39;s label names. Labels are never created here. &#x60;list_labels&#x60; (with &#x60;q&#x60;) is only needed to show what exists. Idempotent: a shipment that already has the label answers the same and is not audited a second time. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_added&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param addShipmentLabelRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentLabels&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentLabels> addShipmentLabelWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull AddShipmentLabelRequest addShipmentLabelRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = addShipmentLabelRequestBuilder(shipmentId, addShipmentLabelRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("addShipmentLabel", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ShipmentLabels>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ShipmentLabels responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ShipmentLabels>() {});
        

        return new ApiResponse<ShipmentLabels>(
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

  private HttpRequest.Builder addShipmentLabelRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull AddShipmentLabelRequest addShipmentLabelRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling addShipmentLabel");
    }
    // verify the required parameter 'addShipmentLabelRequest' is set
    if (addShipmentLabelRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'addShipmentLabelRequest' when calling addShipmentLabel");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/labels"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(addShipmentLabelRequest);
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


  public static final class APIAddShipmentLabelRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private AddShipmentLabelRequest addShipmentLabelRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIAddShipmentLabelRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.addShipmentLabelRequest = builder.addShipmentLabelRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public AddShipmentLabelRequest addShipmentLabelRequest() {
      return addShipmentLabelRequest;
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
      private AddShipmentLabelRequest addShipmentLabelRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder addShipmentLabelRequest(@jakarta.annotation.Nonnull AddShipmentLabelRequest addShipmentLabelRequest) {
        this.addShipmentLabelRequest = addShipmentLabelRequest;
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
      public APIAddShipmentLabelRequest build() {
        return new APIAddShipmentLabelRequest(this);
      }
    }
  }

  /**
   * Approve a shipment that arrived by email
   * Use this only when the user has said to approve a shipment from &#x60;list_pending_shipments&#x60;, as the Approve button does. It has consequences: Trackberry reads every document on the shipment, starts tracking it with the carrier, notifies the organization&#39;s members and bills the organization for the shipment. It deletes nothing, but if the documents show the shipment duplicates one already tracked, it may later be folded into that one, so this id can then resolve to the shipment it copied. Idempotent: an approved shipment answers as it is and nothing is read or billed again. A shipment held because of billing is released the way paying releases it, once billing allows. An organization whose billing does not allow a new shipment gets a 403 &#x60;billing_blocked&#x60;; a shipment held for its parties is let through. A pending shipment that was archived, or another organization&#39;s, is a 404. \&quot;Always approve this sender\&quot; and Reject stay in the web app. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.approved&#x60;, made through the API.
   * @param apiRequest {@link APIApproveShipmentRequest}
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment approveShipment(APIApproveShipmentRequest apiRequest) throws ApiException {
    return approveShipment(apiRequest, null);
  }

  /**
   * Approve a shipment that arrived by email
   * Use this only when the user has said to approve a shipment from &#x60;list_pending_shipments&#x60;, as the Approve button does. It has consequences: Trackberry reads every document on the shipment, starts tracking it with the carrier, notifies the organization&#39;s members and bills the organization for the shipment. It deletes nothing, but if the documents show the shipment duplicates one already tracked, it may later be folded into that one, so this id can then resolve to the shipment it copied. Idempotent: an approved shipment answers as it is and nothing is read or billed again. A shipment held because of billing is released the way paying releases it, once billing allows. An organization whose billing does not allow a new shipment gets a 403 &#x60;billing_blocked&#x60;; a shipment held for its parties is let through. A pending shipment that was archived, or another organization&#39;s, is a 404. \&quot;Always approve this sender\&quot; and Reject stay in the web app. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.approved&#x60;, made through the API.
   * @param apiRequest {@link APIApproveShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment approveShipment(APIApproveShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return approveShipment(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Approve a shipment that arrived by email
   * Use this only when the user has said to approve a shipment from &#x60;list_pending_shipments&#x60;, as the Approve button does. It has consequences: Trackberry reads every document on the shipment, starts tracking it with the carrier, notifies the organization&#39;s members and bills the organization for the shipment. It deletes nothing, but if the documents show the shipment duplicates one already tracked, it may later be folded into that one, so this id can then resolve to the shipment it copied. Idempotent: an approved shipment answers as it is and nothing is read or billed again. A shipment held because of billing is released the way paying releases it, once billing allows. An organization whose billing does not allow a new shipment gets a 403 &#x60;billing_blocked&#x60;; a shipment held for its parties is let through. A pending shipment that was archived, or another organization&#39;s, is a 404. \&quot;Always approve this sender\&quot; and Reject stay in the web app. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.approved&#x60;, made through the API.
   * @param apiRequest {@link APIApproveShipmentRequest}
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> approveShipmentWithHttpInfo(APIApproveShipmentRequest apiRequest) throws ApiException {
    return approveShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Approve a shipment that arrived by email
   * Use this only when the user has said to approve a shipment from &#x60;list_pending_shipments&#x60;, as the Approve button does. It has consequences: Trackberry reads every document on the shipment, starts tracking it with the carrier, notifies the organization&#39;s members and bills the organization for the shipment. It deletes nothing, but if the documents show the shipment duplicates one already tracked, it may later be folded into that one, so this id can then resolve to the shipment it copied. Idempotent: an approved shipment answers as it is and nothing is read or billed again. A shipment held because of billing is released the way paying releases it, once billing allows. An organization whose billing does not allow a new shipment gets a 403 &#x60;billing_blocked&#x60;; a shipment held for its parties is let through. A pending shipment that was archived, or another organization&#39;s, is a 404. \&quot;Always approve this sender\&quot; and Reject stay in the web app. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.approved&#x60;, made through the API.
   * @param apiRequest {@link APIApproveShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> approveShipmentWithHttpInfo(APIApproveShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return approveShipmentWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Approve a shipment that arrived by email
   * Use this only when the user has said to approve a shipment from &#x60;list_pending_shipments&#x60;, as the Approve button does. It has consequences: Trackberry reads every document on the shipment, starts tracking it with the carrier, notifies the organization&#39;s members and bills the organization for the shipment. It deletes nothing, but if the documents show the shipment duplicates one already tracked, it may later be folded into that one, so this id can then resolve to the shipment it copied. Idempotent: an approved shipment answers as it is and nothing is read or billed again. A shipment held because of billing is released the way paying releases it, once billing allows. An organization whose billing does not allow a new shipment gets a 403 &#x60;billing_blocked&#x60;; a shipment held for its parties is let through. A pending shipment that was archived, or another organization&#39;s, is a 404. \&quot;Always approve this sender\&quot; and Reject stay in the web app. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.approved&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment approveShipment(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return approveShipment(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Approve a shipment that arrived by email
   * Use this only when the user has said to approve a shipment from &#x60;list_pending_shipments&#x60;, as the Approve button does. It has consequences: Trackberry reads every document on the shipment, starts tracking it with the carrier, notifies the organization&#39;s members and bills the organization for the shipment. It deletes nothing, but if the documents show the shipment duplicates one already tracked, it may later be folded into that one, so this id can then resolve to the shipment it copied. Idempotent: an approved shipment answers as it is and nothing is read or billed again. A shipment held because of billing is released the way paying releases it, once billing allows. An organization whose billing does not allow a new shipment gets a 403 &#x60;billing_blocked&#x60;; a shipment held for its parties is let through. A pending shipment that was archived, or another organization&#39;s, is a 404. \&quot;Always approve this sender\&quot; and Reject stay in the web app. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.approved&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment approveShipment(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Shipment> localVarResponse = approveShipmentWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Approve a shipment that arrived by email
   * Use this only when the user has said to approve a shipment from &#x60;list_pending_shipments&#x60;, as the Approve button does. It has consequences: Trackberry reads every document on the shipment, starts tracking it with the carrier, notifies the organization&#39;s members and bills the organization for the shipment. It deletes nothing, but if the documents show the shipment duplicates one already tracked, it may later be folded into that one, so this id can then resolve to the shipment it copied. Idempotent: an approved shipment answers as it is and nothing is read or billed again. A shipment held because of billing is released the way paying releases it, once billing allows. An organization whose billing does not allow a new shipment gets a 403 &#x60;billing_blocked&#x60;; a shipment held for its parties is let through. A pending shipment that was archived, or another organization&#39;s, is a 404. \&quot;Always approve this sender\&quot; and Reject stay in the web app. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.approved&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> approveShipmentWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return approveShipmentWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Approve a shipment that arrived by email
   * Use this only when the user has said to approve a shipment from &#x60;list_pending_shipments&#x60;, as the Approve button does. It has consequences: Trackberry reads every document on the shipment, starts tracking it with the carrier, notifies the organization&#39;s members and bills the organization for the shipment. It deletes nothing, but if the documents show the shipment duplicates one already tracked, it may later be folded into that one, so this id can then resolve to the shipment it copied. Idempotent: an approved shipment answers as it is and nothing is read or billed again. A shipment held because of billing is released the way paying releases it, once billing allows. An organization whose billing does not allow a new shipment gets a 403 &#x60;billing_blocked&#x60;; a shipment held for its parties is let through. A pending shipment that was archived, or another organization&#39;s, is a 404. \&quot;Always approve this sender\&quot; and Reject stay in the web app. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.approved&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> approveShipmentWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = approveShipmentRequestBuilder(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("approveShipment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Shipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Shipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Shipment>() {});
        

        return new ApiResponse<Shipment>(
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

  private HttpRequest.Builder approveShipmentRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling approveShipment");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling approveShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/approval"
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


  public static final class APIApproveShipmentRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIApproveShipmentRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String shipmentId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIApproveShipmentRequest build() {
        return new APIApproveShipmentRequest(this);
      }
    }
  }

  /**
   * Archive a shipment
   * Use this to take a finished shipment off the active lists. It stays readable (archived shipments are still found by id and listed with &#x60;archived&#x60;) and &#x60;unarchive_shipment&#x60; brings it back. Idempotent: an archived shipment answers the same and is not audited again. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.archived&#x60;, made through the API.
   * @param apiRequest {@link APIArchiveShipmentRequest}
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment archiveShipment(APIArchiveShipmentRequest apiRequest) throws ApiException {
    return archiveShipment(apiRequest, null);
  }

  /**
   * Archive a shipment
   * Use this to take a finished shipment off the active lists. It stays readable (archived shipments are still found by id and listed with &#x60;archived&#x60;) and &#x60;unarchive_shipment&#x60; brings it back. Idempotent: an archived shipment answers the same and is not audited again. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.archived&#x60;, made through the API.
   * @param apiRequest {@link APIArchiveShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment archiveShipment(APIArchiveShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return archiveShipment(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Archive a shipment
   * Use this to take a finished shipment off the active lists. It stays readable (archived shipments are still found by id and listed with &#x60;archived&#x60;) and &#x60;unarchive_shipment&#x60; brings it back. Idempotent: an archived shipment answers the same and is not audited again. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.archived&#x60;, made through the API.
   * @param apiRequest {@link APIArchiveShipmentRequest}
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> archiveShipmentWithHttpInfo(APIArchiveShipmentRequest apiRequest) throws ApiException {
    return archiveShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Archive a shipment
   * Use this to take a finished shipment off the active lists. It stays readable (archived shipments are still found by id and listed with &#x60;archived&#x60;) and &#x60;unarchive_shipment&#x60; brings it back. Idempotent: an archived shipment answers the same and is not audited again. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.archived&#x60;, made through the API.
   * @param apiRequest {@link APIArchiveShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> archiveShipmentWithHttpInfo(APIArchiveShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return archiveShipmentWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Archive a shipment
   * Use this to take a finished shipment off the active lists. It stays readable (archived shipments are still found by id and listed with &#x60;archived&#x60;) and &#x60;unarchive_shipment&#x60; brings it back. Idempotent: an archived shipment answers the same and is not audited again. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.archived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment archiveShipment(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return archiveShipment(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Archive a shipment
   * Use this to take a finished shipment off the active lists. It stays readable (archived shipments are still found by id and listed with &#x60;archived&#x60;) and &#x60;unarchive_shipment&#x60; brings it back. Idempotent: an archived shipment answers the same and is not audited again. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.archived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment archiveShipment(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Shipment> localVarResponse = archiveShipmentWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Archive a shipment
   * Use this to take a finished shipment off the active lists. It stays readable (archived shipments are still found by id and listed with &#x60;archived&#x60;) and &#x60;unarchive_shipment&#x60; brings it back. Idempotent: an archived shipment answers the same and is not audited again. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.archived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> archiveShipmentWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return archiveShipmentWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Archive a shipment
   * Use this to take a finished shipment off the active lists. It stays readable (archived shipments are still found by id and listed with &#x60;archived&#x60;) and &#x60;unarchive_shipment&#x60; brings it back. Idempotent: an archived shipment answers the same and is not audited again. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.archived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> archiveShipmentWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = archiveShipmentRequestBuilder(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("archiveShipment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Shipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Shipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Shipment>() {});
        

        return new ApiResponse<Shipment>(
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

  private HttpRequest.Builder archiveShipmentRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling archiveShipment");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling archiveShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/archive"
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


  public static final class APIArchiveShipmentRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIArchiveShipmentRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String shipmentId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIArchiveShipmentRequest build() {
        return new APIArchiveShipmentRequest(this);
      }
    }
  }

  /**
   * Change a shipment&#39;s container, B/L or air waybill number
   * Use this only when the user asks to correct the number, and confirm with them first: it has large side effects. The new number is checked before anything changes (a container number must pass ISO 6346 and an air waybill its prefix and check digit, or it is a 400 &#x60;invalid_transport_reference&#x60;; a B/L is whatever the carrier printed; the shipment&#39;s own house B/L is a 400 &#x60;house_bl_reference&#x60;). Then, exactly as the edit form does: the number is marked as typed by a person, so documents can no longer overwrite it; if the shipment is being tracked, its registration with the carrier&#39;s tracking service is released and tracking starts again under the new number (not when its tracking was entered by hand or the shipment is archived; a shipment that was never tracked stays untracked, with &#x60;tracking_restarted&#x60; false, and &#x60;start_shipment_tracking&#x60; starts it; there is no billing step: the shipment was charged when it was approved); the shipment&#39;s public tracking subscribers are emailed that the number changed; and its checks run again. &#x60;transport_type&#x60; (&#x60;ocean&#x60; or &#x60;air&#x60;) is optional and only moves with a different number; without it the shipment keeps its mode, and a shipment with no mode needs it. Idempotent: the number the shipment already holds answers 200 with &#x60;changed: false&#x60; and nothing is released, emailed or audited. A pending-approval shipment, or another organization&#39;s, is a 404. A sandboxed organization (the sample one a directory reviewer uses) changes the number but releases, registers and emails nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.transport_reference_changed&#x60;, made through the API.
   * @param apiRequest {@link APIChangeShipmentTransportReferenceRequest}
   * @return ChangeShipmentTransportReference200Response
   * @throws ApiException if fails to make API call
   */
  public ChangeShipmentTransportReference200Response changeShipmentTransportReference(APIChangeShipmentTransportReferenceRequest apiRequest) throws ApiException {
    return changeShipmentTransportReference(apiRequest, null);
  }

  /**
   * Change a shipment&#39;s container, B/L or air waybill number
   * Use this only when the user asks to correct the number, and confirm with them first: it has large side effects. The new number is checked before anything changes (a container number must pass ISO 6346 and an air waybill its prefix and check digit, or it is a 400 &#x60;invalid_transport_reference&#x60;; a B/L is whatever the carrier printed; the shipment&#39;s own house B/L is a 400 &#x60;house_bl_reference&#x60;). Then, exactly as the edit form does: the number is marked as typed by a person, so documents can no longer overwrite it; if the shipment is being tracked, its registration with the carrier&#39;s tracking service is released and tracking starts again under the new number (not when its tracking was entered by hand or the shipment is archived; a shipment that was never tracked stays untracked, with &#x60;tracking_restarted&#x60; false, and &#x60;start_shipment_tracking&#x60; starts it; there is no billing step: the shipment was charged when it was approved); the shipment&#39;s public tracking subscribers are emailed that the number changed; and its checks run again. &#x60;transport_type&#x60; (&#x60;ocean&#x60; or &#x60;air&#x60;) is optional and only moves with a different number; without it the shipment keeps its mode, and a shipment with no mode needs it. Idempotent: the number the shipment already holds answers 200 with &#x60;changed: false&#x60; and nothing is released, emailed or audited. A pending-approval shipment, or another organization&#39;s, is a 404. A sandboxed organization (the sample one a directory reviewer uses) changes the number but releases, registers and emails nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.transport_reference_changed&#x60;, made through the API.
   * @param apiRequest {@link APIChangeShipmentTransportReferenceRequest}
   * @param headers Optional headers to include in the request
   * @return ChangeShipmentTransportReference200Response
   * @throws ApiException if fails to make API call
   */
  public ChangeShipmentTransportReference200Response changeShipmentTransportReference(APIChangeShipmentTransportReferenceRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest = apiRequest.changeShipmentTransportReferenceRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return changeShipmentTransportReference(shipmentId, changeShipmentTransportReferenceRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change a shipment&#39;s container, B/L or air waybill number
   * Use this only when the user asks to correct the number, and confirm with them first: it has large side effects. The new number is checked before anything changes (a container number must pass ISO 6346 and an air waybill its prefix and check digit, or it is a 400 &#x60;invalid_transport_reference&#x60;; a B/L is whatever the carrier printed; the shipment&#39;s own house B/L is a 400 &#x60;house_bl_reference&#x60;). Then, exactly as the edit form does: the number is marked as typed by a person, so documents can no longer overwrite it; if the shipment is being tracked, its registration with the carrier&#39;s tracking service is released and tracking starts again under the new number (not when its tracking was entered by hand or the shipment is archived; a shipment that was never tracked stays untracked, with &#x60;tracking_restarted&#x60; false, and &#x60;start_shipment_tracking&#x60; starts it; there is no billing step: the shipment was charged when it was approved); the shipment&#39;s public tracking subscribers are emailed that the number changed; and its checks run again. &#x60;transport_type&#x60; (&#x60;ocean&#x60; or &#x60;air&#x60;) is optional and only moves with a different number; without it the shipment keeps its mode, and a shipment with no mode needs it. Idempotent: the number the shipment already holds answers 200 with &#x60;changed: false&#x60; and nothing is released, emailed or audited. A pending-approval shipment, or another organization&#39;s, is a 404. A sandboxed organization (the sample one a directory reviewer uses) changes the number but releases, registers and emails nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.transport_reference_changed&#x60;, made through the API.
   * @param apiRequest {@link APIChangeShipmentTransportReferenceRequest}
   * @return ApiResponse&lt;ChangeShipmentTransportReference200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ChangeShipmentTransportReference200Response> changeShipmentTransportReferenceWithHttpInfo(APIChangeShipmentTransportReferenceRequest apiRequest) throws ApiException {
    return changeShipmentTransportReferenceWithHttpInfo(apiRequest, null);
  }

  /**
   * Change a shipment&#39;s container, B/L or air waybill number
   * Use this only when the user asks to correct the number, and confirm with them first: it has large side effects. The new number is checked before anything changes (a container number must pass ISO 6346 and an air waybill its prefix and check digit, or it is a 400 &#x60;invalid_transport_reference&#x60;; a B/L is whatever the carrier printed; the shipment&#39;s own house B/L is a 400 &#x60;house_bl_reference&#x60;). Then, exactly as the edit form does: the number is marked as typed by a person, so documents can no longer overwrite it; if the shipment is being tracked, its registration with the carrier&#39;s tracking service is released and tracking starts again under the new number (not when its tracking was entered by hand or the shipment is archived; a shipment that was never tracked stays untracked, with &#x60;tracking_restarted&#x60; false, and &#x60;start_shipment_tracking&#x60; starts it; there is no billing step: the shipment was charged when it was approved); the shipment&#39;s public tracking subscribers are emailed that the number changed; and its checks run again. &#x60;transport_type&#x60; (&#x60;ocean&#x60; or &#x60;air&#x60;) is optional and only moves with a different number; without it the shipment keeps its mode, and a shipment with no mode needs it. Idempotent: the number the shipment already holds answers 200 with &#x60;changed: false&#x60; and nothing is released, emailed or audited. A pending-approval shipment, or another organization&#39;s, is a 404. A sandboxed organization (the sample one a directory reviewer uses) changes the number but releases, registers and emails nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.transport_reference_changed&#x60;, made through the API.
   * @param apiRequest {@link APIChangeShipmentTransportReferenceRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ChangeShipmentTransportReference200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ChangeShipmentTransportReference200Response> changeShipmentTransportReferenceWithHttpInfo(APIChangeShipmentTransportReferenceRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest = apiRequest.changeShipmentTransportReferenceRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return changeShipmentTransportReferenceWithHttpInfo(shipmentId, changeShipmentTransportReferenceRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change a shipment&#39;s container, B/L or air waybill number
   * Use this only when the user asks to correct the number, and confirm with them first: it has large side effects. The new number is checked before anything changes (a container number must pass ISO 6346 and an air waybill its prefix and check digit, or it is a 400 &#x60;invalid_transport_reference&#x60;; a B/L is whatever the carrier printed; the shipment&#39;s own house B/L is a 400 &#x60;house_bl_reference&#x60;). Then, exactly as the edit form does: the number is marked as typed by a person, so documents can no longer overwrite it; if the shipment is being tracked, its registration with the carrier&#39;s tracking service is released and tracking starts again under the new number (not when its tracking was entered by hand or the shipment is archived; a shipment that was never tracked stays untracked, with &#x60;tracking_restarted&#x60; false, and &#x60;start_shipment_tracking&#x60; starts it; there is no billing step: the shipment was charged when it was approved); the shipment&#39;s public tracking subscribers are emailed that the number changed; and its checks run again. &#x60;transport_type&#x60; (&#x60;ocean&#x60; or &#x60;air&#x60;) is optional and only moves with a different number; without it the shipment keeps its mode, and a shipment with no mode needs it. Idempotent: the number the shipment already holds answers 200 with &#x60;changed: false&#x60; and nothing is released, emailed or audited. A pending-approval shipment, or another organization&#39;s, is a 404. A sandboxed organization (the sample one a directory reviewer uses) changes the number but releases, registers and emails nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.transport_reference_changed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param changeShipmentTransportReferenceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ChangeShipmentTransportReference200Response
   * @throws ApiException if fails to make API call
   */
  public ChangeShipmentTransportReference200Response changeShipmentTransportReference(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return changeShipmentTransportReference(shipmentId, changeShipmentTransportReferenceRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change a shipment&#39;s container, B/L or air waybill number
   * Use this only when the user asks to correct the number, and confirm with them first: it has large side effects. The new number is checked before anything changes (a container number must pass ISO 6346 and an air waybill its prefix and check digit, or it is a 400 &#x60;invalid_transport_reference&#x60;; a B/L is whatever the carrier printed; the shipment&#39;s own house B/L is a 400 &#x60;house_bl_reference&#x60;). Then, exactly as the edit form does: the number is marked as typed by a person, so documents can no longer overwrite it; if the shipment is being tracked, its registration with the carrier&#39;s tracking service is released and tracking starts again under the new number (not when its tracking was entered by hand or the shipment is archived; a shipment that was never tracked stays untracked, with &#x60;tracking_restarted&#x60; false, and &#x60;start_shipment_tracking&#x60; starts it; there is no billing step: the shipment was charged when it was approved); the shipment&#39;s public tracking subscribers are emailed that the number changed; and its checks run again. &#x60;transport_type&#x60; (&#x60;ocean&#x60; or &#x60;air&#x60;) is optional and only moves with a different number; without it the shipment keeps its mode, and a shipment with no mode needs it. Idempotent: the number the shipment already holds answers 200 with &#x60;changed: false&#x60; and nothing is released, emailed or audited. A pending-approval shipment, or another organization&#39;s, is a 404. A sandboxed organization (the sample one a directory reviewer uses) changes the number but releases, registers and emails nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.transport_reference_changed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param changeShipmentTransportReferenceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ChangeShipmentTransportReference200Response
   * @throws ApiException if fails to make API call
   */
  public ChangeShipmentTransportReference200Response changeShipmentTransportReference(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ChangeShipmentTransportReference200Response> localVarResponse = changeShipmentTransportReferenceWithHttpInfo(shipmentId, changeShipmentTransportReferenceRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Change a shipment&#39;s container, B/L or air waybill number
   * Use this only when the user asks to correct the number, and confirm with them first: it has large side effects. The new number is checked before anything changes (a container number must pass ISO 6346 and an air waybill its prefix and check digit, or it is a 400 &#x60;invalid_transport_reference&#x60;; a B/L is whatever the carrier printed; the shipment&#39;s own house B/L is a 400 &#x60;house_bl_reference&#x60;). Then, exactly as the edit form does: the number is marked as typed by a person, so documents can no longer overwrite it; if the shipment is being tracked, its registration with the carrier&#39;s tracking service is released and tracking starts again under the new number (not when its tracking was entered by hand or the shipment is archived; a shipment that was never tracked stays untracked, with &#x60;tracking_restarted&#x60; false, and &#x60;start_shipment_tracking&#x60; starts it; there is no billing step: the shipment was charged when it was approved); the shipment&#39;s public tracking subscribers are emailed that the number changed; and its checks run again. &#x60;transport_type&#x60; (&#x60;ocean&#x60; or &#x60;air&#x60;) is optional and only moves with a different number; without it the shipment keeps its mode, and a shipment with no mode needs it. Idempotent: the number the shipment already holds answers 200 with &#x60;changed: false&#x60; and nothing is released, emailed or audited. A pending-approval shipment, or another organization&#39;s, is a 404. A sandboxed organization (the sample one a directory reviewer uses) changes the number but releases, registers and emails nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.transport_reference_changed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param changeShipmentTransportReferenceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ChangeShipmentTransportReference200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ChangeShipmentTransportReference200Response> changeShipmentTransportReferenceWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return changeShipmentTransportReferenceWithHttpInfo(shipmentId, changeShipmentTransportReferenceRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change a shipment&#39;s container, B/L or air waybill number
   * Use this only when the user asks to correct the number, and confirm with them first: it has large side effects. The new number is checked before anything changes (a container number must pass ISO 6346 and an air waybill its prefix and check digit, or it is a 400 &#x60;invalid_transport_reference&#x60;; a B/L is whatever the carrier printed; the shipment&#39;s own house B/L is a 400 &#x60;house_bl_reference&#x60;). Then, exactly as the edit form does: the number is marked as typed by a person, so documents can no longer overwrite it; if the shipment is being tracked, its registration with the carrier&#39;s tracking service is released and tracking starts again under the new number (not when its tracking was entered by hand or the shipment is archived; a shipment that was never tracked stays untracked, with &#x60;tracking_restarted&#x60; false, and &#x60;start_shipment_tracking&#x60; starts it; there is no billing step: the shipment was charged when it was approved); the shipment&#39;s public tracking subscribers are emailed that the number changed; and its checks run again. &#x60;transport_type&#x60; (&#x60;ocean&#x60; or &#x60;air&#x60;) is optional and only moves with a different number; without it the shipment keeps its mode, and a shipment with no mode needs it. Idempotent: the number the shipment already holds answers 200 with &#x60;changed: false&#x60; and nothing is released, emailed or audited. A pending-approval shipment, or another organization&#39;s, is a 404. A sandboxed organization (the sample one a directory reviewer uses) changes the number but releases, registers and emails nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.transport_reference_changed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param changeShipmentTransportReferenceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ChangeShipmentTransportReference200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ChangeShipmentTransportReference200Response> changeShipmentTransportReferenceWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = changeShipmentTransportReferenceRequestBuilder(shipmentId, changeShipmentTransportReferenceRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("changeShipmentTransportReference", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ChangeShipmentTransportReference200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ChangeShipmentTransportReference200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ChangeShipmentTransportReference200Response>() {});
        

        return new ApiResponse<ChangeShipmentTransportReference200Response>(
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

  private HttpRequest.Builder changeShipmentTransportReferenceRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling changeShipmentTransportReference");
    }
    // verify the required parameter 'changeShipmentTransportReferenceRequest' is set
    if (changeShipmentTransportReferenceRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'changeShipmentTransportReferenceRequest' when calling changeShipmentTransportReference");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/transport_reference"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(changeShipmentTransportReferenceRequest);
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


  public static final class APIChangeShipmentTransportReferenceRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIChangeShipmentTransportReferenceRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.changeShipmentTransportReferenceRequest = builder.changeShipmentTransportReferenceRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest() {
      return changeShipmentTransportReferenceRequest;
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
      private ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder changeShipmentTransportReferenceRequest(@jakarta.annotation.Nonnull ChangeShipmentTransportReferenceRequest changeShipmentTransportReferenceRequest) {
        this.changeShipmentTransportReferenceRequest = changeShipmentTransportReferenceRequest;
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
      public APIChangeShipmentTransportReferenceRequest build() {
        return new APIChangeShipmentTransportReferenceRequest(this);
      }
    }
  }

  /**
   * Confirm a shipment&#39;s figures for the ERP
   * Use this when the user, an admin, confirms that a shipment&#39;s figures are right to go to the ERP. It only applies to an organization that signs shipments off explicitly (otherwise a 400 &#x60;erp_signoff_not_explicit&#x60;), and not while a check set to block still fails (a 400 &#x60;erp_blocked&#x60;, the message says which). Confirming records the figures as they are now and the person; the organization&#39;s webhooks hear of it (&#x60;shipment.confirmed&#x60;) when the shipment becomes ready, so an ERP integration may act on it. Figures already confirmed as they are now are the same answer and are not recorded again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;, as on the shipment page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_confirmed&#x60;, made through the API.
   * @param apiRequest {@link APIConfirmShipmentForErpRequest}
   * @return ErpConfirmation
   * @throws ApiException if fails to make API call
   */
  public ErpConfirmation confirmShipmentForErp(APIConfirmShipmentForErpRequest apiRequest) throws ApiException {
    return confirmShipmentForErp(apiRequest, null);
  }

  /**
   * Confirm a shipment&#39;s figures for the ERP
   * Use this when the user, an admin, confirms that a shipment&#39;s figures are right to go to the ERP. It only applies to an organization that signs shipments off explicitly (otherwise a 400 &#x60;erp_signoff_not_explicit&#x60;), and not while a check set to block still fails (a 400 &#x60;erp_blocked&#x60;, the message says which). Confirming records the figures as they are now and the person; the organization&#39;s webhooks hear of it (&#x60;shipment.confirmed&#x60;) when the shipment becomes ready, so an ERP integration may act on it. Figures already confirmed as they are now are the same answer and are not recorded again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;, as on the shipment page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_confirmed&#x60;, made through the API.
   * @param apiRequest {@link APIConfirmShipmentForErpRequest}
   * @param headers Optional headers to include in the request
   * @return ErpConfirmation
   * @throws ApiException if fails to make API call
   */
  public ErpConfirmation confirmShipmentForErp(APIConfirmShipmentForErpRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return confirmShipmentForErp(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Confirm a shipment&#39;s figures for the ERP
   * Use this when the user, an admin, confirms that a shipment&#39;s figures are right to go to the ERP. It only applies to an organization that signs shipments off explicitly (otherwise a 400 &#x60;erp_signoff_not_explicit&#x60;), and not while a check set to block still fails (a 400 &#x60;erp_blocked&#x60;, the message says which). Confirming records the figures as they are now and the person; the organization&#39;s webhooks hear of it (&#x60;shipment.confirmed&#x60;) when the shipment becomes ready, so an ERP integration may act on it. Figures already confirmed as they are now are the same answer and are not recorded again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;, as on the shipment page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_confirmed&#x60;, made through the API.
   * @param apiRequest {@link APIConfirmShipmentForErpRequest}
   * @return ApiResponse&lt;ErpConfirmation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConfirmation> confirmShipmentForErpWithHttpInfo(APIConfirmShipmentForErpRequest apiRequest) throws ApiException {
    return confirmShipmentForErpWithHttpInfo(apiRequest, null);
  }

  /**
   * Confirm a shipment&#39;s figures for the ERP
   * Use this when the user, an admin, confirms that a shipment&#39;s figures are right to go to the ERP. It only applies to an organization that signs shipments off explicitly (otherwise a 400 &#x60;erp_signoff_not_explicit&#x60;), and not while a check set to block still fails (a 400 &#x60;erp_blocked&#x60;, the message says which). Confirming records the figures as they are now and the person; the organization&#39;s webhooks hear of it (&#x60;shipment.confirmed&#x60;) when the shipment becomes ready, so an ERP integration may act on it. Figures already confirmed as they are now are the same answer and are not recorded again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;, as on the shipment page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_confirmed&#x60;, made through the API.
   * @param apiRequest {@link APIConfirmShipmentForErpRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConfirmation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConfirmation> confirmShipmentForErpWithHttpInfo(APIConfirmShipmentForErpRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return confirmShipmentForErpWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Confirm a shipment&#39;s figures for the ERP
   * Use this when the user, an admin, confirms that a shipment&#39;s figures are right to go to the ERP. It only applies to an organization that signs shipments off explicitly (otherwise a 400 &#x60;erp_signoff_not_explicit&#x60;), and not while a check set to block still fails (a 400 &#x60;erp_blocked&#x60;, the message says which). Confirming records the figures as they are now and the person; the organization&#39;s webhooks hear of it (&#x60;shipment.confirmed&#x60;) when the shipment becomes ready, so an ERP integration may act on it. Figures already confirmed as they are now are the same answer and are not recorded again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;, as on the shipment page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_confirmed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpConfirmation
   * @throws ApiException if fails to make API call
   */
  public ErpConfirmation confirmShipmentForErp(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return confirmShipmentForErp(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Confirm a shipment&#39;s figures for the ERP
   * Use this when the user, an admin, confirms that a shipment&#39;s figures are right to go to the ERP. It only applies to an organization that signs shipments off explicitly (otherwise a 400 &#x60;erp_signoff_not_explicit&#x60;), and not while a check set to block still fails (a 400 &#x60;erp_blocked&#x60;, the message says which). Confirming records the figures as they are now and the person; the organization&#39;s webhooks hear of it (&#x60;shipment.confirmed&#x60;) when the shipment becomes ready, so an ERP integration may act on it. Figures already confirmed as they are now are the same answer and are not recorded again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;, as on the shipment page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_confirmed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpConfirmation
   * @throws ApiException if fails to make API call
   */
  public ErpConfirmation confirmShipmentForErp(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpConfirmation> localVarResponse = confirmShipmentForErpWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Confirm a shipment&#39;s figures for the ERP
   * Use this when the user, an admin, confirms that a shipment&#39;s figures are right to go to the ERP. It only applies to an organization that signs shipments off explicitly (otherwise a 400 &#x60;erp_signoff_not_explicit&#x60;), and not while a check set to block still fails (a 400 &#x60;erp_blocked&#x60;, the message says which). Confirming records the figures as they are now and the person; the organization&#39;s webhooks hear of it (&#x60;shipment.confirmed&#x60;) when the shipment becomes ready, so an ERP integration may act on it. Figures already confirmed as they are now are the same answer and are not recorded again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;, as on the shipment page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_confirmed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpConfirmation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConfirmation> confirmShipmentForErpWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return confirmShipmentForErpWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Confirm a shipment&#39;s figures for the ERP
   * Use this when the user, an admin, confirms that a shipment&#39;s figures are right to go to the ERP. It only applies to an organization that signs shipments off explicitly (otherwise a 400 &#x60;erp_signoff_not_explicit&#x60;), and not while a check set to block still fails (a 400 &#x60;erp_blocked&#x60;, the message says which). Confirming records the figures as they are now and the person; the organization&#39;s webhooks hear of it (&#x60;shipment.confirmed&#x60;) when the shipment becomes ready, so an ERP integration may act on it. Figures already confirmed as they are now are the same answer and are not recorded again. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;, as on the shipment page. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_confirmed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConfirmation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConfirmation> confirmShipmentForErpWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = confirmShipmentForErpRequestBuilder(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("confirmShipmentForErp", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpConfirmation>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpConfirmation responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpConfirmation>() {});
        

        return new ApiResponse<ErpConfirmation>(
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

  private HttpRequest.Builder confirmShipmentForErpRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling confirmShipmentForErp");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling confirmShipmentForErp");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_confirmation"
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


  public static final class APIConfirmShipmentForErpRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIConfirmShipmentForErpRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String shipmentId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIConfirmShipmentForErpRequest build() {
        return new APIConfirmShipmentForErpRequest(this);
      }
    }
  }

  /**
   * Name the vessel to follow on a shipment
   * Use this when the user says which vessel carries the cargo (a bill of lading names only the first ship of a transshipment, so the cargo may have moved on to another). Give &#x60;vessel_name&#x60;, &#x60;imo&#x60; (seven digits) or both: the number alone is enough, and a name may match several ships, in which case the shipment&#39;s &#x60;vessel_tracking&#x60; shows &#x60;candidates&#x60; for the user to choose from in Trackberry. The vessel is looked up in the background, so the answer shows &#x60;vessel_tracking.status&#x60; as &#x60;resolving&#x60;. What a person names replaces the ship followed before and is never replaced by what the documents or the carrier say afterwards; a carrier arrival short of the destination is withdrawn so the named ship can land the shipment. Refusals are a 400 with a &#x60;code&#x60;: &#x60;invalid_vessel&#x60; (no name or number, a name over 80 characters, or an IMO number that is not seven digits), &#x60;shipment_is_a_copy&#x60; (the shipment&#39;s tracking comes from another shipment, so the vessel is followed there) and &#x60;not_followable&#x60; (only an ocean shipment that has not arrived can follow a vessel). Limited to 10 an hour per token: a 429 &#x60;vessel_rate_limited&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_named&#x60;, made through the API.
   * @param apiRequest {@link APIFollowShipmentVesselRequest}
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment followShipmentVessel(APIFollowShipmentVesselRequest apiRequest) throws ApiException {
    return followShipmentVessel(apiRequest, null);
  }

  /**
   * Name the vessel to follow on a shipment
   * Use this when the user says which vessel carries the cargo (a bill of lading names only the first ship of a transshipment, so the cargo may have moved on to another). Give &#x60;vessel_name&#x60;, &#x60;imo&#x60; (seven digits) or both: the number alone is enough, and a name may match several ships, in which case the shipment&#39;s &#x60;vessel_tracking&#x60; shows &#x60;candidates&#x60; for the user to choose from in Trackberry. The vessel is looked up in the background, so the answer shows &#x60;vessel_tracking.status&#x60; as &#x60;resolving&#x60;. What a person names replaces the ship followed before and is never replaced by what the documents or the carrier say afterwards; a carrier arrival short of the destination is withdrawn so the named ship can land the shipment. Refusals are a 400 with a &#x60;code&#x60;: &#x60;invalid_vessel&#x60; (no name or number, a name over 80 characters, or an IMO number that is not seven digits), &#x60;shipment_is_a_copy&#x60; (the shipment&#39;s tracking comes from another shipment, so the vessel is followed there) and &#x60;not_followable&#x60; (only an ocean shipment that has not arrived can follow a vessel). Limited to 10 an hour per token: a 429 &#x60;vessel_rate_limited&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_named&#x60;, made through the API.
   * @param apiRequest {@link APIFollowShipmentVesselRequest}
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment followShipmentVessel(APIFollowShipmentVesselRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    FollowShipmentVesselRequest followShipmentVesselRequest = apiRequest.followShipmentVesselRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return followShipmentVessel(shipmentId, followShipmentVesselRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Name the vessel to follow on a shipment
   * Use this when the user says which vessel carries the cargo (a bill of lading names only the first ship of a transshipment, so the cargo may have moved on to another). Give &#x60;vessel_name&#x60;, &#x60;imo&#x60; (seven digits) or both: the number alone is enough, and a name may match several ships, in which case the shipment&#39;s &#x60;vessel_tracking&#x60; shows &#x60;candidates&#x60; for the user to choose from in Trackberry. The vessel is looked up in the background, so the answer shows &#x60;vessel_tracking.status&#x60; as &#x60;resolving&#x60;. What a person names replaces the ship followed before and is never replaced by what the documents or the carrier say afterwards; a carrier arrival short of the destination is withdrawn so the named ship can land the shipment. Refusals are a 400 with a &#x60;code&#x60;: &#x60;invalid_vessel&#x60; (no name or number, a name over 80 characters, or an IMO number that is not seven digits), &#x60;shipment_is_a_copy&#x60; (the shipment&#39;s tracking comes from another shipment, so the vessel is followed there) and &#x60;not_followable&#x60; (only an ocean shipment that has not arrived can follow a vessel). Limited to 10 an hour per token: a 429 &#x60;vessel_rate_limited&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_named&#x60;, made through the API.
   * @param apiRequest {@link APIFollowShipmentVesselRequest}
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> followShipmentVesselWithHttpInfo(APIFollowShipmentVesselRequest apiRequest) throws ApiException {
    return followShipmentVesselWithHttpInfo(apiRequest, null);
  }

  /**
   * Name the vessel to follow on a shipment
   * Use this when the user says which vessel carries the cargo (a bill of lading names only the first ship of a transshipment, so the cargo may have moved on to another). Give &#x60;vessel_name&#x60;, &#x60;imo&#x60; (seven digits) or both: the number alone is enough, and a name may match several ships, in which case the shipment&#39;s &#x60;vessel_tracking&#x60; shows &#x60;candidates&#x60; for the user to choose from in Trackberry. The vessel is looked up in the background, so the answer shows &#x60;vessel_tracking.status&#x60; as &#x60;resolving&#x60;. What a person names replaces the ship followed before and is never replaced by what the documents or the carrier say afterwards; a carrier arrival short of the destination is withdrawn so the named ship can land the shipment. Refusals are a 400 with a &#x60;code&#x60;: &#x60;invalid_vessel&#x60; (no name or number, a name over 80 characters, or an IMO number that is not seven digits), &#x60;shipment_is_a_copy&#x60; (the shipment&#39;s tracking comes from another shipment, so the vessel is followed there) and &#x60;not_followable&#x60; (only an ocean shipment that has not arrived can follow a vessel). Limited to 10 an hour per token: a 429 &#x60;vessel_rate_limited&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_named&#x60;, made through the API.
   * @param apiRequest {@link APIFollowShipmentVesselRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> followShipmentVesselWithHttpInfo(APIFollowShipmentVesselRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    FollowShipmentVesselRequest followShipmentVesselRequest = apiRequest.followShipmentVesselRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return followShipmentVesselWithHttpInfo(shipmentId, followShipmentVesselRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Name the vessel to follow on a shipment
   * Use this when the user says which vessel carries the cargo (a bill of lading names only the first ship of a transshipment, so the cargo may have moved on to another). Give &#x60;vessel_name&#x60;, &#x60;imo&#x60; (seven digits) or both: the number alone is enough, and a name may match several ships, in which case the shipment&#39;s &#x60;vessel_tracking&#x60; shows &#x60;candidates&#x60; for the user to choose from in Trackberry. The vessel is looked up in the background, so the answer shows &#x60;vessel_tracking.status&#x60; as &#x60;resolving&#x60;. What a person names replaces the ship followed before and is never replaced by what the documents or the carrier say afterwards; a carrier arrival short of the destination is withdrawn so the named ship can land the shipment. Refusals are a 400 with a &#x60;code&#x60;: &#x60;invalid_vessel&#x60; (no name or number, a name over 80 characters, or an IMO number that is not seven digits), &#x60;shipment_is_a_copy&#x60; (the shipment&#39;s tracking comes from another shipment, so the vessel is followed there) and &#x60;not_followable&#x60; (only an ocean shipment that has not arrived can follow a vessel). Limited to 10 an hour per token: a 429 &#x60;vessel_rate_limited&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_named&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param followShipmentVesselRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment followShipmentVessel(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull FollowShipmentVesselRequest followShipmentVesselRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return followShipmentVessel(shipmentId, followShipmentVesselRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Name the vessel to follow on a shipment
   * Use this when the user says which vessel carries the cargo (a bill of lading names only the first ship of a transshipment, so the cargo may have moved on to another). Give &#x60;vessel_name&#x60;, &#x60;imo&#x60; (seven digits) or both: the number alone is enough, and a name may match several ships, in which case the shipment&#39;s &#x60;vessel_tracking&#x60; shows &#x60;candidates&#x60; for the user to choose from in Trackberry. The vessel is looked up in the background, so the answer shows &#x60;vessel_tracking.status&#x60; as &#x60;resolving&#x60;. What a person names replaces the ship followed before and is never replaced by what the documents or the carrier say afterwards; a carrier arrival short of the destination is withdrawn so the named ship can land the shipment. Refusals are a 400 with a &#x60;code&#x60;: &#x60;invalid_vessel&#x60; (no name or number, a name over 80 characters, or an IMO number that is not seven digits), &#x60;shipment_is_a_copy&#x60; (the shipment&#39;s tracking comes from another shipment, so the vessel is followed there) and &#x60;not_followable&#x60; (only an ocean shipment that has not arrived can follow a vessel). Limited to 10 an hour per token: a 429 &#x60;vessel_rate_limited&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_named&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param followShipmentVesselRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment followShipmentVessel(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull FollowShipmentVesselRequest followShipmentVesselRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Shipment> localVarResponse = followShipmentVesselWithHttpInfo(shipmentId, followShipmentVesselRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Name the vessel to follow on a shipment
   * Use this when the user says which vessel carries the cargo (a bill of lading names only the first ship of a transshipment, so the cargo may have moved on to another). Give &#x60;vessel_name&#x60;, &#x60;imo&#x60; (seven digits) or both: the number alone is enough, and a name may match several ships, in which case the shipment&#39;s &#x60;vessel_tracking&#x60; shows &#x60;candidates&#x60; for the user to choose from in Trackberry. The vessel is looked up in the background, so the answer shows &#x60;vessel_tracking.status&#x60; as &#x60;resolving&#x60;. What a person names replaces the ship followed before and is never replaced by what the documents or the carrier say afterwards; a carrier arrival short of the destination is withdrawn so the named ship can land the shipment. Refusals are a 400 with a &#x60;code&#x60;: &#x60;invalid_vessel&#x60; (no name or number, a name over 80 characters, or an IMO number that is not seven digits), &#x60;shipment_is_a_copy&#x60; (the shipment&#39;s tracking comes from another shipment, so the vessel is followed there) and &#x60;not_followable&#x60; (only an ocean shipment that has not arrived can follow a vessel). Limited to 10 an hour per token: a 429 &#x60;vessel_rate_limited&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_named&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param followShipmentVesselRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> followShipmentVesselWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull FollowShipmentVesselRequest followShipmentVesselRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return followShipmentVesselWithHttpInfo(shipmentId, followShipmentVesselRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Name the vessel to follow on a shipment
   * Use this when the user says which vessel carries the cargo (a bill of lading names only the first ship of a transshipment, so the cargo may have moved on to another). Give &#x60;vessel_name&#x60;, &#x60;imo&#x60; (seven digits) or both: the number alone is enough, and a name may match several ships, in which case the shipment&#39;s &#x60;vessel_tracking&#x60; shows &#x60;candidates&#x60; for the user to choose from in Trackberry. The vessel is looked up in the background, so the answer shows &#x60;vessel_tracking.status&#x60; as &#x60;resolving&#x60;. What a person names replaces the ship followed before and is never replaced by what the documents or the carrier say afterwards; a carrier arrival short of the destination is withdrawn so the named ship can land the shipment. Refusals are a 400 with a &#x60;code&#x60;: &#x60;invalid_vessel&#x60; (no name or number, a name over 80 characters, or an IMO number that is not seven digits), &#x60;shipment_is_a_copy&#x60; (the shipment&#39;s tracking comes from another shipment, so the vessel is followed there) and &#x60;not_followable&#x60; (only an ocean shipment that has not arrived can follow a vessel). Limited to 10 an hour per token: a 429 &#x60;vessel_rate_limited&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_named&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param followShipmentVesselRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> followShipmentVesselWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull FollowShipmentVesselRequest followShipmentVesselRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = followShipmentVesselRequestBuilder(shipmentId, followShipmentVesselRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("followShipmentVessel", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Shipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Shipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Shipment>() {});
        

        return new ApiResponse<Shipment>(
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

  private HttpRequest.Builder followShipmentVesselRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull FollowShipmentVesselRequest followShipmentVesselRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling followShipmentVessel");
    }
    // verify the required parameter 'followShipmentVesselRequest' is set
    if (followShipmentVesselRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'followShipmentVesselRequest' when calling followShipmentVessel");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/vessel_tracking"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(followShipmentVesselRequest);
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


  public static final class APIFollowShipmentVesselRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private FollowShipmentVesselRequest followShipmentVesselRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIFollowShipmentVesselRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.followShipmentVesselRequest = builder.followShipmentVesselRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public FollowShipmentVesselRequest followShipmentVesselRequest() {
      return followShipmentVesselRequest;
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
      private FollowShipmentVesselRequest followShipmentVesselRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder followShipmentVesselRequest(@jakarta.annotation.Nonnull FollowShipmentVesselRequest followShipmentVesselRequest) {
        this.followShipmentVesselRequest = followShipmentVesselRequest;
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
      public APIFollowShipmentVesselRequest build() {
        return new APIFollowShipmentVesselRequest(this);
      }
    }
  }

  /**
   * Mark a shipment as arrived on a day
   * Use this only when the user says the ship is in and the carrier has not reported it, with the day. The day is recorded as the arrival at the port of discharge and the shipment&#39;s status becomes &#x60;arrived&#x60;, as when an admin presses \&quot;Mark as arrived\&quot; on the shipment page. The usual consequences of an arrival follow: the shipment&#39;s followers and the organization&#39;s members are notified, webhook subscribers hear of it, and what hangs on an arrival (automations that run on arrival, the claim notice deadline) starts. Nothing here takes it back, so confirm the shipment and the day with the user first. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. &#x60;arrived_on&#x60; is a date on the port&#39;s clock, not in the future and not before the day the carrier says the cargo left. Refusals are a 400 with a &#x60;code&#x60;: &#x60;cannot_mark_arrived&#x60; (only a validated or in-transit shipment qualifies; one that has arrived already is refused, so nothing is marked twice), &#x60;invalid_date&#x60; (missing, or not &#x60;YYYY-MM-DD&#x60;), &#x60;future_date&#x60; and &#x60;before_departure&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.arrived&#x60;, made through the API.
   * @param apiRequest {@link APIMarkShipmentArrivedRequest}
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment markShipmentArrived(APIMarkShipmentArrivedRequest apiRequest) throws ApiException {
    return markShipmentArrived(apiRequest, null);
  }

  /**
   * Mark a shipment as arrived on a day
   * Use this only when the user says the ship is in and the carrier has not reported it, with the day. The day is recorded as the arrival at the port of discharge and the shipment&#39;s status becomes &#x60;arrived&#x60;, as when an admin presses \&quot;Mark as arrived\&quot; on the shipment page. The usual consequences of an arrival follow: the shipment&#39;s followers and the organization&#39;s members are notified, webhook subscribers hear of it, and what hangs on an arrival (automations that run on arrival, the claim notice deadline) starts. Nothing here takes it back, so confirm the shipment and the day with the user first. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. &#x60;arrived_on&#x60; is a date on the port&#39;s clock, not in the future and not before the day the carrier says the cargo left. Refusals are a 400 with a &#x60;code&#x60;: &#x60;cannot_mark_arrived&#x60; (only a validated or in-transit shipment qualifies; one that has arrived already is refused, so nothing is marked twice), &#x60;invalid_date&#x60; (missing, or not &#x60;YYYY-MM-DD&#x60;), &#x60;future_date&#x60; and &#x60;before_departure&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.arrived&#x60;, made through the API.
   * @param apiRequest {@link APIMarkShipmentArrivedRequest}
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment markShipmentArrived(APIMarkShipmentArrivedRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    MarkShipmentArrivedRequest markShipmentArrivedRequest = apiRequest.markShipmentArrivedRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return markShipmentArrived(shipmentId, markShipmentArrivedRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Mark a shipment as arrived on a day
   * Use this only when the user says the ship is in and the carrier has not reported it, with the day. The day is recorded as the arrival at the port of discharge and the shipment&#39;s status becomes &#x60;arrived&#x60;, as when an admin presses \&quot;Mark as arrived\&quot; on the shipment page. The usual consequences of an arrival follow: the shipment&#39;s followers and the organization&#39;s members are notified, webhook subscribers hear of it, and what hangs on an arrival (automations that run on arrival, the claim notice deadline) starts. Nothing here takes it back, so confirm the shipment and the day with the user first. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. &#x60;arrived_on&#x60; is a date on the port&#39;s clock, not in the future and not before the day the carrier says the cargo left. Refusals are a 400 with a &#x60;code&#x60;: &#x60;cannot_mark_arrived&#x60; (only a validated or in-transit shipment qualifies; one that has arrived already is refused, so nothing is marked twice), &#x60;invalid_date&#x60; (missing, or not &#x60;YYYY-MM-DD&#x60;), &#x60;future_date&#x60; and &#x60;before_departure&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.arrived&#x60;, made through the API.
   * @param apiRequest {@link APIMarkShipmentArrivedRequest}
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> markShipmentArrivedWithHttpInfo(APIMarkShipmentArrivedRequest apiRequest) throws ApiException {
    return markShipmentArrivedWithHttpInfo(apiRequest, null);
  }

  /**
   * Mark a shipment as arrived on a day
   * Use this only when the user says the ship is in and the carrier has not reported it, with the day. The day is recorded as the arrival at the port of discharge and the shipment&#39;s status becomes &#x60;arrived&#x60;, as when an admin presses \&quot;Mark as arrived\&quot; on the shipment page. The usual consequences of an arrival follow: the shipment&#39;s followers and the organization&#39;s members are notified, webhook subscribers hear of it, and what hangs on an arrival (automations that run on arrival, the claim notice deadline) starts. Nothing here takes it back, so confirm the shipment and the day with the user first. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. &#x60;arrived_on&#x60; is a date on the port&#39;s clock, not in the future and not before the day the carrier says the cargo left. Refusals are a 400 with a &#x60;code&#x60;: &#x60;cannot_mark_arrived&#x60; (only a validated or in-transit shipment qualifies; one that has arrived already is refused, so nothing is marked twice), &#x60;invalid_date&#x60; (missing, or not &#x60;YYYY-MM-DD&#x60;), &#x60;future_date&#x60; and &#x60;before_departure&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.arrived&#x60;, made through the API.
   * @param apiRequest {@link APIMarkShipmentArrivedRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> markShipmentArrivedWithHttpInfo(APIMarkShipmentArrivedRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    MarkShipmentArrivedRequest markShipmentArrivedRequest = apiRequest.markShipmentArrivedRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return markShipmentArrivedWithHttpInfo(shipmentId, markShipmentArrivedRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Mark a shipment as arrived on a day
   * Use this only when the user says the ship is in and the carrier has not reported it, with the day. The day is recorded as the arrival at the port of discharge and the shipment&#39;s status becomes &#x60;arrived&#x60;, as when an admin presses \&quot;Mark as arrived\&quot; on the shipment page. The usual consequences of an arrival follow: the shipment&#39;s followers and the organization&#39;s members are notified, webhook subscribers hear of it, and what hangs on an arrival (automations that run on arrival, the claim notice deadline) starts. Nothing here takes it back, so confirm the shipment and the day with the user first. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. &#x60;arrived_on&#x60; is a date on the port&#39;s clock, not in the future and not before the day the carrier says the cargo left. Refusals are a 400 with a &#x60;code&#x60;: &#x60;cannot_mark_arrived&#x60; (only a validated or in-transit shipment qualifies; one that has arrived already is refused, so nothing is marked twice), &#x60;invalid_date&#x60; (missing, or not &#x60;YYYY-MM-DD&#x60;), &#x60;future_date&#x60; and &#x60;before_departure&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.arrived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param markShipmentArrivedRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment markShipmentArrived(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull MarkShipmentArrivedRequest markShipmentArrivedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return markShipmentArrived(shipmentId, markShipmentArrivedRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Mark a shipment as arrived on a day
   * Use this only when the user says the ship is in and the carrier has not reported it, with the day. The day is recorded as the arrival at the port of discharge and the shipment&#39;s status becomes &#x60;arrived&#x60;, as when an admin presses \&quot;Mark as arrived\&quot; on the shipment page. The usual consequences of an arrival follow: the shipment&#39;s followers and the organization&#39;s members are notified, webhook subscribers hear of it, and what hangs on an arrival (automations that run on arrival, the claim notice deadline) starts. Nothing here takes it back, so confirm the shipment and the day with the user first. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. &#x60;arrived_on&#x60; is a date on the port&#39;s clock, not in the future and not before the day the carrier says the cargo left. Refusals are a 400 with a &#x60;code&#x60;: &#x60;cannot_mark_arrived&#x60; (only a validated or in-transit shipment qualifies; one that has arrived already is refused, so nothing is marked twice), &#x60;invalid_date&#x60; (missing, or not &#x60;YYYY-MM-DD&#x60;), &#x60;future_date&#x60; and &#x60;before_departure&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.arrived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param markShipmentArrivedRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment markShipmentArrived(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull MarkShipmentArrivedRequest markShipmentArrivedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Shipment> localVarResponse = markShipmentArrivedWithHttpInfo(shipmentId, markShipmentArrivedRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Mark a shipment as arrived on a day
   * Use this only when the user says the ship is in and the carrier has not reported it, with the day. The day is recorded as the arrival at the port of discharge and the shipment&#39;s status becomes &#x60;arrived&#x60;, as when an admin presses \&quot;Mark as arrived\&quot; on the shipment page. The usual consequences of an arrival follow: the shipment&#39;s followers and the organization&#39;s members are notified, webhook subscribers hear of it, and what hangs on an arrival (automations that run on arrival, the claim notice deadline) starts. Nothing here takes it back, so confirm the shipment and the day with the user first. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. &#x60;arrived_on&#x60; is a date on the port&#39;s clock, not in the future and not before the day the carrier says the cargo left. Refusals are a 400 with a &#x60;code&#x60;: &#x60;cannot_mark_arrived&#x60; (only a validated or in-transit shipment qualifies; one that has arrived already is refused, so nothing is marked twice), &#x60;invalid_date&#x60; (missing, or not &#x60;YYYY-MM-DD&#x60;), &#x60;future_date&#x60; and &#x60;before_departure&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.arrived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param markShipmentArrivedRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> markShipmentArrivedWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull MarkShipmentArrivedRequest markShipmentArrivedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return markShipmentArrivedWithHttpInfo(shipmentId, markShipmentArrivedRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Mark a shipment as arrived on a day
   * Use this only when the user says the ship is in and the carrier has not reported it, with the day. The day is recorded as the arrival at the port of discharge and the shipment&#39;s status becomes &#x60;arrived&#x60;, as when an admin presses \&quot;Mark as arrived\&quot; on the shipment page. The usual consequences of an arrival follow: the shipment&#39;s followers and the organization&#39;s members are notified, webhook subscribers hear of it, and what hangs on an arrival (automations that run on arrival, the claim notice deadline) starts. Nothing here takes it back, so confirm the shipment and the day with the user first. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. &#x60;arrived_on&#x60; is a date on the port&#39;s clock, not in the future and not before the day the carrier says the cargo left. Refusals are a 400 with a &#x60;code&#x60;: &#x60;cannot_mark_arrived&#x60; (only a validated or in-transit shipment qualifies; one that has arrived already is refused, so nothing is marked twice), &#x60;invalid_date&#x60; (missing, or not &#x60;YYYY-MM-DD&#x60;), &#x60;future_date&#x60; and &#x60;before_departure&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.arrived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param markShipmentArrivedRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> markShipmentArrivedWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull MarkShipmentArrivedRequest markShipmentArrivedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = markShipmentArrivedRequestBuilder(shipmentId, markShipmentArrivedRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("markShipmentArrived", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Shipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Shipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Shipment>() {});
        

        return new ApiResponse<Shipment>(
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

  private HttpRequest.Builder markShipmentArrivedRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull MarkShipmentArrivedRequest markShipmentArrivedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling markShipmentArrived");
    }
    // verify the required parameter 'markShipmentArrivedRequest' is set
    if (markShipmentArrivedRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'markShipmentArrivedRequest' when calling markShipmentArrived");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/arrival"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(markShipmentArrivedRequest);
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


  public static final class APIMarkShipmentArrivedRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private MarkShipmentArrivedRequest markShipmentArrivedRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIMarkShipmentArrivedRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.markShipmentArrivedRequest = builder.markShipmentArrivedRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public MarkShipmentArrivedRequest markShipmentArrivedRequest() {
      return markShipmentArrivedRequest;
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
      private MarkShipmentArrivedRequest markShipmentArrivedRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder markShipmentArrivedRequest(@jakarta.annotation.Nonnull MarkShipmentArrivedRequest markShipmentArrivedRequest) {
        this.markShipmentArrivedRequest = markShipmentArrivedRequest;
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
      public APIMarkShipmentArrivedRequest build() {
        return new APIMarkShipmentArrivedRequest(this);
      }
    }
  }

  /**
   * Mark a shipment as received at the warehouse
   * Use this when the user says the cargo has been received. The shipment&#39;s status becomes &#x60;in_warehouse&#x60;, as when an admin presses the button on the shipment page, and nothing here moves it back. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A shipment already in the warehouse answers the same and is not audited again; one still waiting for approval, or in error, is a 400 &#x60;cannot_mark_in_warehouse&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.in_warehouse&#x60;, made through the API.
   * @param apiRequest {@link APIMarkShipmentInWarehouseRequest}
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment markShipmentInWarehouse(APIMarkShipmentInWarehouseRequest apiRequest) throws ApiException {
    return markShipmentInWarehouse(apiRequest, null);
  }

  /**
   * Mark a shipment as received at the warehouse
   * Use this when the user says the cargo has been received. The shipment&#39;s status becomes &#x60;in_warehouse&#x60;, as when an admin presses the button on the shipment page, and nothing here moves it back. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A shipment already in the warehouse answers the same and is not audited again; one still waiting for approval, or in error, is a 400 &#x60;cannot_mark_in_warehouse&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.in_warehouse&#x60;, made through the API.
   * @param apiRequest {@link APIMarkShipmentInWarehouseRequest}
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment markShipmentInWarehouse(APIMarkShipmentInWarehouseRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return markShipmentInWarehouse(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Mark a shipment as received at the warehouse
   * Use this when the user says the cargo has been received. The shipment&#39;s status becomes &#x60;in_warehouse&#x60;, as when an admin presses the button on the shipment page, and nothing here moves it back. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A shipment already in the warehouse answers the same and is not audited again; one still waiting for approval, or in error, is a 400 &#x60;cannot_mark_in_warehouse&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.in_warehouse&#x60;, made through the API.
   * @param apiRequest {@link APIMarkShipmentInWarehouseRequest}
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> markShipmentInWarehouseWithHttpInfo(APIMarkShipmentInWarehouseRequest apiRequest) throws ApiException {
    return markShipmentInWarehouseWithHttpInfo(apiRequest, null);
  }

  /**
   * Mark a shipment as received at the warehouse
   * Use this when the user says the cargo has been received. The shipment&#39;s status becomes &#x60;in_warehouse&#x60;, as when an admin presses the button on the shipment page, and nothing here moves it back. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A shipment already in the warehouse answers the same and is not audited again; one still waiting for approval, or in error, is a 400 &#x60;cannot_mark_in_warehouse&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.in_warehouse&#x60;, made through the API.
   * @param apiRequest {@link APIMarkShipmentInWarehouseRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> markShipmentInWarehouseWithHttpInfo(APIMarkShipmentInWarehouseRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return markShipmentInWarehouseWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Mark a shipment as received at the warehouse
   * Use this when the user says the cargo has been received. The shipment&#39;s status becomes &#x60;in_warehouse&#x60;, as when an admin presses the button on the shipment page, and nothing here moves it back. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A shipment already in the warehouse answers the same and is not audited again; one still waiting for approval, or in error, is a 400 &#x60;cannot_mark_in_warehouse&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.in_warehouse&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment markShipmentInWarehouse(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return markShipmentInWarehouse(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Mark a shipment as received at the warehouse
   * Use this when the user says the cargo has been received. The shipment&#39;s status becomes &#x60;in_warehouse&#x60;, as when an admin presses the button on the shipment page, and nothing here moves it back. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A shipment already in the warehouse answers the same and is not audited again; one still waiting for approval, or in error, is a 400 &#x60;cannot_mark_in_warehouse&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.in_warehouse&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment markShipmentInWarehouse(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Shipment> localVarResponse = markShipmentInWarehouseWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Mark a shipment as received at the warehouse
   * Use this when the user says the cargo has been received. The shipment&#39;s status becomes &#x60;in_warehouse&#x60;, as when an admin presses the button on the shipment page, and nothing here moves it back. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A shipment already in the warehouse answers the same and is not audited again; one still waiting for approval, or in error, is a 400 &#x60;cannot_mark_in_warehouse&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.in_warehouse&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> markShipmentInWarehouseWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return markShipmentInWarehouseWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Mark a shipment as received at the warehouse
   * Use this when the user says the cargo has been received. The shipment&#39;s status becomes &#x60;in_warehouse&#x60;, as when an admin presses the button on the shipment page, and nothing here moves it back. Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. A shipment already in the warehouse answers the same and is not audited again; one still waiting for approval, or in error, is a 400 &#x60;cannot_mark_in_warehouse&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.in_warehouse&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> markShipmentInWarehouseWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = markShipmentInWarehouseRequestBuilder(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("markShipmentInWarehouse", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Shipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Shipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Shipment>() {});
        

        return new ApiResponse<Shipment>(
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

  private HttpRequest.Builder markShipmentInWarehouseRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling markShipmentInWarehouse");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling markShipmentInWarehouse");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/warehouse_arrival"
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


  public static final class APIMarkShipmentInWarehouseRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIMarkShipmentInWarehouseRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String shipmentId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIMarkShipmentInWarehouseRequest build() {
        return new APIMarkShipmentInWarehouseRequest(this);
      }
    }
  }

  /**
   * Record the day an LCL shipment&#39;s cargo was released at its CFS
   * Use this when the user says the forwarder released the cargo at the container freight station, with the date. Only an LCL shipment has one (a 400 &#x60;not_lcl&#x60;). The date is something that happened: no later than today and not more than two years back, or it is a 400 &#x60;invalid_date&#x60;. It is stored as a manual, actual event at the shipment&#39;s destination and replaces a date read from a forwarder&#39;s email or typed before; recording the date it already has, typed in, changes nothing and is not logged again. A date taken off with &#x60;remove_cfs_release&#x60; is not put back by a later email, only by a date typed here. Nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;shipment.cfs_released&#x60;, made through the API.
   * @param apiRequest {@link APIRecordCfsReleaseRequest}
   * @return CfsRelease
   * @throws ApiException if fails to make API call
   */
  public CfsRelease recordCfsRelease(APIRecordCfsReleaseRequest apiRequest) throws ApiException {
    return recordCfsRelease(apiRequest, null);
  }

  /**
   * Record the day an LCL shipment&#39;s cargo was released at its CFS
   * Use this when the user says the forwarder released the cargo at the container freight station, with the date. Only an LCL shipment has one (a 400 &#x60;not_lcl&#x60;). The date is something that happened: no later than today and not more than two years back, or it is a 400 &#x60;invalid_date&#x60;. It is stored as a manual, actual event at the shipment&#39;s destination and replaces a date read from a forwarder&#39;s email or typed before; recording the date it already has, typed in, changes nothing and is not logged again. A date taken off with &#x60;remove_cfs_release&#x60; is not put back by a later email, only by a date typed here. Nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;shipment.cfs_released&#x60;, made through the API.
   * @param apiRequest {@link APIRecordCfsReleaseRequest}
   * @param headers Optional headers to include in the request
   * @return CfsRelease
   * @throws ApiException if fails to make API call
   */
  public CfsRelease recordCfsRelease(APIRecordCfsReleaseRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    RecordCfsReleaseRequest recordCfsReleaseRequest = apiRequest.recordCfsReleaseRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return recordCfsRelease(shipmentId, recordCfsReleaseRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Record the day an LCL shipment&#39;s cargo was released at its CFS
   * Use this when the user says the forwarder released the cargo at the container freight station, with the date. Only an LCL shipment has one (a 400 &#x60;not_lcl&#x60;). The date is something that happened: no later than today and not more than two years back, or it is a 400 &#x60;invalid_date&#x60;. It is stored as a manual, actual event at the shipment&#39;s destination and replaces a date read from a forwarder&#39;s email or typed before; recording the date it already has, typed in, changes nothing and is not logged again. A date taken off with &#x60;remove_cfs_release&#x60; is not put back by a later email, only by a date typed here. Nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;shipment.cfs_released&#x60;, made through the API.
   * @param apiRequest {@link APIRecordCfsReleaseRequest}
   * @return ApiResponse&lt;CfsRelease&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CfsRelease> recordCfsReleaseWithHttpInfo(APIRecordCfsReleaseRequest apiRequest) throws ApiException {
    return recordCfsReleaseWithHttpInfo(apiRequest, null);
  }

  /**
   * Record the day an LCL shipment&#39;s cargo was released at its CFS
   * Use this when the user says the forwarder released the cargo at the container freight station, with the date. Only an LCL shipment has one (a 400 &#x60;not_lcl&#x60;). The date is something that happened: no later than today and not more than two years back, or it is a 400 &#x60;invalid_date&#x60;. It is stored as a manual, actual event at the shipment&#39;s destination and replaces a date read from a forwarder&#39;s email or typed before; recording the date it already has, typed in, changes nothing and is not logged again. A date taken off with &#x60;remove_cfs_release&#x60; is not put back by a later email, only by a date typed here. Nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;shipment.cfs_released&#x60;, made through the API.
   * @param apiRequest {@link APIRecordCfsReleaseRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CfsRelease&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CfsRelease> recordCfsReleaseWithHttpInfo(APIRecordCfsReleaseRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    RecordCfsReleaseRequest recordCfsReleaseRequest = apiRequest.recordCfsReleaseRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return recordCfsReleaseWithHttpInfo(shipmentId, recordCfsReleaseRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Record the day an LCL shipment&#39;s cargo was released at its CFS
   * Use this when the user says the forwarder released the cargo at the container freight station, with the date. Only an LCL shipment has one (a 400 &#x60;not_lcl&#x60;). The date is something that happened: no later than today and not more than two years back, or it is a 400 &#x60;invalid_date&#x60;. It is stored as a manual, actual event at the shipment&#39;s destination and replaces a date read from a forwarder&#39;s email or typed before; recording the date it already has, typed in, changes nothing and is not logged again. A date taken off with &#x60;remove_cfs_release&#x60; is not put back by a later email, only by a date typed here. Nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;shipment.cfs_released&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param recordCfsReleaseRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return CfsRelease
   * @throws ApiException if fails to make API call
   */
  public CfsRelease recordCfsRelease(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordCfsReleaseRequest recordCfsReleaseRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return recordCfsRelease(shipmentId, recordCfsReleaseRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Record the day an LCL shipment&#39;s cargo was released at its CFS
   * Use this when the user says the forwarder released the cargo at the container freight station, with the date. Only an LCL shipment has one (a 400 &#x60;not_lcl&#x60;). The date is something that happened: no later than today and not more than two years back, or it is a 400 &#x60;invalid_date&#x60;. It is stored as a manual, actual event at the shipment&#39;s destination and replaces a date read from a forwarder&#39;s email or typed before; recording the date it already has, typed in, changes nothing and is not logged again. A date taken off with &#x60;remove_cfs_release&#x60; is not put back by a later email, only by a date typed here. Nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;shipment.cfs_released&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param recordCfsReleaseRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return CfsRelease
   * @throws ApiException if fails to make API call
   */
  public CfsRelease recordCfsRelease(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordCfsReleaseRequest recordCfsReleaseRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<CfsRelease> localVarResponse = recordCfsReleaseWithHttpInfo(shipmentId, recordCfsReleaseRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Record the day an LCL shipment&#39;s cargo was released at its CFS
   * Use this when the user says the forwarder released the cargo at the container freight station, with the date. Only an LCL shipment has one (a 400 &#x60;not_lcl&#x60;). The date is something that happened: no later than today and not more than two years back, or it is a 400 &#x60;invalid_date&#x60;. It is stored as a manual, actual event at the shipment&#39;s destination and replaces a date read from a forwarder&#39;s email or typed before; recording the date it already has, typed in, changes nothing and is not logged again. A date taken off with &#x60;remove_cfs_release&#x60; is not put back by a later email, only by a date typed here. Nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;shipment.cfs_released&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param recordCfsReleaseRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;CfsRelease&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CfsRelease> recordCfsReleaseWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordCfsReleaseRequest recordCfsReleaseRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return recordCfsReleaseWithHttpInfo(shipmentId, recordCfsReleaseRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Record the day an LCL shipment&#39;s cargo was released at its CFS
   * Use this when the user says the forwarder released the cargo at the container freight station, with the date. Only an LCL shipment has one (a 400 &#x60;not_lcl&#x60;). The date is something that happened: no later than today and not more than two years back, or it is a 400 &#x60;invalid_date&#x60;. It is stored as a manual, actual event at the shipment&#39;s destination and replaces a date read from a forwarder&#39;s email or typed before; recording the date it already has, typed in, changes nothing and is not logged again. A date taken off with &#x60;remove_cfs_release&#x60; is not put back by a later email, only by a date typed here. Nothing is sent. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;shipment.cfs_released&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param recordCfsReleaseRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CfsRelease&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CfsRelease> recordCfsReleaseWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordCfsReleaseRequest recordCfsReleaseRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = recordCfsReleaseRequestBuilder(shipmentId, recordCfsReleaseRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("recordCfsRelease", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<CfsRelease>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        CfsRelease responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<CfsRelease>() {});
        

        return new ApiResponse<CfsRelease>(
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

  private HttpRequest.Builder recordCfsReleaseRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordCfsReleaseRequest recordCfsReleaseRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling recordCfsRelease");
    }
    // verify the required parameter 'recordCfsReleaseRequest' is set
    if (recordCfsReleaseRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'recordCfsReleaseRequest' when calling recordCfsRelease");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/cfs_release"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(recordCfsReleaseRequest);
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


  public static final class APIRecordCfsReleaseRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private RecordCfsReleaseRequest recordCfsReleaseRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRecordCfsReleaseRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.recordCfsReleaseRequest = builder.recordCfsReleaseRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public RecordCfsReleaseRequest recordCfsReleaseRequest() {
      return recordCfsReleaseRequest;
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
      private RecordCfsReleaseRequest recordCfsReleaseRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder recordCfsReleaseRequest(@jakarta.annotation.Nonnull RecordCfsReleaseRequest recordCfsReleaseRequest) {
        this.recordCfsReleaseRequest = recordCfsReleaseRequest;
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
      public APIRecordCfsReleaseRequest build() {
        return new APIRecordCfsReleaseRequest(this);
      }
    }
  }

  /**
   * Record that the ERP imported a shipment
   * Use this when an ERP integration has imported a shipment, to mark it exported as downloading the ERP file does in the app (the format shows as \&quot;API (ERP integration)\&quot;). Only a shipment that is &#x60;ready&#x60; or &#x60;changed_since_export&#x60; is recorded; one that is already &#x60;exported&#x60; is the same answer and records nothing, so a retry is safe. A shipment that still needs review is a 400 &#x60;erp_not_ready&#x60;, the message names what holds it back. When that is lines without article numbers, it also names the first of them by its &#x60;packing_line_id&#x60;, container, pallet and line, and how to fix it: map the line&#39;s article with &#x60;map_packing_line_article&#x60; (or, in an ERP sandbox, run the &#x60;sub_article_mapping&#x60; simulation). One that is &#x60;erp_failed&#x60; is recorded too when nothing else holds it back, and its open import errors are resolved as &#x60;imported&#x60;: the import went through after all. &#x60;figures_version&#x60; is required: the one &#x60;get_erp_consignment&#x60; gave with the figures the ERP imported (missing, a 400 &#x60;figures_version_required&#x60;). Trackberry records those figures as what the ERP holds. When they are still the shipment&#39;s, it becomes &#x60;exported&#x60; as described above. When they changed between the read and this call, the import is recorded all the same, since the ERP has its record, but the shipment is &#x60;changed_since_export&#x60; and &#x60;changes_since_export&#x60; lists what changed since the ERP&#39;s read: read the consignment again, apply the changes and record the export again with the new version. Sending that same older version again is the same answer. A version that &#x60;get_erp_consignment&#x60; never gave for this shipment, or last gave more than 30 days ago, is a 400 &#x60;unknown_figures_version&#x60; and nothing is recorded. The optional &#x60;erp_reference&#x60; is the ERP&#39;s own reference for the shipment; it is set as &#x60;PATCH /shipments/{id}&#x60; would, with its own audit entry, and a missing key leaves the reference alone. With &#x60;reservation_id&#x60;, your reservation of the shipment (&#x60;reserve_shipment_for_erp&#x60;) ends as &#x60;exported&#x60;; without it, or with one that is not open, no reservation changes and the import is recorded all the same. &#x60;reservation&#x60; in the answer is the one still open: when it is not yours, somebody else is entering the shipment too. Any member who can write may record it. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_exported&#x60;, made through the API. Editing a shipment never marks it exported: only this does. Unlike the file downloads, it does not require a packing list or invoice lines.
   * @param apiRequest {@link APIRecordErpExportRequest}
   * @return ErpExport
   * @throws ApiException if fails to make API call
   */
  public ErpExport recordErpExport(APIRecordErpExportRequest apiRequest) throws ApiException {
    return recordErpExport(apiRequest, null);
  }

  /**
   * Record that the ERP imported a shipment
   * Use this when an ERP integration has imported a shipment, to mark it exported as downloading the ERP file does in the app (the format shows as \&quot;API (ERP integration)\&quot;). Only a shipment that is &#x60;ready&#x60; or &#x60;changed_since_export&#x60; is recorded; one that is already &#x60;exported&#x60; is the same answer and records nothing, so a retry is safe. A shipment that still needs review is a 400 &#x60;erp_not_ready&#x60;, the message names what holds it back. When that is lines without article numbers, it also names the first of them by its &#x60;packing_line_id&#x60;, container, pallet and line, and how to fix it: map the line&#39;s article with &#x60;map_packing_line_article&#x60; (or, in an ERP sandbox, run the &#x60;sub_article_mapping&#x60; simulation). One that is &#x60;erp_failed&#x60; is recorded too when nothing else holds it back, and its open import errors are resolved as &#x60;imported&#x60;: the import went through after all. &#x60;figures_version&#x60; is required: the one &#x60;get_erp_consignment&#x60; gave with the figures the ERP imported (missing, a 400 &#x60;figures_version_required&#x60;). Trackberry records those figures as what the ERP holds. When they are still the shipment&#39;s, it becomes &#x60;exported&#x60; as described above. When they changed between the read and this call, the import is recorded all the same, since the ERP has its record, but the shipment is &#x60;changed_since_export&#x60; and &#x60;changes_since_export&#x60; lists what changed since the ERP&#39;s read: read the consignment again, apply the changes and record the export again with the new version. Sending that same older version again is the same answer. A version that &#x60;get_erp_consignment&#x60; never gave for this shipment, or last gave more than 30 days ago, is a 400 &#x60;unknown_figures_version&#x60; and nothing is recorded. The optional &#x60;erp_reference&#x60; is the ERP&#39;s own reference for the shipment; it is set as &#x60;PATCH /shipments/{id}&#x60; would, with its own audit entry, and a missing key leaves the reference alone. With &#x60;reservation_id&#x60;, your reservation of the shipment (&#x60;reserve_shipment_for_erp&#x60;) ends as &#x60;exported&#x60;; without it, or with one that is not open, no reservation changes and the import is recorded all the same. &#x60;reservation&#x60; in the answer is the one still open: when it is not yours, somebody else is entering the shipment too. Any member who can write may record it. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_exported&#x60;, made through the API. Editing a shipment never marks it exported: only this does. Unlike the file downloads, it does not require a packing list or invoice lines.
   * @param apiRequest {@link APIRecordErpExportRequest}
   * @param headers Optional headers to include in the request
   * @return ErpExport
   * @throws ApiException if fails to make API call
   */
  public ErpExport recordErpExport(APIRecordErpExportRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    RecordErpExportRequest recordErpExportRequest = apiRequest.recordErpExportRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return recordErpExport(shipmentId, recordErpExportRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Record that the ERP imported a shipment
   * Use this when an ERP integration has imported a shipment, to mark it exported as downloading the ERP file does in the app (the format shows as \&quot;API (ERP integration)\&quot;). Only a shipment that is &#x60;ready&#x60; or &#x60;changed_since_export&#x60; is recorded; one that is already &#x60;exported&#x60; is the same answer and records nothing, so a retry is safe. A shipment that still needs review is a 400 &#x60;erp_not_ready&#x60;, the message names what holds it back. When that is lines without article numbers, it also names the first of them by its &#x60;packing_line_id&#x60;, container, pallet and line, and how to fix it: map the line&#39;s article with &#x60;map_packing_line_article&#x60; (or, in an ERP sandbox, run the &#x60;sub_article_mapping&#x60; simulation). One that is &#x60;erp_failed&#x60; is recorded too when nothing else holds it back, and its open import errors are resolved as &#x60;imported&#x60;: the import went through after all. &#x60;figures_version&#x60; is required: the one &#x60;get_erp_consignment&#x60; gave with the figures the ERP imported (missing, a 400 &#x60;figures_version_required&#x60;). Trackberry records those figures as what the ERP holds. When they are still the shipment&#39;s, it becomes &#x60;exported&#x60; as described above. When they changed between the read and this call, the import is recorded all the same, since the ERP has its record, but the shipment is &#x60;changed_since_export&#x60; and &#x60;changes_since_export&#x60; lists what changed since the ERP&#39;s read: read the consignment again, apply the changes and record the export again with the new version. Sending that same older version again is the same answer. A version that &#x60;get_erp_consignment&#x60; never gave for this shipment, or last gave more than 30 days ago, is a 400 &#x60;unknown_figures_version&#x60; and nothing is recorded. The optional &#x60;erp_reference&#x60; is the ERP&#39;s own reference for the shipment; it is set as &#x60;PATCH /shipments/{id}&#x60; would, with its own audit entry, and a missing key leaves the reference alone. With &#x60;reservation_id&#x60;, your reservation of the shipment (&#x60;reserve_shipment_for_erp&#x60;) ends as &#x60;exported&#x60;; without it, or with one that is not open, no reservation changes and the import is recorded all the same. &#x60;reservation&#x60; in the answer is the one still open: when it is not yours, somebody else is entering the shipment too. Any member who can write may record it. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_exported&#x60;, made through the API. Editing a shipment never marks it exported: only this does. Unlike the file downloads, it does not require a packing list or invoice lines.
   * @param apiRequest {@link APIRecordErpExportRequest}
   * @return ApiResponse&lt;ErpExport&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpExport> recordErpExportWithHttpInfo(APIRecordErpExportRequest apiRequest) throws ApiException {
    return recordErpExportWithHttpInfo(apiRequest, null);
  }

  /**
   * Record that the ERP imported a shipment
   * Use this when an ERP integration has imported a shipment, to mark it exported as downloading the ERP file does in the app (the format shows as \&quot;API (ERP integration)\&quot;). Only a shipment that is &#x60;ready&#x60; or &#x60;changed_since_export&#x60; is recorded; one that is already &#x60;exported&#x60; is the same answer and records nothing, so a retry is safe. A shipment that still needs review is a 400 &#x60;erp_not_ready&#x60;, the message names what holds it back. When that is lines without article numbers, it also names the first of them by its &#x60;packing_line_id&#x60;, container, pallet and line, and how to fix it: map the line&#39;s article with &#x60;map_packing_line_article&#x60; (or, in an ERP sandbox, run the &#x60;sub_article_mapping&#x60; simulation). One that is &#x60;erp_failed&#x60; is recorded too when nothing else holds it back, and its open import errors are resolved as &#x60;imported&#x60;: the import went through after all. &#x60;figures_version&#x60; is required: the one &#x60;get_erp_consignment&#x60; gave with the figures the ERP imported (missing, a 400 &#x60;figures_version_required&#x60;). Trackberry records those figures as what the ERP holds. When they are still the shipment&#39;s, it becomes &#x60;exported&#x60; as described above. When they changed between the read and this call, the import is recorded all the same, since the ERP has its record, but the shipment is &#x60;changed_since_export&#x60; and &#x60;changes_since_export&#x60; lists what changed since the ERP&#39;s read: read the consignment again, apply the changes and record the export again with the new version. Sending that same older version again is the same answer. A version that &#x60;get_erp_consignment&#x60; never gave for this shipment, or last gave more than 30 days ago, is a 400 &#x60;unknown_figures_version&#x60; and nothing is recorded. The optional &#x60;erp_reference&#x60; is the ERP&#39;s own reference for the shipment; it is set as &#x60;PATCH /shipments/{id}&#x60; would, with its own audit entry, and a missing key leaves the reference alone. With &#x60;reservation_id&#x60;, your reservation of the shipment (&#x60;reserve_shipment_for_erp&#x60;) ends as &#x60;exported&#x60;; without it, or with one that is not open, no reservation changes and the import is recorded all the same. &#x60;reservation&#x60; in the answer is the one still open: when it is not yours, somebody else is entering the shipment too. Any member who can write may record it. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_exported&#x60;, made through the API. Editing a shipment never marks it exported: only this does. Unlike the file downloads, it does not require a packing list or invoice lines.
   * @param apiRequest {@link APIRecordErpExportRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpExport&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpExport> recordErpExportWithHttpInfo(APIRecordErpExportRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    RecordErpExportRequest recordErpExportRequest = apiRequest.recordErpExportRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return recordErpExportWithHttpInfo(shipmentId, recordErpExportRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Record that the ERP imported a shipment
   * Use this when an ERP integration has imported a shipment, to mark it exported as downloading the ERP file does in the app (the format shows as \&quot;API (ERP integration)\&quot;). Only a shipment that is &#x60;ready&#x60; or &#x60;changed_since_export&#x60; is recorded; one that is already &#x60;exported&#x60; is the same answer and records nothing, so a retry is safe. A shipment that still needs review is a 400 &#x60;erp_not_ready&#x60;, the message names what holds it back. When that is lines without article numbers, it also names the first of them by its &#x60;packing_line_id&#x60;, container, pallet and line, and how to fix it: map the line&#39;s article with &#x60;map_packing_line_article&#x60; (or, in an ERP sandbox, run the &#x60;sub_article_mapping&#x60; simulation). One that is &#x60;erp_failed&#x60; is recorded too when nothing else holds it back, and its open import errors are resolved as &#x60;imported&#x60;: the import went through after all. &#x60;figures_version&#x60; is required: the one &#x60;get_erp_consignment&#x60; gave with the figures the ERP imported (missing, a 400 &#x60;figures_version_required&#x60;). Trackberry records those figures as what the ERP holds. When they are still the shipment&#39;s, it becomes &#x60;exported&#x60; as described above. When they changed between the read and this call, the import is recorded all the same, since the ERP has its record, but the shipment is &#x60;changed_since_export&#x60; and &#x60;changes_since_export&#x60; lists what changed since the ERP&#39;s read: read the consignment again, apply the changes and record the export again with the new version. Sending that same older version again is the same answer. A version that &#x60;get_erp_consignment&#x60; never gave for this shipment, or last gave more than 30 days ago, is a 400 &#x60;unknown_figures_version&#x60; and nothing is recorded. The optional &#x60;erp_reference&#x60; is the ERP&#39;s own reference for the shipment; it is set as &#x60;PATCH /shipments/{id}&#x60; would, with its own audit entry, and a missing key leaves the reference alone. With &#x60;reservation_id&#x60;, your reservation of the shipment (&#x60;reserve_shipment_for_erp&#x60;) ends as &#x60;exported&#x60;; without it, or with one that is not open, no reservation changes and the import is recorded all the same. &#x60;reservation&#x60; in the answer is the one still open: when it is not yours, somebody else is entering the shipment too. Any member who can write may record it. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_exported&#x60;, made through the API. Editing a shipment never marks it exported: only this does. Unlike the file downloads, it does not require a packing list or invoice lines.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param recordErpExportRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpExport
   * @throws ApiException if fails to make API call
   */
  public ErpExport recordErpExport(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordErpExportRequest recordErpExportRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return recordErpExport(shipmentId, recordErpExportRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Record that the ERP imported a shipment
   * Use this when an ERP integration has imported a shipment, to mark it exported as downloading the ERP file does in the app (the format shows as \&quot;API (ERP integration)\&quot;). Only a shipment that is &#x60;ready&#x60; or &#x60;changed_since_export&#x60; is recorded; one that is already &#x60;exported&#x60; is the same answer and records nothing, so a retry is safe. A shipment that still needs review is a 400 &#x60;erp_not_ready&#x60;, the message names what holds it back. When that is lines without article numbers, it also names the first of them by its &#x60;packing_line_id&#x60;, container, pallet and line, and how to fix it: map the line&#39;s article with &#x60;map_packing_line_article&#x60; (or, in an ERP sandbox, run the &#x60;sub_article_mapping&#x60; simulation). One that is &#x60;erp_failed&#x60; is recorded too when nothing else holds it back, and its open import errors are resolved as &#x60;imported&#x60;: the import went through after all. &#x60;figures_version&#x60; is required: the one &#x60;get_erp_consignment&#x60; gave with the figures the ERP imported (missing, a 400 &#x60;figures_version_required&#x60;). Trackberry records those figures as what the ERP holds. When they are still the shipment&#39;s, it becomes &#x60;exported&#x60; as described above. When they changed between the read and this call, the import is recorded all the same, since the ERP has its record, but the shipment is &#x60;changed_since_export&#x60; and &#x60;changes_since_export&#x60; lists what changed since the ERP&#39;s read: read the consignment again, apply the changes and record the export again with the new version. Sending that same older version again is the same answer. A version that &#x60;get_erp_consignment&#x60; never gave for this shipment, or last gave more than 30 days ago, is a 400 &#x60;unknown_figures_version&#x60; and nothing is recorded. The optional &#x60;erp_reference&#x60; is the ERP&#39;s own reference for the shipment; it is set as &#x60;PATCH /shipments/{id}&#x60; would, with its own audit entry, and a missing key leaves the reference alone. With &#x60;reservation_id&#x60;, your reservation of the shipment (&#x60;reserve_shipment_for_erp&#x60;) ends as &#x60;exported&#x60;; without it, or with one that is not open, no reservation changes and the import is recorded all the same. &#x60;reservation&#x60; in the answer is the one still open: when it is not yours, somebody else is entering the shipment too. Any member who can write may record it. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_exported&#x60;, made through the API. Editing a shipment never marks it exported: only this does. Unlike the file downloads, it does not require a packing list or invoice lines.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param recordErpExportRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpExport
   * @throws ApiException if fails to make API call
   */
  public ErpExport recordErpExport(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordErpExportRequest recordErpExportRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpExport> localVarResponse = recordErpExportWithHttpInfo(shipmentId, recordErpExportRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Record that the ERP imported a shipment
   * Use this when an ERP integration has imported a shipment, to mark it exported as downloading the ERP file does in the app (the format shows as \&quot;API (ERP integration)\&quot;). Only a shipment that is &#x60;ready&#x60; or &#x60;changed_since_export&#x60; is recorded; one that is already &#x60;exported&#x60; is the same answer and records nothing, so a retry is safe. A shipment that still needs review is a 400 &#x60;erp_not_ready&#x60;, the message names what holds it back. When that is lines without article numbers, it also names the first of them by its &#x60;packing_line_id&#x60;, container, pallet and line, and how to fix it: map the line&#39;s article with &#x60;map_packing_line_article&#x60; (or, in an ERP sandbox, run the &#x60;sub_article_mapping&#x60; simulation). One that is &#x60;erp_failed&#x60; is recorded too when nothing else holds it back, and its open import errors are resolved as &#x60;imported&#x60;: the import went through after all. &#x60;figures_version&#x60; is required: the one &#x60;get_erp_consignment&#x60; gave with the figures the ERP imported (missing, a 400 &#x60;figures_version_required&#x60;). Trackberry records those figures as what the ERP holds. When they are still the shipment&#39;s, it becomes &#x60;exported&#x60; as described above. When they changed between the read and this call, the import is recorded all the same, since the ERP has its record, but the shipment is &#x60;changed_since_export&#x60; and &#x60;changes_since_export&#x60; lists what changed since the ERP&#39;s read: read the consignment again, apply the changes and record the export again with the new version. Sending that same older version again is the same answer. A version that &#x60;get_erp_consignment&#x60; never gave for this shipment, or last gave more than 30 days ago, is a 400 &#x60;unknown_figures_version&#x60; and nothing is recorded. The optional &#x60;erp_reference&#x60; is the ERP&#39;s own reference for the shipment; it is set as &#x60;PATCH /shipments/{id}&#x60; would, with its own audit entry, and a missing key leaves the reference alone. With &#x60;reservation_id&#x60;, your reservation of the shipment (&#x60;reserve_shipment_for_erp&#x60;) ends as &#x60;exported&#x60;; without it, or with one that is not open, no reservation changes and the import is recorded all the same. &#x60;reservation&#x60; in the answer is the one still open: when it is not yours, somebody else is entering the shipment too. Any member who can write may record it. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_exported&#x60;, made through the API. Editing a shipment never marks it exported: only this does. Unlike the file downloads, it does not require a packing list or invoice lines.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param recordErpExportRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpExport&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpExport> recordErpExportWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordErpExportRequest recordErpExportRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return recordErpExportWithHttpInfo(shipmentId, recordErpExportRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Record that the ERP imported a shipment
   * Use this when an ERP integration has imported a shipment, to mark it exported as downloading the ERP file does in the app (the format shows as \&quot;API (ERP integration)\&quot;). Only a shipment that is &#x60;ready&#x60; or &#x60;changed_since_export&#x60; is recorded; one that is already &#x60;exported&#x60; is the same answer and records nothing, so a retry is safe. A shipment that still needs review is a 400 &#x60;erp_not_ready&#x60;, the message names what holds it back. When that is lines without article numbers, it also names the first of them by its &#x60;packing_line_id&#x60;, container, pallet and line, and how to fix it: map the line&#39;s article with &#x60;map_packing_line_article&#x60; (or, in an ERP sandbox, run the &#x60;sub_article_mapping&#x60; simulation). One that is &#x60;erp_failed&#x60; is recorded too when nothing else holds it back, and its open import errors are resolved as &#x60;imported&#x60;: the import went through after all. &#x60;figures_version&#x60; is required: the one &#x60;get_erp_consignment&#x60; gave with the figures the ERP imported (missing, a 400 &#x60;figures_version_required&#x60;). Trackberry records those figures as what the ERP holds. When they are still the shipment&#39;s, it becomes &#x60;exported&#x60; as described above. When they changed between the read and this call, the import is recorded all the same, since the ERP has its record, but the shipment is &#x60;changed_since_export&#x60; and &#x60;changes_since_export&#x60; lists what changed since the ERP&#39;s read: read the consignment again, apply the changes and record the export again with the new version. Sending that same older version again is the same answer. A version that &#x60;get_erp_consignment&#x60; never gave for this shipment, or last gave more than 30 days ago, is a 400 &#x60;unknown_figures_version&#x60; and nothing is recorded. The optional &#x60;erp_reference&#x60; is the ERP&#39;s own reference for the shipment; it is set as &#x60;PATCH /shipments/{id}&#x60; would, with its own audit entry, and a missing key leaves the reference alone. With &#x60;reservation_id&#x60;, your reservation of the shipment (&#x60;reserve_shipment_for_erp&#x60;) ends as &#x60;exported&#x60;; without it, or with one that is not open, no reservation changes and the import is recorded all the same. &#x60;reservation&#x60; in the answer is the one still open: when it is not yours, somebody else is entering the shipment too. Any member who can write may record it. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_exported&#x60;, made through the API. Editing a shipment never marks it exported: only this does. Unlike the file downloads, it does not require a packing list or invoice lines.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param recordErpExportRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpExport&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpExport> recordErpExportWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordErpExportRequest recordErpExportRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = recordErpExportRequestBuilder(shipmentId, recordErpExportRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("recordErpExport", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpExport>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpExport responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpExport>() {});
        

        return new ApiResponse<ErpExport>(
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

  private HttpRequest.Builder recordErpExportRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull RecordErpExportRequest recordErpExportRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling recordErpExport");
    }
    // verify the required parameter 'recordErpExportRequest' is set
    if (recordErpExportRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'recordErpExportRequest' when calling recordErpExport");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_export"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(recordErpExportRequest);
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


  public static final class APIRecordErpExportRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private RecordErpExportRequest recordErpExportRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRecordErpExportRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.recordErpExportRequest = builder.recordErpExportRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public RecordErpExportRequest recordErpExportRequest() {
      return recordErpExportRequest;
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
      private RecordErpExportRequest recordErpExportRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder recordErpExportRequest(@jakarta.annotation.Nonnull RecordErpExportRequest recordErpExportRequest) {
        this.recordErpExportRequest = recordErpExportRequest;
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
      public APIRecordErpExportRequest build() {
        return new APIRecordErpExportRequest(this);
      }
    }
  }

  /**
   * Ask for fresh tracking on a shipment
   * Use this when the user wants the latest carrier information now, as the Check now button does. It queues the refresh and answers at once; read the shipment again shortly after. Each refresh costs a request to the tracking service, so a shipment is refreshed at most once every 5 minutes, whoever asks, and one that was tracked in the last 5 minutes by the regular sweep counts too: inside that window the answer is a 429 &#x60;refresh_too_soon&#x60; with &#x60;Retry-After&#x60;. A shipment with no transport reference, or that has arrived, is a 400 &#x60;not_trackable&#x60;, unless its ship is followed over AIS: the refresh then reads the ship&#39;s latest position, with or without a carrier to ask. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param apiRequest {@link APIRefreshShipmentTrackingRequest}
   * @return TrackingRefresh
   * @throws ApiException if fails to make API call
   */
  public TrackingRefresh refreshShipmentTracking(APIRefreshShipmentTrackingRequest apiRequest) throws ApiException {
    return refreshShipmentTracking(apiRequest, null);
  }

  /**
   * Ask for fresh tracking on a shipment
   * Use this when the user wants the latest carrier information now, as the Check now button does. It queues the refresh and answers at once; read the shipment again shortly after. Each refresh costs a request to the tracking service, so a shipment is refreshed at most once every 5 minutes, whoever asks, and one that was tracked in the last 5 minutes by the regular sweep counts too: inside that window the answer is a 429 &#x60;refresh_too_soon&#x60; with &#x60;Retry-After&#x60;. A shipment with no transport reference, or that has arrived, is a 400 &#x60;not_trackable&#x60;, unless its ship is followed over AIS: the refresh then reads the ship&#39;s latest position, with or without a carrier to ask. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param apiRequest {@link APIRefreshShipmentTrackingRequest}
   * @param headers Optional headers to include in the request
   * @return TrackingRefresh
   * @throws ApiException if fails to make API call
   */
  public TrackingRefresh refreshShipmentTracking(APIRefreshShipmentTrackingRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return refreshShipmentTracking(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Ask for fresh tracking on a shipment
   * Use this when the user wants the latest carrier information now, as the Check now button does. It queues the refresh and answers at once; read the shipment again shortly after. Each refresh costs a request to the tracking service, so a shipment is refreshed at most once every 5 minutes, whoever asks, and one that was tracked in the last 5 minutes by the regular sweep counts too: inside that window the answer is a 429 &#x60;refresh_too_soon&#x60; with &#x60;Retry-After&#x60;. A shipment with no transport reference, or that has arrived, is a 400 &#x60;not_trackable&#x60;, unless its ship is followed over AIS: the refresh then reads the ship&#39;s latest position, with or without a carrier to ask. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param apiRequest {@link APIRefreshShipmentTrackingRequest}
   * @return ApiResponse&lt;TrackingRefresh&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<TrackingRefresh> refreshShipmentTrackingWithHttpInfo(APIRefreshShipmentTrackingRequest apiRequest) throws ApiException {
    return refreshShipmentTrackingWithHttpInfo(apiRequest, null);
  }

  /**
   * Ask for fresh tracking on a shipment
   * Use this when the user wants the latest carrier information now, as the Check now button does. It queues the refresh and answers at once; read the shipment again shortly after. Each refresh costs a request to the tracking service, so a shipment is refreshed at most once every 5 minutes, whoever asks, and one that was tracked in the last 5 minutes by the regular sweep counts too: inside that window the answer is a 429 &#x60;refresh_too_soon&#x60; with &#x60;Retry-After&#x60;. A shipment with no transport reference, or that has arrived, is a 400 &#x60;not_trackable&#x60;, unless its ship is followed over AIS: the refresh then reads the ship&#39;s latest position, with or without a carrier to ask. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param apiRequest {@link APIRefreshShipmentTrackingRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;TrackingRefresh&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<TrackingRefresh> refreshShipmentTrackingWithHttpInfo(APIRefreshShipmentTrackingRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return refreshShipmentTrackingWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Ask for fresh tracking on a shipment
   * Use this when the user wants the latest carrier information now, as the Check now button does. It queues the refresh and answers at once; read the shipment again shortly after. Each refresh costs a request to the tracking service, so a shipment is refreshed at most once every 5 minutes, whoever asks, and one that was tracked in the last 5 minutes by the regular sweep counts too: inside that window the answer is a 429 &#x60;refresh_too_soon&#x60; with &#x60;Retry-After&#x60;. A shipment with no transport reference, or that has arrived, is a 400 &#x60;not_trackable&#x60;, unless its ship is followed over AIS: the refresh then reads the ship&#39;s latest position, with or without a carrier to ask. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return TrackingRefresh
   * @throws ApiException if fails to make API call
   */
  public TrackingRefresh refreshShipmentTracking(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return refreshShipmentTracking(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Ask for fresh tracking on a shipment
   * Use this when the user wants the latest carrier information now, as the Check now button does. It queues the refresh and answers at once; read the shipment again shortly after. Each refresh costs a request to the tracking service, so a shipment is refreshed at most once every 5 minutes, whoever asks, and one that was tracked in the last 5 minutes by the regular sweep counts too: inside that window the answer is a 429 &#x60;refresh_too_soon&#x60; with &#x60;Retry-After&#x60;. A shipment with no transport reference, or that has arrived, is a 400 &#x60;not_trackable&#x60;, unless its ship is followed over AIS: the refresh then reads the ship&#39;s latest position, with or without a carrier to ask. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return TrackingRefresh
   * @throws ApiException if fails to make API call
   */
  public TrackingRefresh refreshShipmentTracking(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<TrackingRefresh> localVarResponse = refreshShipmentTrackingWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Ask for fresh tracking on a shipment
   * Use this when the user wants the latest carrier information now, as the Check now button does. It queues the refresh and answers at once; read the shipment again shortly after. Each refresh costs a request to the tracking service, so a shipment is refreshed at most once every 5 minutes, whoever asks, and one that was tracked in the last 5 minutes by the regular sweep counts too: inside that window the answer is a 429 &#x60;refresh_too_soon&#x60; with &#x60;Retry-After&#x60;. A shipment with no transport reference, or that has arrived, is a 400 &#x60;not_trackable&#x60;, unless its ship is followed over AIS: the refresh then reads the ship&#39;s latest position, with or without a carrier to ask. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;TrackingRefresh&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<TrackingRefresh> refreshShipmentTrackingWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return refreshShipmentTrackingWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Ask for fresh tracking on a shipment
   * Use this when the user wants the latest carrier information now, as the Check now button does. It queues the refresh and answers at once; read the shipment again shortly after. Each refresh costs a request to the tracking service, so a shipment is refreshed at most once every 5 minutes, whoever asks, and one that was tracked in the last 5 minutes by the regular sweep counts too: inside that window the answer is a 429 &#x60;refresh_too_soon&#x60; with &#x60;Retry-After&#x60;. A shipment with no transport reference, or that has arrived, is a 400 &#x60;not_trackable&#x60;, unless its ship is followed over AIS: the refresh then reads the ship&#39;s latest position, with or without a carrier to ask. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;TrackingRefresh&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<TrackingRefresh> refreshShipmentTrackingWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = refreshShipmentTrackingRequestBuilder(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("refreshShipmentTracking", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<TrackingRefresh>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        TrackingRefresh responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<TrackingRefresh>() {});
        

        return new ApiResponse<TrackingRefresh>(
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

  private HttpRequest.Builder refreshShipmentTrackingRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling refreshShipmentTracking");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling refreshShipmentTracking");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/tracking_refreshes"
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


  public static final class APIRefreshShipmentTrackingRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRefreshShipmentTrackingRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String shipmentId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIRefreshShipmentTrackingRequest build() {
        return new APIRefreshShipmentTrackingRequest(this);
      }
    }
  }

  /**
   * Release a shipment that was set aside for the ERP
   * Use this when a shipment you reserved is not in the ERP and will not be entered now: the person cancelled, or the ERP refused it. Another caller can then reserve it. Do not use it when the ERP may have saved the record: look first, since releasing lets the shipment be entered again. After &#x60;record_erp_export&#x60; there is nothing to release. Safe to repeat: a reservation already released is the same answer, and one somebody else took since is not touched. Any member who can write may release any reservation of the shipment. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reservation_released&#x60;.
   * @param apiRequest {@link APIReleaseErpReservationRequest}
   * @return ErpReservation
   * @throws ApiException if fails to make API call
   */
  public ErpReservation releaseErpReservation(APIReleaseErpReservationRequest apiRequest) throws ApiException {
    return releaseErpReservation(apiRequest, null);
  }

  /**
   * Release a shipment that was set aside for the ERP
   * Use this when a shipment you reserved is not in the ERP and will not be entered now: the person cancelled, or the ERP refused it. Another caller can then reserve it. Do not use it when the ERP may have saved the record: look first, since releasing lets the shipment be entered again. After &#x60;record_erp_export&#x60; there is nothing to release. Safe to repeat: a reservation already released is the same answer, and one somebody else took since is not touched. Any member who can write may release any reservation of the shipment. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reservation_released&#x60;.
   * @param apiRequest {@link APIReleaseErpReservationRequest}
   * @param headers Optional headers to include in the request
   * @return ErpReservation
   * @throws ApiException if fails to make API call
   */
  public ErpReservation releaseErpReservation(APIReleaseErpReservationRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    String reservationId = apiRequest.reservationId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return releaseErpReservation(shipmentId, reservationId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Release a shipment that was set aside for the ERP
   * Use this when a shipment you reserved is not in the ERP and will not be entered now: the person cancelled, or the ERP refused it. Another caller can then reserve it. Do not use it when the ERP may have saved the record: look first, since releasing lets the shipment be entered again. After &#x60;record_erp_export&#x60; there is nothing to release. Safe to repeat: a reservation already released is the same answer, and one somebody else took since is not touched. Any member who can write may release any reservation of the shipment. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reservation_released&#x60;.
   * @param apiRequest {@link APIReleaseErpReservationRequest}
   * @return ApiResponse&lt;ErpReservation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpReservation> releaseErpReservationWithHttpInfo(APIReleaseErpReservationRequest apiRequest) throws ApiException {
    return releaseErpReservationWithHttpInfo(apiRequest, null);
  }

  /**
   * Release a shipment that was set aside for the ERP
   * Use this when a shipment you reserved is not in the ERP and will not be entered now: the person cancelled, or the ERP refused it. Another caller can then reserve it. Do not use it when the ERP may have saved the record: look first, since releasing lets the shipment be entered again. After &#x60;record_erp_export&#x60; there is nothing to release. Safe to repeat: a reservation already released is the same answer, and one somebody else took since is not touched. Any member who can write may release any reservation of the shipment. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reservation_released&#x60;.
   * @param apiRequest {@link APIReleaseErpReservationRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpReservation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpReservation> releaseErpReservationWithHttpInfo(APIReleaseErpReservationRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String reservationId = apiRequest.reservationId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return releaseErpReservationWithHttpInfo(shipmentId, reservationId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Release a shipment that was set aside for the ERP
   * Use this when a shipment you reserved is not in the ERP and will not be entered now: the person cancelled, or the ERP refused it. Another caller can then reserve it. Do not use it when the ERP may have saved the record: look first, since releasing lets the shipment be entered again. After &#x60;record_erp_export&#x60; there is nothing to release. Safe to repeat: a reservation already released is the same answer, and one somebody else took since is not touched. Any member who can write may release any reservation of the shipment. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reservation_released&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reservationId The reservation&#39;s id (&#x60;erv_&#x60; prefix), as &#x60;reserve_shipment_for_erp&#x60; or &#x60;get_erp_consignment&#x60; gave it. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpReservation
   * @throws ApiException if fails to make API call
   */
  public ErpReservation releaseErpReservation(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String reservationId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return releaseErpReservation(shipmentId, reservationId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Release a shipment that was set aside for the ERP
   * Use this when a shipment you reserved is not in the ERP and will not be entered now: the person cancelled, or the ERP refused it. Another caller can then reserve it. Do not use it when the ERP may have saved the record: look first, since releasing lets the shipment be entered again. After &#x60;record_erp_export&#x60; there is nothing to release. Safe to repeat: a reservation already released is the same answer, and one somebody else took since is not touched. Any member who can write may release any reservation of the shipment. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reservation_released&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reservationId The reservation&#39;s id (&#x60;erv_&#x60; prefix), as &#x60;reserve_shipment_for_erp&#x60; or &#x60;get_erp_consignment&#x60; gave it. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpReservation
   * @throws ApiException if fails to make API call
   */
  public ErpReservation releaseErpReservation(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String reservationId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpReservation> localVarResponse = releaseErpReservationWithHttpInfo(shipmentId, reservationId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Release a shipment that was set aside for the ERP
   * Use this when a shipment you reserved is not in the ERP and will not be entered now: the person cancelled, or the ERP refused it. Another caller can then reserve it. Do not use it when the ERP may have saved the record: look first, since releasing lets the shipment be entered again. After &#x60;record_erp_export&#x60; there is nothing to release. Safe to repeat: a reservation already released is the same answer, and one somebody else took since is not touched. Any member who can write may release any reservation of the shipment. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reservation_released&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reservationId The reservation&#39;s id (&#x60;erv_&#x60; prefix), as &#x60;reserve_shipment_for_erp&#x60; or &#x60;get_erp_consignment&#x60; gave it. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpReservation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpReservation> releaseErpReservationWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String reservationId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return releaseErpReservationWithHttpInfo(shipmentId, reservationId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Release a shipment that was set aside for the ERP
   * Use this when a shipment you reserved is not in the ERP and will not be entered now: the person cancelled, or the ERP refused it. Another caller can then reserve it. Do not use it when the ERP may have saved the record: look first, since releasing lets the shipment be entered again. After &#x60;record_erp_export&#x60; there is nothing to release. Safe to repeat: a reservation already released is the same answer, and one somebody else took since is not touched. Any member who can write may release any reservation of the shipment. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reservation_released&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reservationId The reservation&#39;s id (&#x60;erv_&#x60; prefix), as &#x60;reserve_shipment_for_erp&#x60; or &#x60;get_erp_consignment&#x60; gave it. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpReservation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpReservation> releaseErpReservationWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String reservationId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = releaseErpReservationRequestBuilder(shipmentId, reservationId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("releaseErpReservation", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpReservation>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpReservation responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpReservation>() {});
        

        return new ApiResponse<ErpReservation>(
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

  private HttpRequest.Builder releaseErpReservationRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String reservationId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling releaseErpReservation");
    }
    // verify the required parameter 'reservationId' is set
    if (reservationId == null) {
      throw new ApiException(400, "Missing the required parameter 'reservationId' when calling releaseErpReservation");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_reservations/{reservation_id}"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()))
        .replace("{reservation_id}", ApiClient.urlEncode(reservationId.toString()));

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


  public static final class APIReleaseErpReservationRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private String reservationId; // The reservation&#39;s id (&#x60;erv_&#x60; prefix), as &#x60;reserve_shipment_for_erp&#x60; or &#x60;get_erp_consignment&#x60; gave it. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIReleaseErpReservationRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.reservationId = builder.reservationId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public String reservationId() {
      return reservationId;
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
      private String reservationId;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder reservationId(@jakarta.annotation.Nonnull String reservationId) {
        this.reservationId = reservationId;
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
      public APIReleaseErpReservationRequest build() {
        return new APIReleaseErpReservationRequest(this);
      }
    }
  }

  /**
   * Take the CFS release date off a shipment
   * Use this to undo &#x60;record_cfs_release&#x60;, or to remove a date read from an email that was wrong. It works even once the shipment is no longer LCL, so a release recorded while it was can go. A shipment with no release changes nothing. After a removal a later forwarder email does not put a date back: only one typed with &#x60;record_cfs_release&#x60; does. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;shipment.cfs_release_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveCfsReleaseRequest}
   * @return CfsRelease
   * @throws ApiException if fails to make API call
   */
  public CfsRelease removeCfsRelease(APIRemoveCfsReleaseRequest apiRequest) throws ApiException {
    return removeCfsRelease(apiRequest, null);
  }

  /**
   * Take the CFS release date off a shipment
   * Use this to undo &#x60;record_cfs_release&#x60;, or to remove a date read from an email that was wrong. It works even once the shipment is no longer LCL, so a release recorded while it was can go. A shipment with no release changes nothing. After a removal a later forwarder email does not put a date back: only one typed with &#x60;record_cfs_release&#x60; does. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;shipment.cfs_release_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveCfsReleaseRequest}
   * @param headers Optional headers to include in the request
   * @return CfsRelease
   * @throws ApiException if fails to make API call
   */
  public CfsRelease removeCfsRelease(APIRemoveCfsReleaseRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return removeCfsRelease(shipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Take the CFS release date off a shipment
   * Use this to undo &#x60;record_cfs_release&#x60;, or to remove a date read from an email that was wrong. It works even once the shipment is no longer LCL, so a release recorded while it was can go. A shipment with no release changes nothing. After a removal a later forwarder email does not put a date back: only one typed with &#x60;record_cfs_release&#x60; does. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;shipment.cfs_release_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveCfsReleaseRequest}
   * @return ApiResponse&lt;CfsRelease&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CfsRelease> removeCfsReleaseWithHttpInfo(APIRemoveCfsReleaseRequest apiRequest) throws ApiException {
    return removeCfsReleaseWithHttpInfo(apiRequest, null);
  }

  /**
   * Take the CFS release date off a shipment
   * Use this to undo &#x60;record_cfs_release&#x60;, or to remove a date read from an email that was wrong. It works even once the shipment is no longer LCL, so a release recorded while it was can go. A shipment with no release changes nothing. After a removal a later forwarder email does not put a date back: only one typed with &#x60;record_cfs_release&#x60; does. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;shipment.cfs_release_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveCfsReleaseRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CfsRelease&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CfsRelease> removeCfsReleaseWithHttpInfo(APIRemoveCfsReleaseRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return removeCfsReleaseWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Take the CFS release date off a shipment
   * Use this to undo &#x60;record_cfs_release&#x60;, or to remove a date read from an email that was wrong. It works even once the shipment is no longer LCL, so a release recorded while it was can go. A shipment with no release changes nothing. After a removal a later forwarder email does not put a date back: only one typed with &#x60;record_cfs_release&#x60; does. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;shipment.cfs_release_removed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return CfsRelease
   * @throws ApiException if fails to make API call
   */
  public CfsRelease removeCfsRelease(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return removeCfsRelease(shipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Take the CFS release date off a shipment
   * Use this to undo &#x60;record_cfs_release&#x60;, or to remove a date read from an email that was wrong. It works even once the shipment is no longer LCL, so a release recorded while it was can go. A shipment with no release changes nothing. After a removal a later forwarder email does not put a date back: only one typed with &#x60;record_cfs_release&#x60; does. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;shipment.cfs_release_removed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return CfsRelease
   * @throws ApiException if fails to make API call
   */
  public CfsRelease removeCfsRelease(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<CfsRelease> localVarResponse = removeCfsReleaseWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Take the CFS release date off a shipment
   * Use this to undo &#x60;record_cfs_release&#x60;, or to remove a date read from an email that was wrong. It works even once the shipment is no longer LCL, so a release recorded while it was can go. A shipment with no release changes nothing. After a removal a later forwarder email does not put a date back: only one typed with &#x60;record_cfs_release&#x60; does. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;shipment.cfs_release_removed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;CfsRelease&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CfsRelease> removeCfsReleaseWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return removeCfsReleaseWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Take the CFS release date off a shipment
   * Use this to undo &#x60;record_cfs_release&#x60;, or to remove a date read from an email that was wrong. It works even once the shipment is no longer LCL, so a release recorded while it was can go. A shipment with no release changes nothing. After a removal a later forwarder email does not put a date back: only one typed with &#x60;record_cfs_release&#x60; does. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may. Recorded in the audit log as &#x60;shipment.cfs_release_removed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CfsRelease&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CfsRelease> removeCfsReleaseWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = removeCfsReleaseRequestBuilder(shipmentId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("removeCfsRelease", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<CfsRelease>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        CfsRelease responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<CfsRelease>() {});
        

        return new ApiResponse<CfsRelease>(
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

  private HttpRequest.Builder removeCfsReleaseRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling removeCfsRelease");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/cfs_release"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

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


  public static final class APIRemoveCfsReleaseRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRemoveCfsReleaseRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIRemoveCfsReleaseRequest build() {
        return new APIRemoveCfsReleaseRequest(this);
      }
    }
  }

  /**
   * Take a label off a shipment
   * Use this to remove a label from a shipment, naming it by its id or by its name (URL-encoded), matched as in &#x60;add_shipment_label&#x60; (400 &#x60;ambiguous_label&#x60; when several fit). Idempotent: a shipment that does not carry the label answers the same and nothing is audited. The label stays in the organization&#39;s catalogue. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveShipmentLabelRequest}
   * @return ShipmentLabels
   * @throws ApiException if fails to make API call
   */
  public ShipmentLabels removeShipmentLabel(APIRemoveShipmentLabelRequest apiRequest) throws ApiException {
    return removeShipmentLabel(apiRequest, null);
  }

  /**
   * Take a label off a shipment
   * Use this to remove a label from a shipment, naming it by its id or by its name (URL-encoded), matched as in &#x60;add_shipment_label&#x60; (400 &#x60;ambiguous_label&#x60; when several fit). Idempotent: a shipment that does not carry the label answers the same and nothing is audited. The label stays in the organization&#39;s catalogue. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveShipmentLabelRequest}
   * @param headers Optional headers to include in the request
   * @return ShipmentLabels
   * @throws ApiException if fails to make API call
   */
  public ShipmentLabels removeShipmentLabel(APIRemoveShipmentLabelRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    String label = apiRequest.label();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return removeShipmentLabel(shipmentId, label, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Take a label off a shipment
   * Use this to remove a label from a shipment, naming it by its id or by its name (URL-encoded), matched as in &#x60;add_shipment_label&#x60; (400 &#x60;ambiguous_label&#x60; when several fit). Idempotent: a shipment that does not carry the label answers the same and nothing is audited. The label stays in the organization&#39;s catalogue. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveShipmentLabelRequest}
   * @return ApiResponse&lt;ShipmentLabels&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentLabels> removeShipmentLabelWithHttpInfo(APIRemoveShipmentLabelRequest apiRequest) throws ApiException {
    return removeShipmentLabelWithHttpInfo(apiRequest, null);
  }

  /**
   * Take a label off a shipment
   * Use this to remove a label from a shipment, naming it by its id or by its name (URL-encoded), matched as in &#x60;add_shipment_label&#x60; (400 &#x60;ambiguous_label&#x60; when several fit). Idempotent: a shipment that does not carry the label answers the same and nothing is audited. The label stays in the organization&#39;s catalogue. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveShipmentLabelRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentLabels&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentLabels> removeShipmentLabelWithHttpInfo(APIRemoveShipmentLabelRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String label = apiRequest.label();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return removeShipmentLabelWithHttpInfo(shipmentId, label, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Take a label off a shipment
   * Use this to remove a label from a shipment, naming it by its id or by its name (URL-encoded), matched as in &#x60;add_shipment_label&#x60; (400 &#x60;ambiguous_label&#x60; when several fit). Idempotent: a shipment that does not carry the label answers the same and nothing is audited. The label stays in the organization&#39;s catalogue. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_removed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param label The label&#39;s id (&#x60;lbl_&#x60; prefix) or its name, URL-encoded, such as &#x60;Urgent&#x60; or &#x60;Retail%20programme&#x60;. The name is matched as in &#x60;add_shipment_label&#x60;: case, emoji and punctuation do not matter. Several matches are a 400 &#x60;ambiguous_label&#x60;; anything that is not one of this organization&#39;s labels is a 404 listing its label names. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ShipmentLabels
   * @throws ApiException if fails to make API call
   */
  public ShipmentLabels removeShipmentLabel(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String label, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return removeShipmentLabel(shipmentId, label, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Take a label off a shipment
   * Use this to remove a label from a shipment, naming it by its id or by its name (URL-encoded), matched as in &#x60;add_shipment_label&#x60; (400 &#x60;ambiguous_label&#x60; when several fit). Idempotent: a shipment that does not carry the label answers the same and nothing is audited. The label stays in the organization&#39;s catalogue. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_removed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param label The label&#39;s id (&#x60;lbl_&#x60; prefix) or its name, URL-encoded, such as &#x60;Urgent&#x60; or &#x60;Retail%20programme&#x60;. The name is matched as in &#x60;add_shipment_label&#x60;: case, emoji and punctuation do not matter. Several matches are a 400 &#x60;ambiguous_label&#x60;; anything that is not one of this organization&#39;s labels is a 404 listing its label names. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ShipmentLabels
   * @throws ApiException if fails to make API call
   */
  public ShipmentLabels removeShipmentLabel(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String label, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ShipmentLabels> localVarResponse = removeShipmentLabelWithHttpInfo(shipmentId, label, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Take a label off a shipment
   * Use this to remove a label from a shipment, naming it by its id or by its name (URL-encoded), matched as in &#x60;add_shipment_label&#x60; (400 &#x60;ambiguous_label&#x60; when several fit). Idempotent: a shipment that does not carry the label answers the same and nothing is audited. The label stays in the organization&#39;s catalogue. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_removed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param label The label&#39;s id (&#x60;lbl_&#x60; prefix) or its name, URL-encoded, such as &#x60;Urgent&#x60; or &#x60;Retail%20programme&#x60;. The name is matched as in &#x60;add_shipment_label&#x60;: case, emoji and punctuation do not matter. Several matches are a 400 &#x60;ambiguous_label&#x60;; anything that is not one of this organization&#39;s labels is a 404 listing its label names. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ShipmentLabels&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentLabels> removeShipmentLabelWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String label, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return removeShipmentLabelWithHttpInfo(shipmentId, label, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Take a label off a shipment
   * Use this to remove a label from a shipment, naming it by its id or by its name (URL-encoded), matched as in &#x60;add_shipment_label&#x60; (400 &#x60;ambiguous_label&#x60; when several fit). Idempotent: a shipment that does not carry the label answers the same and nothing is audited. The label stays in the organization&#39;s catalogue. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.label_removed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param label The label&#39;s id (&#x60;lbl_&#x60; prefix) or its name, URL-encoded, such as &#x60;Urgent&#x60; or &#x60;Retail%20programme&#x60;. The name is matched as in &#x60;add_shipment_label&#x60;: case, emoji and punctuation do not matter. Several matches are a 400 &#x60;ambiguous_label&#x60;; anything that is not one of this organization&#39;s labels is a 404 listing its label names. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentLabels&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentLabels> removeShipmentLabelWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String label, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = removeShipmentLabelRequestBuilder(shipmentId, label, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("removeShipmentLabel", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ShipmentLabels>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ShipmentLabels responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ShipmentLabels>() {});
        

        return new ApiResponse<ShipmentLabels>(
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

  private HttpRequest.Builder removeShipmentLabelRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull String label, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling removeShipmentLabel");
    }
    // verify the required parameter 'label' is set
    if (label == null) {
      throw new ApiException(400, "Missing the required parameter 'label' when calling removeShipmentLabel");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/labels/{label}"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()))
        .replace("{label}", ApiClient.urlEncode(label.toString()));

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


  public static final class APIRemoveShipmentLabelRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private String label; // The label&#39;s id (&#x60;lbl_&#x60; prefix) or its name, URL-encoded, such as &#x60;Urgent&#x60; or &#x60;Retail%20programme&#x60;. The name is matched as in &#x60;add_shipment_label&#x60;: case, emoji and punctuation do not matter. Several matches are a 400 &#x60;ambiguous_label&#x60;; anything that is not one of this organization&#39;s labels is a 404 listing its label names. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRemoveShipmentLabelRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.label = builder.label;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public String label() {
      return label;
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
      private String label;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder label(@jakarta.annotation.Nonnull String label) {
        this.label = label;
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
      public APIRemoveShipmentLabelRequest build() {
        return new APIRemoveShipmentLabelRequest(this);
      }
    }
  }

  /**
   * Report that the ERP could not import a shipment
   * Use this when an ERP integration tried to import a shipment and could not, to say why: one entry per error, each with a &#x60;code&#x60;, a &#x60;message&#x60; in the ERP&#39;s own words and, when the error is about one pallet line, its &#x60;packing_line_id&#x60; from &#x60;get_erp_consignment&#x60;. Leave &#x60;packing_line_id&#x60; out for an error about the whole shipment (an unknown supplier, say). Send every error of the attempt in one call, 1 to 500 of them: a new report replaces the errors still open from the one before (they are resolved as &#x60;superseded&#x60;), so an error left out is taken as gone. The shipment becomes &#x60;erp_failed&#x60; and drops out of a poll for &#x60;ready&#x60;; people see each error on the line it is about, and members are told in the app. An error about a line is resolved when that line changes in a field the ERP receives; &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; only when the line&#39;s produce, variety, calibre or pack format changes, a person changes the shipment&#39;s origin country, or the line is mapped to a sub-article. An error about the whole shipment is resolved when a person, not an automatic document import, edits the shipment&#39;s header. Retry ERP import resolves them all. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; also clear on their own when the catalogue in Trackberry gains or changes a sub-article that fits the line. Once none is open the shipment is &#x60;ready&#x60; again with a new &#x60;updated_at&#x60;, or &#x60;needs_review&#x60; if a blocking check or a missing confirmation holds it back, so the same poll picks it up. A shipment that is &#x60;exported&#x60; is a 400 &#x60;already_exported&#x60;; any other status is accepted. A &#x60;code&#x60; outside the list is a 400 &#x60;invalid_code&#x60;, and a &#x60;packing_line_id&#x60; that is not a line of this shipment is a 400 &#x60;invalid_packing_line&#x60;; both name the entry in &#x60;param&#x60;, such as &#x60;errors[2].code&#x60;, and nothing is recorded. An ERP that reads the grouped view may send a &#x60;group_id&#x60; instead of a &#x60;packing_line_id&#x60;: the entry becomes one error on each line of that group, as the grouped view gives it now, whatever the organization&#39;s setting. A &#x60;group_id&#x60; that is not a group of the shipment now (its figures changed since the ERP read them, article codes included, so a mapping or a catalogue change also does it) is a 400 &#x60;invalid_group&#x60;: read the consignment again. The same &#x60;group_id&#x60;, &#x60;code&#x60; and &#x60;message&#x60; twice in one call is a 400, and the errors a call records once each group is expanded count against the 500. A &#x60;packing_line_id&#x60; of a group puts the error on that line alone, and the group shows it either way. Each call is kept as a report (&#x60;list_erp_import_reports&#x60;) and answers 201 with it. A report whose errors are exactly the ones already open is kept too, marked &#x60;repeated&#x60;, and sends no second &#x60;shipment.erp_import_failed&#x60; webhook or notification. Any member who can write may report. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_failed&#x60;, made through the API.
   * @param apiRequest {@link APIReportErpImportFailedRequest}
   * @return ErpImportReport
   * @throws ApiException if fails to make API call
   */
  public ErpImportReport reportErpImportFailed(APIReportErpImportFailedRequest apiRequest) throws ApiException {
    return reportErpImportFailed(apiRequest, null);
  }

  /**
   * Report that the ERP could not import a shipment
   * Use this when an ERP integration tried to import a shipment and could not, to say why: one entry per error, each with a &#x60;code&#x60;, a &#x60;message&#x60; in the ERP&#39;s own words and, when the error is about one pallet line, its &#x60;packing_line_id&#x60; from &#x60;get_erp_consignment&#x60;. Leave &#x60;packing_line_id&#x60; out for an error about the whole shipment (an unknown supplier, say). Send every error of the attempt in one call, 1 to 500 of them: a new report replaces the errors still open from the one before (they are resolved as &#x60;superseded&#x60;), so an error left out is taken as gone. The shipment becomes &#x60;erp_failed&#x60; and drops out of a poll for &#x60;ready&#x60;; people see each error on the line it is about, and members are told in the app. An error about a line is resolved when that line changes in a field the ERP receives; &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; only when the line&#39;s produce, variety, calibre or pack format changes, a person changes the shipment&#39;s origin country, or the line is mapped to a sub-article. An error about the whole shipment is resolved when a person, not an automatic document import, edits the shipment&#39;s header. Retry ERP import resolves them all. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; also clear on their own when the catalogue in Trackberry gains or changes a sub-article that fits the line. Once none is open the shipment is &#x60;ready&#x60; again with a new &#x60;updated_at&#x60;, or &#x60;needs_review&#x60; if a blocking check or a missing confirmation holds it back, so the same poll picks it up. A shipment that is &#x60;exported&#x60; is a 400 &#x60;already_exported&#x60;; any other status is accepted. A &#x60;code&#x60; outside the list is a 400 &#x60;invalid_code&#x60;, and a &#x60;packing_line_id&#x60; that is not a line of this shipment is a 400 &#x60;invalid_packing_line&#x60;; both name the entry in &#x60;param&#x60;, such as &#x60;errors[2].code&#x60;, and nothing is recorded. An ERP that reads the grouped view may send a &#x60;group_id&#x60; instead of a &#x60;packing_line_id&#x60;: the entry becomes one error on each line of that group, as the grouped view gives it now, whatever the organization&#39;s setting. A &#x60;group_id&#x60; that is not a group of the shipment now (its figures changed since the ERP read them, article codes included, so a mapping or a catalogue change also does it) is a 400 &#x60;invalid_group&#x60;: read the consignment again. The same &#x60;group_id&#x60;, &#x60;code&#x60; and &#x60;message&#x60; twice in one call is a 400, and the errors a call records once each group is expanded count against the 500. A &#x60;packing_line_id&#x60; of a group puts the error on that line alone, and the group shows it either way. Each call is kept as a report (&#x60;list_erp_import_reports&#x60;) and answers 201 with it. A report whose errors are exactly the ones already open is kept too, marked &#x60;repeated&#x60;, and sends no second &#x60;shipment.erp_import_failed&#x60; webhook or notification. Any member who can write may report. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_failed&#x60;, made through the API.
   * @param apiRequest {@link APIReportErpImportFailedRequest}
   * @param headers Optional headers to include in the request
   * @return ErpImportReport
   * @throws ApiException if fails to make API call
   */
  public ErpImportReport reportErpImportFailed(APIReportErpImportFailedRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    ReportErpImportFailedRequest reportErpImportFailedRequest = apiRequest.reportErpImportFailedRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return reportErpImportFailed(shipmentId, reportErpImportFailedRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Report that the ERP could not import a shipment
   * Use this when an ERP integration tried to import a shipment and could not, to say why: one entry per error, each with a &#x60;code&#x60;, a &#x60;message&#x60; in the ERP&#39;s own words and, when the error is about one pallet line, its &#x60;packing_line_id&#x60; from &#x60;get_erp_consignment&#x60;. Leave &#x60;packing_line_id&#x60; out for an error about the whole shipment (an unknown supplier, say). Send every error of the attempt in one call, 1 to 500 of them: a new report replaces the errors still open from the one before (they are resolved as &#x60;superseded&#x60;), so an error left out is taken as gone. The shipment becomes &#x60;erp_failed&#x60; and drops out of a poll for &#x60;ready&#x60;; people see each error on the line it is about, and members are told in the app. An error about a line is resolved when that line changes in a field the ERP receives; &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; only when the line&#39;s produce, variety, calibre or pack format changes, a person changes the shipment&#39;s origin country, or the line is mapped to a sub-article. An error about the whole shipment is resolved when a person, not an automatic document import, edits the shipment&#39;s header. Retry ERP import resolves them all. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; also clear on their own when the catalogue in Trackberry gains or changes a sub-article that fits the line. Once none is open the shipment is &#x60;ready&#x60; again with a new &#x60;updated_at&#x60;, or &#x60;needs_review&#x60; if a blocking check or a missing confirmation holds it back, so the same poll picks it up. A shipment that is &#x60;exported&#x60; is a 400 &#x60;already_exported&#x60;; any other status is accepted. A &#x60;code&#x60; outside the list is a 400 &#x60;invalid_code&#x60;, and a &#x60;packing_line_id&#x60; that is not a line of this shipment is a 400 &#x60;invalid_packing_line&#x60;; both name the entry in &#x60;param&#x60;, such as &#x60;errors[2].code&#x60;, and nothing is recorded. An ERP that reads the grouped view may send a &#x60;group_id&#x60; instead of a &#x60;packing_line_id&#x60;: the entry becomes one error on each line of that group, as the grouped view gives it now, whatever the organization&#39;s setting. A &#x60;group_id&#x60; that is not a group of the shipment now (its figures changed since the ERP read them, article codes included, so a mapping or a catalogue change also does it) is a 400 &#x60;invalid_group&#x60;: read the consignment again. The same &#x60;group_id&#x60;, &#x60;code&#x60; and &#x60;message&#x60; twice in one call is a 400, and the errors a call records once each group is expanded count against the 500. A &#x60;packing_line_id&#x60; of a group puts the error on that line alone, and the group shows it either way. Each call is kept as a report (&#x60;list_erp_import_reports&#x60;) and answers 201 with it. A report whose errors are exactly the ones already open is kept too, marked &#x60;repeated&#x60;, and sends no second &#x60;shipment.erp_import_failed&#x60; webhook or notification. Any member who can write may report. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_failed&#x60;, made through the API.
   * @param apiRequest {@link APIReportErpImportFailedRequest}
   * @return ApiResponse&lt;ErpImportReport&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportReport> reportErpImportFailedWithHttpInfo(APIReportErpImportFailedRequest apiRequest) throws ApiException {
    return reportErpImportFailedWithHttpInfo(apiRequest, null);
  }

  /**
   * Report that the ERP could not import a shipment
   * Use this when an ERP integration tried to import a shipment and could not, to say why: one entry per error, each with a &#x60;code&#x60;, a &#x60;message&#x60; in the ERP&#39;s own words and, when the error is about one pallet line, its &#x60;packing_line_id&#x60; from &#x60;get_erp_consignment&#x60;. Leave &#x60;packing_line_id&#x60; out for an error about the whole shipment (an unknown supplier, say). Send every error of the attempt in one call, 1 to 500 of them: a new report replaces the errors still open from the one before (they are resolved as &#x60;superseded&#x60;), so an error left out is taken as gone. The shipment becomes &#x60;erp_failed&#x60; and drops out of a poll for &#x60;ready&#x60;; people see each error on the line it is about, and members are told in the app. An error about a line is resolved when that line changes in a field the ERP receives; &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; only when the line&#39;s produce, variety, calibre or pack format changes, a person changes the shipment&#39;s origin country, or the line is mapped to a sub-article. An error about the whole shipment is resolved when a person, not an automatic document import, edits the shipment&#39;s header. Retry ERP import resolves them all. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; also clear on their own when the catalogue in Trackberry gains or changes a sub-article that fits the line. Once none is open the shipment is &#x60;ready&#x60; again with a new &#x60;updated_at&#x60;, or &#x60;needs_review&#x60; if a blocking check or a missing confirmation holds it back, so the same poll picks it up. A shipment that is &#x60;exported&#x60; is a 400 &#x60;already_exported&#x60;; any other status is accepted. A &#x60;code&#x60; outside the list is a 400 &#x60;invalid_code&#x60;, and a &#x60;packing_line_id&#x60; that is not a line of this shipment is a 400 &#x60;invalid_packing_line&#x60;; both name the entry in &#x60;param&#x60;, such as &#x60;errors[2].code&#x60;, and nothing is recorded. An ERP that reads the grouped view may send a &#x60;group_id&#x60; instead of a &#x60;packing_line_id&#x60;: the entry becomes one error on each line of that group, as the grouped view gives it now, whatever the organization&#39;s setting. A &#x60;group_id&#x60; that is not a group of the shipment now (its figures changed since the ERP read them, article codes included, so a mapping or a catalogue change also does it) is a 400 &#x60;invalid_group&#x60;: read the consignment again. The same &#x60;group_id&#x60;, &#x60;code&#x60; and &#x60;message&#x60; twice in one call is a 400, and the errors a call records once each group is expanded count against the 500. A &#x60;packing_line_id&#x60; of a group puts the error on that line alone, and the group shows it either way. Each call is kept as a report (&#x60;list_erp_import_reports&#x60;) and answers 201 with it. A report whose errors are exactly the ones already open is kept too, marked &#x60;repeated&#x60;, and sends no second &#x60;shipment.erp_import_failed&#x60; webhook or notification. Any member who can write may report. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_failed&#x60;, made through the API.
   * @param apiRequest {@link APIReportErpImportFailedRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpImportReport&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportReport> reportErpImportFailedWithHttpInfo(APIReportErpImportFailedRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    ReportErpImportFailedRequest reportErpImportFailedRequest = apiRequest.reportErpImportFailedRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return reportErpImportFailedWithHttpInfo(shipmentId, reportErpImportFailedRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Report that the ERP could not import a shipment
   * Use this when an ERP integration tried to import a shipment and could not, to say why: one entry per error, each with a &#x60;code&#x60;, a &#x60;message&#x60; in the ERP&#39;s own words and, when the error is about one pallet line, its &#x60;packing_line_id&#x60; from &#x60;get_erp_consignment&#x60;. Leave &#x60;packing_line_id&#x60; out for an error about the whole shipment (an unknown supplier, say). Send every error of the attempt in one call, 1 to 500 of them: a new report replaces the errors still open from the one before (they are resolved as &#x60;superseded&#x60;), so an error left out is taken as gone. The shipment becomes &#x60;erp_failed&#x60; and drops out of a poll for &#x60;ready&#x60;; people see each error on the line it is about, and members are told in the app. An error about a line is resolved when that line changes in a field the ERP receives; &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; only when the line&#39;s produce, variety, calibre or pack format changes, a person changes the shipment&#39;s origin country, or the line is mapped to a sub-article. An error about the whole shipment is resolved when a person, not an automatic document import, edits the shipment&#39;s header. Retry ERP import resolves them all. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; also clear on their own when the catalogue in Trackberry gains or changes a sub-article that fits the line. Once none is open the shipment is &#x60;ready&#x60; again with a new &#x60;updated_at&#x60;, or &#x60;needs_review&#x60; if a blocking check or a missing confirmation holds it back, so the same poll picks it up. A shipment that is &#x60;exported&#x60; is a 400 &#x60;already_exported&#x60;; any other status is accepted. A &#x60;code&#x60; outside the list is a 400 &#x60;invalid_code&#x60;, and a &#x60;packing_line_id&#x60; that is not a line of this shipment is a 400 &#x60;invalid_packing_line&#x60;; both name the entry in &#x60;param&#x60;, such as &#x60;errors[2].code&#x60;, and nothing is recorded. An ERP that reads the grouped view may send a &#x60;group_id&#x60; instead of a &#x60;packing_line_id&#x60;: the entry becomes one error on each line of that group, as the grouped view gives it now, whatever the organization&#39;s setting. A &#x60;group_id&#x60; that is not a group of the shipment now (its figures changed since the ERP read them, article codes included, so a mapping or a catalogue change also does it) is a 400 &#x60;invalid_group&#x60;: read the consignment again. The same &#x60;group_id&#x60;, &#x60;code&#x60; and &#x60;message&#x60; twice in one call is a 400, and the errors a call records once each group is expanded count against the 500. A &#x60;packing_line_id&#x60; of a group puts the error on that line alone, and the group shows it either way. Each call is kept as a report (&#x60;list_erp_import_reports&#x60;) and answers 201 with it. A report whose errors are exactly the ones already open is kept too, marked &#x60;repeated&#x60;, and sends no second &#x60;shipment.erp_import_failed&#x60; webhook or notification. Any member who can write may report. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_failed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reportErpImportFailedRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpImportReport
   * @throws ApiException if fails to make API call
   */
  public ErpImportReport reportErpImportFailed(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReportErpImportFailedRequest reportErpImportFailedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return reportErpImportFailed(shipmentId, reportErpImportFailedRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Report that the ERP could not import a shipment
   * Use this when an ERP integration tried to import a shipment and could not, to say why: one entry per error, each with a &#x60;code&#x60;, a &#x60;message&#x60; in the ERP&#39;s own words and, when the error is about one pallet line, its &#x60;packing_line_id&#x60; from &#x60;get_erp_consignment&#x60;. Leave &#x60;packing_line_id&#x60; out for an error about the whole shipment (an unknown supplier, say). Send every error of the attempt in one call, 1 to 500 of them: a new report replaces the errors still open from the one before (they are resolved as &#x60;superseded&#x60;), so an error left out is taken as gone. The shipment becomes &#x60;erp_failed&#x60; and drops out of a poll for &#x60;ready&#x60;; people see each error on the line it is about, and members are told in the app. An error about a line is resolved when that line changes in a field the ERP receives; &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; only when the line&#39;s produce, variety, calibre or pack format changes, a person changes the shipment&#39;s origin country, or the line is mapped to a sub-article. An error about the whole shipment is resolved when a person, not an automatic document import, edits the shipment&#39;s header. Retry ERP import resolves them all. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; also clear on their own when the catalogue in Trackberry gains or changes a sub-article that fits the line. Once none is open the shipment is &#x60;ready&#x60; again with a new &#x60;updated_at&#x60;, or &#x60;needs_review&#x60; if a blocking check or a missing confirmation holds it back, so the same poll picks it up. A shipment that is &#x60;exported&#x60; is a 400 &#x60;already_exported&#x60;; any other status is accepted. A &#x60;code&#x60; outside the list is a 400 &#x60;invalid_code&#x60;, and a &#x60;packing_line_id&#x60; that is not a line of this shipment is a 400 &#x60;invalid_packing_line&#x60;; both name the entry in &#x60;param&#x60;, such as &#x60;errors[2].code&#x60;, and nothing is recorded. An ERP that reads the grouped view may send a &#x60;group_id&#x60; instead of a &#x60;packing_line_id&#x60;: the entry becomes one error on each line of that group, as the grouped view gives it now, whatever the organization&#39;s setting. A &#x60;group_id&#x60; that is not a group of the shipment now (its figures changed since the ERP read them, article codes included, so a mapping or a catalogue change also does it) is a 400 &#x60;invalid_group&#x60;: read the consignment again. The same &#x60;group_id&#x60;, &#x60;code&#x60; and &#x60;message&#x60; twice in one call is a 400, and the errors a call records once each group is expanded count against the 500. A &#x60;packing_line_id&#x60; of a group puts the error on that line alone, and the group shows it either way. Each call is kept as a report (&#x60;list_erp_import_reports&#x60;) and answers 201 with it. A report whose errors are exactly the ones already open is kept too, marked &#x60;repeated&#x60;, and sends no second &#x60;shipment.erp_import_failed&#x60; webhook or notification. Any member who can write may report. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_failed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reportErpImportFailedRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpImportReport
   * @throws ApiException if fails to make API call
   */
  public ErpImportReport reportErpImportFailed(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReportErpImportFailedRequest reportErpImportFailedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpImportReport> localVarResponse = reportErpImportFailedWithHttpInfo(shipmentId, reportErpImportFailedRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Report that the ERP could not import a shipment
   * Use this when an ERP integration tried to import a shipment and could not, to say why: one entry per error, each with a &#x60;code&#x60;, a &#x60;message&#x60; in the ERP&#39;s own words and, when the error is about one pallet line, its &#x60;packing_line_id&#x60; from &#x60;get_erp_consignment&#x60;. Leave &#x60;packing_line_id&#x60; out for an error about the whole shipment (an unknown supplier, say). Send every error of the attempt in one call, 1 to 500 of them: a new report replaces the errors still open from the one before (they are resolved as &#x60;superseded&#x60;), so an error left out is taken as gone. The shipment becomes &#x60;erp_failed&#x60; and drops out of a poll for &#x60;ready&#x60;; people see each error on the line it is about, and members are told in the app. An error about a line is resolved when that line changes in a field the ERP receives; &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; only when the line&#39;s produce, variety, calibre or pack format changes, a person changes the shipment&#39;s origin country, or the line is mapped to a sub-article. An error about the whole shipment is resolved when a person, not an automatic document import, edits the shipment&#39;s header. Retry ERP import resolves them all. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; also clear on their own when the catalogue in Trackberry gains or changes a sub-article that fits the line. Once none is open the shipment is &#x60;ready&#x60; again with a new &#x60;updated_at&#x60;, or &#x60;needs_review&#x60; if a blocking check or a missing confirmation holds it back, so the same poll picks it up. A shipment that is &#x60;exported&#x60; is a 400 &#x60;already_exported&#x60;; any other status is accepted. A &#x60;code&#x60; outside the list is a 400 &#x60;invalid_code&#x60;, and a &#x60;packing_line_id&#x60; that is not a line of this shipment is a 400 &#x60;invalid_packing_line&#x60;; both name the entry in &#x60;param&#x60;, such as &#x60;errors[2].code&#x60;, and nothing is recorded. An ERP that reads the grouped view may send a &#x60;group_id&#x60; instead of a &#x60;packing_line_id&#x60;: the entry becomes one error on each line of that group, as the grouped view gives it now, whatever the organization&#39;s setting. A &#x60;group_id&#x60; that is not a group of the shipment now (its figures changed since the ERP read them, article codes included, so a mapping or a catalogue change also does it) is a 400 &#x60;invalid_group&#x60;: read the consignment again. The same &#x60;group_id&#x60;, &#x60;code&#x60; and &#x60;message&#x60; twice in one call is a 400, and the errors a call records once each group is expanded count against the 500. A &#x60;packing_line_id&#x60; of a group puts the error on that line alone, and the group shows it either way. Each call is kept as a report (&#x60;list_erp_import_reports&#x60;) and answers 201 with it. A report whose errors are exactly the ones already open is kept too, marked &#x60;repeated&#x60;, and sends no second &#x60;shipment.erp_import_failed&#x60; webhook or notification. Any member who can write may report. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_failed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reportErpImportFailedRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpImportReport&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportReport> reportErpImportFailedWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReportErpImportFailedRequest reportErpImportFailedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return reportErpImportFailedWithHttpInfo(shipmentId, reportErpImportFailedRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Report that the ERP could not import a shipment
   * Use this when an ERP integration tried to import a shipment and could not, to say why: one entry per error, each with a &#x60;code&#x60;, a &#x60;message&#x60; in the ERP&#39;s own words and, when the error is about one pallet line, its &#x60;packing_line_id&#x60; from &#x60;get_erp_consignment&#x60;. Leave &#x60;packing_line_id&#x60; out for an error about the whole shipment (an unknown supplier, say). Send every error of the attempt in one call, 1 to 500 of them: a new report replaces the errors still open from the one before (they are resolved as &#x60;superseded&#x60;), so an error left out is taken as gone. The shipment becomes &#x60;erp_failed&#x60; and drops out of a poll for &#x60;ready&#x60;; people see each error on the line it is about, and members are told in the app. An error about a line is resolved when that line changes in a field the ERP receives; &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; only when the line&#39;s produce, variety, calibre or pack format changes, a person changes the shipment&#39;s origin country, or the line is mapped to a sub-article. An error about the whole shipment is resolved when a person, not an automatic document import, edits the shipment&#39;s header. Retry ERP import resolves them all. &#x60;unknown_article&#x60; and &#x60;unknown_sub_article&#x60; also clear on their own when the catalogue in Trackberry gains or changes a sub-article that fits the line. Once none is open the shipment is &#x60;ready&#x60; again with a new &#x60;updated_at&#x60;, or &#x60;needs_review&#x60; if a blocking check or a missing confirmation holds it back, so the same poll picks it up. A shipment that is &#x60;exported&#x60; is a 400 &#x60;already_exported&#x60;; any other status is accepted. A &#x60;code&#x60; outside the list is a 400 &#x60;invalid_code&#x60;, and a &#x60;packing_line_id&#x60; that is not a line of this shipment is a 400 &#x60;invalid_packing_line&#x60;; both name the entry in &#x60;param&#x60;, such as &#x60;errors[2].code&#x60;, and nothing is recorded. An ERP that reads the grouped view may send a &#x60;group_id&#x60; instead of a &#x60;packing_line_id&#x60;: the entry becomes one error on each line of that group, as the grouped view gives it now, whatever the organization&#39;s setting. A &#x60;group_id&#x60; that is not a group of the shipment now (its figures changed since the ERP read them, article codes included, so a mapping or a catalogue change also does it) is a 400 &#x60;invalid_group&#x60;: read the consignment again. The same &#x60;group_id&#x60;, &#x60;code&#x60; and &#x60;message&#x60; twice in one call is a 400, and the errors a call records once each group is expanded count against the 500. A &#x60;packing_line_id&#x60; of a group puts the error on that line alone, and the group shows it either way. Each call is kept as a report (&#x60;list_erp_import_reports&#x60;) and answers 201 with it. A report whose errors are exactly the ones already open is kept too, marked &#x60;repeated&#x60;, and sends no second &#x60;shipment.erp_import_failed&#x60; webhook or notification. Any member who can write may report. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_failed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reportErpImportFailedRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpImportReport&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportReport> reportErpImportFailedWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReportErpImportFailedRequest reportErpImportFailedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = reportErpImportFailedRequestBuilder(shipmentId, reportErpImportFailedRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("reportErpImportFailed", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpImportReport>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpImportReport responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpImportReport>() {});
        

        return new ApiResponse<ErpImportReport>(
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

  private HttpRequest.Builder reportErpImportFailedRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReportErpImportFailedRequest reportErpImportFailedRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling reportErpImportFailed");
    }
    // verify the required parameter 'reportErpImportFailedRequest' is set
    if (reportErpImportFailedRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'reportErpImportFailedRequest' when calling reportErpImportFailed");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_import_failed"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(reportErpImportFailedRequest);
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


  public static final class APIReportErpImportFailedRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private ReportErpImportFailedRequest reportErpImportFailedRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIReportErpImportFailedRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.reportErpImportFailedRequest = builder.reportErpImportFailedRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public ReportErpImportFailedRequest reportErpImportFailedRequest() {
      return reportErpImportFailedRequest;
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
      private ReportErpImportFailedRequest reportErpImportFailedRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder reportErpImportFailedRequest(@jakarta.annotation.Nonnull ReportErpImportFailedRequest reportErpImportFailedRequest) {
        this.reportErpImportFailedRequest = reportErpImportFailedRequest;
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
      public APIReportErpImportFailedRequest build() {
        return new APIReportErpImportFailedRequest(this);
      }
    }
  }

  /**
   * Set a shipment aside before entering it in the ERP
   * Use this when more than one computer, server or person could enter the same shipment in the ERP. Reserve it first; only the caller that gets the 201 enters it. Then read &#x60;get_erp_consignment&#x60;: its &#x60;reservation.id&#x60; must be yours, and its &#x60;review_status&#x60; and &#x60;exported_at&#x60; say whether to create a record or update one. Read it again just before saving, and do not save when the reservation is not yours any more (a person can release it), when somebody else recorded an export meanwhile, or when &#x60;figures_version&#x60; changed. Write to the ERP, then call &#x60;record_erp_export&#x60; with the &#x60;reservation_id&#x60;, which ends the reservation. When the ERP does not have the shipment after all, call &#x60;release_erp_reservation&#x60;; &#x60;report_erp_import_failed&#x60; does not release it. When you do not know whether the ERP saved the record, keep the reservation until somebody has looked. It never expires, for that reason: a person can release it on the shipment page in Trackberry. While it is open, the file for the ERP cannot be downloaded in Trackberry either. Reserving is optional, and &#x60;record_erp_export&#x60; works without it. Refusals, each a 400: &#x60;already_reserved&#x60; when somebody has the shipment, you included (the message names the holder); &#x60;already_exported&#x60; when the ERP has it as it is now; &#x60;erp_not_ready&#x60; when an import of it could not be recorded now, for the reasons &#x60;record_erp_export&#x60; gives. A shipment that is &#x60;erp_failed&#x60; can be reserved, to try it again. Send a new &#x60;Idempotency-Key&#x60; for each attempt, and the same one only to repeat a call whose answer was lost: it gives the first answer again while that reservation is open, and a 400 &#x60;reservation_ended&#x60; once it is not. When a shipment is merged into another, the open reservation goes with it and calls naming the old shipment are a 404: a person then settles it on the shipment page. When it is split, the new shipments are reserved for the same holder, and a person releases them. Any member who can write. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reserved&#x60;.
   * @param apiRequest {@link APIReserveShipmentForErpRequest}
   * @return ErpReservation
   * @throws ApiException if fails to make API call
   */
  public ErpReservation reserveShipmentForErp(APIReserveShipmentForErpRequest apiRequest) throws ApiException {
    return reserveShipmentForErp(apiRequest, null);
  }

  /**
   * Set a shipment aside before entering it in the ERP
   * Use this when more than one computer, server or person could enter the same shipment in the ERP. Reserve it first; only the caller that gets the 201 enters it. Then read &#x60;get_erp_consignment&#x60;: its &#x60;reservation.id&#x60; must be yours, and its &#x60;review_status&#x60; and &#x60;exported_at&#x60; say whether to create a record or update one. Read it again just before saving, and do not save when the reservation is not yours any more (a person can release it), when somebody else recorded an export meanwhile, or when &#x60;figures_version&#x60; changed. Write to the ERP, then call &#x60;record_erp_export&#x60; with the &#x60;reservation_id&#x60;, which ends the reservation. When the ERP does not have the shipment after all, call &#x60;release_erp_reservation&#x60;; &#x60;report_erp_import_failed&#x60; does not release it. When you do not know whether the ERP saved the record, keep the reservation until somebody has looked. It never expires, for that reason: a person can release it on the shipment page in Trackberry. While it is open, the file for the ERP cannot be downloaded in Trackberry either. Reserving is optional, and &#x60;record_erp_export&#x60; works without it. Refusals, each a 400: &#x60;already_reserved&#x60; when somebody has the shipment, you included (the message names the holder); &#x60;already_exported&#x60; when the ERP has it as it is now; &#x60;erp_not_ready&#x60; when an import of it could not be recorded now, for the reasons &#x60;record_erp_export&#x60; gives. A shipment that is &#x60;erp_failed&#x60; can be reserved, to try it again. Send a new &#x60;Idempotency-Key&#x60; for each attempt, and the same one only to repeat a call whose answer was lost: it gives the first answer again while that reservation is open, and a 400 &#x60;reservation_ended&#x60; once it is not. When a shipment is merged into another, the open reservation goes with it and calls naming the old shipment are a 404: a person then settles it on the shipment page. When it is split, the new shipments are reserved for the same holder, and a person releases them. Any member who can write. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reserved&#x60;.
   * @param apiRequest {@link APIReserveShipmentForErpRequest}
   * @param headers Optional headers to include in the request
   * @return ErpReservation
   * @throws ApiException if fails to make API call
   */
  public ErpReservation reserveShipmentForErp(APIReserveShipmentForErpRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    ReserveShipmentForErpRequest reserveShipmentForErpRequest = apiRequest.reserveShipmentForErpRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return reserveShipmentForErp(shipmentId, reserveShipmentForErpRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Set a shipment aside before entering it in the ERP
   * Use this when more than one computer, server or person could enter the same shipment in the ERP. Reserve it first; only the caller that gets the 201 enters it. Then read &#x60;get_erp_consignment&#x60;: its &#x60;reservation.id&#x60; must be yours, and its &#x60;review_status&#x60; and &#x60;exported_at&#x60; say whether to create a record or update one. Read it again just before saving, and do not save when the reservation is not yours any more (a person can release it), when somebody else recorded an export meanwhile, or when &#x60;figures_version&#x60; changed. Write to the ERP, then call &#x60;record_erp_export&#x60; with the &#x60;reservation_id&#x60;, which ends the reservation. When the ERP does not have the shipment after all, call &#x60;release_erp_reservation&#x60;; &#x60;report_erp_import_failed&#x60; does not release it. When you do not know whether the ERP saved the record, keep the reservation until somebody has looked. It never expires, for that reason: a person can release it on the shipment page in Trackberry. While it is open, the file for the ERP cannot be downloaded in Trackberry either. Reserving is optional, and &#x60;record_erp_export&#x60; works without it. Refusals, each a 400: &#x60;already_reserved&#x60; when somebody has the shipment, you included (the message names the holder); &#x60;already_exported&#x60; when the ERP has it as it is now; &#x60;erp_not_ready&#x60; when an import of it could not be recorded now, for the reasons &#x60;record_erp_export&#x60; gives. A shipment that is &#x60;erp_failed&#x60; can be reserved, to try it again. Send a new &#x60;Idempotency-Key&#x60; for each attempt, and the same one only to repeat a call whose answer was lost: it gives the first answer again while that reservation is open, and a 400 &#x60;reservation_ended&#x60; once it is not. When a shipment is merged into another, the open reservation goes with it and calls naming the old shipment are a 404: a person then settles it on the shipment page. When it is split, the new shipments are reserved for the same holder, and a person releases them. Any member who can write. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reserved&#x60;.
   * @param apiRequest {@link APIReserveShipmentForErpRequest}
   * @return ApiResponse&lt;ErpReservation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpReservation> reserveShipmentForErpWithHttpInfo(APIReserveShipmentForErpRequest apiRequest) throws ApiException {
    return reserveShipmentForErpWithHttpInfo(apiRequest, null);
  }

  /**
   * Set a shipment aside before entering it in the ERP
   * Use this when more than one computer, server or person could enter the same shipment in the ERP. Reserve it first; only the caller that gets the 201 enters it. Then read &#x60;get_erp_consignment&#x60;: its &#x60;reservation.id&#x60; must be yours, and its &#x60;review_status&#x60; and &#x60;exported_at&#x60; say whether to create a record or update one. Read it again just before saving, and do not save when the reservation is not yours any more (a person can release it), when somebody else recorded an export meanwhile, or when &#x60;figures_version&#x60; changed. Write to the ERP, then call &#x60;record_erp_export&#x60; with the &#x60;reservation_id&#x60;, which ends the reservation. When the ERP does not have the shipment after all, call &#x60;release_erp_reservation&#x60;; &#x60;report_erp_import_failed&#x60; does not release it. When you do not know whether the ERP saved the record, keep the reservation until somebody has looked. It never expires, for that reason: a person can release it on the shipment page in Trackberry. While it is open, the file for the ERP cannot be downloaded in Trackberry either. Reserving is optional, and &#x60;record_erp_export&#x60; works without it. Refusals, each a 400: &#x60;already_reserved&#x60; when somebody has the shipment, you included (the message names the holder); &#x60;already_exported&#x60; when the ERP has it as it is now; &#x60;erp_not_ready&#x60; when an import of it could not be recorded now, for the reasons &#x60;record_erp_export&#x60; gives. A shipment that is &#x60;erp_failed&#x60; can be reserved, to try it again. Send a new &#x60;Idempotency-Key&#x60; for each attempt, and the same one only to repeat a call whose answer was lost: it gives the first answer again while that reservation is open, and a 400 &#x60;reservation_ended&#x60; once it is not. When a shipment is merged into another, the open reservation goes with it and calls naming the old shipment are a 404: a person then settles it on the shipment page. When it is split, the new shipments are reserved for the same holder, and a person releases them. Any member who can write. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reserved&#x60;.
   * @param apiRequest {@link APIReserveShipmentForErpRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpReservation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpReservation> reserveShipmentForErpWithHttpInfo(APIReserveShipmentForErpRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    ReserveShipmentForErpRequest reserveShipmentForErpRequest = apiRequest.reserveShipmentForErpRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return reserveShipmentForErpWithHttpInfo(shipmentId, reserveShipmentForErpRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Set a shipment aside before entering it in the ERP
   * Use this when more than one computer, server or person could enter the same shipment in the ERP. Reserve it first; only the caller that gets the 201 enters it. Then read &#x60;get_erp_consignment&#x60;: its &#x60;reservation.id&#x60; must be yours, and its &#x60;review_status&#x60; and &#x60;exported_at&#x60; say whether to create a record or update one. Read it again just before saving, and do not save when the reservation is not yours any more (a person can release it), when somebody else recorded an export meanwhile, or when &#x60;figures_version&#x60; changed. Write to the ERP, then call &#x60;record_erp_export&#x60; with the &#x60;reservation_id&#x60;, which ends the reservation. When the ERP does not have the shipment after all, call &#x60;release_erp_reservation&#x60;; &#x60;report_erp_import_failed&#x60; does not release it. When you do not know whether the ERP saved the record, keep the reservation until somebody has looked. It never expires, for that reason: a person can release it on the shipment page in Trackberry. While it is open, the file for the ERP cannot be downloaded in Trackberry either. Reserving is optional, and &#x60;record_erp_export&#x60; works without it. Refusals, each a 400: &#x60;already_reserved&#x60; when somebody has the shipment, you included (the message names the holder); &#x60;already_exported&#x60; when the ERP has it as it is now; &#x60;erp_not_ready&#x60; when an import of it could not be recorded now, for the reasons &#x60;record_erp_export&#x60; gives. A shipment that is &#x60;erp_failed&#x60; can be reserved, to try it again. Send a new &#x60;Idempotency-Key&#x60; for each attempt, and the same one only to repeat a call whose answer was lost: it gives the first answer again while that reservation is open, and a 400 &#x60;reservation_ended&#x60; once it is not. When a shipment is merged into another, the open reservation goes with it and calls naming the old shipment are a 404: a person then settles it on the shipment page. When it is split, the new shipments are reserved for the same holder, and a person releases them. Any member who can write. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reserved&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reserveShipmentForErpRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpReservation
   * @throws ApiException if fails to make API call
   */
  public ErpReservation reserveShipmentForErp(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReserveShipmentForErpRequest reserveShipmentForErpRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return reserveShipmentForErp(shipmentId, reserveShipmentForErpRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Set a shipment aside before entering it in the ERP
   * Use this when more than one computer, server or person could enter the same shipment in the ERP. Reserve it first; only the caller that gets the 201 enters it. Then read &#x60;get_erp_consignment&#x60;: its &#x60;reservation.id&#x60; must be yours, and its &#x60;review_status&#x60; and &#x60;exported_at&#x60; say whether to create a record or update one. Read it again just before saving, and do not save when the reservation is not yours any more (a person can release it), when somebody else recorded an export meanwhile, or when &#x60;figures_version&#x60; changed. Write to the ERP, then call &#x60;record_erp_export&#x60; with the &#x60;reservation_id&#x60;, which ends the reservation. When the ERP does not have the shipment after all, call &#x60;release_erp_reservation&#x60;; &#x60;report_erp_import_failed&#x60; does not release it. When you do not know whether the ERP saved the record, keep the reservation until somebody has looked. It never expires, for that reason: a person can release it on the shipment page in Trackberry. While it is open, the file for the ERP cannot be downloaded in Trackberry either. Reserving is optional, and &#x60;record_erp_export&#x60; works without it. Refusals, each a 400: &#x60;already_reserved&#x60; when somebody has the shipment, you included (the message names the holder); &#x60;already_exported&#x60; when the ERP has it as it is now; &#x60;erp_not_ready&#x60; when an import of it could not be recorded now, for the reasons &#x60;record_erp_export&#x60; gives. A shipment that is &#x60;erp_failed&#x60; can be reserved, to try it again. Send a new &#x60;Idempotency-Key&#x60; for each attempt, and the same one only to repeat a call whose answer was lost: it gives the first answer again while that reservation is open, and a 400 &#x60;reservation_ended&#x60; once it is not. When a shipment is merged into another, the open reservation goes with it and calls naming the old shipment are a 404: a person then settles it on the shipment page. When it is split, the new shipments are reserved for the same holder, and a person releases them. Any member who can write. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reserved&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reserveShipmentForErpRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpReservation
   * @throws ApiException if fails to make API call
   */
  public ErpReservation reserveShipmentForErp(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReserveShipmentForErpRequest reserveShipmentForErpRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpReservation> localVarResponse = reserveShipmentForErpWithHttpInfo(shipmentId, reserveShipmentForErpRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Set a shipment aside before entering it in the ERP
   * Use this when more than one computer, server or person could enter the same shipment in the ERP. Reserve it first; only the caller that gets the 201 enters it. Then read &#x60;get_erp_consignment&#x60;: its &#x60;reservation.id&#x60; must be yours, and its &#x60;review_status&#x60; and &#x60;exported_at&#x60; say whether to create a record or update one. Read it again just before saving, and do not save when the reservation is not yours any more (a person can release it), when somebody else recorded an export meanwhile, or when &#x60;figures_version&#x60; changed. Write to the ERP, then call &#x60;record_erp_export&#x60; with the &#x60;reservation_id&#x60;, which ends the reservation. When the ERP does not have the shipment after all, call &#x60;release_erp_reservation&#x60;; &#x60;report_erp_import_failed&#x60; does not release it. When you do not know whether the ERP saved the record, keep the reservation until somebody has looked. It never expires, for that reason: a person can release it on the shipment page in Trackberry. While it is open, the file for the ERP cannot be downloaded in Trackberry either. Reserving is optional, and &#x60;record_erp_export&#x60; works without it. Refusals, each a 400: &#x60;already_reserved&#x60; when somebody has the shipment, you included (the message names the holder); &#x60;already_exported&#x60; when the ERP has it as it is now; &#x60;erp_not_ready&#x60; when an import of it could not be recorded now, for the reasons &#x60;record_erp_export&#x60; gives. A shipment that is &#x60;erp_failed&#x60; can be reserved, to try it again. Send a new &#x60;Idempotency-Key&#x60; for each attempt, and the same one only to repeat a call whose answer was lost: it gives the first answer again while that reservation is open, and a 400 &#x60;reservation_ended&#x60; once it is not. When a shipment is merged into another, the open reservation goes with it and calls naming the old shipment are a 404: a person then settles it on the shipment page. When it is split, the new shipments are reserved for the same holder, and a person releases them. Any member who can write. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reserved&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reserveShipmentForErpRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpReservation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpReservation> reserveShipmentForErpWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReserveShipmentForErpRequest reserveShipmentForErpRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return reserveShipmentForErpWithHttpInfo(shipmentId, reserveShipmentForErpRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Set a shipment aside before entering it in the ERP
   * Use this when more than one computer, server or person could enter the same shipment in the ERP. Reserve it first; only the caller that gets the 201 enters it. Then read &#x60;get_erp_consignment&#x60;: its &#x60;reservation.id&#x60; must be yours, and its &#x60;review_status&#x60; and &#x60;exported_at&#x60; say whether to create a record or update one. Read it again just before saving, and do not save when the reservation is not yours any more (a person can release it), when somebody else recorded an export meanwhile, or when &#x60;figures_version&#x60; changed. Write to the ERP, then call &#x60;record_erp_export&#x60; with the &#x60;reservation_id&#x60;, which ends the reservation. When the ERP does not have the shipment after all, call &#x60;release_erp_reservation&#x60;; &#x60;report_erp_import_failed&#x60; does not release it. When you do not know whether the ERP saved the record, keep the reservation until somebody has looked. It never expires, for that reason: a person can release it on the shipment page in Trackberry. While it is open, the file for the ERP cannot be downloaded in Trackberry either. Reserving is optional, and &#x60;record_erp_export&#x60; works without it. Refusals, each a 400: &#x60;already_reserved&#x60; when somebody has the shipment, you included (the message names the holder); &#x60;already_exported&#x60; when the ERP has it as it is now; &#x60;erp_not_ready&#x60; when an import of it could not be recorded now, for the reasons &#x60;record_erp_export&#x60; gives. A shipment that is &#x60;erp_failed&#x60; can be reserved, to try it again. Send a new &#x60;Idempotency-Key&#x60; for each attempt, and the same one only to repeat a call whose answer was lost: it gives the first answer again while that reservation is open, and a 400 &#x60;reservation_ended&#x60; once it is not. When a shipment is merged into another, the open reservation goes with it and calls naming the old shipment are a 404: a person then settles it on the shipment page. When it is split, the new shipments are reserved for the same holder, and a person releases them. Any member who can write. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_reserved&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param reserveShipmentForErpRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpReservation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpReservation> reserveShipmentForErpWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReserveShipmentForErpRequest reserveShipmentForErpRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = reserveShipmentForErpRequestBuilder(shipmentId, reserveShipmentForErpRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("reserveShipmentForErp", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpReservation>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpReservation responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpReservation>() {});
        

        return new ApiResponse<ErpReservation>(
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

  private HttpRequest.Builder reserveShipmentForErpRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull ReserveShipmentForErpRequest reserveShipmentForErpRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling reserveShipmentForErp");
    }
    // verify the required parameter 'reserveShipmentForErpRequest' is set
    if (reserveShipmentForErpRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'reserveShipmentForErpRequest' when calling reserveShipmentForErp");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_reservations"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(reserveShipmentForErpRequest);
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


  public static final class APIReserveShipmentForErpRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private ReserveShipmentForErpRequest reserveShipmentForErpRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIReserveShipmentForErpRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.reserveShipmentForErpRequest = builder.reserveShipmentForErpRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public ReserveShipmentForErpRequest reserveShipmentForErpRequest() {
      return reserveShipmentForErpRequest;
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
      private ReserveShipmentForErpRequest reserveShipmentForErpRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder reserveShipmentForErpRequest(@jakarta.annotation.Nonnull ReserveShipmentForErpRequest reserveShipmentForErpRequest) {
        this.reserveShipmentForErpRequest = reserveShipmentForErpRequest;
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
      public APIReserveShipmentForErpRequest build() {
        return new APIReserveShipmentForErpRequest(this);
      }
    }
  }

  /**
   * Retry a shipment&#39;s ERP import
   * Use this when the cause of a failed import was fixed outside Trackberry, in the ERP&#39;s own master data for instance, and the shipment should be offered for import again. It does what Retry ERP import does on the shipment page: every open error is resolved as &#x60;retried&#x60;, stays in the history (&#x60;list_erp_import_reports&#x60;), and the shipment&#39;s status is worked out again. The answer says where the shipment stands and, in &#x60;next_step&#x60;, what the ERP does about it: &#x60;import&#x60; when it is &#x60;ready&#x60; and the ERP will pick it up again; &#x60;update&#x60; when it is &#x60;changed_since_export&#x60;, so the ERP already has the shipment and should read &#x60;get_erp_consignment&#x60; again and apply the changes; &#x60;none&#x60; when it is &#x60;exported&#x60; as the ERP has it; &#x60;wait&#x60; otherwise, when &#x60;blockers&#x60; lists the blocking checks that still fail or, with none failing, &#x60;needs_confirmation&#x60; says an admin&#39;s sign-off is still due. Nothing checks that the cause is gone, so the ERP may report the same errors again. Safe to repeat: with no open error nothing changes and the answer is the shipment&#39;s status as it is, with &#x60;retried&#x60; false. Any member who can write; a viewer&#39;s token is a 403 &#x60;read_only_member&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_retried&#x60;, made through the API.
   * @param apiRequest {@link APIRetryErpImportRequest}
   * @return ErpImportRetry
   * @throws ApiException if fails to make API call
   */
  public ErpImportRetry retryErpImport(APIRetryErpImportRequest apiRequest) throws ApiException {
    return retryErpImport(apiRequest, null);
  }

  /**
   * Retry a shipment&#39;s ERP import
   * Use this when the cause of a failed import was fixed outside Trackberry, in the ERP&#39;s own master data for instance, and the shipment should be offered for import again. It does what Retry ERP import does on the shipment page: every open error is resolved as &#x60;retried&#x60;, stays in the history (&#x60;list_erp_import_reports&#x60;), and the shipment&#39;s status is worked out again. The answer says where the shipment stands and, in &#x60;next_step&#x60;, what the ERP does about it: &#x60;import&#x60; when it is &#x60;ready&#x60; and the ERP will pick it up again; &#x60;update&#x60; when it is &#x60;changed_since_export&#x60;, so the ERP already has the shipment and should read &#x60;get_erp_consignment&#x60; again and apply the changes; &#x60;none&#x60; when it is &#x60;exported&#x60; as the ERP has it; &#x60;wait&#x60; otherwise, when &#x60;blockers&#x60; lists the blocking checks that still fail or, with none failing, &#x60;needs_confirmation&#x60; says an admin&#39;s sign-off is still due. Nothing checks that the cause is gone, so the ERP may report the same errors again. Safe to repeat: with no open error nothing changes and the answer is the shipment&#39;s status as it is, with &#x60;retried&#x60; false. Any member who can write; a viewer&#39;s token is a 403 &#x60;read_only_member&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_retried&#x60;, made through the API.
   * @param apiRequest {@link APIRetryErpImportRequest}
   * @param headers Optional headers to include in the request
   * @return ErpImportRetry
   * @throws ApiException if fails to make API call
   */
  public ErpImportRetry retryErpImport(APIRetryErpImportRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return retryErpImport(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Retry a shipment&#39;s ERP import
   * Use this when the cause of a failed import was fixed outside Trackberry, in the ERP&#39;s own master data for instance, and the shipment should be offered for import again. It does what Retry ERP import does on the shipment page: every open error is resolved as &#x60;retried&#x60;, stays in the history (&#x60;list_erp_import_reports&#x60;), and the shipment&#39;s status is worked out again. The answer says where the shipment stands and, in &#x60;next_step&#x60;, what the ERP does about it: &#x60;import&#x60; when it is &#x60;ready&#x60; and the ERP will pick it up again; &#x60;update&#x60; when it is &#x60;changed_since_export&#x60;, so the ERP already has the shipment and should read &#x60;get_erp_consignment&#x60; again and apply the changes; &#x60;none&#x60; when it is &#x60;exported&#x60; as the ERP has it; &#x60;wait&#x60; otherwise, when &#x60;blockers&#x60; lists the blocking checks that still fail or, with none failing, &#x60;needs_confirmation&#x60; says an admin&#39;s sign-off is still due. Nothing checks that the cause is gone, so the ERP may report the same errors again. Safe to repeat: with no open error nothing changes and the answer is the shipment&#39;s status as it is, with &#x60;retried&#x60; false. Any member who can write; a viewer&#39;s token is a 403 &#x60;read_only_member&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_retried&#x60;, made through the API.
   * @param apiRequest {@link APIRetryErpImportRequest}
   * @return ApiResponse&lt;ErpImportRetry&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportRetry> retryErpImportWithHttpInfo(APIRetryErpImportRequest apiRequest) throws ApiException {
    return retryErpImportWithHttpInfo(apiRequest, null);
  }

  /**
   * Retry a shipment&#39;s ERP import
   * Use this when the cause of a failed import was fixed outside Trackberry, in the ERP&#39;s own master data for instance, and the shipment should be offered for import again. It does what Retry ERP import does on the shipment page: every open error is resolved as &#x60;retried&#x60;, stays in the history (&#x60;list_erp_import_reports&#x60;), and the shipment&#39;s status is worked out again. The answer says where the shipment stands and, in &#x60;next_step&#x60;, what the ERP does about it: &#x60;import&#x60; when it is &#x60;ready&#x60; and the ERP will pick it up again; &#x60;update&#x60; when it is &#x60;changed_since_export&#x60;, so the ERP already has the shipment and should read &#x60;get_erp_consignment&#x60; again and apply the changes; &#x60;none&#x60; when it is &#x60;exported&#x60; as the ERP has it; &#x60;wait&#x60; otherwise, when &#x60;blockers&#x60; lists the blocking checks that still fail or, with none failing, &#x60;needs_confirmation&#x60; says an admin&#39;s sign-off is still due. Nothing checks that the cause is gone, so the ERP may report the same errors again. Safe to repeat: with no open error nothing changes and the answer is the shipment&#39;s status as it is, with &#x60;retried&#x60; false. Any member who can write; a viewer&#39;s token is a 403 &#x60;read_only_member&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_retried&#x60;, made through the API.
   * @param apiRequest {@link APIRetryErpImportRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpImportRetry&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportRetry> retryErpImportWithHttpInfo(APIRetryErpImportRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return retryErpImportWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Retry a shipment&#39;s ERP import
   * Use this when the cause of a failed import was fixed outside Trackberry, in the ERP&#39;s own master data for instance, and the shipment should be offered for import again. It does what Retry ERP import does on the shipment page: every open error is resolved as &#x60;retried&#x60;, stays in the history (&#x60;list_erp_import_reports&#x60;), and the shipment&#39;s status is worked out again. The answer says where the shipment stands and, in &#x60;next_step&#x60;, what the ERP does about it: &#x60;import&#x60; when it is &#x60;ready&#x60; and the ERP will pick it up again; &#x60;update&#x60; when it is &#x60;changed_since_export&#x60;, so the ERP already has the shipment and should read &#x60;get_erp_consignment&#x60; again and apply the changes; &#x60;none&#x60; when it is &#x60;exported&#x60; as the ERP has it; &#x60;wait&#x60; otherwise, when &#x60;blockers&#x60; lists the blocking checks that still fail or, with none failing, &#x60;needs_confirmation&#x60; says an admin&#39;s sign-off is still due. Nothing checks that the cause is gone, so the ERP may report the same errors again. Safe to repeat: with no open error nothing changes and the answer is the shipment&#39;s status as it is, with &#x60;retried&#x60; false. Any member who can write; a viewer&#39;s token is a 403 &#x60;read_only_member&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_retried&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpImportRetry
   * @throws ApiException if fails to make API call
   */
  public ErpImportRetry retryErpImport(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return retryErpImport(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Retry a shipment&#39;s ERP import
   * Use this when the cause of a failed import was fixed outside Trackberry, in the ERP&#39;s own master data for instance, and the shipment should be offered for import again. It does what Retry ERP import does on the shipment page: every open error is resolved as &#x60;retried&#x60;, stays in the history (&#x60;list_erp_import_reports&#x60;), and the shipment&#39;s status is worked out again. The answer says where the shipment stands and, in &#x60;next_step&#x60;, what the ERP does about it: &#x60;import&#x60; when it is &#x60;ready&#x60; and the ERP will pick it up again; &#x60;update&#x60; when it is &#x60;changed_since_export&#x60;, so the ERP already has the shipment and should read &#x60;get_erp_consignment&#x60; again and apply the changes; &#x60;none&#x60; when it is &#x60;exported&#x60; as the ERP has it; &#x60;wait&#x60; otherwise, when &#x60;blockers&#x60; lists the blocking checks that still fail or, with none failing, &#x60;needs_confirmation&#x60; says an admin&#39;s sign-off is still due. Nothing checks that the cause is gone, so the ERP may report the same errors again. Safe to repeat: with no open error nothing changes and the answer is the shipment&#39;s status as it is, with &#x60;retried&#x60; false. Any member who can write; a viewer&#39;s token is a 403 &#x60;read_only_member&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_retried&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpImportRetry
   * @throws ApiException if fails to make API call
   */
  public ErpImportRetry retryErpImport(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpImportRetry> localVarResponse = retryErpImportWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Retry a shipment&#39;s ERP import
   * Use this when the cause of a failed import was fixed outside Trackberry, in the ERP&#39;s own master data for instance, and the shipment should be offered for import again. It does what Retry ERP import does on the shipment page: every open error is resolved as &#x60;retried&#x60;, stays in the history (&#x60;list_erp_import_reports&#x60;), and the shipment&#39;s status is worked out again. The answer says where the shipment stands and, in &#x60;next_step&#x60;, what the ERP does about it: &#x60;import&#x60; when it is &#x60;ready&#x60; and the ERP will pick it up again; &#x60;update&#x60; when it is &#x60;changed_since_export&#x60;, so the ERP already has the shipment and should read &#x60;get_erp_consignment&#x60; again and apply the changes; &#x60;none&#x60; when it is &#x60;exported&#x60; as the ERP has it; &#x60;wait&#x60; otherwise, when &#x60;blockers&#x60; lists the blocking checks that still fail or, with none failing, &#x60;needs_confirmation&#x60; says an admin&#39;s sign-off is still due. Nothing checks that the cause is gone, so the ERP may report the same errors again. Safe to repeat: with no open error nothing changes and the answer is the shipment&#39;s status as it is, with &#x60;retried&#x60; false. Any member who can write; a viewer&#39;s token is a 403 &#x60;read_only_member&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_retried&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpImportRetry&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportRetry> retryErpImportWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return retryErpImportWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Retry a shipment&#39;s ERP import
   * Use this when the cause of a failed import was fixed outside Trackberry, in the ERP&#39;s own master data for instance, and the shipment should be offered for import again. It does what Retry ERP import does on the shipment page: every open error is resolved as &#x60;retried&#x60;, stays in the history (&#x60;list_erp_import_reports&#x60;), and the shipment&#39;s status is worked out again. The answer says where the shipment stands and, in &#x60;next_step&#x60;, what the ERP does about it: &#x60;import&#x60; when it is &#x60;ready&#x60; and the ERP will pick it up again; &#x60;update&#x60; when it is &#x60;changed_since_export&#x60;, so the ERP already has the shipment and should read &#x60;get_erp_consignment&#x60; again and apply the changes; &#x60;none&#x60; when it is &#x60;exported&#x60; as the ERP has it; &#x60;wait&#x60; otherwise, when &#x60;blockers&#x60; lists the blocking checks that still fail or, with none failing, &#x60;needs_confirmation&#x60; says an admin&#39;s sign-off is still due. Nothing checks that the cause is gone, so the ERP may report the same errors again. Safe to repeat: with no open error nothing changes and the answer is the shipment&#39;s status as it is, with &#x60;retried&#x60; false. Any member who can write; a viewer&#39;s token is a 403 &#x60;read_only_member&#x60;. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_import_retried&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpImportRetry&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportRetry> retryErpImportWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = retryErpImportRequestBuilder(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("retryErpImport", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpImportRetry>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpImportRetry responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpImportRetry>() {});
        

        return new ApiResponse<ErpImportRetry>(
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

  private HttpRequest.Builder retryErpImportRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling retryErpImport");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling retryErpImport");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_import_retry"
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


  public static final class APIRetryErpImportRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRetryErpImportRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String shipmentId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIRetryErpImportRequest build() {
        return new APIRetryErpImportRequest(this);
      }
    }
  }

  /**
   * Run a shipment&#39;s checks again
   * Use this after documents changed, or to refresh &#x60;list_checks&#x60; on one shipment. It queues the same quality checks the Run checks button does and answers at once; the results appear in &#x60;list_checks&#x60; when the job has run, usually within a minute. Changes no data itself and is safe to repeat. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param apiRequest {@link APIRunShipmentChecksRequest}
   * @return CheckRun
   * @throws ApiException if fails to make API call
   */
  public CheckRun runShipmentChecks(APIRunShipmentChecksRequest apiRequest) throws ApiException {
    return runShipmentChecks(apiRequest, null);
  }

  /**
   * Run a shipment&#39;s checks again
   * Use this after documents changed, or to refresh &#x60;list_checks&#x60; on one shipment. It queues the same quality checks the Run checks button does and answers at once; the results appear in &#x60;list_checks&#x60; when the job has run, usually within a minute. Changes no data itself and is safe to repeat. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param apiRequest {@link APIRunShipmentChecksRequest}
   * @param headers Optional headers to include in the request
   * @return CheckRun
   * @throws ApiException if fails to make API call
   */
  public CheckRun runShipmentChecks(APIRunShipmentChecksRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return runShipmentChecks(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Run a shipment&#39;s checks again
   * Use this after documents changed, or to refresh &#x60;list_checks&#x60; on one shipment. It queues the same quality checks the Run checks button does and answers at once; the results appear in &#x60;list_checks&#x60; when the job has run, usually within a minute. Changes no data itself and is safe to repeat. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param apiRequest {@link APIRunShipmentChecksRequest}
   * @return ApiResponse&lt;CheckRun&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckRun> runShipmentChecksWithHttpInfo(APIRunShipmentChecksRequest apiRequest) throws ApiException {
    return runShipmentChecksWithHttpInfo(apiRequest, null);
  }

  /**
   * Run a shipment&#39;s checks again
   * Use this after documents changed, or to refresh &#x60;list_checks&#x60; on one shipment. It queues the same quality checks the Run checks button does and answers at once; the results appear in &#x60;list_checks&#x60; when the job has run, usually within a minute. Changes no data itself and is safe to repeat. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param apiRequest {@link APIRunShipmentChecksRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CheckRun&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckRun> runShipmentChecksWithHttpInfo(APIRunShipmentChecksRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return runShipmentChecksWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Run a shipment&#39;s checks again
   * Use this after documents changed, or to refresh &#x60;list_checks&#x60; on one shipment. It queues the same quality checks the Run checks button does and answers at once; the results appear in &#x60;list_checks&#x60; when the job has run, usually within a minute. Changes no data itself and is safe to repeat. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return CheckRun
   * @throws ApiException if fails to make API call
   */
  public CheckRun runShipmentChecks(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return runShipmentChecks(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Run a shipment&#39;s checks again
   * Use this after documents changed, or to refresh &#x60;list_checks&#x60; on one shipment. It queues the same quality checks the Run checks button does and answers at once; the results appear in &#x60;list_checks&#x60; when the job has run, usually within a minute. Changes no data itself and is safe to repeat. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return CheckRun
   * @throws ApiException if fails to make API call
   */
  public CheckRun runShipmentChecks(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<CheckRun> localVarResponse = runShipmentChecksWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Run a shipment&#39;s checks again
   * Use this after documents changed, or to refresh &#x60;list_checks&#x60; on one shipment. It queues the same quality checks the Run checks button does and answers at once; the results appear in &#x60;list_checks&#x60; when the job has run, usually within a minute. Changes no data itself and is safe to repeat. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;CheckRun&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckRun> runShipmentChecksWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return runShipmentChecksWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Run a shipment&#39;s checks again
   * Use this after documents changed, or to refresh &#x60;list_checks&#x60; on one shipment. It queues the same quality checks the Run checks button does and answers at once; the results appear in &#x60;list_checks&#x60; when the job has run, usually within a minute. Changes no data itself and is safe to repeat. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CheckRun&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CheckRun> runShipmentChecksWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = runShipmentChecksRequestBuilder(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("runShipmentChecks", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<CheckRun>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        CheckRun responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<CheckRun>() {});
        

        return new ApiResponse<CheckRun>(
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

  private HttpRequest.Builder runShipmentChecksRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling runShipmentChecks");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling runShipmentChecks");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/check_runs"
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


  public static final class APIRunShipmentChecksRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRunShipmentChecksRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String shipmentId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIRunShipmentChecksRequest build() {
        return new APIRunShipmentChecksRequest(this);
      }
    }
  }

  /**
   * Start tracking an existing shipment
   * Use this to start tracking a shipment that has a container, B/L or air waybill number but was never registered, such as a draft made by uploading a document. This registers it with the carrier&#39;s tracking service and is billed like any shipment, so confirm with the user first. The answer is the shipment: 201 when this call started the tracking, 200 when it was already started, which changes nothing and bills nothing, so repeating the call is safe. A shipment that is archived, has no number, is road freight or is flagged as a past voyage is a 400 &#x60;not_trackable&#x60; saying why; an air waybill that fails its check digit is a 400 &#x60;invalid_transport_reference&#x60;; and the plan or fair use can refuse it with &#x60;billing_blocked&#x60; (403). For a number with no shipment yet use &#x60;track_shipment&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer carries &#x60;tracking_started&#x60;, true only when this call started and billed it. A sandboxed organization (the sample one a directory reviewer uses) answers 200 with the shipment unchanged and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param apiRequest {@link APIStartShipmentTrackingRequest}
   * @return StartShipmentTracking200Response
   * @throws ApiException if fails to make API call
   */
  public StartShipmentTracking200Response startShipmentTracking(APIStartShipmentTrackingRequest apiRequest) throws ApiException {
    return startShipmentTracking(apiRequest, null);
  }

  /**
   * Start tracking an existing shipment
   * Use this to start tracking a shipment that has a container, B/L or air waybill number but was never registered, such as a draft made by uploading a document. This registers it with the carrier&#39;s tracking service and is billed like any shipment, so confirm with the user first. The answer is the shipment: 201 when this call started the tracking, 200 when it was already started, which changes nothing and bills nothing, so repeating the call is safe. A shipment that is archived, has no number, is road freight or is flagged as a past voyage is a 400 &#x60;not_trackable&#x60; saying why; an air waybill that fails its check digit is a 400 &#x60;invalid_transport_reference&#x60;; and the plan or fair use can refuse it with &#x60;billing_blocked&#x60; (403). For a number with no shipment yet use &#x60;track_shipment&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer carries &#x60;tracking_started&#x60;, true only when this call started and billed it. A sandboxed organization (the sample one a directory reviewer uses) answers 200 with the shipment unchanged and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param apiRequest {@link APIStartShipmentTrackingRequest}
   * @param headers Optional headers to include in the request
   * @return StartShipmentTracking200Response
   * @throws ApiException if fails to make API call
   */
  public StartShipmentTracking200Response startShipmentTracking(APIStartShipmentTrackingRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return startShipmentTracking(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Start tracking an existing shipment
   * Use this to start tracking a shipment that has a container, B/L or air waybill number but was never registered, such as a draft made by uploading a document. This registers it with the carrier&#39;s tracking service and is billed like any shipment, so confirm with the user first. The answer is the shipment: 201 when this call started the tracking, 200 when it was already started, which changes nothing and bills nothing, so repeating the call is safe. A shipment that is archived, has no number, is road freight or is flagged as a past voyage is a 400 &#x60;not_trackable&#x60; saying why; an air waybill that fails its check digit is a 400 &#x60;invalid_transport_reference&#x60;; and the plan or fair use can refuse it with &#x60;billing_blocked&#x60; (403). For a number with no shipment yet use &#x60;track_shipment&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer carries &#x60;tracking_started&#x60;, true only when this call started and billed it. A sandboxed organization (the sample one a directory reviewer uses) answers 200 with the shipment unchanged and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param apiRequest {@link APIStartShipmentTrackingRequest}
   * @return ApiResponse&lt;StartShipmentTracking200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<StartShipmentTracking200Response> startShipmentTrackingWithHttpInfo(APIStartShipmentTrackingRequest apiRequest) throws ApiException {
    return startShipmentTrackingWithHttpInfo(apiRequest, null);
  }

  /**
   * Start tracking an existing shipment
   * Use this to start tracking a shipment that has a container, B/L or air waybill number but was never registered, such as a draft made by uploading a document. This registers it with the carrier&#39;s tracking service and is billed like any shipment, so confirm with the user first. The answer is the shipment: 201 when this call started the tracking, 200 when it was already started, which changes nothing and bills nothing, so repeating the call is safe. A shipment that is archived, has no number, is road freight or is flagged as a past voyage is a 400 &#x60;not_trackable&#x60; saying why; an air waybill that fails its check digit is a 400 &#x60;invalid_transport_reference&#x60;; and the plan or fair use can refuse it with &#x60;billing_blocked&#x60; (403). For a number with no shipment yet use &#x60;track_shipment&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer carries &#x60;tracking_started&#x60;, true only when this call started and billed it. A sandboxed organization (the sample one a directory reviewer uses) answers 200 with the shipment unchanged and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param apiRequest {@link APIStartShipmentTrackingRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;StartShipmentTracking200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<StartShipmentTracking200Response> startShipmentTrackingWithHttpInfo(APIStartShipmentTrackingRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return startShipmentTrackingWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Start tracking an existing shipment
   * Use this to start tracking a shipment that has a container, B/L or air waybill number but was never registered, such as a draft made by uploading a document. This registers it with the carrier&#39;s tracking service and is billed like any shipment, so confirm with the user first. The answer is the shipment: 201 when this call started the tracking, 200 when it was already started, which changes nothing and bills nothing, so repeating the call is safe. A shipment that is archived, has no number, is road freight or is flagged as a past voyage is a 400 &#x60;not_trackable&#x60; saying why; an air waybill that fails its check digit is a 400 &#x60;invalid_transport_reference&#x60;; and the plan or fair use can refuse it with &#x60;billing_blocked&#x60; (403). For a number with no shipment yet use &#x60;track_shipment&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer carries &#x60;tracking_started&#x60;, true only when this call started and billed it. A sandboxed organization (the sample one a directory reviewer uses) answers 200 with the shipment unchanged and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return StartShipmentTracking200Response
   * @throws ApiException if fails to make API call
   */
  public StartShipmentTracking200Response startShipmentTracking(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return startShipmentTracking(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Start tracking an existing shipment
   * Use this to start tracking a shipment that has a container, B/L or air waybill number but was never registered, such as a draft made by uploading a document. This registers it with the carrier&#39;s tracking service and is billed like any shipment, so confirm with the user first. The answer is the shipment: 201 when this call started the tracking, 200 when it was already started, which changes nothing and bills nothing, so repeating the call is safe. A shipment that is archived, has no number, is road freight or is flagged as a past voyage is a 400 &#x60;not_trackable&#x60; saying why; an air waybill that fails its check digit is a 400 &#x60;invalid_transport_reference&#x60;; and the plan or fair use can refuse it with &#x60;billing_blocked&#x60; (403). For a number with no shipment yet use &#x60;track_shipment&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer carries &#x60;tracking_started&#x60;, true only when this call started and billed it. A sandboxed organization (the sample one a directory reviewer uses) answers 200 with the shipment unchanged and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return StartShipmentTracking200Response
   * @throws ApiException if fails to make API call
   */
  public StartShipmentTracking200Response startShipmentTracking(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<StartShipmentTracking200Response> localVarResponse = startShipmentTrackingWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Start tracking an existing shipment
   * Use this to start tracking a shipment that has a container, B/L or air waybill number but was never registered, such as a draft made by uploading a document. This registers it with the carrier&#39;s tracking service and is billed like any shipment, so confirm with the user first. The answer is the shipment: 201 when this call started the tracking, 200 when it was already started, which changes nothing and bills nothing, so repeating the call is safe. A shipment that is archived, has no number, is road freight or is flagged as a past voyage is a 400 &#x60;not_trackable&#x60; saying why; an air waybill that fails its check digit is a 400 &#x60;invalid_transport_reference&#x60;; and the plan or fair use can refuse it with &#x60;billing_blocked&#x60; (403). For a number with no shipment yet use &#x60;track_shipment&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer carries &#x60;tracking_started&#x60;, true only when this call started and billed it. A sandboxed organization (the sample one a directory reviewer uses) answers 200 with the shipment unchanged and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;StartShipmentTracking200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<StartShipmentTracking200Response> startShipmentTrackingWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return startShipmentTrackingWithHttpInfo(shipmentId, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Start tracking an existing shipment
   * Use this to start tracking a shipment that has a container, B/L or air waybill number but was never registered, such as a draft made by uploading a document. This registers it with the carrier&#39;s tracking service and is billed like any shipment, so confirm with the user first. The answer is the shipment: 201 when this call started the tracking, 200 when it was already started, which changes nothing and bills nothing, so repeating the call is safe. A shipment that is archived, has no number, is road freight or is flagged as a past voyage is a 400 &#x60;not_trackable&#x60; saying why; an air waybill that fails its check digit is a 400 &#x60;invalid_transport_reference&#x60;; and the plan or fair use can refuse it with &#x60;billing_blocked&#x60; (403). For a number with no shipment yet use &#x60;track_shipment&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer carries &#x60;tracking_started&#x60;, true only when this call started and billed it. A sandboxed organization (the sample one a directory reviewer uses) answers 200 with the shipment unchanged and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;StartShipmentTracking200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<StartShipmentTracking200Response> startShipmentTrackingWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = startShipmentTrackingRequestBuilder(shipmentId, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("startShipmentTracking", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<StartShipmentTracking200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        StartShipmentTracking200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<StartShipmentTracking200Response>() {});
        

        return new ApiResponse<StartShipmentTracking200Response>(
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

  private HttpRequest.Builder startShipmentTrackingRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling startShipmentTracking");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling startShipmentTracking");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/tracking"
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


  public static final class APIStartShipmentTrackingRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIStartShipmentTrackingRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String shipmentId;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIStartShipmentTrackingRequest build() {
        return new APIStartShipmentTrackingRequest(this);
      }
    }
  }

  /**
   * Stop following a shipment&#39;s vessel
   * Use this when the user says the ship is the wrong one or they do not want it followed. The stop is the person&#39;s, so Trackberry does not pick a ship up again by itself; &#x60;follow_shipment_vessel&#x60; names one again. The ship&#39;s earlier positions stay. Works on a shipment that has arrived. Idempotent: a shipment that is not being followed answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_following_stopped&#x60;, made through the API.
   * @param apiRequest {@link APIStopFollowingShipmentVesselRequest}
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment stopFollowingShipmentVessel(APIStopFollowingShipmentVesselRequest apiRequest) throws ApiException {
    return stopFollowingShipmentVessel(apiRequest, null);
  }

  /**
   * Stop following a shipment&#39;s vessel
   * Use this when the user says the ship is the wrong one or they do not want it followed. The stop is the person&#39;s, so Trackberry does not pick a ship up again by itself; &#x60;follow_shipment_vessel&#x60; names one again. The ship&#39;s earlier positions stay. Works on a shipment that has arrived. Idempotent: a shipment that is not being followed answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_following_stopped&#x60;, made through the API.
   * @param apiRequest {@link APIStopFollowingShipmentVesselRequest}
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment stopFollowingShipmentVessel(APIStopFollowingShipmentVesselRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return stopFollowingShipmentVessel(shipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Stop following a shipment&#39;s vessel
   * Use this when the user says the ship is the wrong one or they do not want it followed. The stop is the person&#39;s, so Trackberry does not pick a ship up again by itself; &#x60;follow_shipment_vessel&#x60; names one again. The ship&#39;s earlier positions stay. Works on a shipment that has arrived. Idempotent: a shipment that is not being followed answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_following_stopped&#x60;, made through the API.
   * @param apiRequest {@link APIStopFollowingShipmentVesselRequest}
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> stopFollowingShipmentVesselWithHttpInfo(APIStopFollowingShipmentVesselRequest apiRequest) throws ApiException {
    return stopFollowingShipmentVesselWithHttpInfo(apiRequest, null);
  }

  /**
   * Stop following a shipment&#39;s vessel
   * Use this when the user says the ship is the wrong one or they do not want it followed. The stop is the person&#39;s, so Trackberry does not pick a ship up again by itself; &#x60;follow_shipment_vessel&#x60; names one again. The ship&#39;s earlier positions stay. Works on a shipment that has arrived. Idempotent: a shipment that is not being followed answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_following_stopped&#x60;, made through the API.
   * @param apiRequest {@link APIStopFollowingShipmentVesselRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> stopFollowingShipmentVesselWithHttpInfo(APIStopFollowingShipmentVesselRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return stopFollowingShipmentVesselWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Stop following a shipment&#39;s vessel
   * Use this when the user says the ship is the wrong one or they do not want it followed. The stop is the person&#39;s, so Trackberry does not pick a ship up again by itself; &#x60;follow_shipment_vessel&#x60; names one again. The ship&#39;s earlier positions stay. Works on a shipment that has arrived. Idempotent: a shipment that is not being followed answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_following_stopped&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment stopFollowingShipmentVessel(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return stopFollowingShipmentVessel(shipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Stop following a shipment&#39;s vessel
   * Use this when the user says the ship is the wrong one or they do not want it followed. The stop is the person&#39;s, so Trackberry does not pick a ship up again by itself; &#x60;follow_shipment_vessel&#x60; names one again. The ship&#39;s earlier positions stay. Works on a shipment that has arrived. Idempotent: a shipment that is not being followed answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_following_stopped&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment stopFollowingShipmentVessel(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Shipment> localVarResponse = stopFollowingShipmentVesselWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Stop following a shipment&#39;s vessel
   * Use this when the user says the ship is the wrong one or they do not want it followed. The stop is the person&#39;s, so Trackberry does not pick a ship up again by itself; &#x60;follow_shipment_vessel&#x60; names one again. The ship&#39;s earlier positions stay. Works on a shipment that has arrived. Idempotent: a shipment that is not being followed answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_following_stopped&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> stopFollowingShipmentVesselWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return stopFollowingShipmentVesselWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Stop following a shipment&#39;s vessel
   * Use this when the user says the ship is the wrong one or they do not want it followed. The stop is the person&#39;s, so Trackberry does not pick a ship up again by itself; &#x60;follow_shipment_vessel&#x60; names one again. The ship&#39;s earlier positions stay. Works on a shipment that has arrived. Idempotent: a shipment that is not being followed answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.vessel_following_stopped&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> stopFollowingShipmentVesselWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = stopFollowingShipmentVesselRequestBuilder(shipmentId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("stopFollowingShipmentVessel", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Shipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Shipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Shipment>() {});
        

        return new ApiResponse<Shipment>(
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

  private HttpRequest.Builder stopFollowingShipmentVesselRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling stopFollowingShipmentVessel");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/vessel_tracking"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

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


  public static final class APIStopFollowingShipmentVesselRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIStopFollowingShipmentVesselRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIStopFollowingShipmentVesselRequest build() {
        return new APIStopFollowingShipmentVesselRequest(this);
      }
    }
  }

  /**
   * Bring an archived shipment back
   * Use this to put an archived shipment back on the active lists. Idempotent: a shipment that is not archived answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.unarchived&#x60;, made through the API.
   * @param apiRequest {@link APIUnarchiveShipmentRequest}
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment unarchiveShipment(APIUnarchiveShipmentRequest apiRequest) throws ApiException {
    return unarchiveShipment(apiRequest, null);
  }

  /**
   * Bring an archived shipment back
   * Use this to put an archived shipment back on the active lists. Idempotent: a shipment that is not archived answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.unarchived&#x60;, made through the API.
   * @param apiRequest {@link APIUnarchiveShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment unarchiveShipment(APIUnarchiveShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return unarchiveShipment(shipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Bring an archived shipment back
   * Use this to put an archived shipment back on the active lists. Idempotent: a shipment that is not archived answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.unarchived&#x60;, made through the API.
   * @param apiRequest {@link APIUnarchiveShipmentRequest}
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> unarchiveShipmentWithHttpInfo(APIUnarchiveShipmentRequest apiRequest) throws ApiException {
    return unarchiveShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Bring an archived shipment back
   * Use this to put an archived shipment back on the active lists. Idempotent: a shipment that is not archived answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.unarchived&#x60;, made through the API.
   * @param apiRequest {@link APIUnarchiveShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> unarchiveShipmentWithHttpInfo(APIUnarchiveShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return unarchiveShipmentWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Bring an archived shipment back
   * Use this to put an archived shipment back on the active lists. Idempotent: a shipment that is not archived answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.unarchived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment unarchiveShipment(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unarchiveShipment(shipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Bring an archived shipment back
   * Use this to put an archived shipment back on the active lists. Idempotent: a shipment that is not archived answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.unarchived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment unarchiveShipment(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Shipment> localVarResponse = unarchiveShipmentWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Bring an archived shipment back
   * Use this to put an archived shipment back on the active lists. Idempotent: a shipment that is not archived answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.unarchived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> unarchiveShipmentWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unarchiveShipmentWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Bring an archived shipment back
   * Use this to put an archived shipment back on the active lists. Idempotent: a shipment that is not archived answers the same and is not audited. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;shipment.unarchived&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> unarchiveShipmentWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = unarchiveShipmentRequestBuilder(shipmentId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("unarchiveShipment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Shipment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Shipment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Shipment>() {});
        

        return new ApiResponse<Shipment>(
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

  private HttpRequest.Builder unarchiveShipmentRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling unarchiveShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/archive"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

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


  public static final class APIUnarchiveShipmentRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUnarchiveShipmentRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIUnarchiveShipmentRequest build() {
        return new APIUnarchiveShipmentRequest(this);
      }
    }
  }

  /**
   * Withdraw a shipment&#39;s confirmation for the ERP
   * Use this when the user, an admin, takes back a confirmation: the shipment goes back to needing review (one already exported with unchanged figures stays exported) and, when its review status changes, the organization&#39;s webhooks hear of it (&#x60;shipment.confirmation_revoked&#x60;). A shipment that is not confirmed changes nothing. Same gates as &#x60;confirm_shipment_for_erp&#x60;: explicit sign-off (400 &#x60;erp_signoff_not_explicit&#x60;) and admins and owners only (403 &#x60;admin_required&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_unconfirmed&#x60;, made through the API.
   * @param apiRequest {@link APIWithdrawErpConfirmationRequest}
   * @return ErpConfirmation
   * @throws ApiException if fails to make API call
   */
  public ErpConfirmation withdrawErpConfirmation(APIWithdrawErpConfirmationRequest apiRequest) throws ApiException {
    return withdrawErpConfirmation(apiRequest, null);
  }

  /**
   * Withdraw a shipment&#39;s confirmation for the ERP
   * Use this when the user, an admin, takes back a confirmation: the shipment goes back to needing review (one already exported with unchanged figures stays exported) and, when its review status changes, the organization&#39;s webhooks hear of it (&#x60;shipment.confirmation_revoked&#x60;). A shipment that is not confirmed changes nothing. Same gates as &#x60;confirm_shipment_for_erp&#x60;: explicit sign-off (400 &#x60;erp_signoff_not_explicit&#x60;) and admins and owners only (403 &#x60;admin_required&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_unconfirmed&#x60;, made through the API.
   * @param apiRequest {@link APIWithdrawErpConfirmationRequest}
   * @param headers Optional headers to include in the request
   * @return ErpConfirmation
   * @throws ApiException if fails to make API call
   */
  public ErpConfirmation withdrawErpConfirmation(APIWithdrawErpConfirmationRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return withdrawErpConfirmation(shipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Withdraw a shipment&#39;s confirmation for the ERP
   * Use this when the user, an admin, takes back a confirmation: the shipment goes back to needing review (one already exported with unchanged figures stays exported) and, when its review status changes, the organization&#39;s webhooks hear of it (&#x60;shipment.confirmation_revoked&#x60;). A shipment that is not confirmed changes nothing. Same gates as &#x60;confirm_shipment_for_erp&#x60;: explicit sign-off (400 &#x60;erp_signoff_not_explicit&#x60;) and admins and owners only (403 &#x60;admin_required&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_unconfirmed&#x60;, made through the API.
   * @param apiRequest {@link APIWithdrawErpConfirmationRequest}
   * @return ApiResponse&lt;ErpConfirmation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConfirmation> withdrawErpConfirmationWithHttpInfo(APIWithdrawErpConfirmationRequest apiRequest) throws ApiException {
    return withdrawErpConfirmationWithHttpInfo(apiRequest, null);
  }

  /**
   * Withdraw a shipment&#39;s confirmation for the ERP
   * Use this when the user, an admin, takes back a confirmation: the shipment goes back to needing review (one already exported with unchanged figures stays exported) and, when its review status changes, the organization&#39;s webhooks hear of it (&#x60;shipment.confirmation_revoked&#x60;). A shipment that is not confirmed changes nothing. Same gates as &#x60;confirm_shipment_for_erp&#x60;: explicit sign-off (400 &#x60;erp_signoff_not_explicit&#x60;) and admins and owners only (403 &#x60;admin_required&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_unconfirmed&#x60;, made through the API.
   * @param apiRequest {@link APIWithdrawErpConfirmationRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConfirmation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConfirmation> withdrawErpConfirmationWithHttpInfo(APIWithdrawErpConfirmationRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return withdrawErpConfirmationWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Withdraw a shipment&#39;s confirmation for the ERP
   * Use this when the user, an admin, takes back a confirmation: the shipment goes back to needing review (one already exported with unchanged figures stays exported) and, when its review status changes, the organization&#39;s webhooks hear of it (&#x60;shipment.confirmation_revoked&#x60;). A shipment that is not confirmed changes nothing. Same gates as &#x60;confirm_shipment_for_erp&#x60;: explicit sign-off (400 &#x60;erp_signoff_not_explicit&#x60;) and admins and owners only (403 &#x60;admin_required&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_unconfirmed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpConfirmation
   * @throws ApiException if fails to make API call
   */
  public ErpConfirmation withdrawErpConfirmation(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return withdrawErpConfirmation(shipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Withdraw a shipment&#39;s confirmation for the ERP
   * Use this when the user, an admin, takes back a confirmation: the shipment goes back to needing review (one already exported with unchanged figures stays exported) and, when its review status changes, the organization&#39;s webhooks hear of it (&#x60;shipment.confirmation_revoked&#x60;). A shipment that is not confirmed changes nothing. Same gates as &#x60;confirm_shipment_for_erp&#x60;: explicit sign-off (400 &#x60;erp_signoff_not_explicit&#x60;) and admins and owners only (403 &#x60;admin_required&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_unconfirmed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpConfirmation
   * @throws ApiException if fails to make API call
   */
  public ErpConfirmation withdrawErpConfirmation(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpConfirmation> localVarResponse = withdrawErpConfirmationWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Withdraw a shipment&#39;s confirmation for the ERP
   * Use this when the user, an admin, takes back a confirmation: the shipment goes back to needing review (one already exported with unchanged figures stays exported) and, when its review status changes, the organization&#39;s webhooks hear of it (&#x60;shipment.confirmation_revoked&#x60;). A shipment that is not confirmed changes nothing. Same gates as &#x60;confirm_shipment_for_erp&#x60;: explicit sign-off (400 &#x60;erp_signoff_not_explicit&#x60;) and admins and owners only (403 &#x60;admin_required&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_unconfirmed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpConfirmation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConfirmation> withdrawErpConfirmationWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return withdrawErpConfirmationWithHttpInfo(shipmentId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Withdraw a shipment&#39;s confirmation for the ERP
   * Use this when the user, an admin, takes back a confirmation: the shipment goes back to needing review (one already exported with unchanged figures stays exported) and, when its review status changes, the organization&#39;s webhooks hear of it (&#x60;shipment.confirmation_revoked&#x60;). A shipment that is not confirmed changes nothing. Same gates as &#x60;confirm_shipment_for_erp&#x60;: explicit sign-off (400 &#x60;erp_signoff_not_explicit&#x60;) and admins and owners only (403 &#x60;admin_required&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.erp_unconfirmed&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConfirmation&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConfirmation> withdrawErpConfirmationWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = withdrawErpConfirmationRequestBuilder(shipmentId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("withdrawErpConfirmation", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpConfirmation>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpConfirmation responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpConfirmation>() {});
        

        return new ApiResponse<ErpConfirmation>(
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

  private HttpRequest.Builder withdrawErpConfirmationRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling withdrawErpConfirmation");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_confirmation"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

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


  public static final class APIWithdrawErpConfirmationRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIWithdrawErpConfirmationRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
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
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public APIWithdrawErpConfirmationRequest build() {
        return new APIWithdrawErpConfirmationRequest(this);
      }
    }
  }

}
