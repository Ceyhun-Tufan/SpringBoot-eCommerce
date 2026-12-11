package com.jei.ecommerce.shared.config;

import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.RedisSerializer;

@Slf4j
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

  @Bean
  public RedisCacheConfiguration redisCacheConfiguration() {
    return RedisCacheConfiguration.defaultCacheConfig()
        .entryTtl(Duration.ofMinutes(10))
        .disableCachingNullValues()
        .prefixCacheNameWith("cache:")
        .serializeKeysWith(
            RedisSerializationContext.SerializationPair.fromSerializer(RedisSerializer.string()))
        .serializeValuesWith(
            RedisSerializationContext.SerializationPair.fromSerializer(RedisSerializer.json()));
  }

  /**
   * Graceful degradation: if Redis is temporarily unavailable, log the failure and let callers fall
   * back to PostgreSQL instead of failing reads with HTTP 500.
   */
  @Override
  public CacheErrorHandler errorHandler() {
    return new CacheErrorHandler() {
      @Override
      public void handleCacheGetError(RuntimeException ex, Cache cache, Object key) {
        log.warn("Redis cache GET failed for cache='{}', key='{}': {}", cache.getName(), key, ex.getMessage());
      }

      @Override
      public void handleCachePutError(RuntimeException ex, Cache cache, Object key, Object value) {
        log.warn("Redis cache PUT failed for cache='{}', key='{}': {}", cache.getName(), key, ex.getMessage());
      }

      @Override
      public void handleCacheEvictError(RuntimeException ex, Cache cache, Object key) {
        log.warn("Redis cache EVICT failed for cache='{}', key='{}': {}", cache.getName(), key, ex.getMessage());
      }

      @Override
      public void handleCacheClearError(RuntimeException ex, Cache cache) {
        log.warn("Redis cache CLEAR failed for cache='{}': {}", cache.getName(), ex.getMessage());
      }
    };
  }
}
