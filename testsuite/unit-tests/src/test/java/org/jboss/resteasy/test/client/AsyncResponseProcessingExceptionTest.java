/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.resteasy.test.client;

import java.net.URI;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientResponseContext;
import jakarta.ws.rs.client.ClientResponseFilter;
import jakarta.ws.rs.client.ResponseProcessingException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.client.jaxrs.internal.ClientResponse;
import org.jboss.resteasy.client.jaxrs.internal.ClientResponseContextImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import dev.resteasy.junit.extension.annotations.RequestPath;
import dev.resteasy.junit.extension.annotations.RestBootstrap;
import dev.resteasy.junit.extension.annotations.RestResource;

/**
 * Tests that an asynchronous invocation does not close the response when a response filter throws a
 * {@link ResponseProcessingException} which does not carry the response.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
@RestBootstrap(AsyncResponseProcessingExceptionTest.TestResource.class)
class AsyncResponseProcessingExceptionTest {
    private static final String ENTITY = "bad request";

    /**
     * Checks that the filter which threw the exception can still buffer and read the entity after the invocation
     * fails. The MicroProfile REST Client relies on this to map the response to an exception after an asynchronous
     * invocation fails.
     */
    @Test
    void exceptionWithoutResponseLeavesResponseOpen(@RestResource @RequestPath("test") final URI uri) {
        final HoldingFilter filter = new HoldingFilter();
        try (Client client = ClientBuilder.newBuilder().register(filter).build()) {
            final CompletableFuture<Response> future = client.target(uri)
                    .request()
                    .rx()
                    .get()
                    .toCompletableFuture();
            final ExecutionException error = Assertions.assertThrows(ExecutionException.class,
                    () -> future.get(5, TimeUnit.SECONDS));
            Assertions.assertInstanceOf(ResponseProcessingException.class, error.getCause());
            try (ClientResponse response = filter.response) {
                Assertions.assertNotNull(response, "The filter did not receive the response.");
                Assertions.assertTrue(response.bufferEntity(), "The entity was not buffered.");
                Assertions.assertEquals(ENTITY, response.readEntity(String.class));
            }
        }
    }

    @Path("/test")
    public static class TestResource {
        @GET
        public Response get() {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(ENTITY)
                    .type(MediaType.TEXT_PLAIN_TYPE)
                    .build();
        }
    }

    /**
     * Keeps the response and throws a {@link ResponseProcessingException} without it, as the MicroProfile REST Client
     * does for a response it maps to an exception.
     */
    private static class HoldingFilter implements ClientResponseFilter {
        private volatile ClientResponse response;

        @Override
        public void filter(final ClientRequestContext requestContext, final ClientResponseContext responseContext) {
            response = ((ClientResponseContextImpl) responseContext).getClientResponse();
            throw new ResponseProcessingException(null, "Handled by the filter");
        }
    }
}
