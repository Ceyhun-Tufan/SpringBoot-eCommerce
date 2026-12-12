package com.jei.ecommerce.inventory.internal.services;

import com.jei.ecommerce.catalog.api.SkuCreatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Initializes a zero-stock inventory record asynchronously whenever a new SKU is created. */
@Component
@RequiredArgsConstructor
public class SkuInventoryInitializer {

  private final InventoryService inventoryService;

  @ApplicationModuleListener
  public void onSkuCreated(SkuCreatedEvent event) {
    inventoryService.ensureInitialized(event.skuId());
  }
}
