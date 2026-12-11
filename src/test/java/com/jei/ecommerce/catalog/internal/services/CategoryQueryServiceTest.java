package com.jei.ecommerce.catalog.internal.services;

import static org.assertj.core.api.Assertions.assertThat;

import com.jei.ecommerce.catalog.internal.models.Category;
import com.jei.ecommerce.catalog.internal.models.CategoryTree;
import java.util.List;
import org.junit.jupiter.api.Test;

class CategoryQueryServiceTest {

  @Test
  void buildsMultiLevelCategoryHierarchy() {
    Category electronics = Category.create("Electronics", "electronics", null);
    Category keyboards = Category.create("Keyboards", "keyboards", electronics.getId());
    Category mechanical = Category.create("Mechanical", "mechanical", keyboards.getId());
    Category apparel = Category.create("Apparel", "apparel", null);

    CategoryTree tree =
        CategoryQueryService.buildTree(List.of(apparel, electronics, keyboards, mechanical));

    assertThat(tree.categories()).hasSize(2);
    assertThat(tree.categories().get(0).slug()).isEqualTo("apparel");
    assertThat(tree.categories().get(1).slug()).isEqualTo("electronics");
    assertThat(tree.categories().get(1).children()).hasSize(1);
    assertThat(tree.categories().get(1).children().get(0).slug()).isEqualTo("keyboards");
    assertThat(tree.categories().get(1).children().get(0).children()).hasSize(1);
    assertThat(tree.categories().get(1).children().get(0).children().get(0).slug())
        .isEqualTo("mechanical");
  }
}
