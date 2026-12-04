package com.trackberry.http;

import com.trackberry.ApiConnectionException;
import com.trackberry.TrackberryException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.Flow;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;

/**
 * The {@link HttpClient} the generated client sends through ({@code ApiClient.setHttpClientBuilder}).
 * Around the real client it:
 *
 * <ul>
 *   <li>adds {@code Authorization}, {@code Trackberry-Version} and {@code User-Agent} when the
 *       request does not set them;
 *   <li>gives every write (any method but GET, HEAD, OPTIONS) a random UUID {@code Idempotency-Key}
 *       unless the caller passed one, and keeps it across retries. {@code track_shipment}, {@code
 *       upload_document} and {@code simulate_shipment_event} handle their key themselves (shared by
 *       the organization's tokens), so they get none: they are retried only when the caller passes
 *       one;
 *   <li>retries on 429, 502, 503, 504, a 409 {@code idempotency_key_in_progress} and connection
 *       failures, waiting {@code Retry-After} when the answer has it, else exponential backoff with
 *       full jitter (0.5 s, 1 s, 2 s, ... capped at 30 s). A GET always retries; a write only when
 *       it carries an {@code Idempotency-Key};
 *   <li>follows redirects of a GET ({@code download_claim_pack} answers with one to a signed
 *       storage link), sending none of the API's headers off the API's origin;
 *   <li>throws a {@link TrackberryException} for every answer outside 2xx, and an {@link
 *       ApiConnectionException} when no answer came. Both are unchecked, so they pass through the
 *       generated methods as they are.
 * </ul>
 *
 * <p>Request bodies are read once into memory so that a retry sends the same bytes (the generated
 * multipart upload streams through a pipe that can be read only once).
 */
public final class RetryingHttpClient extends HttpClient {
  /** How long to sleep between attempts; replaceable in tests. */
  @FunctionalInterface
  public interface Sleeper {
    void sleep(Duration duration) throws InterruptedException;
  }

  static final Duration BASE_DELAY = Duration.ofMillis(500);
  static final Duration MAX_DELAY = Duration.ofSeconds(30);
  private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
  private static final Set<Integer> RETRY_STATUSES = Set.of(429, 502, 503, 504);
  private static final Set<Integer> REDIRECT_STATUSES = Set.of(301, 302, 303, 307, 308);
  private static final int MAX_REDIRECTS = 5;
  private static final Executor ASYNC =
      Executors.newCachedThreadPool(
          runnable -> {
            Thread thread = new Thread(runnable, "trackberry-async");
            thread.setDaemon(true);
            return thread;
          });
  private static final Pattern IN_PROGRESS =
      Pattern.compile("\"code\"\\s*:\\s*\"idempotency_key_in_progress\"");
  // The operations that keep their own Idempotency-Key handling (docs/sdk.md): no automatic key.
  private static final Pattern OWN_KEY_HANDLING =
      Pattern.compile("^/(shipments|documents|shipments/[^/]+/simulations)(\\.json)?/?$");

  private final HttpClient delegate;
  private final String authorization;
  private final String apiVersion;
  private final String userAgent;
  private final String basePath;
  private final int maxRetries;
  private final Duration maxRetryAfter;
  private final Sleeper sleeper;
  private final DoubleSupplier random;
  private final Supplier<String> idempotencyKeys;

  private RetryingHttpClient(Builder builder) {
    this.delegate = Objects.requireNonNull(builder.delegate, "delegate");
    this.authorization = builder.token == null ? null : "Bearer " + builder.token;
    this.apiVersion = builder.apiVersion;
    this.userAgent = builder.userAgent;
    String path = builder.basePath == null ? "" : builder.basePath;
    this.basePath = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    this.maxRetries = builder.maxRetries;
    this.maxRetryAfter = builder.maxRetryAfter;
    this.sleeper = builder.sleeper;
    this.random = builder.random;
    this.idempotencyKeys = builder.idempotencyKeys;
  }

  public static Builder newRetryingBuilder(HttpClient delegate) {
    return new Builder(delegate);
  }

