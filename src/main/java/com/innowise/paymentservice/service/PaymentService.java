package com.innowise.paymentservice.service;

import com.innowise.paymentservice.event.CreatePaymentEvent;
import com.innowise.paymentservice.event.PaymentEventProducer;
import com.innowise.paymentservice.exception.DuplicatePaymentException;
import com.innowise.paymentservice.exception.IdempotencyConflictException;
import com.innowise.paymentservice.exception.InvalidDateRangeException;
import com.innowise.paymentservice.exception.InvalidIdempotencyKeyException;
import com.innowise.paymentservice.exception.OrderAccessDeniedException;
import com.innowise.paymentservice.exception.OrderAmountMismatchException;
import com.innowise.paymentservice.exception.OrderNotPayableException;
import com.innowise.paymentservice.exception.PaymentNotFoundException;
import com.innowise.paymentservice.integration.order.OrderInfoDto;
import com.innowise.paymentservice.integration.order.OrderServiceClient;
import com.innowise.paymentservice.integration.random.RandomNumberClient;
import com.innowise.paymentservice.mapper.PaymentMapper;
import com.innowise.paymentservice.model.dto.PaymentCreateDto;
import com.innowise.paymentservice.model.dto.PaymentCreationResult;
import com.innowise.paymentservice.model.dto.PaymentResponseDto;
import com.innowise.paymentservice.model.dto.PaymentTotalDto;
import com.innowise.paymentservice.model.entity.Payment;
import com.innowise.paymentservice.model.entity.PaymentStatus;
import com.innowise.paymentservice.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 255;

    private final PaymentRepository paymentRepository;
    private final PaymentMapper paymentMapper;
    private final RandomNumberClient randomNumberClient;
    private final PaymentEventProducer paymentEventProducer;
    private final OrderServiceClient orderServiceClient;
    
    public PaymentCreationResult create(UUID userId, PaymentCreateDto dto, String idempotencyKey) {
        String key = normalizeIdempotencyKey(idempotencyKey);

        if (key != null) {
            Optional<Payment> replay = paymentRepository
                    .findByUserIdAndIdempotencyKey(userId.toString(), key);
            if (replay.isPresent()) {
                return new PaymentCreationResult(replay(userId, dto, replay.get()), false);
            }
        }

        Optional<Payment> existingForOrder = paymentRepository.findByOrderId(dto.getOrderId().toString());
        if (existingForOrder.isPresent()) {
            return new PaymentCreationResult(replay(userId, dto, existingForOrder.get()), false);
        }

        OrderInfoDto order = orderServiceClient.getOrder(dto.getOrderId());
        validateOrder(userId, dto.getPaymentAmount(), order);

        int randomNumber = randomNumberClient.generate();

        Payment payment = paymentMapper.toEntity(dto);
        payment.setUserId(userId.toString());
        payment.setStatus(randomNumber % 2 == 0 ? PaymentStatus.SUCCESS : PaymentStatus.FAILED);
        payment.setTimestamp(Instant.now());
        payment.setIdempotencyKey(key);

        Payment saved;
        try {
            saved = paymentRepository.save(payment);
        } catch (DuplicateKeyException ex) {
            Optional<Payment> winner = key == null
                    ? Optional.empty()
                    : paymentRepository.findByUserIdAndIdempotencyKey(userId.toString(), key);
            if (winner.isEmpty()) {
                winner = paymentRepository.findByOrderId(dto.getOrderId().toString());
            }
            if (winner.isPresent()) {
                return new PaymentCreationResult(replay(userId, dto, winner.get()), false);
            }
            throw new DuplicatePaymentException("A payment for this order already exists", ex);
        }

        paymentEventProducer.publish(CreatePaymentEvent.of(saved));
        return new PaymentCreationResult(paymentMapper.toResponse(saved), true);
    }

    private PaymentResponseDto replay(UUID userId, PaymentCreateDto dto, Payment existing) {
        if (!existing.getUserId().equals(userId.toString())) {
            throw new OrderAccessDeniedException("Order does not belong to the current user");
        }
        boolean sameOrder = existing.getOrderId().equals(dto.getOrderId().toString());
        boolean sameAmount = existing.getPaymentAmount() != null
                && existing.getPaymentAmount().compareTo(dto.getPaymentAmount()) == 0;
        if (!sameOrder || !sameAmount) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key or order was already used for a different payment");
        }
        return paymentMapper.toResponse(existing);
    }

    private static String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null) {
            return null;
        }
        String trimmed = idempotencyKey.trim();
        if (trimmed.isEmpty()) {
            throw new InvalidIdempotencyKeyException("Idempotency-Key must not be blank");
        }
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new InvalidIdempotencyKeyException(
                    "Idempotency-Key must be at most " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters");
        }
        return trimmed;
    }

    public List<PaymentResponseDto> search(UUID currentUserId,
                                           boolean admin,
                                           UUID userId,
                                           UUID orderId,
                                           PaymentStatus status) {
        if (!admin && userId != null && !userId.equals(currentUserId)) {
            throw new AccessDeniedException("Access denied");
        }

        UUID effectiveUserId = admin ? userId : currentUserId;
        return paymentRepository.search(
                        effectiveUserId == null ? null : effectiveUserId.toString(),
                        orderId == null ? null : orderId.toString(),
                        status)
                .stream()
                .map(paymentMapper::toResponse)
                .toList();
    }

    public PaymentResponseDto getById(String id, UUID currentUserId, boolean admin) {
        Payment payment = findOrThrow(id);
        if (!admin && !currentUserId.toString().equals(payment.getUserId())) {
            throw new AccessDeniedException("Access denied");
        }
        return paymentMapper.toResponse(payment);
    }

    public PaymentTotalDto totalForUser(UUID userId, Instant from, Instant to) {
        validateRange(from, to);
        return new PaymentTotalDto(paymentRepository.sum(userId.toString(), from, to));
    }

    public PaymentTotalDto totalForAll(Instant from, Instant to) {
        validateRange(from, to);
        return new PaymentTotalDto(paymentRepository.sum(null, from, to));
    }

    private static void validateOrder(UUID userId, BigDecimal paymentAmount, OrderInfoDto order) {
        if (!userId.equals(order.userId())) {
            throw new OrderAccessDeniedException("Order does not belong to the current user");
        }
        if (!"NEW".equals(order.status())) {
            throw new OrderNotPayableException("Order is not payable in status " + order.status());
        }
        if (order.totalPrice() == null || order.totalPrice().compareTo(paymentAmount) != 0) {
            throw new OrderAmountMismatchException(
                    "Payment amount does not match the order total");
        }
    }

    private Payment findOrThrow(String id) {
        return paymentRepository.findById(id)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + id));
    }

    private static void validateRange(Instant from, Instant to) {
        if (from == null || to == null) {
            throw new InvalidDateRangeException("Both 'from' and 'to' are required");
        }
        if (from.isAfter(to)) {
            throw new InvalidDateRangeException("'from' must not be after 'to'");
        }
    }
}
