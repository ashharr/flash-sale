package com.flashsale.engine.controller;

import com.flashsale.engine.dto.request.OrderRequest;
import com.flashsale.engine.dto.response.OrderResponse;
import com.flashsale.engine.inventory.InventoryService;
import com.flashsale.engine.order.OrderCreatedEvent;
import com.flashsale.engine.order.OrderEventPublisher;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/flash-sales")
public class FlashSaleController {

    private final InventoryService inventoryService;
    private final OrderEventPublisher orderEventPublisher;

    public FlashSaleController(InventoryService inventoryService, OrderEventPublisher orderEventPublisher) {
        this.inventoryService = inventoryService;
        this.orderEventPublisher = orderEventPublisher;
    }

    @PostMapping("/{saleId}/orders")
    public ResponseEntity<OrderResponse> placeOrder(
            @PathVariable String saleId,
            @RequestHeader("X-User-Id") String userId, // Injected by API Gateway post-AuthN[cite: 1]
            @Valid @RequestBody OrderRequest request) {

        // 1. Try to decrement inventory atomically in Redis
        boolean isSecured = inventoryService.decrementStock(saleId, request.getProductId(), request.getQuantity());

        if (!isSecured) {
            // Fast Path Failure (Sold Out)
            return ResponseEntity.status(HttpStatus.CONFLICT).body(OrderResponse.builder()
                    .errorCode("OUT_OF_STOCK")
                    .message("Requested quantity exceeds available inventory.") // 409 Conflict response payload[cite: 1]
                    .build());
        }

        String trackingId = "track_" + UUID.randomUUID().toString().substring(0, 8);

        OrderCreatedEvent event = new OrderCreatedEvent(
                saleId, userId, request.getProductId(),
                request.getQuantity(), request.getIdempotencyKey(), trackingId
        );

        try {
            // 2. Publish event to Kafka
            orderEventPublisher.publishOrderCreated(event);
        } catch (Exception e) {
            // If kafkaTemplate.send() fails, rollback the Redis inventory (increment back)[cite: 1]
            inventoryService.rollbackStock(saleId, request.getProductId(), request.getQuantity());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }

        // Fast Path Success
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(OrderResponse.builder()
                .status("PROCESSING")
                .message("Inventory secured. Order is being processed.") // 202 Accepted response payload[cite: 1]
                .trackingId(trackingId)
                .build());
    }
}
