package com.trackberry;

import java.util.Objects;

/**
 * The result of syncing one item with {@link ErpSync}: what happened, the product or company as
 * Trackberry has it now, the error when it failed, and the input item so a batch's results map
 * back to what was sent.
 *
 * @param <I> the input type ({@link ErpProduct} or {@link ErpCompany})
 * @param <T> the generated model returned ({@code Product} or {@code Company})
 */
public final class SyncResult<I, T> {
  private final SyncOutcome outcome;
  private final I item;
  private final T entity;
  private final TrackberryException error;

  private SyncResult(SyncOutcome outcome, I item, T entity, TrackberryException error) {
    this.outcome = outcome;
    this.item = item;
    this.entity = entity;
    this.error = error;
  }

  static <I, T> SyncResult<I, T> created(I item, T entity) {
    return new SyncResult<>(SyncOutcome.CREATED, item, entity, null);
  }

  static <I, T> SyncResult<I, T> updated(I item, T entity) {
    return new SyncResult<>(SyncOutcome.UPDATED, item, entity, null);
  }

  static <I, T> SyncResult<I, T> unchanged(I item, T entity) {
    return new SyncResult<>(SyncOutcome.UNCHANGED, item, entity, null);
  }

  static <I, T> SyncResult<I, T> failed(I item, T entity, TrackberryException error) {
    return new SyncResult<>(SyncOutcome.FAILED, item, entity, Objects.requireNonNull(error, "error"));
  }

  /** The same result for another item (the caller's original, when the sync worked on a trimmed copy). */
  SyncResult<I, T> withItem(I other) {
    return new SyncResult<>(outcome, other, entity, error);
  }

  /** What happened. */
  public SyncOutcome getOutcome() {
    return outcome;
  }

  /** The item that was synced, as passed in. */
  public I getItem() {
    return item;
  }

  /**
   * The product or company as Trackberry has it now, or null: nothing exists for a discontinued
   * product that was never created, and a failure before any lookup found one has none. A failed
   * result still carries the record it had reached: the product or company that was found when
   * its PATCH failed, or the company that was created or updated before an alias could not be
   * added.
   */
  public T getEntity() {
    return entity;
  }

  /** The typed error when the outcome is {@link SyncOutcome#FAILED}, otherwise null. */
  public TrackberryException getError() {
    return error;
  }

  /** Whether the outcome is {@link SyncOutcome#FAILED}. */
  public boolean isFailed() {
    return outcome == SyncOutcome.FAILED;
  }

  /** Throws the error when the outcome is {@link SyncOutcome#FAILED}; returns this otherwise. */
  public SyncResult<I, T> throwIfFailed() {
    if (error != null) throw error;
    return this;
  }

  @Override
  public String toString() {
    return "SyncResult[" + outcome + (error == null ? "" : ", " + error.getMessage()) + "]";
  }
}
