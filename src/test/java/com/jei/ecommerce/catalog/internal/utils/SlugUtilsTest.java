package com.jei.ecommerce.catalog.internal.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SlugUtilsTest {

  @Test
  void normalizesRawStringsToUrlSafeSlugs() {
    assertThat(SlugUtils.normalize("  Mechanical Keyboards & Mice!  "))
        .isEqualTo("mechanical-keyboards-mice");
    assertThat(SlugUtils.normalize("USB-C_Hub 2026")).isEqualTo("usb-c-hub-2026");
  }

  @Test
  void rejectsStringsWithoutAlphanumericCharacters() {
    assertThatThrownBy(() -> SlugUtils.normalize("   ---   "))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
