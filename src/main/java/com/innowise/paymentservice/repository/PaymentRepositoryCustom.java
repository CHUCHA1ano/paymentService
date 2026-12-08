package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.model.entity.Payment;
import com.innowise.paymentservice.model.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Dynamic filters (any combination of user/order/status) and the date-range
 * total cannot be expressed as a reasonable number of derived queries, so they
 * are implemented with MongoTemplate.
 */
public interface PaymentRepositoryCustom {

    List<Payment> search(String userId, String orderId, PaymentStatus status);

    /**
     * Sums payment amounts in the inclusive timestamp range. A null user id
     * means "all users" (admin total). Only SUCCESS payments are counted.
     */
    BigDecimal sum(String userId, Instant from, Instant to);
}
