package com.trackberry;

import com.trackberry.client.ApiClient;
import com.trackberry.client.ApiException;
import com.trackberry.client.api.AlertsAndChecksApi;
import com.trackberry.client.api.AutomationsApi;
import com.trackberry.client.api.BiFeedsApi;
import com.trackberry.client.api.CompaniesApi;
import com.trackberry.client.api.CustomerLinksApi;
import com.trackberry.client.api.DocumentsApi;
import com.trackberry.client.api.EmailsAndClaimPacksApi;
import com.trackberry.client.api.EmailsApi;
import com.trackberry.client.api.ErpSandboxApi;
import com.trackberry.client.api.FreeTimeApi;
import com.trackberry.client.api.LabelsApi;
import com.trackberry.client.api.OrganizationApi;
import com.trackberry.client.api.PackingLinesApi;
import com.trackberry.client.api.PreAllocationsApi;
import com.trackberry.client.api.ProductsAndOrdersApi;
import com.trackberry.client.api.SavedViewsApi;
import com.trackberry.client.api.ShipmentActionsApi;
import com.trackberry.client.api.ShipmentNotesApi;
import com.trackberry.client.api.ShipmentsApi;
import com.trackberry.client.api.SpecificationApi;
import com.trackberry.client.api.WarehouseApi;
import com.trackberry.client.api.WebhooksApi;
import com.trackberry.client.model.Organization;
import com.trackberry.http.RetryingHttpClient;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The Trackberry API client.
 *
 * <pre>{@code
 * Trackberry trackberry = Trackberry.builder().token("tb_...").build();
 * ErpConsignment consignment = trackberry.shipments().getErpConsignment(
 *     ShipmentsApi.APIGetErpConsignmentRequest.newBuilder().shipmentId("shp_812").build());
 * }</pre>
 *
 * <p>Each accessor ({@link #shipments()}, {@link #shipmentActions()}, ...) returns the generated
 * operations of one API section, named after the operationIds of the API reference. Every request
 * goes through {@link RetryingHttpClient}: the token, the pinned {@code Trackberry-Version}, the
 * {@code User-Agent}, automatic {@code Idempotency-Key}s, retries, and a {@link TrackberryException}
 * for every answer outside 2xx. Thread-safe: build one and share it.
 */
public final class Trackberry {
  /**
   * The API version this release was generated from and sends as {@code Trackberry-Version}, so
   * answers keep the shape the classes expect even after the organization's pin moves.
   */
  public static final String API_VERSION = "2026-10-01";

  /** This library's version, as sent in the {@code User-Agent}. */
  public static final String VERSION = readVersion();

  /** Production. */
  public static final String DEFAULT_BASE_URL = "https://trackberry.com/api/v1";

  /** The environment variable the token is read from when the builder is not given one. */
  public static final String TOKEN_ENV = "TRACKBERRY_API_TOKEN";

  private final ApiClient apiClient;
  private final String apiVersion;
  private volatile Boolean sandbox;
  private final AlertsAndChecksApi alertsAndChecks;
  private final AutomationsApi automations;
  private final BiFeedsApi biFeeds;
  private final CompaniesApi companies;
  private final CustomerLinksApi customerLinks;
  private final DocumentsApi documents;
  private final EmailsAndClaimPacksApi emailsAndClaimPacks;
  private final EmailsApi emails;
  private final ErpSandboxApi erpSandbox;
  private final FreeTimeApi freeTime;
  private final LabelsApi labels;
  private final OrganizationApi organization;
  private final PackingLinesApi packingLines;
  private final PreAllocationsApi preAllocations;
  private final ProductsAndOrdersApi productsAndOrders;
  private final SavedViewsApi savedViews;
  private final ShipmentActionsApi shipmentActions;
  private final ShipmentNotesApi shipmentNotes;
  private final ShipmentsApi shipments;
  private final SpecificationApi specification;
  private final WarehouseApi warehouse;
  private final WebhooksApi webhooks;
  private final ErpSync erpSync;

  private Trackberry(ApiClient apiClient, String apiVersion) {
    this.apiClient = apiClient;
    this.apiVersion = apiVersion;
    this.alertsAndChecks = new AlertsAndChecksApi(apiClient);
    this.automations = new AutomationsApi(apiClient);
    this.biFeeds = new BiFeedsApi(apiClient);
    this.companies = new CompaniesApi(apiClient);
    this.customerLinks = new CustomerLinksApi(apiClient);
    this.documents = new DocumentsApi(apiClient);
    this.emailsAndClaimPacks = new EmailsAndClaimPacksApi(apiClient);
    this.emails = new EmailsApi(apiClient);
    this.erpSandbox = new ErpSandboxApi(apiClient);
    this.freeTime = new FreeTimeApi(apiClient);
    this.labels = new LabelsApi(apiClient);
    this.organization = new OrganizationApi(apiClient);
    this.packingLines = new PackingLinesApi(apiClient);
    this.preAllocations = new PreAllocationsApi(apiClient);
    this.productsAndOrders = new ProductsAndOrdersApi(apiClient);
    this.savedViews = new SavedViewsApi(apiClient);
    this.shipmentActions = new ShipmentActionsApi(apiClient);
    this.shipmentNotes = new ShipmentNotesApi(apiClient);
    this.shipments = new ShipmentsApi(apiClient);
    this.specification = new SpecificationApi(apiClient);
    this.warehouse = new WarehouseApi(apiClient);
    this.webhooks = new WebhooksApi(apiClient);
    this.erpSync = new ErpSync(this.productsAndOrders, this.companies);
  }

  public static Builder builder() {
    return new Builder();
  }

  /** A client with the token from {@code TRACKBERRY_API_TOKEN} and every default. */
  public static Trackberry fromEnvironment() {
    return builder().build();
  }

  /** The AlertsAndChecks operations. */
  public AlertsAndChecksApi alertsAndChecks() {
    return alertsAndChecks;
  }

  /** The Automations operations. */
  public AutomationsApi automations() {
    return automations;
  }

  /** The BiFeeds operations. */
  public BiFeedsApi biFeeds() {
    return biFeeds;
  }

  /** The Companies operations. */
  public CompaniesApi companies() {
    return companies;
  }

  /** The CustomerLinks operations. */
  public CustomerLinksApi customerLinks() {
    return customerLinks;
  }

  /** The Documents operations. */
  public DocumentsApi documents() {
    return documents;
  }

  /** The EmailsAndClaimPacks operations. */
  public EmailsAndClaimPacksApi emailsAndClaimPacks() {
    return emailsAndClaimPacks;
  }

  /** The Emails operations. */
  public EmailsApi emails() {
    return emails;
  }

  /** The ErpSandbox operations. */
  public ErpSandboxApi erpSandbox() {
    return erpSandbox;
  }

  /** The FreeTime operations. */
  public FreeTimeApi freeTime() {
    return freeTime;
  }

  /** The Labels operations. */
  public LabelsApi labels() {
    return labels;
  }

  /** The Organization operations. */
  public OrganizationApi organization() {
    return organization;
  }

  /** The PackingLines operations. */
  public PackingLinesApi packingLines() {
    return packingLines;
  }

  /** The PreAllocations operations. */
  public PreAllocationsApi preAllocations() {
    return preAllocations;
  }

  /** The ProductsAndOrders operations. */
  public ProductsAndOrdersApi productsAndOrders() {
    return productsAndOrders;
  }

  /** The SavedViews operations. */
  public SavedViewsApi savedViews() {
    return savedViews;
  }

  /** The ShipmentActions operations. */
  public ShipmentActionsApi shipmentActions() {
    return shipmentActions;
  }

  /** The ShipmentNotes operations. */
  public ShipmentNotesApi shipmentNotes() {
    return shipmentNotes;
  }

  /** The Shipments operations. */
  public ShipmentsApi shipments() {
    return shipments;
  }

  /** The Specification operations. */
  public SpecificationApi specification() {
    return specification;
  }

  /** The Warehouse operations. */
  public WarehouseApi warehouse() {
    return warehouse;
  }

  /** The Webhooks operations. */
  public WebhooksApi webhooks() {
    return webhooks;
  }

  /**
   * The ERP sync helpers: keep articles and customers in Trackberry with one idempotent call each;
   * see {@link ErpSync}.
   */
  public ErpSync erpSync() {
    return erpSync;
  }

  /**
   * Any generated API class, for a section added to the API after this release's accessors: {@code
   * trackberry.api(SomeApi.class)}.
   */
  public <A> A api(Class<A> apiClass) {
    try {
      return apiClass.getConstructor(ApiClient.class).newInstance(apiClient);
    } catch (NoSuchMethodException | InstantiationException | IllegalAccessException e) {
      throw new IllegalArgumentException(apiClass + " is not a generated API class", e);
    } catch (InvocationTargetException e) {
      throw new IllegalStateException(e.getCause());
    }
  }

  /** The generated client underneath, configured with this client's HTTP layer. */
  public ApiClient apiClient() {
    return apiClient;
  }

  /** The {@code Trackberry-Version} this client sends. */
  public String apiVersion() {
    return apiVersion;
  }

  /**
   * Whether the token belongs to an ERP sandbox organization (seeded test data that never leaves
   * Trackberry). Read from {@code get_organization} once, then cached.
   */
  public boolean isSandbox() {
    Boolean known = sandbox;
    if (known == null) {
      try {
        Organization organization = organization().getOrganization((String) null);
        known = Boolean.TRUE.equals(organization.getSandbox());
      } catch (ApiException e) {
        throw TrackberryException.fromApiException(e);
      }
      sandbox = known;
    }
    return known;
  }

  /**
   * Every item of a paged list; see {@link Pages}.
   *
   * <pre>{@code
   * ShipmentsApi.APIListShipmentsRequest.Builder request =
   *     ShipmentsApi.APIListShipmentsRequest.newBuilder().erpStatus(List.of("ready"));
   * for (Shipment shipment : trackberry.listAll(
   *     cursor -> trackberry.shipments().listShipments(request.startingAfter(cursor).build()),
   *     ShipmentList::getData, ShipmentList::getHasMore)) { ... }
   * }</pre>
   */
  public <P, T> Iterable<T> listAll(
      Pages.PageFetcher<P> fetch, Function<P, List<T>> data, Function<P, Boolean> hasMore) {
    return Pages.listAll(fetch, data, hasMore);
  }

  @Override
  public String toString() {
    return "Trackberry[" + apiClient.getBaseUri() + ", Trackberry-Version " + apiVersion + "]";
  }

  private static String readVersion() {
    try (InputStream in = Trackberry.class.getResourceAsStream("trackberry-java.properties")) {
      if (in != null) {
        Properties properties = new Properties();
        properties.load(in);
        String version = properties.getProperty("version");
        if (version != null && !version.isBlank() && !version.startsWith("${")) return version;
      }
    } catch (IOException ignored) {
      // fall through
    }
    return "unknown";
  }

  /** Settings for a {@link Trackberry} client. */
  public static final class Builder {
    private String token;
    private String baseUrl = DEFAULT_BASE_URL;
    private String apiVersion = API_VERSION;
    private int maxRetries = 3;
    private Duration maxRetryAfter = Duration.ofSeconds(60);
    private Duration connectTimeout = Duration.ofSeconds(10);
    private Duration readTimeout = Duration.ofSeconds(80);
    private HttpClient httpClient;
    private Consumer<RetryingHttpClient.Builder> retryTuning = builder -> {};

    private Builder() {}

    /** The API token ({@code tb_...}). Defaults to {@code TRACKBERRY_API_TOKEN}. */
    public Builder token(String token) {
      this.token = token;
      return this;
    }

    /** Defaults to {@link #DEFAULT_BASE_URL}. */
    public Builder baseUrl(String baseUrl) {
      this.baseUrl = Objects.requireNonNull(baseUrl, "baseUrl");
      return this;
    }

    /**
     * The {@code Trackberry-Version} to send, {@link #API_VERSION} by default. Null sends none, so
     * the organization's pinned version applies. The generated methods' {@code trackberryVersion}
     * argument still overrides it for one call.
     */
    public Builder apiVersion(String apiVersion) {
      this.apiVersion = apiVersion;
      return this;
    }

    /** Retries after the first attempt (3 by default; 0 turns retries off). */
    public Builder maxRetries(int maxRetries) {
      if (maxRetries < 0) throw new IllegalArgumentException("maxRetries must be 0 or more");
      this.maxRetries = maxRetries;
      return this;
    }

    /** A {@code Retry-After} longer than this is not waited for (60 s by default): the error is thrown. */
    public Builder maxRetryAfter(Duration maxRetryAfter) {
      this.maxRetryAfter = Objects.requireNonNull(maxRetryAfter, "maxRetryAfter");
      return this;
    }

    /** Ignored when {@link #httpClient(HttpClient)} is given. 10 s by default. */
    public Builder connectTimeout(Duration connectTimeout) {
      this.connectTimeout = Objects.requireNonNull(connectTimeout, "connectTimeout");
      return this;
    }

    /** How long one attempt may take, 80 s by default. */
    public Builder readTimeout(Duration readTimeout) {
      this.readTimeout = Objects.requireNonNull(readTimeout, "readTimeout");
      return this;
    }

    /** The {@link HttpClient} to send with, for a proxy or a custom TLS setup. */
    public Builder httpClient(HttpClient httpClient) {
      this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
      return this;
    }

    /** Tests: the sleeper, jitter and key source of the HTTP layer. */
    Builder retryTuning(Consumer<RetryingHttpClient.Builder> retryTuning) {
      this.retryTuning = Objects.requireNonNull(retryTuning);
      return this;
    }

    public Trackberry build() {
      String resolved = token != null ? token : System.getenv(TOKEN_ENV);
      if (resolved == null || resolved.isBlank()) {
        throw new IllegalStateException("No API token: pass one to Trackberry.builder().token(...) or set " + TOKEN_ENV);
      }
      if (resolved.chars().anyMatch(c -> c < 0x21 || c > 0x7e)) {
        throw new IllegalArgumentException("The API token contains spaces or control characters");
      }
      String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
      HttpClient delegate =
          httpClient != null ? httpClient : HttpClient.newBuilder().connectTimeout(connectTimeout).build();
      RetryingHttpClient.Builder http =
          RetryingHttpClient.newRetryingBuilder(delegate)
              .token(resolved)
              .apiVersion(apiVersion)
              .userAgent("trackberry-java/" + VERSION + " (Java " + System.getProperty("java.version") + ")")
              .basePath(URI.create(base).getRawPath())
              .maxRetries(maxRetries)
              .maxRetryAfter(maxRetryAfter);
      retryTuning.accept(http);
      ApiClient apiClient = new ApiClient(http.build().asBuilder(), ApiClient.createDefaultObjectMapper(), base);
      apiClient.setReadTimeout(readTimeout);
      return new Trackberry(apiClient, apiVersion);
    }
  }
}
