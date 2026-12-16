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
import dev.resteasy.junit.extension.annotations.RestClientConfig;
import dev.resteasy.junit.extension.annotations.RestResource;

/**
 * Tests that an asynchronous invocation does not close the response when a response filter throws a
 * {@link ResponseProcessingException} which does not carry the response. The client uses the
 * {@link org.jboss.resteasy.client.jaxrs.engines.AsyncClientHttpEngine asynchronous engine}.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
@RestBootstrap(AsyncResponseProcessingExceptionTest.TestResource.class)
class AsyncResponseProcessingExceptionTest {
    private static final String ENTITY = "bad request";

    @RestResource
    @RestClientConfig(AsyncRestClientProvider.class)
    private Client client;

    /**
     * Checks that the filter which threw the exception can still buffer and read the entity after the invocation
     * fails. The MicroProfile REST Client relies on this to map the response to an exception after an asynchronous
     * invocation fails.
     */
    @Test
    void exceptionWithoutResponseLeavesResponseOpen(@RestResource @RequestPath("test") final URI uri) {
        final HoldingFilter filter = new HoldingFilter();
        final CompletableFuture<Response> future = client.register(filter).target(uri)
                .request()
                .rx()
                .get()
                .toCompletableFuture();
        final ExecutionException error = Assertions.assertThrows(ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS));
        // The Apache asynchronous engine wraps the exception for an unbuffered invocation
        Throwable cause = error.getCause();
        while (cause != null && !(cause instanceof ResponseProcessingException)) {
            cause = cause.getCause();
        }
        Assertions.assertNotNull(cause,
                () -> "Expected a ResponseProcessingException in the cause chain of %s".formatted(error));
        try (ClientResponse response = filter.response) {
            Assertions.assertNotNull(response, "The filter did not receive the response.");
            Assertions.assertTrue(response.bufferEntity(), "The entity was not buffered.");
            Assertions.assertEquals(ENTITY, response.readEntity(String.class));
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
