package com.flashsale.engine.dto.response;

import com.flashsale.engine.entity.Order;
import java.time.LocalDateTime;

public record OrderStatusResponse(
        String trackingId,
        String saleId,
        String userId,
        String productId,
        Integer quantity,
        String status,
        LocalDateTime createdAt
) {
    public static OrderStatusResponse from(Order order) {
        return new OrderStatusResponse(
                order.getTrackingId(),
                order.getSaleId(),
                order.getUserId(),
                order.getProductId(),
                order.getQuantity(),
                order.getStatus(),
                order.getCreatedAt()
        );
    }
}
