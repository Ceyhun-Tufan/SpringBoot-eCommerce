package com.jei.ecommerce.catalog.internal.services;

import com.jei.ecommerce.catalog.internal.config.CatalogCacheConfig;
import com.jei.ecommerce.catalog.internal.models.Category;
import com.jei.ecommerce.catalog.internal.models.Product;
import com.jei.ecommerce.catalog.internal.models.ProductDetailView;
import com.jei.ecommerce.catalog.internal.models.ProductStatus;
import com.jei.ecommerce.catalog.internal.models.ProductSummaryView;
import com.jei.ecommerce.catalog.internal.models.Sku;
import com.jei.ecommerce.catalog.internal.models.SkuView;
import com.jei.ecommerce.catalog.internal.repositories.CategoryRepository;
import com.jei.ecommerce.catalog.internal.repositories.ProductRepository;
import com.jei.ecommerce.catalog.internal.repositories.ProductSearchRepository;
import com.jei.ecommerce.catalog.internal.repositories.ProductSearchRepository.ProductSearchHit;
import com.jei.ecommerce.catalog.internal.repositories.ProductSearchRepository.SearchCriteria;
import com.jei.ecommerce.catalog.internal.repositories.ProductSearchRepository.SearchCursor;
import com.jei.ecommerce.catalog.internal.utils.SlugUtils;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import com.jei.ecommerce.shared.utils.CursorCodec;
import com.jei.ecommerce.shared.web.CursorPage;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductQueryService {

  private static final int DEFAULT_LIMIT = 20;
  private static final int MAX_LIMIT = 100;

  private final ProductRepository productRepository;
  private final ProductSearchRepository productSearchRepository;
  private final CategoryRepository categoryRepository;

  @Transactional(readOnly = true)
  @Cacheable(
      cacheNames = CatalogCacheConfig.PRODUCT_CACHE,
      key = "#slug.trim().toLowerCase(T(java.util.Locale).ROOT)",
      sync = true)
  public ProductDetailView getActiveProductBySlug(String slug) {
    String normalizedSlug = SlugUtils.normalize(slug);
    Product product =
        productRepository
            .findWithSkusBySlugAndStatus(normalizedSlug, ProductStatus.ACTIVE)
            .orElseThrow(() -> new ResourceNotFoundException("Product", normalizedSlug));

    List<SkuView> activeSkus =
        product.getSkus().stream()
            .filter(Sku::isActive)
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
        activeSkus);
  }

  @Transactional(readOnly = true)
  public CursorPage<ProductSummaryView> searchProducts(
      String query,
      String categorySlug,
      Long minPriceMinor,
      Long maxPriceMinor,
      String cursor,
      Integer requestedLimit) {
    int limit = normalizeLimit(requestedLimit);
    validatePriceBounds(minPriceMinor, maxPriceMinor);

    UUID categoryId = null;
    if (categorySlug != null && !categorySlug.isBlank()) {
      String normalizedCategory = SlugUtils.normalize(categorySlug);
      Category category = categoryRepository.findBySlug(normalizedCategory).orElse(null);
      if (category == null) {
        return CursorPage.of(List.of(), null, limit);
      }
      categoryId = category.getId();
    }

    SearchCursor decodedCursor = decodeCursor(cursor);
    List<ProductSearchHit> hits =
        productSearchRepository.searchActiveProducts(
            new SearchCriteria(query, categoryId, minPriceMinor, maxPriceMinor, decodedCursor, limit));

    if (hits.isEmpty()) {
      return CursorPage.of(List.of(), null, limit);
    }

    boolean hasNext = hits.size() > limit;
    List<ProductSearchHit> pageHits = hasNext ? hits.subList(0, limit) : hits;
    List<UUID> orderedIds = pageHits.stream().map(ProductSearchHit::id).toList();

    Map<UUID, Product> productsById =
        productRepository.findAllWithSkusByIdIn(orderedIds).stream()
            .collect(Collectors.toMap(Product::getId, Function.identity()));

    List<ProductSummaryView> items =
        orderedIds.stream()
            .map(productsById::get)
            .filter(java.util.Objects::nonNull)
            .map(ProductQueryService::toSummaryView)
            .toList();

    String nextCursor = null;
    if (hasNext && !pageHits.isEmpty()) {
      ProductSearchHit last = pageHits.getLast();
      nextCursor = encodeCursor(last);
    }

    return CursorPage.of(items, nextCursor, limit);
  }

  static int normalizeLimit(Integer requestedLimit) {
    if (requestedLimit == null) {
      return DEFAULT_LIMIT;
    }
    if (requestedLimit < 1 || requestedLimit > MAX_LIMIT) {
      throw new IllegalArgumentException(
          "limit must be between 1 and %d".formatted(MAX_LIMIT));
    }
    return requestedLimit;
  }

  static void validatePriceBounds(Long minPriceMinor, Long maxPriceMinor) {
    if (minPriceMinor != null && minPriceMinor < 0) {
      throw new IllegalArgumentException("minPrice must not be negative");
    }
    if (maxPriceMinor != null && maxPriceMinor < 0) {
      throw new IllegalArgumentException("maxPrice must not be negative");
    }
    if (minPriceMinor != null && maxPriceMinor != null && minPriceMinor > maxPriceMinor) {
      throw new IllegalArgumentException("minPrice must not exceed maxPrice");
    }
  }

  static String encodeCursor(ProductSearchHit hit) {
    String raw = hit.rank() + "|" + hit.createdAt() + "|" + hit.id();
    return CursorCodec.encode(raw);
  }

  static SearchCursor decodeCursor(String encodedCursor) {
    String raw = CursorCodec.decode(encodedCursor);
    if (raw == null) {
      return null;
    }
    String[] parts = raw.split("\\|", 3);
    if (parts.length != 3) {
      throw new IllegalArgumentException("Invalid pagination cursor");
    }
    try {
      return new SearchCursor(
          Double.parseDouble(parts[0]), Instant.parse(parts[1]), UUID.fromString(parts[2]));
    } catch (RuntimeException ex) {
      throw new IllegalArgumentException("Invalid pagination cursor", ex);
    }
  }

  private static ProductSummaryView toSummaryView(Product product) {
    List<Sku> activeSkus = product.getSkus().stream().filter(Sku::isActive).toList();
    Long minPrice = null;
    Long maxPrice = null;
    String currency = null;

    for (Sku sku : activeSkus) {
      long price = sku.getPriceMinor();
      minPrice = minPrice == null ? price : Math.min(minPrice, price);
      maxPrice = maxPrice == null ? price : Math.max(maxPrice, price);
      if (currency == null) {
        currency = sku.getCurrency();
      }
    }

    return new ProductSummaryView(
        product.getId(),
        product.getCategoryId(),
        product.getSlug(),
        product.getName(),
        minPrice,
        maxPrice,
        currency,
        activeSkus.size(),
        product.getCreatedAt());
  }
}
