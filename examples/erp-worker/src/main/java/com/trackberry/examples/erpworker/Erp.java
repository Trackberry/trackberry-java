package com.trackberry.examples.erpworker;

import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.Shipment;
import java.util.List;
import java.util.Optional;

/**
 * The only part you replace: your ERP. {@link ErpWorker} decides when to call each method; these
 * methods only read and write your ERP. Each write must be atomic (one database transaction): the
 * worker relies on a record either existing whole, with {@code recorded = false}, or not at all.
 */
public interface Erp {
  /** The record for this Trackberry shipment id, if the ERP has one. */
  Optional<ErpRecord> find(String shipmentId);

  /**
   * Why this shipment cannot be imported, or an empty list. Return every error at once: the worker
   * reports them in one call, and an error left out is taken as fixed. Nothing is created for a
   * shipment with errors: a shipment is imported whole or not at all.
   */
  List<ErpError> validate(Shipment shipment, ErpConsignment consignment);

  /**
   * Stores the shipment, its figures version and its lines with {@code recorded = false}, in one
   * transaction, and returns the record (with the ERP's own reference for it).
   */
  ErpRecord create(Shipment shipment, ErpConsignment consignment);

  /**
   * Brings a record that already exists up to date, in one transaction: match lines by {@code
   * packingLineId}, update the ones in both, remove the ones that are gone, add the new ones. Stores
   * the new figures version and sets {@code recorded = false}.
   *
   * <p>If goods were already received against the old figures, do not silently overwrite changed
   * quantities here: show them to a person. What to do after goods receipt is a rule to agree with
   * your customer, not something a worker can guess.
   */
  ErpRecord update(ErpRecord record, Shipment shipment, ErpConsignment consignment);

  /**
   * Stores the ETA, ETD and port codes of the shipment, only when something differs. Returns whether
   * it changed anything. See {@link ShipmentDates#of}.
   */
  boolean updateDates(ErpRecord record, Shipment shipment);

  /** Trackberry has been told about this record's figures: sets {@code recorded = true}. */
  void markRecorded(ErpRecord record);
}
