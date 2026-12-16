/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.client;

import jakarta.ws.rs.client.ClientBuilder;

import org.jboss.resteasy.client.jaxrs.ResteasyClientBuilder;

import dev.resteasy.junit.extension.api.RestClientBuilderProvider;

/**
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
public class AsyncRestClientProvider implements RestClientBuilderProvider {

    @Override
    public ClientBuilder getClientBuilder() {
        return ((ResteasyClientBuilder) ClientBuilder.newBuilder())
                .useAsyncHttpEngine();
    }
}
