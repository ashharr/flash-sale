package com.flashsale.engine.order;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class OrderCreatedEvent {
    private String saleId;
    private String userId;
    private String productId;
    private int quantity;
    private String idempotencyKey;
    private String trackingId;
}
