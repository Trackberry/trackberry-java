package com.trackberry.examples.erpworker;

import static com.trackberry.examples.erpworker.FakeTrackberry.error;
import static com.trackberry.examples.erpworker.FakeTrackberry.json;
import static com.trackberry.examples.erpworker.Fixtures.list;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The real program in a child JVM against the fake server: stopping must really stop. (The loop
 * waits five minutes between passes, so a hang shows as a timeout here, not as a slow test.)
 */
class MainProcessTest {
  @TempDir Path dir;
  FakeTrackberry server;
  Process child;

  @BeforeEach
  void start() throws Exception {
    server = new FakeTrackberry();
    server.on("GET", "/organization", json(200, "{\"object\":\"organization\",\"id\":\"org_1\",\"sandbox\":true}"));
  }

  @AfterEach
  void stop() {
    if (child != null) child.destroyForcibly();
    server.close();
  }

  Path launch() throws Exception {
    Path log = dir.resolve("child.log");
    String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
    ProcessBuilder builder = new ProcessBuilder(
        Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp", classpath,
        Main.class.getName(), "--state", dir.resolve("state.json").toString(), "--erp", dir.resolve("erp.json").toString());
    builder.environment().put("TRACKBERRY_API_TOKEN", "tb_test_token");
    builder.environment().put("TRACKBERRY_BASE_URL", server.baseUrl());
    builder.redirectErrorStream(true).redirectOutput(log.toFile());
    child = builder.start();
    return log;
  }

  void waitForFirstList() throws Exception {
    for (int i = 0; i < 200 && server.to("GET", "/shipments").isEmpty(); i++) Thread.sleep(100);
    assertTrue(!server.to("GET", "/shipments").isEmpty(), "the child never listed shipments");
  }

  @Test
  void sigtermEndsTheLoopPromptlyAndSaysSo() throws Exception {
    server.on("GET", "/shipments", json(200, list(false)));
    Path log = launch();
    waitForFirstList();
    Thread.sleep(300); // let it settle into its five-minute wait

    child.destroy(); // SIGTERM, what Ctrl+C and a service manager send

    assertTrue(child.waitFor(20, TimeUnit.SECONDS), "the process did not exit: " + Files.readString(log));
    assertTrue(Files.readString(log).contains("Stopped."), Files.readString(log));
  }

  @Test
  void aRefusedTokenInTheLoopEndsTheProcessWithOne() throws Exception {
    server.on("GET", "/shipments", error(401, "authentication_error", "invalid_token"));
    Path log = launch();

    assertTrue(child.waitFor(20, TimeUnit.SECONDS), "the process did not exit: " + Files.readString(log));
    assertEquals(1, child.exitValue(), Files.readString(log));
    assertTrue(Files.readString(log).contains("refused the token"), Files.readString(log));
  }
}
