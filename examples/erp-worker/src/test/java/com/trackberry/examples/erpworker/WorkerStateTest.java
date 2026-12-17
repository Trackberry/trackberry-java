package com.trackberry.examples.erpworker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkerStateTest {
  @TempDir Path dir;

  @Test
  void aMissingFileIsAFirstRun() {
    WorkerState state = WorkerState.load(dir.resolve("state.json"));

    assertNull(state.workCursor());
    assertNull(state.datesCursor());
    assertNull(state.seen("shp_1"));
  }

  @Test
  void whatIsSavedIsLoadedAndNoTemporaryFileIsLeftBehind() throws IOException {
    Path file = dir.resolve("state.json");
    WorkerState state = WorkerState.load(file);
    state.markSeen("shp_1", "2026-12-10T09:58:00Z");
    state.advanceWorkCursor(Instant.parse("2026-12-10T10:00:00Z"));
    state.setDatesCursor(Instant.parse("2026-12-10T09:00:00Z"));
    state.addWaiting("shp_2");
    state.save();
    state.save(); // replacing an existing file works too

    WorkerState again = WorkerState.load(file);
    assertEquals(Instant.parse("2026-12-10T10:00:00Z"), again.workCursor());
    assertEquals(Instant.parse("2026-12-10T09:00:00Z"), again.datesCursor());
    assertEquals("2026-12-10T09:58:00Z", again.seen("shp_1"));
    assertEquals(java.util.Set.of("shp_2"), again.waiting());
    try (Stream<Path> files = Files.list(dir)) {
      assertEquals(1, files.count());
    }
  }

  @Test
  void advancingTheCursorForgetsShipmentsThatCannotBeListedAgain() {
    WorkerState state = WorkerState.load(dir.resolve("state.json"));
    state.markSeen("old", "2026-12-10T09:54:59Z"); // before cursor minus five minutes
    state.markSeen("edge", "2026-12-10T09:55:00Z");
    state.markSeen("recent", "2026-12-10T09:59:00Z");

    state.advanceWorkCursor(Instant.parse("2026-12-10T10:00:00Z"));

    assertNull(state.seen("old"));
    assertEquals("2026-12-10T09:55:00Z", state.seen("edge"));
    assertTrue(state.seen("recent") != null);
  }

  @Test
  void validJsonWithWrongContentIsRejectedNamingTheFile() throws IOException {
    for (String content : new String[] {"null", "{\"workCursor\":\"yesterday\"}", "{\"seen\":{\"shp_1\":\"x\"}}", "{\"workCursor\":"}) {
      Path file = dir.resolve("bad.json");
      Files.writeString(file, content);
      java.io.UncheckedIOException e = org.junit.jupiter.api.Assertions.assertThrows(
          java.io.UncheckedIOException.class, () -> WorkerState.load(file), content);
      assertTrue(e.getMessage().contains("bad.json"), e.getMessage());
    }
  }

  @Test
  void anEmptyObjectIsAFirstRun() throws IOException {
    Path file = dir.resolve("state.json");
    Files.writeString(file, "{}");

    assertNull(WorkerState.load(file).workCursor());
  }
}
