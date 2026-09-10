package com.flashsale.engine.order;

import com.flashsale.engine.entity.Order;
import com.flashsale.engine.repository.OrderRepository;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OrderWorkerListener {

    private final OrderRepository orderRepository;

    public OrderWorkerListener(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @KafkaListener(topics = "flash-sale-orders", groupId = "flash-sale-group")
    @Transactional // The insert operation is bound to a single DB transaction
    public void consumeOrderEvent(OrderCreatedEvent event, Acknowledgment acknowledgment) {

        // Idempotency check: discard duplicate events ensuring billing/fulfillment is accurate
        if (orderRepository.existsByIdempotencyKey(event.getIdempotencyKey())) {
            acknowledgment.acknowledge(); // Ignore duplicate and ACK
            return;
        }

        // Persist order to PostgreSQL
        Order entity = new Order();
        entity.setTrackingId(event.getTrackingId());
        entity.setSaleId(event.getSaleId());
        entity.setUserId(event.getUserId());
        entity.setProductId(event.getProductId());
        entity.setQuantity(event.getQuantity());
        entity.setStatus("PENDING");
        entity.setIdempotencyKey(event.getIdempotencyKey());

        orderRepository.save(entity);

        // Acknowledge ONLY after successful DB commit
        acknowledgment.acknowledge();
    }
}