  /** The settings of a {@link RetryingHttpClient}. */
  public static final class Builder {
    private final HttpClient delegate;
    private String token;
    private String apiVersion;
    private String userAgent;
    private String basePath = "";
    private int maxRetries = 3;
    private Duration maxRetryAfter = Duration.ofSeconds(60);
    private Sleeper sleeper = duration -> Thread.sleep(duration.toMillis());
    private DoubleSupplier random = () -> ThreadLocalRandom.current().nextDouble();
    private Supplier<String> idempotencyKeys = () -> UUID.randomUUID().toString();

    private Builder(HttpClient delegate) {
      this.delegate = delegate;
    }

    public Builder token(String token) {
      this.token = token;
      return this;
    }

    public Builder apiVersion(String apiVersion) {
      this.apiVersion = apiVersion;
      return this;
    }

    public Builder userAgent(String userAgent) {
      this.userAgent = userAgent;
      return this;
    }

    /** The path the API lives under ({@code /api/v1}), to recognise operations by their path. */
    public Builder basePath(String basePath) {
      this.basePath = basePath;
      return this;
    }

    public Builder maxRetries(int maxRetries) {
      if (maxRetries < 0) throw new IllegalArgumentException("maxRetries must be 0 or more");
      this.maxRetries = maxRetries;
      return this;
    }

    /** A {@code Retry-After} longer than this is not waited for: the error is thrown instead. */
    public Builder maxRetryAfter(Duration maxRetryAfter) {
      this.maxRetryAfter = Objects.requireNonNull(maxRetryAfter);
      return this;
    }

    public Builder sleeper(Sleeper sleeper) {
      this.sleeper = Objects.requireNonNull(sleeper);
      return this;
    }

    /** A source of numbers in [0, 1) for the jitter. */
    public Builder random(DoubleSupplier random) {
      this.random = Objects.requireNonNull(random);
      return this;
    }

    public Builder idempotencyKeys(Supplier<String> idempotencyKeys) {
      this.idempotencyKeys = Objects.requireNonNull(idempotencyKeys);
      return this;
    }

    public RetryingHttpClient build() {
      return new RetryingHttpClient(this);
    }
  }

  /** An {@link HttpClient.Builder} that hands out this client, for {@code ApiClient.setHttpClientBuilder}. */
  public HttpClient.Builder asBuilder() {
    return new FixedBuilder(this);
  }

