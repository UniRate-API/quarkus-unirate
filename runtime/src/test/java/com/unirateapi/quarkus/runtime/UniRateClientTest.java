package com.unirateapi.quarkus.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import com.sun.net.httpserver.HttpServer;

class UniRateClientTest {

    static HttpServer server;
    static final Map<String, Object[]> routes = new ConcurrentHashMap<>();
    static final List<String> calls = new CopyOnWriteArrayList<>();
    static String base;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String uri = ex.getRequestURI().toString();
            calls.add(uri + " accept=" + ex.getRequestHeaders().getFirst("Accept"));
            Object[] r = routes.entrySet().stream().filter(e -> uri.startsWith(e.getKey()))
                    .sorted((a, b) -> b.getKey().length() - a.getKey().length())
                    .map(Map.Entry::getValue).findFirst().orElse(new Object[] { 404, "{}" });
            byte[] body = ((String) r[1]).getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders((Integer) r[0], body.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @BeforeEach
    void reset() {
        routes.clear();
        calls.clear();
    }

    UniRateClient client(String key) {
        return new UniRateClient(key, base, Duration.ofSeconds(5));
    }

    @Test
    void ratesAndConvert() {
        routes.put("/api/rates", new Object[] { 200,
                "{\"base\":\"USD\",\"rates\":{\"EUR\":0.92,\"GBP\":\"0.79\",\"JPY\":156.1,\"BAD\":\"x\",\"ZERO\":0}}" });
        UniRateClient c = client("k");
        assertEquals(0.92, c.getRate("usd", "EUR"), 1e-9);
        assertEquals(0.79, c.getRate("USD", "GBP"), 1e-9);
        assertEquals(15610.0, c.convert(100, "USD", "JPY"), 1e-6);
        Map<String, Double> all = c.getRates("USD");
        assertFalse(all.containsKey("BAD"));
        assertFalse(all.containsKey("ZERO"));
        assertTrue(calls.get(0).startsWith("/api/rates?api_key=k&from=USD"));
        assertTrue(calls.get(0).endsWith("accept=application/json"));
        assertEquals(1.0, c.getRate("EUR", "EUR"));
        UniRateException e = assertThrows(UniRateException.class, () -> c.getRate("USD", "XYZ"));
        assertEquals(404, e.status());
        assertEquals(400, assertThrows(UniRateException.class, () -> c.getRate("U S", "EUR")).status());
        assertThrows(UniRateException.class, () -> c.convert(Double.NaN, "USD", "EUR"));
    }

    @Test
    void currenciesAndVat() {
        routes.put("/api/currencies", new Object[] { 200, "{\"currencies\":[\"USD\",\"EUR\"]}" });
        routes.put("/api/vat/rates?api_key=k&country=DE", new Object[] { 200,
                "{\"country\":\"DE\",\"vat_data\":{\"country_code\":\"DE\",\"country_name\":\"Germany\",\"vat_rate\":19.0}}" });
        routes.put("/api/vat/rates", new Object[] { 200,
                "{\"total_countries\":2,\"vat_rates\":{\"DE\":{\"vat_rate\":19.0},\"FR\":{\"vat_rate\":20}}}" });
        UniRateClient c = client("k");
        assertEquals(List.of("USD", "EUR"), c.getCurrencies());
        assertEquals(19.0, c.getVatRate("de"));
        assertEquals(Map.of("DE", 19.0, "FR", 20.0), c.getVatRates());
        assertEquals(400, assertThrows(UniRateException.class, () -> c.getVatRate("DEU")).status());
    }

    @Test
    void errorsMapStatusAndHideKey() {
        for (int status : new int[] { 400, 401, 403, 404, 429, 503, 500 }) {
            routes.put("/", new Object[] { status, "{\"error\":\"boom\"}" });
            UniRateException e = assertThrows(UniRateException.class, () -> client("secret123").getRates("USD"));
            assertEquals(status, e.status());
            assertFalse(e.getMessage().contains("secret123"));
        }
        routes.put("/", new Object[] { 200, "<html>" });
        assertThrows(UniRateException.class, () -> client("k").getRates("USD"));
        routes.put("/", new Object[] { 200, "{}" });
        assertThrows(UniRateException.class, () -> client("k").getRates("USD"));
    }

    @Test
    void noKeyFailsWithoutRequest() {
        assertEquals(401, assertThrows(UniRateException.class, () -> client(" ").getRates("USD")).status());
        assertTrue(calls.isEmpty());
    }

    @Test
    void networkErrorHidesUrl() {
        UniRateClient c = new UniRateClient("secret123", "http://127.0.0.1:1", Duration.ofSeconds(2));
        UniRateException e = assertThrows(UniRateException.class, () -> c.getRates("USD"));
        assertEquals(0, e.status());
        assertFalse(e.getMessage().contains("secret123"));
    }

    @Test
    void negativeControl() {
        if ("1".equals(System.getenv("FORCE_FAIL"))) {
            throw new AssertionError("forced failure (negative control)");
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "UNIRATE_LIVE", matches = "1")
    void live() {
        UniRateClient c = new UniRateClient(System.getenv("UNIRATE_API_KEY"));
        double r = c.getRate("USD", "EUR");
        assertTrue(r > 0.3 && r < 3);
        assertTrue(c.getCurrencies().contains("EUR"));
        assertTrue(c.getVatRate("DE") > 0);
        assertEquals(401, assertThrows(UniRateException.class,
                () -> new UniRateClient("invalid-key-000").getRates("USD")).status());
    }
}
