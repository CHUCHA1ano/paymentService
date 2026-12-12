package com.innowise.paymentservice.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Builds the MongoDB URI from separate credentials in the Docker profile.
 * <p>
 * docker-compose can only interpolate {@code ${MONGO_PASSWORD}} into a URI
 * verbatim, so a password containing {@code @}, {@code :}, {@code /} or
 * {@code %} silently breaks the connection string. Instead the containers pass
 * {@code MONGODB_HOST/USERNAME/PASSWORD/DATABASE}, and this post-processor
 * percent-encodes every component. When {@code MONGODB_PASSWORD} is absent the
 * processor does nothing and {@code spring.mongodb.uri} keeps its normal value
 * (local development, tests, or an explicitly supplied URI).
 */
public class MongoUriEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String URI_PROPERTY = "spring.mongodb.uri";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String password = environment.getProperty("MONGODB_PASSWORD");
        if (!StringUtils.hasText(password)) {
            return;
        }

        String uri = buildUri(
                environment.getProperty("MONGODB_HOST", "mongo"),
                environment.getProperty("MONGODB_PORT", "27017"),
                environment.getProperty("MONGODB_USERNAME", "root"),
                password,
                environment.getProperty("MONGODB_DATABASE", "paymentdb"),
                environment.getProperty("MONGODB_AUTH_DATABASE", "admin"));

        Map<String, Object> values = new HashMap<>();
        values.put(URI_PROPERTY, uri);
        environment.getPropertySources().addFirst(
                new MapPropertySource("mongoUriFromEnvironment", values));
    }

    static String buildUri(String host, String port, String username, String password,
                           String database, String authDatabase) {
        return "mongodb://" + encode(username) + ":" + encode(password)
                + "@" + host + ":" + port
                + "/" + encode(database)
                + "?authSource=" + encode(authDatabase);
    }

    private static String encode(String value) {
        // URLEncoder is form encoding: '+' means a space. In userinfo and path
        // segments a literal space must be %20, otherwise the driver rejects it.
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @Override
    public int getOrder() {
        // Run after the config-data post-processor (HIGHEST_PRECEDENCE + 10) so
        // application*.properties are already loaded; addFirst still wins.
        return Ordered.HIGHEST_PRECEDENCE + 11;
    }
}
