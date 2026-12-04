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

import com.trackberry.client.model.DeleteDocument200Response;
import com.trackberry.client.model.Document;
import com.trackberry.client.model.DocumentData;
import com.trackberry.client.model.DocumentList;
import com.trackberry.client.model.Error;
import java.io.File;
import com.trackberry.client.model.GoodsReceiptApplication;
import com.trackberry.client.model.MoveDocumentRequest;
import com.trackberry.client.model.RecategorizeDocumentRequest;
import com.trackberry.client.model.ReplaceDocument201Response;
import com.trackberry.client.model.SetDocumentRelevanceRequest;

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
public class DocumentsApi {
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

  public DocumentsApi() {
    this(Configuration.getDefaultApiClient());
  }

  public DocumentsApi(ApiClient apiClient) {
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
   * Map invoice lines from the buyer&#39;s goods receipt
   * Use this when a shipment has the buyer&#39;s own goods receipt (a document whose &#x60;goods_receipt&#x60; is true, the pre-albaran the buyer keyed into its ERP from the supplier&#39;s invoice) and the user asks to map its lines. Each row of the receipt is paired with the invoice line it came from (the same order and quantity, and price when it is told), and the line is given the article the buyer keyed. That is a person&#39;s correction, so it is learned: the supplier&#39;s reference for the part is mapped to the article, and the next shipment matches it by itself. A line a person already confirmed with another article is left alone, and a reference already confirmed for another article is a conflict, not replaced; two equally good partners pair with neither. The buyer&#39;s shipment number becomes the shipment&#39;s ERP reference when it has none. Applying it again maps nothing more. Nothing is sent and nothing is read by AI. Only for an organization that keeps a product catalogue (400 &#x60;product_catalogue_disabled&#x60;); a document that is not a goods receipt is a 400 &#x60;not_goods_receipt&#x60;, a file that cannot be read as one (or that the security scan blocked) a 400 &#x60;unreadable_goods_receipt&#x60;, a replaced version a 400 &#x60;document_superseded&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;goods_receipt.applied&#x60;, made through the API.
   * @param apiRequest {@link APIApplyGoodsReceiptRequest}
   * @return GoodsReceiptApplication
   * @throws ApiException if fails to make API call
   */
  public GoodsReceiptApplication applyGoodsReceipt(APIApplyGoodsReceiptRequest apiRequest) throws ApiException {
    return applyGoodsReceipt(apiRequest, null);
  }

  /**
   * Map invoice lines from the buyer&#39;s goods receipt
   * Use this when a shipment has the buyer&#39;s own goods receipt (a document whose &#x60;goods_receipt&#x60; is true, the pre-albaran the buyer keyed into its ERP from the supplier&#39;s invoice) and the user asks to map its lines. Each row of the receipt is paired with the invoice line it came from (the same order and quantity, and price when it is told), and the line is given the article the buyer keyed. That is a person&#39;s correction, so it is learned: the supplier&#39;s reference for the part is mapped to the article, and the next shipment matches it by itself. A line a person already confirmed with another article is left alone, and a reference already confirmed for another article is a conflict, not replaced; two equally good partners pair with neither. The buyer&#39;s shipment number becomes the shipment&#39;s ERP reference when it has none. Applying it again maps nothing more. Nothing is sent and nothing is read by AI. Only for an organization that keeps a product catalogue (400 &#x60;product_catalogue_disabled&#x60;); a document that is not a goods receipt is a 400 &#x60;not_goods_receipt&#x60;, a file that cannot be read as one (or that the security scan blocked) a 400 &#x60;unreadable_goods_receipt&#x60;, a replaced version a 400 &#x60;document_superseded&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;goods_receipt.applied&#x60;, made through the API.
   * @param apiRequest {@link APIApplyGoodsReceiptRequest}
   * @param headers Optional headers to include in the request
   * @return GoodsReceiptApplication
   * @throws ApiException if fails to make API call
   */
  public GoodsReceiptApplication applyGoodsReceipt(APIApplyGoodsReceiptRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return applyGoodsReceipt(id, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Map invoice lines from the buyer&#39;s goods receipt
   * Use this when a shipment has the buyer&#39;s own goods receipt (a document whose &#x60;goods_receipt&#x60; is true, the pre-albaran the buyer keyed into its ERP from the supplier&#39;s invoice) and the user asks to map its lines. Each row of the receipt is paired with the invoice line it came from (the same order and quantity, and price when it is told), and the line is given the article the buyer keyed. That is a person&#39;s correction, so it is learned: the supplier&#39;s reference for the part is mapped to the article, and the next shipment matches it by itself. A line a person already confirmed with another article is left alone, and a reference already confirmed for another article is a conflict, not replaced; two equally good partners pair with neither. The buyer&#39;s shipment number becomes the shipment&#39;s ERP reference when it has none. Applying it again maps nothing more. Nothing is sent and nothing is read by AI. Only for an organization that keeps a product catalogue (400 &#x60;product_catalogue_disabled&#x60;); a document that is not a goods receipt is a 400 &#x60;not_goods_receipt&#x60;, a file that cannot be read as one (or that the security scan blocked) a 400 &#x60;unreadable_goods_receipt&#x60;, a replaced version a 400 &#x60;document_superseded&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;goods_receipt.applied&#x60;, made through the API.
   * @param apiRequest {@link APIApplyGoodsReceiptRequest}
   * @return ApiResponse&lt;GoodsReceiptApplication&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<GoodsReceiptApplication> applyGoodsReceiptWithHttpInfo(APIApplyGoodsReceiptRequest apiRequest) throws ApiException {
    return applyGoodsReceiptWithHttpInfo(apiRequest, null);
  }

  /**
   * Map invoice lines from the buyer&#39;s goods receipt
   * Use this when a shipment has the buyer&#39;s own goods receipt (a document whose &#x60;goods_receipt&#x60; is true, the pre-albaran the buyer keyed into its ERP from the supplier&#39;s invoice) and the user asks to map its lines. Each row of the receipt is paired with the invoice line it came from (the same order and quantity, and price when it is told), and the line is given the article the buyer keyed. That is a person&#39;s correction, so it is learned: the supplier&#39;s reference for the part is mapped to the article, and the next shipment matches it by itself. A line a person already confirmed with another article is left alone, and a reference already confirmed for another article is a conflict, not replaced; two equally good partners pair with neither. The buyer&#39;s shipment number becomes the shipment&#39;s ERP reference when it has none. Applying it again maps nothing more. Nothing is sent and nothing is read by AI. Only for an organization that keeps a product catalogue (400 &#x60;product_catalogue_disabled&#x60;); a document that is not a goods receipt is a 400 &#x60;not_goods_receipt&#x60;, a file that cannot be read as one (or that the security scan blocked) a 400 &#x60;unreadable_goods_receipt&#x60;, a replaced version a 400 &#x60;document_superseded&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;goods_receipt.applied&#x60;, made through the API.
   * @param apiRequest {@link APIApplyGoodsReceiptRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;GoodsReceiptApplication&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<GoodsReceiptApplication> applyGoodsReceiptWithHttpInfo(APIApplyGoodsReceiptRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return applyGoodsReceiptWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Map invoice lines from the buyer&#39;s goods receipt
   * Use this when a shipment has the buyer&#39;s own goods receipt (a document whose &#x60;goods_receipt&#x60; is true, the pre-albaran the buyer keyed into its ERP from the supplier&#39;s invoice) and the user asks to map its lines. Each row of the receipt is paired with the invoice line it came from (the same order and quantity, and price when it is told), and the line is given the article the buyer keyed. That is a person&#39;s correction, so it is learned: the supplier&#39;s reference for the part is mapped to the article, and the next shipment matches it by itself. A line a person already confirmed with another article is left alone, and a reference already confirmed for another article is a conflict, not replaced; two equally good partners pair with neither. The buyer&#39;s shipment number becomes the shipment&#39;s ERP reference when it has none. Applying it again maps nothing more. Nothing is sent and nothing is read by AI. Only for an organization that keeps a product catalogue (400 &#x60;product_catalogue_disabled&#x60;); a document that is not a goods receipt is a 400 &#x60;not_goods_receipt&#x60;, a file that cannot be read as one (or that the security scan blocked) a 400 &#x60;unreadable_goods_receipt&#x60;, a replaced version a 400 &#x60;document_superseded&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;goods_receipt.applied&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return GoodsReceiptApplication
   * @throws ApiException if fails to make API call
   */
  public GoodsReceiptApplication applyGoodsReceipt(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return applyGoodsReceipt(id, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Map invoice lines from the buyer&#39;s goods receipt
   * Use this when a shipment has the buyer&#39;s own goods receipt (a document whose &#x60;goods_receipt&#x60; is true, the pre-albaran the buyer keyed into its ERP from the supplier&#39;s invoice) and the user asks to map its lines. Each row of the receipt is paired with the invoice line it came from (the same order and quantity, and price when it is told), and the line is given the article the buyer keyed. That is a person&#39;s correction, so it is learned: the supplier&#39;s reference for the part is mapped to the article, and the next shipment matches it by itself. A line a person already confirmed with another article is left alone, and a reference already confirmed for another article is a conflict, not replaced; two equally good partners pair with neither. The buyer&#39;s shipment number becomes the shipment&#39;s ERP reference when it has none. Applying it again maps nothing more. Nothing is sent and nothing is read by AI. Only for an organization that keeps a product catalogue (400 &#x60;product_catalogue_disabled&#x60;); a document that is not a goods receipt is a 400 &#x60;not_goods_receipt&#x60;, a file that cannot be read as one (or that the security scan blocked) a 400 &#x60;unreadable_goods_receipt&#x60;, a replaced version a 400 &#x60;document_superseded&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;goods_receipt.applied&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return GoodsReceiptApplication
   * @throws ApiException if fails to make API call
   */
  public GoodsReceiptApplication applyGoodsReceipt(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<GoodsReceiptApplication> localVarResponse = applyGoodsReceiptWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Map invoice lines from the buyer&#39;s goods receipt
   * Use this when a shipment has the buyer&#39;s own goods receipt (a document whose &#x60;goods_receipt&#x60; is true, the pre-albaran the buyer keyed into its ERP from the supplier&#39;s invoice) and the user asks to map its lines. Each row of the receipt is paired with the invoice line it came from (the same order and quantity, and price when it is told), and the line is given the article the buyer keyed. That is a person&#39;s correction, so it is learned: the supplier&#39;s reference for the part is mapped to the article, and the next shipment matches it by itself. A line a person already confirmed with another article is left alone, and a reference already confirmed for another article is a conflict, not replaced; two equally good partners pair with neither. The buyer&#39;s shipment number becomes the shipment&#39;s ERP reference when it has none. Applying it again maps nothing more. Nothing is sent and nothing is read by AI. Only for an organization that keeps a product catalogue (400 &#x60;product_catalogue_disabled&#x60;); a document that is not a goods receipt is a 400 &#x60;not_goods_receipt&#x60;, a file that cannot be read as one (or that the security scan blocked) a 400 &#x60;unreadable_goods_receipt&#x60;, a replaced version a 400 &#x60;document_superseded&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;goods_receipt.applied&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;GoodsReceiptApplication&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<GoodsReceiptApplication> applyGoodsReceiptWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return applyGoodsReceiptWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Map invoice lines from the buyer&#39;s goods receipt
   * Use this when a shipment has the buyer&#39;s own goods receipt (a document whose &#x60;goods_receipt&#x60; is true, the pre-albaran the buyer keyed into its ERP from the supplier&#39;s invoice) and the user asks to map its lines. Each row of the receipt is paired with the invoice line it came from (the same order and quantity, and price when it is told), and the line is given the article the buyer keyed. That is a person&#39;s correction, so it is learned: the supplier&#39;s reference for the part is mapped to the article, and the next shipment matches it by itself. A line a person already confirmed with another article is left alone, and a reference already confirmed for another article is a conflict, not replaced; two equally good partners pair with neither. The buyer&#39;s shipment number becomes the shipment&#39;s ERP reference when it has none. Applying it again maps nothing more. Nothing is sent and nothing is read by AI. Only for an organization that keeps a product catalogue (400 &#x60;product_catalogue_disabled&#x60;); a document that is not a goods receipt is a 400 &#x60;not_goods_receipt&#x60;, a file that cannot be read as one (or that the security scan blocked) a 400 &#x60;unreadable_goods_receipt&#x60;, a replaced version a 400 &#x60;document_superseded&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the shipment page. Recorded in the audit log as &#x60;goods_receipt.applied&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;GoodsReceiptApplication&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<GoodsReceiptApplication> applyGoodsReceiptWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = applyGoodsReceiptRequestBuilder(id, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("applyGoodsReceipt", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<GoodsReceiptApplication>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        GoodsReceiptApplication responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<GoodsReceiptApplication>() {});
        

        return new ApiResponse<GoodsReceiptApplication>(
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

  private HttpRequest.Builder applyGoodsReceiptRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling applyGoodsReceipt");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling applyGoodsReceipt");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/goods_receipt_application"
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


  public static final class APIApplyGoodsReceiptRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIApplyGoodsReceiptRequest(Builder builder) {
      this.id = builder.id;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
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
      private String id;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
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
      public APIApplyGoodsReceiptRequest build() {
        return new APIApplyGoodsReceiptRequest(this);
      }
    }
  }

  /**
   * Delete a document
   * Use this only when the user asks to delete a document, and confirm which one first. It is a hard delete: the file, what Trackberry read from it and the invoice lines imported from it are gone, and the shipment&#39;s checks run again. A packing list imported from it stays on the shipment, with any pre-allocations on it, until another packing list is read. Any member who is not a viewer, as on the shipment page; a viewer is a 403 &#x60;read_only_member&#x60;. Replaced and reference-only documents can be deleted too. Answers with the document as it was and &#x60;deleted: true&#x60;; deleting it again is a 404. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.deleted&#x60;, made through the API.
   * @param apiRequest {@link APIDeleteDocumentRequest}
   * @return DeleteDocument200Response
   * @throws ApiException if fails to make API call
   */
  public DeleteDocument200Response deleteDocument(APIDeleteDocumentRequest apiRequest) throws ApiException {
    return deleteDocument(apiRequest, null);
  }

  /**
   * Delete a document
   * Use this only when the user asks to delete a document, and confirm which one first. It is a hard delete: the file, what Trackberry read from it and the invoice lines imported from it are gone, and the shipment&#39;s checks run again. A packing list imported from it stays on the shipment, with any pre-allocations on it, until another packing list is read. Any member who is not a viewer, as on the shipment page; a viewer is a 403 &#x60;read_only_member&#x60;. Replaced and reference-only documents can be deleted too. Answers with the document as it was and &#x60;deleted: true&#x60;; deleting it again is a 404. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.deleted&#x60;, made through the API.
   * @param apiRequest {@link APIDeleteDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return DeleteDocument200Response
   * @throws ApiException if fails to make API call
   */
  public DeleteDocument200Response deleteDocument(APIDeleteDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return deleteDocument(id, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Delete a document
   * Use this only when the user asks to delete a document, and confirm which one first. It is a hard delete: the file, what Trackberry read from it and the invoice lines imported from it are gone, and the shipment&#39;s checks run again. A packing list imported from it stays on the shipment, with any pre-allocations on it, until another packing list is read. Any member who is not a viewer, as on the shipment page; a viewer is a 403 &#x60;read_only_member&#x60;. Replaced and reference-only documents can be deleted too. Answers with the document as it was and &#x60;deleted: true&#x60;; deleting it again is a 404. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.deleted&#x60;, made through the API.
   * @param apiRequest {@link APIDeleteDocumentRequest}
   * @return ApiResponse&lt;DeleteDocument200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DeleteDocument200Response> deleteDocumentWithHttpInfo(APIDeleteDocumentRequest apiRequest) throws ApiException {
    return deleteDocumentWithHttpInfo(apiRequest, null);
  }

  /**
   * Delete a document
   * Use this only when the user asks to delete a document, and confirm which one first. It is a hard delete: the file, what Trackberry read from it and the invoice lines imported from it are gone, and the shipment&#39;s checks run again. A packing list imported from it stays on the shipment, with any pre-allocations on it, until another packing list is read. Any member who is not a viewer, as on the shipment page; a viewer is a 403 &#x60;read_only_member&#x60;. Replaced and reference-only documents can be deleted too. Answers with the document as it was and &#x60;deleted: true&#x60;; deleting it again is a 404. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.deleted&#x60;, made through the API.
   * @param apiRequest {@link APIDeleteDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;DeleteDocument200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DeleteDocument200Response> deleteDocumentWithHttpInfo(APIDeleteDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return deleteDocumentWithHttpInfo(id, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Delete a document
   * Use this only when the user asks to delete a document, and confirm which one first. It is a hard delete: the file, what Trackberry read from it and the invoice lines imported from it are gone, and the shipment&#39;s checks run again. A packing list imported from it stays on the shipment, with any pre-allocations on it, until another packing list is read. Any member who is not a viewer, as on the shipment page; a viewer is a 403 &#x60;read_only_member&#x60;. Replaced and reference-only documents can be deleted too. Answers with the document as it was and &#x60;deleted: true&#x60;; deleting it again is a 404. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.deleted&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return DeleteDocument200Response
   * @throws ApiException if fails to make API call
   */
  public DeleteDocument200Response deleteDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return deleteDocument(id, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Delete a document
   * Use this only when the user asks to delete a document, and confirm which one first. It is a hard delete: the file, what Trackberry read from it and the invoice lines imported from it are gone, and the shipment&#39;s checks run again. A packing list imported from it stays on the shipment, with any pre-allocations on it, until another packing list is read. Any member who is not a viewer, as on the shipment page; a viewer is a 403 &#x60;read_only_member&#x60;. Replaced and reference-only documents can be deleted too. Answers with the document as it was and &#x60;deleted: true&#x60;; deleting it again is a 404. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.deleted&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return DeleteDocument200Response
   * @throws ApiException if fails to make API call
   */
  public DeleteDocument200Response deleteDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<DeleteDocument200Response> localVarResponse = deleteDocumentWithHttpInfo(id, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Delete a document
   * Use this only when the user asks to delete a document, and confirm which one first. It is a hard delete: the file, what Trackberry read from it and the invoice lines imported from it are gone, and the shipment&#39;s checks run again. A packing list imported from it stays on the shipment, with any pre-allocations on it, until another packing list is read. Any member who is not a viewer, as on the shipment page; a viewer is a 403 &#x60;read_only_member&#x60;. Replaced and reference-only documents can be deleted too. Answers with the document as it was and &#x60;deleted: true&#x60;; deleting it again is a 404. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.deleted&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;DeleteDocument200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DeleteDocument200Response> deleteDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return deleteDocumentWithHttpInfo(id, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Delete a document
   * Use this only when the user asks to delete a document, and confirm which one first. It is a hard delete: the file, what Trackberry read from it and the invoice lines imported from it are gone, and the shipment&#39;s checks run again. A packing list imported from it stays on the shipment, with any pre-allocations on it, until another packing list is read. Any member who is not a viewer, as on the shipment page; a viewer is a 403 &#x60;read_only_member&#x60;. Replaced and reference-only documents can be deleted too. Answers with the document as it was and &#x60;deleted: true&#x60;; deleting it again is a 404. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.deleted&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;DeleteDocument200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DeleteDocument200Response> deleteDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = deleteDocumentRequestBuilder(id, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("deleteDocument", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<DeleteDocument200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        DeleteDocument200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<DeleteDocument200Response>() {});
        

        return new ApiResponse<DeleteDocument200Response>(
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

  private HttpRequest.Builder deleteDocumentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling deleteDocument");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}"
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


  public static final class APIDeleteDocumentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIDeleteDocumentRequest(Builder builder) {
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
      public APIDeleteDocumentRequest build() {
        return new APIDeleteDocumentRequest(this);
      }
    }
  }

  /**
   * Download a document&#39;s file
   * Use this to fetch the original file of a document (the PDF, scan, spreadsheet or picture that was uploaded or emailed), for archiving it or reading what extraction did not cover. The body is the file, sent as an attachment with its own &#x60;Content-Type&#x60; and file name in &#x60;Content-Disposition&#x60;. Only a document whose &#x60;downloadable&#x60; is true has one: a document without a file, or whose file has not passed the security scan (still being scanned, or blocked), is a 404.
   * @param apiRequest {@link APIDownloadDocumentFileRequest}
   * @return File
   * @throws ApiException if fails to make API call
   */
  public File downloadDocumentFile(APIDownloadDocumentFileRequest apiRequest) throws ApiException {
    return downloadDocumentFile(apiRequest, null);
  }

  /**
   * Download a document&#39;s file
   * Use this to fetch the original file of a document (the PDF, scan, spreadsheet or picture that was uploaded or emailed), for archiving it or reading what extraction did not cover. The body is the file, sent as an attachment with its own &#x60;Content-Type&#x60; and file name in &#x60;Content-Disposition&#x60;. Only a document whose &#x60;downloadable&#x60; is true has one: a document without a file, or whose file has not passed the security scan (still being scanned, or blocked), is a 404.
   * @param apiRequest {@link APIDownloadDocumentFileRequest}
   * @param headers Optional headers to include in the request
   * @return File
   * @throws ApiException if fails to make API call
   */
  public File downloadDocumentFile(APIDownloadDocumentFileRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return downloadDocumentFile(id, trackberryVersion, headers);
  }

  /**
   * Download a document&#39;s file
   * Use this to fetch the original file of a document (the PDF, scan, spreadsheet or picture that was uploaded or emailed), for archiving it or reading what extraction did not cover. The body is the file, sent as an attachment with its own &#x60;Content-Type&#x60; and file name in &#x60;Content-Disposition&#x60;. Only a document whose &#x60;downloadable&#x60; is true has one: a document without a file, or whose file has not passed the security scan (still being scanned, or blocked), is a 404.
   * @param apiRequest {@link APIDownloadDocumentFileRequest}
   * @return ApiResponse&lt;File&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<File> downloadDocumentFileWithHttpInfo(APIDownloadDocumentFileRequest apiRequest) throws ApiException {
    return downloadDocumentFileWithHttpInfo(apiRequest, null);
  }

  /**
   * Download a document&#39;s file
   * Use this to fetch the original file of a document (the PDF, scan, spreadsheet or picture that was uploaded or emailed), for archiving it or reading what extraction did not cover. The body is the file, sent as an attachment with its own &#x60;Content-Type&#x60; and file name in &#x60;Content-Disposition&#x60;. Only a document whose &#x60;downloadable&#x60; is true has one: a document without a file, or whose file has not passed the security scan (still being scanned, or blocked), is a 404.
   * @param apiRequest {@link APIDownloadDocumentFileRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;File&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<File> downloadDocumentFileWithHttpInfo(APIDownloadDocumentFileRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    return downloadDocumentFileWithHttpInfo(id, trackberryVersion, headers);
  }

  /**
   * Download a document&#39;s file
   * Use this to fetch the original file of a document (the PDF, scan, spreadsheet or picture that was uploaded or emailed), for archiving it or reading what extraction did not cover. The body is the file, sent as an attachment with its own &#x60;Content-Type&#x60; and file name in &#x60;Content-Disposition&#x60;. Only a document whose &#x60;downloadable&#x60; is true has one: a document without a file, or whose file has not passed the security scan (still being scanned, or blocked), is a 404.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return File
   * @throws ApiException if fails to make API call
   */
  public File downloadDocumentFile(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return downloadDocumentFile(id, trackberryVersion, null);
  }

  /**
   * Download a document&#39;s file
   * Use this to fetch the original file of a document (the PDF, scan, spreadsheet or picture that was uploaded or emailed), for archiving it or reading what extraction did not cover. The body is the file, sent as an attachment with its own &#x60;Content-Type&#x60; and file name in &#x60;Content-Disposition&#x60;. Only a document whose &#x60;downloadable&#x60; is true has one: a document without a file, or whose file has not passed the security scan (still being scanned, or blocked), is a 404.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return File
   * @throws ApiException if fails to make API call
   */
  public File downloadDocumentFile(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<File> localVarResponse = downloadDocumentFileWithHttpInfo(id, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Download a document&#39;s file
   * Use this to fetch the original file of a document (the PDF, scan, spreadsheet or picture that was uploaded or emailed), for archiving it or reading what extraction did not cover. The body is the file, sent as an attachment with its own &#x60;Content-Type&#x60; and file name in &#x60;Content-Disposition&#x60;. Only a document whose &#x60;downloadable&#x60; is true has one: a document without a file, or whose file has not passed the security scan (still being scanned, or blocked), is a 404.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;File&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<File> downloadDocumentFileWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return downloadDocumentFileWithHttpInfo(id, trackberryVersion, null);
  }

  /**
   * Download a document&#39;s file
   * Use this to fetch the original file of a document (the PDF, scan, spreadsheet or picture that was uploaded or emailed), for archiving it or reading what extraction did not cover. The body is the file, sent as an attachment with its own &#x60;Content-Type&#x60; and file name in &#x60;Content-Disposition&#x60;. Only a document whose &#x60;downloadable&#x60; is true has one: a document without a file, or whose file has not passed the security scan (still being scanned, or blocked), is a 404.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;File&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<File> downloadDocumentFileWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = downloadDocumentFileRequestBuilder(id, trackberryVersion, headers);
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
          throw getApiException("downloadDocumentFile", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<File>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        // Handle file downloading.
        File responseValue = downloadFileFromResponse(localVarResponse, localVarResponseBody);
        

        return new ApiResponse<File>(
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

  private HttpRequest.Builder downloadDocumentFileRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling downloadDocumentFile");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/file"
        .replace("{id}", ApiClient.urlEncode(id.toString()));

    localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath));

    if (trackberryVersion != null) {
      localVarRequestBuilder.header("Trackberry-Version", trackberryVersion.toString());
    }
    localVarRequestBuilder.header("Accept", "application/octet-stream, application/json");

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


  public static final class APIDownloadDocumentFileRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIDownloadDocumentFileRequest(Builder builder) {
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
      public APIDownloadDocumentFileRequest build() {
        return new APIDownloadDocumentFileRequest(this);
      }
    }
  }

  /**
   * Get one document
   * Use this to describe a document you found through &#x60;list_shipment_documents&#x60;: its type, file name, size, source, processing status, and whether extracted data is available. &#x60;download_document_file&#x60; returns the file itself. Only current documents are found; a replaced or reference-only document is a 404.
   * @param apiRequest {@link APIGetDocumentRequest}
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document getDocument(APIGetDocumentRequest apiRequest) throws ApiException {
    return getDocument(apiRequest, null);
  }

  /**
   * Get one document
   * Use this to describe a document you found through &#x60;list_shipment_documents&#x60;: its type, file name, size, source, processing status, and whether extracted data is available. &#x60;download_document_file&#x60; returns the file itself. Only current documents are found; a replaced or reference-only document is a 404.
   * @param apiRequest {@link APIGetDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document getDocument(APIGetDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getDocument(id, trackberryVersion, headers);
  }

  /**
   * Get one document
   * Use this to describe a document you found through &#x60;list_shipment_documents&#x60;: its type, file name, size, source, processing status, and whether extracted data is available. &#x60;download_document_file&#x60; returns the file itself. Only current documents are found; a replaced or reference-only document is a 404.
   * @param apiRequest {@link APIGetDocumentRequest}
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> getDocumentWithHttpInfo(APIGetDocumentRequest apiRequest) throws ApiException {
    return getDocumentWithHttpInfo(apiRequest, null);
  }

  /**
   * Get one document
   * Use this to describe a document you found through &#x60;list_shipment_documents&#x60;: its type, file name, size, source, processing status, and whether extracted data is available. &#x60;download_document_file&#x60; returns the file itself. Only current documents are found; a replaced or reference-only document is a 404.
   * @param apiRequest {@link APIGetDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> getDocumentWithHttpInfo(APIGetDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getDocumentWithHttpInfo(id, trackberryVersion, headers);
  }

  /**
   * Get one document
   * Use this to describe a document you found through &#x60;list_shipment_documents&#x60;: its type, file name, size, source, processing status, and whether extracted data is available. &#x60;download_document_file&#x60; returns the file itself. Only current documents are found; a replaced or reference-only document is a 404.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document getDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getDocument(id, trackberryVersion, null);
  }

  /**
   * Get one document
   * Use this to describe a document you found through &#x60;list_shipment_documents&#x60;: its type, file name, size, source, processing status, and whether extracted data is available. &#x60;download_document_file&#x60; returns the file itself. Only current documents are found; a replaced or reference-only document is a 404.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document getDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<Document> localVarResponse = getDocumentWithHttpInfo(id, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get one document
   * Use this to describe a document you found through &#x60;list_shipment_documents&#x60;: its type, file name, size, source, processing status, and whether extracted data is available. &#x60;download_document_file&#x60; returns the file itself. Only current documents are found; a replaced or reference-only document is a 404.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> getDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getDocumentWithHttpInfo(id, trackberryVersion, null);
  }

  /**
   * Get one document
   * Use this to describe a document you found through &#x60;list_shipment_documents&#x60;: its type, file name, size, source, processing status, and whether extracted data is available. &#x60;download_document_file&#x60; returns the file itself. Only current documents are found; a replaced or reference-only document is a 404.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> getDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getDocumentRequestBuilder(id, trackberryVersion, headers);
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
          throw getApiException("getDocument", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Document>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Document responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Document>() {});
        

        return new ApiResponse<Document>(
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

  private HttpRequest.Builder getDocumentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling getDocument");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}"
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


  public static final class APIGetDocumentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetDocumentRequest(Builder builder) {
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
      public APIGetDocumentRequest build() {
        return new APIGetDocumentRequest(this);
      }
    }
  }

  /**
   * Get the data Trackberry extracted from a document
   * Use this to read the structured content Trackberry parsed out of a document (a packing list&#39;s lines, an invoice&#39;s totals, a bill of lading&#39;s parties and departure and arrival days, a certificate&#39;s numbers). Check &#x60;data_available&#x60; on the document first, or accept an empty result: when nothing was extracted, or the document type has no structured schema, the response is still a 200 with &#x60;schema&#x60; null and &#x60;fields&#x60; an empty object.
   * @param apiRequest {@link APIGetDocumentDataRequest}
   * @return DocumentData
   * @throws ApiException if fails to make API call
   */
  public DocumentData getDocumentData(APIGetDocumentDataRequest apiRequest) throws ApiException {
    return getDocumentData(apiRequest, null);
  }

  /**
   * Get the data Trackberry extracted from a document
   * Use this to read the structured content Trackberry parsed out of a document (a packing list&#39;s lines, an invoice&#39;s totals, a bill of lading&#39;s parties and departure and arrival days, a certificate&#39;s numbers). Check &#x60;data_available&#x60; on the document first, or accept an empty result: when nothing was extracted, or the document type has no structured schema, the response is still a 200 with &#x60;schema&#x60; null and &#x60;fields&#x60; an empty object.
   * @param apiRequest {@link APIGetDocumentDataRequest}
   * @param headers Optional headers to include in the request
   * @return DocumentData
   * @throws ApiException if fails to make API call
   */
  public DocumentData getDocumentData(APIGetDocumentDataRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getDocumentData(id, trackberryVersion, headers);
  }

  /**
   * Get the data Trackberry extracted from a document
   * Use this to read the structured content Trackberry parsed out of a document (a packing list&#39;s lines, an invoice&#39;s totals, a bill of lading&#39;s parties and departure and arrival days, a certificate&#39;s numbers). Check &#x60;data_available&#x60; on the document first, or accept an empty result: when nothing was extracted, or the document type has no structured schema, the response is still a 200 with &#x60;schema&#x60; null and &#x60;fields&#x60; an empty object.
   * @param apiRequest {@link APIGetDocumentDataRequest}
   * @return ApiResponse&lt;DocumentData&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DocumentData> getDocumentDataWithHttpInfo(APIGetDocumentDataRequest apiRequest) throws ApiException {
    return getDocumentDataWithHttpInfo(apiRequest, null);
  }

  /**
   * Get the data Trackberry extracted from a document
   * Use this to read the structured content Trackberry parsed out of a document (a packing list&#39;s lines, an invoice&#39;s totals, a bill of lading&#39;s parties and departure and arrival days, a certificate&#39;s numbers). Check &#x60;data_available&#x60; on the document first, or accept an empty result: when nothing was extracted, or the document type has no structured schema, the response is still a 200 with &#x60;schema&#x60; null and &#x60;fields&#x60; an empty object.
   * @param apiRequest {@link APIGetDocumentDataRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;DocumentData&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DocumentData> getDocumentDataWithHttpInfo(APIGetDocumentDataRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getDocumentDataWithHttpInfo(id, trackberryVersion, headers);
  }

  /**
   * Get the data Trackberry extracted from a document
   * Use this to read the structured content Trackberry parsed out of a document (a packing list&#39;s lines, an invoice&#39;s totals, a bill of lading&#39;s parties and departure and arrival days, a certificate&#39;s numbers). Check &#x60;data_available&#x60; on the document first, or accept an empty result: when nothing was extracted, or the document type has no structured schema, the response is still a 200 with &#x60;schema&#x60; null and &#x60;fields&#x60; an empty object.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return DocumentData
   * @throws ApiException if fails to make API call
   */
  public DocumentData getDocumentData(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getDocumentData(id, trackberryVersion, null);
  }

  /**
   * Get the data Trackberry extracted from a document
   * Use this to read the structured content Trackberry parsed out of a document (a packing list&#39;s lines, an invoice&#39;s totals, a bill of lading&#39;s parties and departure and arrival days, a certificate&#39;s numbers). Check &#x60;data_available&#x60; on the document first, or accept an empty result: when nothing was extracted, or the document type has no structured schema, the response is still a 200 with &#x60;schema&#x60; null and &#x60;fields&#x60; an empty object.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return DocumentData
   * @throws ApiException if fails to make API call
   */
  public DocumentData getDocumentData(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<DocumentData> localVarResponse = getDocumentDataWithHttpInfo(id, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get the data Trackberry extracted from a document
   * Use this to read the structured content Trackberry parsed out of a document (a packing list&#39;s lines, an invoice&#39;s totals, a bill of lading&#39;s parties and departure and arrival days, a certificate&#39;s numbers). Check &#x60;data_available&#x60; on the document first, or accept an empty result: when nothing was extracted, or the document type has no structured schema, the response is still a 200 with &#x60;schema&#x60; null and &#x60;fields&#x60; an empty object.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;DocumentData&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DocumentData> getDocumentDataWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getDocumentDataWithHttpInfo(id, trackberryVersion, null);
  }

  /**
   * Get the data Trackberry extracted from a document
   * Use this to read the structured content Trackberry parsed out of a document (a packing list&#39;s lines, an invoice&#39;s totals, a bill of lading&#39;s parties and departure and arrival days, a certificate&#39;s numbers). Check &#x60;data_available&#x60; on the document first, or accept an empty result: when nothing was extracted, or the document type has no structured schema, the response is still a 200 with &#x60;schema&#x60; null and &#x60;fields&#x60; an empty object.
   * @param id The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;DocumentData&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DocumentData> getDocumentDataWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getDocumentDataRequestBuilder(id, trackberryVersion, headers);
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
          throw getApiException("getDocumentData", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<DocumentData>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        DocumentData responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<DocumentData>() {});
        

        return new ApiResponse<DocumentData>(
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

  private HttpRequest.Builder getDocumentDataRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling getDocumentData");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/data"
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


  public static final class APIGetDocumentDataRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). An id from another organization, with another prefix, or of a document that is not current, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetDocumentDataRequest(Builder builder) {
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
      public APIGetDocumentDataRequest build() {
        return new APIGetDocumentDataRequest(this);
      }
    }
  }

  /**
   * List the documents of a shipment
   * Use this to see which paperwork Trackberry holds for a shipment (bill of lading, packing list, invoice, certificates) and whether each was read successfully. By default only current documents are listed: replaced versions, reference-only attachments and internal page-split records are left out. Give &#x60;view&#x60; to list the held-out attachments (&#x60;reference_only&#x60;, which &#x60;set_document_relevance&#x60; can file) or the replaced versions (&#x60;superseded&#x60;, which &#x60;restore_document&#x60; can bring back). Oldest first, not paged. Download a file with &#x60;download_document_file&#x60; when its &#x60;downloadable&#x60; is true.
   * @param apiRequest {@link APIListShipmentDocumentsRequest}
   * @return DocumentList
   * @throws ApiException if fails to make API call
   */
  public DocumentList listShipmentDocuments(APIListShipmentDocumentsRequest apiRequest) throws ApiException {
    return listShipmentDocuments(apiRequest, null);
  }

  /**
   * List the documents of a shipment
   * Use this to see which paperwork Trackberry holds for a shipment (bill of lading, packing list, invoice, certificates) and whether each was read successfully. By default only current documents are listed: replaced versions, reference-only attachments and internal page-split records are left out. Give &#x60;view&#x60; to list the held-out attachments (&#x60;reference_only&#x60;, which &#x60;set_document_relevance&#x60; can file) or the replaced versions (&#x60;superseded&#x60;, which &#x60;restore_document&#x60; can bring back). Oldest first, not paged. Download a file with &#x60;download_document_file&#x60; when its &#x60;downloadable&#x60; is true.
   * @param apiRequest {@link APIListShipmentDocumentsRequest}
   * @param headers Optional headers to include in the request
   * @return DocumentList
   * @throws ApiException if fails to make API call
   */
  public DocumentList listShipmentDocuments(APIListShipmentDocumentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String view = apiRequest.view();
    return listShipmentDocuments(shipmentId, trackberryVersion, view, headers);
  }

  /**
   * List the documents of a shipment
   * Use this to see which paperwork Trackberry holds for a shipment (bill of lading, packing list, invoice, certificates) and whether each was read successfully. By default only current documents are listed: replaced versions, reference-only attachments and internal page-split records are left out. Give &#x60;view&#x60; to list the held-out attachments (&#x60;reference_only&#x60;, which &#x60;set_document_relevance&#x60; can file) or the replaced versions (&#x60;superseded&#x60;, which &#x60;restore_document&#x60; can bring back). Oldest first, not paged. Download a file with &#x60;download_document_file&#x60; when its &#x60;downloadable&#x60; is true.
   * @param apiRequest {@link APIListShipmentDocumentsRequest}
   * @return ApiResponse&lt;DocumentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DocumentList> listShipmentDocumentsWithHttpInfo(APIListShipmentDocumentsRequest apiRequest) throws ApiException {
    return listShipmentDocumentsWithHttpInfo(apiRequest, null);
  }

  /**
   * List the documents of a shipment
   * Use this to see which paperwork Trackberry holds for a shipment (bill of lading, packing list, invoice, certificates) and whether each was read successfully. By default only current documents are listed: replaced versions, reference-only attachments and internal page-split records are left out. Give &#x60;view&#x60; to list the held-out attachments (&#x60;reference_only&#x60;, which &#x60;set_document_relevance&#x60; can file) or the replaced versions (&#x60;superseded&#x60;, which &#x60;restore_document&#x60; can bring back). Oldest first, not paged. Download a file with &#x60;download_document_file&#x60; when its &#x60;downloadable&#x60; is true.
   * @param apiRequest {@link APIListShipmentDocumentsRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;DocumentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DocumentList> listShipmentDocumentsWithHttpInfo(APIListShipmentDocumentsRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String view = apiRequest.view();
    return listShipmentDocumentsWithHttpInfo(shipmentId, trackberryVersion, view, headers);
  }

  /**
   * List the documents of a shipment
   * Use this to see which paperwork Trackberry holds for a shipment (bill of lading, packing list, invoice, certificates) and whether each was read successfully. By default only current documents are listed: replaced versions, reference-only attachments and internal page-split records are left out. Give &#x60;view&#x60; to list the held-out attachments (&#x60;reference_only&#x60;, which &#x60;set_document_relevance&#x60; can file) or the replaced versions (&#x60;superseded&#x60;, which &#x60;restore_document&#x60; can bring back). Oldest first, not paged. Download a file with &#x60;download_document_file&#x60; when its &#x60;downloadable&#x60; is true.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param view Which documents to list. &#x60;current&#x60; (the default) is the shipment&#39;s paperwork. (optional, default to current)
   * @return DocumentList
   * @throws ApiException if fails to make API call
   */
  public DocumentList listShipmentDocuments(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String view) throws ApiException {
    return listShipmentDocuments(shipmentId, trackberryVersion, view, null);
  }

  /**
   * List the documents of a shipment
   * Use this to see which paperwork Trackberry holds for a shipment (bill of lading, packing list, invoice, certificates) and whether each was read successfully. By default only current documents are listed: replaced versions, reference-only attachments and internal page-split records are left out. Give &#x60;view&#x60; to list the held-out attachments (&#x60;reference_only&#x60;, which &#x60;set_document_relevance&#x60; can file) or the replaced versions (&#x60;superseded&#x60;, which &#x60;restore_document&#x60; can bring back). Oldest first, not paged. Download a file with &#x60;download_document_file&#x60; when its &#x60;downloadable&#x60; is true.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param view Which documents to list. &#x60;current&#x60; (the default) is the shipment&#39;s paperwork. (optional, default to current)
   * @param headers Optional headers to include in the request
   * @return DocumentList
   * @throws ApiException if fails to make API call
   */
  public DocumentList listShipmentDocuments(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String view, Map<String, String> headers) throws ApiException {
    ApiResponse<DocumentList> localVarResponse = listShipmentDocumentsWithHttpInfo(shipmentId, trackberryVersion, view, headers);
    return localVarResponse.getData();
  }

  /**
   * List the documents of a shipment
   * Use this to see which paperwork Trackberry holds for a shipment (bill of lading, packing list, invoice, certificates) and whether each was read successfully. By default only current documents are listed: replaced versions, reference-only attachments and internal page-split records are left out. Give &#x60;view&#x60; to list the held-out attachments (&#x60;reference_only&#x60;, which &#x60;set_document_relevance&#x60; can file) or the replaced versions (&#x60;superseded&#x60;, which &#x60;restore_document&#x60; can bring back). Oldest first, not paged. Download a file with &#x60;download_document_file&#x60; when its &#x60;downloadable&#x60; is true.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param view Which documents to list. &#x60;current&#x60; (the default) is the shipment&#39;s paperwork. (optional, default to current)
   * @return ApiResponse&lt;DocumentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DocumentList> listShipmentDocumentsWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String view) throws ApiException {
    return listShipmentDocumentsWithHttpInfo(shipmentId, trackberryVersion, view, null);
  }

  /**
   * List the documents of a shipment
   * Use this to see which paperwork Trackberry holds for a shipment (bill of lading, packing list, invoice, certificates) and whether each was read successfully. By default only current documents are listed: replaced versions, reference-only attachments and internal page-split records are left out. Give &#x60;view&#x60; to list the held-out attachments (&#x60;reference_only&#x60;, which &#x60;set_document_relevance&#x60; can file) or the replaced versions (&#x60;superseded&#x60;, which &#x60;restore_document&#x60; can bring back). Oldest first, not paged. Download a file with &#x60;download_document_file&#x60; when its &#x60;downloadable&#x60; is true.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param view Which documents to list. &#x60;current&#x60; (the default) is the shipment&#39;s paperwork. (optional, default to current)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;DocumentList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<DocumentList> listShipmentDocumentsWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String view, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listShipmentDocumentsRequestBuilder(shipmentId, trackberryVersion, view, headers);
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
          throw getApiException("listShipmentDocuments", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<DocumentList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        DocumentList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<DocumentList>() {});
        

        return new ApiResponse<DocumentList>(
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

  private HttpRequest.Builder listShipmentDocumentsRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String view, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling listShipmentDocuments");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/documents"
        .replace("{shipment_id}", ApiClient.urlEncode(shipmentId.toString()));

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "view";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("view", view));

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


  public static final class APIListShipmentDocumentsRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String view; // Which documents to list. &#x60;current&#x60; (the default) is the shipment&#39;s paperwork. (optional, default to current)

    private APIListShipmentDocumentsRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.trackberryVersion = builder.trackberryVersion;
      this.view = builder.view;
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
    public String view() {
      return view;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private String shipmentId;
      private String trackberryVersion;
      private String view;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder view(@jakarta.annotation.Nullable String view) {
        this.view = view;
        return this;
      }
      public APIListShipmentDocumentsRequest build() {
        return new APIListShipmentDocumentsRequest(this);
      }
    }
  }

  /**
   * Move a document to a sibling container
   * Use this when a certificate or invoice landed on the wrong container&#39;s shipment and the user says which container it is for. The target must be another shipment of the same sibling group (same organization), or it is a 400 &#x60;not_a_sibling&#x60; naming &#x60;target_shipment_id&#x60;. One transaction: everything the document owns moves with it, a packing list is read in again on the target, and both shipments&#39; checks run again. Refused with a 400 &#x60;boxes_preallocated&#x60; when boxes are pre-allocated on the document&#39;s packing list (delete those first) and &#x60;shared_document&#x60; for a document shared across the containers. Any member who is not a viewer. Moving a document to the shipment it is on changes nothing. Also refused with a 400 &#x60;shipment_frozen&#x60; when the document is a packing list and either shipment has arrived. Only a current document moves (&#x60;document_superseded&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.moved&#x60;, made through the API.
   * @param apiRequest {@link APIMoveDocumentRequest}
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document moveDocument(APIMoveDocumentRequest apiRequest) throws ApiException {
    return moveDocument(apiRequest, null);
  }

  /**
   * Move a document to a sibling container
   * Use this when a certificate or invoice landed on the wrong container&#39;s shipment and the user says which container it is for. The target must be another shipment of the same sibling group (same organization), or it is a 400 &#x60;not_a_sibling&#x60; naming &#x60;target_shipment_id&#x60;. One transaction: everything the document owns moves with it, a packing list is read in again on the target, and both shipments&#39; checks run again. Refused with a 400 &#x60;boxes_preallocated&#x60; when boxes are pre-allocated on the document&#39;s packing list (delete those first) and &#x60;shared_document&#x60; for a document shared across the containers. Any member who is not a viewer. Moving a document to the shipment it is on changes nothing. Also refused with a 400 &#x60;shipment_frozen&#x60; when the document is a packing list and either shipment has arrived. Only a current document moves (&#x60;document_superseded&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.moved&#x60;, made through the API.
   * @param apiRequest {@link APIMoveDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document moveDocument(APIMoveDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    MoveDocumentRequest moveDocumentRequest = apiRequest.moveDocumentRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return moveDocument(id, moveDocumentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Move a document to a sibling container
   * Use this when a certificate or invoice landed on the wrong container&#39;s shipment and the user says which container it is for. The target must be another shipment of the same sibling group (same organization), or it is a 400 &#x60;not_a_sibling&#x60; naming &#x60;target_shipment_id&#x60;. One transaction: everything the document owns moves with it, a packing list is read in again on the target, and both shipments&#39; checks run again. Refused with a 400 &#x60;boxes_preallocated&#x60; when boxes are pre-allocated on the document&#39;s packing list (delete those first) and &#x60;shared_document&#x60; for a document shared across the containers. Any member who is not a viewer. Moving a document to the shipment it is on changes nothing. Also refused with a 400 &#x60;shipment_frozen&#x60; when the document is a packing list and either shipment has arrived. Only a current document moves (&#x60;document_superseded&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.moved&#x60;, made through the API.
   * @param apiRequest {@link APIMoveDocumentRequest}
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> moveDocumentWithHttpInfo(APIMoveDocumentRequest apiRequest) throws ApiException {
    return moveDocumentWithHttpInfo(apiRequest, null);
  }

  /**
   * Move a document to a sibling container
   * Use this when a certificate or invoice landed on the wrong container&#39;s shipment and the user says which container it is for. The target must be another shipment of the same sibling group (same organization), or it is a 400 &#x60;not_a_sibling&#x60; naming &#x60;target_shipment_id&#x60;. One transaction: everything the document owns moves with it, a packing list is read in again on the target, and both shipments&#39; checks run again. Refused with a 400 &#x60;boxes_preallocated&#x60; when boxes are pre-allocated on the document&#39;s packing list (delete those first) and &#x60;shared_document&#x60; for a document shared across the containers. Any member who is not a viewer. Moving a document to the shipment it is on changes nothing. Also refused with a 400 &#x60;shipment_frozen&#x60; when the document is a packing list and either shipment has arrived. Only a current document moves (&#x60;document_superseded&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.moved&#x60;, made through the API.
   * @param apiRequest {@link APIMoveDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> moveDocumentWithHttpInfo(APIMoveDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    MoveDocumentRequest moveDocumentRequest = apiRequest.moveDocumentRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return moveDocumentWithHttpInfo(id, moveDocumentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Move a document to a sibling container
   * Use this when a certificate or invoice landed on the wrong container&#39;s shipment and the user says which container it is for. The target must be another shipment of the same sibling group (same organization), or it is a 400 &#x60;not_a_sibling&#x60; naming &#x60;target_shipment_id&#x60;. One transaction: everything the document owns moves with it, a packing list is read in again on the target, and both shipments&#39; checks run again. Refused with a 400 &#x60;boxes_preallocated&#x60; when boxes are pre-allocated on the document&#39;s packing list (delete those first) and &#x60;shared_document&#x60; for a document shared across the containers. Any member who is not a viewer. Moving a document to the shipment it is on changes nothing. Also refused with a 400 &#x60;shipment_frozen&#x60; when the document is a packing list and either shipment has arrived. Only a current document moves (&#x60;document_superseded&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.moved&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param moveDocumentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document moveDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull MoveDocumentRequest moveDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return moveDocument(id, moveDocumentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Move a document to a sibling container
   * Use this when a certificate or invoice landed on the wrong container&#39;s shipment and the user says which container it is for. The target must be another shipment of the same sibling group (same organization), or it is a 400 &#x60;not_a_sibling&#x60; naming &#x60;target_shipment_id&#x60;. One transaction: everything the document owns moves with it, a packing list is read in again on the target, and both shipments&#39; checks run again. Refused with a 400 &#x60;boxes_preallocated&#x60; when boxes are pre-allocated on the document&#39;s packing list (delete those first) and &#x60;shared_document&#x60; for a document shared across the containers. Any member who is not a viewer. Moving a document to the shipment it is on changes nothing. Also refused with a 400 &#x60;shipment_frozen&#x60; when the document is a packing list and either shipment has arrived. Only a current document moves (&#x60;document_superseded&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.moved&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param moveDocumentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document moveDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull MoveDocumentRequest moveDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Document> localVarResponse = moveDocumentWithHttpInfo(id, moveDocumentRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Move a document to a sibling container
   * Use this when a certificate or invoice landed on the wrong container&#39;s shipment and the user says which container it is for. The target must be another shipment of the same sibling group (same organization), or it is a 400 &#x60;not_a_sibling&#x60; naming &#x60;target_shipment_id&#x60;. One transaction: everything the document owns moves with it, a packing list is read in again on the target, and both shipments&#39; checks run again. Refused with a 400 &#x60;boxes_preallocated&#x60; when boxes are pre-allocated on the document&#39;s packing list (delete those first) and &#x60;shared_document&#x60; for a document shared across the containers. Any member who is not a viewer. Moving a document to the shipment it is on changes nothing. Also refused with a 400 &#x60;shipment_frozen&#x60; when the document is a packing list and either shipment has arrived. Only a current document moves (&#x60;document_superseded&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.moved&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param moveDocumentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> moveDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull MoveDocumentRequest moveDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return moveDocumentWithHttpInfo(id, moveDocumentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Move a document to a sibling container
   * Use this when a certificate or invoice landed on the wrong container&#39;s shipment and the user says which container it is for. The target must be another shipment of the same sibling group (same organization), or it is a 400 &#x60;not_a_sibling&#x60; naming &#x60;target_shipment_id&#x60;. One transaction: everything the document owns moves with it, a packing list is read in again on the target, and both shipments&#39; checks run again. Refused with a 400 &#x60;boxes_preallocated&#x60; when boxes are pre-allocated on the document&#39;s packing list (delete those first) and &#x60;shared_document&#x60; for a document shared across the containers. Any member who is not a viewer. Moving a document to the shipment it is on changes nothing. Also refused with a 400 &#x60;shipment_frozen&#x60; when the document is a packing list and either shipment has arrived. Only a current document moves (&#x60;document_superseded&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.moved&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param moveDocumentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> moveDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull MoveDocumentRequest moveDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = moveDocumentRequestBuilder(id, moveDocumentRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("moveDocument", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Document>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Document responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Document>() {});
        

        return new ApiResponse<Document>(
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

  private HttpRequest.Builder moveDocumentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull MoveDocumentRequest moveDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling moveDocument");
    }
    // verify the required parameter 'moveDocumentRequest' is set
    if (moveDocumentRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'moveDocumentRequest' when calling moveDocument");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/move"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(moveDocumentRequest);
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


  public static final class APIMoveDocumentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
    @jakarta.annotation.Nonnull
    private MoveDocumentRequest moveDocumentRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIMoveDocumentRequest(Builder builder) {
      this.id = builder.id;
      this.moveDocumentRequest = builder.moveDocumentRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public MoveDocumentRequest moveDocumentRequest() {
      return moveDocumentRequest;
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
      private MoveDocumentRequest moveDocumentRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder moveDocumentRequest(@jakarta.annotation.Nonnull MoveDocumentRequest moveDocumentRequest) {
        this.moveDocumentRequest = moveDocumentRequest;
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
      public APIMoveDocumentRequest build() {
        return new APIMoveDocumentRequest(this);
      }
    }
  }

  /**
   * Change a document&#39;s type and read it again
   * Use this when a document was read as the wrong type (an invoice read as a packing list) and the user says what it is. Each call is a paid AI extraction. What was read from the document is cleared first: its extracted data, and what it had imported into the shipment (a packing list with its pallets, invoice lines, a free-time notice, an inspection report, a booking&#39;s route). The answer comes back with &#x60;parse_status: processing&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. Refused with a 400, changing nothing, for a document that is pending or processing (&#x60;document_processing&#x60;), a file the security scan blocked (&#x60;scan_blocked&#x60;), a shipment that has arrived (&#x60;shipment_frozen&#x60;), a packing list with pre-allocations (&#x60;boxes_preallocated&#x60;) and a document type that is not in the list (&#x60;unknown_category&#x60;). In a demo or sample organization nothing is read: the call is recorded as &#x60;document.recategorize_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. On a copy shared across containers it acts on the original and answers with it. Limited to 10 recategorizations and reparses an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.recategorized&#x60;, made through the API.
   * @param apiRequest {@link APIRecategorizeDocumentRequest}
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document recategorizeDocument(APIRecategorizeDocumentRequest apiRequest) throws ApiException {
    return recategorizeDocument(apiRequest, null);
  }

  /**
   * Change a document&#39;s type and read it again
   * Use this when a document was read as the wrong type (an invoice read as a packing list) and the user says what it is. Each call is a paid AI extraction. What was read from the document is cleared first: its extracted data, and what it had imported into the shipment (a packing list with its pallets, invoice lines, a free-time notice, an inspection report, a booking&#39;s route). The answer comes back with &#x60;parse_status: processing&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. Refused with a 400, changing nothing, for a document that is pending or processing (&#x60;document_processing&#x60;), a file the security scan blocked (&#x60;scan_blocked&#x60;), a shipment that has arrived (&#x60;shipment_frozen&#x60;), a packing list with pre-allocations (&#x60;boxes_preallocated&#x60;) and a document type that is not in the list (&#x60;unknown_category&#x60;). In a demo or sample organization nothing is read: the call is recorded as &#x60;document.recategorize_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. On a copy shared across containers it acts on the original and answers with it. Limited to 10 recategorizations and reparses an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.recategorized&#x60;, made through the API.
   * @param apiRequest {@link APIRecategorizeDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document recategorizeDocument(APIRecategorizeDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    RecategorizeDocumentRequest recategorizeDocumentRequest = apiRequest.recategorizeDocumentRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return recategorizeDocument(id, recategorizeDocumentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change a document&#39;s type and read it again
   * Use this when a document was read as the wrong type (an invoice read as a packing list) and the user says what it is. Each call is a paid AI extraction. What was read from the document is cleared first: its extracted data, and what it had imported into the shipment (a packing list with its pallets, invoice lines, a free-time notice, an inspection report, a booking&#39;s route). The answer comes back with &#x60;parse_status: processing&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. Refused with a 400, changing nothing, for a document that is pending or processing (&#x60;document_processing&#x60;), a file the security scan blocked (&#x60;scan_blocked&#x60;), a shipment that has arrived (&#x60;shipment_frozen&#x60;), a packing list with pre-allocations (&#x60;boxes_preallocated&#x60;) and a document type that is not in the list (&#x60;unknown_category&#x60;). In a demo or sample organization nothing is read: the call is recorded as &#x60;document.recategorize_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. On a copy shared across containers it acts on the original and answers with it. Limited to 10 recategorizations and reparses an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.recategorized&#x60;, made through the API.
   * @param apiRequest {@link APIRecategorizeDocumentRequest}
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> recategorizeDocumentWithHttpInfo(APIRecategorizeDocumentRequest apiRequest) throws ApiException {
    return recategorizeDocumentWithHttpInfo(apiRequest, null);
  }

  /**
   * Change a document&#39;s type and read it again
   * Use this when a document was read as the wrong type (an invoice read as a packing list) and the user says what it is. Each call is a paid AI extraction. What was read from the document is cleared first: its extracted data, and what it had imported into the shipment (a packing list with its pallets, invoice lines, a free-time notice, an inspection report, a booking&#39;s route). The answer comes back with &#x60;parse_status: processing&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. Refused with a 400, changing nothing, for a document that is pending or processing (&#x60;document_processing&#x60;), a file the security scan blocked (&#x60;scan_blocked&#x60;), a shipment that has arrived (&#x60;shipment_frozen&#x60;), a packing list with pre-allocations (&#x60;boxes_preallocated&#x60;) and a document type that is not in the list (&#x60;unknown_category&#x60;). In a demo or sample organization nothing is read: the call is recorded as &#x60;document.recategorize_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. On a copy shared across containers it acts on the original and answers with it. Limited to 10 recategorizations and reparses an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.recategorized&#x60;, made through the API.
   * @param apiRequest {@link APIRecategorizeDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> recategorizeDocumentWithHttpInfo(APIRecategorizeDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    RecategorizeDocumentRequest recategorizeDocumentRequest = apiRequest.recategorizeDocumentRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return recategorizeDocumentWithHttpInfo(id, recategorizeDocumentRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change a document&#39;s type and read it again
   * Use this when a document was read as the wrong type (an invoice read as a packing list) and the user says what it is. Each call is a paid AI extraction. What was read from the document is cleared first: its extracted data, and what it had imported into the shipment (a packing list with its pallets, invoice lines, a free-time notice, an inspection report, a booking&#39;s route). The answer comes back with &#x60;parse_status: processing&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. Refused with a 400, changing nothing, for a document that is pending or processing (&#x60;document_processing&#x60;), a file the security scan blocked (&#x60;scan_blocked&#x60;), a shipment that has arrived (&#x60;shipment_frozen&#x60;), a packing list with pre-allocations (&#x60;boxes_preallocated&#x60;) and a document type that is not in the list (&#x60;unknown_category&#x60;). In a demo or sample organization nothing is read: the call is recorded as &#x60;document.recategorize_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. On a copy shared across containers it acts on the original and answers with it. Limited to 10 recategorizations and reparses an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.recategorized&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param recategorizeDocumentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document recategorizeDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull RecategorizeDocumentRequest recategorizeDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return recategorizeDocument(id, recategorizeDocumentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change a document&#39;s type and read it again
   * Use this when a document was read as the wrong type (an invoice read as a packing list) and the user says what it is. Each call is a paid AI extraction. What was read from the document is cleared first: its extracted data, and what it had imported into the shipment (a packing list with its pallets, invoice lines, a free-time notice, an inspection report, a booking&#39;s route). The answer comes back with &#x60;parse_status: processing&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. Refused with a 400, changing nothing, for a document that is pending or processing (&#x60;document_processing&#x60;), a file the security scan blocked (&#x60;scan_blocked&#x60;), a shipment that has arrived (&#x60;shipment_frozen&#x60;), a packing list with pre-allocations (&#x60;boxes_preallocated&#x60;) and a document type that is not in the list (&#x60;unknown_category&#x60;). In a demo or sample organization nothing is read: the call is recorded as &#x60;document.recategorize_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. On a copy shared across containers it acts on the original and answers with it. Limited to 10 recategorizations and reparses an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.recategorized&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param recategorizeDocumentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document recategorizeDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull RecategorizeDocumentRequest recategorizeDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Document> localVarResponse = recategorizeDocumentWithHttpInfo(id, recategorizeDocumentRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Change a document&#39;s type and read it again
   * Use this when a document was read as the wrong type (an invoice read as a packing list) and the user says what it is. Each call is a paid AI extraction. What was read from the document is cleared first: its extracted data, and what it had imported into the shipment (a packing list with its pallets, invoice lines, a free-time notice, an inspection report, a booking&#39;s route). The answer comes back with &#x60;parse_status: processing&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. Refused with a 400, changing nothing, for a document that is pending or processing (&#x60;document_processing&#x60;), a file the security scan blocked (&#x60;scan_blocked&#x60;), a shipment that has arrived (&#x60;shipment_frozen&#x60;), a packing list with pre-allocations (&#x60;boxes_preallocated&#x60;) and a document type that is not in the list (&#x60;unknown_category&#x60;). In a demo or sample organization nothing is read: the call is recorded as &#x60;document.recategorize_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. On a copy shared across containers it acts on the original and answers with it. Limited to 10 recategorizations and reparses an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.recategorized&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param recategorizeDocumentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> recategorizeDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull RecategorizeDocumentRequest recategorizeDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return recategorizeDocumentWithHttpInfo(id, recategorizeDocumentRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change a document&#39;s type and read it again
   * Use this when a document was read as the wrong type (an invoice read as a packing list) and the user says what it is. Each call is a paid AI extraction. What was read from the document is cleared first: its extracted data, and what it had imported into the shipment (a packing list with its pallets, invoice lines, a free-time notice, an inspection report, a booking&#39;s route). The answer comes back with &#x60;parse_status: processing&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only: another member&#39;s token is a 403 &#x60;admin_required&#x60;. Refused with a 400, changing nothing, for a document that is pending or processing (&#x60;document_processing&#x60;), a file the security scan blocked (&#x60;scan_blocked&#x60;), a shipment that has arrived (&#x60;shipment_frozen&#x60;), a packing list with pre-allocations (&#x60;boxes_preallocated&#x60;) and a document type that is not in the list (&#x60;unknown_category&#x60;). In a demo or sample organization nothing is read: the call is recorded as &#x60;document.recategorize_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. On a copy shared across containers it acts on the original and answers with it. Limited to 10 recategorizations and reparses an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.recategorized&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param recategorizeDocumentRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> recategorizeDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull RecategorizeDocumentRequest recategorizeDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = recategorizeDocumentRequestBuilder(id, recategorizeDocumentRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("recategorizeDocument", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Document>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Document responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Document>() {});
        

        return new ApiResponse<Document>(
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

  private HttpRequest.Builder recategorizeDocumentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull RecategorizeDocumentRequest recategorizeDocumentRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling recategorizeDocument");
    }
    // verify the required parameter 'recategorizeDocumentRequest' is set
    if (recategorizeDocumentRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'recategorizeDocumentRequest' when calling recategorizeDocument");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/recategorization"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(recategorizeDocumentRequest);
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


  public static final class APIRecategorizeDocumentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
    @jakarta.annotation.Nonnull
    private RecategorizeDocumentRequest recategorizeDocumentRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRecategorizeDocumentRequest(Builder builder) {
      this.id = builder.id;
      this.recategorizeDocumentRequest = builder.recategorizeDocumentRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public RecategorizeDocumentRequest recategorizeDocumentRequest() {
      return recategorizeDocumentRequest;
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
      private RecategorizeDocumentRequest recategorizeDocumentRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder recategorizeDocumentRequest(@jakarta.annotation.Nonnull RecategorizeDocumentRequest recategorizeDocumentRequest) {
        this.recategorizeDocumentRequest = recategorizeDocumentRequest;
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
      public APIRecategorizeDocumentRequest build() {
        return new APIRecategorizeDocumentRequest(this);
      }
    }
  }

  /**
   * Read a document again
   * Use this when a document failed or was read wrongly and the user asks for it to be read again. Each call is a paid AI extraction. The extracted data is cleared first, and what the new reading imports replaces what the old one imported (a packing list&#39;s pallets and boxes, invoice lines, dates), so a correction made by hand to that data can be lost. The answer comes back with &#x60;parse_status: pending&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only (403 &#x60;admin_required&#x60;). Refused with a 400, changing nothing, for the same reasons as &#x60;recategorize_document&#x60;: &#x60;document_processing&#x60;, &#x60;scan_blocked&#x60;, &#x60;shipment_frozen&#x60; and &#x60;boxes_preallocated&#x60;. In a demo or sample organization nothing is read: the call is recorded as &#x60;document.reparse_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. Limited, with &#x60;recategorize_document&#x60;, to 10 an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.reparsed&#x60;, made through the API.
   * @param apiRequest {@link APIReparseDocumentRequest}
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document reparseDocument(APIReparseDocumentRequest apiRequest) throws ApiException {
    return reparseDocument(apiRequest, null);
  }

  /**
   * Read a document again
   * Use this when a document failed or was read wrongly and the user asks for it to be read again. Each call is a paid AI extraction. The extracted data is cleared first, and what the new reading imports replaces what the old one imported (a packing list&#39;s pallets and boxes, invoice lines, dates), so a correction made by hand to that data can be lost. The answer comes back with &#x60;parse_status: pending&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only (403 &#x60;admin_required&#x60;). Refused with a 400, changing nothing, for the same reasons as &#x60;recategorize_document&#x60;: &#x60;document_processing&#x60;, &#x60;scan_blocked&#x60;, &#x60;shipment_frozen&#x60; and &#x60;boxes_preallocated&#x60;. In a demo or sample organization nothing is read: the call is recorded as &#x60;document.reparse_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. Limited, with &#x60;recategorize_document&#x60;, to 10 an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.reparsed&#x60;, made through the API.
   * @param apiRequest {@link APIReparseDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document reparseDocument(APIReparseDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return reparseDocument(id, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Read a document again
   * Use this when a document failed or was read wrongly and the user asks for it to be read again. Each call is a paid AI extraction. The extracted data is cleared first, and what the new reading imports replaces what the old one imported (a packing list&#39;s pallets and boxes, invoice lines, dates), so a correction made by hand to that data can be lost. The answer comes back with &#x60;parse_status: pending&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only (403 &#x60;admin_required&#x60;). Refused with a 400, changing nothing, for the same reasons as &#x60;recategorize_document&#x60;: &#x60;document_processing&#x60;, &#x60;scan_blocked&#x60;, &#x60;shipment_frozen&#x60; and &#x60;boxes_preallocated&#x60;. In a demo or sample organization nothing is read: the call is recorded as &#x60;document.reparse_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. Limited, with &#x60;recategorize_document&#x60;, to 10 an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.reparsed&#x60;, made through the API.
   * @param apiRequest {@link APIReparseDocumentRequest}
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> reparseDocumentWithHttpInfo(APIReparseDocumentRequest apiRequest) throws ApiException {
    return reparseDocumentWithHttpInfo(apiRequest, null);
  }

  /**
   * Read a document again
   * Use this when a document failed or was read wrongly and the user asks for it to be read again. Each call is a paid AI extraction. The extracted data is cleared first, and what the new reading imports replaces what the old one imported (a packing list&#39;s pallets and boxes, invoice lines, dates), so a correction made by hand to that data can be lost. The answer comes back with &#x60;parse_status: pending&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only (403 &#x60;admin_required&#x60;). Refused with a 400, changing nothing, for the same reasons as &#x60;recategorize_document&#x60;: &#x60;document_processing&#x60;, &#x60;scan_blocked&#x60;, &#x60;shipment_frozen&#x60; and &#x60;boxes_preallocated&#x60;. In a demo or sample organization nothing is read: the call is recorded as &#x60;document.reparse_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. Limited, with &#x60;recategorize_document&#x60;, to 10 an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.reparsed&#x60;, made through the API.
   * @param apiRequest {@link APIReparseDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> reparseDocumentWithHttpInfo(APIReparseDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return reparseDocumentWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Read a document again
   * Use this when a document failed or was read wrongly and the user asks for it to be read again. Each call is a paid AI extraction. The extracted data is cleared first, and what the new reading imports replaces what the old one imported (a packing list&#39;s pallets and boxes, invoice lines, dates), so a correction made by hand to that data can be lost. The answer comes back with &#x60;parse_status: pending&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only (403 &#x60;admin_required&#x60;). Refused with a 400, changing nothing, for the same reasons as &#x60;recategorize_document&#x60;: &#x60;document_processing&#x60;, &#x60;scan_blocked&#x60;, &#x60;shipment_frozen&#x60; and &#x60;boxes_preallocated&#x60;. In a demo or sample organization nothing is read: the call is recorded as &#x60;document.reparse_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. Limited, with &#x60;recategorize_document&#x60;, to 10 an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.reparsed&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document reparseDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return reparseDocument(id, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Read a document again
   * Use this when a document failed or was read wrongly and the user asks for it to be read again. Each call is a paid AI extraction. The extracted data is cleared first, and what the new reading imports replaces what the old one imported (a packing list&#39;s pallets and boxes, invoice lines, dates), so a correction made by hand to that data can be lost. The answer comes back with &#x60;parse_status: pending&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only (403 &#x60;admin_required&#x60;). Refused with a 400, changing nothing, for the same reasons as &#x60;recategorize_document&#x60;: &#x60;document_processing&#x60;, &#x60;scan_blocked&#x60;, &#x60;shipment_frozen&#x60; and &#x60;boxes_preallocated&#x60;. In a demo or sample organization nothing is read: the call is recorded as &#x60;document.reparse_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. Limited, with &#x60;recategorize_document&#x60;, to 10 an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.reparsed&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document reparseDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Document> localVarResponse = reparseDocumentWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Read a document again
   * Use this when a document failed or was read wrongly and the user asks for it to be read again. Each call is a paid AI extraction. The extracted data is cleared first, and what the new reading imports replaces what the old one imported (a packing list&#39;s pallets and boxes, invoice lines, dates), so a correction made by hand to that data can be lost. The answer comes back with &#x60;parse_status: pending&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only (403 &#x60;admin_required&#x60;). Refused with a 400, changing nothing, for the same reasons as &#x60;recategorize_document&#x60;: &#x60;document_processing&#x60;, &#x60;scan_blocked&#x60;, &#x60;shipment_frozen&#x60; and &#x60;boxes_preallocated&#x60;. In a demo or sample organization nothing is read: the call is recorded as &#x60;document.reparse_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. Limited, with &#x60;recategorize_document&#x60;, to 10 an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.reparsed&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> reparseDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return reparseDocumentWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Read a document again
   * Use this when a document failed or was read wrongly and the user asks for it to be read again. Each call is a paid AI extraction. The extracted data is cleared first, and what the new reading imports replaces what the old one imported (a packing list&#39;s pallets and boxes, invoice lines, dates), so a correction made by hand to that data can be lost. The answer comes back with &#x60;parse_status: pending&#x60;; the new reading finishes in the background (&#x60;document.processed&#x60;). Admins and owners only (403 &#x60;admin_required&#x60;). Refused with a 400, changing nothing, for the same reasons as &#x60;recategorize_document&#x60;: &#x60;document_processing&#x60;, &#x60;scan_blocked&#x60;, &#x60;shipment_frozen&#x60; and &#x60;boxes_preallocated&#x60;. In a demo or sample organization nothing is read: the call is recorded as &#x60;document.reparse_simulated&#x60;, the document is unchanged and the answer carries &#x60;simulated: true&#x60;. Limited, with &#x60;recategorize_document&#x60;, to 10 an hour per token (429 &#x60;reextract_rate_limited&#x60;). Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.reparsed&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> reparseDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = reparseDocumentRequestBuilder(id, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("reparseDocument", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Document>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Document responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Document>() {});
        

        return new ApiResponse<Document>(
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

  private HttpRequest.Builder reparseDocumentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling reparseDocument");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling reparseDocument");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/reparse"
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


  public static final class APIReparseDocumentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIReparseDocumentRequest(Builder builder) {
      this.id = builder.id;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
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
      private String id;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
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
      public APIReparseDocumentRequest build() {
        return new APIReparseDocumentRequest(this);
      }
    }
  }

  /**
   * Replace a document with a new version
   * Use this when the user asks to replace or correct a document with a new file. Send the file as &#x60;multipart/form-data&#x60;, with the same limits as &#x60;upload_document&#x60; (PDF, JPEG, PNG, TIFF, Excel or CSV, 50 MB). The new document goes on the same shipment and the old one is kept as an older version that &#x60;restore_document&#x60; can bring back, but it stops counting: the new file is read (an AI extraction) and what it says takes the old one&#39;s place. Replacing a transport document (a bill of lading) also lets the new one change the shipment&#39;s B/L number, which can change which shipment is tracked and where. Only a current document can be replaced (&#x60;document_superseded&#x60;). The answer is the new document, with &#x60;replaces&#x60; naming the old one, and 201; sending the same file again for a document it already replaced answers 200 with that replacement. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Counts against the 120 uploads an hour per token. Recorded in the audit log as &#x60;document.superseded&#x60;, made through the API.
   * @param apiRequest {@link APIReplaceDocumentRequest}
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document replaceDocument(APIReplaceDocumentRequest apiRequest) throws ApiException {
    return replaceDocument(apiRequest, null);
  }

  /**
   * Replace a document with a new version
   * Use this when the user asks to replace or correct a document with a new file. Send the file as &#x60;multipart/form-data&#x60;, with the same limits as &#x60;upload_document&#x60; (PDF, JPEG, PNG, TIFF, Excel or CSV, 50 MB). The new document goes on the same shipment and the old one is kept as an older version that &#x60;restore_document&#x60; can bring back, but it stops counting: the new file is read (an AI extraction) and what it says takes the old one&#39;s place. Replacing a transport document (a bill of lading) also lets the new one change the shipment&#39;s B/L number, which can change which shipment is tracked and where. Only a current document can be replaced (&#x60;document_superseded&#x60;). The answer is the new document, with &#x60;replaces&#x60; naming the old one, and 201; sending the same file again for a document it already replaced answers 200 with that replacement. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Counts against the 120 uploads an hour per token. Recorded in the audit log as &#x60;document.superseded&#x60;, made through the API.
   * @param apiRequest {@link APIReplaceDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document replaceDocument(APIReplaceDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    File _file = apiRequest._file();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return replaceDocument(id, _file, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Replace a document with a new version
   * Use this when the user asks to replace or correct a document with a new file. Send the file as &#x60;multipart/form-data&#x60;, with the same limits as &#x60;upload_document&#x60; (PDF, JPEG, PNG, TIFF, Excel or CSV, 50 MB). The new document goes on the same shipment and the old one is kept as an older version that &#x60;restore_document&#x60; can bring back, but it stops counting: the new file is read (an AI extraction) and what it says takes the old one&#39;s place. Replacing a transport document (a bill of lading) also lets the new one change the shipment&#39;s B/L number, which can change which shipment is tracked and where. Only a current document can be replaced (&#x60;document_superseded&#x60;). The answer is the new document, with &#x60;replaces&#x60; naming the old one, and 201; sending the same file again for a document it already replaced answers 200 with that replacement. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Counts against the 120 uploads an hour per token. Recorded in the audit log as &#x60;document.superseded&#x60;, made through the API.
   * @param apiRequest {@link APIReplaceDocumentRequest}
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> replaceDocumentWithHttpInfo(APIReplaceDocumentRequest apiRequest) throws ApiException {
    return replaceDocumentWithHttpInfo(apiRequest, null);
  }

  /**
   * Replace a document with a new version
   * Use this when the user asks to replace or correct a document with a new file. Send the file as &#x60;multipart/form-data&#x60;, with the same limits as &#x60;upload_document&#x60; (PDF, JPEG, PNG, TIFF, Excel or CSV, 50 MB). The new document goes on the same shipment and the old one is kept as an older version that &#x60;restore_document&#x60; can bring back, but it stops counting: the new file is read (an AI extraction) and what it says takes the old one&#39;s place. Replacing a transport document (a bill of lading) also lets the new one change the shipment&#39;s B/L number, which can change which shipment is tracked and where. Only a current document can be replaced (&#x60;document_superseded&#x60;). The answer is the new document, with &#x60;replaces&#x60; naming the old one, and 201; sending the same file again for a document it already replaced answers 200 with that replacement. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Counts against the 120 uploads an hour per token. Recorded in the audit log as &#x60;document.superseded&#x60;, made through the API.
   * @param apiRequest {@link APIReplaceDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> replaceDocumentWithHttpInfo(APIReplaceDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    File _file = apiRequest._file();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return replaceDocumentWithHttpInfo(id, _file, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Replace a document with a new version
   * Use this when the user asks to replace or correct a document with a new file. Send the file as &#x60;multipart/form-data&#x60;, with the same limits as &#x60;upload_document&#x60; (PDF, JPEG, PNG, TIFF, Excel or CSV, 50 MB). The new document goes on the same shipment and the old one is kept as an older version that &#x60;restore_document&#x60; can bring back, but it stops counting: the new file is read (an AI extraction) and what it says takes the old one&#39;s place. Replacing a transport document (a bill of lading) also lets the new one change the shipment&#39;s B/L number, which can change which shipment is tracked and where. Only a current document can be replaced (&#x60;document_superseded&#x60;). The answer is the new document, with &#x60;replaces&#x60; naming the old one, and 201; sending the same file again for a document it already replaced answers 200 with that replacement. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Counts against the 120 uploads an hour per token. Recorded in the audit log as &#x60;document.superseded&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param _file The new file. The type is read from its contents, not from its name. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document replaceDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return replaceDocument(id, _file, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Replace a document with a new version
   * Use this when the user asks to replace or correct a document with a new file. Send the file as &#x60;multipart/form-data&#x60;, with the same limits as &#x60;upload_document&#x60; (PDF, JPEG, PNG, TIFF, Excel or CSV, 50 MB). The new document goes on the same shipment and the old one is kept as an older version that &#x60;restore_document&#x60; can bring back, but it stops counting: the new file is read (an AI extraction) and what it says takes the old one&#39;s place. Replacing a transport document (a bill of lading) also lets the new one change the shipment&#39;s B/L number, which can change which shipment is tracked and where. Only a current document can be replaced (&#x60;document_superseded&#x60;). The answer is the new document, with &#x60;replaces&#x60; naming the old one, and 201; sending the same file again for a document it already replaced answers 200 with that replacement. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Counts against the 120 uploads an hour per token. Recorded in the audit log as &#x60;document.superseded&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param _file The new file. The type is read from its contents, not from its name. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document replaceDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Document> localVarResponse = replaceDocumentWithHttpInfo(id, _file, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Replace a document with a new version
   * Use this when the user asks to replace or correct a document with a new file. Send the file as &#x60;multipart/form-data&#x60;, with the same limits as &#x60;upload_document&#x60; (PDF, JPEG, PNG, TIFF, Excel or CSV, 50 MB). The new document goes on the same shipment and the old one is kept as an older version that &#x60;restore_document&#x60; can bring back, but it stops counting: the new file is read (an AI extraction) and what it says takes the old one&#39;s place. Replacing a transport document (a bill of lading) also lets the new one change the shipment&#39;s B/L number, which can change which shipment is tracked and where. Only a current document can be replaced (&#x60;document_superseded&#x60;). The answer is the new document, with &#x60;replaces&#x60; naming the old one, and 201; sending the same file again for a document it already replaced answers 200 with that replacement. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Counts against the 120 uploads an hour per token. Recorded in the audit log as &#x60;document.superseded&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param _file The new file. The type is read from its contents, not from its name. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> replaceDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return replaceDocumentWithHttpInfo(id, _file, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Replace a document with a new version
   * Use this when the user asks to replace or correct a document with a new file. Send the file as &#x60;multipart/form-data&#x60;, with the same limits as &#x60;upload_document&#x60; (PDF, JPEG, PNG, TIFF, Excel or CSV, 50 MB). The new document goes on the same shipment and the old one is kept as an older version that &#x60;restore_document&#x60; can bring back, but it stops counting: the new file is read (an AI extraction) and what it says takes the old one&#39;s place. Replacing a transport document (a bill of lading) also lets the new one change the shipment&#39;s B/L number, which can change which shipment is tracked and where. Only a current document can be replaced (&#x60;document_superseded&#x60;). The answer is the new document, with &#x60;replaces&#x60; naming the old one, and 201; sending the same file again for a document it already replaced answers 200 with that replacement. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Counts against the 120 uploads an hour per token. Recorded in the audit log as &#x60;document.superseded&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param _file The new file. The type is read from its contents, not from its name. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> replaceDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = replaceDocumentRequestBuilder(id, _file, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("replaceDocument", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Document>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Document responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Document>() {});
        

        return new ApiResponse<Document>(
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

  private HttpRequest.Builder replaceDocumentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling replaceDocument");
    }
    // verify the required parameter '_file' is set
    if (_file == null) {
      throw new ApiException(400, "Missing the required parameter '_file' when calling replaceDocument");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/replacement"
        .replace("{id}", ApiClient.urlEncode(id.toString()));

    localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath));

    if (trackberryVersion != null) {
      localVarRequestBuilder.header("Trackberry-Version", trackberryVersion.toString());
    }
    if (idempotencyKey != null) {
      localVarRequestBuilder.header("Idempotency-Key", idempotencyKey.toString());
    }
    localVarRequestBuilder.header("Accept", "application/json");

    MultipartEntityBuilder multiPartBuilder = MultipartEntityBuilder.create();
    boolean hasFiles = false;
    multiPartBuilder.addBinaryBody("file", _file);
    hasFiles = true;
    HttpEntity entity = multiPartBuilder.build();
    HttpRequest.BodyPublisher formDataPublisher;
    if (hasFiles) {
        Pipe pipe;
        try {
            pipe = Pipe.open();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        new Thread(() -> {
            try (OutputStream outputStream = Channels.newOutputStream(pipe.sink())) {
                entity.writeTo(outputStream);
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();
        formDataPublisher = HttpRequest.BodyPublishers.ofInputStream(() -> Channels.newInputStream(pipe.source()));
    } else {
        ByteArrayOutputStream formOutputStream = new ByteArrayOutputStream();
        try {
            entity.writeTo(formOutputStream);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        byte[] formBytes = formOutputStream.toByteArray();
        formDataPublisher = HttpRequest.BodyPublishers
            .ofInputStream(() -> new ByteArrayInputStream(formBytes));
    }
    localVarRequestBuilder
        .header("Content-Type", entity.getContentType().getValue())
        .method("POST", formDataPublisher);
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


  public static final class APIReplaceDocumentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
    @jakarta.annotation.Nonnull
    private File _file; // The new file. The type is read from its contents, not from its name. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIReplaceDocumentRequest(Builder builder) {
      this.id = builder.id;
      this._file = builder._file;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public File _file() {
      return _file;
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
      private File _file;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder _file(@jakarta.annotation.Nonnull File _file) {
        this._file = _file;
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
      public APIReplaceDocumentRequest build() {
        return new APIReplaceDocumentRequest(this);
      }
    }
  }

  /**
   * Restore a replaced version of a document
   * Use this when the user asks to go back to an earlier packing list or invoice (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;superseded&#x60;). It becomes the current document again, the version that replaced it becomes the older one, and the data imported from that newer version (a packing list&#39;s pallets and boxes, an invoice&#39;s lines) is deleted and replaced by what the restored version says. Refused with a 400 when the shipment has arrived (&#x60;shipment_frozen&#x60;), when boxes are pre-allocated on the current packing list (&#x60;boxes_preallocated&#x60;), and for a document that cannot be rebuilt this way, such as a bill of lading (&#x60;not_restorable&#x60;; replace it instead). Restoring a document that is already current changes nothing. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreDocumentRequest}
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document restoreDocument(APIRestoreDocumentRequest apiRequest) throws ApiException {
    return restoreDocument(apiRequest, null);
  }

  /**
   * Restore a replaced version of a document
   * Use this when the user asks to go back to an earlier packing list or invoice (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;superseded&#x60;). It becomes the current document again, the version that replaced it becomes the older one, and the data imported from that newer version (a packing list&#39;s pallets and boxes, an invoice&#39;s lines) is deleted and replaced by what the restored version says. Refused with a 400 when the shipment has arrived (&#x60;shipment_frozen&#x60;), when boxes are pre-allocated on the current packing list (&#x60;boxes_preallocated&#x60;), and for a document that cannot be rebuilt this way, such as a bill of lading (&#x60;not_restorable&#x60;; replace it instead). Restoring a document that is already current changes nothing. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document restoreDocument(APIRestoreDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    Map<String, Object> requestBody = apiRequest.requestBody();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return restoreDocument(id, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Restore a replaced version of a document
   * Use this when the user asks to go back to an earlier packing list or invoice (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;superseded&#x60;). It becomes the current document again, the version that replaced it becomes the older one, and the data imported from that newer version (a packing list&#39;s pallets and boxes, an invoice&#39;s lines) is deleted and replaced by what the restored version says. Refused with a 400 when the shipment has arrived (&#x60;shipment_frozen&#x60;), when boxes are pre-allocated on the current packing list (&#x60;boxes_preallocated&#x60;), and for a document that cannot be rebuilt this way, such as a bill of lading (&#x60;not_restorable&#x60;; replace it instead). Restoring a document that is already current changes nothing. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreDocumentRequest}
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> restoreDocumentWithHttpInfo(APIRestoreDocumentRequest apiRequest) throws ApiException {
    return restoreDocumentWithHttpInfo(apiRequest, null);
  }

  /**
   * Restore a replaced version of a document
   * Use this when the user asks to go back to an earlier packing list or invoice (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;superseded&#x60;). It becomes the current document again, the version that replaced it becomes the older one, and the data imported from that newer version (a packing list&#39;s pallets and boxes, an invoice&#39;s lines) is deleted and replaced by what the restored version says. Refused with a 400 when the shipment has arrived (&#x60;shipment_frozen&#x60;), when boxes are pre-allocated on the current packing list (&#x60;boxes_preallocated&#x60;), and for a document that cannot be rebuilt this way, such as a bill of lading (&#x60;not_restorable&#x60;; replace it instead). Restoring a document that is already current changes nothing. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.restored&#x60;, made through the API.
   * @param apiRequest {@link APIRestoreDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> restoreDocumentWithHttpInfo(APIRestoreDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    Map<String, Object> requestBody = apiRequest.requestBody();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return restoreDocumentWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Restore a replaced version of a document
   * Use this when the user asks to go back to an earlier packing list or invoice (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;superseded&#x60;). It becomes the current document again, the version that replaced it becomes the older one, and the data imported from that newer version (a packing list&#39;s pallets and boxes, an invoice&#39;s lines) is deleted and replaced by what the restored version says. Refused with a 400 when the shipment has arrived (&#x60;shipment_frozen&#x60;), when boxes are pre-allocated on the current packing list (&#x60;boxes_preallocated&#x60;), and for a document that cannot be rebuilt this way, such as a bill of lading (&#x60;not_restorable&#x60;; replace it instead). Restoring a document that is already current changes nothing. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.restored&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document restoreDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return restoreDocument(id, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Restore a replaced version of a document
   * Use this when the user asks to go back to an earlier packing list or invoice (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;superseded&#x60;). It becomes the current document again, the version that replaced it becomes the older one, and the data imported from that newer version (a packing list&#39;s pallets and boxes, an invoice&#39;s lines) is deleted and replaced by what the restored version says. Refused with a 400 when the shipment has arrived (&#x60;shipment_frozen&#x60;), when boxes are pre-allocated on the current packing list (&#x60;boxes_preallocated&#x60;), and for a document that cannot be rebuilt this way, such as a bill of lading (&#x60;not_restorable&#x60;; replace it instead). Restoring a document that is already current changes nothing. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.restored&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document restoreDocument(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Document> localVarResponse = restoreDocumentWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Restore a replaced version of a document
   * Use this when the user asks to go back to an earlier packing list or invoice (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;superseded&#x60;). It becomes the current document again, the version that replaced it becomes the older one, and the data imported from that newer version (a packing list&#39;s pallets and boxes, an invoice&#39;s lines) is deleted and replaced by what the restored version says. Refused with a 400 when the shipment has arrived (&#x60;shipment_frozen&#x60;), when boxes are pre-allocated on the current packing list (&#x60;boxes_preallocated&#x60;), and for a document that cannot be rebuilt this way, such as a bill of lading (&#x60;not_restorable&#x60;; replace it instead). Restoring a document that is already current changes nothing. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.restored&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> restoreDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return restoreDocumentWithHttpInfo(id, requestBody, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Restore a replaced version of a document
   * Use this when the user asks to go back to an earlier packing list or invoice (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;superseded&#x60;). It becomes the current document again, the version that replaced it becomes the older one, and the data imported from that newer version (a packing list&#39;s pallets and boxes, an invoice&#39;s lines) is deleted and replaced by what the restored version says. Refused with a 400 when the shipment has arrived (&#x60;shipment_frozen&#x60;), when boxes are pre-allocated on the current packing list (&#x60;boxes_preallocated&#x60;), and for a document that cannot be rebuilt this way, such as a bill of lading (&#x60;not_restorable&#x60;; replace it instead). Restoring a document that is already current changes nothing. Any member who is not a viewer. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.restored&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param requestBody  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> restoreDocumentWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = restoreDocumentRequestBuilder(id, requestBody, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("restoreDocument", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Document>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Document responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Document>() {});
        

        return new ApiResponse<Document>(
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

  private HttpRequest.Builder restoreDocumentRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull Map<String, Object> requestBody, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling restoreDocument");
    }
    // verify the required parameter 'requestBody' is set
    if (requestBody == null) {
      throw new ApiException(400, "Missing the required parameter 'requestBody' when calling restoreDocument");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/restoration"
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


  public static final class APIRestoreDocumentRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
    @jakarta.annotation.Nonnull
    private Map<String, Object> requestBody; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRestoreDocumentRequest(Builder builder) {
      this.id = builder.id;
      this.requestBody = builder.requestBody;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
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
      private String id;
      private Map<String, Object> requestBody;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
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
      public APIRestoreDocumentRequest build() {
        return new APIRestoreDocumentRequest(this);
      }
    }
  }

  /**
   * File a document or hold it as reference material
   * Use this to file a document Trackberry held out of the shipment&#39;s paperwork (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;reference_only&#x60;), or to set one aside that is not part of the shipment. Holding a document back also removes the free-time notice it produced, and filing it again does not bring that notice back. Any member who is not a viewer. Saying what is already true changes and audits nothing. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.relevance_changed&#x60;, made through the API.
   * @param apiRequest {@link APISetDocumentRelevanceRequest}
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document setDocumentRelevance(APISetDocumentRelevanceRequest apiRequest) throws ApiException {
    return setDocumentRelevance(apiRequest, null);
  }

  /**
   * File a document or hold it as reference material
   * Use this to file a document Trackberry held out of the shipment&#39;s paperwork (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;reference_only&#x60;), or to set one aside that is not part of the shipment. Holding a document back also removes the free-time notice it produced, and filing it again does not bring that notice back. Any member who is not a viewer. Saying what is already true changes and audits nothing. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.relevance_changed&#x60;, made through the API.
   * @param apiRequest {@link APISetDocumentRelevanceRequest}
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document setDocumentRelevance(APISetDocumentRelevanceRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    SetDocumentRelevanceRequest setDocumentRelevanceRequest = apiRequest.setDocumentRelevanceRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return setDocumentRelevance(id, setDocumentRelevanceRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * File a document or hold it as reference material
   * Use this to file a document Trackberry held out of the shipment&#39;s paperwork (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;reference_only&#x60;), or to set one aside that is not part of the shipment. Holding a document back also removes the free-time notice it produced, and filing it again does not bring that notice back. Any member who is not a viewer. Saying what is already true changes and audits nothing. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.relevance_changed&#x60;, made through the API.
   * @param apiRequest {@link APISetDocumentRelevanceRequest}
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> setDocumentRelevanceWithHttpInfo(APISetDocumentRelevanceRequest apiRequest) throws ApiException {
    return setDocumentRelevanceWithHttpInfo(apiRequest, null);
  }

  /**
   * File a document or hold it as reference material
   * Use this to file a document Trackberry held out of the shipment&#39;s paperwork (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;reference_only&#x60;), or to set one aside that is not part of the shipment. Holding a document back also removes the free-time notice it produced, and filing it again does not bring that notice back. Any member who is not a viewer. Saying what is already true changes and audits nothing. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.relevance_changed&#x60;, made through the API.
   * @param apiRequest {@link APISetDocumentRelevanceRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> setDocumentRelevanceWithHttpInfo(APISetDocumentRelevanceRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    SetDocumentRelevanceRequest setDocumentRelevanceRequest = apiRequest.setDocumentRelevanceRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return setDocumentRelevanceWithHttpInfo(id, setDocumentRelevanceRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * File a document or hold it as reference material
   * Use this to file a document Trackberry held out of the shipment&#39;s paperwork (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;reference_only&#x60;), or to set one aside that is not part of the shipment. Holding a document back also removes the free-time notice it produced, and filing it again does not bring that notice back. Any member who is not a viewer. Saying what is already true changes and audits nothing. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.relevance_changed&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param setDocumentRelevanceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document setDocumentRelevance(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SetDocumentRelevanceRequest setDocumentRelevanceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return setDocumentRelevance(id, setDocumentRelevanceRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * File a document or hold it as reference material
   * Use this to file a document Trackberry held out of the shipment&#39;s paperwork (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;reference_only&#x60;), or to set one aside that is not part of the shipment. Holding a document back also removes the free-time notice it produced, and filing it again does not bring that notice back. Any member who is not a viewer. Saying what is already true changes and audits nothing. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.relevance_changed&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param setDocumentRelevanceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document setDocumentRelevance(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SetDocumentRelevanceRequest setDocumentRelevanceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Document> localVarResponse = setDocumentRelevanceWithHttpInfo(id, setDocumentRelevanceRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * File a document or hold it as reference material
   * Use this to file a document Trackberry held out of the shipment&#39;s paperwork (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;reference_only&#x60;), or to set one aside that is not part of the shipment. Holding a document back also removes the free-time notice it produced, and filing it again does not bring that notice back. Any member who is not a viewer. Saying what is already true changes and audits nothing. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.relevance_changed&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param setDocumentRelevanceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> setDocumentRelevanceWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SetDocumentRelevanceRequest setDocumentRelevanceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return setDocumentRelevanceWithHttpInfo(id, setDocumentRelevanceRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * File a document or hold it as reference material
   * Use this to file a document Trackberry held out of the shipment&#39;s paperwork (find it with &#x60;list_shipment_documents&#x60; and &#x60;view&#x3D;reference_only&#x60;), or to set one aside that is not part of the shipment. Holding a document back also removes the free-time notice it produced, and filing it again does not bring that notice back. Any member who is not a viewer. Saying what is already true changes and audits nothing. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;document.relevance_changed&#x60;, made through the API.
   * @param id The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
   * @param setDocumentRelevanceRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> setDocumentRelevanceWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SetDocumentRelevanceRequest setDocumentRelevanceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = setDocumentRelevanceRequestBuilder(id, setDocumentRelevanceRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("setDocumentRelevance", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Document>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Document responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Document>() {});
        

        return new ApiResponse<Document>(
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

  private HttpRequest.Builder setDocumentRelevanceRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull SetDocumentRelevanceRequest setDocumentRelevanceRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling setDocumentRelevance");
    }
    // verify the required parameter 'setDocumentRelevanceRequest' is set
    if (setDocumentRelevanceRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'setDocumentRelevanceRequest' when calling setDocumentRelevance");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents/{id}/relevance"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(setDocumentRelevanceRequest);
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


  public static final class APISetDocumentRelevanceRequest {
    @jakarta.annotation.Nonnull
    private String id; // The document id (&#x60;doc_&#x60; prefix). Unlike the read endpoints, the document actions also find a replaced or reference-only document. An id from another organization or with another prefix is a 404. (required)
    @jakarta.annotation.Nonnull
    private SetDocumentRelevanceRequest setDocumentRelevanceRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APISetDocumentRelevanceRequest(Builder builder) {
      this.id = builder.id;
      this.setDocumentRelevanceRequest = builder.setDocumentRelevanceRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public SetDocumentRelevanceRequest setDocumentRelevanceRequest() {
      return setDocumentRelevanceRequest;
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
      private SetDocumentRelevanceRequest setDocumentRelevanceRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder setDocumentRelevanceRequest(@jakarta.annotation.Nonnull SetDocumentRelevanceRequest setDocumentRelevanceRequest) {
        this.setDocumentRelevanceRequest = setDocumentRelevanceRequest;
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
      public APISetDocumentRelevanceRequest build() {
        return new APISetDocumentRelevanceRequest(this);
      }
    }
  }

  /**
   * Upload a document for extraction
   * Use this to have Trackberry read a loading sheet, packing list, invoice or bill of lading and turn it into structured data, whether or not the shipment is tracked with Trackberry. Send the file as &#x60;multipart/form-data&#x60;. Give &#x60;shipment_id&#x60; to file it on a shipment you already have, or &#x60;container_number&#x60; to file it on the live shipment carrying that container; with neither, or with a container no live shipment carries, a new draft shipment is made for it and is not tracked. The answer is the document with &#x60;parse_status: pending&#x60;: the file is virus-scanned, then classified and extracted within a few minutes. Poll &#x60;get_document&#x60; until &#x60;data_available&#x60; is true, then read &#x60;get_document_data&#x60;, or subscribe to the &#x60;document.processed&#x60; webhook. Data goes to your ERP only after the same review as any other document. Needs the &#x60;write&#x60; scope. Send an &#x60;Idempotency-Key&#x60; header so a retry after a timeout returns the first document (200) instead of making a second one; uploading the same file to the same shipment again also returns the first document. A new shipment is refused with &#x60;billing_blocked&#x60; (403) when the organization&#39;s billing does not allow one. Recorded in the audit log as made through the API. Limited to 120 uploads an hour per token.
   * @param apiRequest {@link APIUploadDocumentRequest}
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document uploadDocument(APIUploadDocumentRequest apiRequest) throws ApiException {
    return uploadDocument(apiRequest, null);
  }

  /**
   * Upload a document for extraction
   * Use this to have Trackberry read a loading sheet, packing list, invoice or bill of lading and turn it into structured data, whether or not the shipment is tracked with Trackberry. Send the file as &#x60;multipart/form-data&#x60;. Give &#x60;shipment_id&#x60; to file it on a shipment you already have, or &#x60;container_number&#x60; to file it on the live shipment carrying that container; with neither, or with a container no live shipment carries, a new draft shipment is made for it and is not tracked. The answer is the document with &#x60;parse_status: pending&#x60;: the file is virus-scanned, then classified and extracted within a few minutes. Poll &#x60;get_document&#x60; until &#x60;data_available&#x60; is true, then read &#x60;get_document_data&#x60;, or subscribe to the &#x60;document.processed&#x60; webhook. Data goes to your ERP only after the same review as any other document. Needs the &#x60;write&#x60; scope. Send an &#x60;Idempotency-Key&#x60; header so a retry after a timeout returns the first document (200) instead of making a second one; uploading the same file to the same shipment again also returns the first document. A new shipment is refused with &#x60;billing_blocked&#x60; (403) when the organization&#39;s billing does not allow one. Recorded in the audit log as made through the API. Limited to 120 uploads an hour per token.
   * @param apiRequest {@link APIUploadDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document uploadDocument(APIUploadDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    File _file = apiRequest._file();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    @jakarta.annotation.Nullable
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nullable
    String containerNumber = apiRequest.containerNumber();
    return uploadDocument(_file, trackberryVersion, idempotencyKey, shipmentId, containerNumber, headers);
  }

  /**
   * Upload a document for extraction
   * Use this to have Trackberry read a loading sheet, packing list, invoice or bill of lading and turn it into structured data, whether or not the shipment is tracked with Trackberry. Send the file as &#x60;multipart/form-data&#x60;. Give &#x60;shipment_id&#x60; to file it on a shipment you already have, or &#x60;container_number&#x60; to file it on the live shipment carrying that container; with neither, or with a container no live shipment carries, a new draft shipment is made for it and is not tracked. The answer is the document with &#x60;parse_status: pending&#x60;: the file is virus-scanned, then classified and extracted within a few minutes. Poll &#x60;get_document&#x60; until &#x60;data_available&#x60; is true, then read &#x60;get_document_data&#x60;, or subscribe to the &#x60;document.processed&#x60; webhook. Data goes to your ERP only after the same review as any other document. Needs the &#x60;write&#x60; scope. Send an &#x60;Idempotency-Key&#x60; header so a retry after a timeout returns the first document (200) instead of making a second one; uploading the same file to the same shipment again also returns the first document. A new shipment is refused with &#x60;billing_blocked&#x60; (403) when the organization&#39;s billing does not allow one. Recorded in the audit log as made through the API. Limited to 120 uploads an hour per token.
   * @param apiRequest {@link APIUploadDocumentRequest}
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> uploadDocumentWithHttpInfo(APIUploadDocumentRequest apiRequest) throws ApiException {
    return uploadDocumentWithHttpInfo(apiRequest, null);
  }

  /**
   * Upload a document for extraction
   * Use this to have Trackberry read a loading sheet, packing list, invoice or bill of lading and turn it into structured data, whether or not the shipment is tracked with Trackberry. Send the file as &#x60;multipart/form-data&#x60;. Give &#x60;shipment_id&#x60; to file it on a shipment you already have, or &#x60;container_number&#x60; to file it on the live shipment carrying that container; with neither, or with a container no live shipment carries, a new draft shipment is made for it and is not tracked. The answer is the document with &#x60;parse_status: pending&#x60;: the file is virus-scanned, then classified and extracted within a few minutes. Poll &#x60;get_document&#x60; until &#x60;data_available&#x60; is true, then read &#x60;get_document_data&#x60;, or subscribe to the &#x60;document.processed&#x60; webhook. Data goes to your ERP only after the same review as any other document. Needs the &#x60;write&#x60; scope. Send an &#x60;Idempotency-Key&#x60; header so a retry after a timeout returns the first document (200) instead of making a second one; uploading the same file to the same shipment again also returns the first document. A new shipment is refused with &#x60;billing_blocked&#x60; (403) when the organization&#39;s billing does not allow one. Recorded in the audit log as made through the API. Limited to 120 uploads an hour per token.
   * @param apiRequest {@link APIUploadDocumentRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> uploadDocumentWithHttpInfo(APIUploadDocumentRequest apiRequest, Map<String, String> headers) throws ApiException {
    File _file = apiRequest._file();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    String shipmentId = apiRequest.shipmentId();
    String containerNumber = apiRequest.containerNumber();
    return uploadDocumentWithHttpInfo(_file, trackberryVersion, idempotencyKey, shipmentId, containerNumber, headers);
  }

  /**
   * Upload a document for extraction
   * Use this to have Trackberry read a loading sheet, packing list, invoice or bill of lading and turn it into structured data, whether or not the shipment is tracked with Trackberry. Send the file as &#x60;multipart/form-data&#x60;. Give &#x60;shipment_id&#x60; to file it on a shipment you already have, or &#x60;container_number&#x60; to file it on the live shipment carrying that container; with neither, or with a container no live shipment carries, a new draft shipment is made for it and is not tracked. The answer is the document with &#x60;parse_status: pending&#x60;: the file is virus-scanned, then classified and extracted within a few minutes. Poll &#x60;get_document&#x60; until &#x60;data_available&#x60; is true, then read &#x60;get_document_data&#x60;, or subscribe to the &#x60;document.processed&#x60; webhook. Data goes to your ERP only after the same review as any other document. Needs the &#x60;write&#x60; scope. Send an &#x60;Idempotency-Key&#x60; header so a retry after a timeout returns the first document (200) instead of making a second one; uploading the same file to the same shipment again also returns the first document. A new shipment is refused with &#x60;billing_blocked&#x60; (403) when the organization&#39;s billing does not allow one. Recorded in the audit log as made through the API. Limited to 120 uploads an hour per token.
   * @param _file The document: PDF (digital or scanned), JPEG, PNG or TIFF image, Excel (.xlsx, .xls) or CSV, at most 50 MB. The type is read from the file&#39;s contents, not from its name. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per upload, such as a UUID or your own line id, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same file and target returns the first document; with a different file or target it is a 400 with code &#x60;idempotency_key_reused&#x60;. (optional)
   * @param shipmentId A shipment of this organization to file the document on. Not with &#x60;container_number&#x60;. (optional)
   * @param containerNumber An ISO 6346 container number. The document goes on the live, unarchived shipment carrying it, or on a new untracked shipment with that reference when none does; two live shipments carrying it is a 400 with code &#x60;ambiguous_container&#x60;. Not with &#x60;shipment_id&#x60;. (optional)
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document uploadDocument(@jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String containerNumber) throws ApiException {
    return uploadDocument(_file, trackberryVersion, idempotencyKey, shipmentId, containerNumber, null);
  }

  /**
   * Upload a document for extraction
   * Use this to have Trackberry read a loading sheet, packing list, invoice or bill of lading and turn it into structured data, whether or not the shipment is tracked with Trackberry. Send the file as &#x60;multipart/form-data&#x60;. Give &#x60;shipment_id&#x60; to file it on a shipment you already have, or &#x60;container_number&#x60; to file it on the live shipment carrying that container; with neither, or with a container no live shipment carries, a new draft shipment is made for it and is not tracked. The answer is the document with &#x60;parse_status: pending&#x60;: the file is virus-scanned, then classified and extracted within a few minutes. Poll &#x60;get_document&#x60; until &#x60;data_available&#x60; is true, then read &#x60;get_document_data&#x60;, or subscribe to the &#x60;document.processed&#x60; webhook. Data goes to your ERP only after the same review as any other document. Needs the &#x60;write&#x60; scope. Send an &#x60;Idempotency-Key&#x60; header so a retry after a timeout returns the first document (200) instead of making a second one; uploading the same file to the same shipment again also returns the first document. A new shipment is refused with &#x60;billing_blocked&#x60; (403) when the organization&#39;s billing does not allow one. Recorded in the audit log as made through the API. Limited to 120 uploads an hour per token.
   * @param _file The document: PDF (digital or scanned), JPEG, PNG or TIFF image, Excel (.xlsx, .xls) or CSV, at most 50 MB. The type is read from the file&#39;s contents, not from its name. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per upload, such as a UUID or your own line id, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same file and target returns the first document; with a different file or target it is a 400 with code &#x60;idempotency_key_reused&#x60;. (optional)
   * @param shipmentId A shipment of this organization to file the document on. Not with &#x60;container_number&#x60;. (optional)
   * @param containerNumber An ISO 6346 container number. The document goes on the live, unarchived shipment carrying it, or on a new untracked shipment with that reference when none does; two live shipments carrying it is a 400 with code &#x60;ambiguous_container&#x60;. Not with &#x60;shipment_id&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Document
   * @throws ApiException if fails to make API call
   */
  public Document uploadDocument(@jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String containerNumber, Map<String, String> headers) throws ApiException {
    ApiResponse<Document> localVarResponse = uploadDocumentWithHttpInfo(_file, trackberryVersion, idempotencyKey, shipmentId, containerNumber, headers);
    return localVarResponse.getData();
  }

  /**
   * Upload a document for extraction
   * Use this to have Trackberry read a loading sheet, packing list, invoice or bill of lading and turn it into structured data, whether or not the shipment is tracked with Trackberry. Send the file as &#x60;multipart/form-data&#x60;. Give &#x60;shipment_id&#x60; to file it on a shipment you already have, or &#x60;container_number&#x60; to file it on the live shipment carrying that container; with neither, or with a container no live shipment carries, a new draft shipment is made for it and is not tracked. The answer is the document with &#x60;parse_status: pending&#x60;: the file is virus-scanned, then classified and extracted within a few minutes. Poll &#x60;get_document&#x60; until &#x60;data_available&#x60; is true, then read &#x60;get_document_data&#x60;, or subscribe to the &#x60;document.processed&#x60; webhook. Data goes to your ERP only after the same review as any other document. Needs the &#x60;write&#x60; scope. Send an &#x60;Idempotency-Key&#x60; header so a retry after a timeout returns the first document (200) instead of making a second one; uploading the same file to the same shipment again also returns the first document. A new shipment is refused with &#x60;billing_blocked&#x60; (403) when the organization&#39;s billing does not allow one. Recorded in the audit log as made through the API. Limited to 120 uploads an hour per token.
   * @param _file The document: PDF (digital or scanned), JPEG, PNG or TIFF image, Excel (.xlsx, .xls) or CSV, at most 50 MB. The type is read from the file&#39;s contents, not from its name. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per upload, such as a UUID or your own line id, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same file and target returns the first document; with a different file or target it is a 400 with code &#x60;idempotency_key_reused&#x60;. (optional)
   * @param shipmentId A shipment of this organization to file the document on. Not with &#x60;container_number&#x60;. (optional)
   * @param containerNumber An ISO 6346 container number. The document goes on the live, unarchived shipment carrying it, or on a new untracked shipment with that reference when none does; two live shipments carrying it is a 400 with code &#x60;ambiguous_container&#x60;. Not with &#x60;shipment_id&#x60;. (optional)
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> uploadDocumentWithHttpInfo(@jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String containerNumber) throws ApiException {
    return uploadDocumentWithHttpInfo(_file, trackberryVersion, idempotencyKey, shipmentId, containerNumber, null);
  }

  /**
   * Upload a document for extraction
   * Use this to have Trackberry read a loading sheet, packing list, invoice or bill of lading and turn it into structured data, whether or not the shipment is tracked with Trackberry. Send the file as &#x60;multipart/form-data&#x60;. Give &#x60;shipment_id&#x60; to file it on a shipment you already have, or &#x60;container_number&#x60; to file it on the live shipment carrying that container; with neither, or with a container no live shipment carries, a new draft shipment is made for it and is not tracked. The answer is the document with &#x60;parse_status: pending&#x60;: the file is virus-scanned, then classified and extracted within a few minutes. Poll &#x60;get_document&#x60; until &#x60;data_available&#x60; is true, then read &#x60;get_document_data&#x60;, or subscribe to the &#x60;document.processed&#x60; webhook. Data goes to your ERP only after the same review as any other document. Needs the &#x60;write&#x60; scope. Send an &#x60;Idempotency-Key&#x60; header so a retry after a timeout returns the first document (200) instead of making a second one; uploading the same file to the same shipment again also returns the first document. A new shipment is refused with &#x60;billing_blocked&#x60; (403) when the organization&#39;s billing does not allow one. Recorded in the audit log as made through the API. Limited to 120 uploads an hour per token.
   * @param _file The document: PDF (digital or scanned), JPEG, PNG or TIFF image, Excel (.xlsx, .xls) or CSV, at most 50 MB. The type is read from the file&#39;s contents, not from its name. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey A value you generate per upload, such as a UUID or your own line id, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same file and target returns the first document; with a different file or target it is a 400 with code &#x60;idempotency_key_reused&#x60;. (optional)
   * @param shipmentId A shipment of this organization to file the document on. Not with &#x60;container_number&#x60;. (optional)
   * @param containerNumber An ISO 6346 container number. The document goes on the live, unarchived shipment carrying it, or on a new untracked shipment with that reference when none does; two live shipments carrying it is a 400 with code &#x60;ambiguous_container&#x60;. Not with &#x60;shipment_id&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Document&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Document> uploadDocumentWithHttpInfo(@jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String containerNumber, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = uploadDocumentRequestBuilder(_file, trackberryVersion, idempotencyKey, shipmentId, containerNumber, headers);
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
          throw getApiException("uploadDocument", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Document>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Document responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Document>() {});
        

        return new ApiResponse<Document>(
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

  private HttpRequest.Builder uploadDocumentRequestBuilder(@jakarta.annotation.Nonnull File _file, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, @jakarta.annotation.Nullable String shipmentId, @jakarta.annotation.Nullable String containerNumber, Map<String, String> headers) throws ApiException {
    // verify the required parameter '_file' is set
    if (_file == null) {
      throw new ApiException(400, "Missing the required parameter '_file' when calling uploadDocument");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/documents";

    localVarRequestBuilder.uri(URI.create(memberVarBaseUri + localVarPath));

    if (trackberryVersion != null) {
      localVarRequestBuilder.header("Trackberry-Version", trackberryVersion.toString());
    }
    if (idempotencyKey != null) {
      localVarRequestBuilder.header("Idempotency-Key", idempotencyKey.toString());
    }
    localVarRequestBuilder.header("Accept", "application/json");

    MultipartEntityBuilder multiPartBuilder = MultipartEntityBuilder.create();
    boolean hasFiles = false;
    multiPartBuilder.addBinaryBody("file", _file);
    hasFiles = true;
    if (shipmentId != null) {
        multiPartBuilder.addTextBody("shipment_id", shipmentId.toString());
    }
    if (containerNumber != null) {
        multiPartBuilder.addTextBody("container_number", containerNumber.toString());
    }
    HttpEntity entity = multiPartBuilder.build();
    HttpRequest.BodyPublisher formDataPublisher;
    if (hasFiles) {
        Pipe pipe;
        try {
            pipe = Pipe.open();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        new Thread(() -> {
            try (OutputStream outputStream = Channels.newOutputStream(pipe.sink())) {
                entity.writeTo(outputStream);
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();
        formDataPublisher = HttpRequest.BodyPublishers.ofInputStream(() -> Channels.newInputStream(pipe.source()));
    } else {
        ByteArrayOutputStream formOutputStream = new ByteArrayOutputStream();
        try {
            entity.writeTo(formOutputStream);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        byte[] formBytes = formOutputStream.toByteArray();
        formDataPublisher = HttpRequest.BodyPublishers
            .ofInputStream(() -> new ByteArrayInputStream(formBytes));
    }
    localVarRequestBuilder
        .header("Content-Type", entity.getContentType().getValue())
        .method("POST", formDataPublisher);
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


  public static final class APIUploadDocumentRequest {
    @jakarta.annotation.Nonnull
    private File _file; // The document: PDF (digital or scanned), JPEG, PNG or TIFF image, Excel (.xlsx, .xls) or CSV, at most 50 MB. The type is read from the file&#39;s contents, not from its name. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // A value you generate per upload, such as a UUID or your own line id, 1 to 255 printable ASCII characters. Repeating it within 24 hours with the same file and target returns the first document; with a different file or target it is a 400 with code &#x60;idempotency_key_reused&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String shipmentId; // A shipment of this organization to file the document on. Not with &#x60;container_number&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String containerNumber; // An ISO 6346 container number. The document goes on the live, unarchived shipment carrying it, or on a new untracked shipment with that reference when none does; two live shipments carrying it is a 400 with code &#x60;ambiguous_container&#x60;. Not with &#x60;shipment_id&#x60;. (optional)

    private APIUploadDocumentRequest(Builder builder) {
      this._file = builder._file;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
      this.shipmentId = builder.shipmentId;
      this.containerNumber = builder.containerNumber;
    }
    @jakarta.annotation.Nonnull
    public File _file() {
      return _file;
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
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nullable
    public String containerNumber() {
      return containerNumber;
    }
    public static Builder newBuilder() {
      return new Builder();
    }

    public static class Builder {
      private File _file;
      private String trackberryVersion;
      private String idempotencyKey;
      private String shipmentId;
      private String containerNumber;

      public Builder _file(@jakarta.annotation.Nonnull File _file) {
        this._file = _file;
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
      public Builder shipmentId(@jakarta.annotation.Nullable String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder containerNumber(@jakarta.annotation.Nullable String containerNumber) {
        this.containerNumber = containerNumber;
        return this;
      }
      public APIUploadDocumentRequest build() {
        return new APIUploadDocumentRequest(this);
      }
    }
  }

}
