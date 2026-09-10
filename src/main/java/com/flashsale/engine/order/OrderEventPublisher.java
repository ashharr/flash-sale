package com.flashsale.engine.order;

public interface OrderEventPublisher {
    void publishOrderCreated(OrderCreatedEvent event);
}