package com.flashsale.engine.repository;

import com.flashsale.engine.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    boolean existsByIdempotencyKey(String idempotencyKey); // Deduplication check
}
