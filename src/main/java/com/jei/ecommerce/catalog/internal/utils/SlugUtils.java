package com.jei.ecommerce.catalog.internal.utils;

import java.util.Locale;
import java.util.Objects;

public final class SlugUtils {

  private SlugUtils() {}

  public static String normalize(String rawSlug) {
    Objects.requireNonNull(rawSlug, "slug must not be null");
    String normalized =
        rawSlug
            .trim()
            .toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", "-")
            .replaceAll("(^-|-$)", "");
    if (normalized.isEmpty()) {
      throw new IllegalArgumentException("slug must contain alphanumeric characters");
    }
    return normalized;
  }
}
