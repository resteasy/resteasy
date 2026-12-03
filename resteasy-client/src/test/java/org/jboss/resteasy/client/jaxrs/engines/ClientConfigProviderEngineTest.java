/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.client.jaxrs.engines;

import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLContext;

import jakarta.ws.rs.core.Configuration;

import org.jboss.resteasy.client.jaxrs.api.ClientBuilderConfiguration;
import org.jboss.resteasy.client.jaxrs.spi.ClientConfigProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests which {@link HttpClient} the {@link JavaClientHttpEngine} uses when a {@link ClientConfigProvider} supplies
 * the {@link SSLContext}.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
class ClientConfigProviderEngineTest {
    private final AtomicInteger createdClients = new AtomicInteger();
    private final AtomicInteger providerCalls = new AtomicInteger();
    private HttpClient defaultClient;
    private JavaClientHttpEngine engine;

    @BeforeEach
    void createEngine() throws Exception {
        final SSLContext firstContext = SSLContext.getInstance("TLS");
        firstContext.init(null, null, null);
        final SSLContext secondContext = SSLContext.getInstance("TLS");
        secondContext.init(null, null, null);
        final ClientConfigProvider provider = new TestClientConfigProvider(Map.of(
                "first.example", firstContext,
                "second.example", secondContext));
        defaultClient = HttpClient.newHttpClient();
        engine = new JavaClientHttpEngine(defaultClient, configuration(), provider, (sslContext) -> {
            createdClients.incrementAndGet();
            return HttpClient.newBuilder().sslContext(sslContext).build();
        });
    }

    @AfterEach
    void closeEngine() {
        engine.close();
    }

    /**
     * Checks that requests whose targets have the same {@link SSLContext} use the same client.
     */
    @Test
    void sameSslContextSharesClient() {
        final HttpClient client = engine.httpClient(URI.create("https://first.example/a"));
        Assertions.assertSame(client, engine.httpClient(URI.create("https://first.example:443/b")));
    }

    /**
     * Checks that requests whose targets have the same {@link SSLContext} create only one client.
     */
    @Test
    void sameSslContextCreatesOneClient() {
        engine.httpClient(URI.create("https://first.example/a"));
        engine.httpClient(URI.create("https://first.example:443/b"));
        Assertions.assertEquals(1, createdClients.get());
    }

    /**
     * Checks that a different {@link SSLContext} uses a different client.
     */
    @Test
    void differentSslContextUsesDifferentClient() {
        Assertions.assertNotSame(engine.httpClient(URI.create("https://first.example/")),
                engine.httpClient(URI.create("https://second.example/")));
    }

    /**
     * Checks that an {@code http} request uses the default client.
     */
    @Test
    void httpRequestUsesDefaultClient() {
        Assertions.assertSame(defaultClient, engine.httpClient(URI.create("http://first.example/")));
    }

    /**
     * Checks that an {@code http} request does not ask the provider for an {@link SSLContext}.
     */
    @Test
    void httpRequestDoesNotAskProvider() {
        engine.httpClient(URI.create("http://first.example/"));
        Assertions.assertEquals(0, providerCalls.get());
    }

    /**
     * Checks that an {@code https} request uses the default client when the provider returns no {@link SSLContext}
     * for the target.
     */
    @Test
    void noSslContextUsesDefaultClient() {
        Assertions.assertSame(defaultClient, engine.httpClient(URI.create("https://unknown.example/")));
    }

    /**
     * Checks that an {@code https} request creates no client when the provider returns no {@link SSLContext} for the
     * target.
     */
    @Test
    void noSslContextCreatesNoClient() {
        engine.httpClient(URI.create("https://unknown.example/"));
        Assertions.assertEquals(0, createdClients.get());
    }

    /**
     * Checks that closing the engine shuts down a client created for an {@link SSLContext} from the provider.
     */
    @Test
    void closeShutsDownSslContextClient() throws Exception {
        final HttpClient client = engine.httpClient(URI.create("https://first.example/"));
        engine.close();
        Assertions.assertTrue(client.awaitTermination(Duration.ofSeconds(5)),
                "The client for the SSLContext was not shut down when the engine was closed");
    }

    /**
     * Returns a configuration which only provides an empty {@link Configuration}. Any other method throws an
     * {@link UnsupportedOperationException}, as choosing the client must not depend on it.
     */
    private static ClientBuilderConfiguration configuration() {
        final Configuration configuration = (Configuration) Proxy.newProxyInstance(
                Configuration.class.getClassLoader(), new Class<?>[] { Configuration.class },
                (proxy, method, args) -> {
                    if ("hasProperty".equals(method.getName())) {
                        return false;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        return (ClientBuilderConfiguration) Proxy.newProxyInstance(ClientBuilderConfiguration.class.getClassLoader(),
                new Class<?>[] { ClientBuilderConfiguration.class }, (proxy, method, args) -> {
                    if ("configuration".equals(method.getName())) {
                        return configuration;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private class TestClientConfigProvider implements ClientConfigProvider {
        private final Map<String, SSLContext> contexts;

        private TestClientConfigProvider(final Map<String, SSLContext> contexts) {
            this.contexts = contexts;
        }

        @Override
        public String getUsername(final URI uri) {
            return null;
        }

        @Override
        public String getPassword(final URI uri) {
            return null;
        }

        @Override
        public String getBearerToken(final URI uri) {
            return null;
        }

        @Override
        public SSLContext getSSLContext(final URI uri) {
            providerCalls.incrementAndGet();
            return contexts.get(uri.getHost());
        }
    }
}
