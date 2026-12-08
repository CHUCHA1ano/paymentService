package com.innowise.paymentservice.event;

import com.innowise.paymentservice.model.entity.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentEventProducerTest {

    private static final String TOPIC = "create-payment";

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    private ObjectMapper objectMapper;

    private PaymentEventProducer producer;

    @BeforeEach
    void setUp() {
        producer = new PaymentEventProducer(kafkaTemplate, objectMapper, TOPIC);
    }

    private CreatePaymentEvent event() {
        return new CreatePaymentEvent(CreatePaymentEvent.TYPE, UUID.randomUUID(), "payment-1",
                UUID.randomUUID(), UUID.randomUUID(), PaymentStatus.SUCCESS,
                new BigDecimal("10.00"), Instant.now(), CreatePaymentEvent.VERSION);
    }

    @Test
    void publishesJsonUsingOrderIdAsKey() {
        CreatePaymentEvent event = event();
        when(objectMapper.writeValueAsString(event)).thenReturn("{\"eventType\":\"CREATE_PAYMENT\"}");
        when(kafkaTemplate.send(eq(TOPIC), eq(event.orderId().toString()), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));

        producer.publish(event);

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq(TOPIC), eq(event.orderId().toString()), payload.capture());
        assertEquals("{\"eventType\":\"CREATE_PAYMENT\"}", payload.getValue());
    }

    @Test
    void failedSendIsLoggedAndDoesNotThrow() {
        CreatePaymentEvent event = event();
        when(objectMapper.writeValueAsString(event)).thenReturn("{}");
        when(kafkaTemplate.send(eq(TOPIC), eq(event.orderId().toString()), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        assertDoesNotThrow(() -> producer.publish(event));
    }

    @Test
    void serializationFailureDoesNotThrow() {
        CreatePaymentEvent event = event();
        when(objectMapper.writeValueAsString(event)).thenThrow(new IllegalStateException("bad json"));

        assertDoesNotThrow(() -> producer.publish(event));
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }
}
