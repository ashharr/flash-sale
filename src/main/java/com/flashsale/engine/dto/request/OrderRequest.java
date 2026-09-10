package com.flashsale.engine.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class OrderRequest {
    @NotBlank
    private String productId;

    @NotNull
    @Min(1) // Input Validation ensures quantity > 0
    private Integer quantity;

    @NotBlank
    private String idempotencyKey;
}
