package com.trackberry.examples.erpworker;

import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.Shipment;
import com.trackberry.client.model.ShipmentSupplier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * An {@link Erp} that keeps its records in a JSON file, so the sample runs with nothing installed.
 * Every call reads the file and every write replaces it atomically, which stands in for a
 * database transaction. Replace it with your own implementation.
 */
public final class DemoErp implements Erp {
  private record Data(int counter, Map<String, ErpRecord> records) {}

  private final Path file;

  public DemoErp(Path file) {
    this.file = file;
  }

  private Data load() {
    Data data = Json.read(file, Data.class, new Data(0, new LinkedHashMap<>()));
    if (data.records() == null) {
      throw new java.io.UncheckedIOException("Cannot read " + file + " (no \"records\")", new java.io.IOException("no records"));
    }
    return data;
  }

  @Override
  public Optional<ErpRecord> find(String shipmentId) {
    return Optional.ofNullable(load().records().get(shipmentId));
  }

  @Override
  public List<ErpError> validate(Shipment shipment, ErpConsignment consignment) {
    List<ErpError> errors = new ArrayList<>();
    // The supplier of the CONSIGNMENT, not of the listed shipment: figures_version covers the
    // consignment's, and the listed shipment can be minutes old.
    ShipmentSupplier supplier = consignment.getSupplier();
    if (supplier == null || supplier.getErpCode() == null || supplier.getErpCode().isBlank()) {
      errors.add(ErpError.forShipment("unknown_supplier",
          "The supplier has no ERP code. Add the supplier's ERP code in Trackberry."));
    }
    for (ErpLine line : ErpLine.of(consignment)) {
      if (line.articleCode() == null) {
        // Both codes exactly as Trackberry gave them, null included, so the error names what the ERP saw.
        errors.add(new ErpError("unknown_article",
            "No article for container " + line.containerNumber() + ", pallet " + line.palletNumber() + ".",
            line.packingLineId(), line.articleCode(), line.subArticleCode()));
      }
      if (line.boxCount() == null) {
        errors.add(new ErpError("invalid_value", "No box count for container " + line.containerNumber()
            + ", pallet " + line.palletNumber() + ".", line.packingLineId(), line.articleCode(), line.subArticleCode()));
      }
    }
    return errors;
  }

  @Override
  public ErpRecord create(Shipment shipment, ErpConsignment consignment) {
    Data data = load();
    int number = data.counter() + 1;
    ErpRecord record = new ErpRecord(shipment.getId(), String.format("DEMO-%04d", number),
        supplierCode(consignment), consignment.getFiguresVersion(), false, ErpLine.of(consignment), ShipmentDates.of(shipment));
    Map<String, ErpRecord> records = new LinkedHashMap<>(data.records());
    records.put(record.shipmentId(), record);
    Json.writeAtomically(file, new Data(number, records));
    return record;
  }

  @Override
  public ErpRecord update(ErpRecord record, Shipment shipment, ErpConsignment consignment) {
    // Match by packing_line_id: lines in both are updated, lines gone are removed, new lines are added.
    // In a real ERP these are three kinds of SQL statement. After goods receipt, show a person the
    // quantities that changed instead of overwriting them.
    Map<String, ErpLine> existing = new LinkedHashMap<>();
    record.lines().forEach(line -> existing.put(line.packingLineId(), line));
    Map<String, ErpLine> merged = new LinkedHashMap<>();
    for (ErpLine incoming : ErpLine.of(consignment)) {
      merged.put(incoming.packingLineId(), incoming); // updated if it was in `existing`, added if not
    }
    // Lines in `existing` and not in `merged` are dropped here: removed.
    ErpRecord updated = new ErpRecord(record.shipmentId(), record.erpReference(),
        supplierCode(consignment), consignment.getFiguresVersion(), false, new ArrayList<>(merged.values()), ShipmentDates.of(shipment));
    store(updated);
    return updated;
  }

  @Override
  public boolean updateDates(ErpRecord record, Shipment shipment) {
    // Read the record again: the one passed in may be older than the file.
    ErpRecord current = find(record.shipmentId()).orElse(record);
    ShipmentDates dates = ShipmentDates.of(shipment);
    if (dates.equals(current.dates())) return false;
    store(current.withDates(dates));
    return true;
  }

  @Override
  public void markRecorded(ErpRecord record) {
    find(record.shipmentId()).ifPresent(current -> store(current.withRecorded(true)));
  }

  private static String supplierCode(ErpConsignment consignment) {
    return consignment.getSupplier() == null ? null : consignment.getSupplier().getErpCode();
  }

  private void store(ErpRecord record) {
    Data data = load();
    Map<String, ErpRecord> records = new LinkedHashMap<>(data.records());
    records.put(record.shipmentId(), record);
    Json.writeAtomically(file, new Data(data.counter(), records));
  }
}
