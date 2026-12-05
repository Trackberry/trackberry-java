package com.trackberry;

import com.trackberry.client.ApiException;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Walks a paged list: fetches a page, yields its items, and while {@code has_more} is true fetches
 * the next one with {@code starting_after} set to the last item's id. Pages are fetched lazily, as
 * the iteration reaches them, and each fetch goes through the client's retries.
 *
 * <pre>{@code
 * ShipmentsApi.APIListShipmentsRequest.Builder request =
 *     ShipmentsApi.APIListShipmentsRequest.newBuilder().erpStatus(List.of("ready"));
 * for (Shipment shipment : Pages.listAll(
 *     cursor -> trackberry.shipments().listShipments(request.startingAfter(cursor).build()),
 *     ShipmentList::getData, ShipmentList::getHasMore)) {
 *   ...
 * }
 * }</pre>
 */
public final class Pages {
  private Pages() {}

  /** Fetches one page given the cursor: null for the first page, then the last item's id. */
  @FunctionalInterface
  public interface PageFetcher<P> {
    P fetch(String startingAfter) throws ApiException;
  }

  /**
   * Every item of a paged list. The cursor is each item's {@code id} (or {@code key}, for lists
   * whose items have no id, such as free-time tariffs).
   */
  public static <P, T> Iterable<T> listAll(
      PageFetcher<P> fetch, Function<P, List<T>> data, Function<P, Boolean> hasMore) {
    return listAll(fetch, data, hasMore, Pages::cursorOf);
  }

  /** Every item of a paged list, with the cursor read from each item by {@code cursor}. */
  public static <P, T> Iterable<T> listAll(
      PageFetcher<P> fetch,
      Function<P, List<T>> data,
      Function<P, Boolean> hasMore,
      Function<T, String> cursor) {
    Objects.requireNonNull(fetch, "fetch");
    Objects.requireNonNull(data, "data");
    Objects.requireNonNull(hasMore, "hasMore");
    Objects.requireNonNull(cursor, "cursor");
    return () -> new PageIterator<>(fetch, data, hasMore, cursor);
  }

  /** {@link #listAll(PageFetcher, Function, Function)} as a sequential stream. */
  public static <P, T> Stream<T> streamAll(
      PageFetcher<P> fetch, Function<P, List<T>> data, Function<P, Boolean> hasMore) {
    return StreamSupport.stream(listAll(fetch, data, hasMore).spliterator(), false);
  }

  private static String cursorOf(Object item) {
    for (String getter : new String[] {"getId", "getKey"}) {
      try {
        Method method = item.getClass().getMethod(getter);
        Object value = method.invoke(item);
        if (value != null) return value.toString();
      } catch (NoSuchMethodException next) {
        // try the next getter
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException("Could not read the cursor of " + item.getClass(), e);
      }
    }
    throw new IllegalStateException(
        item.getClass().getSimpleName() + " has no id or key: pass the cursor function to listAll");
  }

  private static final class PageIterator<P, T> implements Iterator<T> {
    private final PageFetcher<P> fetch;
    private final Function<P, List<T>> data;
    private final Function<P, Boolean> hasMore;
    private final Function<T, String> cursor;
    private Iterator<T> current = null;
    private T last = null;
    private boolean more = true;
    private boolean fetched = false;
    private String previous = null;

    PageIterator(
        PageFetcher<P> fetch, Function<P, List<T>> data, Function<P, Boolean> hasMore, Function<T, String> cursor) {
      this.fetch = fetch;
      this.data = data;
      this.hasMore = hasMore;
      this.cursor = cursor;
    }

    @Override
    public boolean hasNext() {
      while (current == null || !current.hasNext()) {
        if (!more) return false;
        String after = last == null ? null : cursor.apply(last);
        if (fetched && (after == null || after.equals(previous))) {
          // The same request again would answer the same page forever.
          throw new IllegalStateException(
              "The list claims more pages but the cursor did not move (starting_after=" + after + ")");
        }
        P page;
        try {
          page = fetch.fetch(after);
        } catch (ApiException e) {
          throw TrackberryException.fromApiException(e);
        }
        fetched = true;
        previous = after;
        List<T> items = page == null ? null : data.apply(page);
        // An empty page ends the walk even if it claims more: there is no cursor to go on from.
        more = page != null && Boolean.TRUE.equals(hasMore.apply(page)) && items != null && !items.isEmpty();
        current = items == null ? List.<T>of().iterator() : items.iterator();
      }
      return true;
    }

    @Override
    public T next() {
      if (!hasNext()) throw new NoSuchElementException();
      last = current.next();
      return last;
    }
  }
}
