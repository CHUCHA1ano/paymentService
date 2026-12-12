package com.innowise.paymentservice.integration.order;

import com.innowise.paymentservice.exception.OrderAccessDeniedException;
import com.innowise.paymentservice.exception.OrderNotFoundException;
import com.innowise.paymentservice.exception.OrderServiceIntegrationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.util.UUID;

/**
 * Reads an order from the internal orderService API before a payment is
 * accepted.
 */
@Service
public class OrderServiceClient {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceClient.class);

    private static final String API_KEY_HEADER = "X-Internal-Api-Key";

    private final RestClient restClient;

    public OrderServiceClient(OrderServiceProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());
        this.restClient = RestClient.builder()
                .baseUrl(properties.url())
                .requestFactory(requestFactory)
                .defaultHeader(API_KEY_HEADER, properties.apiKey())
                .build();
    }

    public OrderInfoDto getOrder(UUID orderId) {
        try {
            OrderInfoDto order = restClient.get()
                    .uri("/api/internal/orders/{id}", orderId)
                    .retrieve()
                    .body(OrderInfoDto.class);
            if (order == null) {
                throw new OrderServiceIntegrationException("Order service returned an empty response");
            }
            return order;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode() == HttpStatus.NOT_FOUND) {
                // A missing order is a normal business outcome, not a service
                // failure: keep it at debug level to avoid log noise.
                log.debug("Order not found (orderId={})", orderId);
                throw new OrderNotFoundException("Order not found: " + orderId);
            }
            if (ex.getStatusCode() == HttpStatus.FORBIDDEN) {
                log.info("Order is not payable for the current user (orderId={})", orderId);
                throw new OrderAccessDeniedException(
                        "The order owner is inactive or not allowed to pay");
            }
            log.warn("Order service responded with error (orderId={}): status={}",
                    orderId, ex.getStatusCode());
            throw new OrderServiceIntegrationException("Order service is temporarily unavailable", ex);
        } catch (RestClientException ex) {
            log.warn("Order service call failed (orderId={}): {}", orderId, ex.getMessage());
            throw new OrderServiceIntegrationException("Order service is temporarily unavailable", ex);
        }
    }
}
