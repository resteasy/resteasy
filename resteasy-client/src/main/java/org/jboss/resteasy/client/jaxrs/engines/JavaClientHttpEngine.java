/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.client.jaxrs.engines;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Flow;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;

import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.client.InvocationCallback;
import jakarta.ws.rs.client.ResponseProcessingException;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.client.jaxrs.ClientHttpEngine;
import org.jboss.resteasy.client.jaxrs.api.ClientBuilderConfiguration;
import org.jboss.resteasy.client.jaxrs.engines.config.HttpClientConfigurationOptions;
import org.jboss.resteasy.client.jaxrs.i18n.LogMessages;
import org.jboss.resteasy.client.jaxrs.i18n.Messages;
import org.jboss.resteasy.client.jaxrs.internal.ClientInvocation;
import org.jboss.resteasy.client.jaxrs.internal.ClientResponse;
import org.jboss.resteasy.client.jaxrs.internal.CompletableFutures;
import org.jboss.resteasy.client.jaxrs.spi.ClientConfigProvider;
import org.jboss.resteasy.concurrent.ContextualExecutors;
import org.jboss.resteasy.spi.EntityOutputStream;
import org.jboss.resteasy.spi.config.ConfigurationFactory;
import org.jboss.resteasy.util.CaseInsensitiveMap;

