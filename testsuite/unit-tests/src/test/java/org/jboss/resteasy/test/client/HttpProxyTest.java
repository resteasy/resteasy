package org.jboss.resteasy.test.client;

import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.Response;

import org.apache.http.HttpHost;
import org.jboss.resteasy.client.jaxrs.ResteasyClient;
import org.jboss.resteasy.client.jaxrs.ResteasyClientBuilder;
import org.jboss.resteasy.client.jaxrs.ResteasyWebTarget;
import org.jboss.resteasy.client.jaxrs.engines.ApacheHttpClient43Engine;
import org.jboss.resteasy.test.common.RequestTarget;
import org.jboss.resteasy.test.common.RequiresHttpServer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * @tpSubChapter Resteasy-client
 * @tpChapter HTTP proxy setup
 * @tpSince RESTEasy 3.8.0
 */
@Isolated
@RequiresHttpServer
public class HttpProxyTest {

    @Test
    public void testSystemProxySelectorOptIn(@RequestTarget final ResteasyWebTarget target) {
        final URI uri = target.getUri();
        final AtomicBoolean selected = new AtomicBoolean();
        final ProxySelector original = ProxySelector.getDefault();
        ProxySelector.setDefault(new ProxySelector() {
            @Override
            public List<Proxy> select(final URI requestUri) {
                // The JDK can also query the selector for socket:// URIs when connecting.
                if (uri.getScheme().equals(requestUri.getScheme()) && uri.getHost().equals(requestUri.getHost())
                        && uri.getPort() == requestUri.getPort()) {
                    selected.set(true);
                }
                return List.of(Proxy.NO_PROXY);
            }

            @Override
            public void connectFailed(final URI uri, final SocketAddress address, final IOException exception) {
            }
        });
        try {
            final ResteasyClientBuilder builder = (ResteasyClientBuilder) ClientBuilder.newBuilder();
            assertSelectorUsage(builder, uri, selected, false);
            builder.property(ResteasyClientBuilder.PROPERTY_USE_SYSTEM_PROPERTIES, true);
            assertSelectorUsage(builder, uri, selected, true);
            builder.property(ResteasyClientBuilder.PROPERTY_USE_SYSTEM_PROPERTIES, "TrUe");
            assertSelectorUsage(builder, uri, selected, true);
            builder.property(ResteasyClientBuilder.PROPERTY_USE_SYSTEM_PROPERTIES, false);
            assertSelectorUsage(builder, uri, selected, false);
            builder.property(ResteasyClientBuilder.PROPERTY_USE_SYSTEM_PROPERTIES, true);
            assertSelectorUsage(builder, uri, selected, true);
            builder.property(ResteasyClientBuilder.PROPERTY_USE_SYSTEM_PROPERTIES, null);
            assertSelectorUsage(builder, uri, selected, false);
        } finally {
            ProxySelector.setDefault(original);
        }
    }

    private static void assertSelectorUsage(final ResteasyClientBuilder builder, final URI target,
            final AtomicBoolean selected, final boolean expected) {
        selected.set(false);
        try (ResteasyClient client = builder.build(); Response response = client.target(target).request().get()) {
            Assertions.assertEquals(200, response.getStatus());
            Assertions.assertEquals(expected, selected.get(), "JVM proxy selector usage");
        }
    }

    @Test
    public void testHttpProxyHostSetup() {
        final String testProxyHost = "myproxy.com";
        ResteasyClientBuilder clientBuilder = (ResteasyClientBuilder) ClientBuilder.newBuilder()
                .property(ResteasyClientBuilder.PROPERTY_PROXY_HOST, testProxyHost);
        ResteasyClient client = clientBuilder.build();
        ApacheHttpClient43Engine engine = (ApacheHttpClient43Engine) client.httpEngine();
        HttpHost proxy = engine.getDefaultProxy();

        Assertions.assertEquals(testProxyHost, proxy.getHostName());
        // since port was not set, it must be -1
        Assertions.assertEquals(-1, proxy.getPort());
        // since scheme was not set, it must be http
        Assertions.assertEquals("http", proxy.getSchemeName());
        client.close();
    }

