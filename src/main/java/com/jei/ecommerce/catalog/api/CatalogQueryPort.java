package com.jei.ecommerce.catalog.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface CatalogQueryPort {

  Optional<SkuSnapshot> findSkuById(UUID skuId);

  Map<UUID, SkuSnapshot> findSkusByIds(Collection<UUID> skuIds);
}
