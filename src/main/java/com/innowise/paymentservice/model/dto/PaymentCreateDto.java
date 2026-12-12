package com.innowise.paymentservice.model.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The user id, status and timestamp are assigned by the server: the user comes
 * from the JWT, the status from the external random number API.
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PaymentCreateDto {

    @NotNull(message = "orderId is required")
    private UUID orderId;

    @NotNull(message = "paymentAmount is required")
    @Positive(message = "paymentAmount must be positive")
    @Digits(integer = 12, fraction = 2,
            message = "paymentAmount must have at most 12 integer and 2 fractional digits")
    private BigDecimal paymentAmount;
}
