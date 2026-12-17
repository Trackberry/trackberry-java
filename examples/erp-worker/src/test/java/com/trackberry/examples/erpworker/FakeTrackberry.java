package com.trackberry.examples.erpworker;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A loopback HTTP server that plays Trackberry: answers are scripted per "METHOD /path" (the base
 * path /api/v1 is added for you) and every request is recorded. The last answer of a route repeats.
 * No network leaves the machine.
 */
final class FakeTrackberry implements AutoCloseable {
  record Answer(int status, String body) {}

  record Recorded(String method, String path, String query, String body, Map<String, String> headers) {
    String header(String name) {
      return headers.get(name.toLowerCase());
    }
  }

  static Answer json(int status, String body) {
    return new Answer(status, body);
  }

  static Answer error(int status, String type, String code) {
    return new Answer(status,
        "{\"error\":{\"type\":\"" + type + "\",\"code\":\"" + code + "\",\"message\":\"" + code + "\",\"param\":null}}");
  }

  private final HttpServer server;
  private final Map<String, Deque<Answer>> routes = new ConcurrentHashMap<>();
  /** Runs on every request, for tests that need time to pass during a pass. */
  volatile Runnable onRequest = () -> {};
  final List<Recorded> requests = Collections.synchronizedList(new ArrayList<>());

  FakeTrackberry() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", this::handle);
    server.start();
  }

  /** Scripts the answers of a route, in order; the last one repeats. */
  FakeTrackberry on(String method, String path, Answer... answers) {
    Deque<Answer> queue = new ArrayDeque<>(List.of(answers));
    routes.put(method + " /api/v1" + path, queue);
    return this;
  }

  String baseUrl() {
    return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1";
  }

  /** The requests that matched "METHOD /path" (without the base path), in order. */
  List<Recorded> to(String method, String path) {
    synchronized (requests) {
      return requests.stream().filter(r -> r.method().equals(method) && r.path().equals("/api/v1" + path)).toList();
    }
  }

  private void handle(HttpExchange exchange) throws IOException {
    byte[] body = exchange.getRequestBody().readAllBytes();
    onRequest.run();
    Map<String, String> headers = new java.util.HashMap<>();
    exchange.getRequestHeaders().forEach((k, v) -> headers.put(k.toLowerCase(), v.get(0)));
    String path = exchange.getRequestURI().getRawPath();
    String rawQuery = exchange.getRequestURI().getRawQuery();
    // Decoded, so a test reads updated_after=...T09:55:00Z and erp_status=a,b as written.
    String query = rawQuery == null ? null : java.net.URLDecoder.decode(rawQuery, StandardCharsets.UTF_8);
    requests.add(new Recorded(exchange.getRequestMethod(), path, query,
        new String(body, StandardCharsets.UTF_8), headers));

    Deque<Answer> queue = routes.get(exchange.getRequestMethod() + " " + path);
    Answer answer;
    if (queue == null) {
      answer = error(500, "api_error", "unscripted_route");
    } else {
      synchronized (queue) {
        answer = queue.size() > 1 ? queue.poll() : queue.peek();
      }
    }
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.getResponseHeaders().add("X-Request-Id", "req_test");
    byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(answer.status(), bytes.length);
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
