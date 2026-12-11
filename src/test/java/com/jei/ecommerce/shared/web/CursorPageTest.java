package com.jei.ecommerce.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class CursorPageTest {

  @Test
  void computesHasNextFromCursorPresence() {
    CursorPage<String> withNext = CursorPage.of(List.of("a", "b"), "abc", 2);
    CursorPage<String> lastPage = CursorPage.of(List.of("c"), null, 2);
    CursorPage<String> blankCursorPage = CursorPage.of(List.of("c"), "   ", 2);

    assertThat(withNext.hasNext()).isTrue();
    assertThat(withNext.items()).containsExactly("a", "b");
    assertThat(lastPage.hasNext()).isFalse();
    assertThat(blankCursorPage.hasNext()).isFalse();
  }
}
