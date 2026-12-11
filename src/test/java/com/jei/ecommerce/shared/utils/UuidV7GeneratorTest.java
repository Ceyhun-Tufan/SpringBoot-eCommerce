package com.jei.ecommerce.shared.utils;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidV7GeneratorTest {

  @Test
  void generatesValidUniqueVersion7Uuids() {
    Set<UUID> generated = new HashSet<>();
    for (int i = 0; i < 1_000; i++) {
      UUID id = UuidV7Generator.next();
      assertThat(id.version()).isEqualTo(7);
      assertThat(id.variant()).isEqualTo(2);
      generated.add(id);
    }
    assertThat(generated).hasSize(1_000);
  }

  @Test
  void embedsIncreasingTimestampAcrossMilliseconds() throws InterruptedException {
    UUID first = UuidV7Generator.next();
    Thread.sleep(5);
    UUID second = UuidV7Generator.next();

    long firstTimestamp = first.getMostSignificantBits() >>> 16;
    long secondTimestamp = second.getMostSignificantBits() >>> 16;
    assertThat(secondTimestamp).isGreaterThan(firstTimestamp);
  }
}
