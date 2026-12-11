package com.jei.ecommerce.catalog.internal.repositories;

import com.jei.ecommerce.catalog.internal.models.Sku;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkuRepository extends JpaRepository<Sku, UUID> {

  boolean existsBySkuCodeIgnoreCase(String skuCode);

  @EntityGraph(attributePaths = "product")
  Optional<Sku> findWithProductById(UUID id);

  @EntityGraph(attributePaths = "product")
  List<Sku> findAllWithProductByIdIn(Collection<UUID> ids);
}
