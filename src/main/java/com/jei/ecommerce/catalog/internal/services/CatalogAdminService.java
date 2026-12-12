package com.jei.ecommerce.catalog.internal.services;

import com.jei.ecommerce.catalog.api.SkuCreatedEvent;
import com.jei.ecommerce.catalog.internal.config.CatalogCacheConfig;
import com.jei.ecommerce.catalog.internal.exceptions.DuplicateSkuCodeException;
import com.jei.ecommerce.catalog.internal.exceptions.DuplicateSlugException;
import com.jei.ecommerce.catalog.internal.models.Category;
import com.jei.ecommerce.catalog.internal.models.Product;
import com.jei.ecommerce.catalog.internal.models.ProductDetailView;
import com.jei.ecommerce.catalog.internal.models.ProductStatus;
import com.jei.ecommerce.catalog.internal.models.Sku;
import com.jei.ecommerce.catalog.internal.models.SkuView;
import com.jei.ecommerce.catalog.internal.repositories.CategoryRepository;
import com.jei.ecommerce.catalog.internal.repositories.ProductRepository;
import com.jei.ecommerce.catalog.internal.repositories.SkuRepository;
import com.jei.ecommerce.catalog.internal.utils.SlugUtils;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import com.jei.ecommerce.shared.models.Money;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogAdminService {

  private final CategoryRepository categoryRepository;
  private final ProductRepository productRepository;
  private final SkuRepository skuRepository;
  private final CacheManager cacheManager;
  private final ApplicationEventPublisher eventPublisher;

  @Transactional
  public Category createCategory(String name, String rawSlug, UUID parentId) {
    String slug = SlugUtils.normalize(rawSlug);
    if (categoryRepository.existsBySlug(slug)) {
      throw new DuplicateSlugException("Category", slug);
    }
    if (parentId != null && !categoryRepository.existsById(parentId)) {
      throw new ResourceNotFoundException("Parent category", parentId);
    }

    Category category = Category.create(name, slug, parentId);
    try {
      category = categoryRepository.saveAndFlush(category);
    } catch (DataIntegrityViolationException ex) {
      throw new DuplicateSlugException("Category", slug);
    }
    evictCategoryTreeCache();
    return category;
  }

  @Transactional
  public ProductDetailView createProduct(
      UUID categoryId, String rawSlug, String name, String description, ProductStatus status) {
    if (!categoryRepository.existsById(categoryId)) {
      throw new ResourceNotFoundException("Category", categoryId);
    }
    String slug = SlugUtils.normalize(rawSlug);
    if (productRepository.existsBySlug(slug)) {
      throw new DuplicateSlugException("Product", slug);
    }

    Product product = Product.create(categoryId, slug, name, description, status);
    try {
      product = productRepository.saveAndFlush(product);
    } catch (DataIntegrityViolationException ex) {
      throw new DuplicateSlugException("Product", slug);
    }
    evictProductCache(product.getSlug());
    return toDetailView(product);
  }

  @Transactional
  public ProductDetailView updateProduct(
      UUID productId,
      UUID categoryId,
      String rawSlug,
      String name,
      String description,
      ProductStatus status) {
    Product product = productRepository
        .findWithSkusById(productId)
        .orElseThrow(() -> new ResourceNotFoundException("Product", productId));

    String previousSlug = product.getSlug();

    if (categoryId != null && !categoryRepository.existsById(categoryId)) {
      throw new ResourceNotFoundException("Category", categoryId);
    }

    String nextSlug = rawSlug != null ? SlugUtils.normalize(rawSlug) : null;
    if (nextSlug != null && !nextSlug.equals(previousSlug) && productRepository.existsBySlug(nextSlug)) {
      throw new DuplicateSlugException("Product", nextSlug);
    }

    product.update(categoryId, nextSlug, name, description, status);
    try {
      productRepository.flush();
    } catch (DataIntegrityViolationException ex) {
      throw new DuplicateSlugException("Product", nextSlug != null ? nextSlug : previousSlug);
    }

    evictProductCache(previousSlug);
    if (!previousSlug.equals(product.getSlug())) {
      evictProductCache(product.getSlug());
    }
    return toDetailView(product);
  }

  @Transactional
  public void archiveProduct(UUID productId) {
    Product product = productRepository
        .findById(productId)
        .orElseThrow(() -> new ResourceNotFoundException("Product", productId));
    product.archive();
    evictProductCache(product.getSlug());
  }

  @Transactional
  public SkuView addSku(
      UUID productId,
      String rawSkuCode,
      Money price,
      Map<String, String> attributes,
      boolean active) {
    Product product = productRepository
        .findWithSkusById(productId)
        .orElseThrow(() -> new ResourceNotFoundException("Product", productId));

    String normalizedCode = Sku.normalizeSkuCode(rawSkuCode);
    if (skuRepository.existsBySkuCodeIgnoreCase(normalizedCode)) {
      throw new DuplicateSkuCodeException(normalizedCode);
    }

    Sku sku = product.addSku(normalizedCode, price, attributes, active);
    try {
      productRepository.flush();
    } catch (DataIntegrityViolationException ex) {
      throw new DuplicateSkuCodeException(normalizedCode);
    }

    eventPublisher.publishEvent(new SkuCreatedEvent(sku.getId(), product.getId(), sku.getSkuCode()));
    evictProductCache(product.getSlug());
    return SkuView.from(sku);
  }

  @Transactional
  public SkuView updateSku(
      UUID productId,
      UUID skuId,
      Money newPrice,
      Map<String, String> newAttributes,
      Boolean active) {
    Sku sku = skuRepository
        .findWithProductById(skuId)
        .filter(s -> s.getProduct().getId().equals(productId))
        .orElseThrow(() -> new ResourceNotFoundException("Sku", skuId));

    sku.update(newPrice, newAttributes, active);
    evictProductCache(sku.getProduct().getSlug());
    return SkuView.from(sku);
  }

  private void evictProductCache(String slug) {
    runAfterCommitSafely(
        "evict product cache for slug=" + slug,
        () -> {
          Cache cache = cacheManager.getCache(CatalogCacheConfig.PRODUCT_CACHE);
          if (cache != null) {
            cache.evict(slug);
          }
        });
  }

  private void evictCategoryTreeCache() {
    runAfterCommitSafely(
        "clear category tree cache",
        () -> {
          Cache cache = cacheManager.getCache(CatalogCacheConfig.CATEGORY_TREE_CACHE);
          if (cache != null) {
            cache.clear();
          }
        });
  }

  private static void runAfterCommitSafely(String actionName, Runnable action) {
    Runnable safeAction = () -> {
      try {
        action.run();
      } catch (RuntimeException ex) {
        log.warn("Failed to {} after commit: {}", actionName, ex.getMessage());
      }
    };

    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              safeAction.run();
            }
          });
    } else {
      safeAction.run();
    }
  }

  private static ProductDetailView toDetailView(Product product) {
    var skus = product.getSkus().stream()
        .sorted(Comparator.comparing(Sku::getSkuCode))
        .map(SkuView::from)
        .toList();

    return new ProductDetailView(
        product.getId(),
        product.getCategoryId(),
        product.getSlug(),
        product.getName(),
        product.getDescription(),
        product.getStatus().name(),
        product.getCreatedAt(),
        skus);
  }
}
