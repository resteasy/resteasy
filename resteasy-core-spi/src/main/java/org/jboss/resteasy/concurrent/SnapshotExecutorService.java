/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.concurrent;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jboss.resteasy.spi.concurrent.ThreadContext;

/**
 * An executor which pushes the same captured thread contexts for each task. Tasks run one at a time, in the order they
 * are executed, so a task starts only after the previous task has reset the contexts.
 * <p>
 * The thread which runs a task also runs the tasks queued while it was running. If a task throws, the queued tasks
 * still run, and the first exception is rethrown on that thread once the queue is empty, with the later exceptions
 * suppressed.
 * </p>
 * <p>
 * If the delegate rejects a task, that task does not run. The thread whose call to {@code execute} was rejected runs
 * the tasks queued behind it, and then throws the rejection, with any exceptions of the queued tasks suppressed.
 * </p>
 * <p>
 * This executor cannot be shut down, and its lifecycle methods do not affect the delegate.
 * </p>
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
class SnapshotExecutorService extends AbstractExecutorService {

    private final Executor delegate;
    private final Map<ThreadContext<Object>, Object> contexts;
    private final Deque<Runnable> pending;
    private boolean running;

    SnapshotExecutorService(final Executor delegate, final Map<ThreadContext<Object>, Object> contexts) {
        this.delegate = delegate;
        this.contexts = contexts;
        this.pending = new ArrayDeque<>();
    }

    @Override
    public void execute(final Runnable command) {
        Objects.requireNonNull(command);
        synchronized (pending) {
            if (running) {
                // The running task's thread runs this task once the running task has reset the contexts
                pending.add(command);
                return;
            }
            running = true;
        }
        final AtomicBoolean started = new AtomicBoolean();
        try {
            delegate.execute(() -> {
                started.set(true);
                drain(command);
            });
        } catch (RuntimeException | Error e) {
            if (started.get()) {
                // The current task started, just rethrow the error
                throw e;
            }
            final Runnable next;
            synchronized (pending) {
                next = pending.poll();
                if (next == null) {
                    running = false;
                }
            }
            // The queued tasks were accepted, so they run on this thread. Running stays true while they run, so tasks
            // executed in the meantime are queued behind them.
            if (next != null) {
                try {
                    drain(next);
                } catch (RuntimeException | Error t) {
                    e.addSuppressed(t);
                }
            }
            throw e;
        }
    }

    @Override
    public void shutdown() {
    }

    @Override
    public List<Runnable> shutdownNow() {
        return Collections.emptyList();
    }

    @Override
    public boolean isShutdown() {
        return false;
    }

    @Override
    public boolean isTerminated() {
        return false;
    }

    @Override
    public boolean awaitTermination(final long timeout, final TimeUnit unit) {
        return false;
    }

    private void drain(final Runnable first) {
        Throwable error = null;
        Runnable task = first;
        while (task != null) {
            try {
                ContextualExecutors.runnable(contexts, task).run();
            } catch (Throwable t) {
                if (error == null) {
                    error = t;
                } else {
                    error.addSuppressed(t);
                }
            }
            synchronized (pending) {
                task = pending.poll();
                if (task == null) {
                    running = false;
                }
            }
        }
        if (error instanceof RuntimeException e) {
            throw e;
        }
        if (error instanceof Error e) {
            throw e;
        }
    }
}
