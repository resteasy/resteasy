/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.client.jaxrs.internal;

import java.util.concurrent.TimeUnit;

import org.jboss.resteasy.client.jaxrs.api.ClientBuilderConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the {@link ClientBuilderConfiguration} timeouts are returned in the requested {@link TimeUnit}.
 */
class DefaultClientBuilderConfigurationTest {

    @Test
    void readTimeout() {
        final ClientBuilderConfiguration configuration = configuration();
        Assertions.assertEquals(120L, configuration.readTimeout(TimeUnit.SECONDS));
        Assertions.assertEquals(120_000L, configuration.readTimeout(TimeUnit.MILLISECONDS));
        Assertions.assertEquals(2L, configuration.readTimeout(TimeUnit.MINUTES));
    }

    @Test
    void connectionTimeout() {
        final ClientBuilderConfiguration configuration = configuration();
        Assertions.assertEquals(120L, configuration.connectionTimeout(TimeUnit.SECONDS));
        Assertions.assertEquals(120_000L, configuration.connectionTimeout(TimeUnit.MILLISECONDS));
        Assertions.assertEquals(2L, configuration.connectionTimeout(TimeUnit.MINUTES));
    }

    @Test
    void connectionIdleTime() {
        final ClientBuilderConfiguration configuration = configuration();
        Assertions.assertEquals(120L, configuration.connectionIdleTime(TimeUnit.SECONDS));
        Assertions.assertEquals(120_000L, configuration.connectionIdleTime(TimeUnit.MILLISECONDS));
        Assertions.assertEquals(2L, configuration.connectionIdleTime(TimeUnit.MINUTES));
    }

    private static ClientBuilderConfiguration configuration() {
        final ResteasyClientBuilderImpl builder = new ResteasyClientBuilderImpl();
        builder.readTimeout(120, TimeUnit.SECONDS);
        builder.connectTimeout(120, TimeUnit.SECONDS);
        builder.connectionTTL(120, TimeUnit.SECONDS);
        return DefaultClientBuilderConfiguration.create(builder);
    }
}
