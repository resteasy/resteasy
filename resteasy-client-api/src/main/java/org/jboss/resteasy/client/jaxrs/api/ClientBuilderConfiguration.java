/*
 * JBoss, Home of Professional Open Source.
 *
 * Copyright 2024 Red Hat, Inc., and individual contributors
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

package org.jboss.resteasy.client.jaxrs.api;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;

import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.Configuration;

/**
 * Represents the {@link ClientBuilder} configuration for configuring an
 * {@link org.jboss.resteasy.client.jaxrs.ClientHttpEngine}.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 * @since 6.2.11
 */
public interface ClientBuilderConfiguration {

    /**
     * Get the connections time to live, if set.
     *
     * @param unit the unit used to convert the time
     *
     * @return the time to live or {@code -1} if not set
     */
    long connectionIdleTime(TimeUnit unit);

    /**
     * Returns a list of SNI host names for authentication.
     *
     * @return the SNI host names or an empty list
     */
    List<String> sniHostNames();

    /**
     * Returns the default proxy host name if configured.
     *
     * @return the default proxy host name or {@code null}
     */
    String defaultProxyHostname();

    /**
     * Returns the default proxy port if configured.
     *
     * @return the default proxy port or {@code -1} if not set
     */
    int defaultProxyPort();

    /**
     * The default proxy scheme, the default is {@code http}.
     *
     * @return the proxy scheme
     */
    String defaultProxyScheme();

    /**
     * Indicates whether cookie management should be used or not.
     *
     * @return {@code true} if cookie management should be used
     */
    boolean isCookieManagementEnabled();

    /**
     * The {@link SSLContext used for the connection, if applicable.}
     *
     * @return the {@link SSLContext} or {@code null} if one was not configured
     */
    SSLContext sslContext();

    /**
     * Returns the {@link HostnameVerifier} the engine uses to verify the host name of the server.
     * <p>
     * The verifier is the one set with {@link ClientBuilder#hostnameVerifier(HostnameVerifier)}. If none was set and
     * the host name verification policy is {@code ANY}, the verifier accepts every host name. If the trust manager is
     * disabled, the verifier accepts every host name, even if a verifier was set.
     * </p>
     *
     * @return the host name verifier, or an empty {@link Optional} if the engine should apply the standard
     *         {@code HTTPS} host name verification
     *
     * @since 7.0.7
     */
    default Optional<HostnameVerifier> hostnameVerifier() {
        return Optional.empty();
    }

    /**
     * Returns the read timeout converted in the time unit provided.
     *
     * @param unit the time unit used to convert the read timeout
     *
     * @return the read timeout or {@code -1} if no read timeout configured
     */
    long readTimeout(TimeUnit unit);

    /**
     * Returns the connection timeout converted in the time unit provided.
     *
     * @param unit the time unit used to convert the connection timeout
     *
     * @return the connection timeout or {@code -1} if no connection timeout configured
     */
    long connectionTimeout(TimeUnit unit);

    /**
     * Indicates if redirects should be followed.
     *
     * @return {@code true} if redirects should be followed, otherwise {@code false}
     */
    boolean isFollowRedirects();

    /**
     * Returns the {@link ExecutorService} associated with the
     * {@link jakarta.ws.rs.client.ClientBuilder#executorService(ExecutorService)}.
     *
     * @return the executor service or {@code null} if one was not configured
     */
    Optional<ExecutorService> executorService();

    /**
     * Returns the {@link ScheduledExecutorService} associated with the
     * {@link jakarta.ws.rs.client.ClientBuilder#scheduledExecutorService(ScheduledExecutorService)}.
     *
     * @return the scheduled executor service or {@code null} if one was not configured
     */
    Optional<ScheduledExecutorService> scheduledExecutorService();

    /**
     * Returns the {@link Configuration} for the {@link ClientBuilder#getConfiguration()}.
     *
     * @return the configuration
     */
    Configuration configuration();

    /**
     * Returns the maximum number of open connections across all routes.
     * <p>
     * A route is the destination of a connection: the scheme, host and port of the target, and the proxy if one is
     * used. An engine may separate routes further, for example by {@link SSLContext}.
     * </p>
     * <p>
     * Whether an engine applies this setting depends on the engine. The value is set with
     * {@link org.jboss.resteasy.client.jaxrs.ResteasyClientBuilder#connectionPoolSize(int)}.
     * </p>
     *
     * @return the maximum number of open connections, {@code 50} if not overridden, or {@code 0} or less if
     *         connections are not pooled
     *
     * @since 7.0.7
     */
    default int maxConnections() {
        return 50;
    }

    /**
     * Returns the maximum number of open connections for one route.
     * <p>
     * A route is the destination of a connection: the scheme, host and port of the target, and the proxy if one is
     * used. An engine may separate routes further, for example by {@link SSLContext}.
     * </p>
     * <p>
     * Whether an engine applies this setting depends on the engine. The value is set with
     * {@link org.jboss.resteasy.client.jaxrs.ResteasyClientBuilder#maxPooledPerRoute(int)}.
     * </p>
     *
     * @return the maximum number of open connections for one route, or {@code 0} to use the
     *         {@linkplain #maxConnections() maximum number of open connections}
     *
     * @since 7.0.7
     */
    default int maxConnectionsPerRoute() {
        return 0;
    }

    /**
     * Returns how long a request waits for a connection when the connection limit is reached.
     * <p>
     * Whether an engine applies this setting depends on the engine.
     * </p>
     *
     * @param unit the unit of the returned time
     *
     * @return the time to wait in the given unit, or {@code 0} or less to wait without a limit
     *
     * @since 7.0.7
     */
    default long connectionCheckoutTimeout(final TimeUnit unit) {
        return -1L;
    }

    /**
     * Returns the size of the buffer used to read a response entity.
     * <p>
     * Whether an engine applies this setting depends on the engine.
     * </p>
     *
     * @return the buffer size in bytes, {@code 0} if the response is not buffered, or a negative value if the buffer
     *         grows as needed
     *
     * @since 7.0.7
     */
    default int responseBufferSize() {
        return 0;
    }
}
