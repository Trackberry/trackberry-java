package com.trackberry.examples.erpworker;

import com.trackberry.ApiConnectionException;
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
import java.util.List;
import java.util.Optional;

/**
 * The sync loop between a Trackberry organization and an {@link Erp}. Two polls, both safe to run
 * as often as you like and to stop at any moment:
 *
 * <ul>
 *   <li>{@link #workPoll()} imports the shipments that are ready (or changed after an import).
 *   <li>{@link #datesPoll()} keeps the dates of the shipments already imported up to date.
 * </ul>
 *
 * Both return true when the pass finished, false when an error ended it early (the cursor then did
 * not move, so the next pass picks up where this one stopped). A 401 or 403 is thrown: a token that
 * does not work cannot be fixed by trying again.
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
    /** Not now, and not an error: it comes back, with a new updated_at, when it is ready. */
    WAITING,
    /** An error to try again: keep the cursor so the next pass lists it again. */
    RETRY
  }

  private enum ExportResult { EXPORTED, NOT_READY, CHANGED, UNKNOWN_VERSION }

  /** A call to the generated client, which declares the checked ApiException. */
  private interface Call<T> {
    T run() throws ApiException;
  }

  private final Trackberry client;
  private final Erp erp;
  private final WorkerState state;
  private final Clock clock;

  public ErpWorker(Trackberry client, Erp erp, WorkerState state, Clock clock) {
    this.client = client;
    this.erp = erp;
    this.state = state;
    this.clock = clock;
  }

  // ------------------------------------------------------------------ the work poll

  public boolean workPoll() {
    // Taken before the first request: anything saved after this moment is listed again next time.
    Instant startedAt = now();
    if (state.datesCursor() == null) {
      // First run. Set it before importing anything, so the dates poll covers every change from now on.
      state.setDatesCursor(startedAt);
      state.save();
    }
    Instant cursor = state.workCursor();
    boolean clean = true;
    try {
      // On the first run there is no cursor and no updated_after: everything waiting is imported.
      for (Shipment shipment : list(List.of("ready", "changed_since_export"), cursor)) {
        String updatedAt = shipment.getUpdatedAt().toInstant().toString();
        // Skip a shipment only when this exact version was processed. Never by id alone: a
        // shipment that changed again has a new updated_at and must be looked at again.
        if (updatedAt.equals(state.seen(shipment.getId()))) continue;
        Outcome outcome = processSafely(shipment);
        if (outcome == Outcome.DONE) {
          state.markSeen(shipment.getId(), updatedAt);
          state.save(); // after each shipment, so a crash loses little
        } else if (outcome == Outcome.RETRY) {
          clean = false;
        }
      }
    } catch (AuthenticationException | PermissionException e) {
      throw e;
    } catch (TrackberryException e) {
      // Rate limit, 5xx or no connection after the client's retries, or the list itself refused.
      LOG.log(Level.WARNING, "Work pass stopped, cursor unchanged: {0}", describe(e));
      return false;
    }
    if (clean) {
      // Only now: every shipment of the pass was dealt with (or is waiting for a new updated_at).
      state.advanceWorkCursor(startedAt);
      state.save();
    }
    return true;
  }

  private Outcome processSafely(Shipment shipment) {
    try {
      return process(shipment);
    } catch (NotFoundException e) {
      // Deleted or merged since the list. Do not delete the ERP's record: a person decides.
      Optional<ErpRecord> record = erp.find(shipment.getId());
      LOG.log(Level.WARNING, "Shipment {0} is gone from Trackberry{1}. {2}", shipment.getId(),
          record.map(r -> " but the ERP holds " + r.erpReference() + ": check it by hand").orElse(""),
          describe(e));
      return Outcome.DONE;
    } catch (AuthenticationException | PermissionException | RateLimitException | ApiConnectionException e) {
      throw e;
    } catch (TrackberryException e) {
      if (e.getStatusCode() >= 400 && e.getStatusCode() < 500) {
        // For example invalid_packing_line or already_exported on an error report: the figures or the
        // status moved since we read them. Keep the cursor; the next pass reads them again.
        LOG.log(Level.WARNING, "Shipment {0} will be retried: {1}", shipment.getId(), describe(e));
        return Outcome.RETRY;
      }
      throw e; // 5xx: end the pass
    }
  }

  private Outcome process(Shipment shipment) {
    String id = shipment.getId();
    ErpRecord record = erp.find(id).orElse(null);

    if (record != null && !record.recorded()) {
      // The last run stopped between writing the record and telling Trackberry. Do not read or
      // write anything: send the version that was stored.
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
      return Outcome.DONE; // moved on since the list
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
    LOG.log(Level.INFO, "Shipment {0}: reported {1} import error(s)", shipmentId, errors.size());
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
    try {
      for (Shipment shipment : list(List.of("exported"), state.datesCursor())) {
        Optional<ErpRecord> record = erp.find(shipment.getId());
        if (record.isPresent() && erp.updateDates(record.get(), shipment)) {
          LOG.log(Level.INFO, "Shipment {0}: dates updated", shipment.getId());
        }
      }
    } catch (AuthenticationException | PermissionException e) {
      throw e;
    } catch (TrackberryException e) {
      LOG.log(Level.WARNING, "Dates pass stopped, cursor unchanged: {0}", describe(e));
      return false;
    }
    state.setDatesCursor(startedAt);
    state.save();
    return true;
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
