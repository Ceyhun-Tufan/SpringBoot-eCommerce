package com.jei.ecommerce.catalog.internal.services;

import com.jei.ecommerce.catalog.api.CatalogQueryPort;
import com.jei.ecommerce.catalog.api.SkuSnapshot;
import com.jei.ecommerce.catalog.internal.models.Product;
import com.jei.ecommerce.catalog.internal.models.Sku;
import com.jei.ecommerce.catalog.internal.repositories.SkuRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CatalogQueryService implements CatalogQueryPort {

  private final SkuRepository skuRepository;

  @Override
  @Transactional(readOnly = true)
  public Optional<SkuSnapshot> findSkuById(UUID skuId) {
    if (skuId == null) {
      return Optional.empty();
    }
    return skuRepository.findWithProductById(skuId).map(CatalogQueryService::toSnapshot);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, SkuSnapshot> findSkusByIds(Collection<UUID> skuIds) {
    if (skuIds == null || skuIds.isEmpty()) {
      return Map.of();
    }
    Map<UUID, SkuSnapshot> result = new LinkedHashMap<>();
    for (Sku sku : skuRepository.findAllWithProductByIdIn(skuIds)) {
      result.put(sku.getId(), toSnapshot(sku));
    }
    return result;
  }

  private static SkuSnapshot toSnapshot(Sku sku) {
    Product product = sku.getProduct();
    return new SkuSnapshot(
        sku.getId(),
        product.getId(),
        product.getSlug(),
        product.getName(),
        sku.getSkuCode(),
        sku.price(),
        sku.getAttributes(),
        sku.isPurchasable());
  }
}
