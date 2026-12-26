# quarkus-unirate

A [Quarkus](https://quarkus.io) extension for the [UniRate API](https://unirateapi.com): live currency exchange rates, currency conversion, the list of supported currencies, and VAT rates by country, as an injectable client.

- The client uses only the JDK (`java.net.http`) and a small built-in JSON reader: the extension adds no libraries to your app besides Quarkus ArC, which every Quarkus app already has.
- Configured from `application.properties`; works in JVM and native mode (SSL support is enabled for native).
- Quarkus 3.27+ (LTS), Java 17+.

You need a free API key from [unirateapi.com](https://unirateapi.com).

## Install

```xml
<dependency>
    <groupId>com.unirateapi</groupId>
    <artifactId>quarkus-unirate</artifactId>
    <version>0.1.0</version>
</dependency>
```

## Configure

```properties
quarkus.unirate.api-key=${UNIRATE_API_KEY}
# optional
quarkus.unirate.timeout=5S
```

## Use

```java
@Path("/price")
public class PriceResource {

    @Inject
    UniRateClient unirate;

    @GET
    public Map<String, Double> price(@QueryParam("currency") @DefaultValue("EUR") String currency) {
        double usd = 49.00;
        return Map.of(currency, unirate.convert(usd, "USD", currency));
    }
}
```

| Method | Returns |
|---|---|
| `getRate("USD", "EUR")` | `double` rate for one pair |
| `getRates("USD")` | `Map<String, Double>` of all rates for a base |
| `convert(100, "USD", "EUR")` | `double` converted amount |
| `getCurrencies()` | `List<String>` of supported codes |
| `getVatRates()` / `getVatRate("DE")` | VAT rate (percent) per country, or for one |

Every failure throws `UniRateException`; `status()` is the HTTP status (401 bad key, 404 unknown currency, 429 rate limit, ...) or 0 for a network error. Messages never contain the request URL, because the URL carries your key.

The client is a `@DefaultBean`: declare your own `UniRateClient` producer to replace it (for example, to wrap it in a cache).

Historical rates and time series are Pro features of the API and are not wrapped here.

## Build and test

```bash
./mvnw verify                                   # mock tests + Quarkus extension test
UNIRATE_LIVE=1 UNIRATE_API_KEY=... ./mvnw test  # adds live free-tier checks
```

## License

MIT. Made by [UniRate API](https://unirateapi.com).
