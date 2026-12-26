package com.unirateapi.quarkus.runtime;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import io.quarkus.arc.DefaultBean;

/** Produces the injectable {@link UniRateClient}. Declare your own producer to replace it. */
@Singleton
public class UniRateProducer {

    @Produces
    @Singleton
    @DefaultBean
    UniRateClient uniRateClient(UniRateConfig config) {
        return new UniRateClient(config.apiKey().orElse(""), config.baseUrl(), config.timeout());
    }
}
