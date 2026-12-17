package com.trackberry.examples.erpworker;

import com.trackberry.client.model.ErpConsignment;
import com.trackberry.client.model.ErpConsignmentLine;
import com.trackberry.client.model.ErpConsignmentLinesInner;
import java.util.ArrayList;
import java.util.List;

/**
 * One pallet line as the ERP keeps it. {@code packingLineId} is the line's identity in Trackberry:
 * it survives a change of quantity, so it is what lets you tell an edited line from a new one.
 */
public record ErpLine(
    String packingLineId,
    String containerNumber,
    String palletNumber,
    String articleCode,
    String subArticleCode,
    Integer boxCount) {

  /**
   * The lines of a consignment read with {@code grouping=pallet_lines}, the view this example
   * parses. (The grouped view gives {@code ErpConsignmentGroup} rows instead; they are skipped.)
   */
  public static List<ErpLine> of(ErpConsignment consignment) {
    List<ErpLine> lines = new ArrayList<>();
    if (consignment.getLines() == null) return lines;
    for (ErpConsignmentLinesInner row : consignment.getLines()) {
      if (row.getActualInstance() instanceof ErpConsignmentLine line) {
        lines.add(new ErpLine(
            line.getPackingLineId(), line.getContainerNumber(), line.getPalletNumber(),
            line.getArticleCode(), line.getSubArticleCode(), line.getBoxCount()));
      }
    }
    return lines;
  }
}
