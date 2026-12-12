package com.innowise.paymentservice.model.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A payment document. Field names are kept in snake_case because they are part
 * of the collection contract and are also referenced by the Liquibase indexes.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = Payment.COLLECTION)
public class Payment {

    public static final String COLLECTION = "payments";

    public static final String FIELD_ORDER_ID = "order_id";
    public static final String FIELD_USER_ID = "user_id";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_TIMESTAMP = "timestamp";
    public static final String FIELD_PAYMENT_AMOUNT = "payment_amount";
    public static final String FIELD_IDEMPOTENCY_KEY = "idempotency_key";

    @Id
    private String id;

    @Field(FIELD_ORDER_ID)
    private String orderId;

    @Field(FIELD_USER_ID)
    private String userId;

    @Field(FIELD_STATUS)
    private PaymentStatus status;

    @Field(FIELD_TIMESTAMP)
    private Instant timestamp;

    @Field(FIELD_PAYMENT_AMOUNT)
    private BigDecimal paymentAmount;

    /**
     * Client-supplied idempotency key. Null for requests that did not send one;
     * the unique index only covers non-null values.
     */
    @Field(FIELD_IDEMPOTENCY_KEY)
    private String idempotencyKey;
}
