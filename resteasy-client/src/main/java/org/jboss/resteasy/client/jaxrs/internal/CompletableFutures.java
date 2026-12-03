/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.client.jaxrs.internal;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Future;

import org.jboss.resteasy.client.jaxrs.i18n.LogMessages;

/**
 * Utilities for {@link CompletableFuture} instances used by the client.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
public final class CompletableFutures {

    private CompletableFutures() {
    }

    /**
     * Cancels the source when the dependent is cancelled. Cancelling a {@link CompletableFuture} does not cancel the
     * stages it depends on, so the work of the source continues unless it is cancelled explicitly.
     * <p>
     * If the dependent is already cancelled, the source is cancelled immediately.
     * </p>
     *
     * @param dependent the future returned to the caller, cannot be {@code null}
     * @param source    the future whose work is cancelled with the dependent, cannot be {@code null}
     * @param <T>       the result type of the dependent
     *
     * @return the {@code dependent} future itself, not a new stage
     */
    public static <T> CompletableFuture<T> cancelWith(final CompletableFuture<T> dependent, final Future<?> source) {
        dependent.whenComplete((value, error) -> {
            if (dependent.isCancelled()) {
                source.cancel(true);
            }
        });
        return dependent;
    }

    /**
     * Completes the future with the value, or closes the value if the future is already complete.
     * <p>
     * A future cancelled by the caller cannot be completed, so the caller never receives the value. If the value is an
     * {@link AutoCloseable}, such as a {@link jakarta.ws.rs.core.Response} or an {@link java.io.InputStream}, it is
     * closed, so the connection it holds is released.
     * </p>
     *
     * @param future the future to complete, cannot be {@code null}
     * @param value  the value to complete the future with, can be {@code null}
     * @param <T>    the result type of the future
     */
    public static <T> void completeOrClose(final CompletableFuture<T> future, final T value) {
        if (!future.complete(value) && value instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception e) {
                LogMessages.LOGGER.debug("Failed to close the unused result", e);
            }
        }
    }

    /**
     * Returns the cause of a {@link CompletionException}, which a {@link CompletableFuture} stage adds around an
     * exception thrown by its function.
     *
     * @param error the exception a stage completed with, can be {@code null}
     *
     * @return the cause if {@code error} is a {@link CompletionException} with a cause, otherwise {@code error}
     */
    public static Throwable unwrap(final Throwable error) {
        if (error instanceof CompletionException && error.getCause() != null) {
            return error.getCause();
        }
        return error;
    }
}
