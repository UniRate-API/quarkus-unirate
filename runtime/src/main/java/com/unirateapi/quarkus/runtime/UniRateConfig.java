package com.unirateapi.quarkus.runtime;

import java.time.Duration;
import java.util.Optional;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/** UniRate configuration. */
@ConfigMapping(prefix = "quarkus.unirate")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface UniRateConfig {

    /** Your UniRate API key. Get a free key at https://unirateapi.com. */
    Optional<String> apiKey();

    /** Base URL of the API. */
    @WithDefault("https://api.unirateapi.com")
    String baseUrl();

    /** Connect and request timeout. */
    @WithDefault("10S")
    Duration timeout();
}
