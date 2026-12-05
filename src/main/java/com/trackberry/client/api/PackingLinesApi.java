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

import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.Error;
import com.trackberry.client.model.MapPackingLineArticleRequest;
import com.trackberry.client.model.PackingLineValues;
import com.trackberry.client.model.SetPackingLineValuesRequest;
import com.trackberry.client.model.SetShipmentGgnRequest;
import com.trackberry.client.model.ShipmentGgn;
import com.trackberry.client.model.UpdatePackingLine200Response;
import com.trackberry.client.model.UpdatePackingLineRequest;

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
public class PackingLinesApi {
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

  public PackingLinesApi() {
    this(Configuration.getDefaultApiClient());
  }

  public PackingLinesApi(ApiClient apiClient) {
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
   * Say which ERP article a pallet line is
   * Use this when a line of &#x60;get_erp_consignment&#x60; has a null &#x60;article_code&#x60;, or the wrong one, and the user says which product it is. Trackberry remembers it for every line with the same produce, variety, calibre, pack format, origin country and organic status, on this shipment and on later ones, so a kind of line is mapped once. The origin is the shipment&#39;s: a line mapped while its shipment has no origin country is not the same line once the origin is known, and the other way round, so map it again then. What a person maps wins over what the catalogue&#39;s attributes say. &#x60;product_id&#x60; is a product of the catalogue that has a sub-article number (a 400 &#x60;not_a_sub_article&#x60; otherwise) and is not discontinued (a 400 &#x60;product_discontinued&#x60;); find it with &#x60;list_products&#x60;. A line that names no produce cannot be remembered (a 400 &#x60;line_not_mappable&#x60;). A product whose produce is not the line&#39;s (a grape product for a pear line) is refused with a 400 &#x60;produce_mismatch&#x60;, since it would be remembered for every such line; send &#x60;force: true&#x60; when it is meant. So is an organic-only product for a conventional line, or a conventional-only one for an organic line, with a 400 &#x60;organic_mismatch&#x60;. While the organization takes its ERP article codes from invoice lines, a mapping would show nowhere, so it is refused with a 400 &#x60;catalogue_not_article_source&#x60;: an admin switches the source to the product catalogue in Settings first. Mapping a line to the product it is already mapped to changes nothing, and mapping it to another replaces the first. The answer is the shipment&#39;s consignment as it is now. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.saved&#x60;, made through the API.
   * @param apiRequest {@link APIMapPackingLineArticleRequest}
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment mapPackingLineArticle(APIMapPackingLineArticleRequest apiRequest) throws ApiException {
    return mapPackingLineArticle(apiRequest, null);
  }

  /**
   * Say which ERP article a pallet line is
   * Use this when a line of &#x60;get_erp_consignment&#x60; has a null &#x60;article_code&#x60;, or the wrong one, and the user says which product it is. Trackberry remembers it for every line with the same produce, variety, calibre, pack format, origin country and organic status, on this shipment and on later ones, so a kind of line is mapped once. The origin is the shipment&#39;s: a line mapped while its shipment has no origin country is not the same line once the origin is known, and the other way round, so map it again then. What a person maps wins over what the catalogue&#39;s attributes say. &#x60;product_id&#x60; is a product of the catalogue that has a sub-article number (a 400 &#x60;not_a_sub_article&#x60; otherwise) and is not discontinued (a 400 &#x60;product_discontinued&#x60;); find it with &#x60;list_products&#x60;. A line that names no produce cannot be remembered (a 400 &#x60;line_not_mappable&#x60;). A product whose produce is not the line&#39;s (a grape product for a pear line) is refused with a 400 &#x60;produce_mismatch&#x60;, since it would be remembered for every such line; send &#x60;force: true&#x60; when it is meant. So is an organic-only product for a conventional line, or a conventional-only one for an organic line, with a 400 &#x60;organic_mismatch&#x60;. While the organization takes its ERP article codes from invoice lines, a mapping would show nowhere, so it is refused with a 400 &#x60;catalogue_not_article_source&#x60;: an admin switches the source to the product catalogue in Settings first. Mapping a line to the product it is already mapped to changes nothing, and mapping it to another replaces the first. The answer is the shipment&#39;s consignment as it is now. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.saved&#x60;, made through the API.
   * @param apiRequest {@link APIMapPackingLineArticleRequest}
   * @param headers Optional headers to include in the request
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment mapPackingLineArticle(APIMapPackingLineArticleRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String packingLineId = apiRequest.packingLineId();
    @jakarta.annotation.Nonnull
    MapPackingLineArticleRequest mapPackingLineArticleRequest = apiRequest.mapPackingLineArticleRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return mapPackingLineArticle(packingLineId, mapPackingLineArticleRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Say which ERP article a pallet line is
   * Use this when a line of &#x60;get_erp_consignment&#x60; has a null &#x60;article_code&#x60;, or the wrong one, and the user says which product it is. Trackberry remembers it for every line with the same produce, variety, calibre, pack format, origin country and organic status, on this shipment and on later ones, so a kind of line is mapped once. The origin is the shipment&#39;s: a line mapped while its shipment has no origin country is not the same line once the origin is known, and the other way round, so map it again then. What a person maps wins over what the catalogue&#39;s attributes say. &#x60;product_id&#x60; is a product of the catalogue that has a sub-article number (a 400 &#x60;not_a_sub_article&#x60; otherwise) and is not discontinued (a 400 &#x60;product_discontinued&#x60;); find it with &#x60;list_products&#x60;. A line that names no produce cannot be remembered (a 400 &#x60;line_not_mappable&#x60;). A product whose produce is not the line&#39;s (a grape product for a pear line) is refused with a 400 &#x60;produce_mismatch&#x60;, since it would be remembered for every such line; send &#x60;force: true&#x60; when it is meant. So is an organic-only product for a conventional line, or a conventional-only one for an organic line, with a 400 &#x60;organic_mismatch&#x60;. While the organization takes its ERP article codes from invoice lines, a mapping would show nowhere, so it is refused with a 400 &#x60;catalogue_not_article_source&#x60;: an admin switches the source to the product catalogue in Settings first. Mapping a line to the product it is already mapped to changes nothing, and mapping it to another replaces the first. The answer is the shipment&#39;s consignment as it is now. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.saved&#x60;, made through the API.
   * @param apiRequest {@link APIMapPackingLineArticleRequest}
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> mapPackingLineArticleWithHttpInfo(APIMapPackingLineArticleRequest apiRequest) throws ApiException {
    return mapPackingLineArticleWithHttpInfo(apiRequest, null);
  }

  /**
   * Say which ERP article a pallet line is
   * Use this when a line of &#x60;get_erp_consignment&#x60; has a null &#x60;article_code&#x60;, or the wrong one, and the user says which product it is. Trackberry remembers it for every line with the same produce, variety, calibre, pack format, origin country and organic status, on this shipment and on later ones, so a kind of line is mapped once. The origin is the shipment&#39;s: a line mapped while its shipment has no origin country is not the same line once the origin is known, and the other way round, so map it again then. What a person maps wins over what the catalogue&#39;s attributes say. &#x60;product_id&#x60; is a product of the catalogue that has a sub-article number (a 400 &#x60;not_a_sub_article&#x60; otherwise) and is not discontinued (a 400 &#x60;product_discontinued&#x60;); find it with &#x60;list_products&#x60;. A line that names no produce cannot be remembered (a 400 &#x60;line_not_mappable&#x60;). A product whose produce is not the line&#39;s (a grape product for a pear line) is refused with a 400 &#x60;produce_mismatch&#x60;, since it would be remembered for every such line; send &#x60;force: true&#x60; when it is meant. So is an organic-only product for a conventional line, or a conventional-only one for an organic line, with a 400 &#x60;organic_mismatch&#x60;. While the organization takes its ERP article codes from invoice lines, a mapping would show nowhere, so it is refused with a 400 &#x60;catalogue_not_article_source&#x60;: an admin switches the source to the product catalogue in Settings first. Mapping a line to the product it is already mapped to changes nothing, and mapping it to another replaces the first. The answer is the shipment&#39;s consignment as it is now. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.saved&#x60;, made through the API.
   * @param apiRequest {@link APIMapPackingLineArticleRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> mapPackingLineArticleWithHttpInfo(APIMapPackingLineArticleRequest apiRequest, Map<String, String> headers) throws ApiException {
    String packingLineId = apiRequest.packingLineId();
    MapPackingLineArticleRequest mapPackingLineArticleRequest = apiRequest.mapPackingLineArticleRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return mapPackingLineArticleWithHttpInfo(packingLineId, mapPackingLineArticleRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Say which ERP article a pallet line is
   * Use this when a line of &#x60;get_erp_consignment&#x60; has a null &#x60;article_code&#x60;, or the wrong one, and the user says which product it is. Trackberry remembers it for every line with the same produce, variety, calibre, pack format, origin country and organic status, on this shipment and on later ones, so a kind of line is mapped once. The origin is the shipment&#39;s: a line mapped while its shipment has no origin country is not the same line once the origin is known, and the other way round, so map it again then. What a person maps wins over what the catalogue&#39;s attributes say. &#x60;product_id&#x60; is a product of the catalogue that has a sub-article number (a 400 &#x60;not_a_sub_article&#x60; otherwise) and is not discontinued (a 400 &#x60;product_discontinued&#x60;); find it with &#x60;list_products&#x60;. A line that names no produce cannot be remembered (a 400 &#x60;line_not_mappable&#x60;). A product whose produce is not the line&#39;s (a grape product for a pear line) is refused with a 400 &#x60;produce_mismatch&#x60;, since it would be remembered for every such line; send &#x60;force: true&#x60; when it is meant. So is an organic-only product for a conventional line, or a conventional-only one for an organic line, with a 400 &#x60;organic_mismatch&#x60;. While the organization takes its ERP article codes from invoice lines, a mapping would show nowhere, so it is refused with a 400 &#x60;catalogue_not_article_source&#x60;: an admin switches the source to the product catalogue in Settings first. Mapping a line to the product it is already mapped to changes nothing, and mapping it to another replaces the first. The answer is the shipment&#39;s consignment as it is now. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.saved&#x60;, made through the API.
   * @param packingLineId The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
   * @param mapPackingLineArticleRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment mapPackingLineArticle(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nonnull MapPackingLineArticleRequest mapPackingLineArticleRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return mapPackingLineArticle(packingLineId, mapPackingLineArticleRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Say which ERP article a pallet line is
   * Use this when a line of &#x60;get_erp_consignment&#x60; has a null &#x60;article_code&#x60;, or the wrong one, and the user says which product it is. Trackberry remembers it for every line with the same produce, variety, calibre, pack format, origin country and organic status, on this shipment and on later ones, so a kind of line is mapped once. The origin is the shipment&#39;s: a line mapped while its shipment has no origin country is not the same line once the origin is known, and the other way round, so map it again then. What a person maps wins over what the catalogue&#39;s attributes say. &#x60;product_id&#x60; is a product of the catalogue that has a sub-article number (a 400 &#x60;not_a_sub_article&#x60; otherwise) and is not discontinued (a 400 &#x60;product_discontinued&#x60;); find it with &#x60;list_products&#x60;. A line that names no produce cannot be remembered (a 400 &#x60;line_not_mappable&#x60;). A product whose produce is not the line&#39;s (a grape product for a pear line) is refused with a 400 &#x60;produce_mismatch&#x60;, since it would be remembered for every such line; send &#x60;force: true&#x60; when it is meant. So is an organic-only product for a conventional line, or a conventional-only one for an organic line, with a 400 &#x60;organic_mismatch&#x60;. While the organization takes its ERP article codes from invoice lines, a mapping would show nowhere, so it is refused with a 400 &#x60;catalogue_not_article_source&#x60;: an admin switches the source to the product catalogue in Settings first. Mapping a line to the product it is already mapped to changes nothing, and mapping it to another replaces the first. The answer is the shipment&#39;s consignment as it is now. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.saved&#x60;, made through the API.
   * @param packingLineId The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
   * @param mapPackingLineArticleRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment mapPackingLineArticle(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nonnull MapPackingLineArticleRequest mapPackingLineArticleRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpConsignment> localVarResponse = mapPackingLineArticleWithHttpInfo(packingLineId, mapPackingLineArticleRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Say which ERP article a pallet line is
   * Use this when a line of &#x60;get_erp_consignment&#x60; has a null &#x60;article_code&#x60;, or the wrong one, and the user says which product it is. Trackberry remembers it for every line with the same produce, variety, calibre, pack format, origin country and organic status, on this shipment and on later ones, so a kind of line is mapped once. The origin is the shipment&#39;s: a line mapped while its shipment has no origin country is not the same line once the origin is known, and the other way round, so map it again then. What a person maps wins over what the catalogue&#39;s attributes say. &#x60;product_id&#x60; is a product of the catalogue that has a sub-article number (a 400 &#x60;not_a_sub_article&#x60; otherwise) and is not discontinued (a 400 &#x60;product_discontinued&#x60;); find it with &#x60;list_products&#x60;. A line that names no produce cannot be remembered (a 400 &#x60;line_not_mappable&#x60;). A product whose produce is not the line&#39;s (a grape product for a pear line) is refused with a 400 &#x60;produce_mismatch&#x60;, since it would be remembered for every such line; send &#x60;force: true&#x60; when it is meant. So is an organic-only product for a conventional line, or a conventional-only one for an organic line, with a 400 &#x60;organic_mismatch&#x60;. While the organization takes its ERP article codes from invoice lines, a mapping would show nowhere, so it is refused with a 400 &#x60;catalogue_not_article_source&#x60;: an admin switches the source to the product catalogue in Settings first. Mapping a line to the product it is already mapped to changes nothing, and mapping it to another replaces the first. The answer is the shipment&#39;s consignment as it is now. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.saved&#x60;, made through the API.
   * @param packingLineId The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
   * @param mapPackingLineArticleRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> mapPackingLineArticleWithHttpInfo(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nonnull MapPackingLineArticleRequest mapPackingLineArticleRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return mapPackingLineArticleWithHttpInfo(packingLineId, mapPackingLineArticleRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Say which ERP article a pallet line is
   * Use this when a line of &#x60;get_erp_consignment&#x60; has a null &#x60;article_code&#x60;, or the wrong one, and the user says which product it is. Trackberry remembers it for every line with the same produce, variety, calibre, pack format, origin country and organic status, on this shipment and on later ones, so a kind of line is mapped once. The origin is the shipment&#39;s: a line mapped while its shipment has no origin country is not the same line once the origin is known, and the other way round, so map it again then. What a person maps wins over what the catalogue&#39;s attributes say. &#x60;product_id&#x60; is a product of the catalogue that has a sub-article number (a 400 &#x60;not_a_sub_article&#x60; otherwise) and is not discontinued (a 400 &#x60;product_discontinued&#x60;); find it with &#x60;list_products&#x60;. A line that names no produce cannot be remembered (a 400 &#x60;line_not_mappable&#x60;). A product whose produce is not the line&#39;s (a grape product for a pear line) is refused with a 400 &#x60;produce_mismatch&#x60;, since it would be remembered for every such line; send &#x60;force: true&#x60; when it is meant. So is an organic-only product for a conventional line, or a conventional-only one for an organic line, with a 400 &#x60;organic_mismatch&#x60;. While the organization takes its ERP article codes from invoice lines, a mapping would show nowhere, so it is refused with a 400 &#x60;catalogue_not_article_source&#x60;: an admin switches the source to the product catalogue in Settings first. Mapping a line to the product it is already mapped to changes nothing, and mapping it to another replaces the first. The answer is the shipment&#39;s consignment as it is now. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.saved&#x60;, made through the API.
   * @param packingLineId The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
   * @param mapPackingLineArticleRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> mapPackingLineArticleWithHttpInfo(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nonnull MapPackingLineArticleRequest mapPackingLineArticleRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = mapPackingLineArticleRequestBuilder(packingLineId, mapPackingLineArticleRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("mapPackingLineArticle", localVarResponse);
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

  private HttpRequest.Builder mapPackingLineArticleRequestBuilder(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nonnull MapPackingLineArticleRequest mapPackingLineArticleRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'packingLineId' is set
    if (packingLineId == null) {
      throw new ApiException(400, "Missing the required parameter 'packingLineId' when calling mapPackingLineArticle");
    }
    // verify the required parameter 'mapPackingLineArticleRequest' is set
    if (mapPackingLineArticleRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'mapPackingLineArticleRequest' when calling mapPackingLineArticle");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/packing_lines/{packing_line_id}/erp_article"
        .replace("{packing_line_id}", ApiClient.urlEncode(packingLineId.toString()));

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(mapPackingLineArticleRequest);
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


  public static final class APIMapPackingLineArticleRequest {
    @jakarta.annotation.Nonnull
    private String packingLineId; // The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private MapPackingLineArticleRequest mapPackingLineArticleRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIMapPackingLineArticleRequest(Builder builder) {
      this.packingLineId = builder.packingLineId;
      this.mapPackingLineArticleRequest = builder.mapPackingLineArticleRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String packingLineId() {
      return packingLineId;
    }
    @jakarta.annotation.Nonnull
    public MapPackingLineArticleRequest mapPackingLineArticleRequest() {
      return mapPackingLineArticleRequest;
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
      private String packingLineId;
      private MapPackingLineArticleRequest mapPackingLineArticleRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder packingLineId(@jakarta.annotation.Nonnull String packingLineId) {
        this.packingLineId = packingLineId;
        return this;
      }
      public Builder mapPackingLineArticleRequest(@jakarta.annotation.Nonnull MapPackingLineArticleRequest mapPackingLineArticleRequest) {
        this.mapPackingLineArticleRequest = mapPackingLineArticleRequest;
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
      public APIMapPackingLineArticleRequest build() {
        return new APIMapPackingLineArticleRequest(this);
      }
    }
  }

  /**
   * Set one field on several packing lines
   * Use this to put one value on many lines at once, for example a GGN on the pallets of one grower. Say which lines and what value first. Each line is corrected as &#x60;update_packing_line&#x60; does, so the value is kept when the list is read again. &#x60;field&#x60; is &#x60;ggn&#x60;, &#x60;label&#x60;, &#x60;comment&#x60; or &#x60;quality_category&#x60;; an empty &#x60;value&#x60; clears it, and a GGN must be 13 digits (400 &#x60;invalid_ggn&#x60;). A line that already has the value is left alone, so repeating the call changes nothing more. Every id must be a packing line of this shipment that the API shows; one that is not, or belongs to another organization, is a 404 and nothing changes. At most 500 ids. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.line_values_set&#x60;, made through the API.
   * @param apiRequest {@link APISetPackingLineValuesRequest}
   * @return PackingLineValues
   * @throws ApiException if fails to make API call
   */
  public PackingLineValues setPackingLineValues(APISetPackingLineValuesRequest apiRequest) throws ApiException {
    return setPackingLineValues(apiRequest, null);
  }

  /**
   * Set one field on several packing lines
   * Use this to put one value on many lines at once, for example a GGN on the pallets of one grower. Say which lines and what value first. Each line is corrected as &#x60;update_packing_line&#x60; does, so the value is kept when the list is read again. &#x60;field&#x60; is &#x60;ggn&#x60;, &#x60;label&#x60;, &#x60;comment&#x60; or &#x60;quality_category&#x60;; an empty &#x60;value&#x60; clears it, and a GGN must be 13 digits (400 &#x60;invalid_ggn&#x60;). A line that already has the value is left alone, so repeating the call changes nothing more. Every id must be a packing line of this shipment that the API shows; one that is not, or belongs to another organization, is a 404 and nothing changes. At most 500 ids. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.line_values_set&#x60;, made through the API.
   * @param apiRequest {@link APISetPackingLineValuesRequest}
   * @param headers Optional headers to include in the request
   * @return PackingLineValues
   * @throws ApiException if fails to make API call
   */
  public PackingLineValues setPackingLineValues(APISetPackingLineValuesRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    SetPackingLineValuesRequest setPackingLineValuesRequest = apiRequest.setPackingLineValuesRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return setPackingLineValues(shipmentId, setPackingLineValuesRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Set one field on several packing lines
   * Use this to put one value on many lines at once, for example a GGN on the pallets of one grower. Say which lines and what value first. Each line is corrected as &#x60;update_packing_line&#x60; does, so the value is kept when the list is read again. &#x60;field&#x60; is &#x60;ggn&#x60;, &#x60;label&#x60;, &#x60;comment&#x60; or &#x60;quality_category&#x60;; an empty &#x60;value&#x60; clears it, and a GGN must be 13 digits (400 &#x60;invalid_ggn&#x60;). A line that already has the value is left alone, so repeating the call changes nothing more. Every id must be a packing line of this shipment that the API shows; one that is not, or belongs to another organization, is a 404 and nothing changes. At most 500 ids. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.line_values_set&#x60;, made through the API.
   * @param apiRequest {@link APISetPackingLineValuesRequest}
   * @return ApiResponse&lt;PackingLineValues&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PackingLineValues> setPackingLineValuesWithHttpInfo(APISetPackingLineValuesRequest apiRequest) throws ApiException {
    return setPackingLineValuesWithHttpInfo(apiRequest, null);
  }

  /**
   * Set one field on several packing lines
   * Use this to put one value on many lines at once, for example a GGN on the pallets of one grower. Say which lines and what value first. Each line is corrected as &#x60;update_packing_line&#x60; does, so the value is kept when the list is read again. &#x60;field&#x60; is &#x60;ggn&#x60;, &#x60;label&#x60;, &#x60;comment&#x60; or &#x60;quality_category&#x60;; an empty &#x60;value&#x60; clears it, and a GGN must be 13 digits (400 &#x60;invalid_ggn&#x60;). A line that already has the value is left alone, so repeating the call changes nothing more. Every id must be a packing line of this shipment that the API shows; one that is not, or belongs to another organization, is a 404 and nothing changes. At most 500 ids. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.line_values_set&#x60;, made through the API.
   * @param apiRequest {@link APISetPackingLineValuesRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;PackingLineValues&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PackingLineValues> setPackingLineValuesWithHttpInfo(APISetPackingLineValuesRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    SetPackingLineValuesRequest setPackingLineValuesRequest = apiRequest.setPackingLineValuesRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return setPackingLineValuesWithHttpInfo(shipmentId, setPackingLineValuesRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Set one field on several packing lines
   * Use this to put one value on many lines at once, for example a GGN on the pallets of one grower. Say which lines and what value first. Each line is corrected as &#x60;update_packing_line&#x60; does, so the value is kept when the list is read again. &#x60;field&#x60; is &#x60;ggn&#x60;, &#x60;label&#x60;, &#x60;comment&#x60; or &#x60;quality_category&#x60;; an empty &#x60;value&#x60; clears it, and a GGN must be 13 digits (400 &#x60;invalid_ggn&#x60;). A line that already has the value is left alone, so repeating the call changes nothing more. Every id must be a packing line of this shipment that the API shows; one that is not, or belongs to another organization, is a 404 and nothing changes. At most 500 ids. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.line_values_set&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param setPackingLineValuesRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return PackingLineValues
   * @throws ApiException if fails to make API call
   */
  public PackingLineValues setPackingLineValues(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetPackingLineValuesRequest setPackingLineValuesRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return setPackingLineValues(shipmentId, setPackingLineValuesRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Set one field on several packing lines
   * Use this to put one value on many lines at once, for example a GGN on the pallets of one grower. Say which lines and what value first. Each line is corrected as &#x60;update_packing_line&#x60; does, so the value is kept when the list is read again. &#x60;field&#x60; is &#x60;ggn&#x60;, &#x60;label&#x60;, &#x60;comment&#x60; or &#x60;quality_category&#x60;; an empty &#x60;value&#x60; clears it, and a GGN must be 13 digits (400 &#x60;invalid_ggn&#x60;). A line that already has the value is left alone, so repeating the call changes nothing more. Every id must be a packing line of this shipment that the API shows; one that is not, or belongs to another organization, is a 404 and nothing changes. At most 500 ids. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.line_values_set&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param setPackingLineValuesRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return PackingLineValues
   * @throws ApiException if fails to make API call
   */
  public PackingLineValues setPackingLineValues(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetPackingLineValuesRequest setPackingLineValuesRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<PackingLineValues> localVarResponse = setPackingLineValuesWithHttpInfo(shipmentId, setPackingLineValuesRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Set one field on several packing lines
   * Use this to put one value on many lines at once, for example a GGN on the pallets of one grower. Say which lines and what value first. Each line is corrected as &#x60;update_packing_line&#x60; does, so the value is kept when the list is read again. &#x60;field&#x60; is &#x60;ggn&#x60;, &#x60;label&#x60;, &#x60;comment&#x60; or &#x60;quality_category&#x60;; an empty &#x60;value&#x60; clears it, and a GGN must be 13 digits (400 &#x60;invalid_ggn&#x60;). A line that already has the value is left alone, so repeating the call changes nothing more. Every id must be a packing line of this shipment that the API shows; one that is not, or belongs to another organization, is a 404 and nothing changes. At most 500 ids. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.line_values_set&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param setPackingLineValuesRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;PackingLineValues&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PackingLineValues> setPackingLineValuesWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetPackingLineValuesRequest setPackingLineValuesRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return setPackingLineValuesWithHttpInfo(shipmentId, setPackingLineValuesRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Set one field on several packing lines
   * Use this to put one value on many lines at once, for example a GGN on the pallets of one grower. Say which lines and what value first. Each line is corrected as &#x60;update_packing_line&#x60; does, so the value is kept when the list is read again. &#x60;field&#x60; is &#x60;ggn&#x60;, &#x60;label&#x60;, &#x60;comment&#x60; or &#x60;quality_category&#x60;; an empty &#x60;value&#x60; clears it, and a GGN must be 13 digits (400 &#x60;invalid_ggn&#x60;). A line that already has the value is left alone, so repeating the call changes nothing more. Every id must be a packing line of this shipment that the API shows; one that is not, or belongs to another organization, is a 404 and nothing changes. At most 500 ids. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.line_values_set&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param setPackingLineValuesRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;PackingLineValues&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<PackingLineValues> setPackingLineValuesWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetPackingLineValuesRequest setPackingLineValuesRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = setPackingLineValuesRequestBuilder(shipmentId, setPackingLineValuesRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("setPackingLineValues", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<PackingLineValues>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        PackingLineValues responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<PackingLineValues>() {});
        

        return new ApiResponse<PackingLineValues>(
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

  private HttpRequest.Builder setPackingLineValuesRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetPackingLineValuesRequest setPackingLineValuesRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling setPackingLineValues");
    }
    // verify the required parameter 'setPackingLineValuesRequest' is set
    if (setPackingLineValuesRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'setPackingLineValuesRequest' when calling setPackingLineValues");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/line_values"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(setPackingLineValuesRequest);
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


  public static final class APISetPackingLineValuesRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private SetPackingLineValuesRequest setPackingLineValuesRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APISetPackingLineValuesRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.setPackingLineValuesRequest = builder.setPackingLineValuesRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public SetPackingLineValuesRequest setPackingLineValuesRequest() {
      return setPackingLineValuesRequest;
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
      private SetPackingLineValuesRequest setPackingLineValuesRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder setPackingLineValuesRequest(@jakarta.annotation.Nonnull SetPackingLineValuesRequest setPackingLineValuesRequest) {
        this.setPackingLineValuesRequest = setPackingLineValuesRequest;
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
      public APISetPackingLineValuesRequest build() {
        return new APISetPackingLineValuesRequest(this);
      }
    }
  }

  /**
   * Set one GGN for a whole shipment
   * Use this to fix the missing-GGN check when the user gives the grower&#39;s GGN. It is stored on the shipment and written into every packing line that has none, now and after every later packing list is read; lines that already have a GGN keep theirs, so a load with several growers stays right. It replaces the GGN stored on the shipment (&#x60;previous_ggn&#x60; says what it was). The GGN must be 13 digits, spaces and dashes ignored (400 &#x60;invalid_ggn&#x60;). Setting the GGN the shipment already has, with no line left to fill, changes nothing (&#x60;filled_lines: 0&#x60;). Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.ggn_applied&#x60;, made through the API.
   * @param apiRequest {@link APISetShipmentGgnRequest}
   * @return ShipmentGgn
   * @throws ApiException if fails to make API call
   */
  public ShipmentGgn setShipmentGgn(APISetShipmentGgnRequest apiRequest) throws ApiException {
    return setShipmentGgn(apiRequest, null);
  }

  /**
   * Set one GGN for a whole shipment
   * Use this to fix the missing-GGN check when the user gives the grower&#39;s GGN. It is stored on the shipment and written into every packing line that has none, now and after every later packing list is read; lines that already have a GGN keep theirs, so a load with several growers stays right. It replaces the GGN stored on the shipment (&#x60;previous_ggn&#x60; says what it was). The GGN must be 13 digits, spaces and dashes ignored (400 &#x60;invalid_ggn&#x60;). Setting the GGN the shipment already has, with no line left to fill, changes nothing (&#x60;filled_lines: 0&#x60;). Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.ggn_applied&#x60;, made through the API.
   * @param apiRequest {@link APISetShipmentGgnRequest}
   * @param headers Optional headers to include in the request
   * @return ShipmentGgn
   * @throws ApiException if fails to make API call
   */
  public ShipmentGgn setShipmentGgn(APISetShipmentGgnRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String shipmentId = apiRequest.shipmentId();
    @jakarta.annotation.Nonnull
    SetShipmentGgnRequest setShipmentGgnRequest = apiRequest.setShipmentGgnRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return setShipmentGgn(shipmentId, setShipmentGgnRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Set one GGN for a whole shipment
   * Use this to fix the missing-GGN check when the user gives the grower&#39;s GGN. It is stored on the shipment and written into every packing line that has none, now and after every later packing list is read; lines that already have a GGN keep theirs, so a load with several growers stays right. It replaces the GGN stored on the shipment (&#x60;previous_ggn&#x60; says what it was). The GGN must be 13 digits, spaces and dashes ignored (400 &#x60;invalid_ggn&#x60;). Setting the GGN the shipment already has, with no line left to fill, changes nothing (&#x60;filled_lines: 0&#x60;). Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.ggn_applied&#x60;, made through the API.
   * @param apiRequest {@link APISetShipmentGgnRequest}
   * @return ApiResponse&lt;ShipmentGgn&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentGgn> setShipmentGgnWithHttpInfo(APISetShipmentGgnRequest apiRequest) throws ApiException {
    return setShipmentGgnWithHttpInfo(apiRequest, null);
  }

  /**
   * Set one GGN for a whole shipment
   * Use this to fix the missing-GGN check when the user gives the grower&#39;s GGN. It is stored on the shipment and written into every packing line that has none, now and after every later packing list is read; lines that already have a GGN keep theirs, so a load with several growers stays right. It replaces the GGN stored on the shipment (&#x60;previous_ggn&#x60; says what it was). The GGN must be 13 digits, spaces and dashes ignored (400 &#x60;invalid_ggn&#x60;). Setting the GGN the shipment already has, with no line left to fill, changes nothing (&#x60;filled_lines: 0&#x60;). Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.ggn_applied&#x60;, made through the API.
   * @param apiRequest {@link APISetShipmentGgnRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentGgn&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentGgn> setShipmentGgnWithHttpInfo(APISetShipmentGgnRequest apiRequest, Map<String, String> headers) throws ApiException {
    String shipmentId = apiRequest.shipmentId();
    SetShipmentGgnRequest setShipmentGgnRequest = apiRequest.setShipmentGgnRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return setShipmentGgnWithHttpInfo(shipmentId, setShipmentGgnRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Set one GGN for a whole shipment
   * Use this to fix the missing-GGN check when the user gives the grower&#39;s GGN. It is stored on the shipment and written into every packing line that has none, now and after every later packing list is read; lines that already have a GGN keep theirs, so a load with several growers stays right. It replaces the GGN stored on the shipment (&#x60;previous_ggn&#x60; says what it was). The GGN must be 13 digits, spaces and dashes ignored (400 &#x60;invalid_ggn&#x60;). Setting the GGN the shipment already has, with no line left to fill, changes nothing (&#x60;filled_lines: 0&#x60;). Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.ggn_applied&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param setShipmentGgnRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ShipmentGgn
   * @throws ApiException if fails to make API call
   */
  public ShipmentGgn setShipmentGgn(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetShipmentGgnRequest setShipmentGgnRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return setShipmentGgn(shipmentId, setShipmentGgnRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Set one GGN for a whole shipment
   * Use this to fix the missing-GGN check when the user gives the grower&#39;s GGN. It is stored on the shipment and written into every packing line that has none, now and after every later packing list is read; lines that already have a GGN keep theirs, so a load with several growers stays right. It replaces the GGN stored on the shipment (&#x60;previous_ggn&#x60; says what it was). The GGN must be 13 digits, spaces and dashes ignored (400 &#x60;invalid_ggn&#x60;). Setting the GGN the shipment already has, with no line left to fill, changes nothing (&#x60;filled_lines: 0&#x60;). Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.ggn_applied&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param setShipmentGgnRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ShipmentGgn
   * @throws ApiException if fails to make API call
   */
  public ShipmentGgn setShipmentGgn(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetShipmentGgnRequest setShipmentGgnRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ShipmentGgn> localVarResponse = setShipmentGgnWithHttpInfo(shipmentId, setShipmentGgnRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Set one GGN for a whole shipment
   * Use this to fix the missing-GGN check when the user gives the grower&#39;s GGN. It is stored on the shipment and written into every packing line that has none, now and after every later packing list is read; lines that already have a GGN keep theirs, so a load with several growers stays right. It replaces the GGN stored on the shipment (&#x60;previous_ggn&#x60; says what it was). The GGN must be 13 digits, spaces and dashes ignored (400 &#x60;invalid_ggn&#x60;). Setting the GGN the shipment already has, with no line left to fill, changes nothing (&#x60;filled_lines: 0&#x60;). Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.ggn_applied&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param setShipmentGgnRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ShipmentGgn&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentGgn> setShipmentGgnWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetShipmentGgnRequest setShipmentGgnRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return setShipmentGgnWithHttpInfo(shipmentId, setShipmentGgnRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Set one GGN for a whole shipment
   * Use this to fix the missing-GGN check when the user gives the grower&#39;s GGN. It is stored on the shipment and written into every packing line that has none, now and after every later packing list is read; lines that already have a GGN keep theirs, so a load with several growers stays right. It replaces the GGN stored on the shipment (&#x60;previous_ggn&#x60; says what it was). The GGN must be 13 digits, spaces and dashes ignored (400 &#x60;invalid_ggn&#x60;). Setting the GGN the shipment already has, with no line left to fill, changes nothing (&#x60;filled_lines: 0&#x60;). Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;shipment.ggn_applied&#x60;, made through the API.
   * @param shipmentId The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param setShipmentGgnRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ShipmentGgn&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ShipmentGgn> setShipmentGgnWithHttpInfo(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetShipmentGgnRequest setShipmentGgnRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = setShipmentGgnRequestBuilder(shipmentId, setShipmentGgnRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("setShipmentGgn", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<ShipmentGgn>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        ShipmentGgn responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<ShipmentGgn>() {});
        

        return new ApiResponse<ShipmentGgn>(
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

  private HttpRequest.Builder setShipmentGgnRequestBuilder(@jakarta.annotation.Nonnull String shipmentId, @jakarta.annotation.Nonnull SetShipmentGgnRequest setShipmentGgnRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'shipmentId' is set
    if (shipmentId == null) {
      throw new ApiException(400, "Missing the required parameter 'shipmentId' when calling setShipmentGgn");
    }
    // verify the required parameter 'setShipmentGgnRequest' is set
    if (setShipmentGgnRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'setShipmentGgnRequest' when calling setShipmentGgn");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/shipments/{shipment_id}/ggn"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(setShipmentGgnRequest);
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


  public static final class APISetShipmentGgnRequest {
    @jakarta.annotation.Nonnull
    private String shipmentId; // The shipment id (&#x60;shp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private SetShipmentGgnRequest setShipmentGgnRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APISetShipmentGgnRequest(Builder builder) {
      this.shipmentId = builder.shipmentId;
      this.setShipmentGgnRequest = builder.setShipmentGgnRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String shipmentId() {
      return shipmentId;
    }
    @jakarta.annotation.Nonnull
    public SetShipmentGgnRequest setShipmentGgnRequest() {
      return setShipmentGgnRequest;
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
      private SetShipmentGgnRequest setShipmentGgnRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder shipmentId(@jakarta.annotation.Nonnull String shipmentId) {
        this.shipmentId = shipmentId;
        return this;
      }
      public Builder setShipmentGgnRequest(@jakarta.annotation.Nonnull SetShipmentGgnRequest setShipmentGgnRequest) {
        this.setShipmentGgnRequest = setShipmentGgnRequest;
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
      public APISetShipmentGgnRequest build() {
        return new APISetShipmentGgnRequest(this);
      }
    }
  }

  /**
   * Forget which ERP article a pallet line was mapped to
   * Use this when the user says a mapping made with &#x60;map_packing_line_article&#x60; was wrong and there is no right product to replace it with. Lines with the same produce, variety, calibre, pack format, origin country and organic status go back to what the catalogue&#39;s attributes say, or to no article. A line nobody mapped changes nothing, so a retry is safe. The answer is the shipment&#39;s consignment as it is now. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.removed&#x60;, made through the API.
   * @param apiRequest {@link APIUnmapPackingLineArticleRequest}
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment unmapPackingLineArticle(APIUnmapPackingLineArticleRequest apiRequest) throws ApiException {
    return unmapPackingLineArticle(apiRequest, null);
  }

  /**
   * Forget which ERP article a pallet line was mapped to
   * Use this when the user says a mapping made with &#x60;map_packing_line_article&#x60; was wrong and there is no right product to replace it with. Lines with the same produce, variety, calibre, pack format, origin country and organic status go back to what the catalogue&#39;s attributes say, or to no article. A line nobody mapped changes nothing, so a retry is safe. The answer is the shipment&#39;s consignment as it is now. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.removed&#x60;, made through the API.
   * @param apiRequest {@link APIUnmapPackingLineArticleRequest}
   * @param headers Optional headers to include in the request
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment unmapPackingLineArticle(APIUnmapPackingLineArticleRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String packingLineId = apiRequest.packingLineId();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return unmapPackingLineArticle(packingLineId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Forget which ERP article a pallet line was mapped to
   * Use this when the user says a mapping made with &#x60;map_packing_line_article&#x60; was wrong and there is no right product to replace it with. Lines with the same produce, variety, calibre, pack format, origin country and organic status go back to what the catalogue&#39;s attributes say, or to no article. A line nobody mapped changes nothing, so a retry is safe. The answer is the shipment&#39;s consignment as it is now. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.removed&#x60;, made through the API.
   * @param apiRequest {@link APIUnmapPackingLineArticleRequest}
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> unmapPackingLineArticleWithHttpInfo(APIUnmapPackingLineArticleRequest apiRequest) throws ApiException {
    return unmapPackingLineArticleWithHttpInfo(apiRequest, null);
  }

  /**
   * Forget which ERP article a pallet line was mapped to
   * Use this when the user says a mapping made with &#x60;map_packing_line_article&#x60; was wrong and there is no right product to replace it with. Lines with the same produce, variety, calibre, pack format, origin country and organic status go back to what the catalogue&#39;s attributes say, or to no article. A line nobody mapped changes nothing, so a retry is safe. The answer is the shipment&#39;s consignment as it is now. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.removed&#x60;, made through the API.
   * @param apiRequest {@link APIUnmapPackingLineArticleRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> unmapPackingLineArticleWithHttpInfo(APIUnmapPackingLineArticleRequest apiRequest, Map<String, String> headers) throws ApiException {
    String packingLineId = apiRequest.packingLineId();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return unmapPackingLineArticleWithHttpInfo(packingLineId, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Forget which ERP article a pallet line was mapped to
   * Use this when the user says a mapping made with &#x60;map_packing_line_article&#x60; was wrong and there is no right product to replace it with. Lines with the same produce, variety, calibre, pack format, origin country and organic status go back to what the catalogue&#39;s attributes say, or to no article. A line nobody mapped changes nothing, so a retry is safe. The answer is the shipment&#39;s consignment as it is now. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.removed&#x60;, made through the API.
   * @param packingLineId The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment unmapPackingLineArticle(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unmapPackingLineArticle(packingLineId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Forget which ERP article a pallet line was mapped to
   * Use this when the user says a mapping made with &#x60;map_packing_line_article&#x60; was wrong and there is no right product to replace it with. Lines with the same produce, variety, calibre, pack format, origin country and organic status go back to what the catalogue&#39;s attributes say, or to no article. A line nobody mapped changes nothing, so a retry is safe. The answer is the shipment&#39;s consignment as it is now. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.removed&#x60;, made through the API.
   * @param packingLineId The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ErpConsignment
   * @throws ApiException if fails to make API call
   */
  public ErpConsignment unmapPackingLineArticle(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<ErpConsignment> localVarResponse = unmapPackingLineArticleWithHttpInfo(packingLineId, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Forget which ERP article a pallet line was mapped to
   * Use this when the user says a mapping made with &#x60;map_packing_line_article&#x60; was wrong and there is no right product to replace it with. Lines with the same produce, variety, calibre, pack format, origin country and organic status go back to what the catalogue&#39;s attributes say, or to no article. A line nobody mapped changes nothing, so a retry is safe. The answer is the shipment&#39;s consignment as it is now. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.removed&#x60;, made through the API.
   * @param packingLineId The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> unmapPackingLineArticleWithHttpInfo(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return unmapPackingLineArticleWithHttpInfo(packingLineId, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Forget which ERP article a pallet line was mapped to
   * Use this when the user says a mapping made with &#x60;map_packing_line_article&#x60; was wrong and there is no right product to replace it with. Lines with the same produce, variety, calibre, pack format, origin country and organic status go back to what the catalogue&#39;s attributes say, or to no article. A line nobody mapped changes nothing, so a retry is safe. The answer is the shipment&#39;s consignment as it is now. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;erp_article_mapping.removed&#x60;, made through the API.
   * @param packingLineId The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;ErpConsignment&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<ErpConsignment> unmapPackingLineArticleWithHttpInfo(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = unmapPackingLineArticleRequestBuilder(packingLineId, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("unmapPackingLineArticle", localVarResponse);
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

  private HttpRequest.Builder unmapPackingLineArticleRequestBuilder(@jakarta.annotation.Nonnull String packingLineId, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'packingLineId' is set
    if (packingLineId == null) {
      throw new ApiException(400, "Missing the required parameter 'packingLineId' when calling unmapPackingLineArticle");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/packing_lines/{packing_line_id}/erp_article"
        .replace("{packing_line_id}", ApiClient.urlEncode(packingLineId.toString()));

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


  public static final class APIUnmapPackingLineArticleRequest {
    @jakarta.annotation.Nonnull
    private String packingLineId; // The packing line id (&#x60;pln_&#x60; prefix), as given by &#x60;list_shipment_packing_lists&#x60;. An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUnmapPackingLineArticleRequest(Builder builder) {
      this.packingLineId = builder.packingLineId;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String packingLineId() {
      return packingLineId;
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
      private String packingLineId;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder packingLineId(@jakarta.annotation.Nonnull String packingLineId) {
        this.packingLineId = packingLineId;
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
      public APIUnmapPackingLineArticleRequest build() {
        return new APIUnmapPackingLineArticleRequest(this);
      }
    }
  }

  /**
   * Correct a packing line
   * Use this when the user says what was read off a packing list is wrong on one line, and say what will change first: the new value replaces the old one. Only the fields you send change (variety, calibre, quality_category, ggn, label, pack_format, comment, box_count, box_weight_kg); send null or an empty string to clear a text field. &#x60;ggn&#x60; must be 13 digits (spaces and dashes are ignored; 400 &#x60;invalid_ggn&#x60;). Net weight is not set: it is recalculated from box weight and box count. The correction is recorded as the packing table&#39;s inline edit records it, so it is kept when the list is read again (the original value is kept in Trackberry), and the box-count, weight and brand checks run again. A line of a shipment that has arrived can be corrected too, except its box count and box weight once it is in the warehouse (400 &#x60;shipment_in_warehouse&#x60;, since goods receipts and ERP exports are based on them); a box count below the boxes pre-allocated on the line is a 400 &#x60;boxes_preallocated&#x60;. Sending what the line already holds, when it was corrected before, changes nothing. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;packing_line.values_corrected&#x60;, made through the API.
   * @param apiRequest {@link APIUpdatePackingLineRequest}
   * @return UpdatePackingLine200Response
   * @throws ApiException if fails to make API call
   */
  public UpdatePackingLine200Response updatePackingLine(APIUpdatePackingLineRequest apiRequest) throws ApiException {
    return updatePackingLine(apiRequest, null);
  }

  /**
   * Correct a packing line
   * Use this when the user says what was read off a packing list is wrong on one line, and say what will change first: the new value replaces the old one. Only the fields you send change (variety, calibre, quality_category, ggn, label, pack_format, comment, box_count, box_weight_kg); send null or an empty string to clear a text field. &#x60;ggn&#x60; must be 13 digits (spaces and dashes are ignored; 400 &#x60;invalid_ggn&#x60;). Net weight is not set: it is recalculated from box weight and box count. The correction is recorded as the packing table&#39;s inline edit records it, so it is kept when the list is read again (the original value is kept in Trackberry), and the box-count, weight and brand checks run again. A line of a shipment that has arrived can be corrected too, except its box count and box weight once it is in the warehouse (400 &#x60;shipment_in_warehouse&#x60;, since goods receipts and ERP exports are based on them); a box count below the boxes pre-allocated on the line is a 400 &#x60;boxes_preallocated&#x60;. Sending what the line already holds, when it was corrected before, changes nothing. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;packing_line.values_corrected&#x60;, made through the API.
   * @param apiRequest {@link APIUpdatePackingLineRequest}
   * @param headers Optional headers to include in the request
   * @return UpdatePackingLine200Response
   * @throws ApiException if fails to make API call
   */
  public UpdatePackingLine200Response updatePackingLine(APIUpdatePackingLineRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    UpdatePackingLineRequest updatePackingLineRequest = apiRequest.updatePackingLineRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return updatePackingLine(id, updatePackingLineRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Correct a packing line
   * Use this when the user says what was read off a packing list is wrong on one line, and say what will change first: the new value replaces the old one. Only the fields you send change (variety, calibre, quality_category, ggn, label, pack_format, comment, box_count, box_weight_kg); send null or an empty string to clear a text field. &#x60;ggn&#x60; must be 13 digits (spaces and dashes are ignored; 400 &#x60;invalid_ggn&#x60;). Net weight is not set: it is recalculated from box weight and box count. The correction is recorded as the packing table&#39;s inline edit records it, so it is kept when the list is read again (the original value is kept in Trackberry), and the box-count, weight and brand checks run again. A line of a shipment that has arrived can be corrected too, except its box count and box weight once it is in the warehouse (400 &#x60;shipment_in_warehouse&#x60;, since goods receipts and ERP exports are based on them); a box count below the boxes pre-allocated on the line is a 400 &#x60;boxes_preallocated&#x60;. Sending what the line already holds, when it was corrected before, changes nothing. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;packing_line.values_corrected&#x60;, made through the API.
   * @param apiRequest {@link APIUpdatePackingLineRequest}
   * @return ApiResponse&lt;UpdatePackingLine200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<UpdatePackingLine200Response> updatePackingLineWithHttpInfo(APIUpdatePackingLineRequest apiRequest) throws ApiException {
    return updatePackingLineWithHttpInfo(apiRequest, null);
  }

  /**
   * Correct a packing line
   * Use this when the user says what was read off a packing list is wrong on one line, and say what will change first: the new value replaces the old one. Only the fields you send change (variety, calibre, quality_category, ggn, label, pack_format, comment, box_count, box_weight_kg); send null or an empty string to clear a text field. &#x60;ggn&#x60; must be 13 digits (spaces and dashes are ignored; 400 &#x60;invalid_ggn&#x60;). Net weight is not set: it is recalculated from box weight and box count. The correction is recorded as the packing table&#39;s inline edit records it, so it is kept when the list is read again (the original value is kept in Trackberry), and the box-count, weight and brand checks run again. A line of a shipment that has arrived can be corrected too, except its box count and box weight once it is in the warehouse (400 &#x60;shipment_in_warehouse&#x60;, since goods receipts and ERP exports are based on them); a box count below the boxes pre-allocated on the line is a 400 &#x60;boxes_preallocated&#x60;. Sending what the line already holds, when it was corrected before, changes nothing. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;packing_line.values_corrected&#x60;, made through the API.
   * @param apiRequest {@link APIUpdatePackingLineRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;UpdatePackingLine200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<UpdatePackingLine200Response> updatePackingLineWithHttpInfo(APIUpdatePackingLineRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    UpdatePackingLineRequest updatePackingLineRequest = apiRequest.updatePackingLineRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return updatePackingLineWithHttpInfo(id, updatePackingLineRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Correct a packing line
   * Use this when the user says what was read off a packing list is wrong on one line, and say what will change first: the new value replaces the old one. Only the fields you send change (variety, calibre, quality_category, ggn, label, pack_format, comment, box_count, box_weight_kg); send null or an empty string to clear a text field. &#x60;ggn&#x60; must be 13 digits (spaces and dashes are ignored; 400 &#x60;invalid_ggn&#x60;). Net weight is not set: it is recalculated from box weight and box count. The correction is recorded as the packing table&#39;s inline edit records it, so it is kept when the list is read again (the original value is kept in Trackberry), and the box-count, weight and brand checks run again. A line of a shipment that has arrived can be corrected too, except its box count and box weight once it is in the warehouse (400 &#x60;shipment_in_warehouse&#x60;, since goods receipts and ERP exports are based on them); a box count below the boxes pre-allocated on the line is a 400 &#x60;boxes_preallocated&#x60;. Sending what the line already holds, when it was corrected before, changes nothing. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;packing_line.values_corrected&#x60;, made through the API.
   * @param id The packing line id (&#x60;pln_&#x60; prefix), as the packing lists give it. A merged-away line, an id from another organization, or one with another prefix, is a 404. (required)
   * @param updatePackingLineRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return UpdatePackingLine200Response
   * @throws ApiException if fails to make API call
   */
  public UpdatePackingLine200Response updatePackingLine(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdatePackingLineRequest updatePackingLineRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updatePackingLine(id, updatePackingLineRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Correct a packing line
   * Use this when the user says what was read off a packing list is wrong on one line, and say what will change first: the new value replaces the old one. Only the fields you send change (variety, calibre, quality_category, ggn, label, pack_format, comment, box_count, box_weight_kg); send null or an empty string to clear a text field. &#x60;ggn&#x60; must be 13 digits (spaces and dashes are ignored; 400 &#x60;invalid_ggn&#x60;). Net weight is not set: it is recalculated from box weight and box count. The correction is recorded as the packing table&#39;s inline edit records it, so it is kept when the list is read again (the original value is kept in Trackberry), and the box-count, weight and brand checks run again. A line of a shipment that has arrived can be corrected too, except its box count and box weight once it is in the warehouse (400 &#x60;shipment_in_warehouse&#x60;, since goods receipts and ERP exports are based on them); a box count below the boxes pre-allocated on the line is a 400 &#x60;boxes_preallocated&#x60;. Sending what the line already holds, when it was corrected before, changes nothing. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;packing_line.values_corrected&#x60;, made through the API.
   * @param id The packing line id (&#x60;pln_&#x60; prefix), as the packing lists give it. A merged-away line, an id from another organization, or one with another prefix, is a 404. (required)
   * @param updatePackingLineRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return UpdatePackingLine200Response
   * @throws ApiException if fails to make API call
   */
  public UpdatePackingLine200Response updatePackingLine(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdatePackingLineRequest updatePackingLineRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<UpdatePackingLine200Response> localVarResponse = updatePackingLineWithHttpInfo(id, updatePackingLineRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Correct a packing line
   * Use this when the user says what was read off a packing list is wrong on one line, and say what will change first: the new value replaces the old one. Only the fields you send change (variety, calibre, quality_category, ggn, label, pack_format, comment, box_count, box_weight_kg); send null or an empty string to clear a text field. &#x60;ggn&#x60; must be 13 digits (spaces and dashes are ignored; 400 &#x60;invalid_ggn&#x60;). Net weight is not set: it is recalculated from box weight and box count. The correction is recorded as the packing table&#39;s inline edit records it, so it is kept when the list is read again (the original value is kept in Trackberry), and the box-count, weight and brand checks run again. A line of a shipment that has arrived can be corrected too, except its box count and box weight once it is in the warehouse (400 &#x60;shipment_in_warehouse&#x60;, since goods receipts and ERP exports are based on them); a box count below the boxes pre-allocated on the line is a 400 &#x60;boxes_preallocated&#x60;. Sending what the line already holds, when it was corrected before, changes nothing. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;packing_line.values_corrected&#x60;, made through the API.
   * @param id The packing line id (&#x60;pln_&#x60; prefix), as the packing lists give it. A merged-away line, an id from another organization, or one with another prefix, is a 404. (required)
   * @param updatePackingLineRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;UpdatePackingLine200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<UpdatePackingLine200Response> updatePackingLineWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdatePackingLineRequest updatePackingLineRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updatePackingLineWithHttpInfo(id, updatePackingLineRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Correct a packing line
   * Use this when the user says what was read off a packing list is wrong on one line, and say what will change first: the new value replaces the old one. Only the fields you send change (variety, calibre, quality_category, ggn, label, pack_format, comment, box_count, box_weight_kg); send null or an empty string to clear a text field. &#x60;ggn&#x60; must be 13 digits (spaces and dashes are ignored; 400 &#x60;invalid_ggn&#x60;). Net weight is not set: it is recalculated from box weight and box count. The correction is recorded as the packing table&#39;s inline edit records it, so it is kept when the list is read again (the original value is kept in Trackberry), and the box-count, weight and brand checks run again. A line of a shipment that has arrived can be corrected too, except its box count and box weight once it is in the warehouse (400 &#x60;shipment_in_warehouse&#x60;, since goods receipts and ERP exports are based on them); a box count below the boxes pre-allocated on the line is a 400 &#x60;boxes_preallocated&#x60;. Sending what the line already holds, when it was corrected before, changes nothing. A line that is merged away or on a replaced packing list is a 404. Any member who can write may. Needs the &#x60;write&#x60; scope. Recorded in the audit log as &#x60;packing_line.values_corrected&#x60;, made through the API.
   * @param id The packing line id (&#x60;pln_&#x60; prefix), as the packing lists give it. A merged-away line, an id from another organization, or one with another prefix, is a 404. (required)
   * @param updatePackingLineRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;UpdatePackingLine200Response&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<UpdatePackingLine200Response> updatePackingLineWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdatePackingLineRequest updatePackingLineRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = updatePackingLineRequestBuilder(id, updatePackingLineRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("updatePackingLine", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<UpdatePackingLine200Response>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        UpdatePackingLine200Response responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<UpdatePackingLine200Response>() {});
        

        return new ApiResponse<UpdatePackingLine200Response>(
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

  private HttpRequest.Builder updatePackingLineRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdatePackingLineRequest updatePackingLineRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling updatePackingLine");
    }
    // verify the required parameter 'updatePackingLineRequest' is set
    if (updatePackingLineRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'updatePackingLineRequest' when calling updatePackingLine");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/packing_lines/{id}"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(updatePackingLineRequest);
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


  public static final class APIUpdatePackingLineRequest {
    @jakarta.annotation.Nonnull
    private String id; // The packing line id (&#x60;pln_&#x60; prefix), as the packing lists give it. A merged-away line, an id from another organization, or one with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private UpdatePackingLineRequest updatePackingLineRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUpdatePackingLineRequest(Builder builder) {
      this.id = builder.id;
      this.updatePackingLineRequest = builder.updatePackingLineRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public UpdatePackingLineRequest updatePackingLineRequest() {
      return updatePackingLineRequest;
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
      private UpdatePackingLineRequest updatePackingLineRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder updatePackingLineRequest(@jakarta.annotation.Nonnull UpdatePackingLineRequest updatePackingLineRequest) {
        this.updatePackingLineRequest = updatePackingLineRequest;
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
      public APIUpdatePackingLineRequest build() {
        return new APIUpdatePackingLineRequest(this);
      }
    }
  }

}
