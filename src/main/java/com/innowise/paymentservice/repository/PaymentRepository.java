package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.model.entity.Payment;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface PaymentRepository extends MongoRepository<Payment, String>, PaymentRepositoryCustom {

    Optional<Payment> findByOrderId(String orderId);

    Optional<Payment> findByUserIdAndIdempotencyKey(String userId, String idempotencyKey);
}
