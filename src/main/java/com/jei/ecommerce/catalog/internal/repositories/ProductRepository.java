package com.jei.ecommerce.catalog.internal.repositories;

import com.jei.ecommerce.catalog.internal.models.Product;
import com.jei.ecommerce.catalog.internal.models.ProductStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, UUID> {

  boolean existsBySlug(String slug);

  @EntityGraph(attributePaths = "skus")
  Optional<Product> findWithSkusById(UUID id);

  @EntityGraph(attributePaths = "skus")
  Optional<Product> findWithSkusBySlugAndStatus(String slug, ProductStatus status);

  @EntityGraph(attributePaths = "skus")
  List<Product> findAllWithSkusByIdIn(Collection<UUID> ids);
}
