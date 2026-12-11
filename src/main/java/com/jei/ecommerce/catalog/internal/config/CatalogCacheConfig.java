package com.jei.ecommerce.catalog.internal.config;

import java.time.Duration;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;

@Configuration
public class CatalogCacheConfig {

  public static final String PRODUCT_CACHE = "catalog:product";
  public static final String CATEGORY_TREE_CACHE = "catalog:categories:tree";

  @Bean
  public RedisCacheManagerBuilderCustomizer catalogCacheCustomizer(
      RedisCacheConfiguration defaultConfig) {
    return builder ->
        builder
            .withCacheConfiguration(PRODUCT_CACHE, defaultConfig.entryTtl(Duration.ofMinutes(10)))
            .withCacheConfiguration(
                CATEGORY_TREE_CACHE, defaultConfig.entryTtl(Duration.ofMinutes(30)));
  }
}
