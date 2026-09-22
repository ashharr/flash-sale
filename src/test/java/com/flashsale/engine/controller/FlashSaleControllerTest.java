package com.flashsale.engine.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.flashsale.engine.dto.request.OrderRequest;
import com.flashsale.engine.dto.response.OrderResponse;
import com.flashsale.engine.inventory.InventoryService;
import com.flashsale.engine.order.OrderCreatedEvent;
import com.flashsale.engine.order.OrderEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

public class FlashSaleControllerTest {

    @Mock
    private InventoryService inventoryService;

    @Mock
    private OrderEventPublisher orderEventPublisher;

    @InjectMocks
    private FlashSaleController flashSaleController;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    public void testPlaceOrder_Success() {
        // Arrange
        String saleId = "SALE123";
        String userId = "USER456";
        OrderRequest request = new OrderRequest("PRODUCT789", 5, "idempotencyKey123");
        String trackingId = "track_" + UUID.randomUUID().toString().substring(0, 8);

        when(inventoryService.decrementStock(saleId, request.getProductId(), request.getQuantity())).thenReturn(true);
        doNothing().when(orderEventPublisher).publishOrderCreated(any(OrderCreatedEvent.class));

        // Act
        ResponseEntity<OrderResponse> response = flashSaleController.placeOrder(saleId, userId, request);

        // Assert
        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("PROCESSING", response.getBody().getStatus());
        assertEquals("Inventory secured. Order is being processed.", response.getBody().getMessage());
        assertTrue(response.getBody().getTrackingId().matches("track_[a-zA-Z0-9]{8}"));

        verify(inventoryService, times(1)).decrementStock(saleId, request.getProductId(), request.getQuantity());
        verify(orderEventPublisher, times(1)).publishOrderCreated(any(OrderCreatedEvent.class));
    }

    @Test
    public void testPlaceOrder_OutOfStock() {
        // Arrange
        String saleId = "SALE123";
        String userId = "USER456";
        OrderRequest request = new OrderRequest("PRODUCT789", 5, "idempotencyKey123");

        when(inventoryService.decrementStock(saleId, request.getProductId(), request.getQuantity())).thenReturn(false);

        // Act
        ResponseEntity<OrderResponse> response = flashSaleController.placeOrder(saleId, userId, request);

        // Assert
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("OUT_OF_STOCK", response.getBody().getStatus());
        assertEquals("Requested quantity exceeds available inventory.", response.getBody().getMessage());
        assertNull(response.getBody().getTrackingId());

        verify(inventoryService, times(1)).decrementStock(saleId, request.getProductId(), request.getQuantity());
        verify(orderEventPublisher, never()).publishOrderCreated(any(OrderCreatedEvent.class));
    }

    @Test
    public void testPlaceOrder_KafkaFailure() {
        // Arrange
        String saleId = "SALE123";
        String userId = "USER456";
        OrderRequest request = new OrderRequest("PRODUCT789", 5, "idempotencyKey123");

        when(inventoryService.decrementStock(saleId, request.getProductId(), request.getQuantity())).thenReturn(true);
        doThrow(new RuntimeException("Kafka Error")).when(orderEventPublisher).publishOrderCreated(any(OrderCreatedEvent.class));

        // Act
        ResponseEntity<OrderResponse> response = flashSaleController.placeOrder(saleId, userId, request);

        // Assert
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());

        verify(inventoryService, times(1)).decrementStock(saleId, request.getProductId(), request.getQuantity());
        verify(inventoryService, times(1)).rollbackStock(saleId, request.getProductId(), request.getQuantity());
        verify(orderEventPublisher, times(1)).publishOrderCreated(any(OrderCreatedEvent.class));
    }
}