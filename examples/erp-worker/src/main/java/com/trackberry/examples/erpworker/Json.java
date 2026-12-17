package com.trackberry.examples.erpworker;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/** Reads and writes the two small JSON files (the state, the demo ERP). */
final class Json {
  static final ObjectMapper MAPPER = new ObjectMapper()
      .registerModule(new JavaTimeModule())
      .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
      .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .enable(SerializationFeature.INDENT_OUTPUT);

  private Json() {}

  static <T> T read(Path file, Class<T> type, T whenMissing) {
    if (!Files.exists(file)) return whenMissing;
    try {
      T value = MAPPER.readValue(file.toFile(), type);
      if (value == null) throw new IOException("the file holds null");
      return value;
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file + " (" + e.getMessage().lines().findFirst().orElse("") + ")", e);
    }
  }

  /**
   * Writes to a temporary file in the same directory, then renames it over the real one, so a crash
   * leaves the old file or the new one, never half of one.
   */
  static void writeAtomically(Path file, Object value) {
    try {
      Path directory = file.toAbsolutePath().getParent();
      Files.createDirectories(directory);
      Path temporary = Files.createTempFile(directory, file.getFileName().toString(), ".tmp");
      try {
        MAPPER.writeValue(temporary.toFile(), value);
        // Flush to disk before the rename, so a power cut cannot leave a renamed but empty file.
        try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
          channel.force(true);
        }
        try {
          Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
          Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
      } finally {
        Files.deleteIfExists(temporary);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + file, e);
    }
  }
}
