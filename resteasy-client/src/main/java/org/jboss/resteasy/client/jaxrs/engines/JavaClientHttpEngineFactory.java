/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.client.jaxrs.engines;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.CookieStore;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

import org.jboss.resteasy.client.jaxrs.ClientHttpEngine;
import org.jboss.resteasy.client.jaxrs.api.ClientBuilderConfiguration;
import org.jboss.resteasy.client.jaxrs.engine.ClientHttpEngineFactory;
import org.jboss.resteasy.client.jaxrs.i18n.LogMessages;
import org.jboss.resteasy.client.jaxrs.spi.ClientConfigProvider;
import org.jboss.resteasy.spi.PriorityServiceLoader;

/**
 * Creates HTTP client engines backed by the JDK's {@link HttpClient}.
 * <p>
 * The client builder uses this factory when no other {@link ClientHttpEngineFactory} is found. Without a
 * {@link ClientConfigProvider}, each engine uses one {@code HttpClient} for every request, so connections are pooled
 * between requests.
 * </p>
 * <p>
 * If no {@link SSLContext} is configured on the builder and a {@code ClientConfigProvider} is found, the engine asks
 * the provider for the {@link SSLContext} of each HTTPS request. Each {@code SSLContext} has its own
 * {@code HttpClient}, and a redirect to another host uses the {@code SSLContext} of the original request.
 * </p>
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 * @since 8.0
 */
public class JavaClientHttpEngineFactory implements ClientHttpEngineFactory {

    @Override
    public ClientHttpEngine httpClientEngine(final ClientBuilderConfiguration configuration) {
        return ClientHttpEngineFactory.super.httpClientEngine(configuration);
    }

    @Override
    public AsyncClientHttpEngine asyncHttpClientEngine(final ClientBuilderConfiguration configuration) {
        // An SSLContext configured on the builder, including one created from a key or trust store, takes precedence
        // over the ClientConfigProvider
        final ClientConfigProvider configProvider = configuration.sslContext() == null ? findClientConfigProvider() : null;
        // The SSL parameters apply to every client, including those created for an SSLContext from the provider
        final SSLParameters sslParameters = sslParameters(configuration);
        final HttpClient client = createHttpClient(configuration, configuration.sslContext(), sslParameters);
        if (configProvider == null) {
            return new JavaClientHttpEngine(client, configuration);
        }
        return new JavaClientHttpEngine(client, configuration, configProvider,
                sslContext -> createHttpClient(configuration, sslContext, sslParameters));
    }

    private HttpClient createHttpClient(final ClientBuilderConfiguration configuration,
            final SSLContext sslContext,
            final SSLParameters sslParameters) {
        final HttpClient.Builder clientBuilder = HttpClient.newBuilder()
                // Use NORMAL to follow redirects while preventing HTTPS -> HTTP downgrades
                .followRedirects(configuration.isFollowRedirects() ? HttpClient.Redirect.NORMAL : HttpClient.Redirect.NEVER);

        // The client executor is not used by the HttpClient. The HttpClient runs its I/O on its executor, and a
        // synchronous send() waits on that I/O. If both use one bounded executor, such as a ManagedExecutorService,
        // synchronous requests made from its threads could block every thread and leave none for the I/O. The engine
        // uses the client executor to process asynchronous responses.

        final long connectionTimeout = configuration.connectionTimeout(TimeUnit.MILLISECONDS);
        if (connectionTimeout > 0L) {
            clientBuilder.connectTimeout(Duration.ofMillis(connectionTimeout));
        }
        final String proxyHostname = configuration.defaultProxyHostname();
        if (proxyHostname != null) {
            final int port = configuration.defaultProxyPort() < 0 ? 80 : configuration.defaultProxyPort();
            final ProxySelector proxySelector = ProxySelector.of(
                    InetSocketAddress.createUnresolved(configuration.defaultProxyHostname(), port));
            clientBuilder.proxy(proxySelector);
        }

        if (configuration.isCookieManagementEnabled()) {
            // Each client has its own cookie store. With a ClientConfigProvider, a client belongs to one SSLContext,
            // which represents one identity, so a cookie received for one identity is not sent for another.
            clientBuilder.cookieHandler(new CookieManager(new NameValueCookieStore(new CookieManager().getCookieStore()),
                    CookiePolicy.ACCEPT_ORIGINAL_SERVER));
        }

        final HostnameVerifier hostnameVerifier = configuration.hostnameVerifier().orElse(null);
        if (hostnameVerifier != null) {
            if (sslParameters != null) {
                clientBuilder.sslParameters(sslParameters);
            }
            clientBuilder.sslContext(new HostnameVerifyingSSLContext(
                    sslContext == null ? defaultSslContext() : sslContext, hostnameVerifier));
        } else if (sslContext != null) {
            if (sslParameters != null) {
                clientBuilder.sslParameters(sslParameters);
            }
            clientBuilder.sslContext(sslContext);
        } else if (sslParameters != null) {
            clientBuilder.sslParameters(sslParameters);
        }
        return clientBuilder.build();
    }

