package com.innowise.paymentservice.service;

import com.innowise.paymentservice.event.PaymentEventProducer;
import com.innowise.paymentservice.exception.DuplicatePaymentException;
import com.innowise.paymentservice.exception.IdempotencyConflictException;
import com.innowise.paymentservice.exception.InvalidDateRangeException;
import com.innowise.paymentservice.exception.InvalidIdempotencyKeyException;
import com.innowise.paymentservice.exception.OrderAccessDeniedException;
import com.innowise.paymentservice.exception.OrderAmountMismatchException;
import com.innowise.paymentservice.exception.OrderNotFoundException;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentMapper paymentMapper;

    @Mock
    private RandomNumberClient randomNumberClient;

    @Mock
    private PaymentEventProducer paymentEventProducer;

    @Mock
    private OrderServiceClient orderServiceClient;

    @InjectMocks
    private PaymentService paymentService;

    private static OrderInfoDto order(UUID orderId, UUID userId, String status,
                                      String totalPrice) {
        return new OrderInfoDto(orderId, userId, status, new BigDecimal(totalPrice));
    }

    private static Payment payment(String id, UUID userId, UUID orderId, String amount,
                                   String idempotencyKey) {
        Payment payment = new Payment();
        payment.setId(id);
        payment.setUserId(userId.toString());
        payment.setOrderId(orderId.toString());
        payment.setPaymentAmount(new BigDecimal(amount));
        payment.setIdempotencyKey(idempotencyKey);
        return payment;
    }

    @Test
    void createMarksPaymentAsSuccessForEvenRandomNumberAndPublishesEvent() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));
        Payment payment = new Payment();
        payment.setId("payment-1");
        payment.setOrderId(orderId.toString());
        payment.setPaymentAmount(dto.getPaymentAmount());

        when(orderServiceClient.getOrder(orderId))
                .thenReturn(order(orderId, userId, "NEW", "10.00"));
        when(randomNumberClient.generate()).thenReturn(42);
        when(paymentMapper.toEntity(dto)).thenReturn(payment);
        when(paymentRepository.save(payment)).thenReturn(payment);
        when(paymentMapper.toResponse(payment)).thenReturn(new PaymentResponseDto());

        PaymentCreationResult result = paymentService.create(userId, dto, null);

        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        assertEquals(userId.toString(), payment.getUserId());
        assertNotNull(payment.getTimestamp());
        assertTrue(result.created(), "a brand-new payment must be reported as created");
        verify(paymentEventProducer).publish(any());
    }

    @Test
    void createMarksPaymentAsFailedForOddRandomNumber() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));
        Payment payment = new Payment();
        payment.setId("payment-2");
        payment.setOrderId(orderId.toString());

        when(orderServiceClient.getOrder(orderId))
                .thenReturn(order(orderId, userId, "NEW", "10.00"));
        when(randomNumberClient.generate()).thenReturn(7);
        when(paymentMapper.toEntity(dto)).thenReturn(payment);
        when(paymentRepository.save(payment)).thenReturn(payment);
        when(paymentMapper.toResponse(payment)).thenReturn(new PaymentResponseDto());

        paymentService.create(userId, dto, null);

        assertEquals(PaymentStatus.FAILED, payment.getStatus());
        verify(paymentEventProducer).publish(any());
    }

    @Test
    void createRejectsMissingOrder() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));

        when(orderServiceClient.getOrder(orderId))
                .thenThrow(new OrderNotFoundException("Order not found: " + orderId));

        assertThrows(OrderNotFoundException.class, () -> paymentService.create(userId, dto, null));
        verifyNoInteractions(randomNumberClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createRejectsOrderOwnedByAnotherUser() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));

        when(orderServiceClient.getOrder(orderId))
                .thenReturn(order(orderId, UUID.randomUUID(), "NEW", "10.00"));

        assertThrows(OrderAccessDeniedException.class, () -> paymentService.create(userId, dto, null));
        verifyNoInteractions(randomNumberClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createRejectsOrderThatIsNotNew() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));

        when(orderServiceClient.getOrder(orderId))
                .thenReturn(order(orderId, userId, "PAID", "10.00"));

        assertThrows(OrderNotPayableException.class, () -> paymentService.create(userId, dto, null));
        verifyNoInteractions(randomNumberClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createRejectsOrderWithUnknownStatusInsteadOfFailingWithBadGateway() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));

        // A status added by orderService later must not break deserialization:
        // it is a normal "not payable" outcome (409), not an integration error.
        when(orderServiceClient.getOrder(orderId))
                .thenReturn(order(orderId, userId, "REFUNDED", "10.00"));

        assertThrows(OrderNotPayableException.class, () -> paymentService.create(userId, dto, null));
        verifyNoInteractions(randomNumberClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createRejectsAmountThatDoesNotMatchOrderTotal() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("0.01"));

        when(orderServiceClient.getOrder(orderId))
                .thenReturn(order(orderId, userId, "NEW", "1000.00"));

        assertThrows(OrderAmountMismatchException.class, () -> paymentService.create(userId, dto, null));
        verifyNoInteractions(randomNumberClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createWithSameIdempotencyKeyReturnsOriginalPayment() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));
        Payment existing = payment("payment-1", userId, orderId, "10.00", "key-1");
        PaymentResponseDto response = new PaymentResponseDto();

        when(paymentRepository.findByUserIdAndIdempotencyKey(userId.toString(), "key-1"))
                .thenReturn(Optional.of(existing));
        when(paymentMapper.toResponse(existing)).thenReturn(response);

        PaymentCreationResult result = paymentService.create(userId, dto, "key-1");

        assertSame(response, result.payment());
        assertFalse(result.created(), "an idempotent replay must not be reported as created");
        verifyNoInteractions(randomNumberClient, orderServiceClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createWithSameOrderReturnsOriginalPayment() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));
        Payment existing = payment("payment-1", userId, orderId, "10.00", null);
        PaymentResponseDto response = new PaymentResponseDto();

        when(paymentRepository.findByOrderId(orderId.toString())).thenReturn(Optional.of(existing));
        when(paymentMapper.toResponse(existing)).thenReturn(response);

        PaymentCreationResult result = paymentService.create(userId, dto, null);

        assertSame(response, result.payment());
        assertFalse(result.created(), "an idempotent replay must not be reported as created");
        verifyNoInteractions(randomNumberClient, orderServiceClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createWithReusedIdempotencyKeyAndDifferentAmountThrowsConflict() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("20.00"));
        Payment existing = payment("payment-1", userId, orderId, "10.00", "key-1");

        when(paymentRepository.findByUserIdAndIdempotencyKey(userId.toString(), "key-1"))
                .thenReturn(Optional.of(existing));

        assertThrows(IdempotencyConflictException.class,
                () -> paymentService.create(userId, dto, "key-1"));
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createWithExistingPaymentOfAnotherUserThrowsAccessDenied() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));
        Payment existing = payment("payment-1", UUID.randomUUID(), orderId, "10.00", null);

        when(paymentRepository.findByOrderId(orderId.toString())).thenReturn(Optional.of(existing));

        assertThrows(OrderAccessDeniedException.class,
                () -> paymentService.create(userId, dto, null));
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createRejectsBlankIdempotencyKey() {
        UUID userId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(UUID.randomUUID(), new BigDecimal("10.00"));

        assertThrows(InvalidIdempotencyKeyException.class,
                () -> paymentService.create(userId, dto, "   "));
        verifyNoInteractions(randomNumberClient, orderServiceClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createRejectsTooLongIdempotencyKey() {
        UUID userId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(UUID.randomUUID(), new BigDecimal("10.00"));

        assertThrows(InvalidIdempotencyKeyException.class,
                () -> paymentService.create(userId, dto, "x".repeat(256)));
        verifyNoInteractions(randomNumberClient, orderServiceClient, paymentEventProducer);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void createReturnsOriginalPaymentWhenConcurrentRequestWinsTheRace() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));
        Payment candidate = payment("payment-1", userId, orderId, "10.00", "key-1");
        Payment winner = payment("payment-1", userId, orderId, "10.00", "key-1");
        PaymentResponseDto response = new PaymentResponseDto();

        when(paymentRepository.findByUserIdAndIdempotencyKey(userId.toString(), "key-1"))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByOrderId(orderId.toString()))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(orderServiceClient.getOrder(orderId))
                .thenReturn(order(orderId, userId, "NEW", "10.00"));
        when(randomNumberClient.generate()).thenReturn(42);
        when(paymentMapper.toEntity(dto)).thenReturn(candidate);
        when(paymentRepository.save(candidate)).thenThrow(new DuplicateKeyException("duplicate"));
        when(paymentMapper.toResponse(winner)).thenReturn(response);

        PaymentCreationResult result = paymentService.create(userId, dto, "key-1");

        assertSame(response, result.payment(),
                "the losing request must return the payment stored by the winner");
        assertFalse(result.created(), "the payment was created by the other request");
        verifyNoInteractions(paymentEventProducer);
    }

    @Test
    void createMapsUniqueIndexViolationToConflict() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        PaymentCreateDto dto = new PaymentCreateDto(orderId, new BigDecimal("10.00"));
        Payment payment = payment("payment-1", userId, orderId, "10.00", null);

        when(orderServiceClient.getOrder(orderId))
                .thenReturn(order(orderId, userId, "NEW", "10.00"));
        when(randomNumberClient.generate()).thenReturn(42);
        when(paymentMapper.toEntity(dto)).thenReturn(payment);
        when(paymentRepository.save(payment)).thenThrow(new DuplicateKeyException("duplicate"));

        assertThrows(DuplicatePaymentException.class,
                () -> paymentService.create(userId, dto, null));
        verifyNoInteractions(paymentEventProducer);
    }

    @Test
    void searchAsAdminUsesAllProvidedFilters() {
        UUID currentUserId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Payment payment = new Payment();
        PaymentResponseDto response = new PaymentResponseDto();

        when(paymentRepository.search(userId.toString(), orderId.toString(),
                PaymentStatus.SUCCESS))
                .thenReturn(List.of(payment));
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        List<PaymentResponseDto> result = paymentService.search(currentUserId, true, userId,
                orderId, PaymentStatus.SUCCESS);

        assertEquals(1, result.size());
        assertSame(response, result.get(0));
    }

    @Test
    void searchAsUserAlwaysScopesToCurrentUser() {
        UUID currentUserId = UUID.randomUUID();

        when(paymentRepository.search(currentUserId.toString(), null, null))
                .thenReturn(List.of());

        paymentService.search(currentUserId, false, null, null, null);

        verify(paymentRepository).search(currentUserId.toString(), null, null);
    }

    @Test
    void searchAsUserAllowsOwnUserId() {
        UUID currentUserId = UUID.randomUUID();

        when(paymentRepository.search(currentUserId.toString(), null, null))
                .thenReturn(List.of());

        paymentService.search(currentUserId, false, currentUserId, null, null);

        verify(paymentRepository).search(currentUserId.toString(), null, null);
    }

    @Test
    void searchAsUserRejectsAnotherUsersPayments() {
        UUID currentUserId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();

        assertThrows(AccessDeniedException.class,
                () -> paymentService.search(currentUserId, false, otherUserId, null, null));

        verifyNoInteractions(paymentRepository);
    }

    @Test
    void getByIdReturnsMappedPayment() {
        UUID userId = UUID.randomUUID();
        Payment payment = new Payment();
        payment.setUserId(userId.toString());
        PaymentResponseDto response = new PaymentResponseDto();

        when(paymentRepository.findById("payment-1")).thenReturn(Optional.of(payment));
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        assertSame(response, paymentService.getById("payment-1", userId, false));
    }

    @Test
    void getByIdRejectsAnotherUsersPayment() {
        Payment payment = new Payment();
        payment.setUserId(UUID.randomUUID().toString());

        when(paymentRepository.findById("payment-1")).thenReturn(Optional.of(payment));

        assertThrows(AccessDeniedException.class,
                () -> paymentService.getById("payment-1", UUID.randomUUID(), false));
        verify(paymentMapper, never()).toResponse(any());
    }

    @Test
    void getByIdThrowsWhenPaymentDoesNotExist() {
        when(paymentRepository.findById("missing")).thenReturn(Optional.empty());

        assertThrows(PaymentNotFoundException.class,
                () -> paymentService.getById("missing", UUID.randomUUID(), false));
        verify(paymentMapper, never()).toResponse(any());
    }

    @Test
    void totalForUserSumsOnlyThatUser() {
        UUID userId = UUID.randomUUID();
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-02T00:00:00Z");

        when(paymentRepository.sum(userId.toString(), from, to))
                .thenReturn(new BigDecimal("25.50"));

        PaymentTotalDto total = paymentService.totalForUser(userId, from, to);

        assertEquals(new BigDecimal("25.50"), total.getTotalAmount());
    }

    @Test
    void totalForAllSumsEveryUser() {
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-02T00:00:00Z");

        when(paymentRepository.sum(null, from, to)).thenReturn(new BigDecimal("100.00"));

        PaymentTotalDto total = paymentService.totalForAll(from, to);

        assertEquals(new BigDecimal("100.00"), total.getTotalAmount());
    }

    @Test
    void totalRejectsReversedDateRange() {
        Instant from = Instant.parse("2026-12-02T10:00:00Z");
        Instant to = Instant.parse("2026-12-01T10:00:00Z");

        assertThrows(InvalidDateRangeException.class,
                () -> paymentService.totalForAll(from, to));
        verify(paymentRepository, never()).sum(any(), any(), any());
    }

    @Test
    void totalRejectsMissingDateRange() {
        assertThrows(InvalidDateRangeException.class,
                () -> paymentService.totalForUser(UUID.randomUUID(), null, Instant.now()));
        verify(paymentRepository, never()).sum(any(), any(), any());
    }
}
