package com.jei.ecommerce.catalog.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.jei.ecommerce.catalog.internal.models.Product;
import com.jei.ecommerce.catalog.internal.models.ProductStatus;
import com.jei.ecommerce.catalog.internal.models.ProductSummaryView;
import com.jei.ecommerce.catalog.internal.repositories.CategoryRepository;
import com.jei.ecommerce.catalog.internal.repositories.ProductRepository;
import com.jei.ecommerce.catalog.internal.repositories.ProductSearchRepository;
import com.jei.ecommerce.catalog.internal.repositories.ProductSearchRepository.ProductSearchHit;
import com.jei.ecommerce.catalog.internal.repositories.ProductSearchRepository.SearchCursor;
import com.jei.ecommerce.shared.models.Money;
import com.jei.ecommerce.shared.web.CursorPage;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductQueryServiceTest {

  @Mock private ProductRepository productRepository;
  @Mock private ProductSearchRepository productSearchRepository;
  @Mock private CategoryRepository categoryRepository;

  private ProductQueryService service;

  @BeforeEach
  void setUp() {
    service =
        new ProductQueryService(productRepository, productSearchRepository, categoryRepository);
  }

  @Test
  void encodesAndDecodesSearchCursors() {
    UUID id = UUID.randomUUID();
    Instant createdAt = Instant.parse("2026-12-12T00:00:00Z");
    String encoded = ProductQueryService.encodeCursor(new ProductSearchHit(id, createdAt, 0.75));

    SearchCursor decoded = ProductQueryService.decodeCursor(encoded);

    assertThat(decoded.id()).isEqualTo(id);
    assertThat(decoded.createdAt()).isEqualTo(createdAt);
    assertThat(decoded.rank()).isEqualTo(0.75);
  }

  @Test
  void rejectsInvalidLimitsPriceBoundsAndMalformedCursors() {
    assertThatThrownBy(() -> service.searchProducts(null, null, null, null, null, 0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.searchProducts(null, null, null, null, null, 101))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.searchProducts(null, null, 5000L, 1000L, null, 10))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ProductQueryService.decodeCursor("not-valid-base64%%%"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void preservesSearchHitOrderComputesPriceRangeAndNextCursor() {
    UUID categoryId = UUID.randomUUID();
    Product first =
        Product.create(categoryId, "keychron-q1", "Keychron Q1", "Alu keyboard", ProductStatus.ACTIVE);
    first.addSku("KQ1-BLK", Money.ofMinor(16900, "USD"), Map.of("color", "black"), true);
    first.addSku("KQ1-PRO", Money.ofMinor(19900, "USD"), Map.of("color", "silver"), true);

    Product second =
        Product.create(categoryId, "hhkb-pro", "HHKB Pro", "Topre keyboard", ProductStatus.ACTIVE);
    second.addSku("HHKB-WHT", Money.ofMinor(24900, "USD"), Map.of("color", "white"), true);

    Product overflow =
        Product.create(categoryId, "extra-kb", "Extra KB", "Overflow item", ProductStatus.ACTIVE);

    Instant now = Instant.parse("2026-12-12T01:00:00Z");
    when(productSearchRepository.searchActiveProducts(any()))
        .thenReturn(
            List.of(
                new ProductSearchHit(second.getId(), now, 0.9),
                new ProductSearchHit(first.getId(), now.minusSeconds(10), 0.7),
                new ProductSearchHit(overflow.getId(), now.minusSeconds(20), 0.5)));
    when(productRepository.findAllWithSkusByIdIn(List.of(second.getId(), first.getId())))
        .thenReturn(List.of(first, second));

    CursorPage<ProductSummaryView> page =
        service.searchProducts("keyboard", null, null, null, null, 2);

    assertThat(page.hasNext()).isTrue();
    assertThat(page.nextCursor()).isNotBlank();
    assertThat(page.items()).hasSize(2);
    assertThat(page.items().get(0).slug()).isEqualTo("hhkb-pro");
    assertThat(page.items().get(1).slug()).isEqualTo("keychron-q1");
    assertThat(page.items().get(1).minPriceMinor()).isEqualTo(16900L);
    assertThat(page.items().get(1).maxPriceMinor()).isEqualTo(19900L);
  }
}
