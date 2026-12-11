package com.jei.ecommerce.catalog.internal.models;

import com.jei.ecommerce.catalog.internal.utils.SlugUtils;
import com.jei.ecommerce.shared.models.AuditableEntity;
import com.jei.ecommerce.shared.models.Money;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "products")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends AuditableEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @Column(name = "category_id", nullable = false)
  private UUID categoryId;

  @Column(name = "slug", nullable = false, unique = true, length = 160)
  private String slug;

  @Column(name = "name", nullable = false, length = 200)
  private String name;

  @Column(name = "description", nullable = false, columnDefinition = "text")
  private String description;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 20)
  private ProductStatus status;

  @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
  private List<Sku> skus = new ArrayList<>();

  private Product(
      UUID id,
      UUID categoryId,
      String slug,
      String name,
      String description,
      ProductStatus status) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.categoryId = Objects.requireNonNull(categoryId, "categoryId must not be null");
    this.slug = SlugUtils.normalize(slug);
    this.name = requireNonBlank(name, "name");
    this.description = requireNonBlank(description, "description");
    this.status = Objects.requireNonNull(status, "status must not be null");
  }

  public static Product create(
      UUID categoryId, String slug, String name, String description, ProductStatus status) {
    return new Product(
        UuidV7Generator.next(),
        categoryId,
        slug,
        name,
        description,
        status == null ? ProductStatus.DRAFT : status);
  }

  public void update(
      UUID categoryId, String slug, String name, String description, ProductStatus status) {
    if (categoryId != null) {
      this.categoryId = categoryId;
    }
    if (slug != null) {
      this.slug = SlugUtils.normalize(slug);
    }
    if (name != null) {
      this.name = requireNonBlank(name, "name");
    }
    if (description != null) {
      this.description = requireNonBlank(description, "description");
    }
    if (status != null) {
      this.status = status;
    }
  }

  public void archive() {
    this.status = ProductStatus.ARCHIVED;
  }

  public boolean isActive() {
    return this.status == ProductStatus.ACTIVE;
  }

  public Sku addSku(String skuCode, Money price, Map<String, String> attributes, boolean active) {
    Sku sku = Sku.create(this, skuCode, price, attributes, active);
    this.skus.add(sku);
    return sku;
  }

  public List<Sku> getSkus() {
    return Collections.unmodifiableList(skus);
  }

  private static String requireNonBlank(String value, String fieldName) {
    Objects.requireNonNull(value, fieldName + " must not be null");
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException(fieldName + " must not be blank");
    }
    return trimmed;
  }
}