/**
 * An HTTP client engine backed by the Java's {@link HttpClient}. Without a {@link ClientConfigProvider}, requests share
 * one {@code HttpClient}, so connections are pooled between requests. Every {@code HttpClient} is shut down when the
 * engine is closed.
 * <p>
 * With a {@code ClientConfigProvider}, the provider is asked for the {@link SSLContext} of each HTTPS request on the
 * thread that sends the request. Each {@code SSLContext} has its own {@code HttpClient}, so a connection opened with
 * one {@code SSLContext} is never used for a request with another. The {@code HttpClient} follows redirects, so a
 * redirect to another host uses the {@code SSLContext} of the original request.
 * </p>
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
class JavaClientHttpEngine implements ClientHttpEngine, AsyncClientHttpEngine {
    private static final Collection<String> NO_BODY_REQUEST_METHODS = List.of(
            "CONNECT",
            "GET",
            "HEAD");
    private static final Collection<String> NO_BODY_RESPONSE_METHODS = List.of(
            "HEAD"
    //"TRACE" the spec seems to allow TRACE methods to have a response body
    );
    // Headers the HttpClient sets itself. It rejects them unless they are listed in the
    // jdk.httpclient.allowRestrictedHeaders system property.
    private static final Set<String> RESTRICTED_HEADERS = Set.of(
            "connection",
            "content-length",
            "expect",
            "host",
            "upgrade");
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final HttpClient client;
    private final ClientConfigProvider configProvider;
    private final Function<SSLContext, HttpClient> clientFactory;
    private final Map<SSLContext, HttpClient> clients;
    private final ClientBuilderConfiguration configuration;
    private final HttpClient.Version version;

    /**
     * Creates an engine which uses the same {@link HttpClient} for every request.
     *
     * @param client        the client used for every request
     * @param configuration the client configuration
     */
    JavaClientHttpEngine(final HttpClient client, final ClientBuilderConfiguration configuration) {
        this(client, configuration, null, null);
    }

    /**
     * Creates an engine which asks the {@link ClientConfigProvider} for the {@link SSLContext} of each HTTPS request.
     *
     * @param client         the client for requests the provider does not return an {@code SSLContext} for, and for
     *                       HTTP requests
     * @param configuration  the client configuration
     * @param configProvider the provider of the {@code SSLContext}, or {@code null} to use {@code client} for every
     *                       request
     * @param clientFactory  creates the client for an {@code SSLContext} returned by the provider
     */
    JavaClientHttpEngine(final HttpClient client, final ClientBuilderConfiguration configuration,
            final ClientConfigProvider configProvider, final Function<SSLContext, HttpClient> clientFactory) {
        this.client = client;
        this.configProvider = configProvider;
        this.clientFactory = clientFactory;
        this.clients = new ConcurrentHashMap<>();
        this.configuration = configuration;
        this.version = resolveVersion(configuration);
    }

    @Override
    public SSLContext getSslContext() {
        return configuration.sslContext();
    }

    @Override
    public HostnameVerifier getHostnameVerifier() {
        return configuration.hostnameVerifier().orElse(null);
    }

    @Override
    public Response invoke(final Invocation request) {
        if (closed.get()) {
            throw LogMessages.LOGGER.clientIsClosed();
        }
        final ClientInvocation clientInvocation = (ClientInvocation) request;
        try {
            final PreparedRequest prepared = createRequest(clientInvocation);
            final HttpResponse<InputStream> response;
            try {
                response = httpClient(prepared.request().uri())
                        .send(prepared.request(), HttpResponse.BodyHandlers.ofInputStream());
            } finally {
                prepared.cleanup();
            }
            return createResponse(clientInvocation, response);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw LogMessages.LOGGER.unableToInvokeRequest(e, e.getLocalizedMessage());
        } catch (Exception e) {
            LogMessages.LOGGER.clientSendProcessingFailure(e);
            if (e instanceof ProcessingException) {
                throw ((ProcessingException) e);
            }
            final Throwable cause = readTimeoutCause(e);
            throw LogMessages.LOGGER.unableToInvokeRequest(cause, cause.getLocalizedMessage());
        }
    }

    @Override
    public boolean isFollowRedirects() {
        return configuration.isFollowRedirects();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            client.shutdownNow();
            clients.values().forEach(HttpClient::shutdownNow);
            clients.clear();
        }
    }

    @Override
    public <T> Future<T> submit(final ClientInvocation request, final boolean buffered, final InvocationCallback<T> callback,
            final ResultExtractor<T> extractor) {
        // Records the response the result is extracted from, so it can be closed after the callback returns
        final AtomicReference<ClientResponse> underlying = new AtomicReference<>();
        final CompletableFuture<T> future = submit(request, buffered, (response) -> {
            underlying.set(response);
            return extractor.extractResult(response);
        });
        return CompletableFutures.cancelWith(future
                .whenComplete((response, error) -> {
                    if (callback != null) {
                        try {
                            if (error != null) {
                                callback.failed(CompletableFutures.unwrap(error));
                            } else {
                                callback.completed(response);
                            }
                        } catch (Throwable t) {
                            LogMessages.LOGGER.debug("Ignoring exception thrown within InvocationCallback", t);
                        } finally {
                            // The runtime closes the underlying Response after the InvocationCallback method returns
                            final ClientResponse clientResponse = underlying.get();
                            if (clientResponse != null) {
                                clientResponse.close();
                            }
                        }
                    }
                }), future);
    }

    @Override
    public <T> CompletableFuture<T> submit(final ClientInvocation request, final boolean buffered,
            final ResultExtractor<T> extractor) {
        return submit(request, buffered, extractor, null);
    }

    @Override
    public <T> CompletableFuture<T> submit(final ClientInvocation request, final boolean buffered,
            final ResultExtractor<T> extractor, final ExecutorService executorService) {
        if (closed.get()) {
            return CompletableFuture.failedFuture(LogMessages.LOGGER.clientIsClosed());
        }
        PreparedRequest prepared = null;
        try {
            prepared = createRequest(request);
            final PreparedRequest current = prepared;
            final CompletableFuture<HttpResponse<InputStream>> sendFuture = httpClient(prepared.request().uri())
                    .sendAsync(prepared.request(), HttpResponse.BodyHandlers.ofInputStream());
            final CompletableFuture<T> result = new CompletableFuture<>();
            final Callable<T> extraction = () -> extractor.extractResult(createResponse(request, sendFuture.join()));
            // The response is processed on the client executor, so user code, such as filters, readers and callbacks, does
            // not run on, or block, the I/O threads of the HttpClient. Without an executor, it runs on the thread which
            // completes the send, an I/O thread of the HttpClient. That thread does not have the contexts of the calling
            // thread, so they are captured here. An executor which already captured them, such as the one ClientInvocation
            // passes, is used as is.
            final Executor delegate = executorService != null ? executorService
                    : configuration.executorService().orElse(null);
            final ExecutorService executor = ContextualExecutors.snapshot(delegate == null ? Runnable::run : delegate,
                    request.getClientConfiguration().getThreadContexts());
            sendFuture.whenComplete((response, error) -> {
                // The request, including all redirects, has completed, so the entity is no longer needed
                current.cleanup();
                if (error != null) {
                    result.completeExceptionally(toProcessingException(error));
                } else {
                    try {
                        executor.execute(() -> process(response, extraction, result));
                    } catch (RejectedExecutionException e) {
                        // The response is not processed, so the body is closed here
                        closeBody(response);
                        result.completeExceptionally(e);
                    }
                }
            });
            return CompletableFutures.cancelWith(result, sendFuture);
        } catch (Throwable t) {
            if (prepared != null) {
                prepared.cleanup();
            }
            if (t instanceof ProcessingException) {
                return CompletableFuture.failedFuture(t);
            }
            return CompletableFuture.failedFuture(LogMessages.LOGGER.unableToInvokeRequest(t, t.getLocalizedMessage()));
        }
    }

    /**
     * Returns the {@link HttpClient} for the request URI. With a {@link ClientConfigProvider}, an HTTPS request uses
     * the client for the {@link SSLContext} the provider returns.
     */
    HttpClient httpClient(final URI uri) {
        // The SSLContext only applies to HTTPS requests
        if (configProvider == null || !"https".equalsIgnoreCase(uri.getScheme())) {
            return client;
        }
        final SSLContext sslContext = configProvider.getSSLContext(target(uri));
        if (sslContext == null) {
            return client;
        }
        final HttpClient result = clients.computeIfAbsent(sslContext, clientFactory);
        // The engine may have been closed after the closed check of the request, but before the client was added. In
        // that case, close() did not see the client, so it is shut down here.
        if (closed.get()) {
            result.shutdownNow();
            throw LogMessages.LOGGER.clientIsClosed();
        }
        return result;
    }

    private PreparedRequest createRequest(final ClientInvocation clientInvocation) throws IOException {
        final ClientEntityOutputStream entity = clientInvocation.getEntity() == null ? null : new ClientEntityOutputStream();
        try {
            return new PreparedRequest(buildRequest(clientInvocation, entity), entity);
        } catch (IOException | RuntimeException e) {
            // The entity may have been written to a file before the failure
            if (entity != null) {
                entity.deleteFile();
            }
            throw e;
        }
    }

    private HttpRequest buildRequest(final ClientInvocation clientInvocation, final ClientEntityOutputStream out)
            throws IOException {
        final HttpRequest.Builder requestBuilder = HttpRequest.newBuilder(clientInvocation.getUri());

        final long readTimeout = configuration.readTimeout(TimeUnit.MILLISECONDS);
        if (readTimeout > 0) {
            requestBuilder.timeout(Duration.ofMillis(readTimeout));
        }
        final String method = clientInvocation.getMethod();
        if (clientInvocation.getEntity() != null && NO_BODY_REQUEST_METHODS.contains(method.toUpperCase(Locale.ROOT))) {
            throw LogMessages.LOGGER.bodyNotAllowed(method);
        }
        if ("GET".equals(method)) {
            // Without a body publisher, the HttpClient sends neither a Content-Length nor a Transfer-Encoding header
            requestBuilder.GET();
        } else {
            if (clientInvocation.getEntity() != null) {
                // A chunked request has a body length of -1. The HttpClient then uses chunked transfer encoding for
                // HTTP/1.1 and streams the body in DATA frames for HTTP/2, which does not allow Transfer-Encoding.
                try (out) {
                    clientInvocation.getDelegatingOutputStream().setDelegate(out);
                    clientInvocation.writeRequestBody(clientInvocation.getEntityStream());
                }
                requestBuilder.method(method, out.toPublisher(clientInvocation.isChunked()));
            } else if ("DELETE".equals(method)) {
                requestBuilder.DELETE();
            } else if ("HEAD".equals(method)) {
                requestBuilder.HEAD();
            } else {
                requestBuilder.method(method, HttpRequest.BodyPublishers.noBody());
            }
        }
        // Add the headers
        final MultivaluedMap<String, String> headers = clientInvocation.getHeaders().asMap();
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            final String name = entry.getKey();
            final boolean restricted = RESTRICTED_HEADERS.contains(name.toLowerCase(Locale.ROOT));
            for (String value : entry.getValue()) {
                if (value == null) {
                    continue;
                }
                if (restricted) {
                    addRestrictedHeader(requestBuilder, name, value);
                } else {
                    requestBuilder.header(name, value);
                }
            }
        }
        // Without an explicit version, cleartext requests use HTTP/1.1, so the client does not attempt an h2c upgrade.
        // HTTPS requests use the version of the client, and HTTP/2 is negotiated with ALPN.
        final boolean cleartext = "http".equalsIgnoreCase(clientInvocation.getUri().getScheme());
        if (version != null) {
            requestBuilder.version(version);
        } else if (cleartext) {
            requestBuilder.version(HttpClient.Version.HTTP_1_1);
        }
        return requestBuilder.build();
    }

    private ClientResponse createResponse(final ClientInvocation clientInvocation,
            final HttpResponse<InputStream> response) {
        final ClientResponse clientResponse = new ClientResponse(clientInvocation.getClientConfiguration(),
                clientInvocation.getTracingLogger()) {

            @Override
            public void releaseConnection(final boolean consumeInputStream) throws IOException {
                // getInputStream() returns null once the response is closed, which is when an unread body still
                // needs to be released
                final InputStream in = is != null ? is : body();
                try {
                    if (in != null) {
                        // Drain the request if requested up to 64KB
                        if (consumeInputStream) {
                            in.readNBytes(64 * 1024);
                        }
                        in.close();
                    }
                } finally {
                    // A response filter may replace the entity stream without wrapping it, so the body of the
                    // HttpClient response is closed as well
                    closeBody(response);
                }
            }

            @Override
            protected void setInputStream(final InputStream is) {
                //super.setInputStream(is);
                this.is = is;
                resetEntity();
            }

            @Override
            protected InputStream getInputStream() {
                if (is != null || isClosed()) {
                    return is;
                }
                return body();
            }

            private InputStream body() {
                if (NO_BODY_RESPONSE_METHODS.contains(response.request().method().toUpperCase(Locale.ROOT))) {
                    return null;
                }
                return this.is = response.body();
            }
        };
        clientResponse.setProperties(clientInvocation.getMutableProperties());
        final Response.Status status = Response.Status.fromStatusCode(response.statusCode());
        if (status == null) {
            clientResponse.setStatus(response.statusCode());
        } else {
            clientResponse.setStatus(status.getStatusCode());
            clientResponse.setReasonPhrase(status.getReasonPhrase());
        }
        clientResponse.setHeaders(extractHeaders(response));
        clientResponse.setClientConfiguration(clientInvocation.getClientConfiguration());
        return clientResponse;
    }

    private static CaseInsensitiveMap<String> extractHeaders(final HttpResponse<?> response) {
        final CaseInsensitiveMap<String> headers = new CaseInsensitiveMap<>();
        response.headers().map().forEach((name, values) -> {
            // HTTP/2 pseudo-headers, such as :status, are not response headers
            if (name.isEmpty() || name.charAt(0) == ':') {
                return;
            }
            for (String value : values) {
                headers.add(name, value);
            }
        });
        return headers;
    }

    private static Throwable readTimeoutCause(final Throwable cause) {
        // ClientBuilder.readTimeout() requires a TimeoutException as the cause of the ProcessingException. A connect
        // timeout is also an HttpTimeoutException, but it is not a read timeout.
        if (cause instanceof HttpTimeoutException && !(cause instanceof HttpConnectTimeoutException)) {
            final TimeoutException timeout = new TimeoutException(cause.getMessage());
            timeout.initCause(cause);
            return timeout;
        }
        return cause;
    }

    private static void addRestrictedHeader(final HttpRequest.Builder requestBuilder, final String name,
            final String value) {
        if ("expect".equalsIgnoreCase(name) && "100-continue".equalsIgnoreCase(value.trim())) {
            requestBuilder.expectContinue(true);
            return;
        }
        try {
            requestBuilder.header(name, value);
        } catch (IllegalArgumentException e) {
            LogMessages.LOGGER.debugf("Ignoring the %s header. The HttpClient sets it, unless it is listed in the "
                    + "jdk.httpclient.allowRestrictedHeaders system property.", name);
        }
    }

    /**
     * Processes a received response and completes the result. Once the response is received, only this method uses
     * the body, so the body is never closed while another thread reads it.
     */
    private static <T> void process(final HttpResponse<InputStream> response, final Callable<T> extraction,
            final CompletableFuture<T> result) {
        if (result.isDone()) {
            // The result was cancelled before the response was processed
            closeBody(response);
            return;
        }
        final T value;
        try {
            value = extraction.call();
        } catch (Throwable t) {
            // No value is returned, so the caller cannot close the response. A response filter that throws, for
            // example, leaves the body open. The body is not closed for a ResponseProcessingException without a
            // response, because the code which threw it holds the response and may read it after the invocation fails.
            if (!(t instanceof ResponseProcessingException rpe) || rpe.getResponse() != null) {
                closeBody(response);
            }
            result.completeExceptionally(t);
            return;
        }
        if (!result.complete(value)) {
            // The result was cancelled while the response was processed, so the caller never receives the value
            closeBody(response);
        }
    }

    private static ProcessingException toProcessingException(final Throwable error) {
        Throwable cause = error;
        if (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        cause = readTimeoutCause(cause);
        return LogMessages.LOGGER.unableToInvokeRequest(cause, cause.getLocalizedMessage());
    }

    private static void closeBody(final HttpResponse<InputStream> response) {
        try {
            response.body().close();
        } catch (IOException e) {
            LogMessages.LOGGER.debug("Failed to close the response body", e);
        }
    }

    // The provider finds the SSLContext with the scheme, host and port of the request URI
    private static URI target(final URI uri) {
        if (uri.getPort() < 0) {
            return URI.create(String.format("%s://%s", uri.getScheme(), uri.getHost()));
        }
        return URI.create(String.format("%s://%s:%d", uri.getScheme(), uri.getHost(), uri.getPort()));
    }

    private static HttpClient.Version resolveVersion(final ClientBuilderConfiguration configuration) {
        String versionValue = null;
        if (configuration.configuration().hasProperty(HttpClientConfigurationOptions.HTTP_VERSION)) {
            final Object value = configuration.configuration().getProperty(HttpClientConfigurationOptions.HTTP_VERSION);
            if (value instanceof HttpClient.Version) {
                return (HttpClient.Version) value;
            } else if (value != null) {
                versionValue = String.valueOf(value);
            }
        } else {
            versionValue = ConfigurationFactory.getInstance().getConfiguration()
                    .getOptionalValue(HttpClientConfigurationOptions.HTTP_VERSION, String.class)
                    .orElse(null);
        }

        if (versionValue != null) {
            try {
                return HttpClient.Version.valueOf(versionValue.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignore) {
                LogMessages.LOGGER.invalidVersion(versionValue);
            }
        }
        return null;
    }

    private static class ClientEntityOutputStream extends EntityOutputStream {

        /**
         * Returns a publisher for the entity which the {@link HttpClient} can subscribe to more than once, so a
         * redirect can send the entity again. If the entity was written to a file, the file is not deleted when it
         * is read. Use {@link #deleteFile()} once the request has completed.
         *
         * @param chunked {@code true} if the request uses chunked transfer encoding
         *
         * @return the publisher for the entity
         *
         * @throws IOException if the file of the entity cannot be found
         */
        HttpRequest.BodyPublisher toPublisher(final boolean chunked) throws IOException {
            if (!isClosed()) {
                throw Messages.MESSAGES.streamNotClosed(this);
            }
            checkExported(Messages.MESSAGES.alreadyExported());
            contentLock.lock();
            try {
                final Path file = getFile();
                final HttpRequest.BodyPublisher publisher = file == null
                        ? HttpRequest.BodyPublishers.ofByteArray(getAndClearMemory())
                        : HttpRequest.BodyPublishers.ofFile(file);
                // A chunked request has no Content-Length, so the length must be -1. The
                // HttpRequest.BodyPublishers.fromPublisher() does not allow a length of -1.
                return chunked ? new DelegateBodyPublisher(publisher, -1) : publisher;
            } finally {
                contentLock.unlock();
            }
        }

        /**
         * Deletes the file the entity was written to, if any.
         */
        void deleteFile() {
            contentLock.lock();
            try {
                final Path file = getFile();
                if (file != null) {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException e) {
                        // On some platforms, such as Windows, a file which is still open cannot be deleted
                        LogMessages.LOGGER.debugf(e, "Failed to delete the request entity file %s", file);
                    }
                }
            } finally {
                contentLock.unlock();
            }
        }
    }

    private static class DelegateBodyPublisher implements HttpRequest.BodyPublisher {
        private final HttpRequest.BodyPublisher delegate;
        private final long len;

        private DelegateBodyPublisher(final HttpRequest.BodyPublisher delegate, final long len) {
            this.delegate = delegate;
            this.len = len;
        }

        @Override
        public long contentLength() {
            return len;
        }

        @Override
        public void subscribe(final Flow.Subscriber<? super ByteBuffer> subscriber) {
            delegate.subscribe(subscriber);
        }
    }

    /**
     * A request and its entity. The entity is {@code null} if the request has no entity.
     */
    private record PreparedRequest(HttpRequest request, ClientEntityOutputStream entity) {

        /**
         * Deletes the file of the entity, if any. Invoke once the request has completed, including all redirects, or
         * has failed.
         */
        void cleanup() {
            if (entity != null) {
                entity.deleteFile();
            }
        }
    }
}
