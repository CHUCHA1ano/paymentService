package com.innowise.paymentservice.integration.order;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Response of {@code GET /api/internal/orders/{id}}. Only the fields needed for
 * payment validation are read; unknown JSON fields are ignored by Jackson.
 * <p>
 * {@code status} is a plain string on purpose: paymentService must not fail with
 * a 502 when orderService introduces a status this service does not know yet.
 * Any value other than {@code NEW} is treated as "not payable" (409).
 */
public record OrderInfoDto(
        UUID id,
        UUID userId,
        String status,
        BigDecimal totalPrice) {
}
