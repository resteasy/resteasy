/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.resteasy.test.client;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.client.ClientResponseContext;
import jakarta.ws.rs.client.ClientResponseFilter;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.spi.concurrent.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import dev.resteasy.junit.extension.annotations.RequestPath;
import dev.resteasy.junit.extension.annotations.RestBootstrap;
import dev.resteasy.junit.extension.annotations.RestResource;

/**
 * Tests that a {@link ThreadContext} registered on a client is captured on the thread which invokes the client, and
 * that the captured context is the one the providers of an asynchronous invocation observe.
 */
@RestBootstrap(AsyncClientThreadContextTest.TestResource.class)
class AsyncClientThreadContextTest {
    private static final int CONTEXT_VALUE = 503;
    private static final int NO_CONTEXT = 0;
    private static final ThreadLocal<Integer> CONTEXT = ThreadLocal.withInitial(() -> NO_CONTEXT);

    private final RecordingThreadContext threadContext = new RecordingThreadContext();
    private final RecordingFilter filter = new RecordingFilter();
    private Client client;
    private ExecutorService executor;
    @RestResource
    @RequestPath("test")
    private URI uri;

    @AfterEach
    void close() {
        CONTEXT.remove();
        if (client != null) {
            client.close();
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Test
    void contextCapturedOnceOnCallingThread() throws Exception {
        final String callingThread = Thread.currentThread().getName();
        invoke(Executors.newSingleThreadExecutor());
        Assertions.assertEquals(List.of(callingThread), threadContext.captureThreads());
    }

    @Test
    void requestFilterSeesCallingThreadContext() throws Exception {
        invoke(Executors.newSingleThreadExecutor());
        Assertions.assertEquals(CONTEXT_VALUE, filter.requestValue);
    }

    @Test
    void responseFilterSeesCallingThreadContext() throws Exception {
        invoke(Executors.newSingleThreadExecutor());
        Assertions.assertEquals(CONTEXT_VALUE, filter.responseValue);
    }

    /**
     * The first reset waits for another push, so a phase which starts before the previous phase is reset is
     * detected. The executor has two threads, so the phases can run on different threads.
     */
    @Test
    void processingPhasesDoNotOverlap() throws Exception {
        threadContext.holdFirstReset = true;
        invoke(Executors.newFixedThreadPool(2));
        Assertions.assertFalse(threadContext.overlapped.get(),
                "The context was pushed for one phase before it was reset for the previous phase.");
    }

    private void invoke(final ExecutorService executor) throws Exception {
        this.executor = executor;
        client = ClientBuilder.newBuilder()
                .executorService(executor)
                .register(threadContext)
                .register(filter)
                .build();
        CONTEXT.set(CONTEXT_VALUE);
        try (Response response = client.target(uri).request().async().get().get(5, TimeUnit.SECONDS)) {
            Assertions.assertEquals(Response.Status.OK, response.getStatusInfo());
        }
        // The last reset may run after the response future completes
        Assertions.assertTrue(threadContext.awaitReset(),
                "Timeout waiting for the context to be reset.");
    }

    @Path("/test")
    public static class TestResource {
        @GET
        public Response get() {
            return Response.ok().build();
        }
    }

    /**
     * Records the threads the context is captured on and detects a push which happens before the previous push was
     * reset. The state is shared, as one instance is registered with the client.
     */
    private static class RecordingThreadContext implements ThreadContext<Integer> {
        private final List<String> captureThreads = new CopyOnWriteArrayList<>();
        private final AtomicInteger active = new AtomicInteger();
        private final AtomicBoolean overlapped = new AtomicBoolean();
        private final Lock lock = new ReentrantLock();
        private final Condition changed = lock.newCondition();
        private volatile boolean holdFirstReset;
        private int pushes;
        private int resets;

        @Override
        public Integer capture() {
            captureThreads.add(Thread.currentThread().getName());
            return CONTEXT.get();
        }

        @Override
        public void push(final Integer context) {
            if (active.getAndIncrement() > 0) {
                overlapped.set(true);
            }
            CONTEXT.set(context);
            lock.lock();
            try {
                pushes++;
                changed.signalAll();
            } finally {
                lock.unlock();
            }
        }

        @Override
        public void reset(final Integer context) {
            CONTEXT.remove();
            lock.lock();
            try {
                if (holdFirstReset && resets == 0) {
                    long remaining = TimeUnit.SECONDS.toNanos(1L);
                    while (pushes < 2 && remaining > 0L) {
                        remaining = changed.awaitNanos(remaining);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                // Decrement after the hold, so a push during the hold is seen as an overlap
                active.decrementAndGet();
                resets++;
                changed.signalAll();
                lock.unlock();
            }
        }

        private List<String> captureThreads() {
            return List.copyOf(captureThreads);
        }

        private boolean awaitReset() throws InterruptedException {
            long remaining = TimeUnit.SECONDS.toNanos(5);
            lock.lock();
            try {
                while (resets == 0 || resets != pushes) {
                    if (remaining <= 0L) {
                        return false;
                    }
                    remaining = changed.awaitNanos(remaining);
                }
                return true;
            } finally {
                lock.unlock();
            }
        }
    }

    /**
     * Records the context each side of the filter chain observed.
     */
    private static class RecordingFilter implements ClientRequestFilter, ClientResponseFilter {
        private volatile int requestValue = NO_CONTEXT;
        private volatile int responseValue = NO_CONTEXT;

        @Override
        public void filter(final ClientRequestContext requestContext) throws IOException {
            requestValue = CONTEXT.get();
        }

        @Override
        public void filter(final ClientRequestContext requestContext, final ClientResponseContext responseContext) {
            responseValue = CONTEXT.get();
        }
    }
}
