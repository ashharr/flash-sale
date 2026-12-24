package com.flashsale.engine.inventory;

public interface InventoryService {
    boolean decrementStock(String saleId, String productId, int quantity);
    void rollbackStock(String saleId, String productId, int quantity);
    Long getStock(String saleId, String productId);
}
