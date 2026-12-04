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

import com.trackberry.client.model.AddCompanyAliasRequest;
import com.trackberry.client.model.Company;
import com.trackberry.client.model.CompanyList;
import com.trackberry.client.model.CreateCompanyRequest;
import com.trackberry.client.model.Error;
import com.trackberry.client.model.UpdateCompanyRequest;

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
public class CompaniesApi {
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

  public CompaniesApi() {
    this(Configuration.getDefaultApiClient());
  }

  public CompaniesApi(ApiClient apiClient) {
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
   * Add another spelling of a company&#39;s name
   * Use this to teach Trackberry another way documents write a company&#39;s name: from then on a name read from a document with that spelling is this company. Spellings are compared the way documents are (case, spaces, punctuation and the spelling of a legal form do not matter), so adding one the company already has changes nothing and records nothing. A spelling another company already goes by is a 400 with code &#x60;alias_taken&#x60;, naming that company; to fold two companies together use Trackberry, merging is not available here. A name that names nobody is a 400. Answers with the company and its &#x60;aliases&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_added&#x60;, made through the API.
   * @param apiRequest {@link APIAddCompanyAliasRequest}
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company addCompanyAlias(APIAddCompanyAliasRequest apiRequest) throws ApiException {
    return addCompanyAlias(apiRequest, null);
  }

  /**
   * Add another spelling of a company&#39;s name
   * Use this to teach Trackberry another way documents write a company&#39;s name: from then on a name read from a document with that spelling is this company. Spellings are compared the way documents are (case, spaces, punctuation and the spelling of a legal form do not matter), so adding one the company already has changes nothing and records nothing. A spelling another company already goes by is a 400 with code &#x60;alias_taken&#x60;, naming that company; to fold two companies together use Trackberry, merging is not available here. A name that names nobody is a 400. Answers with the company and its &#x60;aliases&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_added&#x60;, made through the API.
   * @param apiRequest {@link APIAddCompanyAliasRequest}
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company addCompanyAlias(APIAddCompanyAliasRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    AddCompanyAliasRequest addCompanyAliasRequest = apiRequest.addCompanyAliasRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return addCompanyAlias(id, addCompanyAliasRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Add another spelling of a company&#39;s name
   * Use this to teach Trackberry another way documents write a company&#39;s name: from then on a name read from a document with that spelling is this company. Spellings are compared the way documents are (case, spaces, punctuation and the spelling of a legal form do not matter), so adding one the company already has changes nothing and records nothing. A spelling another company already goes by is a 400 with code &#x60;alias_taken&#x60;, naming that company; to fold two companies together use Trackberry, merging is not available here. A name that names nobody is a 400. Answers with the company and its &#x60;aliases&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_added&#x60;, made through the API.
   * @param apiRequest {@link APIAddCompanyAliasRequest}
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> addCompanyAliasWithHttpInfo(APIAddCompanyAliasRequest apiRequest) throws ApiException {
    return addCompanyAliasWithHttpInfo(apiRequest, null);
  }

  /**
   * Add another spelling of a company&#39;s name
   * Use this to teach Trackberry another way documents write a company&#39;s name: from then on a name read from a document with that spelling is this company. Spellings are compared the way documents are (case, spaces, punctuation and the spelling of a legal form do not matter), so adding one the company already has changes nothing and records nothing. A spelling another company already goes by is a 400 with code &#x60;alias_taken&#x60;, naming that company; to fold two companies together use Trackberry, merging is not available here. A name that names nobody is a 400. Answers with the company and its &#x60;aliases&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_added&#x60;, made through the API.
   * @param apiRequest {@link APIAddCompanyAliasRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> addCompanyAliasWithHttpInfo(APIAddCompanyAliasRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    AddCompanyAliasRequest addCompanyAliasRequest = apiRequest.addCompanyAliasRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return addCompanyAliasWithHttpInfo(id, addCompanyAliasRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Add another spelling of a company&#39;s name
   * Use this to teach Trackberry another way documents write a company&#39;s name: from then on a name read from a document with that spelling is this company. Spellings are compared the way documents are (case, spaces, punctuation and the spelling of a legal form do not matter), so adding one the company already has changes nothing and records nothing. A spelling another company already goes by is a 400 with code &#x60;alias_taken&#x60;, naming that company; to fold two companies together use Trackberry, merging is not available here. A name that names nobody is a 400. Answers with the company and its &#x60;aliases&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_added&#x60;, made through the API.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param addCompanyAliasRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company addCompanyAlias(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull AddCompanyAliasRequest addCompanyAliasRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return addCompanyAlias(id, addCompanyAliasRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Add another spelling of a company&#39;s name
   * Use this to teach Trackberry another way documents write a company&#39;s name: from then on a name read from a document with that spelling is this company. Spellings are compared the way documents are (case, spaces, punctuation and the spelling of a legal form do not matter), so adding one the company already has changes nothing and records nothing. A spelling another company already goes by is a 400 with code &#x60;alias_taken&#x60;, naming that company; to fold two companies together use Trackberry, merging is not available here. A name that names nobody is a 400. Answers with the company and its &#x60;aliases&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_added&#x60;, made through the API.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param addCompanyAliasRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company addCompanyAlias(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull AddCompanyAliasRequest addCompanyAliasRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Company> localVarResponse = addCompanyAliasWithHttpInfo(id, addCompanyAliasRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Add another spelling of a company&#39;s name
   * Use this to teach Trackberry another way documents write a company&#39;s name: from then on a name read from a document with that spelling is this company. Spellings are compared the way documents are (case, spaces, punctuation and the spelling of a legal form do not matter), so adding one the company already has changes nothing and records nothing. A spelling another company already goes by is a 400 with code &#x60;alias_taken&#x60;, naming that company; to fold two companies together use Trackberry, merging is not available here. A name that names nobody is a 400. Answers with the company and its &#x60;aliases&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_added&#x60;, made through the API.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param addCompanyAliasRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> addCompanyAliasWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull AddCompanyAliasRequest addCompanyAliasRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return addCompanyAliasWithHttpInfo(id, addCompanyAliasRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Add another spelling of a company&#39;s name
   * Use this to teach Trackberry another way documents write a company&#39;s name: from then on a name read from a document with that spelling is this company. Spellings are compared the way documents are (case, spaces, punctuation and the spelling of a legal form do not matter), so adding one the company already has changes nothing and records nothing. A spelling another company already goes by is a 400 with code &#x60;alias_taken&#x60;, naming that company; to fold two companies together use Trackberry, merging is not available here. A name that names nobody is a 400. Answers with the company and its &#x60;aliases&#x60;. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_added&#x60;, made through the API.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param addCompanyAliasRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> addCompanyAliasWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull AddCompanyAliasRequest addCompanyAliasRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = addCompanyAliasRequestBuilder(id, addCompanyAliasRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("addCompanyAlias", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Company>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Company responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Company>() {});
        

        return new ApiResponse<Company>(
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

  private HttpRequest.Builder addCompanyAliasRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull AddCompanyAliasRequest addCompanyAliasRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling addCompanyAlias");
    }
    // verify the required parameter 'addCompanyAliasRequest' is set
    if (addCompanyAliasRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'addCompanyAliasRequest' when calling addCompanyAlias");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/companies/{id}/aliases"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(addCompanyAliasRequest);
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


  public static final class APIAddCompanyAliasRequest {
    @jakarta.annotation.Nonnull
    private String id; // The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private AddCompanyAliasRequest addCompanyAliasRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIAddCompanyAliasRequest(Builder builder) {
      this.id = builder.id;
      this.addCompanyAliasRequest = builder.addCompanyAliasRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public AddCompanyAliasRequest addCompanyAliasRequest() {
      return addCompanyAliasRequest;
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
      private AddCompanyAliasRequest addCompanyAliasRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder addCompanyAliasRequest(@jakarta.annotation.Nonnull AddCompanyAliasRequest addCompanyAliasRequest) {
        this.addCompanyAliasRequest = addCompanyAliasRequest;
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
      public APIAddCompanyAliasRequest build() {
        return new APIAddCompanyAliasRequest(this);
      }
    }
  }

  /**
   * Create a supplier, forwarder or customer
   * Use this to add a company, for instance when an ERP creates a new supplier. Look it up first with &#x60;list_companies&#x60; (&#x60;q&#x60; for a name, &#x60;erp_code&#x60; for an ERP code): a name the organization already has, as a company&#39;s name or one of its other spellings (compared the way documents are, so case, punctuation and the spelling of a legal form do not matter), is a 400 with code &#x60;company_exists&#x60;, and its message names the existing company and its id. Nothing is created then, so the call is not idempotent. Only &#x60;name&#x60; is required; &#x60;roles&#x60; may be left out and a document sets it later. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.created&#x60;, made through the API. Merging and deleting companies stay in Trackberry.
   * @param apiRequest {@link APICreateCompanyRequest}
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company createCompany(APICreateCompanyRequest apiRequest) throws ApiException {
    return createCompany(apiRequest, null);
  }

  /**
   * Create a supplier, forwarder or customer
   * Use this to add a company, for instance when an ERP creates a new supplier. Look it up first with &#x60;list_companies&#x60; (&#x60;q&#x60; for a name, &#x60;erp_code&#x60; for an ERP code): a name the organization already has, as a company&#39;s name or one of its other spellings (compared the way documents are, so case, punctuation and the spelling of a legal form do not matter), is a 400 with code &#x60;company_exists&#x60;, and its message names the existing company and its id. Nothing is created then, so the call is not idempotent. Only &#x60;name&#x60; is required; &#x60;roles&#x60; may be left out and a document sets it later. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.created&#x60;, made through the API. Merging and deleting companies stay in Trackberry.
   * @param apiRequest {@link APICreateCompanyRequest}
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company createCompany(APICreateCompanyRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    CreateCompanyRequest createCompanyRequest = apiRequest.createCompanyRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return createCompany(createCompanyRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Create a supplier, forwarder or customer
   * Use this to add a company, for instance when an ERP creates a new supplier. Look it up first with &#x60;list_companies&#x60; (&#x60;q&#x60; for a name, &#x60;erp_code&#x60; for an ERP code): a name the organization already has, as a company&#39;s name or one of its other spellings (compared the way documents are, so case, punctuation and the spelling of a legal form do not matter), is a 400 with code &#x60;company_exists&#x60;, and its message names the existing company and its id. Nothing is created then, so the call is not idempotent. Only &#x60;name&#x60; is required; &#x60;roles&#x60; may be left out and a document sets it later. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.created&#x60;, made through the API. Merging and deleting companies stay in Trackberry.
   * @param apiRequest {@link APICreateCompanyRequest}
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> createCompanyWithHttpInfo(APICreateCompanyRequest apiRequest) throws ApiException {
    return createCompanyWithHttpInfo(apiRequest, null);
  }

  /**
   * Create a supplier, forwarder or customer
   * Use this to add a company, for instance when an ERP creates a new supplier. Look it up first with &#x60;list_companies&#x60; (&#x60;q&#x60; for a name, &#x60;erp_code&#x60; for an ERP code): a name the organization already has, as a company&#39;s name or one of its other spellings (compared the way documents are, so case, punctuation and the spelling of a legal form do not matter), is a 400 with code &#x60;company_exists&#x60;, and its message names the existing company and its id. Nothing is created then, so the call is not idempotent. Only &#x60;name&#x60; is required; &#x60;roles&#x60; may be left out and a document sets it later. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.created&#x60;, made through the API. Merging and deleting companies stay in Trackberry.
   * @param apiRequest {@link APICreateCompanyRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> createCompanyWithHttpInfo(APICreateCompanyRequest apiRequest, Map<String, String> headers) throws ApiException {
    CreateCompanyRequest createCompanyRequest = apiRequest.createCompanyRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return createCompanyWithHttpInfo(createCompanyRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Create a supplier, forwarder or customer
   * Use this to add a company, for instance when an ERP creates a new supplier. Look it up first with &#x60;list_companies&#x60; (&#x60;q&#x60; for a name, &#x60;erp_code&#x60; for an ERP code): a name the organization already has, as a company&#39;s name or one of its other spellings (compared the way documents are, so case, punctuation and the spelling of a legal form do not matter), is a 400 with code &#x60;company_exists&#x60;, and its message names the existing company and its id. Nothing is created then, so the call is not idempotent. Only &#x60;name&#x60; is required; &#x60;roles&#x60; may be left out and a document sets it later. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.created&#x60;, made through the API. Merging and deleting companies stay in Trackberry.
   * @param createCompanyRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company createCompany(@jakarta.annotation.Nonnull CreateCompanyRequest createCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return createCompany(createCompanyRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Create a supplier, forwarder or customer
   * Use this to add a company, for instance when an ERP creates a new supplier. Look it up first with &#x60;list_companies&#x60; (&#x60;q&#x60; for a name, &#x60;erp_code&#x60; for an ERP code): a name the organization already has, as a company&#39;s name or one of its other spellings (compared the way documents are, so case, punctuation and the spelling of a legal form do not matter), is a 400 with code &#x60;company_exists&#x60;, and its message names the existing company and its id. Nothing is created then, so the call is not idempotent. Only &#x60;name&#x60; is required; &#x60;roles&#x60; may be left out and a document sets it later. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.created&#x60;, made through the API. Merging and deleting companies stay in Trackberry.
   * @param createCompanyRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company createCompany(@jakarta.annotation.Nonnull CreateCompanyRequest createCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Company> localVarResponse = createCompanyWithHttpInfo(createCompanyRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Create a supplier, forwarder or customer
   * Use this to add a company, for instance when an ERP creates a new supplier. Look it up first with &#x60;list_companies&#x60; (&#x60;q&#x60; for a name, &#x60;erp_code&#x60; for an ERP code): a name the organization already has, as a company&#39;s name or one of its other spellings (compared the way documents are, so case, punctuation and the spelling of a legal form do not matter), is a 400 with code &#x60;company_exists&#x60;, and its message names the existing company and its id. Nothing is created then, so the call is not idempotent. Only &#x60;name&#x60; is required; &#x60;roles&#x60; may be left out and a document sets it later. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.created&#x60;, made through the API. Merging and deleting companies stay in Trackberry.
   * @param createCompanyRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> createCompanyWithHttpInfo(@jakarta.annotation.Nonnull CreateCompanyRequest createCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return createCompanyWithHttpInfo(createCompanyRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Create a supplier, forwarder or customer
   * Use this to add a company, for instance when an ERP creates a new supplier. Look it up first with &#x60;list_companies&#x60; (&#x60;q&#x60; for a name, &#x60;erp_code&#x60; for an ERP code): a name the organization already has, as a company&#39;s name or one of its other spellings (compared the way documents are, so case, punctuation and the spelling of a legal form do not matter), is a 400 with code &#x60;company_exists&#x60;, and its message names the existing company and its id. Nothing is created then, so the call is not idempotent. Only &#x60;name&#x60; is required; &#x60;roles&#x60; may be left out and a document sets it later. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.created&#x60;, made through the API. Merging and deleting companies stay in Trackberry.
   * @param createCompanyRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> createCompanyWithHttpInfo(@jakarta.annotation.Nonnull CreateCompanyRequest createCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = createCompanyRequestBuilder(createCompanyRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("createCompany", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Company>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Company responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Company>() {});
        

        return new ApiResponse<Company>(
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

  private HttpRequest.Builder createCompanyRequestBuilder(@jakarta.annotation.Nonnull CreateCompanyRequest createCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'createCompanyRequest' is set
    if (createCompanyRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'createCompanyRequest' when calling createCompany");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/companies";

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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(createCompanyRequest);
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


  public static final class APICreateCompanyRequest {
    @jakarta.annotation.Nonnull
    private CreateCompanyRequest createCompanyRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APICreateCompanyRequest(Builder builder) {
      this.createCompanyRequest = builder.createCompanyRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public CreateCompanyRequest createCompanyRequest() {
      return createCompanyRequest;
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
      private CreateCompanyRequest createCompanyRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder createCompanyRequest(@jakarta.annotation.Nonnull CreateCompanyRequest createCompanyRequest) {
        this.createCompanyRequest = createCompanyRequest;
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
      public APICreateCompanyRequest build() {
        return new APICreateCompanyRequest(this);
      }
    }
  }

  /**
   * Get one company
   * Use this to read a company&#39;s roles, other spellings, country, ERP codes and how many live shipments it is on. An id from another organization, or of a company that was merged into another, is a 404.
   * @param apiRequest {@link APIGetCompanyRequest}
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company getCompany(APIGetCompanyRequest apiRequest) throws ApiException {
    return getCompany(apiRequest, null);
  }

  /**
   * Get one company
   * Use this to read a company&#39;s roles, other spellings, country, ERP codes and how many live shipments it is on. An id from another organization, or of a company that was merged into another, is a 404.
   * @param apiRequest {@link APIGetCompanyRequest}
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company getCompany(APIGetCompanyRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    return getCompany(id, trackberryVersion, headers);
  }

  /**
   * Get one company
   * Use this to read a company&#39;s roles, other spellings, country, ERP codes and how many live shipments it is on. An id from another organization, or of a company that was merged into another, is a 404.
   * @param apiRequest {@link APIGetCompanyRequest}
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> getCompanyWithHttpInfo(APIGetCompanyRequest apiRequest) throws ApiException {
    return getCompanyWithHttpInfo(apiRequest, null);
  }

  /**
   * Get one company
   * Use this to read a company&#39;s roles, other spellings, country, ERP codes and how many live shipments it is on. An id from another organization, or of a company that was merged into another, is a 404.
   * @param apiRequest {@link APIGetCompanyRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> getCompanyWithHttpInfo(APIGetCompanyRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String trackberryVersion = apiRequest.trackberryVersion();
    return getCompanyWithHttpInfo(id, trackberryVersion, headers);
  }

  /**
   * Get one company
   * Use this to read a company&#39;s roles, other spellings, country, ERP codes and how many live shipments it is on. An id from another organization, or of a company that was merged into another, is a 404.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company getCompany(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getCompany(id, trackberryVersion, null);
  }

  /**
   * Get one company
   * Use this to read a company&#39;s roles, other spellings, country, ERP codes and how many live shipments it is on. An id from another organization, or of a company that was merged into another, is a 404.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company getCompany(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    ApiResponse<Company> localVarResponse = getCompanyWithHttpInfo(id, trackberryVersion, headers);
    return localVarResponse.getData();
  }

  /**
   * Get one company
   * Use this to read a company&#39;s roles, other spellings, country, ERP codes and how many live shipments it is on. An id from another organization, or of a company that was merged into another, is a 404.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> getCompanyWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion) throws ApiException {
    return getCompanyWithHttpInfo(id, trackberryVersion, null);
  }

  /**
   * Get one company
   * Use this to read a company&#39;s roles, other spellings, country, ERP codes and how many live shipments it is on. An id from another organization, or of a company that was merged into another, is a 404.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> getCompanyWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = getCompanyRequestBuilder(id, trackberryVersion, headers);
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
          throw getApiException("getCompany", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Company>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Company responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Company>() {});
        

        return new ApiResponse<Company>(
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

  private HttpRequest.Builder getCompanyRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nullable String trackberryVersion, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling getCompany");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/companies/{id}"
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


  public static final class APIGetCompanyRequest {
    @jakarta.annotation.Nonnull
    private String id; // The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)

    private APIGetCompanyRequest(Builder builder) {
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
      public APIGetCompanyRequest build() {
        return new APIGetCompanyRequest(this);
      }
    }
  }

  /**
   * List suppliers, forwarders and customers
   * Use this to find a supplier, forwarder or customer and its id, for \&quot;who is our supplier Progum\&quot; or to filter &#x60;list_shipments&#x60; by &#x60;supplier&#x60;, &#x60;forwarder&#x60; or &#x60;customer&#x60;. Newest first, keyset paged. &#x60;q&#x60; matches the name or any other spelling of it (a company is known by every spelling seen on documents). &#x60;role&#x60; limits the list to one role and, like the Companies page, leaves out the organization&#39;s own companies (&#x60;own&#x60; is true for those); without it every company is listed. A company that was merged into another no longer exists: its spellings are aliases of the company it was merged into.
   * @param apiRequest {@link APIListCompaniesRequest}
   * @return CompanyList
   * @throws ApiException if fails to make API call
   */
  public CompanyList listCompanies(APIListCompaniesRequest apiRequest) throws ApiException {
    return listCompanies(apiRequest, null);
  }

  /**
   * List suppliers, forwarders and customers
   * Use this to find a supplier, forwarder or customer and its id, for \&quot;who is our supplier Progum\&quot; or to filter &#x60;list_shipments&#x60; by &#x60;supplier&#x60;, &#x60;forwarder&#x60; or &#x60;customer&#x60;. Newest first, keyset paged. &#x60;q&#x60; matches the name or any other spelling of it (a company is known by every spelling seen on documents). &#x60;role&#x60; limits the list to one role and, like the Companies page, leaves out the organization&#39;s own companies (&#x60;own&#x60; is true for those); without it every company is listed. A company that was merged into another no longer exists: its spellings are aliases of the company it was merged into.
   * @param apiRequest {@link APIListCompaniesRequest}
   * @param headers Optional headers to include in the request
   * @return CompanyList
   * @throws ApiException if fails to make API call
   */
  public CompanyList listCompanies(APIListCompaniesRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String role = apiRequest.role();
    @jakarta.annotation.Nullable
    String q = apiRequest.q();
    @jakarta.annotation.Nullable
    String erpCode = apiRequest.erpCode();
    @jakarta.annotation.Nullable
    Integer limit = apiRequest.limit();
    @jakarta.annotation.Nullable
    String startingAfter = apiRequest.startingAfter();
    return listCompanies(trackberryVersion, role, q, erpCode, limit, startingAfter, headers);
  }

  /**
   * List suppliers, forwarders and customers
   * Use this to find a supplier, forwarder or customer and its id, for \&quot;who is our supplier Progum\&quot; or to filter &#x60;list_shipments&#x60; by &#x60;supplier&#x60;, &#x60;forwarder&#x60; or &#x60;customer&#x60;. Newest first, keyset paged. &#x60;q&#x60; matches the name or any other spelling of it (a company is known by every spelling seen on documents). &#x60;role&#x60; limits the list to one role and, like the Companies page, leaves out the organization&#39;s own companies (&#x60;own&#x60; is true for those); without it every company is listed. A company that was merged into another no longer exists: its spellings are aliases of the company it was merged into.
   * @param apiRequest {@link APIListCompaniesRequest}
   * @return ApiResponse&lt;CompanyList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CompanyList> listCompaniesWithHttpInfo(APIListCompaniesRequest apiRequest) throws ApiException {
    return listCompaniesWithHttpInfo(apiRequest, null);
  }

  /**
   * List suppliers, forwarders and customers
   * Use this to find a supplier, forwarder or customer and its id, for \&quot;who is our supplier Progum\&quot; or to filter &#x60;list_shipments&#x60; by &#x60;supplier&#x60;, &#x60;forwarder&#x60; or &#x60;customer&#x60;. Newest first, keyset paged. &#x60;q&#x60; matches the name or any other spelling of it (a company is known by every spelling seen on documents). &#x60;role&#x60; limits the list to one role and, like the Companies page, leaves out the organization&#39;s own companies (&#x60;own&#x60; is true for those); without it every company is listed. A company that was merged into another no longer exists: its spellings are aliases of the company it was merged into.
   * @param apiRequest {@link APIListCompaniesRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CompanyList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CompanyList> listCompaniesWithHttpInfo(APIListCompaniesRequest apiRequest, Map<String, String> headers) throws ApiException {
    String trackberryVersion = apiRequest.trackberryVersion();
    String role = apiRequest.role();
    String q = apiRequest.q();
    String erpCode = apiRequest.erpCode();
    Integer limit = apiRequest.limit();
    String startingAfter = apiRequest.startingAfter();
    return listCompaniesWithHttpInfo(trackberryVersion, role, q, erpCode, limit, startingAfter, headers);
  }

  /**
   * List suppliers, forwarders and customers
   * Use this to find a supplier, forwarder or customer and its id, for \&quot;who is our supplier Progum\&quot; or to filter &#x60;list_shipments&#x60; by &#x60;supplier&#x60;, &#x60;forwarder&#x60; or &#x60;customer&#x60;. Newest first, keyset paged. &#x60;q&#x60; matches the name or any other spelling of it (a company is known by every spelling seen on documents). &#x60;role&#x60; limits the list to one role and, like the Companies page, leaves out the organization&#39;s own companies (&#x60;own&#x60; is true for those); without it every company is listed. A company that was merged into another no longer exists: its spellings are aliases of the company it was merged into.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param role Only suppliers, forwarders or customers. Anything else is a 400. (optional)
   * @param q Part of a company name or of one of its aliases, case-insensitive. At most 200 characters; longer is a 400. (optional)
   * @param erpCode Only the company with this ERP code, any of its &#x60;erp_codes&#x60;, matched exactly and without regard to case. How an ERP sync finds the company a record of its own belongs to. A code is unique in the organization, so this finds one company at most. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last company of the previous page. Must start with &#x60;cmp_&#x60;; anything else is a 400. (optional)
   * @return CompanyList
   * @throws ApiException if fails to make API call
   */
  public CompanyList listCompanies(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String role, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String erpCode, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listCompanies(trackberryVersion, role, q, erpCode, limit, startingAfter, null);
  }

  /**
   * List suppliers, forwarders and customers
   * Use this to find a supplier, forwarder or customer and its id, for \&quot;who is our supplier Progum\&quot; or to filter &#x60;list_shipments&#x60; by &#x60;supplier&#x60;, &#x60;forwarder&#x60; or &#x60;customer&#x60;. Newest first, keyset paged. &#x60;q&#x60; matches the name or any other spelling of it (a company is known by every spelling seen on documents). &#x60;role&#x60; limits the list to one role and, like the Companies page, leaves out the organization&#39;s own companies (&#x60;own&#x60; is true for those); without it every company is listed. A company that was merged into another no longer exists: its spellings are aliases of the company it was merged into.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param role Only suppliers, forwarders or customers. Anything else is a 400. (optional)
   * @param q Part of a company name or of one of its aliases, case-insensitive. At most 200 characters; longer is a 400. (optional)
   * @param erpCode Only the company with this ERP code, any of its &#x60;erp_codes&#x60;, matched exactly and without regard to case. How an ERP sync finds the company a record of its own belongs to. A code is unique in the organization, so this finds one company at most. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last company of the previous page. Must start with &#x60;cmp_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return CompanyList
   * @throws ApiException if fails to make API call
   */
  public CompanyList listCompanies(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String role, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String erpCode, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    ApiResponse<CompanyList> localVarResponse = listCompaniesWithHttpInfo(trackberryVersion, role, q, erpCode, limit, startingAfter, headers);
    return localVarResponse.getData();
  }

  /**
   * List suppliers, forwarders and customers
   * Use this to find a supplier, forwarder or customer and its id, for \&quot;who is our supplier Progum\&quot; or to filter &#x60;list_shipments&#x60; by &#x60;supplier&#x60;, &#x60;forwarder&#x60; or &#x60;customer&#x60;. Newest first, keyset paged. &#x60;q&#x60; matches the name or any other spelling of it (a company is known by every spelling seen on documents). &#x60;role&#x60; limits the list to one role and, like the Companies page, leaves out the organization&#39;s own companies (&#x60;own&#x60; is true for those); without it every company is listed. A company that was merged into another no longer exists: its spellings are aliases of the company it was merged into.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param role Only suppliers, forwarders or customers. Anything else is a 400. (optional)
   * @param q Part of a company name or of one of its aliases, case-insensitive. At most 200 characters; longer is a 400. (optional)
   * @param erpCode Only the company with this ERP code, any of its &#x60;erp_codes&#x60;, matched exactly and without regard to case. How an ERP sync finds the company a record of its own belongs to. A code is unique in the organization, so this finds one company at most. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last company of the previous page. Must start with &#x60;cmp_&#x60;; anything else is a 400. (optional)
   * @return ApiResponse&lt;CompanyList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CompanyList> listCompaniesWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String role, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String erpCode, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter) throws ApiException {
    return listCompaniesWithHttpInfo(trackberryVersion, role, q, erpCode, limit, startingAfter, null);
  }

  /**
   * List suppliers, forwarders and customers
   * Use this to find a supplier, forwarder or customer and its id, for \&quot;who is our supplier Progum\&quot; or to filter &#x60;list_shipments&#x60; by &#x60;supplier&#x60;, &#x60;forwarder&#x60; or &#x60;customer&#x60;. Newest first, keyset paged. &#x60;q&#x60; matches the name or any other spelling of it (a company is known by every spelling seen on documents). &#x60;role&#x60; limits the list to one role and, like the Companies page, leaves out the organization&#39;s own companies (&#x60;own&#x60; is true for those); without it every company is listed. A company that was merged into another no longer exists: its spellings are aliases of the company it was merged into.
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param role Only suppliers, forwarders or customers. Anything else is a 400. (optional)
   * @param q Part of a company name or of one of its aliases, case-insensitive. At most 200 characters; longer is a 400. (optional)
   * @param erpCode Only the company with this ERP code, any of its &#x60;erp_codes&#x60;, matched exactly and without regard to case. How an ERP sync finds the company a record of its own belongs to. A code is unique in the organization, so this finds one company at most. (optional)
   * @param limit Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
   * @param startingAfter Cursor for the next page: the &#x60;id&#x60; of the last company of the previous page. Must start with &#x60;cmp_&#x60;; anything else is a 400. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;CompanyList&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<CompanyList> listCompaniesWithHttpInfo(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String role, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String erpCode, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = listCompaniesRequestBuilder(trackberryVersion, role, q, erpCode, limit, startingAfter, headers);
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
          throw getApiException("listCompanies", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<CompanyList>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        CompanyList responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<CompanyList>() {});
        

        return new ApiResponse<CompanyList>(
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

  private HttpRequest.Builder listCompaniesRequestBuilder(@jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String role, @jakarta.annotation.Nullable String q, @jakarta.annotation.Nullable String erpCode, @jakarta.annotation.Nullable Integer limit, @jakarta.annotation.Nullable String startingAfter, Map<String, String> headers) throws ApiException {

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/companies";

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "role";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("role", role));
    localVarQueryParameterBaseName = "q";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("q", q));
    localVarQueryParameterBaseName = "erp_code";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("erp_code", erpCode));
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


  public static final class APIListCompaniesRequest {
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String role; // Only suppliers, forwarders or customers. Anything else is a 400. (optional)
    @jakarta.annotation.Nullable
    private String q; // Part of a company name or of one of its aliases, case-insensitive. At most 200 characters; longer is a 400. (optional)
    @jakarta.annotation.Nullable
    private String erpCode; // Only the company with this ERP code, any of its &#x60;erp_codes&#x60;, matched exactly and without regard to case. How an ERP sync finds the company a record of its own belongs to. A code is unique in the organization, so this finds one company at most. (optional)
    @jakarta.annotation.Nullable
    private Integer limit; // Maximum number of items in the page, 1 to 100. Decimal digits only; anything else (0, 101, &#x60;1e1&#x60;, &#x60;0x10&#x60;, a negative number) is a 400. (optional, default to 25)
    @jakarta.annotation.Nullable
    private String startingAfter; // Cursor for the next page: the &#x60;id&#x60; of the last company of the previous page. Must start with &#x60;cmp_&#x60;; anything else is a 400. (optional)

    private APIListCompaniesRequest(Builder builder) {
      this.trackberryVersion = builder.trackberryVersion;
      this.role = builder.role;
      this.q = builder.q;
      this.erpCode = builder.erpCode;
      this.limit = builder.limit;
      this.startingAfter = builder.startingAfter;
    }
    @jakarta.annotation.Nullable
    public String trackberryVersion() {
      return trackberryVersion;
    }
    @jakarta.annotation.Nullable
    public String role() {
      return role;
    }
    @jakarta.annotation.Nullable
    public String q() {
      return q;
    }
    @jakarta.annotation.Nullable
    public String erpCode() {
      return erpCode;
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
      private String role;
      private String q;
      private String erpCode;
      private Integer limit;
      private String startingAfter;

      public Builder trackberryVersion(@jakarta.annotation.Nullable String trackberryVersion) {
        this.trackberryVersion = trackberryVersion;
        return this;
      }
      public Builder role(@jakarta.annotation.Nullable String role) {
        this.role = role;
        return this;
      }
      public Builder q(@jakarta.annotation.Nullable String q) {
        this.q = q;
        return this;
      }
      public Builder erpCode(@jakarta.annotation.Nullable String erpCode) {
        this.erpCode = erpCode;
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
      public APIListCompaniesRequest build() {
        return new APIListCompaniesRequest(this);
      }
    }
  }

  /**
   * Remove another spelling of a company&#39;s name
   * Use this to take a spelling off a company, for instance one that was mapped to the wrong company: a name on a document with that spelling is then no longer read as this company. Name the spelling in the &#x60;name&#x60; query parameter, since a spelling has no id of its own; it is matched the way documents are (case, spaces and punctuation do not matter). One the company does not have changes nothing. The company&#39;s own name, &#x60;name&#x60;, is not a spelling that can be removed: a 400 with code &#x60;own_name&#x60;; rename the company instead. It can be added again with &#x60;add_company_alias&#x60;. Answers with the company as it is now. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveCompanyAliasRequest}
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company removeCompanyAlias(APIRemoveCompanyAliasRequest apiRequest) throws ApiException {
    return removeCompanyAlias(apiRequest, null);
  }

  /**
   * Remove another spelling of a company&#39;s name
   * Use this to take a spelling off a company, for instance one that was mapped to the wrong company: a name on a document with that spelling is then no longer read as this company. Name the spelling in the &#x60;name&#x60; query parameter, since a spelling has no id of its own; it is matched the way documents are (case, spaces and punctuation do not matter). One the company does not have changes nothing. The company&#39;s own name, &#x60;name&#x60;, is not a spelling that can be removed: a 400 with code &#x60;own_name&#x60;; rename the company instead. It can be added again with &#x60;add_company_alias&#x60;. Answers with the company as it is now. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveCompanyAliasRequest}
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company removeCompanyAlias(APIRemoveCompanyAliasRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    String name = apiRequest.name();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return removeCompanyAlias(id, name, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Remove another spelling of a company&#39;s name
   * Use this to take a spelling off a company, for instance one that was mapped to the wrong company: a name on a document with that spelling is then no longer read as this company. Name the spelling in the &#x60;name&#x60; query parameter, since a spelling has no id of its own; it is matched the way documents are (case, spaces and punctuation do not matter). One the company does not have changes nothing. The company&#39;s own name, &#x60;name&#x60;, is not a spelling that can be removed: a 400 with code &#x60;own_name&#x60;; rename the company instead. It can be added again with &#x60;add_company_alias&#x60;. Answers with the company as it is now. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveCompanyAliasRequest}
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> removeCompanyAliasWithHttpInfo(APIRemoveCompanyAliasRequest apiRequest) throws ApiException {
    return removeCompanyAliasWithHttpInfo(apiRequest, null);
  }

  /**
   * Remove another spelling of a company&#39;s name
   * Use this to take a spelling off a company, for instance one that was mapped to the wrong company: a name on a document with that spelling is then no longer read as this company. Name the spelling in the &#x60;name&#x60; query parameter, since a spelling has no id of its own; it is matched the way documents are (case, spaces and punctuation do not matter). One the company does not have changes nothing. The company&#39;s own name, &#x60;name&#x60;, is not a spelling that can be removed: a 400 with code &#x60;own_name&#x60;; rename the company instead. It can be added again with &#x60;add_company_alias&#x60;. Answers with the company as it is now. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_removed&#x60;, made through the API.
   * @param apiRequest {@link APIRemoveCompanyAliasRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> removeCompanyAliasWithHttpInfo(APIRemoveCompanyAliasRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    String name = apiRequest.name();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return removeCompanyAliasWithHttpInfo(id, name, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Remove another spelling of a company&#39;s name
   * Use this to take a spelling off a company, for instance one that was mapped to the wrong company: a name on a document with that spelling is then no longer read as this company. Name the spelling in the &#x60;name&#x60; query parameter, since a spelling has no id of its own; it is matched the way documents are (case, spaces and punctuation do not matter). One the company does not have changes nothing. The company&#39;s own name, &#x60;name&#x60;, is not a spelling that can be removed: a 400 with code &#x60;own_name&#x60;; rename the company instead. It can be added again with &#x60;add_company_alias&#x60;. Answers with the company as it is now. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_removed&#x60;, made through the API.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param name The spelling to remove, as listed in the company&#39;s &#x60;aliases&#x60;. Missing or blank is a 400. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company removeCompanyAlias(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull String name, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return removeCompanyAlias(id, name, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Remove another spelling of a company&#39;s name
   * Use this to take a spelling off a company, for instance one that was mapped to the wrong company: a name on a document with that spelling is then no longer read as this company. Name the spelling in the &#x60;name&#x60; query parameter, since a spelling has no id of its own; it is matched the way documents are (case, spaces and punctuation do not matter). One the company does not have changes nothing. The company&#39;s own name, &#x60;name&#x60;, is not a spelling that can be removed: a 400 with code &#x60;own_name&#x60;; rename the company instead. It can be added again with &#x60;add_company_alias&#x60;. Answers with the company as it is now. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_removed&#x60;, made through the API.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param name The spelling to remove, as listed in the company&#39;s &#x60;aliases&#x60;. Missing or blank is a 400. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company removeCompanyAlias(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull String name, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Company> localVarResponse = removeCompanyAliasWithHttpInfo(id, name, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Remove another spelling of a company&#39;s name
   * Use this to take a spelling off a company, for instance one that was mapped to the wrong company: a name on a document with that spelling is then no longer read as this company. Name the spelling in the &#x60;name&#x60; query parameter, since a spelling has no id of its own; it is matched the way documents are (case, spaces and punctuation do not matter). One the company does not have changes nothing. The company&#39;s own name, &#x60;name&#x60;, is not a spelling that can be removed: a 400 with code &#x60;own_name&#x60;; rename the company instead. It can be added again with &#x60;add_company_alias&#x60;. Answers with the company as it is now. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_removed&#x60;, made through the API.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param name The spelling to remove, as listed in the company&#39;s &#x60;aliases&#x60;. Missing or blank is a 400. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> removeCompanyAliasWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull String name, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return removeCompanyAliasWithHttpInfo(id, name, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Remove another spelling of a company&#39;s name
   * Use this to take a spelling off a company, for instance one that was mapped to the wrong company: a name on a document with that spelling is then no longer read as this company. Name the spelling in the &#x60;name&#x60; query parameter, since a spelling has no id of its own; it is matched the way documents are (case, spaces and punctuation do not matter). One the company does not have changes nothing. The company&#39;s own name, &#x60;name&#x60;, is not a spelling that can be removed: a 400 with code &#x60;own_name&#x60;; rename the company instead. It can be added again with &#x60;add_company_alias&#x60;. Answers with the company as it is now. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member. Recorded in the audit log as &#x60;company.alias_removed&#x60;, made through the API.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param name The spelling to remove, as listed in the company&#39;s &#x60;aliases&#x60;. Missing or blank is a 400. (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> removeCompanyAliasWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull String name, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = removeCompanyAliasRequestBuilder(id, name, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("removeCompanyAlias", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Company>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Company responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Company>() {});
        

        return new ApiResponse<Company>(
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

  private HttpRequest.Builder removeCompanyAliasRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull String name, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling removeCompanyAlias");
    }
    // verify the required parameter 'name' is set
    if (name == null) {
      throw new ApiException(400, "Missing the required parameter 'name' when calling removeCompanyAlias");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/companies/{id}/aliases"
        .replace("{id}", ApiClient.urlEncode(id.toString()));

    List<Pair> localVarQueryParams = new ArrayList<>();
    StringJoiner localVarQueryStringJoiner = new StringJoiner("&");
    String localVarQueryParameterBaseName;
    localVarQueryParameterBaseName = "name";
    localVarQueryParams.addAll(ApiClient.parameterToPairs("name", name));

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


  public static final class APIRemoveCompanyAliasRequest {
    @jakarta.annotation.Nonnull
    private String id; // The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private String name; // The spelling to remove, as listed in the company&#39;s &#x60;aliases&#x60;. Missing or blank is a 400. (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIRemoveCompanyAliasRequest(Builder builder) {
      this.id = builder.id;
      this.name = builder.name;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public String name() {
      return name;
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
      private String name;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder name(@jakarta.annotation.Nonnull String name) {
        this.name = name;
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
      public APIRemoveCompanyAliasRequest build() {
        return new APIRemoveCompanyAliasRequest(this);
      }
    }
  }

  /**
   * Change a company
   * Use this to change a company&#39;s name, roles, country or ERP codes. Send only the fields to change; the rest stay. What it replaces is gone: &#x60;roles&#x60; and &#x60;erp_codes&#x60; replace the whole list, and &#x60;country: null&#x60; clears it. In &#x60;erp_codes&#x60; a code already on the company keeps its id (matched by &#x60;id&#x60;, else by its code, case aside), a code left out is deleted (a shipment that chose it goes back to the supplier&#39;s default), and each entry is the code as a whole: a &#x60;label&#x60; or &#x60;currency&#x60; left out is none. &#x60;erp_code&#x60; alone sets the default code: one of the company&#39;s codes becomes the default, another value renames the default code, and null deletes it (the next code becomes the default). Sending the values it already has changes nothing and records nothing. A new name that another company already goes by (as its name or one of its other spellings) is a 400 with code &#x60;company_exists&#x60;, naming that company. An own company&#39;s roles are never changed. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.updated&#x60;, with the previous name when it was renamed, made through the API. To add or remove other spellings of the name use &#x60;add_company_alias&#x60; and &#x60;remove_company_alias&#x60;.
   * @param apiRequest {@link APIUpdateCompanyRequest}
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company updateCompany(APIUpdateCompanyRequest apiRequest) throws ApiException {
    return updateCompany(apiRequest, null);
  }

  /**
   * Change a company
   * Use this to change a company&#39;s name, roles, country or ERP codes. Send only the fields to change; the rest stay. What it replaces is gone: &#x60;roles&#x60; and &#x60;erp_codes&#x60; replace the whole list, and &#x60;country: null&#x60; clears it. In &#x60;erp_codes&#x60; a code already on the company keeps its id (matched by &#x60;id&#x60;, else by its code, case aside), a code left out is deleted (a shipment that chose it goes back to the supplier&#39;s default), and each entry is the code as a whole: a &#x60;label&#x60; or &#x60;currency&#x60; left out is none. &#x60;erp_code&#x60; alone sets the default code: one of the company&#39;s codes becomes the default, another value renames the default code, and null deletes it (the next code becomes the default). Sending the values it already has changes nothing and records nothing. A new name that another company already goes by (as its name or one of its other spellings) is a 400 with code &#x60;company_exists&#x60;, naming that company. An own company&#39;s roles are never changed. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.updated&#x60;, with the previous name when it was renamed, made through the API. To add or remove other spellings of the name use &#x60;add_company_alias&#x60; and &#x60;remove_company_alias&#x60;.
   * @param apiRequest {@link APIUpdateCompanyRequest}
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company updateCompany(APIUpdateCompanyRequest apiRequest, Map<String, String> headers) throws ApiException {
    @jakarta.annotation.Nonnull
    String id = apiRequest.id();
    @jakarta.annotation.Nonnull
    UpdateCompanyRequest updateCompanyRequest = apiRequest.updateCompanyRequest();
    @jakarta.annotation.Nullable
    String trackberryVersion = apiRequest.trackberryVersion();
    @jakarta.annotation.Nullable
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateCompany(id, updateCompanyRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change a company
   * Use this to change a company&#39;s name, roles, country or ERP codes. Send only the fields to change; the rest stay. What it replaces is gone: &#x60;roles&#x60; and &#x60;erp_codes&#x60; replace the whole list, and &#x60;country: null&#x60; clears it. In &#x60;erp_codes&#x60; a code already on the company keeps its id (matched by &#x60;id&#x60;, else by its code, case aside), a code left out is deleted (a shipment that chose it goes back to the supplier&#39;s default), and each entry is the code as a whole: a &#x60;label&#x60; or &#x60;currency&#x60; left out is none. &#x60;erp_code&#x60; alone sets the default code: one of the company&#39;s codes becomes the default, another value renames the default code, and null deletes it (the next code becomes the default). Sending the values it already has changes nothing and records nothing. A new name that another company already goes by (as its name or one of its other spellings) is a 400 with code &#x60;company_exists&#x60;, naming that company. An own company&#39;s roles are never changed. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.updated&#x60;, with the previous name when it was renamed, made through the API. To add or remove other spellings of the name use &#x60;add_company_alias&#x60; and &#x60;remove_company_alias&#x60;.
   * @param apiRequest {@link APIUpdateCompanyRequest}
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> updateCompanyWithHttpInfo(APIUpdateCompanyRequest apiRequest) throws ApiException {
    return updateCompanyWithHttpInfo(apiRequest, null);
  }

  /**
   * Change a company
   * Use this to change a company&#39;s name, roles, country or ERP codes. Send only the fields to change; the rest stay. What it replaces is gone: &#x60;roles&#x60; and &#x60;erp_codes&#x60; replace the whole list, and &#x60;country: null&#x60; clears it. In &#x60;erp_codes&#x60; a code already on the company keeps its id (matched by &#x60;id&#x60;, else by its code, case aside), a code left out is deleted (a shipment that chose it goes back to the supplier&#39;s default), and each entry is the code as a whole: a &#x60;label&#x60; or &#x60;currency&#x60; left out is none. &#x60;erp_code&#x60; alone sets the default code: one of the company&#39;s codes becomes the default, another value renames the default code, and null deletes it (the next code becomes the default). Sending the values it already has changes nothing and records nothing. A new name that another company already goes by (as its name or one of its other spellings) is a 400 with code &#x60;company_exists&#x60;, naming that company. An own company&#39;s roles are never changed. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.updated&#x60;, with the previous name when it was renamed, made through the API. To add or remove other spellings of the name use &#x60;add_company_alias&#x60; and &#x60;remove_company_alias&#x60;.
   * @param apiRequest {@link APIUpdateCompanyRequest}
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> updateCompanyWithHttpInfo(APIUpdateCompanyRequest apiRequest, Map<String, String> headers) throws ApiException {
    String id = apiRequest.id();
    UpdateCompanyRequest updateCompanyRequest = apiRequest.updateCompanyRequest();
    String trackberryVersion = apiRequest.trackberryVersion();
    String idempotencyKey = apiRequest.idempotencyKey();
    return updateCompanyWithHttpInfo(id, updateCompanyRequest, trackberryVersion, idempotencyKey, headers);
  }

  /**
   * Change a company
   * Use this to change a company&#39;s name, roles, country or ERP codes. Send only the fields to change; the rest stay. What it replaces is gone: &#x60;roles&#x60; and &#x60;erp_codes&#x60; replace the whole list, and &#x60;country: null&#x60; clears it. In &#x60;erp_codes&#x60; a code already on the company keeps its id (matched by &#x60;id&#x60;, else by its code, case aside), a code left out is deleted (a shipment that chose it goes back to the supplier&#39;s default), and each entry is the code as a whole: a &#x60;label&#x60; or &#x60;currency&#x60; left out is none. &#x60;erp_code&#x60; alone sets the default code: one of the company&#39;s codes becomes the default, another value renames the default code, and null deletes it (the next code becomes the default). Sending the values it already has changes nothing and records nothing. A new name that another company already goes by (as its name or one of its other spellings) is a 400 with code &#x60;company_exists&#x60;, naming that company. An own company&#39;s roles are never changed. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.updated&#x60;, with the previous name when it was renamed, made through the API. To add or remove other spellings of the name use &#x60;add_company_alias&#x60; and &#x60;remove_company_alias&#x60;.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateCompanyRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company updateCompany(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateCompanyRequest updateCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateCompany(id, updateCompanyRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change a company
   * Use this to change a company&#39;s name, roles, country or ERP codes. Send only the fields to change; the rest stay. What it replaces is gone: &#x60;roles&#x60; and &#x60;erp_codes&#x60; replace the whole list, and &#x60;country: null&#x60; clears it. In &#x60;erp_codes&#x60; a code already on the company keeps its id (matched by &#x60;id&#x60;, else by its code, case aside), a code left out is deleted (a shipment that chose it goes back to the supplier&#39;s default), and each entry is the code as a whole: a &#x60;label&#x60; or &#x60;currency&#x60; left out is none. &#x60;erp_code&#x60; alone sets the default code: one of the company&#39;s codes becomes the default, another value renames the default code, and null deletes it (the next code becomes the default). Sending the values it already has changes nothing and records nothing. A new name that another company already goes by (as its name or one of its other spellings) is a 400 with code &#x60;company_exists&#x60;, naming that company. An own company&#39;s roles are never changed. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.updated&#x60;, with the previous name when it was renamed, made through the API. To add or remove other spellings of the name use &#x60;add_company_alias&#x60; and &#x60;remove_company_alias&#x60;.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateCompanyRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return Company
   * @throws ApiException if fails to make API call
   */
  public Company updateCompany(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateCompanyRequest updateCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    ApiResponse<Company> localVarResponse = updateCompanyWithHttpInfo(id, updateCompanyRequest, trackberryVersion, idempotencyKey, headers);
    return localVarResponse.getData();
  }

  /**
   * Change a company
   * Use this to change a company&#39;s name, roles, country or ERP codes. Send only the fields to change; the rest stay. What it replaces is gone: &#x60;roles&#x60; and &#x60;erp_codes&#x60; replace the whole list, and &#x60;country: null&#x60; clears it. In &#x60;erp_codes&#x60; a code already on the company keeps its id (matched by &#x60;id&#x60;, else by its code, case aside), a code left out is deleted (a shipment that chose it goes back to the supplier&#39;s default), and each entry is the code as a whole: a &#x60;label&#x60; or &#x60;currency&#x60; left out is none. &#x60;erp_code&#x60; alone sets the default code: one of the company&#39;s codes becomes the default, another value renames the default code, and null deletes it (the next code becomes the default). Sending the values it already has changes nothing and records nothing. A new name that another company already goes by (as its name or one of its other spellings) is a 400 with code &#x60;company_exists&#x60;, naming that company. An own company&#39;s roles are never changed. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.updated&#x60;, with the previous name when it was renamed, made through the API. To add or remove other spellings of the name use &#x60;add_company_alias&#x60; and &#x60;remove_company_alias&#x60;.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateCompanyRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> updateCompanyWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateCompanyRequest updateCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey) throws ApiException {
    return updateCompanyWithHttpInfo(id, updateCompanyRequest, trackberryVersion, idempotencyKey, null);
  }

  /**
   * Change a company
   * Use this to change a company&#39;s name, roles, country or ERP codes. Send only the fields to change; the rest stay. What it replaces is gone: &#x60;roles&#x60; and &#x60;erp_codes&#x60; replace the whole list, and &#x60;country: null&#x60; clears it. In &#x60;erp_codes&#x60; a code already on the company keeps its id (matched by &#x60;id&#x60;, else by its code, case aside), a code left out is deleted (a shipment that chose it goes back to the supplier&#39;s default), and each entry is the code as a whole: a &#x60;label&#x60; or &#x60;currency&#x60; left out is none. &#x60;erp_code&#x60; alone sets the default code: one of the company&#39;s codes becomes the default, another value renames the default code, and null deletes it (the next code becomes the default). Sending the values it already has changes nothing and records nothing. A new name that another company already goes by (as its name or one of its other spellings) is a 400 with code &#x60;company_exists&#x60;, naming that company. An own company&#39;s roles are never changed. Needs the &#x60;write&#x60; scope and a token owner who is not a read-only member; a plain member may, as on the Companies page. Recorded in the audit log as &#x60;company.updated&#x60;, with the previous name when it was renamed, made through the API. To add or remove other spellings of the name use &#x60;add_company_alias&#x60; and &#x60;remove_company_alias&#x60;.
   * @param id The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
   * @param updateCompanyRequest  (required)
   * @param trackberryVersion The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
   * @param idempotencyKey Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)
   * @param headers Optional headers to include in the request
   * @return ApiResponse&lt;Company&gt;
   * @throws ApiException if fails to make API call
   */
  public ApiResponse<Company> updateCompanyWithHttpInfo(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateCompanyRequest updateCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    HttpRequest.Builder localVarRequestBuilder = updateCompanyRequestBuilder(id, updateCompanyRequest, trackberryVersion, idempotencyKey, headers);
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
          throw getApiException("updateCompany", localVarResponse);
        }
        localVarResponseBody = ApiClient.getResponseBody(localVarResponse);
        if (localVarResponseBody == null) {
          return new ApiResponse<Company>(
              localVarResponse.statusCode(),
              localVarResponse.headers().map(),
              null
          );
        }

        
        
        String responseBody = new String(localVarResponseBody.readAllBytes());
        Company responseValue = responseBody.isBlank()? null: memberVarObjectMapper.readValue(responseBody, new TypeReference<Company>() {});
        

        return new ApiResponse<Company>(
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

  private HttpRequest.Builder updateCompanyRequestBuilder(@jakarta.annotation.Nonnull String id, @jakarta.annotation.Nonnull UpdateCompanyRequest updateCompanyRequest, @jakarta.annotation.Nullable String trackberryVersion, @jakarta.annotation.Nullable String idempotencyKey, Map<String, String> headers) throws ApiException {
    // verify the required parameter 'id' is set
    if (id == null) {
      throw new ApiException(400, "Missing the required parameter 'id' when calling updateCompany");
    }
    // verify the required parameter 'updateCompanyRequest' is set
    if (updateCompanyRequest == null) {
      throw new ApiException(400, "Missing the required parameter 'updateCompanyRequest' when calling updateCompany");
    }

    HttpRequest.Builder localVarRequestBuilder = HttpRequest.newBuilder();

    String localVarPath = "/companies/{id}"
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
      byte[] localVarPostBody = memberVarObjectMapper.writeValueAsBytes(updateCompanyRequest);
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


  public static final class APIUpdateCompanyRequest {
    @jakarta.annotation.Nonnull
    private String id; // The company id (&#x60;cmp_&#x60; prefix). An id from another organization, or with another prefix, is a 404. (required)
    @jakarta.annotation.Nonnull
    private UpdateCompanyRequest updateCompanyRequest; //  (required)
    @jakarta.annotation.Nullable
    private String trackberryVersion; // The API version to build this response for, for example &#x60;2026-10-01&#x60;. Optional: without it the organization&#39;s pinned version is used (and the organization is pinned to the latest version on its first request without the header). Applies to this request only. An unpublished version is a 400 with code &#x60;invalid_version&#x60;. (optional)
    @jakarta.annotation.Nullable
    private String idempotencyKey; // Optional. A key you generate for this request, such as a UUID, so that retrying it after a timeout or a dropped connection does not do it twice. Send the same key with the same request when you retry. For 24 hours, a request with a key this token already used gets the first response again (same status and body) with the header &#x60;Idempotent-Replayed: true&#x60; and the first request&#39;s id in &#x60;Original-Request-Id&#x60;, and nothing is done again. The same key with a different request (another method, path, query, body, uploaded file or API version) is a 400 with code &#x60;idempotency_key_reused&#x60;; while the first request is still running it is a 409 with code &#x60;idempotency_key_in_progress&#x60;. Responses kept are the successes and the 4xx errors other than 409 and 429; after a 5xx, a 409 or a 429 the key is free and the retry runs again, and so does a 400 that asks you to send the same request again later (&#x60;confirmation_too_soon&#x60;). A response over 256 KB is not kept, and a retry gets a 409 with code &#x60;idempotency_response_too_large&#x60;: read the object instead. Keys belong to the token: another token&#39;s key never matches. 1 to 255 printable ASCII characters without spaces, otherwise a 400 with code &#x60;invalid_parameter&#x60;. (optional)

    private APIUpdateCompanyRequest(Builder builder) {
      this.id = builder.id;
      this.updateCompanyRequest = builder.updateCompanyRequest;
      this.trackberryVersion = builder.trackberryVersion;
      this.idempotencyKey = builder.idempotencyKey;
    }
    @jakarta.annotation.Nonnull
    public String id() {
      return id;
    }
    @jakarta.annotation.Nonnull
    public UpdateCompanyRequest updateCompanyRequest() {
      return updateCompanyRequest;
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
      private UpdateCompanyRequest updateCompanyRequest;
      private String trackberryVersion;
      private String idempotencyKey;

      public Builder id(@jakarta.annotation.Nonnull String id) {
        this.id = id;
        return this;
      }
      public Builder updateCompanyRequest(@jakarta.annotation.Nonnull UpdateCompanyRequest updateCompanyRequest) {
        this.updateCompanyRequest = updateCompanyRequest;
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
      public APIUpdateCompanyRequest build() {
        return new APIUpdateCompanyRequest(this);
      }
    }
  }

}
