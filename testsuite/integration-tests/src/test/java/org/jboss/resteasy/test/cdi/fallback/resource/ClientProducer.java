/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.fallback.resource;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.Produces;
import jakarta.ws.rs.client.Client;

/**
 * Produces a {@code @Default} {@link Client}, which replaces the one RESTEasy provides.
 *
 * @since 8.0
 */
@ApplicationScoped
public class ClientProducer {

    @Produces
    @Dependent
    public Client client() {
        return null;
    }
}
