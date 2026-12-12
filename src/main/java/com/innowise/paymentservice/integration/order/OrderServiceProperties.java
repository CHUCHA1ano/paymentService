package com.innowise.paymentservice.integration.order;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Connection settings for the internal orderService API. The API key is a
 * shared secret and has no default, so a misconfigured deployment fails fast
 * instead of silently calling orderService without authentication.
 */
@Validated
@ConfigurationProperties(prefix = "app.integration.order-service")
public record OrderServiceProperties(
        @NotBlank(message = "orderService URL must be configured") String url,
        @NotBlank(message = "orderService internal API key must be configured") String apiKey,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("10s") Duration readTimeout) {
}
