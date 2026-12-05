package com.trackberry;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A loopback HTTP server that answers from a script and records what it received. No network
 * leaves the machine.
 */
final class StubServer implements AutoCloseable {
  /** One recorded request. */
  static final class Recorded {
    final String method;
    final String path;
    final String query;
    final Map<String, List<String>> headers;
    final byte[] body;

    Recorded(HttpExchange exchange, byte[] body) {
      this.method = exchange.getRequestMethod();
      this.path = exchange.getRequestURI().getRawPath();
      this.query = exchange.getRequestURI().getRawQuery();
      this.headers = new LinkedHashMap<>();
      exchange.getRequestHeaders().forEach((k, v) -> headers.put(k.toLowerCase(), v));
      this.body = body;
    }

    String header(String name) {
      List<String> values = headers.get(name.toLowerCase());
      return values == null || values.isEmpty() ? null : values.get(0);
    }

    String bodyText() {
      return new String(body, StandardCharsets.UTF_8);
    }
  }

  /** One scripted answer. */
  static final class Answer {
    final int status;
    final Map<String, String> headers = new LinkedHashMap<>();
    final String body;
    final boolean drop;

    private Answer(int status, String body, boolean drop) {
      this.status = status;
      this.body = body;
      this.drop = drop;
    }

    Answer header(String name, String value) {
      headers.put(name, value);
      return this;
    }
  }

  static Answer json(int status, String body) {
    return new Answer(status, body, false).header("Content-Type", "application/json");
  }

  static Answer error(int status, String type, String code, String message) {
    return json(
            status,
            "{\"error\":{\"type\":\"" + type + "\",\"code\":\"" + code + "\",\"message\":\"" + message
                + "\",\"param\":null}}")
        .header("X-Request-Id", "req_" + status);
  }

  /** Closes the connection without answering: the client sees an IOException. */
  static Answer drop() {
    return new Answer(0, null, true);
  }

  private final HttpServer server;
  private final ConcurrentLinkedQueue<Answer> script = new ConcurrentLinkedQueue<>();
  final List<Recorded> requests = Collections.synchronizedList(new ArrayList<>());

  StubServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", this::handle);
    server.start();
  }

  StubServer answer(Answer... answers) {
    for (Answer answer : answers) script.add(answer);
    return this;
  }

  String baseUrl() {
    return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1";
  }

  /** A client against this server that records its sleeps instead of sleeping. */
  Trackberry client(List<Duration> sleeps) {
    return Trackberry.builder()
        .token("tb_test_token")
        .baseUrl(baseUrl())
        .retryTuning(http -> http.sleeper(sleeps::add).random(() -> 0.5))
        .build();
  }

  Recorded request(int index) {
    return requests.get(index);
  }

  private void handle(HttpExchange exchange) throws IOException {
    byte[] body = exchange.getRequestBody().readAllBytes();
    requests.add(new Recorded(exchange, body));
    Answer answer = script.poll();
    if (answer == null) answer = error(500, "api_error", "unscripted", "No scripted answer left");
    if (answer.drop) {
      exchange.close();
      return;
    }
    answer.headers.forEach((k, v) -> exchange.getResponseHeaders().add(k, v));
    byte[] bytes = answer.body == null ? new byte[0] : answer.body.getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(answer.status, bytes.length == 0 ? -1 : bytes.length);
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
