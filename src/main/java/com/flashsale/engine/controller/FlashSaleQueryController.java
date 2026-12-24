package com.flashsale.engine.controller;

import com.flashsale.engine.dto.response.OrderStatusResponse;
import com.flashsale.engine.dto.response.StockResponse;
import com.flashsale.engine.inventory.InventoryService;
import com.flashsale.engine.repository.OrderRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/flash-sales")
public class FlashSaleQueryController {

    private final InventoryService inventoryService;
    private final OrderRepository orderRepository;

    public FlashSaleQueryController(InventoryService inventoryService, OrderRepository orderRepository) {
        this.inventoryService = inventoryService;
        this.orderRepository = orderRepository;
    }

    @GetMapping("/{saleId}/products/{productId}/stock")
    public ResponseEntity<StockResponse> getStock(
            @PathVariable String saleId,
            @PathVariable String productId) {
        return ResponseEntity.ok(new StockResponse(saleId, productId, inventoryService.getStock(saleId, productId)));
    }

    @GetMapping("/{saleId}/orders/{trackingId}")
    public ResponseEntity<OrderStatusResponse> getOrderStatus(
            @PathVariable String saleId,
            @PathVariable String trackingId) {
        return orderRepository.findByTrackingId(trackingId)
                .filter(order -> order.getSaleId().equals(saleId))
                .map(OrderStatusResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{saleId}/orders/recent")
    public ResponseEntity<List<OrderStatusResponse>> getRecentOrders(
            @PathVariable String saleId,
            @RequestParam(defaultValue = "20") int limit) {
        int clamped = Math.min(Math.max(limit, 1), 100);
        Pageable pageable = PageRequest.of(0, clamped);
        List<OrderStatusResponse> orders = orderRepository
                .findBySaleIdOrderByCreatedAtDesc(saleId, pageable)
                .stream()
                .map(OrderStatusResponse::from)
                .toList();
        return ResponseEntity.ok(orders);
    }
}
