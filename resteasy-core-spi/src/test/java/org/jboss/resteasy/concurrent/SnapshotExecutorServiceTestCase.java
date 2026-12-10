/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.resteasy.concurrent;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import org.jboss.resteasy.spi.concurrent.ThreadContexts;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the executor returned from {@link ContextualExecutors#snapshot(Executor, ThreadContexts)}.
 */
class SnapshotExecutorServiceTestCase {

    /**
     * A task queued while the delegate is rejecting the running task was accepted, so it must still run.
     */
    @Test
    void rejectedDelegateRunsQueuedTask() throws Exception {
        final Future<String> queued = queueWhileRejecting(snapshot -> snapshot.submit(() -> "queued"));
        Assertions.assertEquals("queued", queued.get(5, TimeUnit.SECONDS));
    }

    /**
     * A {@link CompletableFuture} whose task is queued while the delegate is rejecting the running task must complete.
     * Cancelling its task does not complete it.
     */
    @Test
    void rejectedDelegateCompletesQueuedCompletableFuture() throws Exception {
        final Future<String> queued = queueWhileRejecting(
                snapshot -> CompletableFuture.supplyAsync(() -> "queued", snapshot));
        Assertions.assertEquals("queued", queued.get(5, TimeUnit.SECONDS));
    }

    /**
     * A task that throws while the delegate runs it on the calling thread must not discard the tasks queued behind a
     * task that started after it.
     */
    @Test
    void inlineTaskFailureKeepsQueuedTask() throws Exception {
        final CountDownLatch drained = new CountDownLatch(1);
        final CountDownLatch resume = new CountDownLatch(1);
        // Runs each task on the calling thread, like Runnable::run, and pauses before a task's exception leaves it
        final Executor inline = task -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                drained.countDown();
                await(resume);
                throw e;
            }
        };
        @SuppressWarnings("resource")
        final ExecutorService snapshot = ContextualExecutors.snapshot(inline, new ThreadContexts());
        @SuppressWarnings("resource")
        final ExecutorService callers = Executors.newFixedThreadPool(2);
        try {
            final Future<?> failing = callers.submit(() -> snapshot.execute(() -> {
                throw new IllegalStateException("Thrown by the test");
            }));
            // The failing task's drain has finished, but its exception has not left the delegate yet
            Assertions.assertTrue(drained.await(5, TimeUnit.SECONDS), "Timeout waiting for the failing task to run.");

            final CountDownLatch running = new CountDownLatch(1);
            final CountDownLatch release = new CountDownLatch(1);
            callers.submit(() -> snapshot.execute(() -> {
                running.countDown();
                await(release);
            }));
            Assertions.assertTrue(running.await(5, TimeUnit.SECONDS), "Timeout waiting for the second task to run.");
            // The second task is running, so this task is queued behind it
            final CountDownLatch queuedRan = new CountDownLatch(1);
            snapshot.execute(queuedRan::countDown);

            resume.countDown();
            Assertions.assertThrows(ExecutionException.class, () -> failing.get(5, TimeUnit.SECONDS));
            release.countDown();

            Assertions.assertTrue(queuedRan.await(5, TimeUnit.SECONDS), "The queued task was discarded.");
        } finally {
            callers.shutdownNow();
        }
    }

    private static void await(final CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timeout waiting for the latch to be released.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * Executes a task on a snapshot whose delegate blocks and then rejects it, queues a second task with {@code queue}
     * while the delegate is blocked, and returns the future of the second task once the first task has been rejected.
     */
    private static <T> Future<T> queueWhileRejecting(final Function<ExecutorService, Future<T>> queue)
            throws Exception {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final Executor rejecting = task -> {
            entered.countDown();
            await(release);
            throw new RejectedExecutionException("Rejected by the test");
        };
        @SuppressWarnings("resource")
        final ExecutorService snapshot = ContextualExecutors.snapshot(rejecting, new ThreadContexts());
        @SuppressWarnings("resource")
        final ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            final Future<?> first = caller.submit(() -> snapshot.execute(() -> {
            }));
            // The first task is inside the delegate, so the next task is queued
            Assertions.assertTrue(entered.await(5, TimeUnit.SECONDS), "Timeout waiting for the delegate to be invoked.");
            final Future<T> queued = queue.apply(snapshot);
            release.countDown();

            final ExecutionException error = Assertions.assertThrows(ExecutionException.class,
                    () -> first.get(5, TimeUnit.SECONDS));
            Assertions.assertInstanceOf(RejectedExecutionException.class, error.getCause());
            return queued;
        } finally {
            caller.shutdownNow();
        }
    }
}