  @Override
  public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler)
      throws IOException, InterruptedException {
    boolean retryable =
        SAFE_METHODS.contains(request.method().toUpperCase(Locale.ROOT))
            || request.headers().firstValue("Idempotency-Key").isPresent()
            || needsKey(request);
    HttpRequest prepared;
    try {
      prepared = prepare(request, retryable && maxRetries > 0);
    } catch (IOException e) {
      throw new ApiConnectionException("Could not read the request body: " + e.getMessage(), e);
    }
    HttpResponse.BodyHandler<Object> keepErrors =
        info ->
            info.statusCode() / 100 == 2
                ? HttpResponse.BodySubscribers.mapping(handler.apply(info), body -> (Object) body)
                : HttpResponse.BodySubscribers.mapping(
                    HttpResponse.BodySubscribers.ofByteArray(), body -> (Object) body);

    int redirects = 0;
    for (int attempt = 0; ; attempt++) {
      boolean canRetry = retryable && attempt < maxRetries;
      HttpResponse<Object> response;
      try {
        response = delegate.send(prepared, keepErrors);
      } catch (IOException e) {
        if (!canRetry) {
          throw new ApiConnectionException(
              "No answer from " + prepared.method() + " " + prepared.uri().getPath()
                  + " after " + (attempt + 1) + " attempt(s): " + e.getClass().getSimpleName()
                  + (e.getMessage() == null ? "" : ": " + e.getMessage()),
              e);
        }
        sleeper.sleep(backoff(attempt));
        continue;
      }

      int status = response.statusCode();
      if (status / 100 == 2) {
        return new TypedResponse<>(response);
      }
      Optional<String> location = response.headers().firstValue("Location");
      if (REDIRECT_STATUSES.contains(status) && location.isPresent()
          && "GET".equalsIgnoreCase(prepared.method()) && redirects < MAX_REDIRECTS) {
        // download_claim_pack answers with a redirect to a signed storage link.
        prepared = redirect(prepared, prepared.uri().resolve(location.get()));
        redirects++;
        attempt--; // a redirect is not a retry
        continue;
      }
      byte[] body = (byte[]) response.body();
      if (canRetry && shouldRetry(status, body)) {
        Optional<Duration> retryAfter = RetryAfter.parse(response.headers());
        if (retryAfter.isEmpty() || retryAfter.get().compareTo(maxRetryAfter) <= 0) {
          sleeper.sleep(retryAfter.isPresent() ? retryAfter.get() : backoff(attempt));
          continue;
        }
      }
      throw TrackberryException.fromResponse(status, response.headers(), body);
    }
  }

  /**
   * The request a redirect leads to: a GET of the new location. Off the API's own origin (a signed
   * storage link) it carries none of the API's headers, the token least of all.
   */
  static HttpRequest redirect(HttpRequest from, URI to) {
    boolean sameOrigin =
        Objects.equals(from.uri().getScheme(), to.getScheme())
            && Objects.equals(from.uri().getRawAuthority(), to.getRawAuthority());
    Set<String> apiHeaders = Set.of("authorization", "trackberry-version", "idempotency-key");
    return HttpRequest.newBuilder(
            from, (name, value) -> sameOrigin || !apiHeaders.contains(name.toLowerCase(Locale.ROOT)))
        .uri(to)
        .GET()
        .build();
  }

  private static boolean shouldRetry(int status, byte[] body) {
    if (RETRY_STATUSES.contains(status)) return true;
    return status == 409 && body != null
        && IN_PROGRESS.matcher(new String(body, java.nio.charset.StandardCharsets.UTF_8)).find();
  }

  /** Full jitter: a random wait between 0 and min(30 s, 0.5 s * 2^attempt). */
  Duration backoff(int attempt) {
    long ceiling = BASE_DELAY.toMillis() << Math.min(attempt, 16);
    ceiling = Math.min(ceiling, MAX_DELAY.toMillis());
    return Duration.ofMillis((long) (random.getAsDouble() * ceiling));
  }

  HttpRequest prepare(HttpRequest request) throws IOException, InterruptedException {
    return prepare(request, true);
  }

  private boolean needsKey(HttpRequest request) {
    String method = request.method().toUpperCase(Locale.ROOT);
    return !SAFE_METHODS.contains(method)
        && request.headers().firstValue("Idempotency-Key").isEmpty()
        && !keepsOwnKeyHandling(method, request.uri());
  }

  /** Adds the client's headers; with {@code buffer}, reads the body once so a retry can resend it. */
  HttpRequest prepare(HttpRequest request, boolean buffer) throws IOException, InterruptedException {
    HttpRequest.Builder builder = HttpRequest.newBuilder(request, (name, value) -> true);
    HttpHeaders headers = request.headers();
    if (authorization != null && headers.firstValue("Authorization").isEmpty()) {
      builder.setHeader("Authorization", authorization);
    }
    if (apiVersion != null && headers.firstValue("Trackberry-Version").isEmpty()) {
      builder.setHeader("Trackberry-Version", apiVersion);
    }
    if (userAgent != null && headers.firstValue("User-Agent").isEmpty()) {
      builder.setHeader("User-Agent", userAgent);
    }
    if (needsKey(request)) {
      builder.setHeader("Idempotency-Key", idempotencyKeys.get());
    }
    Optional<HttpRequest.BodyPublisher> publisher = request.bodyPublisher();
    if (buffer && publisher.isPresent() && publisher.get().contentLength() != 0) {
      builder.method(request.method(), HttpRequest.BodyPublishers.ofByteArray(readAll(publisher.get())));
    }
    return builder.build();
  }

  private boolean keepsOwnKeyHandling(String method, URI uri) {
    if (!"POST".equals(method)) return false;
    String path = uri.getRawPath() == null ? "" : uri.getRawPath();
    if (!basePath.isEmpty() && path.startsWith(basePath)) path = path.substring(basePath.length());
    return OWN_KEY_HANDLING.matcher(path).matches();
  }

  private static byte[] readAll(HttpRequest.BodyPublisher publisher)
      throws IOException, InterruptedException {
    CompletableFuture<byte[]> done = new CompletableFuture<>();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    publisher.subscribe(
        new Flow.Subscriber<ByteBuffer>() {
          @Override
          public void onSubscribe(Flow.Subscription subscription) {
            subscription.request(Long.MAX_VALUE);
          }

          @Override
          public void onNext(ByteBuffer item) {
            byte[] chunk = new byte[item.remaining()];
            item.get(chunk);
            synchronized (out) {
              out.write(chunk, 0, chunk.length);
            }
          }

          @Override
          public void onError(Throwable error) {
            done.completeExceptionally(error);
          }

          @Override
          public void onComplete() {
            synchronized (out) {
              done.complete(out.toByteArray());
            }
          }
        });
    try {
      return done.get();
    } catch (ExecutionException e) {
      Throwable cause = e.getCause();
      if (cause instanceof IOException) throw (IOException) cause;
      throw new IOException("Could not read the request body", cause);
    }
  }

  @Override
  public <T> CompletableFuture<HttpResponse<T>> sendAsync(
      HttpRequest request, HttpResponse.BodyHandler<T> handler) {
    // Not the delegate's executor: send() blocks while it waits, and the delegate needs its own
    // threads to finish each response.
    return CompletableFuture.supplyAsync(
        () -> {
          try {
            return send(request, handler);
          } catch (IOException e) {
            throw new CompletionException(e);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CompletionException(e);
          }
        },
        ASYNC);
  }

  @Override
  public <T> CompletableFuture<HttpResponse<T>> sendAsync(
      HttpRequest request,
      HttpResponse.BodyHandler<T> handler,
      HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
    return sendAsync(request, handler);
  }

  @Override
  public Optional<CookieHandler> cookieHandler() {
    return delegate.cookieHandler();
  }

  @Override
  public Optional<Duration> connectTimeout() {
    return delegate.connectTimeout();
  }

  @Override
  public Redirect followRedirects() {
    return delegate.followRedirects();
  }

  @Override
  public Optional<ProxySelector> proxy() {
    return delegate.proxy();
  }

  @Override
  public SSLContext sslContext() {
    return delegate.sslContext();
  }

  @Override
  public SSLParameters sslParameters() {
    return delegate.sslParameters();
  }

  @Override
  public Optional<Authenticator> authenticator() {
    return delegate.authenticator();
  }

  @Override
  public Version version() {
    return delegate.version();
  }

  @Override
  public Optional<Executor> executor() {
    return delegate.executor();
  }

  @Override
  public String toString() {
    // Never the token.
    return "RetryingHttpClient[maxRetries=" + maxRetries + ", apiVersion=" + apiVersion + "]";
  }

  /** A 2xx answer, typed back to what the caller's body handler produced. */
  private static final class TypedResponse<T> implements HttpResponse<T> {
    private final HttpResponse<Object> response;

    TypedResponse(HttpResponse<Object> response) {
      this.response = response;
    }

    @Override
    public int statusCode() {
      return response.statusCode();
    }

    @Override
    public HttpRequest request() {
      return response.request();
    }

    @Override
    public Optional<HttpResponse<T>> previousResponse() {
      return Optional.empty();
    }

    @Override
    public HttpHeaders headers() {
      return response.headers();
    }

    @Override
    @SuppressWarnings("unchecked")
    public T body() {
      return (T) response.body();
    }

    @Override
    public Optional<SSLSession> sslSession() {
      return response.sslSession();
    }

    @Override
    public URI uri() {
      return response.uri();
    }

    @Override
    public Version version() {
      return response.version();
    }
  }

  /** Hands out one client; the generated ApiClient only ever calls {@link #build()}. */
  private static final class FixedBuilder implements HttpClient.Builder {
    private final HttpClient client;

    FixedBuilder(HttpClient client) {
      this.client = client;
    }

    @Override
    public HttpClient build() {
      return client;
    }

    private static UnsupportedOperationException configureTheDelegate() {
      return new UnsupportedOperationException(
          "Configure the HttpClient passed to Trackberry.builder().httpClient(...) instead");
    }

    @Override
    public HttpClient.Builder cookieHandler(CookieHandler cookieHandler) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder connectTimeout(Duration duration) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder sslContext(SSLContext sslContext) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder sslParameters(SSLParameters sslParameters) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder executor(Executor executor) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder followRedirects(Redirect policy) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder version(Version version) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder priority(int priority) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder proxy(ProxySelector proxySelector) {
      throw configureTheDelegate();
    }

    @Override
    public HttpClient.Builder authenticator(Authenticator authenticator) {
      throw configureTheDelegate();
    }
  }
}
