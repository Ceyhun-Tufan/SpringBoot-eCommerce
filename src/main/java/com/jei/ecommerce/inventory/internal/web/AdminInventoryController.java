package com.jei.ecommerce.inventory.internal.web;

import com.jei.ecommerce.inventory.internal.services.InventoryService;
import com.jei.ecommerce.shared.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/inventory")
@RequiredArgsConstructor
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
@Tag(name = "Inventory Admin", description = "Admin stock inspection and restocking")
public class AdminInventoryController {

  private final InventoryService inventoryService;

  @GetMapping("/{skuId}")
  @Operation(summary = "Get current available and reserved stock for a SKU")
  public InventoryResponse getStock(@PathVariable UUID skuId) {
    return InventoryResponse.from(inventoryService.getRequiredStock(skuId));
  }

  @PatchMapping("/{skuId}/restock")
  @Operation(summary = "Atomically add available stock for a SKU")
  public InventoryResponse restock(
      @PathVariable UUID skuId, @Valid @RequestBody RestockRequest request) {
    return InventoryResponse.from(inventoryService.restock(skuId, request.quantity()));
  }
}
