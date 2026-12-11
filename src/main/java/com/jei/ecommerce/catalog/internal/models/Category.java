package com.jei.ecommerce.catalog.internal.models;

import com.jei.ecommerce.catalog.internal.utils.SlugUtils;
import com.jei.ecommerce.shared.models.AuditableEntity;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "categories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category extends AuditableEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @Column(name = "parent_id")
  private UUID parentId;

  @Column(name = "slug", nullable = false, unique = true, length = 120)
  private String slug;

  @Column(name = "name", nullable = false, length = 120)
  private String name;

  private Category(UUID id, UUID parentId, String slug, String name) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.parentId = parentId;
    this.slug = SlugUtils.normalize(slug);
    this.name = normalizeName(name);
  }

  public static Category create(String name, String slug, UUID parentId) {
    return new Category(UuidV7Generator.next(), parentId, slug, name);
  }

  private static String normalizeName(String rawName) {
    Objects.requireNonNull(rawName, "name must not be null");
    String trimmed = rawName.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException("category name must not be blank");
    }
    return trimmed;
  }
}
