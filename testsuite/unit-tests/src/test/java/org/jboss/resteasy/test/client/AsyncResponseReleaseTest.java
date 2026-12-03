/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.resteasy.test.client;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientResponseFilter;
import jakarta.ws.rs.client.ResponseProcessingException;
import jakarta.ws.rs.core.GenericType;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.ws.rs.ext.MessageBodyReader;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Publisher;

import dev.resteasy.junit.extension.annotations.RequestPath;
import dev.resteasy.junit.extension.annotations.RestBootstrap;
import dev.resteasy.junit.extension.annotations.RestResource;

/**
 * Tests that an asynchronous invocation releases the response body when the response is not processed.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
@RestBootstrap(AsyncResponseReleaseTest.StreamResource.class)
class AsyncResponseReleaseTest {

    /**
     * Checks that the response body is closed when the client executor rejects the task that processes the response.
     * <p>
     * The resource writes more data than the socket buffers hold. If the client does not close the body, the write on
     * the server blocks until the client is closed.
     * </p>
     */
    @Test
    void rejectedExtractionClosesBody(@RestResource @RequestPath("stream") final URI uri) throws Exception {
        final RejectAfterFirstExecutor executor = new RejectAfterFirstExecutor();
        try (Client client = ClientBuilder.newBuilder().executorService(executor).build()) {
            final Future<Response> future = client.target(uri).queryParam("id", "rejected").request().async().get();
            final ExecutionException error = Assertions.assertThrows(ExecutionException.class,
                    () -> future.get(10, TimeUnit.SECONDS));
            Assertions.assertInstanceOf(RejectedExecutionException.class, error.getCause());
            Assertions.assertTrue(StreamResource.writeEnded("rejected").await(10, TimeUnit.SECONDS),
                    "The response body was not closed, so the server is still writing it");
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Checks that the response body is closed when a response filter throws an exception.
     * <p>
     * The resource writes more data than the socket buffers hold. If the client does not close the body, the write on
     * the server blocks until the client is closed.
     * </p>
     */
    @Test
    void failedResponseFilterClosesBody(@RestResource @RequestPath("stream") final URI uri) throws Exception {
        try (Client client = ClientBuilder.newClient()) {
            final Future<Response> future = client.target(uri)
                    .queryParam("id", "filter")
                    .register((ClientResponseFilter) (requestContext, responseContext) -> {
                        throw new IllegalStateException("Response filter failed");
                    })
                    .request()
                    .async()
                    .get();
            final ExecutionException error = Assertions.assertThrows(ExecutionException.class,
                    () -> future.get(10, TimeUnit.SECONDS));
            Assertions.assertInstanceOf(ResponseProcessingException.class, error.getCause());
            Assertions.assertTrue(StreamResource.writeEnded("filter").await(10, TimeUnit.SECONDS),
                    "The response body was not closed, so the server is still writing it");
        }
    }

    /**
     * Checks that the response body is closed when a response filter replaces the entity stream without wrapping it.
     * <p>
     * The resource writes more data than the socket buffers hold. If the client does not close the body, the write on
     * the server blocks until the client is closed.
     * </p>
     */
    @Test
    void swappedEntityStreamClosesBody(@RestResource @RequestPath("stream") final URI uri) throws Exception {
        try (Client client = ClientBuilder.newClient()) {
            final Future<String> future = client.target(uri)
                    .queryParam("id", "swap")
                    .register((ClientResponseFilter) (requestContext, responseContext) -> responseContext
                            .setEntityStream(new ByteArrayInputStream("replaced".getBytes(StandardCharsets.UTF_8))))
                    .request()
                    .async()
                    .get(String.class);
            Assertions.assertEquals("replaced", future.get(10, TimeUnit.SECONDS));
            Assertions.assertTrue(StreamResource.writeEnded("swap").await(10, TimeUnit.SECONDS),
                    "The response body was not closed, so the server is still writing it");
        }
    }

    /**
     * Checks that the response body is closed when the invocation is cancelled while the response is processed, and
     * the entity is a {@link Publisher}.
     * <p>
     * A {@link Publisher} is not {@link AutoCloseable}, so the body must be closed even though the entity cannot be.
     * The response filter blocks until the invocation is cancelled. The resource writes more data than the socket
     * buffers hold. If the client does not close the body, the write on the server blocks until the client is closed.
     * </p>
     */
    @Test
    void cancelledDuringExtractionClosesBody(@RestResource @RequestPath("stream") final URI uri) throws Exception {
        final CountDownLatch filtering = new CountDownLatch(1);
        final CountDownLatch proceed = new CountDownLatch(1);
        try (Client client = ClientBuilder.newClient()) {
            final Future<Publisher<byte[]>> future = client.target(uri)
                    .queryParam("id", "cancel-during-extraction")
                    .register((ClientResponseFilter) (requestContext, responseContext) -> {
                        filtering.countDown();
                        try {
                            if (!proceed.await(10, TimeUnit.SECONDS)) {
                                throw new IOException("The test did not release the response filter");
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IOException(e);
                        }
                    })
                    .register(new PublisherReader())
                    .request()
                    .async()
                    .get(new GenericType<>() {
                    });
            try {
                Assertions.assertTrue(filtering.await(10, TimeUnit.SECONDS), "The response was not filtered");
                Assertions.assertTrue(future.cancel(true), "The invocation was not cancelled");
            } finally {
                proceed.countDown();
            }
            Assertions.assertTrue(StreamResource.writeEnded("cancel-during-extraction").await(10, TimeUnit.SECONDS),
                    "The response body was not closed, so the server is still writing it");
        }
    }

    @Path("/stream")
    public static class StreamResource {
        private static final Map<String, CountDownLatch> WRITES_ENDED = new ConcurrentHashMap<>();
        private static final int CHUNK_SIZE = 64 * 1024;
        private static final int CHUNKS = 1024;

        @GET
        @Produces(MediaType.APPLICATION_OCTET_STREAM)
        public StreamingOutput stream(@QueryParam("id") final String id) {
            final CountDownLatch writeEnded = writeEnded(id);
            return output -> {
                try {
                    final byte[] chunk = new byte[CHUNK_SIZE];
                    for (int i = 0; i < CHUNKS; i++) {
                        output.write(chunk);
                        output.flush();
                    }
                } finally {
                    writeEnded.countDown();
                }
            };
        }

        /**
         * Returns the latch that the resource counts down when it stops writing the response for the given test.
         */
        static CountDownLatch writeEnded(final String id) {
            return WRITES_ENDED.computeIfAbsent(id, key -> new CountDownLatch(1));
        }
    }

    /**
     * Runs the first task and rejects every task after it. For an asynchronous invocation, the first task runs the
     * request filters and the second processes the response.
     */
    private static class RejectAfterFirstExecutor extends AbstractExecutorService {
        private final ExecutorService delegate = Executors.newSingleThreadExecutor();
        private final AtomicInteger submitted = new AtomicInteger();

        @Override
        public void execute(final Runnable command) {
            if (submitted.incrementAndGet() > 1) {
                throw new RejectedExecutionException("Only the first task is accepted");
            }
            delegate.execute(command);
        }

        @Override
        public void shutdown() {
            delegate.shutdown();
        }

        @Override
        public List<Runnable> shutdownNow() {
            return delegate.shutdownNow();
        }

        @Override
        public boolean isShutdown() {
            return delegate.isShutdown();
        }

        @Override
        public boolean isTerminated() {
            return delegate.isTerminated();
        }

        @Override
        public boolean awaitTermination(final long timeout, final TimeUnit unit) throws InterruptedException {
            return delegate.awaitTermination(timeout, unit);
        }
    }

    /**
     * Reads the entity as a {@link Publisher} that does not read the entity stream, so the response body stays open
     * after the entity is read.
     */
    private static class PublisherReader implements MessageBodyReader<Publisher<byte[]>> {

        @Override
        public boolean isReadable(final Class<?> type, final Type genericType, final Annotation[] annotations,
                final MediaType mediaType) {
            return Publisher.class.isAssignableFrom(type);
        }

        @Override
        public Publisher<byte[]> readFrom(final Class<Publisher<byte[]>> type, final Type genericType,
                final Annotation[] annotations, final MediaType mediaType, final MultivaluedMap<String, String> httpHeaders,
                final InputStream entityStream) {
            return subscriber -> {
            };
        }
    }
}
