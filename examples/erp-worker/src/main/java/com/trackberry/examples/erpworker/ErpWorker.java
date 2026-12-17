package com.trackberry.examples.erpworker;

import com.trackberry.AuthenticationException;
import com.trackberry.InvalidRequestException;
import com.trackberry.NotFoundException;
import com.trackberry.PermissionException;
import com.trackberry.RateLimitException;
import com.trackberry.Trackberry;
import com.trackberry.TrackberryException;
import com.trackberry.client.ApiException;
import com.trackberry.client.api.ShipmentActionsApi;
import com.trackberry.client.api.ShipmentsApi;
import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.ErpExport;
import com.trackberry.client.model.RecordErpExportRequest;
import com.trackberry.client.model.ReportErpImportFailedRequest;
import com.trackberry.client.model.ReportErpImportFailedRequestErrorsInner;
import com.trackberry.client.model.Shipment;
import com.trackberry.client.model.ShipmentList;
import java.lang.System.Logger.Level;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The sync loop between a Trackberry organization and an {@link Erp}. Two polls, both safe to run
 * as often as you like and to stop at any moment:
 *
 * <ul>
 *   <li>{@link #workPoll()} imports the shipments that are ready (or changed after an import).
 *   <li>{@link #datesPoll()} keeps the dates of the shipments already imported up to date.
 * </ul>
 *
 * One bad shipment never blocks the others: its failure is logged and it is tried again next pass.
 * A pass ends early (cursor unchanged) when the list fails, on a 429, or after 3 shipments in a row
 * fail on the server or the network. A 401 or 403 is thrown: a token that does not work cannot be
 * fixed by trying again.
 *
 * <p>What the client already does for you: it retries 429 (waiting for Retry-After), 502, 503, 504,
 * timeouts and a key that is still in progress. It does not retry a 500. What reaches this class is
 * what is left after those retries.
 */
public final class ErpWorker {
  private static final System.Logger LOG = System.getLogger("erp-worker");

  /** What happened to one shipment in a pass. */
  enum Outcome {
    /** Dealt with: do not look at this version of it again. */
    DONE,
    /** Not now, and not an error: looked at again every pass (it is in the state's `waiting`). */
    WAITING,
    /** An error to try again: it goes to the end of `waiting`; the cursor still moves on. */
    RETRY
  }

  private enum ExportResult { EXPORTED, NOT_READY, CHANGED, UNKNOWN_VERSION }

  /** A call to the generated client, which declares the checked ApiException. */
  private interface Call<T> {
    T run() throws ApiException;
  }

  /** Ends the pass: the API is down or limiting us, not one shipment at fault. */
  private static final class PassStopped extends RuntimeException {
    PassStopped(String message) {
      super(message);
    }
  }

  private final Trackberry client;
  private final Erp erp;
  private final WorkerState state;
  private final Clock clock;
  private int serverFailuresInARow;

  public ErpWorker(Trackberry client, Erp erp, WorkerState state, Clock clock) {
    this.client = client;
    this.erp = erp;
    this.state = state;
    this.clock = clock;
  }

  // ------------------------------------------------------------------ the work poll

  /**
   * One pass. Returns true when it finished and nothing needs another try, false when it was cut
   * short or some shipment ended in {@link Outcome#RETRY} (a {@code --once} run exits 1 then).
   */
  public boolean workPoll() {
    // Taken before the first request: anything saved after this moment is listed again next time.
    Instant startedAt = now();
    if (state.datesCursor() == null) {
      // First run. Set it before importing anything, so the dates poll covers every change from now on.
      state.setDatesCursor(startedAt);
      state.save();
    }
    serverFailuresInARow = 0; // per pass: a failure streak of an earlier pass is not this pass's
    Set<String> looked = new HashSet<>();
    boolean retried = false;
    try {
      // On the first run there is no cursor and no updated_after: everything waiting is imported.
      for (Shipment shipment : list(List.of("ready", "changed_since_export"), state.workCursor())) {
        // One already in `waiting` is left to the waiting phase, which reads it by id: a few bad
        // neighbours in the list must not block older shipments pass after pass.
        if (state.waiting().contains(shipment.getId())) continue;
        looked.add(shipment.getId());
        // Skip a shipment only when this exact version was processed. Never by id alone.
        if (shipment.getUpdatedAt().toInstant().toString().equals(state.seen(shipment.getId()))) continue;
        retried |= attempt(shipment.getId(), shipment) == Outcome.RETRY;
      }
      // Then the shipments we owe an answer: the server does not always move updated_at when what
      // we wait for happens (an admin confirms corrected figures, a blocking check clears), so
      // listing alone would never show them again.
      for (String id : List.copyOf(state.waiting())) {
        if (looked.add(id)) retried |= attempt(id, null) == Outcome.RETRY;
      }
    } catch (AuthenticationException | PermissionException e) {
      throw e;
    } catch (PassStopped e) {
      LOG.log(Level.WARNING, "Work pass stopped, cursor unchanged: {0}", e.getMessage());
      return false;
    } catch (TrackberryException e) {
      LOG.log(Level.WARNING, "The list failed, work pass stopped, cursor unchanged: {0}", describe(e));
      return false;
    }
    // The pass finished, so the cursor moves, Retry or not: a shipment to retry is in `waiting`
    // (saved before this point), so it does not need the cursor held. Holding it would make one
    // permanent failure lengthen every later list and keep `seen` from ever being pruned.
    state.advanceWorkCursor(startedAt);
    state.save();
    return !retried;
  }

  /** Works on one shipment and records the outcome. Never throws for one shipment's trouble. */
  private Outcome attempt(String id, Shipment listed) {
    String updatedAt = null;
    String stopPass = null;
    Outcome outcome;
    try {
      Shipment shipment = listed != null ? listed : call(() -> client.shipments().getShipment(
          ShipmentsApi.APIGetShipmentRequest.newBuilder().id(id).build()));
      updatedAt = shipment.getUpdatedAt().toInstant().toString();
      outcome = process(shipment);
      serverFailuresInARow = 0;
    } catch (AuthenticationException | PermissionException e) {
      throw e; // a token cannot be fixed by trying again
    } catch (RateLimitException e) {
      LOG.log(Level.WARNING, "Rate limited on shipment {0}: {1}", id, describe(e));
      outcome = Outcome.RETRY;
      stopPass = "rate limited";
    } catch (NotFoundException e) {
      outcome = "resource_missing".equals(e.getCode()) ? gone(id, e) : Outcome.RETRY;
      if (outcome == Outcome.RETRY) LOG.log(Level.WARNING, "Shipment {0}: a 404 to retry: {1}", id, describe(e));
    } catch (TrackberryException e) {
      LOG.log(Level.WARNING, "Trackberry failed for shipment {0}, will retry: {1}", id, describe(e));
      // A 4xx is about this shipment. A 5xx, a timeout or no connection three times in a row means the API is down.
      if (e.getStatusCode() >= 400 && e.getStatusCode() < 500) serverFailuresInARow = 0;
      else if (++serverFailuresInARow >= 3) stopPass = "3 shipments in a row failed with server or network errors";
      outcome = Outcome.RETRY;
    } catch (RuntimeException e) {
      // The integrator's Erp or the disk, not Trackberry.
      LOG.log(Level.ERROR, "The ERP (or the worker's own files) failed for shipment " + id + ", will retry", e);
      outcome = Outcome.RETRY;
    }
    if (outcome == Outcome.DONE) {
      if (updatedAt != null) state.markSeen(id, updatedAt);
      state.removeWaiting(id);
    } else {
      // To the END of the queue, so a few permanent failures at the head cannot hide the healthy
      // shipments behind them. Saved before the pass is cut short, the last failure included.
      state.removeWaiting(id);
      state.addWaiting(id);
    }
    state.save(); // after each shipment, so a crash loses little
    if (stopPass != null) throw new PassStopped(stopPass);
    return outcome;
  }

  /** Deleted or merged. Do not delete the ERP's record: a person decides. */
  private Outcome gone(String id, TrackberryException e) {
    try {
      LOG.log(Level.WARNING, "Shipment {0} is gone from Trackberry{1}. {2}", id,
          erp.find(id).map(r -> " but the ERP holds " + r.erpReference() + ": check it by hand").orElse(""), describe(e));
      return Outcome.DONE;
    } catch (RuntimeException erpFailure) {
      LOG.log(Level.ERROR, "The ERP failed while handling gone shipment " + id + ", will retry", erpFailure);
      return Outcome.RETRY;
    }
  }

  private Outcome process(Shipment shipment) {
    String id = shipment.getId();
    ErpRecord record = erp.find(id).orElse(null);

    if (Boolean.TRUE.equals(shipment.getArchived())) {
      // Lists leave archived shipments out, but reading by id (from `waiting`) returns them. Someone
      // archived it: do not import, update or export it. A person decides about an existing record.
      LOG.log(Level.WARNING, "Shipment {0} was archived in Trackberry{1}", id,
          record == null ? "" : " but the ERP holds " + record.erpReference() + ": check it by hand");
      return Outcome.DONE;
    }

    if (record != null && !record.recorded()) {
      // The last run stopped between writing the record and telling Trackberry (or before the
      // ERP marked it recorded). Do not read or write anything: send the version that was stored.
      switch (export(record)) {
        case EXPORTED: return Outcome.DONE;
        case NOT_READY: return Outcome.WAITING;
        default: break; // the figures moved on: read them again and update
      }
    }

    ErpConsignment consignment = call(() -> client.shipments().getErpConsignment(
        ShipmentsApi.APIGetErpConsignmentRequest.newBuilder().shipmentId(id).grouping("pallet_lines").build()));
    String status = consignment.getReviewStatus();
    if (!"ready".equals(status) && !"changed_since_export".equals(status)) {
      if ("exported".equals(status) && record == null) {
        // Trackberry believes the ERP has it, and the ERP has no record. Never drop it silently.
        LOG.log(Level.WARNING, "Shipment {0} is exported in Trackberry but the ERP has no record of it: check by hand", id);
      }
      return Outcome.DONE; // moved on since the list (a status change moves updated_at)
    }
    if (record == null && "changed_since_export".equals(status)) {
      // Trackberry says the ERP has it and the ERP does not. Creating it could make a duplicate.
      LOG.log(Level.WARNING, "Shipment {0} was exported but the ERP has no record of it: a person decides", id);
      return Outcome.DONE;
    }

    List<ErpError> errors = erp.validate(shipment, consignment);
    if (!errors.isEmpty()) {
      // Every error in one call (the new report replaces the last one), and create nothing.
      reportImportFailed(id, errors);
      return Outcome.DONE;
    }

    // From here the ERP changes. Remember we owe Trackberry an answer BEFORE writing, so a crash at
    // any point up to MarkRecorded (even after Trackberry answered) is picked up on the next pass.
    state.addWaiting(id);
    state.save();
    record = record != null ? erp.update(record, shipment, consignment) : erp.create(shipment, consignment);
    switch (export(record)) {
      case EXPORTED: return Outcome.DONE;
      case UNKNOWN_VERSION: return Outcome.RETRY;
      default: return Outcome.WAITING; // CHANGED: corrected while importing; NOT_READY: needs a person first
    }
  }

  /**
   * Tells Trackberry the ERP holds this record's figures.
   *
   * <p>No Idempotency-Key of our own, on purpose. A key built from the shipment and the version
   * ("export-shp_812-v3") looks safe but Trackberry keeps the first answer to a key for 24 hours,
   * errors included: it would keep replaying erp_not_ready after someone confirmed the shipment,
   * and replay an old success when the figures go A, B, A. record_erp_export is already safe to
   * repeat, and the client gives every call its own key for its own retries.
   */
  private ExportResult export(ErpRecord record) {
    if (record.figuresVersion() == null || record.figuresVersion().isBlank()) {
      return ExportResult.UNKNOWN_VERSION; // the API requires one; nothing to send
    }
    try {
      ErpExport answer = call(() -> client.shipmentActions().recordErpExport(
          ShipmentActionsApi.APIRecordErpExportRequest.newBuilder()
              .shipmentId(record.shipmentId())
              .recordErpExportRequest(new RecordErpExportRequest()
                  .figuresVersion(record.figuresVersion())
                  .erpReference(record.erpReference()))
              .build()));
      // Any 200 means Trackberry recorded it, even when the figures changed meanwhile.
      erp.markRecorded(record);
      return "changed_since_export".equals(answer.getReviewStatus()) ? ExportResult.CHANGED : ExportResult.EXPORTED;
    } catch (InvalidRequestException e) {
      switch (String.valueOf(e.getCode())) {
        case "erp_not_ready":
          return ExportResult.NOT_READY;
        case "unknown_figures_version":
        case "figures_version_required":
          return ExportResult.UNKNOWN_VERSION;
        default:
          throw e;
      }
    }
  }

  private void reportImportFailed(String shipmentId, List<ErpError> errors) {
    if (errors.size() > 500) {
      LOG.log(Level.WARNING, "Shipment {0}: {1} errors, sending 500 and leaving out {2}", shipmentId, errors.size(), errors.size() - 500);
    }
    ReportErpImportFailedRequest request = new ReportErpImportFailedRequest();
    for (ErpError error : errors.stream().limit(500).toList()) { // the API takes 1 to 500
      ReportErpImportFailedRequestErrorsInner entry = new ReportErpImportFailedRequestErrorsInner()
          .code(codeOf(error.code()))
          .message(error.message().length() > 500 ? error.message().substring(0, 500) : error.message());
      if (error.packingLineId() != null) {
        // Set even when null: the explicit nulls say "the ERP saw no code for this line".
        entry.packingLineId(error.packingLineId())
            .articleCode(error.articleCode())
            .subArticleCode(error.subArticleCode());
      }
      request.addErrorsItem(entry);
    }
    call(() -> client.shipmentActions().reportErpImportFailed(
        ShipmentActionsApi.APIReportErpImportFailedRequest.newBuilder()
            .shipmentId(shipmentId).reportErpImportFailedRequest(request).build()));
    LOG.log(Level.INFO, "Shipment {0}: reported {1} import error(s)", shipmentId, Math.min(errors.size(), 500));
  }

  private static ReportErpImportFailedRequestErrorsInner.CodeEnum codeOf(String code) {
    ReportErpImportFailedRequestErrorsInner.CodeEnum known =
        ReportErpImportFailedRequestErrorsInner.CodeEnum.fromValue(code);
    return known == ReportErpImportFailedRequestErrorsInner.CodeEnum.UNKNOWN_DEFAULT_OPEN_API
        ? ReportErpImportFailedRequestErrorsInner.CodeEnum.OTHER : known;
  }

  // ------------------------------------------------------------------ the dates poll

  /** Never calls erp_export: a date change is not a new import. */
  public boolean datesPoll() {
    Instant startedAt = now();
    if (state.datesCursor() == null) {
      // First run: nothing was imported by this worker before, so look back only the overlap.
      state.setDatesCursor(startedAt);
      state.save();
    }
    boolean clean = true;
    try {
      for (Shipment shipment : list(List.of("exported"), state.datesCursor())) {
        try {
          Optional<ErpRecord> record = erp.find(shipment.getId());
          if (record.isPresent() && erp.updateDates(record.get(), shipment)) {
            LOG.log(Level.INFO, "Shipment {0}: dates updated", shipment.getId());
          }
        } catch (RuntimeException e) {
          LOG.log(Level.ERROR, "The ERP failed for shipment " + shipment.getId() + ", dates will be retried", e);
          clean = false; // holds the cursor, and the next shipment goes on
        }
      }
    } catch (AuthenticationException | PermissionException e) {
      throw e;
    } catch (TrackberryException e) {
      LOG.log(Level.WARNING, "Dates pass stopped, cursor unchanged: {0}", describe(e));
      return false;
    }
    if (clean) {
      state.setDatesCursor(startedAt);
      state.save();
    }
    return clean;
  }

  // ------------------------------------------------------------------ helpers

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.SECONDS);
  }

  /** Every shipment with these ERP statuses, all pages, changed since the cursor (minus the overlap). */
  private Iterable<Shipment> list(List<String> erpStatus, Instant cursor) {
    ShipmentsApi.APIListShipmentsRequest.Builder request =
        ShipmentsApi.APIListShipmentsRequest.newBuilder().erpStatus(erpStatus).limit(100);
    if (cursor != null) request.updatedAfter(cursor.minus(WorkerState.OVERLAP).toString());
    return client.listAll(
        after -> client.shipments().listShipments(request.startingAfter(after).build()),
        ShipmentList::getData,
        ShipmentList::getHasMore);
  }

  private static <T> T call(Call<T> call) {
    try {
      return call.run();
    } catch (ApiException e) {
      throw TrackberryException.fromApiException(e); // an answer that could not be read
    }
  }

  /** Every API error is logged with its request id: quote it to support. */
  private static String describe(TrackberryException e) {
    return "HTTP " + e.getStatusCode() + " " + e.getCode() + " (param " + e.getParam() + ", request id "
        + e.getRequestId() + "): " + e.getMessage();
  }
}
