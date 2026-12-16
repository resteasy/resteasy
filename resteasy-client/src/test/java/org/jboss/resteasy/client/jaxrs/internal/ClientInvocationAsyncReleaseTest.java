/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.resteasy.client.jaxrs.internal;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;

import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientResponseFilter;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.client.InvocationCallback;
import jakarta.ws.rs.client.ResponseProcessingException;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.client.jaxrs.ResteasyClientBuilder;
import org.jboss.resteasy.client.jaxrs.engines.AsyncClientHttpEngine;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that an asynchronous invocation closes the response an {@link AsyncClientHttpEngine} returns, and cancels the
 * future of the engine, when the response is not handed to the caller.
 * <p>
 * The engine in this test does not send a request. It returns a response whose stream records when it is closed, and
 * it does not close the response itself, so each test checks what {@link ClientInvocation} closes.
 * </p>
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
class ClientInvocationAsyncReleaseTest {

    private static final String URI = "http://localhost/stub";

    /**
     * Checks that cancelling the future of an asynchronous invocation cancels the future the engine returned.
     */
    @Test
    void cancelReachesEngineFuture() throws Exception {
        final StubEngine engine = new StubEngine(true);
        try (Client client = newClient(engine)) {
            final Future<Response> future = client.target(URI).request().async().get();
            final Exchange<?> exchange = engine.awaitExchange();
            Assertions.assertTrue(future.cancel(true), "The invocation was not cancelled");
            // The engine future may be cancelled on the client executor, after submit() returns
            Assertions.assertThrows(CancellationException.class, () -> exchange.future.get(10, TimeUnit.SECONDS),
                    "The engine future was not cancelled");
        }
    }

    /**
     * Checks that a response the engine returns after the invocation is cancelled is closed, when the engine cannot
     * cancel the exchange.
     */
    @Test
    void responseAfterCancelIsClosed() throws Exception {
        final StubEngine engine = new StubEngine(false);
        try (Client client = newClient(engine)) {
            final Future<Response> future = client.target(URI).request().async().get();
            final Exchange<?> exchange = engine.awaitExchange();
            Assertions.assertTrue(future.cancel(true), "The invocation was not cancelled");
            final TrackedInputStream stream = exchange.respond();
            Assertions.assertTrue(stream.awaitClosed(), "The response returned after the cancel was not closed");
        }
    }

    /**
     * Checks that the response is closed when a response filter fails, so the
     * {@link ResponseProcessingException} does not leave the response open.
     */
    @Test
    void failedResponseFilterClosesResponse() throws Exception {
        final StubEngine engine = new StubEngine(true);
        try (Client client = newClient(engine)) {
            final Future<Response> future = client.target(URI)
                    .register((ClientResponseFilter) (requestContext, responseContext) -> {
                        throw new IllegalStateException("Response filter failed");
                    })
                    .request()
                    .async()
                    .get();
            final TrackedInputStream stream = engine.awaitExchange().respond();
            final ExecutionException error = Assertions.assertThrows(ExecutionException.class,
                    () -> future.get(10, TimeUnit.SECONDS));
            Assertions.assertInstanceOf(ResponseProcessingException.class, error.getCause());
            Assertions.assertTrue(stream.awaitClosed(), "The response was not closed after the response filter failed");
        }
    }

    private static Client newClient(final StubEngine engine) {
        return ((ResteasyClientBuilder) ClientBuilder.newBuilder())
                .httpEngine(engine)
                .build();
    }

    /**
     * An engine that does not send a request. The test completes each exchange with {@link Exchange#respond()}.
     */
    private static class StubEngine implements AsyncClientHttpEngine {
        private final boolean cancellable;
        private final CountDownLatch submitted = new CountDownLatch(1);
        private volatile Exchange<?> exchange;

        /**
         * @param cancellable {@code false} if the future the engine returns ignores {@code cancel()}, as for an engine
         *                    that cannot stop an exchange in progress
         */
        StubEngine(final boolean cancellable) {
            this.cancellable = cancellable;
        }

        @Override
        public <T> Future<T> submit(final ClientInvocation request, final boolean buffered,
                final InvocationCallback<T> callback, final ResultExtractor<T> extractor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> CompletableFuture<T> submit(final ClientInvocation request, final boolean buffered,
                final ResultExtractor<T> extractor, final ExecutorService executorService) {
            final CompletableFuture<T> future = cancellable ? new CompletableFuture<>() : new UncancellableFuture<>();
            exchange = new Exchange<>(request, extractor, future);
            submitted.countDown();
            return future;
        }

        @Override
        public SSLContext getSslContext() {
            return null;
        }

        @Override
        public HostnameVerifier getHostnameVerifier() {
            return null;
        }

        @Override
        public Response invoke(final Invocation request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
        }

        Exchange<?> awaitExchange() throws InterruptedException {
            Assertions.assertTrue(submitted.await(10, TimeUnit.SECONDS), "The request was not submitted to the engine");
            return exchange;
        }
    }

    private static class Exchange<T> {
        private final ClientInvocation request;
        private final AsyncClientHttpEngine.ResultExtractor<T> extractor;
        private final CompletableFuture<T> future;

        Exchange(final ClientInvocation request, final AsyncClientHttpEngine.ResultExtractor<T> extractor,
                final CompletableFuture<T> future) {
            this.request = request;
            this.extractor = extractor;
            this.future = future;
        }

        /**
         * Creates a {@code 200} response, extracts the result and completes the engine future. The response is not
         * closed if the extraction fails.
         *
         * @return the stream of the response
         */
        TrackedInputStream respond() {
            final TrackedInputStream stream = new TrackedInputStream();
            final StubResponse response = new StubResponse(request, stream);
            try {
                future.complete(extractor.extractResult(response));
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
            return stream;
        }
    }

    /**
     * A future that ignores {@link #cancel(boolean)}.
     */
    private static class UncancellableFuture<T> extends CompletableFuture<T> {
        @Override
        public boolean cancel(final boolean mayInterruptIfRunning) {
            return false;
        }
    }

    private static class StubResponse extends ClientResponse {
        private InputStream stream;

        StubResponse(final ClientInvocation request, final InputStream stream) {
            super(request.getClientConfiguration());
            this.stream = stream;
            setStatus(200);
            setHeaders(new MultivaluedHashMap<>());
        }

        @Override
        public InputStream getInputStream() {
            return stream;
        }

        @Override
        protected void setInputStream(final InputStream is) {
            this.stream = is;
        }

        @Override
        public void releaseConnection() throws IOException {
            releaseConnection(false);
        }

        @Override
        public void releaseConnection(final boolean consumeInputStream) throws IOException {
            if (stream != null) {
                stream.close();
            }
        }
    }

    private static class TrackedInputStream extends ByteArrayInputStream {
        private final CountDownLatch closed = new CountDownLatch(1);

        TrackedInputStream() {
            super("stub".getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void close() throws IOException {
            closed.countDown();
            super.close();
        }

        /**
         * Waits for the stream to be closed, because the response may be closed on the client executor after the
         * test completes the engine future.
         */
        boolean awaitClosed() throws InterruptedException {
            return closed.await(10, TimeUnit.SECONDS);
        }
    }
}
