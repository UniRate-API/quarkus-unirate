package com.unirateapi.quarkus.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.unirateapi.quarkus.runtime.UniRateClient;
import com.unirateapi.quarkus.runtime.UniRateException;

import io.quarkus.test.QuarkusUnitTest;

class UniRateExtensionTest {

    @RegisterExtension
    static final QuarkusUnitTest app = new QuarkusUnitTest()
            .overrideConfigKey("quarkus.unirate.api-key", "test-key")
            .overrideConfigKey("quarkus.unirate.base-url", "http://127.0.0.1:1")
            .overrideConfigKey("quarkus.unirate.timeout", "2S");

    @Inject
    UniRateClient client;

    @Test
    void clientIsInjectableAndUsesConfig() {
        assertNotNull(client);
        // base-url points at a closed port, so the call proves the configured URL is used.
        UniRateException e = assertThrows(UniRateException.class, () -> client.getRates("USD"));
        assertEquals(0, e.status());
        assertEquals(1.0, client.getRate("EUR", "EUR"));
    }
}
