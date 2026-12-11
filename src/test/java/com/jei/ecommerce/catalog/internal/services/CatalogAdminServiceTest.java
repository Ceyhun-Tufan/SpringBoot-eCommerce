package com.jei.ecommerce.catalog.internal.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jei.ecommerce.catalog.api.SkuCreatedEvent;
import com.jei.ecommerce.catalog.internal.config.CatalogCacheConfig;
import com.jei.ecommerce.catalog.internal.exceptions.DuplicateSkuCodeException;
import com.jei.ecommerce.catalog.internal.exceptions.DuplicateSlugException;
import com.jei.ecommerce.catalog.internal.models.Product;
import com.jei.ecommerce.catalog.internal.models.ProductStatus;
import com.jei.ecommerce.catalog.internal.models.Sku;
import com.jei.ecommerce.catalog.internal.models.SkuView;
import com.jei.ecommerce.catalog.internal.repositories.CategoryRepository;
import com.jei.ecommerce.catalog.internal.repositories.ProductRepository;
import com.jei.ecommerce.catalog.internal.repositories.SkuRepository;
import com.jei.ecommerce.shared.models.Money;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class CatalogAdminServiceTest {

  @Mock private CategoryRepository categoryRepository;
  @Mock private ProductRepository productRepository;
  @Mock private SkuRepository skuRepository;
  @Mock private CacheManager cacheManager;
  @Mock private Cache productCache;
  @Mock private ApplicationEventPublisher eventPublisher;

  private CatalogAdminService service;

  @BeforeEach
  void setUp() {
    service =
        new CatalogAdminService(
            categoryRepository, productRepository, skuRepository, cacheManager, eventPublisher);
  }

  @Test
  void rejectsDuplicateCategorySlug() {
    when(categoryRepository.existsBySlug("electronics")).thenReturn(true);

    assertThatThrownBy(() -> service.createCategory("Electronics", "Electronics", null))
        .isInstanceOf(DuplicateSlugException.class);
  }

  @Test
  void updateProductEvictsBothOldAndNewSlugsFromCache() {
    UUID categoryId = UUID.randomUUID();
    Product product =
        Product.create(categoryId, "old-slug", "Old Name", "Description", ProductStatus.ACTIVE);
    when(productRepository.findWithSkusById(product.getId())).thenReturn(Optional.of(product));
    when(productRepository.existsBySlug("new-slug")).thenReturn(false);
    when(cacheManager.getCache(CatalogCacheConfig.PRODUCT_CACHE)).thenReturn(productCache);

    service.updateProduct(product.getId(), null, "New Slug", "New Name", null, null);

    verify(productCache).evict("old-slug");
    verify(productCache).evict("new-slug");
  }

  @Test
  void addSkuPublishesSkuCreatedEventAndEvictsProductCache() {
    UUID categoryId = UUID.randomUUID();
    Product product =
        Product.create(categoryId, "tshirt", "Cotton Tee", "Soft tee", ProductStatus.ACTIVE);
    when(productRepository.findWithSkusById(product.getId())).thenReturn(Optional.of(product));
    when(skuRepository.existsBySkuCodeIgnoreCase("TEE-BLK-L")).thenReturn(false);
    when(skuRepository.saveAndFlush(any(Sku.class))).thenAnswer(inv -> inv.getArgument(0));
    when(cacheManager.getCache(CatalogCacheConfig.PRODUCT_CACHE)).thenReturn(productCache);

    SkuView view =
        service.addSku(
            product.getId(),
            "tee-blk-l",
            Money.ofMinor(2500, "USD"),
            Map.of("size", "L", "color", "black"),
            true);

    assertThat(view.skuCode()).isEqualTo("TEE-BLK-L");
    assertThat(view.priceMinor()).isEqualTo(2500L);
    verify(productCache).evict("tshirt");

    ArgumentCaptor<SkuCreatedEvent> eventCaptor = ArgumentCaptor.forClass(SkuCreatedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().skuCode()).isEqualTo("TEE-BLK-L");
    assertThat(eventCaptor.getValue().productId()).isEqualTo(product.getId());
  }

  @Test
  void addSkuRejectsDuplicateSkuCode() {
    UUID categoryId = UUID.randomUUID();
    Product product =
        Product.create(categoryId, "tshirt", "Cotton Tee", "Soft tee", ProductStatus.ACTIVE);
    when(productRepository.findWithSkusById(product.getId())).thenReturn(Optional.of(product));
    when(skuRepository.existsBySkuCodeIgnoreCase("TEE-BLK-L")).thenReturn(true);

    assertThatThrownBy(
            () ->
                service.addSku(
                    product.getId(), "tee-blk-l", Money.ofMinor(2500, "USD"), Map.of(), true))
        .isInstanceOf(DuplicateSkuCodeException.class);
  }
}
