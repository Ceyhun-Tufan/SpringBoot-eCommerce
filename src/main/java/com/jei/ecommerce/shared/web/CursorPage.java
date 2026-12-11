package com.jei.ecommerce.shared.web;

import java.util.List;
import java.util.Objects;

/**
 * Compile-time type-safe response envelope for keyset (cursor) paginated endpoints.
 *
 * @param items current page items
 * @param nextCursor opaque bookmark for fetching the next slice, or {@code null} on the last page
 * @param hasNext whether additional records exist beyond this slice
 * @param limit requested maximum page size
 */
public record CursorPage<T>(List<T> items, String nextCursor, boolean hasNext, int limit) {

  public CursorPage {
    Objects.requireNonNull(items, "items must not be null");
    items = List.copyOf(items);
  }

  public static <T> CursorPage<T> of(List<T> items, String nextCursor, int limit) {
    return new CursorPage<>(items, nextCursor, nextCursor != null && !nextCursor.isBlank(), limit);
  }
}
