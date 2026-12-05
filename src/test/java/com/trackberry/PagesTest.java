package com.trackberry;

import static com.trackberry.StubServer.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.trackberry.client.api.ShipmentsApi;
import com.trackberry.client.model.Shipment;
import com.trackberry.client.model.ShipmentList;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PagesTest {
  StubServer server;
  Trackberry trackberry;

  @BeforeEach
  void start() throws Exception {
    server = new StubServer();
    trackberry = server.client(new ArrayList<Duration>());
  }

  @AfterEach
  void stop() {
    server.close();
  }

  static String page(boolean hasMore, String... ids) {
    String data = List.of(ids).stream().map(id -> "{\"object\":\"shipment\",\"id\":\"" + id + "\"}")
        .collect(Collectors.joining(","));
    return "{\"object\":\"list\",\"data\":[" + data + "],\"has_more\":" + hasMore + "}";
  }

  Iterable<Shipment> allReady() {
    ShipmentsApi.APIListShipmentsRequest.Builder request =
        ShipmentsApi.APIListShipmentsRequest.newBuilder().erpStatus(List.of("ready")).limit(2);
    return trackberry.listAll(
        cursor -> trackberry.shipments().listShipments(request.startingAfter(cursor).build()),
        ShipmentList::getData,
        ShipmentList::getHasMore);
  }

  @Test
  void followsStartingAfterWhileHasMore() {
    server.answer(json(200, page(true, "shp_1", "shp_2")), json(200, page(true, "shp_3", "shp_4")),
        json(200, page(false, "shp_5")));

    List<String> ids = new ArrayList<>();
    for (Shipment shipment : allReady()) ids.add(shipment.getId());

    assertEquals(List.of("shp_1", "shp_2", "shp_3", "shp_4", "shp_5"), ids);
    assertEquals(3, server.requests.size());
    assertTrue(server.request(0).query.contains("erp_status=ready"));
    assertTrue(!server.request(0).query.contains("starting_after"));
    assertTrue(server.request(1).query.contains("starting_after=shp_2"), server.request(1).query);
    assertTrue(server.request(2).query.contains("starting_after=shp_4"), server.request(2).query);
    assertTrue(server.request(2).query.contains("erp_status=ready"));
  }

  @Test
  void fetchesLazilyAndStopsOnAnEmptyPage() {
    server.answer(json(200, page(true, "shp_1")), json(200, page(true)));

    Iterator<Shipment> shipments = allReady().iterator();
    assertEquals(0, server.requests.size());
    assertEquals("shp_1", shipments.next().getId());
    assertEquals(1, server.requests.size());
    assertTrue(!shipments.hasNext());
    assertEquals(2, server.requests.size());
    assertThrows(NoSuchElementException.class, shipments::next);
  }

  record Tariff(String key) {
    public String getKey() {
      return key;
    }
  }

  record TariffPage(List<Tariff> data, Boolean hasMore) {}

  @Test
  void anItemWithoutAnIdPagesOnItsKey() {
    List<String> cursors = new ArrayList<>();
    Iterable<Tariff> all = Pages.listAll(cursor -> {
      cursors.add(cursor);
      return cursor == null
          ? new TariffPage(List.of(new Tariff("t1"), new Tariff("t2")), true)
          : new TariffPage(List.of(new Tariff("t3")), null);
    }, TariffPage::data, TariffPage::hasMore);

    List<String> keys = new ArrayList<>();
    all.forEach(t -> keys.add(t.key()));
    assertEquals(List.of("t1", "t2", "t3"), keys);
    assertNull(cursors.get(0));
    assertEquals("t2", cursors.get(1));
    assertEquals(2, cursors.size());
  }

  @Test
  void aCursorThatDoesNotMoveStopsTheWalk() {
    server.answer(json(200, page(true, "shp_1")), json(200, page(true, "shp_1")));

    Iterator<Shipment> shipments = allReady().iterator();
    assertEquals("shp_1", shipments.next().getId());
    assertEquals("shp_1", shipments.next().getId());
    assertThrows(IllegalStateException.class, shipments::hasNext);
    assertEquals(2, server.requests.size());
  }

  @Test
  void streams() {
    server.answer(json(200, page(true, "shp_1")), json(200, page(false, "shp_2")));
    ShipmentsApi.APIListShipmentsRequest.Builder request = ShipmentsApi.APIListShipmentsRequest.newBuilder();
    long count = Pages.streamAll(
        cursor -> trackberry.shipments().listShipments(request.startingAfter(cursor).build()),
        ShipmentList::getData, ShipmentList::getHasMore).count();
    assertEquals(2, count);
  }
}
