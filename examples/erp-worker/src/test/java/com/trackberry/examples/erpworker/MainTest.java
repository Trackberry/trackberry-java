package com.trackberry.examples.erpworker;

import static com.trackberry.examples.erpworker.FakeTrackberry.error;
import static com.trackberry.examples.erpworker.FakeTrackberry.json;
import static com.trackberry.examples.erpworker.Fixtures.consignment;
import static com.trackberry.examples.erpworker.Fixtures.export;
import static com.trackberry.examples.erpworker.Fixtures.line;
import static com.trackberry.examples.erpworker.Fixtures.list;
import static com.trackberry.examples.erpworker.Fixtures.shipment;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {
  @TempDir Path dir;
  FakeTrackberry server;
  ByteArrayOutputStream stderr = new ByteArrayOutputStream();

  @BeforeEach
  void start() throws Exception {
    server = new FakeTrackberry();
  }

  @AfterEach
  void stop() {
    server.close();
  }

  int run(Map<String, String> env, String... args) {
    return Main.run(args, env, Clock.systemUTC(), new PrintStream(stderr, true, StandardCharsets.UTF_8));
  }

  Map<String, String> env() {
    return Map.of("TRACKBERRY_API_TOKEN", "tb_test_token", "TRACKBERRY_BASE_URL", server.baseUrl());
  }

  String[] once() {
    return new String[] {"--once", "--state", dir.resolve("state.json").toString(), "--erp", dir.resolve("erp.json").toString()};
  }

  String errors() {
    return stderr.toString(StandardCharsets.UTF_8);
  }

  @Test
  void withoutATokenItSaysSoAndExitsWithOne() {
    assertEquals(1, run(Map.of(), once()));

    assertTrue(errors().contains("TRACKBERRY_API_TOKEN is not set"), errors());
    assertEquals(0, server.requests.size());
  }

  @Test
  void aProductionOrganizationIsRefusedBeforeAnythingElseHappens() {
    server.on("GET", "/organization", json(200, "{\"object\":\"organization\",\"id\":\"org_1\",\"sandbox\":false}"));

    assertEquals(1, run(env(), once()));

    assertTrue(errors().contains("only runs against an ERP sandbox"), errors());
    assertEquals(1, server.requests.size());
    assertTrue(!Files.exists(dir.resolve("erp.json")));
  }

  @Test
  void aRefusedTokenExitsWithOne() {
    server.on("GET", "/organization", error(401, "authentication_error", "invalid_token"));

    assertEquals(1, run(env(), once()));

    assertTrue(errors().contains("refused the token"), errors());
    assertTrue(errors().contains("req_test"), errors());
  }

  @Test
  void aUsageErrorExitsWithTwo() {
    assertEquals(2, run(env(), "--nope"));
  }

  @Test
  void onceRunsBothPollsInASandboxAndExitsWithZero() {
    server.on("GET", "/organization", json(200, "{\"object\":\"organization\",\"id\":\"org_1\",\"sandbox\":true}"))
        .on("GET", "/shipments",
            json(200, list(false, shipment("shp_1", "ready", "2026-12-10T09:58:00Z"))),
            json(200, list(false))) // the dates poll, second
        .on("GET", "/shipments/shp_1/erp_consignment", json(200, consignment("shp_1", "ready", "fv_1", line("pln_1", "A1", "01", 10))))
        .on("POST", "/shipments/shp_1/erp_export", json(200, export("shp_1", "exported")));

    assertEquals(0, run(env(), once()), errors());

    assertTrue(Files.exists(dir.resolve("erp.json")));
    assertTrue(Files.exists(dir.resolve("state.json")));
    assertEquals(1, server.to("POST", "/shipments/shp_1/erp_export").size());
    assertEquals(2, server.to("GET", "/shipments").size()); // the work poll, then the dates poll
  }

  @Test
  void onceExitsWithOneWhenAPassIsCutShort() {
    server.on("GET", "/organization", json(200, "{\"object\":\"organization\",\"id\":\"org_1\",\"sandbox\":true}"))
        .on("GET", "/shipments", error(503, "api_error", "unavailable"));

    assertEquals(1, run(env(), once()));
  }

  @Test
  void aStateOrDemoFileWithWrongContentStopsWithAMessageNamingIt() throws Exception {
    for (String file : new String[] {"state.json", "erp.json"}) {
      for (String content : new String[] {"null", "{}", "{\"workCursor\":\"yesterday\"}"}) {
        if (file.equals("state.json") && content.equals("{}")) continue; // an empty state is a first run
        Files.writeString(dir.resolve("state.json"), "{}");
        Files.writeString(dir.resolve("erp.json"), "{\"counter\":0,\"records\":{}}");
        Files.writeString(dir.resolve(file), content);
        stderr.reset();

        assertEquals(1, run(env(), once()), file + " " + content);

        assertTrue(errors().contains(file), errors());
        assertTrue(!errors().contains("Exception"), errors());
      }
    }
  }
}
