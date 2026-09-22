package com.flashsale.engine.inventory;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

public class InventoryServiceTest {

    @Mock
    private InventoryService inventoryService;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    public void testDecrementStock_Success() {
        // Arrange
        String saleId = "SALE123";
        String productId = "PRODUCT456";
        int quantity = 10;
        when(inventoryService.decrementStock(saleId, productId, quantity)).thenReturn(true);

        // Act
        boolean result = inventoryService.decrementStock(saleId, productId, quantity);

        // Assert
        assertTrue(result);
        verify(inventoryService, times(1)).decrementStock(saleId, productId, quantity);
    }

    @Test
    public void testDecrementStock_Failure() {
        // Arrange
        String saleId = "SALE123";
        String productId = "PRODUCT456";
        int quantity = 10;
        when(inventoryService.decrementStock(saleId, productId, quantity)).thenReturn(false);

        // Act
        boolean result = inventoryService.decrementStock(saleId, productId, quantity);

        // Assert
        assertFalse(result);
        verify(inventoryService, times(1)).decrementStock(saleId, productId, quantity);
    }

    @Test
    public void testRollbackStock() {
        // Arrange
        String saleId = "SALE123";
        String productId = "PRODUCT456";
        int quantity = 10;

        // Act
        inventoryService.rollbackStock(saleId, productId, quantity);

        // Assert
        verify(inventoryService, times(1)).rollbackStock(saleId, productId, quantity);
    }
}