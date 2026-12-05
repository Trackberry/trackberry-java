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

import com.trackberry.client.model.ClaimNoticeDetail;
import com.trackberry.client.model.ClaimNoticeList;
import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.ErpImportReportList;
import com.trackberry.client.model.Error;
import com.trackberry.client.model.InspectionReportList;
import com.trackberry.client.model.PackingListList;
import com.trackberry.client.model.PendingShipmentList;
import com.trackberry.client.model.Shipment;
import com.trackberry.client.model.ShipmentList;
import com.trackberry.client.model.ShipmentMap;
import com.trackberry.client.model.ShipmentMessageList;
import com.trackberry.client.model.ShipmentUpdate;
import com.trackberry.client.model.Timeline;
import com.trackberry.client.model.TrackShipment200Response;
import com.trackberry.client.model.TrackShipmentRequest;
import com.trackberry.client.model.UpdateShipmentRequest;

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
public class ShipmentsApi {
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

  public ShipmentsApi() {
    this(Configuration.getDefaultApiClient());
  }

  public ShipmentsApi(ApiClient apiClient) {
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
   * Get one claim notice with its text
   * Use this to read exactly what was sent to the carrier or forwarder: the notice&#39;s text, in the language it went out in, with the recipient and the time it was sent. The text is the record of what was said and when, and is never edited after sending. A notice that did not go out is a 404.
   * @param apiRequest {@link APIGetClaimNoticeRequest}
   * @return ClaimNoticeDetail
   * @throws ApiException if fails to make API call
   */
  public ClaimNoticeDetail getClaimNotice(APIGetClaimNoticeRequest apiRequest) throws ApiException {
    return getClaimNotice(apiRequest, null);
  }

  /**
   * Get one claim notice with its text
   * Use this to read exactly what was sent to the carrier or forwarder: the notice&#39;s text, in the language it went out in, with the recipient and the time it was sent. The text is the record of what was said and when, and is never edited after sending. A notice that did not go out is a 404.
   * @param apiRequest {@link APIGetClaimNoticeRequest}
   * @param headers Optional headers to include in the request
   * @return ClaimNoticeDetail
   * @throws ApiException if fails to make API call
   */
  public ClaimNoticeDetail getClaimNotice(APIGetClaimNoticeRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getClaimNotice(id, trackberryVersion, headers);
  }

  /**
   * Get one claim notice with its text
   * Use this to read exactly what was sent to the carrier or forwarder: the notice&#39;s text, in the language it went out in, with the recipient and the time it was sent. The text is the record of what was said and when, and is never edited after sending. A notice that did not go out is a 404.
   * @param apiRequest {@link APIGetClaimNoticeRequest}
   * @return ApiResponse&lt;ClaimNoticeDetail&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ClaimNoticeDetail> getClaimNoticeWithHttpInfo(APIGetClaimNoticeRequest apiRequest) throws ApiException {
    return getClaimNoticeWithHttpInfo(apiRequest, null);
  }

  /**
   * Get one claim notice with its text
   * Use this to read exactly what was sent to the carrier or forwarder: the notice&#39;s text, in the language it went out in, with the recipient and the time it was sent. The text is the record of what was said and when, and is never edited after sending. A notice that did not go out is a 404.
   * @param apiRequest {@link APIGetClaimNoticeRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ClaimNoticeDetail&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ClaimNoticeDetail> getClaimNoticeWithHttpInfo(APIGetClaimNoticeRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getClaimNoticeWithHttpInfo(id, trackberryVersion, headers);
  }

  /**
   * Get one claim notice with its text
   * Use this to read exactly what was sent to the carrier or forwarder: the notice&#39;s text, in the language it went out in, with the recipient and the time it was sent. The text is the record of what was said and when, and is never edited after sending. A notice that did not go out is a 404.
   * @param id The claim notice id (&#x60;cln_&#x60; prefix). An id from another organization, with another prefix, or of a notice that did not go out, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ClaimNoticeDetail
   * @throws ApiException if fails to make API call
   */
  public ClaimNoticeDetail getClaimNotice(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getClaimNotice(id, trackberryVersion, null);
  }

  /**
   * Get one claim notice with its text
   * Use this to read exactly what was sent to the carrier or forwarder: the notice&#39;s text, in the language it went out in, with the recipient and the time it was sent. The text is the record of what was said and when, and is never edited after sending. A notice that did not go out is a 404.
   * @param id The claim notice id (&#x60;cln_&#x60; prefix). An id from another organization, with another prefix, or of a notice that did not go out, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ClaimNoticeDetail
   * @throws ApiException if fails to make API call
   */
  public ClaimNoticeDetail getClaimNotice(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<ClaimNoticeDetail> localVarResponse = getClaimNoticeWithHttpInfo(id, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get one claim notice with its text
   * Use this to read exactly what was sent to the carrier or forwarder: the notice&#39;s text, in the language it went out in, with the recipient and the time it was sent. The text is the record of what was said and when, and is never edited after sending. A notice that did not go out is a 404.
   * @param id The claim notice id (&#x60;cln_&#x60; prefix). An id from another organization, with another prefix, or of a notice that did not go out, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;ClaimNoticeDetail&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ClaimNoticeDetail> getClaimNoticeWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getClaimNoticeWithHttpInfo(id, trackberryVersion, null);
  }

  /**
   * Get one claim notice with its text
   * Use this to read exactly what was sent to the carrier or forwarder: the notice&#39;s text, in the language it went out in, with the recipient and the time it was sent. The text is the record of what was said and when, and is never edited after sending. A notice that did not go out is a 404.
   * @param id The claim notice id (&#x60;cln_&#x60; prefix). An id from another organization, with another prefix, or of a notice that did not go out, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ClaimNoticeDetail&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ClaimNoticeDetail> getClaimNoticeWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getClaimNoticeRequestBuilder(id, trackberryVersion, headers);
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
          throw getApiException("getClaimNotice", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ClaimNoticeDetail>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ClaimNoticeDetail responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ClaimNoticeDetail>() {});
        

        return new ApiResponse<ClaimNoticeDetail>(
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

  private HttpRequest.Builder getClaimNoticeRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling getClaimNotice");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/claim_notices/{id}"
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


  public static final class APIGetClaimNoticeRequest {
    @jakarta.annotation.Nonnull
    private String id; // The claim notice id (&#x60;cln_&#x60; prefix). An id from another organization, with another prefix, or of a notice that did not go out, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetClaimNoticeRequest(Builder builder) {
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
      public APIGetClaimNoticeRequest build() {
        return new APIGetClaimNoticeRequest(this);
      }
    }
  }

  /**
   * Read a shipment&#39;s pallet lines flattened for an ERP import
   * Use this when an ERP integration imports a shipment: one flat row per visible packing line (current packing lists, plus pallets that belong to none, minus lines merged into another), each with its pallet and container, the pallet&#39;s box total (&#x60;pallet_box_count&#x60;), the shipment&#39;s origin country and the catalogue article it is. Rows are ordered by container number, pallet number and the line&#39;s place on the pallet. Not paged: it is bounded by one shipment. &#x60;article_code&#x60;, &#x60;sub_article_code&#x60; and &#x60;article_description&#x60; say which catalogue article the line is. For an organization that takes its ERP article codes from the product catalogue (a setting in Trackberry), a line is matched to the products that carry ERP article and sub-article numbers by its attributes: produce, variety, calibre, pack format, the shipment&#39;s origin country and the line&#39;s &#x60;organic&#x60;, each equal or not once normalized (the supplier&#39;s language, case, spacing and the way a weight is written do not count). An attribute the catalogue leaves out matches any value; a line whose &#x60;organic&#x60; is null matches only a product that leaves it out. When several sub-articles match, one wins only if it names every attribute the others name and more; two that each name something the other leaves out give no article. What a person mapped with &#x60;map_packing_line_article&#x60; wins over the catalogue&#39;s attributes. Such an organization&#39;s articles come only from the catalogue, never from invoice lines. For an organization on invoice lines, which is the default, the article is borrowed from the shipment&#39;s invoice lines that a person confirmed to an article: variety and calibre known and equal on both sides, the pack format agreeing where both have one, and everything that matches naming the same article; &#x60;sub_article_code&#x60; is then null. Either way a line with no match, or with two equally good ones, has null codes; they are never guessed. The header repeats &#x60;erp_reference&#x60; and &#x60;review_status&#x60;, so read this once the shipment is &#x60;ready&#x60;. &#x60;import_errors&#x60; holds the errors of the last failed import (&#x60;report_erp_import_failed&#x60;) that are still open: each line carries its own, and the header&#39;s list has the ones about the whole shipment; both are empty for a shipment with none. For a shipment that was exported, &#x60;exported_at&#x60; says when and &#x60;changes_since_export&#x60; lists what changed in the ERP figures since: header totals, invoice lines and pallet lines (each &#x60;{ field, before, after, packing_line_id }&#x60;, such as &#x60;pallet_lines.MSCU1234567/12.0.box_count&#x60;), so an ERP can show exactly what changed. A change to a pallet line names the line in &#x60;packing_line_id&#x60;, so a program can match it to the line without reading &#x60;field&#x60;. It is always present: empty for a shipment never exported, unchanged since, or &#x60;changed_since_export&#x60; only because a blocking check now fails. A shipment exported or confirmed before pallet lines were tracked reports only header totals and invoice lines until it is exported or confirmed again. For an ERP that books pallets by count, the grouped view (&#x60;grouping&#x60; &#x60;grouped&#x60;) folds the pallet lines into one row per group of identical lines (&#x60;ErpConsignmentGroup&#x60;), with the number of pallets, the boxes per pallet, the total boxes, the weights added up and the &#x60;packing_line_ids&#x60; in it. Lines are identical when every attribute the organization chose to keep lines apart is (by default every attribute the ERP reads, ERP article and sub-article codes included) and their pallets hold the same number of their boxes. That list is an organization setting, and so is \&quot;pallet ID\&quot;, which keeps each pallet a row of its own. The same list says which pallets are mixed: a pallet, told by its container and pallet number, is mixed when its lines differ in one of those attributes, so exactly when they are in more than one group. Every line says so in &#x60;mixed_pallet&#x60;, in both views, and a group counts its mixed pallets in &#x60;mixed_pallet_count&#x60;. An organization can label its mixed pallets (&#x60;mixed_pallet_label&#x60;, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;): a label once given to a pallet keeps its number when the packing list is corrected, and pallets with different labels are never one group. An organization switches the grouped view on in its settings; &#x60;grouping&#x60; in the request overrides the setting for one read, so an integration that names the view it parses is not affected by the setting. The response says which view it is in &#x60;grouping&#x60;. The grouped view presents the same pallet lines: &#x60;changes_since_export&#x60; is the same in both, and switching the setting never makes an exported shipment read as changed. &#x60;figures_version&#x60; names the figures this response gives, the same in both views: send it back with &#x60;record_erp_export&#x60; once the ERP has imported them. The header&#39;s &#x60;supplier&#x60; is the shipment&#39;s supplier with the ERP code that applies to it (the one chosen for the shipment, else the supplier&#39;s default), as &#x60;get_shipment&#x60; gives it. That code is part of &#x60;figures_version&#x60;: choosing another one changes the version, and, once an export recorded the code, lists &#x60;supplier.erp_code&#x60; in &#x60;changes_since_export&#x60;. So are &#x60;mixed_pallet&#x60; and &#x60;mixed_pallet_label&#x60;: a pallet that becomes mixed or stops being so, or whose label changes, changes the version and, for an export recorded since they exist, makes the shipment &#x60;changed_since_export&#x60;, with &#x60;pallet_lines.&lt;container&gt;/&lt;pallet&gt;.&lt;line&gt;.mixed_pallet&#x60; or &#x60;.mixed_pallet_label&#x60; in &#x60;changes_since_export&#x60;. Changing which attributes keep lines apart changes the rows of the grouped view and nothing else, unless it changes which pallets are mixed.
   * @param apiRequest {@link APIGetErpConsignmentRequest}
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment getErpConsignment(APIGetErpConsignmentRequest apiRequest) throws ApiException {
    return getErpConsignment(apiRequest, null);
  }

  /**
   * Read a shipment&#39;s pallet lines flattened for an ERP import
   * Use this when an ERP integration imports a shipment: one flat row per visible packing line (current packing lists, plus pallets that belong to none, minus lines merged into another), each with its pallet and container, the pallet&#39;s box total (&#x60;pallet_box_count&#x60;), the shipment&#39;s origin country and the catalogue article it is. Rows are ordered by container number, pallet number and the line&#39;s place on the pallet. Not paged: it is bounded by one shipment. &#x60;article_code&#x60;, &#x60;sub_article_code&#x60; and &#x60;article_description&#x60; say which catalogue article the line is. For an organization that takes its ERP article codes from the product catalogue (a setting in Trackberry), a line is matched to the products that carry ERP article and sub-article numbers by its attributes: produce, variety, calibre, pack format, the shipment&#39;s origin country and the line&#39;s &#x60;organic&#x60;, each equal or not once normalized (the supplier&#39;s language, case, spacing and the way a weight is written do not count). An attribute the catalogue leaves out matches any value; a line whose &#x60;organic&#x60; is null matches only a product that leaves it out. When several sub-articles match, one wins only if it names every attribute the others name and more; two that each name something the other leaves out give no article. What a person mapped with &#x60;map_packing_line_article&#x60; wins over the catalogue&#39;s attributes. Such an organization&#39;s articles come only from the catalogue, never from invoice lines. For an organization on invoice lines, which is the default, the article is borrowed from the shipment&#39;s invoice lines that a person confirmed to an article: variety and calibre known and equal on both sides, the pack format agreeing where both have one, and everything that matches naming the same article; &#x60;sub_article_code&#x60; is then null. Either way a line with no match, or with two equally good ones, has null codes; they are never guessed. The header repeats &#x60;erp_reference&#x60; and &#x60;review_status&#x60;, so read this once the shipment is &#x60;ready&#x60;. &#x60;import_errors&#x60; holds the errors of the last failed import (&#x60;report_erp_import_failed&#x60;) that are still open: each line carries its own, and the header&#39;s list has the ones about the whole shipment; both are empty for a shipment with none. For a shipment that was exported, &#x60;exported_at&#x60; says when and &#x60;changes_since_export&#x60; lists what changed in the ERP figures since: header totals, invoice lines and pallet lines (each &#x60;{ field, before, after, packing_line_id }&#x60;, such as &#x60;pallet_lines.MSCU1234567/12.0.box_count&#x60;), so an ERP can show exactly what changed. A change to a pallet line names the line in &#x60;packing_line_id&#x60;, so a program can match it to the line without reading &#x60;field&#x60;. It is always present: empty for a shipment never exported, unchanged since, or &#x60;changed_since_export&#x60; only because a blocking check now fails. A shipment exported or confirmed before pallet lines were tracked reports only header totals and invoice lines until it is exported or confirmed again. For an ERP that books pallets by count, the grouped view (&#x60;grouping&#x60; &#x60;grouped&#x60;) folds the pallet lines into one row per group of identical lines (&#x60;ErpConsignmentGroup&#x60;), with the number of pallets, the boxes per pallet, the total boxes, the weights added up and the &#x60;packing_line_ids&#x60; in it. Lines are identical when every attribute the organization chose to keep lines apart is (by default every attribute the ERP reads, ERP article and sub-article codes included) and their pallets hold the same number of their boxes. That list is an organization setting, and so is \&quot;pallet ID\&quot;, which keeps each pallet a row of its own. The same list says which pallets are mixed: a pallet, told by its container and pallet number, is mixed when its lines differ in one of those attributes, so exactly when they are in more than one group. Every line says so in &#x60;mixed_pallet&#x60;, in both views, and a group counts its mixed pallets in &#x60;mixed_pallet_count&#x60;. An organization can label its mixed pallets (&#x60;mixed_pallet_label&#x60;, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;): a label once given to a pallet keeps its number when the packing list is corrected, and pallets with different labels are never one group. An organization switches the grouped view on in its settings; &#x60;grouping&#x60; in the request overrides the setting for one read, so an integration that names the view it parses is not affected by the setting. The response says which view it is in &#x60;grouping&#x60;. The grouped view presents the same pallet lines: &#x60;changes_since_export&#x60; is the same in both, and switching the setting never makes an exported shipment read as changed. &#x60;figures_version&#x60; names the figures this response gives, the same in both views: send it back with &#x60;record_erp_export&#x60; once the ERP has imported them. The header&#39;s &#x60;supplier&#x60; is the shipment&#39;s supplier with the ERP code that applies to it (the one chosen for the shipment, else the supplier&#39;s default), as &#x60;get_shipment&#x60; gives it. That code is part of &#x60;figures_version&#x60;: choosing another one changes the version, and, once an export recorded the code, lists &#x60;supplier.erp_code&#x60; in &#x60;changes_since_export&#x60;. So are &#x60;mixed_pallet&#x60; and &#x60;mixed_pallet_label&#x60;: a pallet that becomes mixed or stops being so, or whose label changes, changes the version and, for an export recorded since they exist, makes the shipment &#x60;changed_since_export&#x60;, with &#x60;pallet_lines.&lt;container&gt;/&lt;pallet&gt;.&lt;line&gt;.mixed_pallet&#x60; or &#x60;.mixed_pallet_label&#x60; in &#x60;changes_since_export&#x60;. Changing which attributes keep lines apart changes the rows of the grouped view and nothing else, unless it changes which pallets are mixed.
   * @param apiRequest {@link APIGetErpConsignmentRequest}
   * @param headers Optional headers to include in the request
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment getErpConsignment(APIGetErpConsignmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String grouping = apiRequest.grouping();
    return getErpConsignment(shipmentId, trackberryVersion, grouping, headers);
  }

  /**
   * Read a shipment&#39;s pallet lines flattened for an ERP import
   * Use this when an ERP integration imports a shipment: one flat row per visible packing line (current packing lists, plus pallets that belong to none, minus lines merged into another), each with its pallet and container, the pallet&#39;s box total (&#x60;pallet_box_count&#x60;), the shipment&#39;s origin country and the catalogue article it is. Rows are ordered by container number, pallet number and the line&#39;s place on the pallet. Not paged: it is bounded by one shipment. &#x60;article_code&#x60;, &#x60;sub_article_code&#x60; and &#x60;article_description&#x60; say which catalogue article the line is. For an organization that takes its ERP article codes from the product catalogue (a setting in Trackberry), a line is matched to the products that carry ERP article and sub-article numbers by its attributes: produce, variety, calibre, pack format, the shipment&#39;s origin country and the line&#39;s &#x60;organic&#x60;, each equal or not once normalized (the supplier&#39;s language, case, spacing and the way a weight is written do not count). An attribute the catalogue leaves out matches any value; a line whose &#x60;organic&#x60; is null matches only a product that leaves it out. When several sub-articles match, one wins only if it names every attribute the others name and more; two that each name something the other leaves out give no article. What a person mapped with &#x60;map_packing_line_article&#x60; wins over the catalogue&#39;s attributes. Such an organization&#39;s articles come only from the catalogue, never from invoice lines. For an organization on invoice lines, which is the default, the article is borrowed from the shipment&#39;s invoice lines that a person confirmed to an article: variety and calibre known and equal on both sides, the pack format agreeing where both have one, and everything that matches naming the same article; &#x60;sub_article_code&#x60; is then null. Either way a line with no match, or with two equally good ones, has null codes; they are never guessed. The header repeats &#x60;erp_reference&#x60; and &#x60;review_status&#x60;, so read this once the shipment is &#x60;ready&#x60;. &#x60;import_errors&#x60; holds the errors of the last failed import (&#x60;report_erp_import_failed&#x60;) that are still open: each line carries its own, and the header&#39;s list has the ones about the whole shipment; both are empty for a shipment with none. For a shipment that was exported, &#x60;exported_at&#x60; says when and &#x60;changes_since_export&#x60; lists what changed in the ERP figures since: header totals, invoice lines and pallet lines (each &#x60;{ field, before, after, packing_line_id }&#x60;, such as &#x60;pallet_lines.MSCU1234567/12.0.box_count&#x60;), so an ERP can show exactly what changed. A change to a pallet line names the line in &#x60;packing_line_id&#x60;, so a program can match it to the line without reading &#x60;field&#x60;. It is always present: empty for a shipment never exported, unchanged since, or &#x60;changed_since_export&#x60; only because a blocking check now fails. A shipment exported or confirmed before pallet lines were tracked reports only header totals and invoice lines until it is exported or confirmed again. For an ERP that books pallets by count, the grouped view (&#x60;grouping&#x60; &#x60;grouped&#x60;) folds the pallet lines into one row per group of identical lines (&#x60;ErpConsignmentGroup&#x60;), with the number of pallets, the boxes per pallet, the total boxes, the weights added up and the &#x60;packing_line_ids&#x60; in it. Lines are identical when every attribute the organization chose to keep lines apart is (by default every attribute the ERP reads, ERP article and sub-article codes included) and their pallets hold the same number of their boxes. That list is an organization setting, and so is \&quot;pallet ID\&quot;, which keeps each pallet a row of its own. The same list says which pallets are mixed: a pallet, told by its container and pallet number, is mixed when its lines differ in one of those attributes, so exactly when they are in more than one group. Every line says so in &#x60;mixed_pallet&#x60;, in both views, and a group counts its mixed pallets in &#x60;mixed_pallet_count&#x60;. An organization can label its mixed pallets (&#x60;mixed_pallet_label&#x60;, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;): a label once given to a pallet keeps its number when the packing list is corrected, and pallets with different labels are never one group. An organization switches the grouped view on in its settings; &#x60;grouping&#x60; in the request overrides the setting for one read, so an integration that names the view it parses is not affected by the setting. The response says which view it is in &#x60;grouping&#x60;. The grouped view presents the same pallet lines: &#x60;changes_since_export&#x60; is the same in both, and switching the setting never makes an exported shipment read as changed. &#x60;figures_version&#x60; names the figures this response gives, the same in both views: send it back with &#x60;record_erp_export&#x60; once the ERP has imported them. The header&#39;s &#x60;supplier&#x60; is the shipment&#39;s supplier with the ERP code that applies to it (the one chosen for the shipment, else the supplier&#39;s default), as &#x60;get_shipment&#x60; gives it. That code is part of &#x60;figures_version&#x60;: choosing another one changes the version, and, once an export recorded the code, lists &#x60;supplier.erp_code&#x60; in &#x60;changes_since_export&#x60;. So are &#x60;mixed_pallet&#x60; and &#x60;mixed_pallet_label&#x60;: a pallet that becomes mixed or stops being so, or whose label changes, changes the version and, for an export recorded since they exist, makes the shipment &#x60;changed_since_export&#x60;, with &#x60;pallet_lines.&lt;container&gt;/&lt;pallet&gt;.&lt;line&gt;.mixed_pallet&#x60; or &#x60;.mixed_pallet_label&#x60; in &#x60;changes_since_export&#x60;. Changing which attributes keep lines apart changes the rows of the grouped view and nothing else, unless it changes which pallets are mixed.
   * @param apiRequest {@link APIGetErpConsignmentRequest}
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> getErpConsignmentWithHttpInfo(APIGetErpConsignmentRequest apiRequest) throws ApiException {
    return getErpConsignmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Read a shipment&#39;s pallet lines flattened for an ERP import
   * Use this when an ERP integration imports a shipment: one flat row per visible packing line (current packing lists, plus pallets that belong to none, minus lines merged into another), each with its pallet and container, the pallet&#39;s box total (&#x60;pallet_box_count&#x60;), the shipment&#39;s origin country and the catalogue article it is. Rows are ordered by container number, pallet number and the line&#39;s place on the pallet. Not paged: it is bounded by one shipment. &#x60;article_code&#x60;, &#x60;sub_article_code&#x60; and &#x60;article_description&#x60; say which catalogue article the line is. For an organization that takes its ERP article codes from the product catalogue (a setting in Trackberry), a line is matched to the products that carry ERP article and sub-article numbers by its attributes: produce, variety, calibre, pack format, the shipment&#39;s origin country and the line&#39;s &#x60;organic&#x60;, each equal or not once normalized (the supplier&#39;s language, case, spacing and the way a weight is written do not count). An attribute the catalogue leaves out matches any value; a line whose &#x60;organic&#x60; is null matches only a product that leaves it out. When several sub-articles match, one wins only if it names every attribute the others name and more; two that each name something the other leaves out give no article. What a person mapped with &#x60;map_packing_line_article&#x60; wins over the catalogue&#39;s attributes. Such an organization&#39;s articles come only from the catalogue, never from invoice lines. For an organization on invoice lines, which is the default, the article is borrowed from the shipment&#39;s invoice lines that a person confirmed to an article: variety and calibre known and equal on both sides, the pack format agreeing where both have one, and everything that matches naming the same article; &#x60;sub_article_code&#x60; is then null. Either way a line with no match, or with two equally good ones, has null codes; they are never guessed. The header repeats &#x60;erp_reference&#x60; and &#x60;review_status&#x60;, so read this once the shipment is &#x60;ready&#x60;. &#x60;import_errors&#x60; holds the errors of the last failed import (&#x60;report_erp_import_failed&#x60;) that are still open: each line carries its own, and the header&#39;s list has the ones about the whole shipment; both are empty for a shipment with none. For a shipment that was exported, &#x60;exported_at&#x60; says when and &#x60;changes_since_export&#x60; lists what changed in the ERP figures since: header totals, invoice lines and pallet lines (each &#x60;{ field, before, after, packing_line_id }&#x60;, such as &#x60;pallet_lines.MSCU1234567/12.0.box_count&#x60;), so an ERP can show exactly what changed. A change to a pallet line names the line in &#x60;packing_line_id&#x60;, so a program can match it to the line without reading &#x60;field&#x60;. It is always present: empty for a shipment never exported, unchanged since, or &#x60;changed_since_export&#x60; only because a blocking check now fails. A shipment exported or confirmed before pallet lines were tracked reports only header totals and invoice lines until it is exported or confirmed again. For an ERP that books pallets by count, the grouped view (&#x60;grouping&#x60; &#x60;grouped&#x60;) folds the pallet lines into one row per group of identical lines (&#x60;ErpConsignmentGroup&#x60;), with the number of pallets, the boxes per pallet, the total boxes, the weights added up and the &#x60;packing_line_ids&#x60; in it. Lines are identical when every attribute the organization chose to keep lines apart is (by default every attribute the ERP reads, ERP article and sub-article codes included) and their pallets hold the same number of their boxes. That list is an organization setting, and so is \&quot;pallet ID\&quot;, which keeps each pallet a row of its own. The same list says which pallets are mixed: a pallet, told by its container and pallet number, is mixed when its lines differ in one of those attributes, so exactly when they are in more than one group. Every line says so in &#x60;mixed_pallet&#x60;, in both views, and a group counts its mixed pallets in &#x60;mixed_pallet_count&#x60;. An organization can label its mixed pallets (&#x60;mixed_pallet_label&#x60;, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;): a label once given to a pallet keeps its number when the packing list is corrected, and pallets with different labels are never one group. An organization switches the grouped view on in its settings; &#x60;grouping&#x60; in the request overrides the setting for one read, so an integration that names the view it parses is not affected by the setting. The response says which view it is in &#x60;grouping&#x60;. The grouped view presents the same pallet lines: &#x60;changes_since_export&#x60; is the same in both, and switching the setting never makes an exported shipment read as changed. &#x60;figures_version&#x60; names the figures this response gives, the same in both views: send it back with &#x60;record_erp_export&#x60; once the ERP has imported them. The header&#39;s &#x60;supplier&#x60; is the shipment&#39;s supplier with the ERP code that applies to it (the one chosen for the shipment, else the supplier&#39;s default), as &#x60;get_shipment&#x60; gives it. That code is part of &#x60;figures_version&#x60;: choosing another one changes the version, and, once an export recorded the code, lists &#x60;supplier.erp_code&#x60; in &#x60;changes_since_export&#x60;. So are &#x60;mixed_pallet&#x60; and &#x60;mixed_pallet_label&#x60;: a pallet that becomes mixed or stops being so, or whose label changes, changes the version and, for an export recorded since they exist, makes the shipment &#x60;changed_since_export&#x60;, with &#x60;pallet_lines.&lt;container&gt;/&lt;pallet&gt;.&lt;line&gt;.mixed_pallet&#x60; or &#x60;.mixed_pallet_label&#x60; in &#x60;changes_since_export&#x60;. Changing which attributes keep lines apart changes the rows of the grouped view and nothing else, unless it changes which pallets are mixed.
   * @param apiRequest {@link APIGetErpConsignmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> getErpConsignmentWithHttpInfo(APIGetErpConsignmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String grouping = apiRequest.grouping();
    return getErpConsignmentWithHttpInfo(shipmentId, trackberryVersion, grouping, headers);
  }

  /**
   * Read a shipment&#39;s pallet lines flattened for an ERP import
   * Use this when an ERP integration imports a shipment: one flat row per visible packing line (current packing lists, plus pallets that belong to none, minus lines merged into another), each with its pallet and container, the pallet&#39;s box total (&#x60;pallet_box_count&#x60;), the shipment&#39;s origin country and the catalogue article it is. Rows are ordered by container number, pallet number and the line&#39;s place on the pallet. Not paged: it is bounded by one shipment. &#x60;article_code&#x60;, &#x60;sub_article_code&#x60; and &#x60;article_description&#x60; say which catalogue article the line is. For an organization that takes its ERP article codes from the product catalogue (a setting in Trackberry), a line is matched to the products that carry ERP article and sub-article numbers by its attributes: produce, variety, calibre, pack format, the shipment&#39;s origin country and the line&#39;s &#x60;organic&#x60;, each equal or not once normalized (the supplier&#39;s language, case, spacing and the way a weight is written do not count). An attribute the catalogue leaves out matches any value; a line whose &#x60;organic&#x60; is null matches only a product that leaves it out. When several sub-articles match, one wins only if it names every attribute the others name and more; two that each name something the other leaves out give no article. What a person mapped with &#x60;map_packing_line_article&#x60; wins over the catalogue&#39;s attributes. Such an organization&#39;s articles come only from the catalogue, never from invoice lines. For an organization on invoice lines, which is the default, the article is borrowed from the shipment&#39;s invoice lines that a person confirmed to an article: variety and calibre known and equal on both sides, the pack format agreeing where both have one, and everything that matches naming the same article; &#x60;sub_article_code&#x60; is then null. Either way a line with no match, or with two equally good ones, has null codes; they are never guessed. The header repeats &#x60;erp_reference&#x60; and &#x60;review_status&#x60;, so read this once the shipment is &#x60;ready&#x60;. &#x60;import_errors&#x60; holds the errors of the last failed import (&#x60;report_erp_import_failed&#x60;) that are still open: each line carries its own, and the header&#39;s list has the ones about the whole shipment; both are empty for a shipment with none. For a shipment that was exported, &#x60;exported_at&#x60; says when and &#x60;changes_since_export&#x60; lists what changed in the ERP figures since: header totals, invoice lines and pallet lines (each &#x60;{ field, before, after, packing_line_id }&#x60;, such as &#x60;pallet_lines.MSCU1234567/12.0.box_count&#x60;), so an ERP can show exactly what changed. A change to a pallet line names the line in &#x60;packing_line_id&#x60;, so a program can match it to the line without reading &#x60;field&#x60;. It is always present: empty for a shipment never exported, unchanged since, or &#x60;changed_since_export&#x60; only because a blocking check now fails. A shipment exported or confirmed before pallet lines were tracked reports only header totals and invoice lines until it is exported or confirmed again. For an ERP that books pallets by count, the grouped view (&#x60;grouping&#x60; &#x60;grouped&#x60;) folds the pallet lines into one row per group of identical lines (&#x60;ErpConsignmentGroup&#x60;), with the number of pallets, the boxes per pallet, the total boxes, the weights added up and the &#x60;packing_line_ids&#x60; in it. Lines are identical when every attribute the organization chose to keep lines apart is (by default every attribute the ERP reads, ERP article and sub-article codes included) and their pallets hold the same number of their boxes. That list is an organization setting, and so is \&quot;pallet ID\&quot;, which keeps each pallet a row of its own. The same list says which pallets are mixed: a pallet, told by its container and pallet number, is mixed when its lines differ in one of those attributes, so exactly when they are in more than one group. Every line says so in &#x60;mixed_pallet&#x60;, in both views, and a group counts its mixed pallets in &#x60;mixed_pallet_count&#x60;. An organization can label its mixed pallets (&#x60;mixed_pallet_label&#x60;, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;): a label once given to a pallet keeps its number when the packing list is corrected, and pallets with different labels are never one group. An organization switches the grouped view on in its settings; &#x60;grouping&#x60; in the request overrides the setting for one read, so an integration that names the view it parses is not affected by the setting. The response says which view it is in &#x60;grouping&#x60;. The grouped view presents the same pallet lines: &#x60;changes_since_export&#x60; is the same in both, and switching the setting never makes an exported shipment read as changed. &#x60;figures_version&#x60; names the figures this response gives, the same in both views: send it back with &#x60;record_erp_export&#x60; once the ERP has imported them. The header&#39;s &#x60;supplier&#x60; is the shipment&#39;s supplier with the ERP code that applies to it (the one chosen for the shipment, else the supplier&#39;s default), as &#x60;get_shipment&#x60; gives it. That code is part of &#x60;figures_version&#x60;: choosing another one changes the version, and, once an export recorded the code, lists &#x60;supplier.erp_code&#x60; in &#x60;changes_since_export&#x60;. So are &#x60;mixed_pallet&#x60; and &#x60;mixed_pallet_label&#x60;: a pallet that becomes mixed or stops being so, or whose label changes, changes the version and, for an export recorded since they exist, makes the shipment &#x60;changed_since_export&#x60;, with &#x60;pallet_lines.&lt;container&gt;/&lt;pallet&gt;.&lt;line&gt;.mixed_pallet&#x60; or &#x60;.mixed_pallet_label&#x60; in &#x60;changes_since_export&#x60;. Changing which attributes keep lines apart changes the rows of the grouped view and nothing else, unless it changes which pallets are mixed.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param grouping &#x60;pallet_lines&#x60; for one row per packing line, &#x60;grouped&#x60; for one row per group of identical pallet lines. Omit it to follow the organization&#39;s setting, which is &#x60;pallet_lines&#x60; unless an admin changed it. Anything else is a 400. (optional)
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment getErpConsignment(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String grouping) throws ApiException {
    return getErpConsignment(shipmentId, trackberryVersion, grouping, null);
  }

  /**
   * Read a shipment&#39;s pallet lines flattened for an ERP import
   * Use this when an ERP integration imports a shipment: one flat row per visible packing line (current packing lists, plus pallets that belong to none, minus lines merged into another), each with its pallet and container, the pallet&#39;s box total (&#x60;pallet_box_count&#x60;), the shipment&#39;s origin country and the catalogue article it is. Rows are ordered by container number, pallet number and the line&#39;s place on the pallet. Not paged: it is bounded by one shipment. &#x60;article_code&#x60;, &#x60;sub_article_code&#x60; and &#x60;article_description&#x60; say which catalogue article the line is. For an organization that takes its ERP article codes from the product catalogue (a setting in Trackberry), a line is matched to the products that carry ERP article and sub-article numbers by its attributes: produce, variety, calibre, pack format, the shipment&#39;s origin country and the line&#39;s &#x60;organic&#x60;, each equal or not once normalized (the supplier&#39;s language, case, spacing and the way a weight is written do not count). An attribute the catalogue leaves out matches any value; a line whose &#x60;organic&#x60; is null matches only a product that leaves it out. When several sub-articles match, one wins only if it names every attribute the others name and more; two that each name something the other leaves out give no article. What a person mapped with &#x60;map_packing_line_article&#x60; wins over the catalogue&#39;s attributes. Such an organization&#39;s articles come only from the catalogue, never from invoice lines. For an organization on invoice lines, which is the default, the article is borrowed from the shipment&#39;s invoice lines that a person confirmed to an article: variety and calibre known and equal on both sides, the pack format agreeing where both have one, and everything that matches naming the same article; &#x60;sub_article_code&#x60; is then null. Either way a line with no match, or with two equally good ones, has null codes; they are never guessed. The header repeats &#x60;erp_reference&#x60; and &#x60;review_status&#x60;, so read this once the shipment is &#x60;ready&#x60;. &#x60;import_errors&#x60; holds the errors of the last failed import (&#x60;report_erp_import_failed&#x60;) that are still open: each line carries its own, and the header&#39;s list has the ones about the whole shipment; both are empty for a shipment with none. For a shipment that was exported, &#x60;exported_at&#x60; says when and &#x60;changes_since_export&#x60; lists what changed in the ERP figures since: header totals, invoice lines and pallet lines (each &#x60;{ field, before, after, packing_line_id }&#x60;, such as &#x60;pallet_lines.MSCU1234567/12.0.box_count&#x60;), so an ERP can show exactly what changed. A change to a pallet line names the line in &#x60;packing_line_id&#x60;, so a program can match it to the line without reading &#x60;field&#x60;. It is always present: empty for a shipment never exported, unchanged since, or &#x60;changed_since_export&#x60; only because a blocking check now fails. A shipment exported or confirmed before pallet lines were tracked reports only header totals and invoice lines until it is exported or confirmed again. For an ERP that books pallets by count, the grouped view (&#x60;grouping&#x60; &#x60;grouped&#x60;) folds the pallet lines into one row per group of identical lines (&#x60;ErpConsignmentGroup&#x60;), with the number of pallets, the boxes per pallet, the total boxes, the weights added up and the &#x60;packing_line_ids&#x60; in it. Lines are identical when every attribute the organization chose to keep lines apart is (by default every attribute the ERP reads, ERP article and sub-article codes included) and their pallets hold the same number of their boxes. That list is an organization setting, and so is \&quot;pallet ID\&quot;, which keeps each pallet a row of its own. The same list says which pallets are mixed: a pallet, told by its container and pallet number, is mixed when its lines differ in one of those attributes, so exactly when they are in more than one group. Every line says so in &#x60;mixed_pallet&#x60;, in both views, and a group counts its mixed pallets in &#x60;mixed_pallet_count&#x60;. An organization can label its mixed pallets (&#x60;mixed_pallet_label&#x60;, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;): a label once given to a pallet keeps its number when the packing list is corrected, and pallets with different labels are never one group. An organization switches the grouped view on in its settings; &#x60;grouping&#x60; in the request overrides the setting for one read, so an integration that names the view it parses is not affected by the setting. The response says which view it is in &#x60;grouping&#x60;. The grouped view presents the same pallet lines: &#x60;changes_since_export&#x60; is the same in both, and switching the setting never makes an exported shipment read as changed. &#x60;figures_version&#x60; names the figures this response gives, the same in both views: send it back with &#x60;record_erp_export&#x60; once the ERP has imported them. The header&#39;s &#x60;supplier&#x60; is the shipment&#39;s supplier with the ERP code that applies to it (the one chosen for the shipment, else the supplier&#39;s default), as &#x60;get_shipment&#x60; gives it. That code is part of &#x60;figures_version&#x60;: choosing another one changes the version, and, once an export recorded the code, lists &#x60;supplier.erp_code&#x60; in &#x60;changes_since_export&#x60;. So are &#x60;mixed_pallet&#x60; and &#x60;mixed_pallet_label&#x60;: a pallet that becomes mixed or stops being so, or whose label changes, changes the version and, for an export recorded since they exist, makes the shipment &#x60;changed_since_export&#x60;, with &#x60;pallet_lines.&lt;container&gt;/&lt;pallet&gt;.&lt;line&gt;.mixed_pallet&#x60; or &#x60;.mixed_pallet_label&#x60; in &#x60;changes_since_export&#x60;. Changing which attributes keep lines apart changes the rows of the grouped view and nothing else, unless it changes which pallets are mixed.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param grouping &#x60;pallet_lines&#x60; for one row per packing line, &#x60;grouped&#x60; for one row per group of identical pallet lines. Omit it to follow the organization&#39;s setting, which is &#x60;pallet_lines&#x60; unless an admin changed it. Anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment getErpConsignment(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String grouping, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpConsignment> localVarResponse = getErpConsignmentWithHttpInfo(shipmentId, trackberryVersion, grouping, headers);
    return localVarResponse.getData();
  }

  /**
   * Read a shipment&#39;s pallet lines flattened for an ERP import
   * Use this when an ERP integration imports a shipment: one flat row per visible packing line (current packing lists, plus pallets that belong to none, minus lines merged into another), each with its pallet and container, the pallet&#39;s box total (&#x60;pallet_box_count&#x60;), the shipment&#39;s origin country and the catalogue article it is. Rows are ordered by container number, pallet number and the line&#39;s place on the pallet. Not paged: it is bounded by one shipment. &#x60;article_code&#x60;, &#x60;sub_article_code&#x60; and &#x60;article_description&#x60; say which catalogue article the line is. For an organization that takes its ERP article codes from the product catalogue (a setting in Trackberry), a line is matched to the products that carry ERP article and sub-article numbers by its attributes: produce, variety, calibre, pack format, the shipment&#39;s origin country and the line&#39;s &#x60;organic&#x60;, each equal or not once normalized (the supplier&#39;s language, case, spacing and the way a weight is written do not count). An attribute the catalogue leaves out matches any value; a line whose &#x60;organic&#x60; is null matches only a product that leaves it out. When several sub-articles match, one wins only if it names every attribute the others name and more; two that each name something the other leaves out give no article. What a person mapped with &#x60;map_packing_line_article&#x60; wins over the catalogue&#39;s attributes. Such an organization&#39;s articles come only from the catalogue, never from invoice lines. For an organization on invoice lines, which is the default, the article is borrowed from the shipment&#39;s invoice lines that a person confirmed to an article: variety and calibre known and equal on both sides, the pack format agreeing where both have one, and everything that matches naming the same article; &#x60;sub_article_code&#x60; is then null. Either way a line with no match, or with two equally good ones, has null codes; they are never guessed. The header repeats &#x60;erp_reference&#x60; and &#x60;review_status&#x60;, so read this once the shipment is &#x60;ready&#x60;. &#x60;import_errors&#x60; holds the errors of the last failed import (&#x60;report_erp_import_failed&#x60;) that are still open: each line carries its own, and the header&#39;s list has the ones about the whole shipment; both are empty for a shipment with none. For a shipment that was exported, &#x60;exported_at&#x60; says when and &#x60;changes_since_export&#x60; lists what changed in the ERP figures since: header totals, invoice lines and pallet lines (each &#x60;{ field, before, after, packing_line_id }&#x60;, such as &#x60;pallet_lines.MSCU1234567/12.0.box_count&#x60;), so an ERP can show exactly what changed. A change to a pallet line names the line in &#x60;packing_line_id&#x60;, so a program can match it to the line without reading &#x60;field&#x60;. It is always present: empty for a shipment never exported, unchanged since, or &#x60;changed_since_export&#x60; only because a blocking check now fails. A shipment exported or confirmed before pallet lines were tracked reports only header totals and invoice lines until it is exported or confirmed again. For an ERP that books pallets by count, the grouped view (&#x60;grouping&#x60; &#x60;grouped&#x60;) folds the pallet lines into one row per group of identical lines (&#x60;ErpConsignmentGroup&#x60;), with the number of pallets, the boxes per pallet, the total boxes, the weights added up and the &#x60;packing_line_ids&#x60; in it. Lines are identical when every attribute the organization chose to keep lines apart is (by default every attribute the ERP reads, ERP article and sub-article codes included) and their pallets hold the same number of their boxes. That list is an organization setting, and so is \&quot;pallet ID\&quot;, which keeps each pallet a row of its own. The same list says which pallets are mixed: a pallet, told by its container and pallet number, is mixed when its lines differ in one of those attributes, so exactly when they are in more than one group. Every line says so in &#x60;mixed_pallet&#x60;, in both views, and a group counts its mixed pallets in &#x60;mixed_pallet_count&#x60;. An organization can label its mixed pallets (&#x60;mixed_pallet_label&#x60;, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;): a label once given to a pallet keeps its number when the packing list is corrected, and pallets with different labels are never one group. An organization switches the grouped view on in its settings; &#x60;grouping&#x60; in the request overrides the setting for one read, so an integration that names the view it parses is not affected by the setting. The response says which view it is in &#x60;grouping&#x60;. The grouped view presents the same pallet lines: &#x60;changes_since_export&#x60; is the same in both, and switching the setting never makes an exported shipment read as changed. &#x60;figures_version&#x60; names the figures this response gives, the same in both views: send it back with &#x60;record_erp_export&#x60; once the ERP has imported them. The header&#39;s &#x60;supplier&#x60; is the shipment&#39;s supplier with the ERP code that applies to it (the one chosen for the shipment, else the supplier&#39;s default), as &#x60;get_shipment&#x60; gives it. That code is part of &#x60;figures_version&#x60;: choosing another one changes the version, and, once an export recorded the code, lists &#x60;supplier.erp_code&#x60; in &#x60;changes_since_export&#x60;. So are &#x60;mixed_pallet&#x60; and &#x60;mixed_pallet_label&#x60;: a pallet that becomes mixed or stops being so, or whose label changes, changes the version and, for an export recorded since they exist, makes the shipment &#x60;changed_since_export&#x60;, with &#x60;pallet_lines.&lt;container&gt;/&lt;pallet&gt;.&lt;line&gt;.mixed_pallet&#x60; or &#x60;.mixed_pallet_label&#x60; in &#x60;changes_since_export&#x60;. Changing which attributes keep lines apart changes the rows of the grouped view and nothing else, unless it changes which pallets are mixed.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param grouping &#x60;pallet_lines&#x60; for one row per packing line, &#x60;grouped&#x60; for one row per group of identical pallet lines. Omit it to follow the organization&#39;s setting, which is &#x60;pallet_lines&#x60; unless an admin changed it. Anything else is a 400. (optional)
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> getErpConsignmentWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String grouping) throws ApiException {
    return getErpConsignmentWithHttpInfo(shipmentId, trackberryVersion, grouping, null);
  }

  /**
   * Read a shipment&#39;s pallet lines flattened for an ERP import
   * Use this when an ERP integration imports a shipment: one flat row per visible packing line (current packing lists, plus pallets that belong to none, minus lines merged into another), each with its pallet and container, the pallet&#39;s box total (&#x60;pallet_box_count&#x60;), the shipment&#39;s origin country and the catalogue article it is. Rows are ordered by container number, pallet number and the line&#39;s place on the pallet. Not paged: it is bounded by one shipment. &#x60;article_code&#x60;, &#x60;sub_article_code&#x60; and &#x60;article_description&#x60; say which catalogue article the line is. For an organization that takes its ERP article codes from the product catalogue (a setting in Trackberry), a line is matched to the products that carry ERP article and sub-article numbers by its attributes: produce, variety, calibre, pack format, the shipment&#39;s origin country and the line&#39;s &#x60;organic&#x60;, each equal or not once normalized (the supplier&#39;s language, case, spacing and the way a weight is written do not count). An attribute the catalogue leaves out matches any value; a line whose &#x60;organic&#x60; is null matches only a product that leaves it out. When several sub-articles match, one wins only if it names every attribute the others name and more; two that each name something the other leaves out give no article. What a person mapped with &#x60;map_packing_line_article&#x60; wins over the catalogue&#39;s attributes. Such an organization&#39;s articles come only from the catalogue, never from invoice lines. For an organization on invoice lines, which is the default, the article is borrowed from the shipment&#39;s invoice lines that a person confirmed to an article: variety and calibre known and equal on both sides, the pack format agreeing where both have one, and everything that matches naming the same article; &#x60;sub_article_code&#x60; is then null. Either way a line with no match, or with two equally good ones, has null codes; they are never guessed. The header repeats &#x60;erp_reference&#x60; and &#x60;review_status&#x60;, so read this once the shipment is &#x60;ready&#x60;. &#x60;import_errors&#x60; holds the errors of the last failed import (&#x60;report_erp_import_failed&#x60;) that are still open: each line carries its own, and the header&#39;s list has the ones about the whole shipment; both are empty for a shipment with none. For a shipment that was exported, &#x60;exported_at&#x60; says when and &#x60;changes_since_export&#x60; lists what changed in the ERP figures since: header totals, invoice lines and pallet lines (each &#x60;{ field, before, after, packing_line_id }&#x60;, such as &#x60;pallet_lines.MSCU1234567/12.0.box_count&#x60;), so an ERP can show exactly what changed. A change to a pallet line names the line in &#x60;packing_line_id&#x60;, so a program can match it to the line without reading &#x60;field&#x60;. It is always present: empty for a shipment never exported, unchanged since, or &#x60;changed_since_export&#x60; only because a blocking check now fails. A shipment exported or confirmed before pallet lines were tracked reports only header totals and invoice lines until it is exported or confirmed again. For an ERP that books pallets by count, the grouped view (&#x60;grouping&#x60; &#x60;grouped&#x60;) folds the pallet lines into one row per group of identical lines (&#x60;ErpConsignmentGroup&#x60;), with the number of pallets, the boxes per pallet, the total boxes, the weights added up and the &#x60;packing_line_ids&#x60; in it. Lines are identical when every attribute the organization chose to keep lines apart is (by default every attribute the ERP reads, ERP article and sub-article codes included) and their pallets hold the same number of their boxes. That list is an organization setting, and so is \&quot;pallet ID\&quot;, which keeps each pallet a row of its own. The same list says which pallets are mixed: a pallet, told by its container and pallet number, is mixed when its lines differ in one of those attributes, so exactly when they are in more than one group. Every line says so in &#x60;mixed_pallet&#x60;, in both views, and a group counts its mixed pallets in &#x60;mixed_pallet_count&#x60;. An organization can label its mixed pallets (&#x60;mixed_pallet_label&#x60;, such as &#x60;Mix 1&#x60;, &#x60;Mix P15&#x60; or &#x60;Mix 1: 70/75+80/85&#x60;): a label once given to a pallet keeps its number when the packing list is corrected, and pallets with different labels are never one group. An organization switches the grouped view on in its settings; &#x60;grouping&#x60; in the request overrides the setting for one read, so an integration that names the view it parses is not affected by the setting. The response says which view it is in &#x60;grouping&#x60;. The grouped view presents the same pallet lines: &#x60;changes_since_export&#x60; is the same in both, and switching the setting never makes an exported shipment read as changed. &#x60;figures_version&#x60; names the figures this response gives, the same in both views: send it back with &#x60;record_erp_export&#x60; once the ERP has imported them. The header&#39;s &#x60;supplier&#x60; is the shipment&#39;s supplier with the ERP code that applies to it (the one chosen for the shipment, else the supplier&#39;s default), as &#x60;get_shipment&#x60; gives it. That code is part of &#x60;figures_version&#x60;: choosing another one changes the version, and, once an export recorded the code, lists &#x60;supplier.erp_code&#x60; in &#x60;changes_since_export&#x60;. So are &#x60;mixed_pallet&#x60; and &#x60;mixed_pallet_label&#x60;: a pallet that becomes mixed or stops being so, or whose label changes, changes the version and, for an export recorded since they exist, makes the shipment &#x60;changed_since_export&#x60;, with &#x60;pallet_lines.&lt;container&gt;/&lt;pallet&gt;.&lt;line&gt;.mixed_pallet&#x60; or &#x60;.mixed_pallet_label&#x60; in &#x60;changes_since_export&#x60;. Changing which attributes keep lines apart changes the rows of the grouped view and nothing else, unless it changes which pallets are mixed.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param grouping &#x60;pallet_lines&#x60; for one row per packing line, &#x60;grouped&#x60; for one row per group of identical pallet lines. Omit it to follow the organization&#39;s setting, which is &#x60;pallet_lines&#x60; unless an admin changed it. Anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> getErpConsignmentWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String grouping, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getErpConsignmentRequestBuilder(shipmentId, trackberryVersion, grouping, headers);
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
          throw getApiException("getErpConsignment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpConsignment>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpConsignment responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpConsignment>() {});
        

        return new ApiResponse<ErpConsignment>(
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

  private HttpRequest.Builder getErpConsignmentRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String grouping, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling getErpConsignment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_consignment"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "grouping";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("grouping", grouping));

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


  public static final class APIGetErpConsignmentRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String grouping; // &#x60;pallet_lines&#x60; for one row per packing line, &#x60;grouped&#x60; for one row per group of identical pallet lines. Omit it to follow the organization&#39;s setting, which is &#x60;pallet_lines&#x60; unless an admin changed it. Anything else is a 400. (optional)

    private APIGetErpConsignmentRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.grouping = builder.grouping;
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
    public String grouping() {
      return grouping;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String shipmentId;
      private String trackberryVersion;
      private String grouping;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder grouping(@jakarta.annotation.Nullable String grouping) {
        this.grouping = grouping;
        return this;
      }
      public APIGetErpConsignmentRequest build() {
        return new APIGetErpConsignmentRequest(this);
      }
    }
  }

  /**
   * Get one shipment
   * Use this when you already have a shipment id and want its current state: status, ETAs, route, carrier, tracking health, parties, produce, cargo totals, containers, labels and check counts. Archived shipments are still found. For tracking events and ETA history use &#x60;get_shipment_timeline&#x60;; for demurrage and detention use &#x60;get_shipment_free_time&#x60;.
   * @param apiRequest {@link APIGetShipmentRequest}
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment getShipment(APIGetShipmentRequest apiRequest) throws ApiException {
    return getShipment(apiRequest, null);
  }

  /**
   * Get one shipment
   * Use this when you already have a shipment id and want its current state: status, ETAs, route, carrier, tracking health, parties, produce, cargo totals, containers, labels and check counts. Archived shipments are still found. For tracking events and ETA history use &#x60;get_shipment_timeline&#x60;; for demurrage and detention use &#x60;get_shipment_free_time&#x60;.
   * @param apiRequest {@link APIGetShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment getShipment(APIGetShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getShipment(id, trackberryVersion, headers);
  }

  /**
   * Get one shipment
   * Use this when you already have a shipment id and want its current state: status, ETAs, route, carrier, tracking health, parties, produce, cargo totals, containers, labels and check counts. Archived shipments are still found. For tracking events and ETA history use &#x60;get_shipment_timeline&#x60;; for demurrage and detention use &#x60;get_shipment_free_time&#x60;.
   * @param apiRequest {@link APIGetShipmentRequest}
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> getShipmentWithHttpInfo(APIGetShipmentRequest apiRequest) throws ApiException {
    return getShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Get one shipment
   * Use this when you already have a shipment id and want its current state: status, ETAs, route, carrier, tracking health, parties, produce, cargo totals, containers, labels and check counts. Archived shipments are still found. For tracking events and ETA history use &#x60;get_shipment_timeline&#x60;; for demurrage and detention use &#x60;get_shipment_free_time&#x60;.
   * @param apiRequest {@link APIGetShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> getShipmentWithHttpInfo(APIGetShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getShipmentWithHttpInfo(id, trackberryVersion, headers);
  }

  /**
   * Get one shipment
   * Use this when you already have a shipment id and want its current state: status, ETAs, route, carrier, tracking health, parties, produce, cargo totals, containers, labels and check counts. Archived shipments are still found. For tracking events and ETA history use &#x60;get_shipment_timeline&#x60;; for demurrage and detention use &#x60;get_shipment_free_time&#x60;.
   * @param id The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment getShipment(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getShipment(id, trackberryVersion, null);
  }

  /**
   * Get one shipment
   * Use this when you already have a shipment id and want its current state: status, ETAs, route, carrier, tracking health, parties, produce, cargo totals, containers, labels and check counts. Archived shipments are still found. For tracking events and ETA history use &#x60;get_shipment_timeline&#x60;; for demurrage and detention use &#x60;get_shipment_free_time&#x60;.
   * @param id The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Shipment
   * @throws ApiException if fails to make API call
   */
  public Shipment getShipment(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<Shipment> localVarResponse = getShipmentWithHttpInfo(id, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get one shipment
   * Use this when you already have a shipment id and want its current state: status, ETAs, route, carrier, tracking health, parties, produce, cargo totals, containers, labels and check counts. Archived shipments are still found. For tracking events and ETA history use &#x60;get_shipment_timeline&#x60;; for demurrage and detention use &#x60;get_shipment_free_time&#x60;.
   * @param id The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> getShipmentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getShipmentWithHttpInfo(id, trackberryVersion, null);
  }

  /**
   * Get one shipment
   * Use this when you already have a shipment id and want its current state: status, ETAs, route, carrier, tracking health, parties, produce, cargo totals, containers, labels and check counts. Archived shipments are still found. For tracking events and ETA history use &#x60;get_shipment_timeline&#x60;; for demurrage and detention use &#x60;get_shipment_free_time&#x60;.
   * @param id The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Shipment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Shipment> getShipmentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getShipmentRequestBuilder(id, trackberryVersion, headers);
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
          throw getApiException("getShipment", localVarResponse);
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

  private HttpRequest.Builder getShipmentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling getShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{id}"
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


  public static final class APIGetShipmentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetShipmentRequest(Builder builder) {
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
      public APIGetShipmentRequest build() {
        return new APIGetShipmentRequest(this);
      }
    }
  }

  /**
   * Get the map data of a shipment
   * Use this to draw a shipment&#39;s voyage on a map: the sea or air route split into the part already travelled and the part remaining, the carrier&#39;s ports, the vessel&#39;s upcoming calls, the recorded position trail and the vessel marker. It is the data behind the map on the shipment&#39;s page in Trackberry. Long lines are thinned and coordinates rounded to four decimals. When the carrier has published nothing to draw, &#x60;map&#x60; has the same shape and draws the shipment&#39;s legs between the places its own located tracking events put their ends; it is null only when nothing can be placed. Not paged.
   * @param apiRequest {@link APIGetShipmentMapRequest}
   * @return ShipmentMap
   * @throws ApiException if fails to make API call
   */
  public ShipmentMap getShipmentMap(APIGetShipmentMapRequest apiRequest) throws ApiException {
    return getShipmentMap(apiRequest, null);
  }

  /**
   * Get the map data of a shipment
   * Use this to draw a shipment&#39;s voyage on a map: the sea or air route split into the part already travelled and the part remaining, the carrier&#39;s ports, the vessel&#39;s upcoming calls, the recorded position trail and the vessel marker. It is the data behind the map on the shipment&#39;s page in Trackberry. Long lines are thinned and coordinates rounded to four decimals. When the carrier has published nothing to draw, &#x60;map&#x60; has the same shape and draws the shipment&#39;s legs between the places its own located tracking events put their ends; it is null only when nothing can be placed. Not paged.
   * @param apiRequest {@link APIGetShipmentMapRequest}
   * @param headers Optional headers to include in the request
   * @return ShipmentMap
   * @throws ApiException if fails to make API call
   */
  public ShipmentMap getShipmentMap(APIGetShipmentMapRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getShipmentMap(shipmentId, trackberryVersion, headers);
  }

  /**
   * Get the map data of a shipment
   * Use this to draw a shipment&#39;s voyage on a map: the sea or air route split into the part already travelled and the part remaining, the carrier&#39;s ports, the vessel&#39;s upcoming calls, the recorded position trail and the vessel marker. It is the data behind the map on the shipment&#39;s page in Trackberry. Long lines are thinned and coordinates rounded to four decimals. When the carrier has published nothing to draw, &#x60;map&#x60; has the same shape and draws the shipment&#39;s legs between the places its own located tracking events put their ends; it is null only when nothing can be placed. Not paged.
   * @param apiRequest {@link APIGetShipmentMapRequest}
   * @return ApiResponse&lt;ShipmentMap&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentMap> getShipmentMapWithHttpInfo(APIGetShipmentMapRequest apiRequest) throws ApiException {
    return getShipmentMapWithHttpInfo(apiRequest, null);
  }

  /**
   * Get the map data of a shipment
   * Use this to draw a shipment&#39;s voyage on a map: the sea or air route split into the part already travelled and the part remaining, the carrier&#39;s ports, the vessel&#39;s upcoming calls, the recorded position trail and the vessel marker. It is the data behind the map on the shipment&#39;s page in Trackberry. Long lines are thinned and coordinates rounded to four decimals. When the carrier has published nothing to draw, &#x60;map&#x60; has the same shape and draws the shipment&#39;s legs between the places its own located tracking events put their ends; it is null only when nothing can be placed. Not paged.
   * @param apiRequest {@link APIGetShipmentMapRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentMap&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentMap> getShipmentMapWithHttpInfo(APIGetShipmentMapRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getShipmentMapWithHttpInfo(shipmentId, trackberryVersion, headers);
  }

  /**
   * Get the map data of a shipment
   * Use this to draw a shipment&#39;s voyage on a map: the sea or air route split into the part already travelled and the part remaining, the carrier&#39;s ports, the vessel&#39;s upcoming calls, the recorded position trail and the vessel marker. It is the data behind the map on the shipment&#39;s page in Trackberry. Long lines are thinned and coordinates rounded to four decimals. When the carrier has published nothing to draw, &#x60;map&#x60; has the same shape and draws the shipment&#39;s legs between the places its own located tracking events put their ends; it is null only when nothing can be placed. Not paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ShipmentMap
   * @throws ApiException if fails to make API call
   */
  public ShipmentMap getShipmentMap(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getShipmentMap(shipmentId, trackberryVersion, null);
  }

  /**
   * Get the map data of a shipment
   * Use this to draw a shipment&#39;s voyage on a map: the sea or air route split into the part already travelled and the part remaining, the carrier&#39;s ports, the vessel&#39;s upcoming calls, the recorded position trail and the vessel marker. It is the data behind the map on the shipment&#39;s page in Trackberry. Long lines are thinned and coordinates rounded to four decimals. When the carrier has published nothing to draw, &#x60;map&#x60; has the same shape and draws the shipment&#39;s legs between the places its own located tracking events put their ends; it is null only when nothing can be placed. Not paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ShipmentMap
   * @throws ApiException if fails to make API call
   */
  public ShipmentMap getShipmentMap(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<ShipmentMap> localVarResponse = getShipmentMapWithHttpInfo(shipmentId, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get the map data of a shipment
   * Use this to draw a shipment&#39;s voyage on a map: the sea or air route split into the part already travelled and the part remaining, the carrier&#39;s ports, the vessel&#39;s upcoming calls, the recorded position trail and the vessel marker. It is the data behind the map on the shipment&#39;s page in Trackberry. Long lines are thinned and coordinates rounded to four decimals. When the carrier has published nothing to draw, &#x60;map&#x60; has the same shape and draws the shipment&#39;s legs between the places its own located tracking events put their ends; it is null only when nothing can be placed. Not paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;ShipmentMap&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentMap> getShipmentMapWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getShipmentMapWithHttpInfo(shipmentId, trackberryVersion, null);
  }

  /**
   * Get the map data of a shipment
   * Use this to draw a shipment&#39;s voyage on a map: the sea or air route split into the part already travelled and the part remaining, the carrier&#39;s ports, the vessel&#39;s upcoming calls, the recorded position trail and the vessel marker. It is the data behind the map on the shipment&#39;s page in Trackberry. Long lines are thinned and coordinates rounded to four decimals. When the carrier has published nothing to draw, &#x60;map&#x60; has the same shape and draws the shipment&#39;s legs between the places its own located tracking events put their ends; it is null only when nothing can be placed. Not paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentMap&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentMap> getShipmentMapWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getShipmentMapRequestBuilder(shipmentId, trackberryVersion, headers);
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
          throw getApiException("getShipmentMap", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ShipmentMap>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ShipmentMap responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ShipmentMap>() {});
        

        return new ApiResponse<ShipmentMap>(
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

  private HttpRequest.Builder getShipmentMapRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling getShipmentMap");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/map"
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


  public static final class APIGetShipmentMapRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetShipmentMapRequest(Builder builder) {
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
      public APIGetShipmentMapRequest build() {
        return new APIGetShipmentMapRequest(this);
      }
    }
  }

  /**
   * Get the route, tracking events and ETA revisions of a shipment
   * Use this to answer \&quot;where is it and what happened\&quot; and \&quot;how has the ETA moved\&quot;. Returns the route legs in order, every tracking event (both events that happened and estimated ones, oldest first) and every recorded revision of the estimated arrival, oldest first. Not paged.
   * @param apiRequest {@link APIGetShipmentTimelineRequest}
   * @return Timeline
   * @throws ApiException if fails to make API call
   */
  public Timeline getShipmentTimeline(APIGetShipmentTimelineRequest apiRequest) throws ApiException {
    return getShipmentTimeline(apiRequest, null);
  }

  /**
   * Get the route, tracking events and ETA revisions of a shipment
   * Use this to answer \&quot;where is it and what happened\&quot; and \&quot;how has the ETA moved\&quot;. Returns the route legs in order, every tracking event (both events that happened and estimated ones, oldest first) and every recorded revision of the estimated arrival, oldest first. Not paged.
   * @param apiRequest {@link APIGetShipmentTimelineRequest}
   * @param headers Optional headers to include in the request
   * @return Timeline
   * @throws ApiException if fails to make API call
   */
  public Timeline getShipmentTimeline(APIGetShipmentTimelineRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getShipmentTimeline(shipmentId, trackberryVersion, headers);
  }

  /**
   * Get the route, tracking events and ETA revisions of a shipment
   * Use this to answer \&quot;where is it and what happened\&quot; and \&quot;how has the ETA moved\&quot;. Returns the route legs in order, every tracking event (both events that happened and estimated ones, oldest first) and every recorded revision of the estimated arrival, oldest first. Not paged.
   * @param apiRequest {@link APIGetShipmentTimelineRequest}
   * @return ApiResponse&lt;Timeline&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Timeline> getShipmentTimelineWithHttpInfo(APIGetShipmentTimelineRequest apiRequest) throws ApiException {
    return getShipmentTimelineWithHttpInfo(apiRequest, null);
  }

  /**
   * Get the route, tracking events and ETA revisions of a shipment
   * Use this to answer \&quot;where is it and what happened\&quot; and \&quot;how has the ETA moved\&quot;. Returns the route legs in order, every tracking event (both events that happened and estimated ones, oldest first) and every recorded revision of the estimated arrival, oldest first. Not paged.
   * @param apiRequest {@link APIGetShipmentTimelineRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Timeline&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Timeline> getShipmentTimelineWithHttpInfo(APIGetShipmentTimelineRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getShipmentTimelineWithHttpInfo(shipmentId, trackberryVersion, headers);
  }

  /**
   * Get the route, tracking events and ETA revisions of a shipment
   * Use this to answer \&quot;where is it and what happened\&quot; and \&quot;how has the ETA moved\&quot;. Returns the route legs in order, every tracking event (both events that happened and estimated ones, oldest first) and every recorded revision of the estimated arrival, oldest first. Not paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return Timeline
   * @throws ApiException if fails to make API call
   */
  public Timeline getShipmentTimeline(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getShipmentTimeline(shipmentId, trackberryVersion, null);
  }

  /**
   * Get the route, tracking events and ETA revisions of a shipment
   * Use this to answer \&quot;where is it and what happened\&quot; and \&quot;how has the ETA moved\&quot;. Returns the route legs in order, every tracking event (both events that happened and estimated ones, oldest first) and every recorded revision of the estimated arrival, oldest first. Not paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Timeline
   * @throws ApiException if fails to make API call
   */
  public Timeline getShipmentTimeline(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<Timeline> localVarResponse = getShipmentTimelineWithHttpInfo(shipmentId, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get the route, tracking events and ETA revisions of a shipment
   * Use this to answer \&quot;where is it and what happened\&quot; and \&quot;how has the ETA moved\&quot;. Returns the route legs in order, every tracking event (both events that happened and estimated ones, oldest first) and every recorded revision of the estimated arrival, oldest first. Not paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;Timeline&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Timeline> getShipmentTimelineWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getShipmentTimelineWithHttpInfo(shipmentId, trackberryVersion, null);
  }

  /**
   * Get the route, tracking events and ETA revisions of a shipment
   * Use this to answer \&quot;where is it and what happened\&quot; and \&quot;how has the ETA moved\&quot;. Returns the route legs in order, every tracking event (both events that happened and estimated ones, oldest first) and every recorded revision of the estimated arrival, oldest first. Not paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Timeline&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Timeline> getShipmentTimelineWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getShipmentTimelineRequestBuilder(shipmentId, trackberryVersion, headers);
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
          throw getApiException("getShipmentTimeline", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Timeline>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Timeline responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Timeline>() {});
        

        return new ApiResponse<Timeline>(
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

  private HttpRequest.Builder getShipmentTimelineRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling getShipmentTimeline");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/timeline"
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


  public static final class APIGetShipmentTimelineRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetShipmentTimelineRequest(Builder builder) {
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
      public APIGetShipmentTimelineRequest build() {
        return new APIGetShipmentTimelineRequest(this);
      }
    }
  }

  /**
   * List the failed ERP imports reported for a shipment
   * Use this to see what became of the errors an ERP integration reported with &#x60;report_erp_import_failed&#x60;: every report for the shipment, newest first, each with its errors and, for each error, when and how it was resolved. An open error has a null &#x60;resolved_at&#x60; and &#x60;resolution&#x60;. Nothing is ever removed from this history, so it is the place to look when a shipment came back as &#x60;ready&#x60; and the integration wants to know why. The errors open now are also in &#x60;get_erp_consignment&#x60;, on the lines they are about.
   * @param apiRequest {@link APIListErpImportReportsRequest}
   * @return ErpImportReportList
   * @throws ApiException if fails to make API call
   */
  public ErpImportReportList listErpImportReports(APIListErpImportReportsRequest apiRequest) throws ApiException {
    return listErpImportReports(apiRequest, null);
  }

  /**
   * List the failed ERP imports reported for a shipment
   * Use this to see what became of the errors an ERP integration reported with &#x60;report_erp_import_failed&#x60;: every report for the shipment, newest first, each with its errors and, for each error, when and how it was resolved. An open error has a null &#x60;resolved_at&#x60; and &#x60;resolution&#x60;. Nothing is ever removed from this history, so it is the place to look when a shipment came back as &#x60;ready&#x60; and the integration wants to know why. The errors open now are also in &#x60;get_erp_consignment&#x60;, on the lines they are about.
   * @param apiRequest {@link APIListErpImportReportsRequest}
   * @param headers Optional headers to include in the request
   * @return ErpImportReportList
   * @throws ApiException if fails to make API call
   */
  public ErpImportReportList listErpImportReports(APIListErpImportReportsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listErpImportReports(shipmentId, trackberryVersion, limit, startingAfter, headers);
  }

  /**
   * List the failed ERP imports reported for a shipment
   * Use this to see what became of the errors an ERP integration reported with &#x60;report_erp_import_failed&#x60;: every report for the shipment, newest first, each with its errors and, for each error, when and how it was resolved. An open error has a null &#x60;resolved_at&#x60; and &#x60;resolution&#x60;. Nothing is ever removed from this history, so it is the place to look when a shipment came back as &#x60;ready&#x60; and the integration wants to know why. The errors open now are also in &#x60;get_erp_consignment&#x60;, on the lines they are about.
   * @param apiRequest {@link APIListErpImportReportsRequest}
   * @return ApiResponse&lt;ErpImportReportList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportReportList> listErpImportReportsWithHttpInfo(APIListErpImportReportsRequest apiRequest) throws ApiException {
    return listErpImportReportsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the failed ERP imports reported for a shipment
   * Use this to see what became of the errors an ERP integration reported with &#x60;report_erp_import_failed&#x60;: every report for the shipment, newest first, each with its errors and, for each error, when and how it was resolved. An open error has a null &#x60;resolved_at&#x60; and &#x60;resolution&#x60;. Nothing is ever removed from this history, so it is the place to look when a shipment came back as &#x60;ready&#x60; and the integration wants to know why. The errors open now are also in &#x60;get_erp_consignment&#x60;, on the lines they are about.
   * @param apiRequest {@link APIListErpImportReportsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpImportReportList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportReportList> listErpImportReportsWithHttpInfo(APIListErpImportReportsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listErpImportReportsWithHttpInfo(shipmentId, trackberryVersion, limit, startingAfter, headers);
  }

  /**
   * List the failed ERP imports reported for a shipment
   * Use this to see what became of the errors an ERP integration reported with &#x60;report_erp_import_failed&#x60;: every report for the shipment, newest first, each with its errors and, for each error, when and how it was resolved. An open error has a null &#x60;resolved_at&#x60; and &#x60;resolution&#x60;. Nothing is ever removed from this history, so it is the place to look when a shipment came back as &#x60;ready&#x60; and the integration wants to know why. The errors open now are also in &#x60;get_erp_consignment&#x60;, on the lines they are about.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last report of the previous page. Must start with &#x60;eir_&#x60;; anything else is a 400. (optional)
   * @return ErpImportReportList
   * @throws ApiException if fails to make API call
   */
  public ErpImportReportList listErpImportReports(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listErpImportReports(shipmentId, trackberryVersion, limit, startingAfter, null);
  }

  /**
   * List the failed ERP imports reported for a shipment
   * Use this to see what became of the errors an ERP integration reported with &#x60;report_erp_import_failed&#x60;: every report for the shipment, newest first, each with its errors and, for each error, when and how it was resolved. An open error has a null &#x60;resolved_at&#x60; and &#x60;resolution&#x60;. Nothing is ever removed from this history, so it is the place to look when a shipment came back as &#x60;ready&#x60; and the integration wants to know why. The errors open now are also in &#x60;get_erp_consignment&#x60;, on the lines they are about.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last report of the previous page. Must start with &#x60;eir_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpImportReportList
   * @throws ApiException if fails to make API call
   */
  public ErpImportReportList listErpImportReports(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpImportReportList> localVarResponse = listErpImportReportsWithHttpInfo(shipmentId, trackberryVersion, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List the failed ERP imports reported for a shipment
   * Use this to see what became of the errors an ERP integration reported with &#x60;report_erp_import_failed&#x60;: every report for the shipment, newest first, each with its errors and, for each error, when and how it was resolved. An open error has a null &#x60;resolved_at&#x60; and &#x60;resolution&#x60;. Nothing is ever removed from this history, so it is the place to look when a shipment came back as &#x60;ready&#x60; and the integration wants to know why. The errors open now are also in &#x60;get_erp_consignment&#x60;, on the lines they are about.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last report of the previous page. Must start with &#x60;eir_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;ErpImportReportList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportReportList> listErpImportReportsWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listErpImportReportsWithHttpInfo(shipmentId, trackberryVersion, limit, startingAfter, null);
  }

  /**
   * List the failed ERP imports reported for a shipment
   * Use this to see what became of the errors an ERP integration reported with &#x60;report_erp_import_failed&#x60;: every report for the shipment, newest first, each with its errors and, for each error, when and how it was resolved. An open error has a null &#x60;resolved_at&#x60; and &#x60;resolution&#x60;. Nothing is ever removed from this history, so it is the place to look when a shipment came back as &#x60;ready&#x60; and the integration wants to know why. The errors open now are also in &#x60;get_erp_consignment&#x60;, on the lines they are about.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last report of the previous page. Must start with &#x60;eir_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpImportReportList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpImportReportList> listErpImportReportsWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listErpImportReportsRequestBuilder(shipmentId, trackberryVersion, limit, startingAfter, headers);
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
          throw getApiException("listErpImportReports", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ErpImportReportList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ErpImportReportList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ErpImportReportList>() {});
        

        return new ApiResponse<ErpImportReportList>(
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

  private HttpRequest.Builder listErpImportReportsRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling listErpImportReports");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/erp_import_reports"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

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


  public static final class APIListErpImportReportsRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last report of the previous page. Must start with &#x60;eir_&#x60;; anything else is a 400. (optional)

    private APIListErpImportReportsRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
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
      private String shipmentId;
      private String trackberryVersion;
      private Integer limit;
      private String startingAfter;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public Builder startingAfter(@jakarta.annotation.Nullable String startingAfter) {
        this.startingAfter = startingAfter;
        return this;
      }
      public APIListErpImportReportsRequest build() {
        return new APIListErpImportReportsRequest(this);
      }
    }
  }

  /**
   * List the shipments waiting for approval
   * Use this to see the shipments that arrived by email and wait for a member to approve them: they are not in &#x60;list_shipments&#x60; or &#x60;get_shipment&#x60; until then. Each has its &#x60;transport_reference&#x60;, when it arrived (&#x60;received_at&#x60;), the sender&#39;s address, the documents received (not read yet, so &#x60;type&#x60; is usually null) and why it waits: &#x60;unknown_sender&#x60; (nobody vouched for the sender), &#x60;foreign_parties&#x60; (the transport document names another consignee) or &#x60;billing_blocked&#x60; (the organization&#39;s billing does not allow a new shipment; it is released by itself once billing is restored). The &#x60;subject&#x60; and file names were written by the sender and are unverified; &#x60;sender_trusted&#x60; says whether Trackberry recognized the sender. Archived holds and emails with nothing to approve are left out. The &#x60;id&#x60; is the one &#x60;approve_shipment&#x60; takes. Newest first, keyset paged.
   * @param apiRequest {@link APIListPendingShipmentsRequest}
   * @return PendingShipmentList
   * @throws ApiException if fails to make API call
   */
  public PendingShipmentList listPendingShipments(APIListPendingShipmentsRequest apiRequest) throws ApiException {
    return listPendingShipments(apiRequest, null);
  }

  /**
   * List the shipments waiting for approval
   * Use this to see the shipments that arrived by email and wait for a member to approve them: they are not in &#x60;list_shipments&#x60; or &#x60;get_shipment&#x60; until then. Each has its &#x60;transport_reference&#x60;, when it arrived (&#x60;received_at&#x60;), the sender&#39;s address, the documents received (not read yet, so &#x60;type&#x60; is usually null) and why it waits: &#x60;unknown_sender&#x60; (nobody vouched for the sender), &#x60;foreign_parties&#x60; (the transport document names another consignee) or &#x60;billing_blocked&#x60; (the organization&#39;s billing does not allow a new shipment; it is released by itself once billing is restored). The &#x60;subject&#x60; and file names were written by the sender and are unverified; &#x60;sender_trusted&#x60; says whether Trackberry recognized the sender. Archived holds and emails with nothing to approve are left out. The &#x60;id&#x60; is the one &#x60;approve_shipment&#x60; takes. Newest first, keyset paged.
   * @param apiRequest {@link APIListPendingShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return PendingShipmentList
   * @throws ApiException if fails to make API call
   */
  public PendingShipmentList listPendingShipments(APIListPendingShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listPendingShipments(trackberryVersion, limit, startingAfter, headers);
  }

  /**
   * List the shipments waiting for approval
   * Use this to see the shipments that arrived by email and wait for a member to approve them: they are not in &#x60;list_shipments&#x60; or &#x60;get_shipment&#x60; until then. Each has its &#x60;transport_reference&#x60;, when it arrived (&#x60;received_at&#x60;), the sender&#39;s address, the documents received (not read yet, so &#x60;type&#x60; is usually null) and why it waits: &#x60;unknown_sender&#x60; (nobody vouched for the sender), &#x60;foreign_parties&#x60; (the transport document names another consignee) or &#x60;billing_blocked&#x60; (the organization&#39;s billing does not allow a new shipment; it is released by itself once billing is restored). The &#x60;subject&#x60; and file names were written by the sender and are unverified; &#x60;sender_trusted&#x60; says whether Trackberry recognized the sender. Archived holds and emails with nothing to approve are left out. The &#x60;id&#x60; is the one &#x60;approve_shipment&#x60; takes. Newest first, keyset paged.
   * @param apiRequest {@link APIListPendingShipmentsRequest}
   * @return ApiResponse&lt;PendingShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PendingShipmentList> listPendingShipmentsWithHttpInfo(APIListPendingShipmentsRequest apiRequest) throws ApiException {
    return listPendingShipmentsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the shipments waiting for approval
   * Use this to see the shipments that arrived by email and wait for a member to approve them: they are not in &#x60;list_shipments&#x60; or &#x60;get_shipment&#x60; until then. Each has its &#x60;transport_reference&#x60;, when it arrived (&#x60;received_at&#x60;), the sender&#39;s address, the documents received (not read yet, so &#x60;type&#x60; is usually null) and why it waits: &#x60;unknown_sender&#x60; (nobody vouched for the sender), &#x60;foreign_parties&#x60; (the transport document names another consignee) or &#x60;billing_blocked&#x60; (the organization&#39;s billing does not allow a new shipment; it is released by itself once billing is restored). The &#x60;subject&#x60; and file names were written by the sender and are unverified; &#x60;sender_trusted&#x60; says whether Trackberry recognized the sender. Archived holds and emails with nothing to approve are left out. The &#x60;id&#x60; is the one &#x60;approve_shipment&#x60; takes. Newest first, keyset paged.
   * @param apiRequest {@link APIListPendingShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;PendingShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PendingShipmentList> listPendingShipmentsWithHttpInfo(APIListPendingShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listPendingShipmentsWithHttpInfo(trackberryVersion, limit, startingAfter, headers);
  }

  /**
   * List the shipments waiting for approval
   * Use this to see the shipments that arrived by email and wait for a member to approve them: they are not in &#x60;list_shipments&#x60; or &#x60;get_shipment&#x60; until then. Each has its &#x60;transport_reference&#x60;, when it arrived (&#x60;received_at&#x60;), the sender&#39;s address, the documents received (not read yet, so &#x60;type&#x60; is usually null) and why it waits: &#x60;unknown_sender&#x60; (nobody vouched for the sender), &#x60;foreign_parties&#x60; (the transport document names another consignee) or &#x60;billing_blocked&#x60; (the organization&#39;s billing does not allow a new shipment; it is released by itself once billing is restored). The &#x60;subject&#x60; and file names were written by the sender and are unverified; &#x60;sender_trusted&#x60; says whether Trackberry recognized the sender. Archived holds and emails with nothing to approve are left out. The &#x60;id&#x60; is the one &#x60;approve_shipment&#x60; takes. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)
   * @return PendingShipmentList
   * @throws ApiException if fails to make API call
   */
  public PendingShipmentList listPendingShipments(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listPendingShipments(trackberryVersion, limit, startingAfter, null);
  }

  /**
   * List the shipments waiting for approval
   * Use this to see the shipments that arrived by email and wait for a member to approve them: they are not in &#x60;list_shipments&#x60; or &#x60;get_shipment&#x60; until then. Each has its &#x60;transport_reference&#x60;, when it arrived (&#x60;received_at&#x60;), the sender&#39;s address, the documents received (not read yet, so &#x60;type&#x60; is usually null) and why it waits: &#x60;unknown_sender&#x60; (nobody vouched for the sender), &#x60;foreign_parties&#x60; (the transport document names another consignee) or &#x60;billing_blocked&#x60; (the organization&#39;s billing does not allow a new shipment; it is released by itself once billing is restored). The &#x60;subject&#x60; and file names were written by the sender and are unverified; &#x60;sender_trusted&#x60; says whether Trackberry recognized the sender. Archived holds and emails with nothing to approve are left out. The &#x60;id&#x60; is the one &#x60;approve_shipment&#x60; takes. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return PendingShipmentList
   * @throws ApiException if fails to make API call
   */
  public PendingShipmentList listPendingShipments(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<PendingShipmentList> localVarResponse = listPendingShipmentsWithHttpInfo(trackberryVersion, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List the shipments waiting for approval
   * Use this to see the shipments that arrived by email and wait for a member to approve them: they are not in &#x60;list_shipments&#x60; or &#x60;get_shipment&#x60; until then. Each has its &#x60;transport_reference&#x60;, when it arrived (&#x60;received_at&#x60;), the sender&#39;s address, the documents received (not read yet, so &#x60;type&#x60; is usually null) and why it waits: &#x60;unknown_sender&#x60; (nobody vouched for the sender), &#x60;foreign_parties&#x60; (the transport document names another consignee) or &#x60;billing_blocked&#x60; (the organization&#39;s billing does not allow a new shipment; it is released by itself once billing is restored). The &#x60;subject&#x60; and file names were written by the sender and are unverified; &#x60;sender_trusted&#x60; says whether Trackberry recognized the sender. Archived holds and emails with nothing to approve are left out. The &#x60;id&#x60; is the one &#x60;approve_shipment&#x60; takes. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;PendingShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PendingShipmentList> listPendingShipmentsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listPendingShipmentsWithHttpInfo(trackberryVersion, limit, startingAfter, null);
  }

  /**
   * List the shipments waiting for approval
   * Use this to see the shipments that arrived by email and wait for a member to approve them: they are not in &#x60;list_shipments&#x60; or &#x60;get_shipment&#x60; until then. Each has its &#x60;transport_reference&#x60;, when it arrived (&#x60;received_at&#x60;), the sender&#39;s address, the documents received (not read yet, so &#x60;type&#x60; is usually null) and why it waits: &#x60;unknown_sender&#x60; (nobody vouched for the sender), &#x60;foreign_parties&#x60; (the transport document names another consignee) or &#x60;billing_blocked&#x60; (the organization&#39;s billing does not allow a new shipment; it is released by itself once billing is restored). The &#x60;subject&#x60; and file names were written by the sender and are unverified; &#x60;sender_trusted&#x60; says whether Trackberry recognized the sender. Archived holds and emails with nothing to approve are left out. The &#x60;id&#x60; is the one &#x60;approve_shipment&#x60; takes. Newest first, keyset paged.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;PendingShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PendingShipmentList> listPendingShipmentsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listPendingShipmentsRequestBuilder(trackberryVersion, limit, startingAfter, headers);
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
          throw getApiException("listPendingShipments", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<PendingShipmentList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        PendingShipmentList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<PendingShipmentList>() {});
        

        return new ApiResponse<PendingShipmentList>(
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

  private HttpRequest.Builder listPendingShipmentsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/pending";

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


  public static final class APIListPendingShipmentsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)

    private APIListPendingShipmentsRequest(Builder builder) {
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
      public APIListPendingShipmentsRequest build() {
        return new APIListPendingShipmentsRequest(this);
      }
    }
  }

  /**
   * List the claim notices sent about a shipment
   * Use this to see which notices of damage were sent to a carrier or forwarder about a shipment, to whom and when. Only notices that went out are listed (an attempt that failed is not), most recently sent first, not paged. The text of a notice is not in the list: it is the legal record of what was said, so read it with &#x60;get_claim_notice&#x60;.
   * @param apiRequest {@link APIListShipmentClaimNoticesRequest}
   * @return ClaimNoticeList
   * @throws ApiException if fails to make API call
   */
  public ClaimNoticeList listShipmentClaimNotices(APIListShipmentClaimNoticesRequest apiRequest) throws ApiException {
    return listShipmentClaimNotices(apiRequest, null);
  }

  /**
   * List the claim notices sent about a shipment
   * Use this to see which notices of damage were sent to a carrier or forwarder about a shipment, to whom and when. Only notices that went out are listed (an attempt that failed is not), most recently sent first, not paged. The text of a notice is not in the list: it is the legal record of what was said, so read it with &#x60;get_claim_notice&#x60;.
   * @param apiRequest {@link APIListShipmentClaimNoticesRequest}
   * @param headers Optional headers to include in the request
   * @return ClaimNoticeList
   * @throws ApiException if fails to make API call
   */
  public ClaimNoticeList listShipmentClaimNotices(APIListShipmentClaimNoticesRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return listShipmentClaimNotices(shipmentId, trackberryVersion, headers);
  }

  /**
   * List the claim notices sent about a shipment
   * Use this to see which notices of damage were sent to a carrier or forwarder about a shipment, to whom and when. Only notices that went out are listed (an attempt that failed is not), most recently sent first, not paged. The text of a notice is not in the list: it is the legal record of what was said, so read it with &#x60;get_claim_notice&#x60;.
   * @param apiRequest {@link APIListShipmentClaimNoticesRequest}
   * @return ApiResponse&lt;ClaimNoticeList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ClaimNoticeList> listShipmentClaimNoticesWithHttpInfo(APIListShipmentClaimNoticesRequest apiRequest) throws ApiException {
    return listShipmentClaimNoticesWithHttpInfo(apiRequest, null);
  }

  /**
   * List the claim notices sent about a shipment
   * Use this to see which notices of damage were sent to a carrier or forwarder about a shipment, to whom and when. Only notices that went out are listed (an attempt that failed is not), most recently sent first, not paged. The text of a notice is not in the list: it is the legal record of what was said, so read it with &#x60;get_claim_notice&#x60;.
   * @param apiRequest {@link APIListShipmentClaimNoticesRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ClaimNoticeList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ClaimNoticeList> listShipmentClaimNoticesWithHttpInfo(APIListShipmentClaimNoticesRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    return listShipmentClaimNoticesWithHttpInfo(shipmentId, trackberryVersion, headers);
  }

  /**
   * List the claim notices sent about a shipment
   * Use this to see which notices of damage were sent to a carrier or forwarder about a shipment, to whom and when. Only notices that went out are listed (an attempt that failed is not), most recently sent first, not paged. The text of a notice is not in the list: it is the legal record of what was said, so read it with &#x60;get_claim_notice&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ClaimNoticeList
   * @throws ApiException if fails to make API call
   */
  public ClaimNoticeList listShipmentClaimNotices(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listShipmentClaimNotices(shipmentId, trackberryVersion, null);
  }

  /**
   * List the claim notices sent about a shipment
   * Use this to see which notices of damage were sent to a carrier or forwarder about a shipment, to whom and when. Only notices that went out are listed (an attempt that failed is not), most recently sent first, not paged. The text of a notice is not in the list: it is the legal record of what was said, so read it with &#x60;get_claim_notice&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ClaimNoticeList
   * @throws ApiException if fails to make API call
   */
  public ClaimNoticeList listShipmentClaimNotices(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<ClaimNoticeList> localVarResponse = listShipmentClaimNoticesWithHttpInfo(shipmentId, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * List the claim notices sent about a shipment
   * Use this to see which notices of damage were sent to a carrier or forwarder about a shipment, to whom and when. Only notices that went out are listed (an attempt that failed is not), most recently sent first, not paged. The text of a notice is not in the list: it is the legal record of what was said, so read it with &#x60;get_claim_notice&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;ClaimNoticeList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ClaimNoticeList> listShipmentClaimNoticesWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listShipmentClaimNoticesWithHttpInfo(shipmentId, trackberryVersion, null);
  }

  /**
   * List the claim notices sent about a shipment
   * Use this to see which notices of damage were sent to a carrier or forwarder about a shipment, to whom and when. Only notices that went out are listed (an attempt that failed is not), most recently sent first, not paged. The text of a notice is not in the list: it is the legal record of what was said, so read it with &#x60;get_claim_notice&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ClaimNoticeList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ClaimNoticeList> listShipmentClaimNoticesWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listShipmentClaimNoticesRequestBuilder(shipmentId, trackberryVersion, headers);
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
          throw getApiException("listShipmentClaimNotices", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ClaimNoticeList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ClaimNoticeList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ClaimNoticeList>() {});
        

        return new ApiResponse<ClaimNoticeList>(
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

  private HttpRequest.Builder listShipmentClaimNoticesRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling listShipmentClaimNotices");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/claim_notices"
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


  public static final class APIListShipmentClaimNoticesRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIListShipmentClaimNoticesRequest(Builder builder) {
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
      public APIListShipmentClaimNoticesRequest build() {
        return new APIListShipmentClaimNoticesRequest(this);
      }
    }
  }

  /**
   * List the inspection reports of a shipment with their per-pallet results
   * Use this to read what quality inspectors found: for each inspection report read from an inspection document, who inspected, when and where, the overall score and impression, and one result per pallet (score, recommendation, defects, remarks). Oldest first, not paged. Photos are not served here: each report and result only says how many photos it has (&#x60;photo_count&#x60;); the report&#39;s original file is the document in &#x60;document_id&#x60;.
   * @param apiRequest {@link APIListShipmentInspectionsRequest}
   * @return InspectionReportList
   * @throws ApiException if fails to make API call
   */
  public InspectionReportList listShipmentInspections(APIListShipmentInspectionsRequest apiRequest) throws ApiException {
    return listShipmentInspections(apiRequest, null);
  }

  /**
   * List the inspection reports of a shipment with their per-pallet results
   * Use this to read what quality inspectors found: for each inspection report read from an inspection document, who inspected, when and where, the overall score and impression, and one result per pallet (score, recommendation, defects, remarks). Oldest first, not paged. Photos are not served here: each report and result only says how many photos it has (&#x60;photo_count&#x60;); the report&#39;s original file is the document in &#x60;document_id&#x60;.
   * @param apiRequest {@link APIListShipmentInspectionsRequest}
   * @param headers Optional headers to include in the request
   * @return InspectionReportList
   * @throws ApiException if fails to make API call
   */
  public InspectionReportList listShipmentInspections(APIListShipmentInspectionsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return listShipmentInspections(shipmentId, trackberryVersion, headers);
  }

  /**
   * List the inspection reports of a shipment with their per-pallet results
   * Use this to read what quality inspectors found: for each inspection report read from an inspection document, who inspected, when and where, the overall score and impression, and one result per pallet (score, recommendation, defects, remarks). Oldest first, not paged. Photos are not served here: each report and result only says how many photos it has (&#x60;photo_count&#x60;); the report&#39;s original file is the document in &#x60;document_id&#x60;.
   * @param apiRequest {@link APIListShipmentInspectionsRequest}
   * @return ApiResponse&lt;InspectionReportList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<InspectionReportList> listShipmentInspectionsWithHttpInfo(APIListShipmentInspectionsRequest apiRequest) throws ApiException {
    return listShipmentInspectionsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the inspection reports of a shipment with their per-pallet results
   * Use this to read what quality inspectors found: for each inspection report read from an inspection document, who inspected, when and where, the overall score and impression, and one result per pallet (score, recommendation, defects, remarks). Oldest first, not paged. Photos are not served here: each report and result only says how many photos it has (&#x60;photo_count&#x60;); the report&#39;s original file is the document in &#x60;document_id&#x60;.
   * @param apiRequest {@link APIListShipmentInspectionsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;InspectionReportList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<InspectionReportList> listShipmentInspectionsWithHttpInfo(APIListShipmentInspectionsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    return listShipmentInspectionsWithHttpInfo(shipmentId, trackberryVersion, headers);
  }

  /**
   * List the inspection reports of a shipment with their per-pallet results
   * Use this to read what quality inspectors found: for each inspection report read from an inspection document, who inspected, when and where, the overall score and impression, and one result per pallet (score, recommendation, defects, remarks). Oldest first, not paged. Photos are not served here: each report and result only says how many photos it has (&#x60;photo_count&#x60;); the report&#39;s original file is the document in &#x60;document_id&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return InspectionReportList
   * @throws ApiException if fails to make API call
   */
  public InspectionReportList listShipmentInspections(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listShipmentInspections(shipmentId, trackberryVersion, null);
  }

  /**
   * List the inspection reports of a shipment with their per-pallet results
   * Use this to read what quality inspectors found: for each inspection report read from an inspection document, who inspected, when and where, the overall score and impression, and one result per pallet (score, recommendation, defects, remarks). Oldest first, not paged. Photos are not served here: each report and result only says how many photos it has (&#x60;photo_count&#x60;); the report&#39;s original file is the document in &#x60;document_id&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return InspectionReportList
   * @throws ApiException if fails to make API call
   */
  public InspectionReportList listShipmentInspections(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<InspectionReportList> localVarResponse = listShipmentInspectionsWithHttpInfo(shipmentId, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * List the inspection reports of a shipment with their per-pallet results
   * Use this to read what quality inspectors found: for each inspection report read from an inspection document, who inspected, when and where, the overall score and impression, and one result per pallet (score, recommendation, defects, remarks). Oldest first, not paged. Photos are not served here: each report and result only says how many photos it has (&#x60;photo_count&#x60;); the report&#39;s original file is the document in &#x60;document_id&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;InspectionReportList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<InspectionReportList> listShipmentInspectionsWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listShipmentInspectionsWithHttpInfo(shipmentId, trackberryVersion, null);
  }

  /**
   * List the inspection reports of a shipment with their per-pallet results
   * Use this to read what quality inspectors found: for each inspection report read from an inspection document, who inspected, when and where, the overall score and impression, and one result per pallet (score, recommendation, defects, remarks). Oldest first, not paged. Photos are not served here: each report and result only says how many photos it has (&#x60;photo_count&#x60;); the report&#39;s original file is the document in &#x60;document_id&#x60;.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;InspectionReportList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<InspectionReportList> listShipmentInspectionsWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listShipmentInspectionsRequestBuilder(shipmentId, trackberryVersion, headers);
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
          throw getApiException("listShipmentInspections", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<InspectionReportList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        InspectionReportList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<InspectionReportList>() {});
        

        return new ApiResponse<InspectionReportList>(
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

  private HttpRequest.Builder listShipmentInspectionsRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling listShipmentInspections");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/inspections"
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


  public static final class APIListShipmentInspectionsRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIListShipmentInspectionsRequest(Builder builder) {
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
      public APIListShipmentInspectionsRequest build() {
        return new APIListShipmentInspectionsRequest(this);
      }
    }
  }

  /**
   * List the emails filed on a shipment
   * Use this to see which emails Trackberry attached to a shipment and what each one was about: its category (arrival notice, delay notice, customs update and so on), urgency, sender, subject, a short summary, and when it was received. A shipment split from a bill of lading shows the emails of the whole group, as the shipment page does, so &#x60;shipment_id&#x60; can be a sibling&#39;s. The subject and summary come from the email and are not verified: &#x60;trusted&#x60; says whether the sender was recognized and authenticated, or a member released the email. &#x60;held_at&#x60;, &#x60;released_at&#x60; and &#x60;dismissed_at&#x60; tell whether an email from a sender Trackberry did not recognize was held for a member&#39;s review, and whether it was then released or set aside. The email body is never returned. Newest first, keyset paged.
   * @param apiRequest {@link APIListShipmentMessagesRequest}
   * @return ShipmentMessageList
   * @throws ApiException if fails to make API call
   */
  public ShipmentMessageList listShipmentMessages(APIListShipmentMessagesRequest apiRequest) throws ApiException {
    return listShipmentMessages(apiRequest, null);
  }

  /**
   * List the emails filed on a shipment
   * Use this to see which emails Trackberry attached to a shipment and what each one was about: its category (arrival notice, delay notice, customs update and so on), urgency, sender, subject, a short summary, and when it was received. A shipment split from a bill of lading shows the emails of the whole group, as the shipment page does, so &#x60;shipment_id&#x60; can be a sibling&#39;s. The subject and summary come from the email and are not verified: &#x60;trusted&#x60; says whether the sender was recognized and authenticated, or a member released the email. &#x60;held_at&#x60;, &#x60;released_at&#x60; and &#x60;dismissed_at&#x60; tell whether an email from a sender Trackberry did not recognize was held for a member&#39;s review, and whether it was then released or set aside. The email body is never returned. Newest first, keyset paged.
   * @param apiRequest {@link APIListShipmentMessagesRequest}
   * @param headers Optional headers to include in the request
   * @return ShipmentMessageList
   * @throws ApiException if fails to make API call
   */
  public ShipmentMessageList listShipmentMessages(APIListShipmentMessagesRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listShipmentMessages(shipmentId, trackberryVersion, limit, startingAfter, headers);
  }

  /**
   * List the emails filed on a shipment
   * Use this to see which emails Trackberry attached to a shipment and what each one was about: its category (arrival notice, delay notice, customs update and so on), urgency, sender, subject, a short summary, and when it was received. A shipment split from a bill of lading shows the emails of the whole group, as the shipment page does, so &#x60;shipment_id&#x60; can be a sibling&#39;s. The subject and summary come from the email and are not verified: &#x60;trusted&#x60; says whether the sender was recognized and authenticated, or a member released the email. &#x60;held_at&#x60;, &#x60;released_at&#x60; and &#x60;dismissed_at&#x60; tell whether an email from a sender Trackberry did not recognize was held for a member&#39;s review, and whether it was then released or set aside. The email body is never returned. Newest first, keyset paged.
   * @param apiRequest {@link APIListShipmentMessagesRequest}
   * @return ApiResponse&lt;ShipmentMessageList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentMessageList> listShipmentMessagesWithHttpInfo(APIListShipmentMessagesRequest apiRequest) throws ApiException {
    return listShipmentMessagesWithHttpInfo(apiRequest, null);
  }

  /**
   * List the emails filed on a shipment
   * Use this to see which emails Trackberry attached to a shipment and what each one was about: its category (arrival notice, delay notice, customs update and so on), urgency, sender, subject, a short summary, and when it was received. A shipment split from a bill of lading shows the emails of the whole group, as the shipment page does, so &#x60;shipment_id&#x60; can be a sibling&#39;s. The subject and summary come from the email and are not verified: &#x60;trusted&#x60; says whether the sender was recognized and authenticated, or a member released the email. &#x60;held_at&#x60;, &#x60;released_at&#x60; and &#x60;dismissed_at&#x60; tell whether an email from a sender Trackberry did not recognize was held for a member&#39;s review, and whether it was then released or set aside. The email body is never returned. Newest first, keyset paged.
   * @param apiRequest {@link APIListShipmentMessagesRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentMessageList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentMessageList> listShipmentMessagesWithHttpInfo(APIListShipmentMessagesRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listShipmentMessagesWithHttpInfo(shipmentId, trackberryVersion, limit, startingAfter, headers);
  }

  /**
   * List the emails filed on a shipment
   * Use this to see which emails Trackberry attached to a shipment and what each one was about: its category (arrival notice, delay notice, customs update and so on), urgency, sender, subject, a short summary, and when it was received. A shipment split from a bill of lading shows the emails of the whole group, as the shipment page does, so &#x60;shipment_id&#x60; can be a sibling&#39;s. The subject and summary come from the email and are not verified: &#x60;trusted&#x60; says whether the sender was recognized and authenticated, or a member released the email. &#x60;held_at&#x60;, &#x60;released_at&#x60; and &#x60;dismissed_at&#x60; tell whether an email from a sender Trackberry did not recognize was held for a member&#39;s review, and whether it was then released or set aside. The email body is never returned. Newest first, keyset paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last message of the previous page. Must start with &#x60;msg_&#x60;; anything else is a 400. (optional)
   * @return ShipmentMessageList
   * @throws ApiException if fails to make API call
   */
  public ShipmentMessageList listShipmentMessages(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listShipmentMessages(shipmentId, trackberryVersion, limit, startingAfter, null);
  }

  /**
   * List the emails filed on a shipment
   * Use this to see which emails Trackberry attached to a shipment and what each one was about: its category (arrival notice, delay notice, customs update and so on), urgency, sender, subject, a short summary, and when it was received. A shipment split from a bill of lading shows the emails of the whole group, as the shipment page does, so &#x60;shipment_id&#x60; can be a sibling&#39;s. The subject and summary come from the email and are not verified: &#x60;trusted&#x60; says whether the sender was recognized and authenticated, or a member released the email. &#x60;held_at&#x60;, &#x60;released_at&#x60; and &#x60;dismissed_at&#x60; tell whether an email from a sender Trackberry did not recognize was held for a member&#39;s review, and whether it was then released or set aside. The email body is never returned. Newest first, keyset paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last message of the previous page. Must start with &#x60;msg_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ShipmentMessageList
   * @throws ApiException if fails to make API call
   */
  public ShipmentMessageList listShipmentMessages(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<ShipmentMessageList> localVarResponse = listShipmentMessagesWithHttpInfo(shipmentId, trackberryVersion, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List the emails filed on a shipment
   * Use this to see which emails Trackberry attached to a shipment and what each one was about: its category (arrival notice, delay notice, customs update and so on), urgency, sender, subject, a short summary, and when it was received. A shipment split from a bill of lading shows the emails of the whole group, as the shipment page does, so &#x60;shipment_id&#x60; can be a sibling&#39;s. The subject and summary come from the email and are not verified: &#x60;trusted&#x60; says whether the sender was recognized and authenticated, or a member released the email. &#x60;held_at&#x60;, &#x60;released_at&#x60; and &#x60;dismissed_at&#x60; tell whether an email from a sender Trackberry did not recognize was held for a member&#39;s review, and whether it was then released or set aside. The email body is never returned. Newest first, keyset paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last message of the previous page. Must start with &#x60;msg_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;ShipmentMessageList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentMessageList> listShipmentMessagesWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listShipmentMessagesWithHttpInfo(shipmentId, trackberryVersion, limit, startingAfter, null);
  }

  /**
   * List the emails filed on a shipment
   * Use this to see which emails Trackberry attached to a shipment and what each one was about: its category (arrival notice, delay notice, customs update and so on), urgency, sender, subject, a short summary, and when it was received. A shipment split from a bill of lading shows the emails of the whole group, as the shipment page does, so &#x60;shipment_id&#x60; can be a sibling&#39;s. The subject and summary come from the email and are not verified: &#x60;trusted&#x60; says whether the sender was recognized and authenticated, or a member released the email. &#x60;held_at&#x60;, &#x60;released_at&#x60; and &#x60;dismissed_at&#x60; tell whether an email from a sender Trackberry did not recognize was held for a member&#39;s review, and whether it was then released or set aside. The email body is never returned. Newest first, keyset paged.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last message of the previous page. Must start with &#x60;msg_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentMessageList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentMessageList> listShipmentMessagesWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listShipmentMessagesRequestBuilder(shipmentId, trackberryVersion, limit, startingAfter, headers);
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
          throw getApiException("listShipmentMessages", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ShipmentMessageList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ShipmentMessageList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ShipmentMessageList>() {});
        

        return new ApiResponse<ShipmentMessageList>(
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

  private HttpRequest.Builder listShipmentMessagesRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling listShipmentMessages");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/messages"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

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


  public static final class APIListShipmentMessagesRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last message of the previous page. Must start with &#x60;msg_&#x60;; anything else is a 400. (optional)

    private APIListShipmentMessagesRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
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
      private String shipmentId;
      private String trackberryVersion;
      private Integer limit;
      private String startingAfter;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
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
      public Builder startingAfter(@jakarta.annotation.Nullable String startingAfter) {
        this.startingAfter = startingAfter;
        return this;
      }
      public APIListShipmentMessagesRequest build() {
        return new APIListShipmentMessagesRequest(this);
      }
    }
  }

  /**
   * List the packing lists of a shipment with pallets and lines
   * Use this to read what is physically in the shipment: for each current packing list, its declared totals, its pallets, and each pallet&#39;s produce lines (produce, variety, calibre, box counts and weights). Only current packing lists (not replaced by a newer document) are listed, oldest first, not paged. Pallets that belong to no packing list are not reachable here (they still count in &#x60;cargo.pallets&#x60; of the shipment).
   * @param apiRequest {@link APIListShipmentPackingListsRequest}
   * @return PackingListList
   * @throws ApiException if fails to make API call
   */
  public PackingListList listShipmentPackingLists(APIListShipmentPackingListsRequest apiRequest) throws ApiException {
    return listShipmentPackingLists(apiRequest, null);
  }

  /**
   * List the packing lists of a shipment with pallets and lines
   * Use this to read what is physically in the shipment: for each current packing list, its declared totals, its pallets, and each pallet&#39;s produce lines (produce, variety, calibre, box counts and weights). Only current packing lists (not replaced by a newer document) are listed, oldest first, not paged. Pallets that belong to no packing list are not reachable here (they still count in &#x60;cargo.pallets&#x60; of the shipment).
   * @param apiRequest {@link APIListShipmentPackingListsRequest}
   * @param headers Optional headers to include in the request
   * @return PackingListList
   * @throws ApiException if fails to make API call
   */
  public PackingListList listShipmentPackingLists(APIListShipmentPackingListsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return listShipmentPackingLists(shipmentId, trackberryVersion, headers);
  }

  /**
   * List the packing lists of a shipment with pallets and lines
   * Use this to read what is physically in the shipment: for each current packing list, its declared totals, its pallets, and each pallet&#39;s produce lines (produce, variety, calibre, box counts and weights). Only current packing lists (not replaced by a newer document) are listed, oldest first, not paged. Pallets that belong to no packing list are not reachable here (they still count in &#x60;cargo.pallets&#x60; of the shipment).
   * @param apiRequest {@link APIListShipmentPackingListsRequest}
   * @return ApiResponse&lt;PackingListList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PackingListList> listShipmentPackingListsWithHttpInfo(APIListShipmentPackingListsRequest apiRequest) throws ApiException {
    return listShipmentPackingListsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the packing lists of a shipment with pallets and lines
   * Use this to read what is physically in the shipment: for each current packing list, its declared totals, its pallets, and each pallet&#39;s produce lines (produce, variety, calibre, box counts and weights). Only current packing lists (not replaced by a newer document) are listed, oldest first, not paged. Pallets that belong to no packing list are not reachable here (they still count in &#x60;cargo.pallets&#x60; of the shipment).
   * @param apiRequest {@link APIListShipmentPackingListsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;PackingListList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PackingListList> listShipmentPackingListsWithHttpInfo(APIListShipmentPackingListsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    return listShipmentPackingListsWithHttpInfo(shipmentId, trackberryVersion, headers);
  }

  /**
   * List the packing lists of a shipment with pallets and lines
   * Use this to read what is physically in the shipment: for each current packing list, its declared totals, its pallets, and each pallet&#39;s produce lines (produce, variety, calibre, box counts and weights). Only current packing lists (not replaced by a newer document) are listed, oldest first, not paged. Pallets that belong to no packing list are not reachable here (they still count in &#x60;cargo.pallets&#x60; of the shipment).
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return PackingListList
   * @throws ApiException if fails to make API call
   */
  public PackingListList listShipmentPackingLists(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listShipmentPackingLists(shipmentId, trackberryVersion, null);
  }

  /**
   * List the packing lists of a shipment with pallets and lines
   * Use this to read what is physically in the shipment: for each current packing list, its declared totals, its pallets, and each pallet&#39;s produce lines (produce, variety, calibre, box counts and weights). Only current packing lists (not replaced by a newer document) are listed, oldest first, not paged. Pallets that belong to no packing list are not reachable here (they still count in &#x60;cargo.pallets&#x60; of the shipment).
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return PackingListList
   * @throws ApiException if fails to make API call
   */
  public PackingListList listShipmentPackingLists(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<PackingListList> localVarResponse = listShipmentPackingListsWithHttpInfo(shipmentId, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * List the packing lists of a shipment with pallets and lines
   * Use this to read what is physically in the shipment: for each current packing list, its declared totals, its pallets, and each pallet&#39;s produce lines (produce, variety, calibre, box counts and weights). Only current packing lists (not replaced by a newer document) are listed, oldest first, not paged. Pallets that belong to no packing list are not reachable here (they still count in &#x60;cargo.pallets&#x60; of the shipment).
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;PackingListList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PackingListList> listShipmentPackingListsWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return listShipmentPackingListsWithHttpInfo(shipmentId, trackberryVersion, null);
  }

  /**
   * List the packing lists of a shipment with pallets and lines
   * Use this to read what is physically in the shipment: for each current packing list, its declared totals, its pallets, and each pallet&#39;s produce lines (produce, variety, calibre, box counts and weights). Only current packing lists (not replaced by a newer document) are listed, oldest first, not paged. Pallets that belong to no packing list are not reachable here (they still count in &#x60;cargo.pallets&#x60; of the shipment).
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;PackingListList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PackingListList> listShipmentPackingListsWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listShipmentPackingListsRequestBuilder(shipmentId, trackberryVersion, headers);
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
          throw getApiException("listShipmentPackingLists", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<PackingListList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        PackingListList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<PackingListList>() {});
        

        return new ApiResponse<PackingListList>(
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

  private HttpRequest.Builder listShipmentPackingListsRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling listShipmentPackingLists");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/packing_lists"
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


  public static final class APIListShipmentPackingListsRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIListShipmentPackingListsRequest(Builder builder) {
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
      public APIListShipmentPackingListsRequest build() {
        return new APIListShipmentPackingListsRequest(this);
      }
    }
  }

  /**
   * List and search shipments
   * Use this to find shipments, to sync the whole book, or to answer questions like \&quot;what is arriving next week\&quot; (&#x60;eta_after&#x60; and &#x60;eta_before&#x60;) or \&quot;which shipments are in transit\&quot; (&#x60;status&#x60;). Newest first, keyset paged. Shipments still waiting for approval are never listed. Archived shipments are left out unless &#x60;archived&#x60; says otherwise. Each item is the full shipment object, the same as &#x60;get_shipment&#x60;. All parameters are optional and combine with AND. &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; are the filters of the shipments page; the values of one of them are alternatives (OR), and &#x60;destination_country&#x60; with &#x60;destination_port&#x60; match either. &#x60;saved_view&#x60; applies a saved view&#39;s filters.
   * @param apiRequest {@link APIListShipmentsRequest}
   * @return ShipmentList
   * @throws ApiException if fails to make API call
   */
  public ShipmentList listShipments(APIListShipmentsRequest apiRequest) throws ApiException {
    return listShipments(apiRequest, null);
  }

  /**
   * List and search shipments
   * Use this to find shipments, to sync the whole book, or to answer questions like \&quot;what is arriving next week\&quot; (&#x60;eta_after&#x60; and &#x60;eta_before&#x60;) or \&quot;which shipments are in transit\&quot; (&#x60;status&#x60;). Newest first, keyset paged. Shipments still waiting for approval are never listed. Archived shipments are left out unless &#x60;archived&#x60; says otherwise. Each item is the full shipment object, the same as &#x60;get_shipment&#x60;. All parameters are optional and combine with AND. &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; are the filters of the shipments page; the values of one of them are alternatives (OR), and &#x60;destination_country&#x60; with &#x60;destination_port&#x60; match either. &#x60;saved_view&#x60; applies a saved view&#39;s filters.
   * @param apiRequest {@link APIListShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ShipmentList
   * @throws ApiException if fails to make API call
   */
  public ShipmentList listShipments(APIListShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String q = apiRequest.q();
    @jakarta.annotation.Nullable
    List<String> status = apiRequest.status();
    @jakarta.annotation.Nullable
    List<String> labels = apiRequest.labels();
    @jakarta.annotation.Nullable
    String archived = apiRequest.archived();
    @jakarta.annotation.Nullable
    String createdAfter = apiRequest.createdAfter();
    @jakarta.annotation.Nullable
    String createdBefore = apiRequest.createdBefore();
    @jakarta.annotation.Nullable
    String updatedAfter = apiRequest.updatedAfter();
    @jakarta.annotation.Nullable
    String updatedBefore = apiRequest.updatedBefore();
    @jakarta.annotation.Nullable
    List<String> erpStatus = apiRequest.erpStatus();
    @jakarta.annotation.Nullable
    List<String> dealType = apiRequest.dealType();
    @jakarta.annotation.Nullable
    String etaAfter = apiRequest.etaAfter();
    @jakarta.annotation.Nullable
    String etaBefore = apiRequest.etaBefore();
    @jakarta.annotation.Nullable
    String supplier = apiRequest.supplier();
    @jakarta.annotation.Nullable
    String forwarder = apiRequest.forwarder();
    @jakarta.annotation.Nullable
    String customer = apiRequest.customer();
    @jakarta.annotation.Nullable
    String warehouseId = apiRequest.warehouseId();
    @jakarta.annotation.Nullable
    List<String> destinationCountry = apiRequest.destinationCountry();
    @jakarta.annotation.Nullable
    List<String> destinationPort = apiRequest.destinationPort();
    @jakarta.annotation.Nullable
    List<String> produce = apiRequest.produce();
    @jakarta.annotation.Nullable
    List<String> calibre = apiRequest.calibre();
    @jakarta.annotation.Nullable
    List<String> origin = apiRequest.origin();
    @jakarta.annotation.Nullable
    List<String> consignor = apiRequest.consignor();
    @jakarta.annotation.Nullable
    List<String> consignee = apiRequest.consignee();
    @jakarta.annotation.Nullable
    List<String> ggn = apiRequest.ggn();
    @jakarta.annotation.Nullable
    List<String> variety = apiRequest.variety();
    @jakarta.annotation.Nullable
    List<String> category = apiRequest.category();
    @jakarta.annotation.Nullable
    List<String> packFormat = apiRequest.packFormat();
    @jakarta.annotation.Nullable
    String savedView = apiRequest.savedView();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listShipments(trackberryVersion, q, status, labels, archived, createdAfter, createdBefore, updatedAfter, updatedBefore, erpStatus, dealType, etaAfter, etaBefore, supplier, forwarder, customer, warehouseId, destinationCountry, destinationPort, produce, calibre, origin, consignor, consignee, ggn, variety, category, packFormat, savedView, limit, startingAfter, headers);
  }

  /**
   * List and search shipments
   * Use this to find shipments, to sync the whole book, or to answer questions like \&quot;what is arriving next week\&quot; (&#x60;eta_after&#x60; and &#x60;eta_before&#x60;) or \&quot;which shipments are in transit\&quot; (&#x60;status&#x60;). Newest first, keyset paged. Shipments still waiting for approval are never listed. Archived shipments are left out unless &#x60;archived&#x60; says otherwise. Each item is the full shipment object, the same as &#x60;get_shipment&#x60;. All parameters are optional and combine with AND. &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; are the filters of the shipments page; the values of one of them are alternatives (OR), and &#x60;destination_country&#x60; with &#x60;destination_port&#x60; match either. &#x60;saved_view&#x60; applies a saved view&#39;s filters.
   * @param apiRequest {@link APIListShipmentsRequest}
   * @return ApiResponse&lt;ShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentList> listShipmentsWithHttpInfo(APIListShipmentsRequest apiRequest) throws ApiException {
    return listShipmentsWithHttpInfo(apiRequest, null);
  }

  /**
   * List and search shipments
   * Use this to find shipments, to sync the whole book, or to answer questions like \&quot;what is arriving next week\&quot; (&#x60;eta_after&#x60; and &#x60;eta_before&#x60;) or \&quot;which shipments are in transit\&quot; (&#x60;status&#x60;). Newest first, keyset paged. Shipments still waiting for approval are never listed. Archived shipments are left out unless &#x60;archived&#x60; says otherwise. Each item is the full shipment object, the same as &#x60;get_shipment&#x60;. All parameters are optional and combine with AND. &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; are the filters of the shipments page; the values of one of them are alternatives (OR), and &#x60;destination_country&#x60; with &#x60;destination_port&#x60; match either. &#x60;saved_view&#x60; applies a saved view&#39;s filters.
   * @param apiRequest {@link APIListShipmentsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentList> listShipmentsWithHttpInfo(APIListShipmentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String q = apiRequest.q();
    List<String> status = apiRequest.status();
    List<String> labels = apiRequest.labels();
    String archived = apiRequest.archived();
    String createdAfter = apiRequest.createdAfter();
    String createdBefore = apiRequest.createdBefore();
    String updatedAfter = apiRequest.updatedAfter();
    String updatedBefore = apiRequest.updatedBefore();
    List<String> erpStatus = apiRequest.erpStatus();
    List<String> dealType = apiRequest.dealType();
    String etaAfter = apiRequest.etaAfter();
    String etaBefore = apiRequest.etaBefore();
    String supplier = apiRequest.supplier();
    String forwarder = apiRequest.forwarder();
    String customer = apiRequest.customer();
    String warehouseId = apiRequest.warehouseId();
    List<String> destinationCountry = apiRequest.destinationCountry();
    List<String> destinationPort = apiRequest.destinationPort();
    List<String> produce = apiRequest.produce();
    List<String> calibre = apiRequest.calibre();
    List<String> origin = apiRequest.origin();
    List<String> consignor = apiRequest.consignor();
    List<String> consignee = apiRequest.consignee();
    List<String> ggn = apiRequest.ggn();
    List<String> variety = apiRequest.variety();
    List<String> category = apiRequest.category();
    List<String> packFormat = apiRequest.packFormat();
    String savedView = apiRequest.savedView();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listShipmentsWithHttpInfo(trackberryVersion, q, status, labels, archived, createdAfter, createdBefore, updatedAfter, updatedBefore, erpStatus, dealType, etaAfter, etaBefore, supplier, forwarder, customer, warehouseId, destinationCountry, destinationPort, produce, calibre, origin, consignor, consignee, ggn, variety, category, packFormat, savedView, limit, startingAfter, headers);
  }

  /**
   * List and search shipments
   * Use this to find shipments, to sync the whole book, or to answer questions like \&quot;what is arriving next week\&quot; (&#x60;eta_after&#x60; and &#x60;eta_before&#x60;) or \&quot;which shipments are in transit\&quot; (&#x60;status&#x60;). Newest first, keyset paged. Shipments still waiting for approval are never listed. Archived shipments are left out unless &#x60;archived&#x60; says otherwise. Each item is the full shipment object, the same as &#x60;get_shipment&#x60;. All parameters are optional and combine with AND. &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; are the filters of the shipments page; the values of one of them are alternatives (OR), and &#x60;destination_country&#x60; with &#x60;destination_port&#x60; match either. &#x60;saved_view&#x60; applies a saved view&#39;s filters.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param q Free-text search. Case-insensitive, partial matches on the shipment reference, the ERP reference, the transport reference (bill of lading or air waybill number), the consignor and consignee names (also tolerant of small spelling differences), container numbers, and produce names (common aliases are understood). Spaces and dashes are ignored when matching transport references and container numbers, so &#x60;MSCU 123456-7&#x60; finds &#x60;MSCU1234567&#x60;. An empty value means no search. (optional)
   * @param status Only shipments in one of these statuses. One comma-separated value. Repeating the parameter is not supported (only the last occurrence is used) and &#x60;status[]&#x3D;&#x60; is a 400. The status &#x60;error&#x60; exists on shipments but cannot be filtered on. Omit to get every status. (optional)
   * @param labels Only shipments that carry all of these labels (AND, not OR). One comma-separated value of label ids (&#x60;lbl_&#x60; prefix), as found in &#x60;labels[].id&#x60; on shipments. A malformed id is a 400. (optional)
   * @param archived Whether to include archived shipments. &#x60;false&#x60; (the default) lists only active ones, &#x60;true&#x60; only archived ones, &#x60;any&#x60; both. (optional, default to false)
   * @param createdAfter Only shipments created at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. (optional)
   * @param createdBefore Only shipments created at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day: &#x60;created_before&#x3D;2026-09-30&#x60; excludes everything created after 00:00 UTC on 30 September. To include a whole day, pass the following day or a full date-time. (optional)
   * @param updatedAfter Only shipments changed at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. A shipment&#39;s &#x60;updated_at&#x60; moves with any change to it, including its &#x60;erp_review_status&#x60; turning &#x60;ready&#x60;, so an ERP can poll with the time of its last poll. (optional)
   * @param updatedBefore Only shipments changed at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day, as for &#x60;created_before&#x60;. (optional)
   * @param erpStatus Only shipments at one of these ERP review statuses: &#x60;needs_review&#x60;, &#x60;ready&#x60;, &#x60;exported&#x60;, &#x60;changed_since_export&#x60; or &#x60;erp_failed&#x60;. One comma-separated value. An unknown value is a 400. An ERP integration polls &#x60;ready,changed_since_export&#x60; every few minutes: &#x60;ready&#x60; for new imports, &#x60;changed_since_export&#x60; for figures that changed after the import. It polls &#x60;exported&#x60; apart and less often (every 30 or 60 minutes) for ETA, ETD and port updates: an exported shipment comes back each time its tracking is updated. Every shipment in the answer carries its own &#x60;erp_status&#x60;. It leaves &#x60;erp_failed&#x60; out: that is a shipment it reported with &#x60;report_erp_import_failed&#x60;, which comes back as &#x60;ready&#x60; once a person has dealt with the errors. Omit for every status. (optional)
   * @param dealType Only shipments with one of these deal types, the one a shipment&#39;s &#x60;deal_type&#x60; shows (its own, else its supplier&#39;s default, else the organization&#39;s): &#x60;fixed_price&#x60;, &#x60;commission&#x60;, or &#x60;none&#x60; for the shipments with none. One comma-separated value. An unknown value is a 400. Omit for every deal type. (optional)
   * @param etaAfter Only shipments whose &#x60;effective_eta&#x60; is at or after this moment (inclusive). Shipments with no ETA at all never match once either &#x60;eta_after&#x60; or &#x60;eta_before&#x60; is given. ISO 8601 date-time or bare date (midnight UTC). (optional)
   * @param etaBefore Only shipments whose &#x60;effective_eta&#x60; is at or before this moment (inclusive). Same rules as &#x60;eta_after&#x60;, including the midnight rule for a bare date. (optional)
   * @param supplier Only shipments supplied by this company. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param forwarder Only shipments handled by this forwarder. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param customer Only shipments for this customer. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param warehouseId Only shipments delivered to this warehouse. A warehouse id (&#x60;whs_&#x60; prefix); anything else is a 400. For the default warehouse this includes the shipments that just follow it. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param destinationCountry Only shipments going to one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;NL&#x60; or &#x60;ES&#x60;, comma separated (a country name is understood too). The same filter as the destination country on the shipments page. Matches the &#x60;destination.country&#x60; of a shipment. Given together with &#x60;destination_port&#x60;, a shipment that matches either is listed, as on the shipments page. (optional)
   * @param destinationPort Only shipments going to one of these ports: UN/LOCODE codes such as &#x60;NLRTM&#x60;, comma separated, as a shipment&#39;s &#x60;destination.code&#x60; shows them (a port name is understood too). When combined with &#x60;destination_country&#x60;, a shipment matches either. (optional)
   * @param produce Only shipments with a packing line of one of these produce, named as a shipment&#39;s &#x60;produce&#x60; lists them (lowercase), such as &#x60;avocado&#x60;. Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;produce[]&#x3D;&#x60;. (optional)
   * @param calibre Only shipments with a packing line of one of these calibres, such as &#x60;18&#x60; or &#x60;XL&#x60;. Needs &#x60;produce&#x60; (or a &#x60;saved_view&#x60; that stores one): a calibre means something only within a produce, so without it the request is a 400. (optional)
   * @param origin Only shipments from one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;PE&#x60;, comma separated (a country name is understood too). Matches the &#x60;origin.country&#x60; of a shipment. (optional)
   * @param consignor Only shipments from one of these consignors, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignor[]&#x3D;&#x60;. (optional)
   * @param consignee Only shipments from one of these consignees, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignee[]&#x3D;&#x60;. (optional)
   * @param ggn Only shipments with a packing line of one of these GGNs (GLOBALG.A.P. numbers), exact match, comma separated. (optional)
   * @param variety Only shipments with a packing line of one of these varieties, exact match, comma separated. Repeat the parameter as &#x60;variety[]&#x3D;&#x60; for a value that holds a comma. (optional)
   * @param category Only shipments with a packing line of one of these quality categories, exact match, comma separated. (optional)
   * @param packFormat Only shipments with a packing line of one of these pack formats, exact match, comma separated. (optional)
   * @param savedView Apply the filters of a saved view: a saved view id (&#x60;svw_&#x60; prefix) from &#x60;list_saved_views&#x60;, the token user&#39;s own or one shared with the organization. It applies the search text, destination, produce, calibre and cargo filters, labels to have and to lack, company and warehouse the view stores. Each of &#x60;q&#x60;, &#x60;warehouse_id&#x60;, &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; that you pass replaces the view&#39;s own value of that filter (&#x60;destination_country&#x60; or &#x60;destination_port&#x60; replaces the view&#39;s whole destination, country and port); every other parameter applies in addition (AND), so &#x60;labels&#x60; adds to the labels of the view. The view&#39;s tab and sorting are not applied: use &#x60;status&#x60;, &#x60;archived&#x60; and the other parameters for that. A malformed id is a 400; an id that is not one of the token user&#39;s views is a 404. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)
   * @return ShipmentList
   * @throws ApiException if fails to make API call
   */
  public ShipmentList listShipments(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable List<String> labels, @jakarta.annotation.Nullable String archived, @jakarta.annotation.Nullable String createdAfter, @jakarta.annotation.Nullable String createdBefore, @jakarta.annotation.Nullable String updatedAfter, @jakarta.annotation.Nullable String updatedBefore, @jakarta.annotation.Nullable List<String> erpStatus, @jakarta.annotation.Nullable List<String> dealType, @jakarta.annotation.Nullable String etaAfter, @jakarta.annotation.Nullable String etaBefore, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable String forwarder, @jakarta.annotation.Nullable String customer, @jakarta.annotation.Nullable String warehouseId, @jakarta.annotation.Nullable List<String> destinationCountry, @jakarta.annotation.Nullable List<String> destinationPort, @jakarta.annotation.Nullable List<String> produce, @jakarta.annotation.Nullable List<String> calibre, @jakarta.annotation.Nullable List<String> origin, @jakarta.annotation.Nullable List<String> consignor, @jakarta.annotation.Nullable List<String> consignee, @jakarta.annotation.Nullable List<String> ggn, @jakarta.annotation.Nullable List<String> variety, @jakarta.annotation.Nullable List<String> category, @jakarta.annotation.Nullable List<String> packFormat, @jakarta.annotation.Nullable String savedView, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listShipments(trackberryVersion, q, status, labels, archived, createdAfter, createdBefore, updatedAfter, updatedBefore, erpStatus, dealType, etaAfter, etaBefore, supplier, forwarder, customer, warehouseId, destinationCountry, destinationPort, produce, calibre, origin, consignor, consignee, ggn, variety, category, packFormat, savedView, limit, startingAfter, null);
  }

  /**
   * List and search shipments
   * Use this to find shipments, to sync the whole book, or to answer questions like \&quot;what is arriving next week\&quot; (&#x60;eta_after&#x60; and &#x60;eta_before&#x60;) or \&quot;which shipments are in transit\&quot; (&#x60;status&#x60;). Newest first, keyset paged. Shipments still waiting for approval are never listed. Archived shipments are left out unless &#x60;archived&#x60; says otherwise. Each item is the full shipment object, the same as &#x60;get_shipment&#x60;. All parameters are optional and combine with AND. &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; are the filters of the shipments page; the values of one of them are alternatives (OR), and &#x60;destination_country&#x60; with &#x60;destination_port&#x60; match either. &#x60;saved_view&#x60; applies a saved view&#39;s filters.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param q Free-text search. Case-insensitive, partial matches on the shipment reference, the ERP reference, the transport reference (bill of lading or air waybill number), the consignor and consignee names (also tolerant of small spelling differences), container numbers, and produce names (common aliases are understood). Spaces and dashes are ignored when matching transport references and container numbers, so &#x60;MSCU 123456-7&#x60; finds &#x60;MSCU1234567&#x60;. An empty value means no search. (optional)
   * @param status Only shipments in one of these statuses. One comma-separated value. Repeating the parameter is not supported (only the last occurrence is used) and &#x60;status[]&#x3D;&#x60; is a 400. The status &#x60;error&#x60; exists on shipments but cannot be filtered on. Omit to get every status. (optional)
   * @param labels Only shipments that carry all of these labels (AND, not OR). One comma-separated value of label ids (&#x60;lbl_&#x60; prefix), as found in &#x60;labels[].id&#x60; on shipments. A malformed id is a 400. (optional)
   * @param archived Whether to include archived shipments. &#x60;false&#x60; (the default) lists only active ones, &#x60;true&#x60; only archived ones, &#x60;any&#x60; both. (optional, default to false)
   * @param createdAfter Only shipments created at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. (optional)
   * @param createdBefore Only shipments created at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day: &#x60;created_before&#x3D;2026-09-30&#x60; excludes everything created after 00:00 UTC on 30 September. To include a whole day, pass the following day or a full date-time. (optional)
   * @param updatedAfter Only shipments changed at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. A shipment&#39;s &#x60;updated_at&#x60; moves with any change to it, including its &#x60;erp_review_status&#x60; turning &#x60;ready&#x60;, so an ERP can poll with the time of its last poll. (optional)
   * @param updatedBefore Only shipments changed at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day, as for &#x60;created_before&#x60;. (optional)
   * @param erpStatus Only shipments at one of these ERP review statuses: &#x60;needs_review&#x60;, &#x60;ready&#x60;, &#x60;exported&#x60;, &#x60;changed_since_export&#x60; or &#x60;erp_failed&#x60;. One comma-separated value. An unknown value is a 400. An ERP integration polls &#x60;ready,changed_since_export&#x60; every few minutes: &#x60;ready&#x60; for new imports, &#x60;changed_since_export&#x60; for figures that changed after the import. It polls &#x60;exported&#x60; apart and less often (every 30 or 60 minutes) for ETA, ETD and port updates: an exported shipment comes back each time its tracking is updated. Every shipment in the answer carries its own &#x60;erp_status&#x60;. It leaves &#x60;erp_failed&#x60; out: that is a shipment it reported with &#x60;report_erp_import_failed&#x60;, which comes back as &#x60;ready&#x60; once a person has dealt with the errors. Omit for every status. (optional)
   * @param dealType Only shipments with one of these deal types, the one a shipment&#39;s &#x60;deal_type&#x60; shows (its own, else its supplier&#39;s default, else the organization&#39;s): &#x60;fixed_price&#x60;, &#x60;commission&#x60;, or &#x60;none&#x60; for the shipments with none. One comma-separated value. An unknown value is a 400. Omit for every deal type. (optional)
   * @param etaAfter Only shipments whose &#x60;effective_eta&#x60; is at or after this moment (inclusive). Shipments with no ETA at all never match once either &#x60;eta_after&#x60; or &#x60;eta_before&#x60; is given. ISO 8601 date-time or bare date (midnight UTC). (optional)
   * @param etaBefore Only shipments whose &#x60;effective_eta&#x60; is at or before this moment (inclusive). Same rules as &#x60;eta_after&#x60;, including the midnight rule for a bare date. (optional)
   * @param supplier Only shipments supplied by this company. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param forwarder Only shipments handled by this forwarder. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param customer Only shipments for this customer. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param warehouseId Only shipments delivered to this warehouse. A warehouse id (&#x60;whs_&#x60; prefix); anything else is a 400. For the default warehouse this includes the shipments that just follow it. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param destinationCountry Only shipments going to one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;NL&#x60; or &#x60;ES&#x60;, comma separated (a country name is understood too). The same filter as the destination country on the shipments page. Matches the &#x60;destination.country&#x60; of a shipment. Given together with &#x60;destination_port&#x60;, a shipment that matches either is listed, as on the shipments page. (optional)
   * @param destinationPort Only shipments going to one of these ports: UN/LOCODE codes such as &#x60;NLRTM&#x60;, comma separated, as a shipment&#39;s &#x60;destination.code&#x60; shows them (a port name is understood too). When combined with &#x60;destination_country&#x60;, a shipment matches either. (optional)
   * @param produce Only shipments with a packing line of one of these produce, named as a shipment&#39;s &#x60;produce&#x60; lists them (lowercase), such as &#x60;avocado&#x60;. Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;produce[]&#x3D;&#x60;. (optional)
   * @param calibre Only shipments with a packing line of one of these calibres, such as &#x60;18&#x60; or &#x60;XL&#x60;. Needs &#x60;produce&#x60; (or a &#x60;saved_view&#x60; that stores one): a calibre means something only within a produce, so without it the request is a 400. (optional)
   * @param origin Only shipments from one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;PE&#x60;, comma separated (a country name is understood too). Matches the &#x60;origin.country&#x60; of a shipment. (optional)
   * @param consignor Only shipments from one of these consignors, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignor[]&#x3D;&#x60;. (optional)
   * @param consignee Only shipments from one of these consignees, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignee[]&#x3D;&#x60;. (optional)
   * @param ggn Only shipments with a packing line of one of these GGNs (GLOBALG.A.P. numbers), exact match, comma separated. (optional)
   * @param variety Only shipments with a packing line of one of these varieties, exact match, comma separated. Repeat the parameter as &#x60;variety[]&#x3D;&#x60; for a value that holds a comma. (optional)
   * @param category Only shipments with a packing line of one of these quality categories, exact match, comma separated. (optional)
   * @param packFormat Only shipments with a packing line of one of these pack formats, exact match, comma separated. (optional)
   * @param savedView Apply the filters of a saved view: a saved view id (&#x60;svw_&#x60; prefix) from &#x60;list_saved_views&#x60;, the token user&#39;s own or one shared with the organization. It applies the search text, destination, produce, calibre and cargo filters, labels to have and to lack, company and warehouse the view stores. Each of &#x60;q&#x60;, &#x60;warehouse_id&#x60;, &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; that you pass replaces the view&#39;s own value of that filter (&#x60;destination_country&#x60; or &#x60;destination_port&#x60; replaces the view&#39;s whole destination, country and port); every other parameter applies in addition (AND), so &#x60;labels&#x60; adds to the labels of the view. The view&#39;s tab and sorting are not applied: use &#x60;status&#x60;, &#x60;archived&#x60; and the other parameters for that. A malformed id is a 400; an id that is not one of the token user&#39;s views is a 404. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ShipmentList
   * @throws ApiException if fails to make API call
   */
  public ShipmentList listShipments(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable List<String> labels, @jakarta.annotation.Nullable String archived, @jakarta.annotation.Nullable String createdAfter, @jakarta.annotation.Nullable String createdBefore, @jakarta.annotation.Nullable String updatedAfter, @jakarta.annotation.Nullable String updatedBefore, @jakarta.annotation.Nullable List<String> erpStatus, @jakarta.annotation.Nullable List<String> dealType, @jakarta.annotation.Nullable String etaAfter, @jakarta.annotation.Nullable String etaBefore, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable String forwarder, @jakarta.annotation.Nullable String customer, @jakarta.annotation.Nullable String warehouseId, @jakarta.annotation.Nullable List<String> destinationCountry, @jakarta.annotation.Nullable List<String> destinationPort, @jakarta.annotation.Nullable List<String> produce, @jakarta.annotation.Nullable List<String> calibre, @jakarta.annotation.Nullable List<String> origin, @jakarta.annotation.Nullable List<String> consignor, @jakarta.annotation.Nullable List<String> consignee, @jakarta.annotation.Nullable List<String> ggn, @jakarta.annotation.Nullable List<String> variety, @jakarta.annotation.Nullable List<String> category, @jakarta.annotation.Nullable List<String> packFormat, @jakarta.annotation.Nullable String savedView, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<ShipmentList> localVarResponse = listShipmentsWithHttpInfo(trackberryVersion, q, status, labels, archived, createdAfter, createdBefore, updatedAfter, updatedBefore, erpStatus, dealType, etaAfter, etaBefore, supplier, forwarder, customer, warehouseId, destinationCountry, destinationPort, produce, calibre, origin, consignor, consignee, ggn, variety, category, packFormat, savedView, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List and search shipments
   * Use this to find shipments, to sync the whole book, or to answer questions like \&quot;what is arriving next week\&quot; (&#x60;eta_after&#x60; and &#x60;eta_before&#x60;) or \&quot;which shipments are in transit\&quot; (&#x60;status&#x60;). Newest first, keyset paged. Shipments still waiting for approval are never listed. Archived shipments are left out unless &#x60;archived&#x60; says otherwise. Each item is the full shipment object, the same as &#x60;get_shipment&#x60;. All parameters are optional and combine with AND. &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; are the filters of the shipments page; the values of one of them are alternatives (OR), and &#x60;destination_country&#x60; with &#x60;destination_port&#x60; match either. &#x60;saved_view&#x60; applies a saved view&#39;s filters.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param q Free-text search. Case-insensitive, partial matches on the shipment reference, the ERP reference, the transport reference (bill of lading or air waybill number), the consignor and consignee names (also tolerant of small spelling differences), container numbers, and produce names (common aliases are understood). Spaces and dashes are ignored when matching transport references and container numbers, so &#x60;MSCU 123456-7&#x60; finds &#x60;MSCU1234567&#x60;. An empty value means no search. (optional)
   * @param status Only shipments in one of these statuses. One comma-separated value. Repeating the parameter is not supported (only the last occurrence is used) and &#x60;status[]&#x3D;&#x60; is a 400. The status &#x60;error&#x60; exists on shipments but cannot be filtered on. Omit to get every status. (optional)
   * @param labels Only shipments that carry all of these labels (AND, not OR). One comma-separated value of label ids (&#x60;lbl_&#x60; prefix), as found in &#x60;labels[].id&#x60; on shipments. A malformed id is a 400. (optional)
   * @param archived Whether to include archived shipments. &#x60;false&#x60; (the default) lists only active ones, &#x60;true&#x60; only archived ones, &#x60;any&#x60; both. (optional, default to false)
   * @param createdAfter Only shipments created at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. (optional)
   * @param createdBefore Only shipments created at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day: &#x60;created_before&#x3D;2026-09-30&#x60; excludes everything created after 00:00 UTC on 30 September. To include a whole day, pass the following day or a full date-time. (optional)
   * @param updatedAfter Only shipments changed at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. A shipment&#39;s &#x60;updated_at&#x60; moves with any change to it, including its &#x60;erp_review_status&#x60; turning &#x60;ready&#x60;, so an ERP can poll with the time of its last poll. (optional)
   * @param updatedBefore Only shipments changed at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day, as for &#x60;created_before&#x60;. (optional)
   * @param erpStatus Only shipments at one of these ERP review statuses: &#x60;needs_review&#x60;, &#x60;ready&#x60;, &#x60;exported&#x60;, &#x60;changed_since_export&#x60; or &#x60;erp_failed&#x60;. One comma-separated value. An unknown value is a 400. An ERP integration polls &#x60;ready,changed_since_export&#x60; every few minutes: &#x60;ready&#x60; for new imports, &#x60;changed_since_export&#x60; for figures that changed after the import. It polls &#x60;exported&#x60; apart and less often (every 30 or 60 minutes) for ETA, ETD and port updates: an exported shipment comes back each time its tracking is updated. Every shipment in the answer carries its own &#x60;erp_status&#x60;. It leaves &#x60;erp_failed&#x60; out: that is a shipment it reported with &#x60;report_erp_import_failed&#x60;, which comes back as &#x60;ready&#x60; once a person has dealt with the errors. Omit for every status. (optional)
   * @param dealType Only shipments with one of these deal types, the one a shipment&#39;s &#x60;deal_type&#x60; shows (its own, else its supplier&#39;s default, else the organization&#39;s): &#x60;fixed_price&#x60;, &#x60;commission&#x60;, or &#x60;none&#x60; for the shipments with none. One comma-separated value. An unknown value is a 400. Omit for every deal type. (optional)
   * @param etaAfter Only shipments whose &#x60;effective_eta&#x60; is at or after this moment (inclusive). Shipments with no ETA at all never match once either &#x60;eta_after&#x60; or &#x60;eta_before&#x60; is given. ISO 8601 date-time or bare date (midnight UTC). (optional)
   * @param etaBefore Only shipments whose &#x60;effective_eta&#x60; is at or before this moment (inclusive). Same rules as &#x60;eta_after&#x60;, including the midnight rule for a bare date. (optional)
   * @param supplier Only shipments supplied by this company. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param forwarder Only shipments handled by this forwarder. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param customer Only shipments for this customer. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param warehouseId Only shipments delivered to this warehouse. A warehouse id (&#x60;whs_&#x60; prefix); anything else is a 400. For the default warehouse this includes the shipments that just follow it. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param destinationCountry Only shipments going to one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;NL&#x60; or &#x60;ES&#x60;, comma separated (a country name is understood too). The same filter as the destination country on the shipments page. Matches the &#x60;destination.country&#x60; of a shipment. Given together with &#x60;destination_port&#x60;, a shipment that matches either is listed, as on the shipments page. (optional)
   * @param destinationPort Only shipments going to one of these ports: UN/LOCODE codes such as &#x60;NLRTM&#x60;, comma separated, as a shipment&#39;s &#x60;destination.code&#x60; shows them (a port name is understood too). When combined with &#x60;destination_country&#x60;, a shipment matches either. (optional)
   * @param produce Only shipments with a packing line of one of these produce, named as a shipment&#39;s &#x60;produce&#x60; lists them (lowercase), such as &#x60;avocado&#x60;. Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;produce[]&#x3D;&#x60;. (optional)
   * @param calibre Only shipments with a packing line of one of these calibres, such as &#x60;18&#x60; or &#x60;XL&#x60;. Needs &#x60;produce&#x60; (or a &#x60;saved_view&#x60; that stores one): a calibre means something only within a produce, so without it the request is a 400. (optional)
   * @param origin Only shipments from one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;PE&#x60;, comma separated (a country name is understood too). Matches the &#x60;origin.country&#x60; of a shipment. (optional)
   * @param consignor Only shipments from one of these consignors, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignor[]&#x3D;&#x60;. (optional)
   * @param consignee Only shipments from one of these consignees, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignee[]&#x3D;&#x60;. (optional)
   * @param ggn Only shipments with a packing line of one of these GGNs (GLOBALG.A.P. numbers), exact match, comma separated. (optional)
   * @param variety Only shipments with a packing line of one of these varieties, exact match, comma separated. Repeat the parameter as &#x60;variety[]&#x3D;&#x60; for a value that holds a comma. (optional)
   * @param category Only shipments with a packing line of one of these quality categories, exact match, comma separated. (optional)
   * @param packFormat Only shipments with a packing line of one of these pack formats, exact match, comma separated. (optional)
   * @param savedView Apply the filters of a saved view: a saved view id (&#x60;svw_&#x60; prefix) from &#x60;list_saved_views&#x60;, the token user&#39;s own or one shared with the organization. It applies the search text, destination, produce, calibre and cargo filters, labels to have and to lack, company and warehouse the view stores. Each of &#x60;q&#x60;, &#x60;warehouse_id&#x60;, &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; that you pass replaces the view&#39;s own value of that filter (&#x60;destination_country&#x60; or &#x60;destination_port&#x60; replaces the view&#39;s whole destination, country and port); every other parameter applies in addition (AND), so &#x60;labels&#x60; adds to the labels of the view. The view&#39;s tab and sorting are not applied: use &#x60;status&#x60;, &#x60;archived&#x60; and the other parameters for that. A malformed id is a 400; an id that is not one of the token user&#39;s views is a 404. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;ShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentList> listShipmentsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable List<String> labels, @jakarta.annotation.Nullable String archived, @jakarta.annotation.Nullable String createdAfter, @jakarta.annotation.Nullable String createdBefore, @jakarta.annotation.Nullable String updatedAfter, @jakarta.annotation.Nullable String updatedBefore, @jakarta.annotation.Nullable List<String> erpStatus, @jakarta.annotation.Nullable List<String> dealType, @jakarta.annotation.Nullable String etaAfter, @jakarta.annotation.Nullable String etaBefore, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable String forwarder, @jakarta.annotation.Nullable String customer, @jakarta.annotation.Nullable String warehouseId, @jakarta.annotation.Nullable List<String> destinationCountry, @jakarta.annotation.Nullable List<String> destinationPort, @jakarta.annotation.Nullable List<String> produce, @jakarta.annotation.Nullable List<String> calibre, @jakarta.annotation.Nullable List<String> origin, @jakarta.annotation.Nullable List<String> consignor, @jakarta.annotation.Nullable List<String> consignee, @jakarta.annotation.Nullable List<String> ggn, @jakarta.annotation.Nullable List<String> variety, @jakarta.annotation.Nullable List<String> category, @jakarta.annotation.Nullable List<String> packFormat, @jakarta.annotation.Nullable String savedView, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listShipmentsWithHttpInfo(trackberryVersion, q, status, labels, archived, createdAfter, createdBefore, updatedAfter, updatedBefore, erpStatus, dealType, etaAfter, etaBefore, supplier, forwarder, customer, warehouseId, destinationCountry, destinationPort, produce, calibre, origin, consignor, consignee, ggn, variety, category, packFormat, savedView, limit, startingAfter, null);
  }

  /**
   * List and search shipments
   * Use this to find shipments, to sync the whole book, or to answer questions like \&quot;what is arriving next week\&quot; (&#x60;eta_after&#x60; and &#x60;eta_before&#x60;) or \&quot;which shipments are in transit\&quot; (&#x60;status&#x60;). Newest first, keyset paged. Shipments still waiting for approval are never listed. Archived shipments are left out unless &#x60;archived&#x60; says otherwise. Each item is the full shipment object, the same as &#x60;get_shipment&#x60;. All parameters are optional and combine with AND. &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; are the filters of the shipments page; the values of one of them are alternatives (OR), and &#x60;destination_country&#x60; with &#x60;destination_port&#x60; match either. &#x60;saved_view&#x60; applies a saved view&#39;s filters.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param q Free-text search. Case-insensitive, partial matches on the shipment reference, the ERP reference, the transport reference (bill of lading or air waybill number), the consignor and consignee names (also tolerant of small spelling differences), container numbers, and produce names (common aliases are understood). Spaces and dashes are ignored when matching transport references and container numbers, so &#x60;MSCU 123456-7&#x60; finds &#x60;MSCU1234567&#x60;. An empty value means no search. (optional)
   * @param status Only shipments in one of these statuses. One comma-separated value. Repeating the parameter is not supported (only the last occurrence is used) and &#x60;status[]&#x3D;&#x60; is a 400. The status &#x60;error&#x60; exists on shipments but cannot be filtered on. Omit to get every status. (optional)
   * @param labels Only shipments that carry all of these labels (AND, not OR). One comma-separated value of label ids (&#x60;lbl_&#x60; prefix), as found in &#x60;labels[].id&#x60; on shipments. A malformed id is a 400. (optional)
   * @param archived Whether to include archived shipments. &#x60;false&#x60; (the default) lists only active ones, &#x60;true&#x60; only archived ones, &#x60;any&#x60; both. (optional, default to false)
   * @param createdAfter Only shipments created at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. (optional)
   * @param createdBefore Only shipments created at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day: &#x60;created_before&#x3D;2026-09-30&#x60; excludes everything created after 00:00 UTC on 30 September. To include a whole day, pass the following day or a full date-time. (optional)
   * @param updatedAfter Only shipments changed at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. A shipment&#39;s &#x60;updated_at&#x60; moves with any change to it, including its &#x60;erp_review_status&#x60; turning &#x60;ready&#x60;, so an ERP can poll with the time of its last poll. (optional)
   * @param updatedBefore Only shipments changed at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day, as for &#x60;created_before&#x60;. (optional)
   * @param erpStatus Only shipments at one of these ERP review statuses: &#x60;needs_review&#x60;, &#x60;ready&#x60;, &#x60;exported&#x60;, &#x60;changed_since_export&#x60; or &#x60;erp_failed&#x60;. One comma-separated value. An unknown value is a 400. An ERP integration polls &#x60;ready,changed_since_export&#x60; every few minutes: &#x60;ready&#x60; for new imports, &#x60;changed_since_export&#x60; for figures that changed after the import. It polls &#x60;exported&#x60; apart and less often (every 30 or 60 minutes) for ETA, ETD and port updates: an exported shipment comes back each time its tracking is updated. Every shipment in the answer carries its own &#x60;erp_status&#x60;. It leaves &#x60;erp_failed&#x60; out: that is a shipment it reported with &#x60;report_erp_import_failed&#x60;, which comes back as &#x60;ready&#x60; once a person has dealt with the errors. Omit for every status. (optional)
   * @param dealType Only shipments with one of these deal types, the one a shipment&#39;s &#x60;deal_type&#x60; shows (its own, else its supplier&#39;s default, else the organization&#39;s): &#x60;fixed_price&#x60;, &#x60;commission&#x60;, or &#x60;none&#x60; for the shipments with none. One comma-separated value. An unknown value is a 400. Omit for every deal type. (optional)
   * @param etaAfter Only shipments whose &#x60;effective_eta&#x60; is at or after this moment (inclusive). Shipments with no ETA at all never match once either &#x60;eta_after&#x60; or &#x60;eta_before&#x60; is given. ISO 8601 date-time or bare date (midnight UTC). (optional)
   * @param etaBefore Only shipments whose &#x60;effective_eta&#x60; is at or before this moment (inclusive). Same rules as &#x60;eta_after&#x60;, including the midnight rule for a bare date. (optional)
   * @param supplier Only shipments supplied by this company. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param forwarder Only shipments handled by this forwarder. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param customer Only shipments for this customer. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param warehouseId Only shipments delivered to this warehouse. A warehouse id (&#x60;whs_&#x60; prefix); anything else is a 400. For the default warehouse this includes the shipments that just follow it. A well-formed id that is not in this organization simply matches nothing. (optional)
   * @param destinationCountry Only shipments going to one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;NL&#x60; or &#x60;ES&#x60;, comma separated (a country name is understood too). The same filter as the destination country on the shipments page. Matches the &#x60;destination.country&#x60; of a shipment. Given together with &#x60;destination_port&#x60;, a shipment that matches either is listed, as on the shipments page. (optional)
   * @param destinationPort Only shipments going to one of these ports: UN/LOCODE codes such as &#x60;NLRTM&#x60;, comma separated, as a shipment&#39;s &#x60;destination.code&#x60; shows them (a port name is understood too). When combined with &#x60;destination_country&#x60;, a shipment matches either. (optional)
   * @param produce Only shipments with a packing line of one of these produce, named as a shipment&#39;s &#x60;produce&#x60; lists them (lowercase), such as &#x60;avocado&#x60;. Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;produce[]&#x3D;&#x60;. (optional)
   * @param calibre Only shipments with a packing line of one of these calibres, such as &#x60;18&#x60; or &#x60;XL&#x60;. Needs &#x60;produce&#x60; (or a &#x60;saved_view&#x60; that stores one): a calibre means something only within a produce, so without it the request is a 400. (optional)
   * @param origin Only shipments from one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;PE&#x60;, comma separated (a country name is understood too). Matches the &#x60;origin.country&#x60; of a shipment. (optional)
   * @param consignor Only shipments from one of these consignors, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignor[]&#x3D;&#x60;. (optional)
   * @param consignee Only shipments from one of these consignees, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignee[]&#x3D;&#x60;. (optional)
   * @param ggn Only shipments with a packing line of one of these GGNs (GLOBALG.A.P. numbers), exact match, comma separated. (optional)
   * @param variety Only shipments with a packing line of one of these varieties, exact match, comma separated. Repeat the parameter as &#x60;variety[]&#x3D;&#x60; for a value that holds a comma. (optional)
   * @param category Only shipments with a packing line of one of these quality categories, exact match, comma separated. (optional)
   * @param packFormat Only shipments with a packing line of one of these pack formats, exact match, comma separated. (optional)
   * @param savedView Apply the filters of a saved view: a saved view id (&#x60;svw_&#x60; prefix) from &#x60;list_saved_views&#x60;, the token user&#39;s own or one shared with the organization. It applies the search text, destination, produce, calibre and cargo filters, labels to have and to lack, company and warehouse the view stores. Each of &#x60;q&#x60;, &#x60;warehouse_id&#x60;, &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; that you pass replaces the view&#39;s own value of that filter (&#x60;destination_country&#x60; or &#x60;destination_port&#x60; replaces the view&#39;s whole destination, country and port); every other parameter applies in addition (AND), so &#x60;labels&#x60; adds to the labels of the view. The view&#39;s tab and sorting are not applied: use &#x60;status&#x60;, &#x60;archived&#x60; and the other parameters for that. A malformed id is a 400; an id that is not one of the token user&#39;s views is a 404. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentList> listShipmentsWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable List<String> labels, @jakarta.annotation.Nullable String archived, @jakarta.annotation.Nullable String createdAfter, @jakarta.annotation.Nullable String createdBefore, @jakarta.annotation.Nullable String updatedAfter, @jakarta.annotation.Nullable String updatedBefore, @jakarta.annotation.Nullable List<String> erpStatus, @jakarta.annotation.Nullable List<String> dealType, @jakarta.annotation.Nullable String etaAfter, @jakarta.annotation.Nullable String etaBefore, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable String forwarder, @jakarta.annotation.Nullable String customer, @jakarta.annotation.Nullable String warehouseId, @jakarta.annotation.Nullable List<String> destinationCountry, @jakarta.annotation.Nullable List<String> destinationPort, @jakarta.annotation.Nullable List<String> produce, @jakarta.annotation.Nullable List<String> calibre, @jakarta.annotation.Nullable List<String> origin, @jakarta.annotation.Nullable List<String> consignor, @jakarta.annotation.Nullable List<String> consignee, @jakarta.annotation.Nullable List<String> ggn, @jakarta.annotation.Nullable List<String> variety, @jakarta.annotation.Nullable List<String> category, @jakarta.annotation.Nullable List<String> packFormat, @jakarta.annotation.Nullable String savedView, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listShipmentsRequestBuilder(trackberryVersion, q, status, labels, archived, createdAfter, createdBefore, updatedAfter, updatedBefore, erpStatus, dealType, etaAfter, etaBefore, supplier, forwarder, customer, warehouseId, destinationCountry, destinationPort, produce, calibre, origin, consignor, consignee, ggn, variety, category, packFormat, savedView, limit, startingAfter, headers);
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
          throw getApiException("listShipments", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ShipmentList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ShipmentList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ShipmentList>() {});
        

        return new ApiResponse<ShipmentList>(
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

  private HttpRequest.Builder listShipmentsRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable List<String> status, @jakarta.annotation.Nullable List<String> labels, @jakarta.annotation.Nullable String archived, @jakarta.annotation.Nullable String createdAfter, @jakarta.annotation.Nullable String createdBefore, @jakarta.annotation.Nullable String updatedAfter, @jakarta.annotation.Nullable String updatedBefore, @jakarta.annotation.Nullable List<String> erpStatus, @jakarta.annotation.Nullable List<String> dealType, @jakarta.annotation.Nullable String etaAfter, @jakarta.annotation.Nullable String etaBefore, @jakarta.annotation.Nullable String supplier, @jakarta.annotation.Nullable String forwarder, @jakarta.annotation.Nullable String customer, @jakarta.annotation.Nullable String warehouseId, @jakarta.annotation.Nullable List<String> destinationCountry, @jakarta.annotation.Nullable List<String> destinationPort, @jakarta.annotation.Nullable List<String> produce, @jakarta.annotation.Nullable List<String> calibre, @jakarta.annotation.Nullable List<String> origin, @jakarta.annotation.Nullable List<String> consignor, @jakarta.annotation.Nullable List<String> consignee, @jakarta.annotation.Nullable List<String> ggn, @jakarta.annotation.Nullable List<String> variety, @jakarta.annotation.Nullable List<String> category, @jakarta.annotation.Nullable List<String> packFormat, @jakarta.annotation.Nullable String savedView, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "q";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("q", q));
    localVarQueryParameterBaseName = "status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "status", status));
    localVarQueryParameterBaseName = "labels";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "labels", labels));
    localVarQueryParameterBaseName = "archived";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("archived", archived));
    localVarQueryParameterBaseName = "created_after";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("created_after", createdAfter));
    localVarQueryParameterBaseName = "created_before";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("created_before", createdBefore));
    localVarQueryParameterBaseName = "updated_after";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("updated_after", updatedAfter));
    localVarQueryParameterBaseName = "updated_before";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("updated_before", updatedBefore));
    localVarQueryParameterBaseName = "erp_status";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "erp_status", erpStatus));
    localVarQueryParameterBaseName = "deal_type";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "deal_type", dealType));
    localVarQueryParameterBaseName = "eta_after";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("eta_after", etaAfter));
    localVarQueryParameterBaseName = "eta_before";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("eta_before", etaBefore));
    localVarQueryParameterBaseName = "supplier";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("supplier", supplier));
    localVarQueryParameterBaseName = "forwarder";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("forwarder", forwarder));
    localVarQueryParameterBaseName = "customer";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("customer", customer));
    localVarQueryParameterBaseName = "warehouse_id";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("warehouse_id", warehouseId));
    localVarQueryParameterBaseName = "destination_country";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "destination_country", destinationCountry));
    localVarQueryParameterBaseName = "destination_port";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "destination_port", destinationPort));
    localVarQueryParameterBaseName = "produce";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "produce", produce));
    localVarQueryParameterBaseName = "calibre";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "calibre", calibre));
    localVarQueryParameterBaseName = "origin";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "origin", origin));
    localVarQueryParameterBaseName = "consignor";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "consignor", consignor));
    localVarQueryParameterBaseName = "consignee";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "consignee", consignee));
    localVarQueryParameterBaseName = "ggn";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "ggn", ggn));
    localVarQueryParameterBaseName = "variety";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "variety", variety));
    localVarQueryParameterBaseName = "category";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "category", category));
    localVarQueryParameterBaseName = "pack_format";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("csv", "pack_format", packFormat));
    localVarQueryParameterBaseName = "saved_view";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("saved_view", savedView));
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


  public static final class APIListShipmentsRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String q; // Free-text search. Case-insensitive, partial matches on the shipment reference, the ERP reference, the transport reference (bill of lading or air waybill number), the consignor and consignee names (also tolerant of small spelling differences), container numbers, and produce names (common aliases are understood). Spaces and dashes are ignored when matching transport references and container numbers, so &#x60;MSCU 123456-7&#x60; finds &#x60;MSCU1234567&#x60;. An empty value means no search. (optional)
    @jakarta.annotation.Nullable
    private List<String> status; // Only shipments in one of these statuses. One comma-separated value. Repeating the parameter is not supported (only the last occurrence is used) and &#x60;status[]&#x3D;&#x60; is a 400. The status &#x60;error&#x60; exists on shipments but cannot be filtered on. Omit to get every status. (optional)
    @jakarta.annotation.Nullable
    private List<String> labels; // Only shipments that carry all of these labels (AND, not OR). One comma-separated value of label ids (&#x60;lbl_&#x60; prefix), as found in &#x60;labels[].id&#x60; on shipments. A malformed id is a 400. (optional)
    @jakarta.annotation.Nullable
    private String archived; // Whether to include archived shipments. &#x60;false&#x60; (the default) lists only active ones, &#x60;true&#x60; only archived ones, &#x60;any&#x60; both. (optional, default to false)
    @jakarta.annotation.Nullable
    private String createdAfter; // Only shipments created at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. (optional)
    @jakarta.annotation.Nullable
    private String createdBefore; // Only shipments created at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day: &#x60;created_before&#x3D;2026-09-30&#x60; excludes everything created after 00:00 UTC on 30 September. To include a whole day, pass the following day or a full date-time. (optional)
    @jakarta.annotation.Nullable
    private String updatedAfter; // Only shipments changed at or after this moment (inclusive). ISO 8601 date-time, or a bare date meaning midnight UTC at the start of that day. A shipment&#39;s &#x60;updated_at&#x60; moves with any change to it, including its &#x60;erp_review_status&#x60; turning &#x60;ready&#x60;, so an ERP can poll with the time of its last poll. (optional)
    @jakarta.annotation.Nullable
    private String updatedBefore; // Only shipments changed at or before this moment (inclusive). ISO 8601 date-time, or a bare date, which means midnight UTC at the start of that day, as for &#x60;created_before&#x60;. (optional)
    @jakarta.annotation.Nullable
    private List<String> erpStatus; // Only shipments at one of these ERP review statuses: &#x60;needs_review&#x60;, &#x60;ready&#x60;, &#x60;exported&#x60;, &#x60;changed_since_export&#x60; or &#x60;erp_failed&#x60;. One comma-separated value. An unknown value is a 400. An ERP integration polls &#x60;ready,changed_since_export&#x60; every few minutes: &#x60;ready&#x60; for new imports, &#x60;changed_since_export&#x60; for figures that changed after the import. It polls &#x60;exported&#x60; apart and less often (every 30 or 60 minutes) for ETA, ETD and port updates: an exported shipment comes back each time its tracking is updated. Every shipment in the answer carries its own &#x60;erp_status&#x60;. It leaves &#x60;erp_failed&#x60; out: that is a shipment it reported with &#x60;report_erp_import_failed&#x60;, which comes back as &#x60;ready&#x60; once a person has dealt with the errors. Omit for every status. (optional)
    @jakarta.annotation.Nullable
    private List<String> dealType; // Only shipments with one of these deal types, the one a shipment&#39;s &#x60;deal_type&#x60; shows (its own, else its supplier&#39;s default, else the organization&#39;s): &#x60;fixed_price&#x60;, &#x60;commission&#x60;, or &#x60;none&#x60; for the shipments with none. One comma-separated value. An unknown value is a 400. Omit for every deal type. (optional)
    @jakarta.annotation.Nullable
    private String etaAfter; // Only shipments whose &#x60;effective_eta&#x60; is at or after this moment (inclusive). Shipments with no ETA at all never match once either &#x60;eta_after&#x60; or &#x60;eta_before&#x60; is given. ISO 8601 date-time or bare date (midnight UTC). (optional)
    @jakarta.annotation.Nullable
    private String etaBefore; // Only shipments whose &#x60;effective_eta&#x60; is at or before this moment (inclusive). Same rules as &#x60;eta_after&#x60;, including the midnight rule for a bare date. (optional)
    @jakarta.annotation.Nullable
    private String supplier; // Only shipments supplied by this company. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
    @jakarta.annotation.Nullable
    private String forwarder; // Only shipments handled by this forwarder. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
    @jakarta.annotation.Nullable
    private String customer; // Only shipments for this customer. A company id (&#x60;cmp_&#x60; prefix) from &#x60;list_companies&#x60;; anything else is a 400. A well-formed id that is not in this organization simply matches nothing. (optional)
    @jakarta.annotation.Nullable
    private String warehouseId; // Only shipments delivered to this warehouse. A warehouse id (&#x60;whs_&#x60; prefix); anything else is a 400. For the default warehouse this includes the shipments that just follow it. A well-formed id that is not in this organization simply matches nothing. (optional)
    @jakarta.annotation.Nullable
    private List<String> destinationCountry; // Only shipments going to one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;NL&#x60; or &#x60;ES&#x60;, comma separated (a country name is understood too). The same filter as the destination country on the shipments page. Matches the &#x60;destination.country&#x60; of a shipment. Given together with &#x60;destination_port&#x60;, a shipment that matches either is listed, as on the shipments page. (optional)
    @jakarta.annotation.Nullable
    private List<String> destinationPort; // Only shipments going to one of these ports: UN/LOCODE codes such as &#x60;NLRTM&#x60;, comma separated, as a shipment&#39;s &#x60;destination.code&#x60; shows them (a port name is understood too). When combined with &#x60;destination_country&#x60;, a shipment matches either. (optional)
    @jakarta.annotation.Nullable
    private List<String> produce; // Only shipments with a packing line of one of these produce, named as a shipment&#39;s &#x60;produce&#x60; lists them (lowercase), such as &#x60;avocado&#x60;. Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;produce[]&#x3D;&#x60;. (optional)
    @jakarta.annotation.Nullable
    private List<String> calibre; // Only shipments with a packing line of one of these calibres, such as &#x60;18&#x60; or &#x60;XL&#x60;. Needs &#x60;produce&#x60; (or a &#x60;saved_view&#x60; that stores one): a calibre means something only within a produce, so without it the request is a 400. (optional)
    @jakarta.annotation.Nullable
    private List<String> origin; // Only shipments from one of these countries: ISO 3166-1 alpha-2 codes such as &#x60;PE&#x60;, comma separated (a country name is understood too). Matches the &#x60;origin.country&#x60; of a shipment. (optional)
    @jakarta.annotation.Nullable
    private List<String> consignor; // Only shipments from one of these consignors, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignor[]&#x3D;&#x60;. (optional)
    @jakarta.annotation.Nullable
    private List<String> consignee; // Only shipments from one of these consignees, written as on the shipment (exact match, case sensitive). Comma separated; to give a name that holds a comma, repeat the parameter as &#x60;consignee[]&#x3D;&#x60;. (optional)
    @jakarta.annotation.Nullable
    private List<String> ggn; // Only shipments with a packing line of one of these GGNs (GLOBALG.A.P. numbers), exact match, comma separated. (optional)
    @jakarta.annotation.Nullable
    private List<String> variety; // Only shipments with a packing line of one of these varieties, exact match, comma separated. Repeat the parameter as &#x60;variety[]&#x3D;&#x60; for a value that holds a comma. (optional)
    @jakarta.annotation.Nullable
    private List<String> category; // Only shipments with a packing line of one of these quality categories, exact match, comma separated. (optional)
    @jakarta.annotation.Nullable
    private List<String> packFormat; // Only shipments with a packing line of one of these pack formats, exact match, comma separated. (optional)
    @jakarta.annotation.Nullable
    private String savedView; // Apply the filters of a saved view: a saved view id (&#x60;svw_&#x60; prefix) from &#x60;list_saved_views&#x60;, the token user&#39;s own or one shared with the organization. It applies the search text, destination, produce, calibre and cargo filters, labels to have and to lack, company and warehouse the view stores. Each of &#x60;q&#x60;, &#x60;warehouse_id&#x60;, &#x60;destination_country&#x60;, &#x60;destination_port&#x60;, &#x60;produce&#x60;, &#x60;calibre&#x60;, &#x60;origin&#x60;, &#x60;consignor&#x60;, &#x60;consignee&#x60;, &#x60;ggn&#x60;, &#x60;variety&#x60;, &#x60;category&#x60; and &#x60;pack_format&#x60; that you pass replaces the view&#39;s own value of that filter (&#x60;destination_country&#x60; or &#x60;destination_port&#x60; replaces the view&#39;s whole destination, country and port); every other parameter applies in addition (AND), so &#x60;labels&#x60; adds to the labels of the view. The view&#39;s tab and sorting are not applied: use &#x60;status&#x60;, &#x60;archived&#x60; and the other parameters for that. A malformed id is a 400; an id that is not one of the token user&#39;s views is a 404. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last shipment of the previous page. Must start with &#x60;shp_&#x60;; anything else is a 400. (optional)

    private APIListShipmentsRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.q = builder.q;
      this.status = builder.status;
      this.labels = builder.labels;
      this.archived = builder.archived;
      this.createdAfter = builder.createdAfter;
      this.createdBefore = builder.createdBefore;
      this.updatedAfter = builder.updatedAfter;
      this.updatedBefore = builder.updatedBefore;
      this.erpStatus = builder.erpStatus;
      this.dealType = builder.dealType;
      this.etaAfter = builder.etaAfter;
      this.etaBefore = builder.etaBefore;
      this.supplier = builder.supplier;
      this.forwarder = builder.forwarder;
      this.customer = builder.customer;
      this.warehouseId = builder.warehouseId;
      this.destinationCountry = builder.destinationCountry;
      this.destinationPort = builder.destinationPort;
      this.produce = builder.produce;
      this.calibre = builder.calibre;
      this.origin = builder.origin;
      this.consignor = builder.consignor;
      this.consignee = builder.consignee;
      this.ggn = builder.ggn;
      this.variety = builder.variety;
      this.category = builder.category;
      this.packFormat = builder.packFormat;
      this.savedView = builder.savedView;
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
    public List<String> status() {
      return status;
    }
    @jakarta.annotation.Nullable
    public List<String> labels() {
      return labels;
    }
    @jakarta.annotation.Nullable
    public String archived() {
      return archived;
    }
    @jakarta.annotation.Nullable
    public String createdAfter() {
      return createdAfter;
    }
    @jakarta.annotation.Nullable
    public String createdBefore() {
      return createdBefore;
    }
    @jakarta.annotation.Nullable
    public String updatedAfter() {
      return updatedAfter;
    }
    @jakarta.annotation.Nullable
    public String updatedBefore() {
      return updatedBefore;
    }
    @jakarta.annotation.Nullable
    public List<String> erpStatus() {
      return erpStatus;
    }
    @jakarta.annotation.Nullable
    public List<String> dealType() {
      return dealType;
    }
    @jakarta.annotation.Nullable
    public String etaAfter() {
      return etaAfter;
    }
    @jakarta.annotation.Nullable
    public String etaBefore() {
      return etaBefore;
    }
    @jakarta.annotation.Nullable
    public String supplier() {
      return supplier;
    }
    @jakarta.annotation.Nullable
    public String forwarder() {
      return forwarder;
    }
    @jakarta.annotation.Nullable
    public String customer() {
      return customer;
    }
    @jakarta.annotation.Nullable
    public String warehouseId() {
      return warehouseId;
    }
    @jakarta.annotation.Nullable
    public List<String> destinationCountry() {
      return destinationCountry;
    }
    @jakarta.annotation.Nullable
    public List<String> destinationPort() {
      return destinationPort;
    }
    @jakarta.annotation.Nullable
    public List<String> produce() {
      return produce;
    }
    @jakarta.annotation.Nullable
    public List<String> calibre() {
      return calibre;
    }
    @jakarta.annotation.Nullable
    public List<String> origin() {
      return origin;
    }
    @jakarta.annotation.Nullable
    public List<String> consignor() {
      return consignor;
    }
    @jakarta.annotation.Nullable
    public List<String> consignee() {
      return consignee;
    }
    @jakarta.annotation.Nullable
    public List<String> ggn() {
      return ggn;
    }
    @jakarta.annotation.Nullable
    public List<String> variety() {
      return variety;
    }
    @jakarta.annotation.Nullable
    public List<String> category() {
      return category;
    }
    @jakarta.annotation.Nullable
    public List<String> packFormat() {
      return packFormat;
    }
    @jakarta.annotation.Nullable
    public String savedView() {
      return savedView;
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
      private List<String> status;
      private List<String> labels;
      private String archived;
      private String createdAfter;
      private String createdBefore;
      private String updatedAfter;
      private String updatedBefore;
      private List<String> erpStatus;
      private List<String> dealType;
      private String etaAfter;
      private String etaBefore;
      private String supplier;
      private String forwarder;
      private String customer;
      private String warehouseId;
      private List<String> destinationCountry;
      private List<String> destinationPort;
      private List<String> produce;
      private List<String> calibre;
      private List<String> origin;
      private List<String> consignor;
      private List<String> consignee;
      private List<String> ggn;
      private List<String> variety;
      private List<String> category;
      private List<String> packFormat;
      private String savedView;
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
      public Builder status(@jakarta.annotation.Nullable List<String> status) {
        this.status = status;
        return this;
      }
      public Builder labels(@jakarta.annotation.Nullable List<String> labels) {
        this.labels = labels;
        return this;
      }
      public Builder archived(@jakarta.annotation.Nullable String archived) {
        this.archived = archived;
        return this;
      }
      public Builder createdAfter(@jakarta.annotation.Nullable String createdAfter) {
        this.createdAfter = createdAfter;
        return this;
      }
      public Builder createdBefore(@jakarta.annotation.Nullable String createdBefore) {
        this.createdBefore = createdBefore;
        return this;
      }
      public Builder updatedAfter(@jakarta.annotation.Nullable String updatedAfter) {
        this.updatedAfter = updatedAfter;
        return this;
      }
      public Builder updatedBefore(@jakarta.annotation.Nullable String updatedBefore) {
        this.updatedBefore = updatedBefore;
        return this;
      }
      public Builder erpStatus(@jakarta.annotation.Nullable List<String> erpStatus) {
        this.erpStatus = erpStatus;
        return this;
      }
      public Builder dealType(@jakarta.annotation.Nullable List<String> dealType) {
        this.dealType = dealType;
        return this;
      }
      public Builder etaAfter(@jakarta.annotation.Nullable String etaAfter) {
        this.etaAfter = etaAfter;
        return this;
      }
      public Builder etaBefore(@jakarta.annotation.Nullable String etaBefore) {
        this.etaBefore = etaBefore;
        return this;
      }
      public Builder supplier(@jakarta.annotation.Nullable String supplier) {
        this.supplier = supplier;
        return this;
      }
      public Builder forwarder(@jakarta.annotation.Nullable String forwarder) {
        this.forwarder = forwarder;
        return this;
      }
      public Builder customer(@jakarta.annotation.Nullable String customer) {
        this.customer = customer;
        return this;
      }
      public Builder warehouseId(@jakarta.annotation.Nullable String warehouseId) {
        this.warehouseId = warehouseId;
        return this;
      }
      public Builder destinationCountry(@jakarta.annotation.Nullable List<String> destinationCountry) {
        this.destinationCountry = destinationCountry;
        return this;
      }
      public Builder destinationPort(@jakarta.annotation.Nullable List<String> destinationPort) {
        this.destinationPort = destinationPort;
        return this;
      }
      public Builder produce(@jakarta.annotation.Nullable List<String> produce) {
        this.produce = produce;
        return this;
      }
      public Builder calibre(@jakarta.annotation.Nullable List<String> calibre) {
        this.calibre = calibre;
        return this;
      }
      public Builder origin(@jakarta.annotation.Nullable List<String> origin) {
        this.origin = origin;
        return this;
      }
      public Builder consignor(@jakarta.annotation.Nullable List<String> consignor) {
        this.consignor = consignor;
        return this;
      }
      public Builder consignee(@jakarta.annotation.Nullable List<String> consignee) {
        this.consignee = consignee;
        return this;
      }
      public Builder ggn(@jakarta.annotation.Nullable List<String> ggn) {
        this.ggn = ggn;
        return this;
      }
      public Builder variety(@jakarta.annotation.Nullable List<String> variety) {
        this.variety = variety;
        return this;
      }
      public Builder category(@jakarta.annotation.Nullable List<String> category) {
        this.category = category;
        return this;
      }
      public Builder packFormat(@jakarta.annotation.Nullable List<String> packFormat) {
        this.packFormat = packFormat;
        return this;
      }
      public Builder savedView(@jakarta.annotation.Nullable String savedView) {
        this.savedView = savedView;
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
      public APIListShipmentsRequest build() {
        return new APIListShipmentsRequest(this);
      }
    }
  }

  /**
   * Start tracking a container, B/L or air waybill
   * Use this when the user asks to track a container number, a bill of lading number or an air waybill: it makes the shipment and starts tracking it, as the New shipment form does with \&quot;start tracking\&quot; ticked. This registers the shipment with the carrier&#39;s tracking service and is billed like any new shipment, so confirm the number with the user first. The number is cleaned up (spaces, dashes, case); a container number must pass ISO 6346 and an air waybill its check digit, or it is a 400 &#x60;invalid_transport_reference&#x60; naming what is wrong. If the organization already has a live, unarchived shipment with that number, nothing new is made or billed: the answer is that shipment (200), and its tracking is started only if it never was. Two live shipments with the number is a 400 &#x60;ambiguous_reference&#x60;: use &#x60;start_shipment_tracking&#x60; on the one you mean. A new shipment, or a start, is refused with &#x60;billing_blocked&#x60; (403) when the plan or fair use does not allow it. Send an &#x60;Idempotency-Key&#x60; header, which is required: a retry with the same key and number returns the first shipment (200) and registers nothing more. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer is the shipment plus &#x60;created&#x60; and &#x60;tracking_started&#x60;, which say whether this call made it and whether it started (and billed) the tracking. A shipment waiting for approval that carries the number is a 400 &#x60;pending_approval&#x60; naming it: approve it first, so the number is not registered twice. A sandboxed organization (the sample one a directory reviewer uses) gets 201 with an untracked draft and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.created&#x60; and &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param apiRequest {@link APITrackShipmentRequest}
   * @return TrackShipment200Response
   * @throws ApiException if fails to make API call
   */
  public TrackShipment200Response trackShipment(APITrackShipmentRequest apiRequest) throws ApiException {
    return trackShipment(apiRequest, null);
  }

  /**
   * Start tracking a container, B/L or air waybill
   * Use this when the user asks to track a container number, a bill of lading number or an air waybill: it makes the shipment and starts tracking it, as the New shipment form does with \&quot;start tracking\&quot; ticked. This registers the shipment with the carrier&#39;s tracking service and is billed like any new shipment, so confirm the number with the user first. The number is cleaned up (spaces, dashes, case); a container number must pass ISO 6346 and an air waybill its check digit, or it is a 400 &#x60;invalid_transport_reference&#x60; naming what is wrong. If the organization already has a live, unarchived shipment with that number, nothing new is made or billed: the answer is that shipment (200), and its tracking is started only if it never was. Two live shipments with the number is a 400 &#x60;ambiguous_reference&#x60;: use &#x60;start_shipment_tracking&#x60; on the one you mean. A new shipment, or a start, is refused with &#x60;billing_blocked&#x60; (403) when the plan or fair use does not allow it. Send an &#x60;Idempotency-Key&#x60; header, which is required: a retry with the same key and number returns the first shipment (200) and registers nothing more. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer is the shipment plus &#x60;created&#x60; and &#x60;tracking_started&#x60;, which say whether this call made it and whether it started (and billed) the tracking. A shipment waiting for approval that carries the number is a 400 &#x60;pending_approval&#x60; naming it: approve it first, so the number is not registered twice. A sandboxed organization (the sample one a directory reviewer uses) gets 201 with an untracked draft and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.created&#x60; and &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param apiRequest {@link APITrackShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return TrackShipment200Response
   * @throws ApiException if fails to make API call
   */
  public TrackShipment200Response trackShipment(APITrackShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String idempotencyKey = apiRequest.idempotencyKey();
    @jakarta.annotation.Nonnull
    TrackShipmentRequest trackShipmentRequest = apiRequest.trackShipmentRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return trackShipment(idempotencyKey, trackShipmentRequest, trackberryVersion, headers);
  }

  /**
   * Start tracking a container, B/L or air waybill
   * Use this when the user asks to track a container number, a bill of lading number or an air waybill: it makes the shipment and starts tracking it, as the New shipment form does with \&quot;start tracking\&quot; ticked. This registers the shipment with the carrier&#39;s tracking service and is billed like any new shipment, so confirm the number with the user first. The number is cleaned up (spaces, dashes, case); a container number must pass ISO 6346 and an air waybill its check digit, or it is a 400 &#x60;invalid_transport_reference&#x60; naming what is wrong. If the organization already has a live, unarchived shipment with that number, nothing new is made or billed: the answer is that shipment (200), and its tracking is started only if it never was. Two live shipments with the number is a 400 &#x60;ambiguous_reference&#x60;: use &#x60;start_shipment_tracking&#x60; on the one you mean. A new shipment, or a start, is refused with &#x60;billing_blocked&#x60; (403) when the plan or fair use does not allow it. Send an &#x60;Idempotency-Key&#x60; header, which is required: a retry with the same key and number returns the first shipment (200) and registers nothing more. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer is the shipment plus &#x60;created&#x60; and &#x60;tracking_started&#x60;, which say whether this call made it and whether it started (and billed) the tracking. A shipment waiting for approval that carries the number is a 400 &#x60;pending_approval&#x60; naming it: approve it first, so the number is not registered twice. A sandboxed organization (the sample one a directory reviewer uses) gets 201 with an untracked draft and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.created&#x60; and &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param apiRequest {@link APITrackShipmentRequest}
   * @return ApiResponse&lt;TrackShipment200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<TrackShipment200Response> trackShipmentWithHttpInfo(APITrackShipmentRequest apiRequest) throws ApiException {
    return trackShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Start tracking a container, B/L or air waybill
   * Use this when the user asks to track a container number, a bill of lading number or an air waybill: it makes the shipment and starts tracking it, as the New shipment form does with \&quot;start tracking\&quot; ticked. This registers the shipment with the carrier&#39;s tracking service and is billed like any new shipment, so confirm the number with the user first. The number is cleaned up (spaces, dashes, case); a container number must pass ISO 6346 and an air waybill its check digit, or it is a 400 &#x60;invalid_transport_reference&#x60; naming what is wrong. If the organization already has a live, unarchived shipment with that number, nothing new is made or billed: the answer is that shipment (200), and its tracking is started only if it never was. Two live shipments with the number is a 400 &#x60;ambiguous_reference&#x60;: use &#x60;start_shipment_tracking&#x60; on the one you mean. A new shipment, or a start, is refused with &#x60;billing_blocked&#x60; (403) when the plan or fair use does not allow it. Send an &#x60;Idempotency-Key&#x60; header, which is required: a retry with the same key and number returns the first shipment (200) and registers nothing more. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer is the shipment plus &#x60;created&#x60; and &#x60;tracking_started&#x60;, which say whether this call made it and whether it started (and billed) the tracking. A shipment waiting for approval that carries the number is a 400 &#x60;pending_approval&#x60; naming it: approve it first, so the number is not registered twice. A sandboxed organization (the sample one a directory reviewer uses) gets 201 with an untracked draft and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.created&#x60; and &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param apiRequest {@link APITrackShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;TrackShipment200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<TrackShipment200Response> trackShipmentWithHttpInfo(APITrackShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String idempotencyKey = apiRequest.idempotencyKey();
    TrackShipmentRequest trackShipmentRequest = apiRequest.trackShipmentRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    return trackShipmentWithHttpInfo(idempotencyKey, trackShipmentRequest, trackberryVersion, headers);
  }

  /**
   * Start tracking a container, B/L or air waybill
   * Use this when the user asks to track a container number, a bill of lading number or an air waybill: it makes the shipment and starts tracking it, as the New shipment form does with \&quot;start tracking\&quot; ticked. This registers the shipment with the carrier&#39;s tracking service and is billed like any new shipment, so confirm the number with the user first. The number is cleaned up (spaces, dashes, case); a container number must pass ISO 6346 and an air waybill its check digit, or it is a 400 &#x60;invalid_transport_reference&#x60; naming what is wrong. If the organization already has a live, unarchived shipment with that number, nothing new is made or billed: the answer is that shipment (200), and its tracking is started only if it never was. Two live shipments with the number is a 400 &#x60;ambiguous_reference&#x60;: use &#x60;start_shipment_tracking&#x60; on the one you mean. A new shipment, or a start, is refused with &#x60;billing_blocked&#x60; (403) when the plan or fair use does not allow it. Send an &#x60;Idempotency-Key&#x60; header, which is required: a retry with the same key and number returns the first shipment (200) and registers nothing more. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer is the shipment plus &#x60;created&#x60; and &#x60;tracking_started&#x60;, which say whether this call made it and whether it started (and billed) the tracking. A shipment waiting for approval that carries the number is a 400 &#x60;pending_approval&#x60; naming it: approve it first, so the number is not registered twice. A sandboxed organization (the sample one a directory reviewer uses) gets 201 with an untracked draft and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.created&#x60; and &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param idempotencyKey A value you generate per request, such as a UUID, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same number returns the first shipment; with another number it is a 400 with code &#x60;idempotency_key_reused&#x60;. Missing, it is a 400 with code &#x60;idempotency_key_required&#x60;. (required)
   * @param trackShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return TrackShipment200Response
   * @throws ApiException if fails to make API call
   */
  public TrackShipment200Response trackShipment(@jakarta.annotation.Nonnull String idempotencyKey, @jakarta.annotation.Nonnull TrackShipmentRequest trackShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return trackShipment(idempotencyKey, trackShipmentRequest, trackberryVersion, null);
  }

  /**
   * Start tracking a container, B/L or air waybill
   * Use this when the user asks to track a container number, a bill of lading number or an air waybill: it makes the shipment and starts tracking it, as the New shipment form does with \&quot;start tracking\&quot; ticked. This registers the shipment with the carrier&#39;s tracking service and is billed like any new shipment, so confirm the number with the user first. The number is cleaned up (spaces, dashes, case); a container number must pass ISO 6346 and an air waybill its check digit, or it is a 400 &#x60;invalid_transport_reference&#x60; naming what is wrong. If the organization already has a live, unarchived shipment with that number, nothing new is made or billed: the answer is that shipment (200), and its tracking is started only if it never was. Two live shipments with the number is a 400 &#x60;ambiguous_reference&#x60;: use &#x60;start_shipment_tracking&#x60; on the one you mean. A new shipment, or a start, is refused with &#x60;billing_blocked&#x60; (403) when the plan or fair use does not allow it. Send an &#x60;Idempotency-Key&#x60; header, which is required: a retry with the same key and number returns the first shipment (200) and registers nothing more. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer is the shipment plus &#x60;created&#x60; and &#x60;tracking_started&#x60;, which say whether this call made it and whether it started (and billed) the tracking. A shipment waiting for approval that carries the number is a 400 &#x60;pending_approval&#x60; naming it: approve it first, so the number is not registered twice. A sandboxed organization (the sample one a directory reviewer uses) gets 201 with an untracked draft and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.created&#x60; and &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param idempotencyKey A value you generate per request, such as a UUID, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same number returns the first shipment; with another number it is a 400 with code &#x60;idempotency_key_reused&#x60;. Missing, it is a 400 with code &#x60;idempotency_key_required&#x60;. (required)
   * @param trackShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return TrackShipment200Response
   * @throws ApiException if fails to make API call
   */
  public TrackShipment200Response trackShipment(@jakarta.annotation.Nonnull String idempotencyKey, @jakarta.annotation.Nonnull TrackShipmentRequest trackShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<TrackShipment200Response> localVarResponse = trackShipmentWithHttpInfo(idempotencyKey, trackShipmentRequest, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Start tracking a container, B/L or air waybill
   * Use this when the user asks to track a container number, a bill of lading number or an air waybill: it makes the shipment and starts tracking it, as the New shipment form does with \&quot;start tracking\&quot; ticked. This registers the shipment with the carrier&#39;s tracking service and is billed like any new shipment, so confirm the number with the user first. The number is cleaned up (spaces, dashes, case); a container number must pass ISO 6346 and an air waybill its check digit, or it is a 400 &#x60;invalid_transport_reference&#x60; naming what is wrong. If the organization already has a live, unarchived shipment with that number, nothing new is made or billed: the answer is that shipment (200), and its tracking is started only if it never was. Two live shipments with the number is a 400 &#x60;ambiguous_reference&#x60;: use &#x60;start_shipment_tracking&#x60; on the one you mean. A new shipment, or a start, is refused with &#x60;billing_blocked&#x60; (403) when the plan or fair use does not allow it. Send an &#x60;Idempotency-Key&#x60; header, which is required: a retry with the same key and number returns the first shipment (200) and registers nothing more. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer is the shipment plus &#x60;created&#x60; and &#x60;tracking_started&#x60;, which say whether this call made it and whether it started (and billed) the tracking. A shipment waiting for approval that carries the number is a 400 &#x60;pending_approval&#x60; naming it: approve it first, so the number is not registered twice. A sandboxed organization (the sample one a directory reviewer uses) gets 201 with an untracked draft and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.created&#x60; and &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param idempotencyKey A value you generate per request, such as a UUID, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same number returns the first shipment; with another number it is a 400 with code &#x60;idempotency_key_reused&#x60;. Missing, it is a 400 with code &#x60;idempotency_key_required&#x60;. (required)
   * @param trackShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;TrackShipment200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<TrackShipment200Response> trackShipmentWithHttpInfo(@jakarta.annotation.Nonnull String idempotencyKey, @jakarta.annotation.Nonnull TrackShipmentRequest trackShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return trackShipmentWithHttpInfo(idempotencyKey, trackShipmentRequest, trackberryVersion, null);
  }

  /**
   * Start tracking a container, B/L or air waybill
   * Use this when the user asks to track a container number, a bill of lading number or an air waybill: it makes the shipment and starts tracking it, as the New shipment form does with \&quot;start tracking\&quot; ticked. This registers the shipment with the carrier&#39;s tracking service and is billed like any new shipment, so confirm the number with the user first. The number is cleaned up (spaces, dashes, case); a container number must pass ISO 6346 and an air waybill its check digit, or it is a 400 &#x60;invalid_transport_reference&#x60; naming what is wrong. If the organization already has a live, unarchived shipment with that number, nothing new is made or billed: the answer is that shipment (200), and its tracking is started only if it never was. Two live shipments with the number is a 400 &#x60;ambiguous_reference&#x60;: use &#x60;start_shipment_tracking&#x60; on the one you mean. A new shipment, or a start, is refused with &#x60;billing_blocked&#x60; (403) when the plan or fair use does not allow it. Send an &#x60;Idempotency-Key&#x60; header, which is required: a retry with the same key and number returns the first shipment (200) and registers nothing more. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. The answer is the shipment plus &#x60;created&#x60; and &#x60;tracking_started&#x60;, which say whether this call made it and whether it started (and billed) the tracking. A shipment waiting for approval that carries the number is a 400 &#x60;pending_approval&#x60; naming it: approve it first, so the number is not registered twice. A sandboxed organization (the sample one a directory reviewer uses) gets 201 with an untracked draft and &#x60;tracking_started: false&#x60;: nothing is registered or billed. Recorded in the audit log as &#x60;shipment.created&#x60; and &#x60;shipment.tracking_started&#x60;, made through the API.
   * @param idempotencyKey A value you generate per request, such as a UUID, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same number returns the first shipment; with another number it is a 400 with code &#x60;idempotency_key_reused&#x60;. Missing, it is a 400 with code &#x60;idempotency_key_required&#x60;. (required)
   * @param trackShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;TrackShipment200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<TrackShipment200Response> trackShipmentWithHttpInfo(@jakarta.annotation.Nonnull String idempotencyKey, @jakarta.annotation.Nonnull TrackShipmentRequest trackShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = trackShipmentRequestBuilder(idempotencyKey, trackShipmentRequest, trackberryVersion, headers);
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
          throw getApiException("trackShipment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<TrackShipment200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        TrackShipment200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<TrackShipment200Response>() {});
        

        return new ApiResponse<TrackShipment200Response>(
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

  private HttpRequest.Builder trackShipmentRequestBuilder(@jakarta.annotation.Nonnull String idempotencyKey, @jakarta.annotation.Nonnull TrackShipmentRequest trackShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'idempotencyKey' is set
    if (idempotencyKey == null) {
      throw new ApiException(400, "Missing the required parameter 'idempotencyKey' when calling trackShipment");
    }
    // verify the required parameter 'trackShipmentRequest' is set
    if (trackShipmentRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'trackShipmentRequest' when calling trackShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments";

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(trackShipmentRequest);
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


  public static final class APITrackShipmentRequest {
    @jakarta.annotation.Nonnull
    private String idempotencyKey; // A value you generate per request, such as a UUID, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same number returns the first shipment; with another number it is a 400 with code &#x60;idempotency_key_reused&#x60;. Missing, it is a 400 with code &#x60;idempotency_key_required&#x60;. (required)
    @jakarta.annotation.Nonnull
    private TrackShipmentRequest trackShipmentRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APITrackShipmentRequest(Builder builder) {
      this.idempotencyKey = builder.idempotencyKey;
      this.trackShipmentRequest = builder.trackShipmentRequest;
      this.trackberryVersion = builder.trackberryVersion;
    }
    @jakarta.annotation.Nonnull
    public String idempotencyKey() {
      return idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public TrackShipmentRequest trackShipmentRequest() {
      return trackShipmentRequest;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String idempotencyKey;
      private TrackShipmentRequest trackShipmentRequest;
      private String trackberryVersion;

      public Builder idempotencyKey(@jakarta.annotation.Nonnull String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
        return this;
      }
      public Builder trackShipmentRequest(@jakarta.annotation.Nonnull TrackShipmentRequest trackShipmentRequest) {
        this.trackShipmentRequest = trackShipmentRequest;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public APITrackShipmentRequest build() {
        return new APITrackShipmentRequest(this);
      }
    }
  }

  /**
   * Correct a shipment&#39;s details
   * Use this to correct low-risk header fields of a shipment: &#x60;reference&#x60;, &#x60;erp_reference&#x60;, &#x60;consignor&#x60;, &#x60;delivery_place&#x60;, &#x60;eta&#x60;, &#x60;etd&#x60;, &#x60;load_type&#x60;, &#x60;house_bl&#x60;, &#x60;forwarder_reference&#x60;, &#x60;forwarder_eta&#x60;, &#x60;warehouse_id&#x60; (the warehouse it is delivered to; null goes back to the organization&#39;s default), &#x60;supplier_erp_code&#x60; or &#x60;supplier_erp_code_id&#x60; (which of the supplier&#39;s ERP codes the shipment goes to the ERP with; null goes back to the supplier&#39;s default) and &#x60;deal_type&#x60; (&#x60;fixed_price&#x60; or &#x60;commission&#x60;; null goes back to the supplier&#39;s default deal type, then the organization&#39;s). Only the fields you send change; a null clears a field (except &#x60;reference&#x60;, which cannot be blank). &#x60;eta&#x60;, &#x60;etd&#x60; and &#x60;forwarder_eta&#x60; are days as &#x60;YYYY-MM-DD&#x60;; ETA and ETD are read on the port&#39;s clock, as the edit form does. It goes through the same update as the shipment&#39;s edit form: the same validations (a duplicate &#x60;reference&#x60; or a too-short &#x60;house_bl&#x60; is a 400 naming the field), and a value set here outranks what documents and tracking say from then on. The container, B/L or AWB number and the transport type (&#x60;transport_reference&#x60;, &#x60;transport_type&#x60;) are refused with a 400 and the code &#x60;use_transport_reference_endpoint&#x60;: changing them releases the carrier registration and notifies the shipment&#39;s subscribers, so they have their own endpoint, &#x60;POST /shipments/{shipment_id}/transport_reference&#x60;. The answer lists &#x60;changes&#x60;, each changed field with its old and new value; a value the shipment already holds is not a change, so repeating a request is safe and audits nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Each change is recorded in the audit log as &#x60;shipment.field_changed&#x60; (or &#x60;shipment.reference_changed&#x60;), made through the API.
   * @param apiRequest {@link APIUpdateShipmentRequest}
   * @return ShipmentUpdate
   * @throws ApiException if fails to make API call
   */
  public ShipmentUpdate updateShipment(APIUpdateShipmentRequest apiRequest) throws ApiException {
    return updateShipment(apiRequest, null);
  }

  /**
   * Correct a shipment&#39;s details
   * Use this to correct low-risk header fields of a shipment: &#x60;reference&#x60;, &#x60;erp_reference&#x60;, &#x60;consignor&#x60;, &#x60;delivery_place&#x60;, &#x60;eta&#x60;, &#x60;etd&#x60;, &#x60;load_type&#x60;, &#x60;house_bl&#x60;, &#x60;forwarder_reference&#x60;, &#x60;forwarder_eta&#x60;, &#x60;warehouse_id&#x60; (the warehouse it is delivered to; null goes back to the organization&#39;s default), &#x60;supplier_erp_code&#x60; or &#x60;supplier_erp_code_id&#x60; (which of the supplier&#39;s ERP codes the shipment goes to the ERP with; null goes back to the supplier&#39;s default) and &#x60;deal_type&#x60; (&#x60;fixed_price&#x60; or &#x60;commission&#x60;; null goes back to the supplier&#39;s default deal type, then the organization&#39;s). Only the fields you send change; a null clears a field (except &#x60;reference&#x60;, which cannot be blank). &#x60;eta&#x60;, &#x60;etd&#x60; and &#x60;forwarder_eta&#x60; are days as &#x60;YYYY-MM-DD&#x60;; ETA and ETD are read on the port&#39;s clock, as the edit form does. It goes through the same update as the shipment&#39;s edit form: the same validations (a duplicate &#x60;reference&#x60; or a too-short &#x60;house_bl&#x60; is a 400 naming the field), and a value set here outranks what documents and tracking say from then on. The container, B/L or AWB number and the transport type (&#x60;transport_reference&#x60;, &#x60;transport_type&#x60;) are refused with a 400 and the code &#x60;use_transport_reference_endpoint&#x60;: changing them releases the carrier registration and notifies the shipment&#39;s subscribers, so they have their own endpoint, &#x60;POST /shipments/{shipment_id}/transport_reference&#x60;. The answer lists &#x60;changes&#x60;, each changed field with its old and new value; a value the shipment already holds is not a change, so repeating a request is safe and audits nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Each change is recorded in the audit log as &#x60;shipment.field_changed&#x60; (or &#x60;shipment.reference_changed&#x60;), made through the API.
   * @param apiRequest {@link APIUpdateShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ShipmentUpdate
   * @throws ApiException if fails to make API call
   */
  public ShipmentUpdate updateShipment(APIUpdateShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    UpdateShipmentRequest updateShipmentRequest = apiRequest.updateShipmentRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateShipment(id, updateShipmentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Correct a shipment&#39;s details
   * Use this to correct low-risk header fields of a shipment: &#x60;reference&#x60;, &#x60;erp_reference&#x60;, &#x60;consignor&#x60;, &#x60;delivery_place&#x60;, &#x60;eta&#x60;, &#x60;etd&#x60;, &#x60;load_type&#x60;, &#x60;house_bl&#x60;, &#x60;forwarder_reference&#x60;, &#x60;forwarder_eta&#x60;, &#x60;warehouse_id&#x60; (the warehouse it is delivered to; null goes back to the organization&#39;s default), &#x60;supplier_erp_code&#x60; or &#x60;supplier_erp_code_id&#x60; (which of the supplier&#39;s ERP codes the shipment goes to the ERP with; null goes back to the supplier&#39;s default) and &#x60;deal_type&#x60; (&#x60;fixed_price&#x60; or &#x60;commission&#x60;; null goes back to the supplier&#39;s default deal type, then the organization&#39;s). Only the fields you send change; a null clears a field (except &#x60;reference&#x60;, which cannot be blank). &#x60;eta&#x60;, &#x60;etd&#x60; and &#x60;forwarder_eta&#x60; are days as &#x60;YYYY-MM-DD&#x60;; ETA and ETD are read on the port&#39;s clock, as the edit form does. It goes through the same update as the shipment&#39;s edit form: the same validations (a duplicate &#x60;reference&#x60; or a too-short &#x60;house_bl&#x60; is a 400 naming the field), and a value set here outranks what documents and tracking say from then on. The container, B/L or AWB number and the transport type (&#x60;transport_reference&#x60;, &#x60;transport_type&#x60;) are refused with a 400 and the code &#x60;use_transport_reference_endpoint&#x60;: changing them releases the carrier registration and notifies the shipment&#39;s subscribers, so they have their own endpoint, &#x60;POST /shipments/{shipment_id}/transport_reference&#x60;. The answer lists &#x60;changes&#x60;, each changed field with its old and new value; a value the shipment already holds is not a change, so repeating a request is safe and audits nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Each change is recorded in the audit log as &#x60;shipment.field_changed&#x60; (or &#x60;shipment.reference_changed&#x60;), made through the API.
   * @param apiRequest {@link APIUpdateShipmentRequest}
   * @return ApiResponse&lt;ShipmentUpdate&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentUpdate> updateShipmentWithHttpInfo(APIUpdateShipmentRequest apiRequest) throws ApiException {
    return updateShipmentWithHttpInfo(apiRequest, null);
  }

  /**
   * Correct a shipment&#39;s details
   * Use this to correct low-risk header fields of a shipment: &#x60;reference&#x60;, &#x60;erp_reference&#x60;, &#x60;consignor&#x60;, &#x60;delivery_place&#x60;, &#x60;eta&#x60;, &#x60;etd&#x60;, &#x60;load_type&#x60;, &#x60;house_bl&#x60;, &#x60;forwarder_reference&#x60;, &#x60;forwarder_eta&#x60;, &#x60;warehouse_id&#x60; (the warehouse it is delivered to; null goes back to the organization&#39;s default), &#x60;supplier_erp_code&#x60; or &#x60;supplier_erp_code_id&#x60; (which of the supplier&#39;s ERP codes the shipment goes to the ERP with; null goes back to the supplier&#39;s default) and &#x60;deal_type&#x60; (&#x60;fixed_price&#x60; or &#x60;commission&#x60;; null goes back to the supplier&#39;s default deal type, then the organization&#39;s). Only the fields you send change; a null clears a field (except &#x60;reference&#x60;, which cannot be blank). &#x60;eta&#x60;, &#x60;etd&#x60; and &#x60;forwarder_eta&#x60; are days as &#x60;YYYY-MM-DD&#x60;; ETA and ETD are read on the port&#39;s clock, as the edit form does. It goes through the same update as the shipment&#39;s edit form: the same validations (a duplicate &#x60;reference&#x60; or a too-short &#x60;house_bl&#x60; is a 400 naming the field), and a value set here outranks what documents and tracking say from then on. The container, B/L or AWB number and the transport type (&#x60;transport_reference&#x60;, &#x60;transport_type&#x60;) are refused with a 400 and the code &#x60;use_transport_reference_endpoint&#x60;: changing them releases the carrier registration and notifies the shipment&#39;s subscribers, so they have their own endpoint, &#x60;POST /shipments/{shipment_id}/transport_reference&#x60;. The answer lists &#x60;changes&#x60;, each changed field with its old and new value; a value the shipment already holds is not a change, so repeating a request is safe and audits nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Each change is recorded in the audit log as &#x60;shipment.field_changed&#x60; (or &#x60;shipment.reference_changed&#x60;), made through the API.
   * @param apiRequest {@link APIUpdateShipmentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentUpdate&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentUpdate> updateShipmentWithHttpInfo(APIUpdateShipmentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    UpdateShipmentRequest updateShipmentRequest = apiRequest.updateShipmentRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateShipmentWithHttpInfo(id, updateShipmentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Correct a shipment&#39;s details
   * Use this to correct low-risk header fields of a shipment: &#x60;reference&#x60;, &#x60;erp_reference&#x60;, &#x60;consignor&#x60;, &#x60;delivery_place&#x60;, &#x60;eta&#x60;, &#x60;etd&#x60;, &#x60;load_type&#x60;, &#x60;house_bl&#x60;, &#x60;forwarder_reference&#x60;, &#x60;forwarder_eta&#x60;, &#x60;warehouse_id&#x60; (the warehouse it is delivered to; null goes back to the organization&#39;s default), &#x60;supplier_erp_code&#x60; or &#x60;supplier_erp_code_id&#x60; (which of the supplier&#39;s ERP codes the shipment goes to the ERP with; null goes back to the supplier&#39;s default) and &#x60;deal_type&#x60; (&#x60;fixed_price&#x60; or &#x60;commission&#x60;; null goes back to the supplier&#39;s default deal type, then the organization&#39;s). Only the fields you send change; a null clears a field (except &#x60;reference&#x60;, which cannot be blank). &#x60;eta&#x60;, &#x60;etd&#x60; and &#x60;forwarder_eta&#x60; are days as &#x60;YYYY-MM-DD&#x60;; ETA and ETD are read on the port&#39;s clock, as the edit form does. It goes through the same update as the shipment&#39;s edit form: the same validations (a duplicate &#x60;reference&#x60; or a too-short &#x60;house_bl&#x60; is a 400 naming the field), and a value set here outranks what documents and tracking say from then on. The container, B/L or AWB number and the transport type (&#x60;transport_reference&#x60;, &#x60;transport_type&#x60;) are refused with a 400 and the code &#x60;use_transport_reference_endpoint&#x60;: changing them releases the carrier registration and notifies the shipment&#39;s subscribers, so they have their own endpoint, &#x60;POST /shipments/{shipment_id}/transport_reference&#x60;. The answer lists &#x60;changes&#x60;, each changed field with its old and new value; a value the shipment already holds is not a change, so repeating a request is safe and audits nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Each change is recorded in the audit log as &#x60;shipment.field_changed&#x60; (or &#x60;shipment.reference_changed&#x60;), made through the API.
   * @param id The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ShipmentUpdate
   * @throws ApiException if fails to make API call
   */
  public ShipmentUpdate updateShipment(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateShipmentRequest updateShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateShipment(id, updateShipmentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Correct a shipment&#39;s details
   * Use this to correct low-risk header fields of a shipment: &#x60;reference&#x60;, &#x60;erp_reference&#x60;, &#x60;consignor&#x60;, &#x60;delivery_place&#x60;, &#x60;eta&#x60;, &#x60;etd&#x60;, &#x60;load_type&#x60;, &#x60;house_bl&#x60;, &#x60;forwarder_reference&#x60;, &#x60;forwarder_eta&#x60;, &#x60;warehouse_id&#x60; (the warehouse it is delivered to; null goes back to the organization&#39;s default), &#x60;supplier_erp_code&#x60; or &#x60;supplier_erp_code_id&#x60; (which of the supplier&#39;s ERP codes the shipment goes to the ERP with; null goes back to the supplier&#39;s default) and &#x60;deal_type&#x60; (&#x60;fixed_price&#x60; or &#x60;commission&#x60;; null goes back to the supplier&#39;s default deal type, then the organization&#39;s). Only the fields you send change; a null clears a field (except &#x60;reference&#x60;, which cannot be blank). &#x60;eta&#x60;, &#x60;etd&#x60; and &#x60;forwarder_eta&#x60; are days as &#x60;YYYY-MM-DD&#x60;; ETA and ETD are read on the port&#39;s clock, as the edit form does. It goes through the same update as the shipment&#39;s edit form: the same validations (a duplicate &#x60;reference&#x60; or a too-short &#x60;house_bl&#x60; is a 400 naming the field), and a value set here outranks what documents and tracking say from then on. The container, B/L or AWB number and the transport type (&#x60;transport_reference&#x60;, &#x60;transport_type&#x60;) are refused with a 400 and the code &#x60;use_transport_reference_endpoint&#x60;: changing them releases the carrier registration and notifies the shipment&#39;s subscribers, so they have their own endpoint, &#x60;POST /shipments/{shipment_id}/transport_reference&#x60;. The answer lists &#x60;changes&#x60;, each changed field with its old and new value; a value the shipment already holds is not a change, so repeating a request is safe and audits nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Each change is recorded in the audit log as &#x60;shipment.field_changed&#x60; (or &#x60;shipment.reference_changed&#x60;), made through the API.
   * @param id The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ShipmentUpdate
   * @throws ApiException if fails to make API call
   */
  public ShipmentUpdate updateShipment(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateShipmentRequest updateShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ShipmentUpdate> localVarResponse = updateShipmentWithHttpInfo(id, updateShipmentRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Correct a shipment&#39;s details
   * Use this to correct low-risk header fields of a shipment: &#x60;reference&#x60;, &#x60;erp_reference&#x60;, &#x60;consignor&#x60;, &#x60;delivery_place&#x60;, &#x60;eta&#x60;, &#x60;etd&#x60;, &#x60;load_type&#x60;, &#x60;house_bl&#x60;, &#x60;forwarder_reference&#x60;, &#x60;forwarder_eta&#x60;, &#x60;warehouse_id&#x60; (the warehouse it is delivered to; null goes back to the organization&#39;s default), &#x60;supplier_erp_code&#x60; or &#x60;supplier_erp_code_id&#x60; (which of the supplier&#39;s ERP codes the shipment goes to the ERP with; null goes back to the supplier&#39;s default) and &#x60;deal_type&#x60; (&#x60;fixed_price&#x60; or &#x60;commission&#x60;; null goes back to the supplier&#39;s default deal type, then the organization&#39;s). Only the fields you send change; a null clears a field (except &#x60;reference&#x60;, which cannot be blank). &#x60;eta&#x60;, &#x60;etd&#x60; and &#x60;forwarder_eta&#x60; are days as &#x60;YYYY-MM-DD&#x60;; ETA and ETD are read on the port&#39;s clock, as the edit form does. It goes through the same update as the shipment&#39;s edit form: the same validations (a duplicate &#x60;reference&#x60; or a too-short &#x60;house_bl&#x60; is a 400 naming the field), and a value set here outranks what documents and tracking say from then on. The container, B/L or AWB number and the transport type (&#x60;transport_reference&#x60;, &#x60;transport_type&#x60;) are refused with a 400 and the code &#x60;use_transport_reference_endpoint&#x60;: changing them releases the carrier registration and notifies the shipment&#39;s subscribers, so they have their own endpoint, &#x60;POST /shipments/{shipment_id}/transport_reference&#x60;. The answer lists &#x60;changes&#x60;, each changed field with its old and new value; a value the shipment already holds is not a change, so repeating a request is safe and audits nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Each change is recorded in the audit log as &#x60;shipment.field_changed&#x60; (or &#x60;shipment.reference_changed&#x60;), made through the API.
   * @param id The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ShipmentUpdate&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentUpdate> updateShipmentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateShipmentRequest updateShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateShipmentWithHttpInfo(id, updateShipmentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Correct a shipment&#39;s details
   * Use this to correct low-risk header fields of a shipment: &#x60;reference&#x60;, &#x60;erp_reference&#x60;, &#x60;consignor&#x60;, &#x60;delivery_place&#x60;, &#x60;eta&#x60;, &#x60;etd&#x60;, &#x60;load_type&#x60;, &#x60;house_bl&#x60;, &#x60;forwarder_reference&#x60;, &#x60;forwarder_eta&#x60;, &#x60;warehouse_id&#x60; (the warehouse it is delivered to; null goes back to the organization&#39;s default), &#x60;supplier_erp_code&#x60; or &#x60;supplier_erp_code_id&#x60; (which of the supplier&#39;s ERP codes the shipment goes to the ERP with; null goes back to the supplier&#39;s default) and &#x60;deal_type&#x60; (&#x60;fixed_price&#x60; or &#x60;commission&#x60;; null goes back to the supplier&#39;s default deal type, then the organization&#39;s). Only the fields you send change; a null clears a field (except &#x60;reference&#x60;, which cannot be blank). &#x60;eta&#x60;, &#x60;etd&#x60; and &#x60;forwarder_eta&#x60; are days as &#x60;YYYY-MM-DD&#x60;; ETA and ETD are read on the port&#39;s clock, as the edit form does. It goes through the same update as the shipment&#39;s edit form: the same validations (a duplicate &#x60;reference&#x60; or a too-short &#x60;house_bl&#x60; is a 400 naming the field), and a value set here outranks what documents and tracking say from then on. The container, B/L or AWB number and the transport type (&#x60;transport_reference&#x60;, &#x60;transport_type&#x60;) are refused with a 400 and the code &#x60;use_transport_reference_endpoint&#x60;: changing them releases the carrier registration and notifies the shipment&#39;s subscribers, so they have their own endpoint, &#x60;POST /shipments/{shipment_id}/transport_reference&#x60;. The answer lists &#x60;changes&#x60;, each changed field with its old and new value; a value the shipment already holds is not a change, so repeating a request is safe and audits nothing. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Each change is recorded in the audit log as &#x60;shipment.field_changed&#x60; (or &#x60;shipment.reference_changed&#x60;), made through the API.
   * @param id The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateShipmentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentUpdate&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentUpdate> updateShipmentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateShipmentRequest updateShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = updateShipmentRequestBuilder(id, updateShipmentRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("updateShipment", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ShipmentUpdate>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ShipmentUpdate responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ShipmentUpdate>() {});
        

        return new ApiResponse<ShipmentUpdate>(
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

  private HttpRequest.Builder updateShipmentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateShipmentRequest updateShipmentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling updateShipment");
    }
    // verify the required parameter 'updateShipmentRequest' is set
    if (updateShipmentRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'updateShipmentRequest' when calling updateShipment");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{id}"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(updateShipmentRequest);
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


  public static final class APIUpdateShipmentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private UpdateShipmentRequest updateShipmentRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUpdateShipmentRequest(Builder builder) {
      this.id = builder.id;
      this.updateShipmentRequest = builder.updateShipmentRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public UpdateShipmentRequest updateShipmentRequest() {
      return updateShipmentRequest;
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
      private UpdateShipmentRequest updateShipmentRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder updateShipmentRequest(@jakarta.annotation.Nonnull UpdateShipmentRequest updateShipmentRequest) {
        this.updateShipmentRequest = updateShipmentRequest;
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
      public APIUpdateShipmentRequest build() {
        return new APIUpdateShipmentRequest(this);
      }
    }
  }

}
