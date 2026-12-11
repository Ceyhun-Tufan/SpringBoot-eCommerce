package com.jei.ecommerce.shared.utils;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Generates RFC 9562 UUIDv7 identifiers (48-bit Unix epoch millisecond timestamp + random bits) for
 * time-ordered B-tree index locality in PostgreSQL.
 */
public final class UuidV7Generator {

  private static final SecureRandom RANDOM = new SecureRandom();

  private UuidV7Generator() {}

  public static UUID next() {
    long timestampMs = System.currentTimeMillis();
    byte[] randomBytes = new byte[10];
    RANDOM.nextBytes(randomBytes);

    long msb = (timestampMs & 0xFFFFFFFFFFFFL) << 16;
    msb |= 0x7000L; // Version 7
    msb |= ((randomBytes[0] & 0x0FL) << 8) | (randomBytes[1] & 0xFFL);

    long lsb = 0;
    for (int i = 2; i < 10; i++) {
      lsb = (lsb << 8) | (randomBytes[i] & 0xFFL);
    }
    lsb &= 0x3FFFFFFFFFFFFFFFL;
    lsb |= 0x8000000000000000L; // RFC 9562 variant (10xx)

    return new UUID(msb, lsb);
  }
}
