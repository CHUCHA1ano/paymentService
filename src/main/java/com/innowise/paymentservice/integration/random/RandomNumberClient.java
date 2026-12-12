package com.innowise.paymentservice.integration.random;

import com.innowise.paymentservice.exception.RandomNumberIntegrationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * Calls the external random number API. The response is a plain integer, e.g.
 * random.org returns "42\n"; a non-numeric body or a transport error is
 * reported as a 502 by the global exception handler.
 */
@Service
public class RandomNumberClient {

    private static final Logger log = LoggerFactory.getLogger(RandomNumberClient.class);

    private final RestClient restClient;
    private final String url;

    public RandomNumberClient(RandomApiProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(timeoutOrDefault(properties.connectTimeout(), Duration.ofSeconds(5)))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeoutOrDefault(properties.readTimeout(), Duration.ofSeconds(10)));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
        this.url = properties.url();
    }

    /**
     * A 5xx/network error is reported as a 502 by the global exception handler.
     */
    public int generate() {
        try {
            String body = restClient.get()
                    .uri(url)
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                throw new RandomNumberIntegrationException("Random API returned an empty response");
            }
            return Integer.parseInt(body.trim());
        } catch (RestClientException | NumberFormatException ex) {
            log.warn("Random API call failed: {}", ex.toString());
            throw new RandomNumberIntegrationException(
                    "Random number service is temporarily unavailable", ex);
        }
    }

    private static Duration timeoutOrDefault(Duration value, Duration fallback) {
        return value == null ? fallback : value;
    }
}
