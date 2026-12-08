package com.innowise.paymentservice.controller;

import com.innowise.paymentservice.model.dto.PaymentCreateDto;
import com.innowise.paymentservice.model.dto.PaymentCreationResult;
import com.innowise.paymentservice.model.dto.PaymentResponseDto;
import com.innowise.paymentservice.model.dto.PaymentTotalDto;
import com.innowise.paymentservice.model.entity.PaymentStatus;
import com.innowise.paymentservice.security.CurrentUser;
import com.innowise.paymentservice.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@Validated
public class PaymentController {

    private final PaymentService paymentService;

    /**
     * {@code Idempotency-Key} is optional. When present, a replay with the same
     * key and the same body returns the original payment instead of creating a
     * second one; reusing the key for a different request is a 409.
     */
    @PostMapping
    public ResponseEntity<PaymentResponseDto> create(
            Authentication authentication,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PaymentCreateDto dto) {
        UUID userId = CurrentUser.userId(authentication);
        PaymentCreationResult result = paymentService.create(userId, dto, idempotencyKey);
        return ResponseEntity
                .status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.payment());
    }

    /**
     * Any combination of filters is accepted. A regular user is always scoped
     * to their own user id; an admin may search across all users.
     */
    @GetMapping
    public ResponseEntity<List<PaymentResponseDto>> search(
            Authentication authentication,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) UUID orderId,
            @RequestParam(required = false) PaymentStatus status) {
        UUID currentUserId = CurrentUser.userId(authentication);
        boolean admin = CurrentUser.isAdmin(authentication);
        return ResponseEntity.ok(
                paymentService.search(currentUserId, admin, userId, orderId, status));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PaymentResponseDto> getById(@PathVariable String id,
                                                      Authentication authentication) {
        UUID currentUserId = CurrentUser.userId(authentication);
        boolean admin = CurrentUser.isAdmin(authentication);
        return ResponseEntity.ok(paymentService.getById(id, currentUserId, admin));
    }

    @GetMapping("/total")
    public ResponseEntity<PaymentTotalDto> totalForCurrentUser(
            Authentication authentication,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return ResponseEntity.ok(
                paymentService.totalForUser(CurrentUser.userId(authentication), from, to));
    }

    @GetMapping("/total/all")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PaymentTotalDto> totalForAll(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return ResponseEntity.ok(paymentService.totalForAll(from, to));
    }
}
