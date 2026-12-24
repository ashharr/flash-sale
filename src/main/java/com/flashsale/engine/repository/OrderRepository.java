package com.flashsale.engine.repository;

import com.flashsale.engine.entity.Order;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    boolean existsByIdempotencyKey(String idempotencyKey); // Deduplication check
    Optional<Order> findByTrackingId(String trackingId);
    List<Order> findBySaleIdOrderByCreatedAtDesc(String saleId, Pageable pageable);
}
