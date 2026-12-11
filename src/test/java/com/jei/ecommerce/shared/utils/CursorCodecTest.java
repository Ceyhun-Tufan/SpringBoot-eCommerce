package com.jei.ecommerce.shared.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CursorCodecTest {

  @Test
  void encodesAndDecodesCursorValuesRoundTrip() {
    String raw = "2026-12-11T16:00:00Z|01955555-aaaa-7bbb-8ccc-1234567890ab";
    String encoded = CursorCodec.encode(raw);

    assertThat(CursorCodec.decode(encoded)).isEqualTo(raw);
    assertThat(CursorCodec.decode("   ")).isNull();
    assertThat(CursorCodec.decode(null)).isNull();
  }

  @Test
  void rejectsMalformedBase64Cursor() {
    assertThatThrownBy(() -> CursorCodec.decode("%%%not-base64%%%"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid pagination cursor");
  }
}
