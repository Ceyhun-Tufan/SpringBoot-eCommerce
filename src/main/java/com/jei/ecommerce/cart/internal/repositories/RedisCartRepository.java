package com.jei.ecommerce.cart.internal.repositories;

import com.jei.ecommerce.cart.internal.models.CartOwner;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Redis Hash-backed shopping cart repository. Stores {@code skuId -> quantity} per cart key with
 * sliding TTL (7 days for guests, 30 days for authenticated users).
 */
@Repository
@RequiredArgsConstructor
public class RedisCartRepository {

  public static final Duration USER_CART_TTL = Duration.ofDays(30);
  public static final Duration GUEST_CART_TTL = Duration.ofDays(7);

  private static final String USER_KEY_PREFIX = "cart:user:";
  private static final String GUEST_KEY_PREFIX = "cart:guest:";

  private final StringRedisTemplate redisTemplate;

  public Map<UUID, Integer> findItems(CartOwner owner) {
    String key = redisKey(owner);
    HashOperations<String, String, String> hashOps = redisTemplate.opsForHash();
    Map<String, String> entries = hashOps.entries(key);
    if (entries.isEmpty()) {
      return Map.of();
    }

    Map<UUID, Integer> items = new LinkedHashMap<>();
    for (Map.Entry<String, String> entry : entries.entrySet()) {
      try {
        UUID skuId = UUID.fromString(entry.getKey());
        int qty = Integer.parseInt(entry.getValue());
        if (qty > 0) {
          items.put(skuId, qty);
        }
      } catch (IllegalArgumentException ignored) {
        // Ignore corrupted hash fields cleanly.
      }
    }
    return items;
  }

  public void putItem(CartOwner owner, UUID skuId, int quantity) {
    String key = redisKey(owner);
    redisTemplate.opsForHash().put(key, skuId.toString(), String.valueOf(quantity));
    redisTemplate.expire(key, ttlFor(owner));
  }

  public void putAllItems(CartOwner owner, Map<UUID, Integer> items) {
    if (items.isEmpty()) {
      return;
    }
    String key = redisKey(owner);
    Map<String, String> serialized = new LinkedHashMap<>();
    for (Map.Entry<UUID, Integer> entry : items.entrySet()) {
      serialized.put(entry.getKey().toString(), String.valueOf(entry.getValue()));
    }
    redisTemplate.opsForHash().putAll(key, serialized);
    redisTemplate.expire(key, ttlFor(owner));
  }

  public void removeItem(CartOwner owner, UUID skuId) {
    String key = redisKey(owner);
    redisTemplate.opsForHash().delete(key, skuId.toString());
    Long remaining = redisTemplate.opsForHash().size(key);
    if (remaining != null && remaining > 0) {
      redisTemplate.expire(key, ttlFor(owner));
    }
  }

  public void clear(CartOwner owner) {
    redisTemplate.delete(redisKey(owner));
  }

  public static String redisKey(CartOwner owner) {
    return (owner.isUser() ? USER_KEY_PREFIX : GUEST_KEY_PREFIX) + owner.identifier();
  }

  private static Duration ttlFor(CartOwner owner) {
    return owner.isUser() ? USER_CART_TTL : GUEST_CART_TTL;
  }
}
