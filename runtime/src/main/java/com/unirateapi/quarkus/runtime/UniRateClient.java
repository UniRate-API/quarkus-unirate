package com.unirateapi.quarkus.runtime;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Client for the UniRate API (https://unirateapi.com): exchange rates, conversion,
 * supported currencies and VAT rates. JDK only ({@code java.net.http}), thread-safe.
 * In a Quarkus app, inject it; it is configured from {@code quarkus.unirate.*}.
 */
public class UniRateClient {

    public static final String DEFAULT_BASE_URL = "https://api.unirateapi.com";
    public static final String VERSION = "0.1.0";

    private static final Pattern CODE = Pattern.compile("[A-Z0-9]{2,10}");
    private static final Pattern COUNTRY = Pattern.compile("[A-Z]{2}");

    private final String apiKey;
    private final String baseUrl;
    private final Duration timeout;
    private final HttpClient http;

    public UniRateClient(String apiKey) {
        this(apiKey, DEFAULT_BASE_URL, Duration.ofSeconds(10));
    }

    public UniRateClient(String apiKey, String baseUrl, Duration timeout) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    /** Rate for one pair, e.g. {@code getRate("USD", "EUR")}. */
    public double getRate(String from, String to) {
        String f = code(from);
        String t = code(to);
        if (f.equals(t)) {
            return 1.0;
        }
        Double r = getRates(f).get(t);
        if (r == null) {
            throw new UniRateException("No rate for " + f + " to " + t, 404);
        }
        return r;
    }

    /** All rates for one base currency, e.g. {@code {EUR=0.92, GBP=0.79, ...}}. */
    public Map<String, Double> getRates(String base) {
        Map<String, Object> data = get("/api/rates", Map.of("from", code(base)));
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : asMap(data.get("rates")).entrySet()) {
            Optional<Double> v = number(e.getValue());
            if (v.isPresent() && v.get() > 0) {
                out.put(e.getKey().toUpperCase(Locale.ROOT), v.get());
            }
        }
        if (out.isEmpty()) {
            throw new UniRateException("UniRate returned no rates for " + base, 404);
        }
        return Collections.unmodifiableMap(out);
    }

    /** Converts {@code amount} from one currency to another. */
    public double convert(double amount, String from, String to) {
        if (!Double.isFinite(amount)) {
            throw new UniRateException("Amount must be a finite number", 400);
        }
        return amount * getRate(from, to);
    }

    /** Supported currency codes. */
    public List<String> getCurrencies() {
        Object list = get("/api/currencies", Map.of()).get("currencies");
        if (!(list instanceof List)) {
            throw new UniRateException("UniRate returned an unexpected response", 0);
        }
        List<String> out = new ArrayList<>();
        for (Object o : (List<?>) list) {
            out.add(String.valueOf(o));
        }
        return Collections.unmodifiableList(out);
    }

    /** Standard VAT rate (percent) per country code, e.g. {@code {DE=19.0, FR=20.0, ...}}. */
    public Map<String, Double> getVatRates() {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : asMap(get("/api/vat/rates", Map.of()).get("vat_rates")).entrySet()) {
            Object entry = e.getValue();
            if (entry instanceof Map) {
                number(((Map<?, ?>) entry).get("vat_rate")).ifPresent(v -> out.put(e.getKey(), v));
            }
        }
        return Collections.unmodifiableMap(out);
    }

    /** Standard VAT rate (percent) for one ISO 3166 alpha-2 country, e.g. {@code getVatRate("DE")} = 19.0. */
    public double getVatRate(String country) {
        String c = country == null ? "" : country.trim().toUpperCase(Locale.ROOT);
        if (!COUNTRY.matcher(c).matches()) {
            throw new UniRateException("Country must be a two-letter ISO code", 400);
        }
        Map<String, Object> vat = asMap(get("/api/vat/rates", Map.of("country", c)).get("vat_data"));
        return number(vat.get("vat_rate"))
                .orElseThrow(() -> new UniRateException("UniRate returned an unexpected response", 0));
    }

    private Map<String, Object> get(String path, Map<String, String> params) {
        if (apiKey.isEmpty()) {
            throw new UniRateException(
                    "No UniRate API key set (quarkus.unirate.api-key). Get a free key at https://unirateapi.com", 401);
        }
        StringBuilder q = new StringBuilder("api_key=").append(enc(apiKey));
        params.forEach((k, v) -> q.append('&').append(enc(k)).append('=').append(enc(v)));
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path + "?" + q))
                .timeout(timeout)
                .header("Accept", "application/json")
                .header("User-Agent", "quarkus-unirate/" + VERSION)
                .GET()
                .build();
        HttpResponse<String> resp;
        try {
            resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            // Never include the URL: it carries the API key.
            throw new UniRateException("Could not reach UniRate (" + e.getClass().getSimpleName() + ")", 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UniRateException("Interrupted while calling UniRate", 0);
        }
        int status = resp.statusCode();
        if (status < 200 || status >= 300) {
            throw new UniRateException(message(status) + " (HTTP " + status + ")", status);
        }
        try {
            return asMap(Json.parse(resp.body()));
        } catch (IllegalArgumentException e) {
            throw new UniRateException("UniRate returned invalid JSON", status);
        }
    }

    private static String message(int status) {
        switch (status) {
            case 400: return "Invalid request parameters";
            case 401: return "Missing or invalid UniRate API key";
            case 403: return "This endpoint needs a UniRate Pro plan";
            case 404: return "Currency not found or no data available";
            case 429: return "UniRate rate limit exceeded, try again later";
            case 503: return "UniRate is temporarily unavailable";
            default: return "UniRate request failed";
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        if (!(o instanceof Map)) {
            throw new UniRateException("UniRate returned an unexpected response", 0);
        }
        return (Map<String, Object>) o;
    }

    private static Optional<Double> number(Object o) {
        if (o instanceof Double && Double.isFinite((Double) o)) {
            return Optional.of((Double) o);
        }
        if (o instanceof String) {
            try {
                double d = Double.parseDouble((String) o);
                return Double.isFinite(d) ? Optional.of(d) : Optional.empty();
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private static String code(String c) {
        String u = c == null ? "" : c.trim().toUpperCase(Locale.ROOT);
        if (!CODE.matcher(u).matches()) {
            throw new UniRateException("Invalid currency code", 400);
        }
        return u;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
