package com.flashsale.engine.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "orders", indexes = {
        @Index(name = "idx_orders_user_sale", columnList = "user_id, sale_id"), // For querying user's orders
        @Index(name = "idx_orders_idempotency", columnList = "idempotency_key", unique = true) // Crucial for deduplication
})
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracking_id", length = 64, nullable = false, unique = true)
    private String trackingId;

    @Column(name = "sale_id", length = 64, nullable = false)
    private String saleId;

    @Column(name = "user_id", length = 64, nullable = false)
    private String userId;

    @Column(name = "product_id", length = 64, nullable = false)
    private String productId;

    @Column(nullable = false)
    private Integer quantity;

    @Column(length = 20, nullable = false)
    private String status;

    @Column(name = "idempotency_key", length = 128, nullable = false, unique = true)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