    @Test
    public void testHttpProxyHostPortSchemeSetup() {
        final String testProxyHost = "myproxy.com";
        final String testProxyPort = "8080";
        final String testProxyScheme = "https";
        ResteasyClientBuilder clientBuilder = (ResteasyClientBuilder) ClientBuilder.newBuilder()
                .property(ResteasyClientBuilder.PROPERTY_PROXY_HOST, testProxyHost)
                .property(ResteasyClientBuilder.PROPERTY_PROXY_PORT, testProxyPort)
                .property(ResteasyClientBuilder.PROPERTY_PROXY_SCHEME, testProxyScheme);
        ResteasyClient client = clientBuilder.build();
        ApacheHttpClient43Engine engine = (ApacheHttpClient43Engine) client.httpEngine();
        HttpHost proxy = engine.getDefaultProxy();

        Assertions.assertEquals(testProxyHost, proxy.getHostName());
        Assertions.assertEquals(Integer.parseInt(testProxyPort), proxy.getPort());
        Assertions.assertEquals(testProxyScheme, proxy.getSchemeName());
        client.close();

        //modify and re-use builder...
        clientBuilder.property(ResteasyClientBuilder.PROPERTY_PROXY_PORT, Integer.parseInt(testProxyPort) + 10)
                .property(ResteasyClientBuilder.PROPERTY_PROXY_SCHEME, "http");
        client = clientBuilder.build();
        engine = (ApacheHttpClient43Engine) client.httpEngine();
        proxy = engine.getDefaultProxy();

        Assertions.assertEquals(testProxyHost, proxy.getHostName());
        Assertions.assertEquals(8090, proxy.getPort());
        Assertions.assertEquals("http", proxy.getSchemeName());
        client.close();
    }

    @Test
    public void testHttpProxyOverride() {
        ResteasyClientBuilder clientBuilder = (ResteasyClientBuilder) ClientBuilder.newBuilder()
                .property(ResteasyClientBuilder.PROPERTY_PROXY_HOST, "myproxy.com")
                .property(ResteasyClientBuilder.PROPERTY_PROXY_PORT, "8080")
                .property(ResteasyClientBuilder.PROPERTY_PROXY_SCHEME, "https");
        clientBuilder.defaultProxy("myoverrideproxy.com");
        ResteasyClient client = clientBuilder.build();
        ApacheHttpClient43Engine engine = (ApacheHttpClient43Engine) client.httpEngine();
        HttpHost proxy = engine.getDefaultProxy();

        Assertions.assertEquals("myoverrideproxy.com", proxy.getHostName());
        Assertions.assertEquals(-1, proxy.getPort());
        Assertions.assertEquals("http", proxy.getSchemeName());
        client.close();

        //modify and re-use builder...
        clientBuilder.defaultProxy(null);
        client = clientBuilder.build();
        engine = (ApacheHttpClient43Engine) client.httpEngine();
        proxy = engine.getDefaultProxy();

        Assertions.assertEquals("myproxy.com", proxy.getHostName());
        Assertions.assertEquals(8080, proxy.getPort());
        Assertions.assertEquals("https", proxy.getSchemeName());
        client.close();

        //modify and re-use builder...
        clientBuilder.property(ResteasyClientBuilder.PROPERTY_PROXY_HOST, null)
                .property(ResteasyClientBuilder.PROPERTY_PROXY_PORT, null)
                .property(ResteasyClientBuilder.PROPERTY_PROXY_SCHEME, null);
        client = clientBuilder.build();
        engine = (ApacheHttpClient43Engine) client.httpEngine();
        proxy = engine.getDefaultProxy();

        Assertions.assertNull(proxy);
        client.close();
    }
}
