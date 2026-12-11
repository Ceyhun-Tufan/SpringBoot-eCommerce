package com.jei.ecommerce.shared.utils;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Objects;

/** Encodes and decodes opaque URL-safe Base64 pagination cursors. */
public final class CursorCodec {

  private CursorCodec() {}

  public static String encode(String rawValue) {
    Objects.requireNonNull(rawValue, "rawValue must not be null");
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(rawValue.getBytes(StandardCharsets.UTF_8));
  }

  public static String decode(String encodedCursor) {
    if (encodedCursor == null || encodedCursor.isBlank()) {
      return null;
    }
    try {
      byte[] decoded = Base64.getUrlDecoder().decode(encodedCursor);
      return new String(decoded, StandardCharsets.UTF_8);
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("Invalid pagination cursor", ex);
    }
  }
}
