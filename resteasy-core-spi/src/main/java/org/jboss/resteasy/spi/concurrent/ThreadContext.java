/*
 * JBoss, Home of Professional Open Source.
 *
 * Copyright 2021 Red Hat, Inc., and individual contributors
 * as indicated by the @author tags.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jboss.resteasy.spi.concurrent;

/**
 * Propagates a context from the thread which submits a task to the thread which executes it.
 * <p>
 * The context is {@linkplain #capture() captured} on the submitting thread. The captured value is then
 * {@linkplain #push(Object) pushed} to the thread which executes a task before the task runs, and
 * {@linkplain #reset(Object) reset} on that thread after the task completes.
 * </p>
 * <p>
 * A captured value is not limited to one task. It may be pushed and reset any number of times, on different threads,
 * and concurrently. For example, the phases of an asynchronous client invocation, or each run of a task scheduled at a
 * fixed rate, use the same captured value. For each {@link #push(Object)} that returns normally,
 * {@link #reset(Object)} is invoked once, on the same thread, after the task completes. When several contexts are
 * pushed for a task, they are reset in the reverse order of their pushes. If a push throws an exception, the task does
 * not run, the contexts already pushed are reset, and the contexts after it are neither pushed nor reset.
 * </p>
 * <p>
 * The captured value must therefore be treated as immutable. {@link #push(Object)} and {@link #reset(Object)} must
 * not modify it. State created by a push, such as the previous context to restore, must be kept outside the captured
 * value, for example in a {@link ThreadLocal}.
 * </p>
 * <p>
 * Implementations located as services are created each time the contexts are captured, so an instance is only used
 * for a single capture and may hold the captured state in its fields. Implementations registered as a provider are a
 * single shared instance, like any other provider, so they must return the state to propagate from {@link #capture()}.
 * In both cases the instance must be thread-safe, because a single capture may be pushed concurrently.
 * </p>
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 * @see org.jboss.resteasy.concurrent.ContextualExecutorService
 * @see org.jboss.resteasy.concurrent.ContextualScheduledExecutorService
 * @since 5.0.0
 */
public interface ThreadContext<T> {

    /**
     * Captures the context of the current thread.
     * <p>
     * This is invoked once on the submitting thread. The returned value may be passed to {@link #push(Object)} and
     * {@link #reset(Object)} any number of times.
     * </p>
     *
     * @return the captured context, which is not modified by {@link #push(Object)} or {@link #reset(Object)}
     */
    T capture();

    /**
     * Applies the captured context to the current thread before a task runs.
     * <p>
     * A push which returns normally is followed by one {@link #reset(Object)} on the same thread. If this method
     * throws an exception, {@link #reset(Object)} is not invoked for it, so it must undo any state it applied before
     * throwing. The captured value must not be modified, as it may be pushed again later or concurrently on another
     * thread.
     * </p>
     *
     * @param context the value returned from {@link #capture()}
     */
    void push(T context);

    /**
     * Restores the current thread to the state it had before the matching {@link #push(Object)}.
     * <p>
     * This is invoked on the thread of the matching push, after the task completes, and only if that push returned
     * normally. The captured value must not be modified, as it may be pushed again later.
     * </p>
     *
     * @param context the value returned from {@link #capture()}, the same value passed to the matching push
     */
    void reset(T context);
}
