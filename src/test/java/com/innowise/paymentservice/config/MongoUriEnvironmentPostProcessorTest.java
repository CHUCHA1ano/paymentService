package com.innowise.paymentservice.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MongoUriEnvironmentPostProcessorTest {

    @Test
    void percentEncodesCredentialsAndDatabase() {
        String uri = MongoUriEnvironmentPostProcessor.buildUri(
                "payment-db", "27017", "user@example.com", "p@ss:w/rd%1",
                "paymentdb", "admin");

        assertTrue(uri.contains("user%40example.com"));
        assertTrue(uri.contains("p%40ss%3Aw%2Frd%251"));
        assertTrue(uri.startsWith("mongodb://"));
        assertEquals("mongodb://user%40example.com:p%40ss%3Aw%2Frd%251"
                + "@payment-db:27017/paymentdb?authSource=admin", uri);
    }

    @Test
    void encodesSpacesAsPercent20NotPlus() {
        String uri = MongoUriEnvironmentPostProcessor.buildUri(
                "mongo", "27017", "root", "a b", "paymentdb", "admin");

        assertTrue(uri.contains("a%20b"));
        assertFalse(uri.contains("a+b"));
    }
}