    private static SSLParameters sslParameters(final ClientBuilderConfiguration configuration) {
        if (configuration.sniHostNames().isEmpty()) {
            return null;
        }
        final SSLParameters sslParameters = new SSLParameters();
        sslParameters.setServerNames(configuration.sniHostNames()
                .stream()
                .map(SNIHostName::new)
                .collect(Collectors.toList()));
        return sslParameters;
    }

    private static SSLContext defaultSslContext() {
        try {
            return SSLContext.getDefault();
        } catch (NoSuchAlgorithmException e) {
            throw LogMessages.LOGGER.defaultSslContextUnavailable(e);
        }
    }

    private static ClientConfigProvider findClientConfigProvider() {
        return PriorityServiceLoader.load(ClientConfigProvider.class, getClassLoader()).first()
                .orElse(null);
    }

    private static ClassLoader getClassLoader() {
        ClassLoader result = Thread.currentThread().getContextClassLoader();
        if (result == null) {
            result = ClientConfigProvider.class.getClassLoader();
        }
        return result;
    }

    /**
     * A cookie store whose cookies are sent in the {@code name=value} form of RFC 6265.
     * <p>
     * The {@link CookieManager} writes a cookie it considers a version 1 cookie in the form of RFC 2965, with
     * {@code $Version}, {@code $Path} and {@code $Domain} attributes. It considers a cookie version 1 if its
     * {@code Set-Cookie} header has a {@code Version} attribute, or a {@code Max-Age} attribute and no {@code Expires}
     * attribute. Every read from this store returns copies of the cookies with version 0, so the manager writes only the
     * name and the value.
     * </p>
     * <p>
     * The cookies in the store keep the version the manager gave them, because the version selects how the store
     * matches a cookie to a host. With version 0, a cookie without a {@code Domain} attribute is not matched to a host
     * name without a dot, such as {@code localhost}.
     * </p>
     */
    private static final class NameValueCookieStore implements CookieStore {
        private final CookieStore delegate;

        private NameValueCookieStore(final CookieStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public void add(final URI uri, final HttpCookie cookie) {
            delegate.add(uri, cookie);
        }

        @Override
        public List<HttpCookie> get(final URI uri) {
            return delegate.get(uri).stream()
                    .map(NameValueCookieStore::nameValueCookie)
                    .collect(Collectors.toList());
        }

        @Override
        public List<HttpCookie> getCookies() {
            return delegate.getCookies().stream()
                    .map(NameValueCookieStore::nameValueCookie)
                    .collect(Collectors.toList());
        }

        @Override
        public List<URI> getURIs() {
            return delegate.getURIs();
        }

        @Override
        public boolean remove(final URI uri, final HttpCookie cookie) {
            return delegate.remove(uri, cookie);
        }

        @Override
        public boolean removeAll() {
            return delegate.removeAll();
        }

        private static HttpCookie nameValueCookie(final HttpCookie cookie) {
            final HttpCookie copy = (HttpCookie) cookie.clone();
            copy.setVersion(0);
            return copy;
        }
    }
}
