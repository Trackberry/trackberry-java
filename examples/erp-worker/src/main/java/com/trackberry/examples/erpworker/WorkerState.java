package com.trackberry.examples.erpworker;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the worker remembers between runs, in a JSON file of its own (not in the ERP: it is about
 * polling, not about shipments).
 *
 * <ul>
 *   <li>{@code workCursor}: every shipment that changed before this moment has been dealt with.
 *   <li>{@code datesCursor}: the same for the dates poll.
 *   <li>{@code seen}: shipment id to the {@code updated_at} last processed. Polls overlap by five
 *       minutes (so a shipment saved a moment after the cursor is not lost), and this is what stops
 *       the overlap from processing the same version twice.
 * </ul>
 */
public final class WorkerState {
  /** Every poll asks for this much before its cursor, so a write that landed late is still listed. */
  static final Duration OVERLAP = Duration.ofMinutes(5);

  private record Data(String workCursor, String datesCursor, Map<String, String> seen) {}

  private final Path file;
  private Instant workCursor;
  private Instant datesCursor;
  private final Map<String, String> seen = new LinkedHashMap<>();

  private WorkerState(Path file) {
    this.file = file;
  }

  /** The state in {@code file}, or an empty state (the first run) when there is no such file. */
  public static WorkerState load(Path file) {
    WorkerState state = new WorkerState(file);
    Data data = Json.read(file, Data.class, null);
    if (data != null) {
      if (data.workCursor() != null) state.workCursor = Instant.parse(data.workCursor());
      if (data.datesCursor() != null) state.datesCursor = Instant.parse(data.datesCursor());
      if (data.seen() != null) state.seen.putAll(data.seen());
    }
    return state;
  }

  /** Null on the first run. */
  public Instant workCursor() {
    return workCursor;
  }

  /** Null until the first poll. */
  public Instant datesCursor() {
    return datesCursor;
  }

  /** The {@code updated_at} last processed for this shipment, or null. */
  public String seen(String shipmentId) {
    return seen.get(shipmentId);
  }

  public void markSeen(String shipmentId, String updatedAt) {
    seen.put(shipmentId, updatedAt);
  }

  /**
   * Moves the work cursor forward. Forgets the shipments whose {@code updated_at} is older than
   * the new cursor minus the overlap: the next poll cannot list them, so they cannot come back.
   */
  public void advanceWorkCursor(Instant to) {
    workCursor = to;
    Instant oldest = to.minus(OVERLAP);
    seen.values().removeIf(updatedAt -> Instant.parse(updatedAt).isBefore(oldest));
  }

  public void setDatesCursor(Instant to) {
    datesCursor = to;
  }

  public void save() {
    Json.writeAtomically(file, new Data(
        workCursor == null ? null : workCursor.toString(),
        datesCursor == null ? null : datesCursor.toString(),
        seen));
  }
}
