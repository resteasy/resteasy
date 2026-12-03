package org.jboss.resteasy.test.security.resource;

import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.security.KeyStore;
import java.security.PrivilegedExceptionAction;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;

import org.jboss.resteasy.client.jaxrs.ResteasyClientBuilder;
import org.wildfly.security.auth.client.AuthenticationContext;
import org.wildfly.security.auth.client.MatchRule;

/**
 * Sends HTTPS requests to the {@link ClientCertificateResource} and the {@link CookieResource} from inside an Elytron
 * {@link AuthenticationContext}, and returns what the server received.
 * <p>
 * The client is created without an {@link SSLContext}, so the Elytron {@code ClientConfigProvider} supplies the
 * {@code SSLContext} of the {@link AuthenticationContext} that is active when the request is sent.
 * </p>
 */
@Path("/client")
@RequestScoped
public class ClientConfigProviderAuthenticationResource {
    private static final char[] PASSWORD = "123456".toCharArray();
    // Elytron returns the SSLContext instance from the factory, so each identity uses one instance
    private static final Map<String, SSLContext> SSL_CONTEXTS = new ConcurrentHashMap<>();

    @Inject
    private UriInfo uriInfo;

    @Inject
    private Client client;

    /**
     * Sends a request as {@code client-a}, then one as {@code client-b}, to the same host with the same client.
     */
    @GET
    @Path("sequence")
    public Response sequence() {
        try {
            return Response.ok(send(client, "a", "certificate") + "|" + send(client, "b", "certificate")).build();
        } catch (Exception e) {
            return error(e);
        }
    }

    /**
     * Receives a cookie as {@code client-a}, then sends a second request with the same client as the given identity.
     * Returns the value of the cookie the server received with the second request, or {@code none}.
     *
     * @param id the identity of the second request, {@code b} if not set
     */
    @GET
    @Path("cookie")
    public Response cookie(@QueryParam("as") @DefaultValue("b") final String id) {
        try (Client cookieClient = ((ResteasyClientBuilder) ClientBuilder.newBuilder())
                .enableCookieManagement()
                .build()) {
            send(cookieClient, "a", "cookie/set");
            return Response.ok(send(cookieClient, id, "cookie/echo")).build();
        } catch (Exception e) {
            return error(e);
        }
    }

    private String send(final Client requestClient, final String id, final String path) throws Exception {
        final SSLContext sslContext = SSL_CONTEXTS.computeIfAbsent(id,
                ClientConfigProviderAuthenticationResource::createSslContext);
        final AuthenticationContext context = AuthenticationContext.empty()
                .withSsl(MatchRule.ALL, () -> sslContext);
        final URI uri = UriBuilder.fromUri(uriInfo.getBaseUri())
                .scheme("https")
                .host("localhost")
                .port(8443)
                .path(path)
                .build();
        return context.run((PrivilegedExceptionAction<String>) () -> requestClient.target(uri)
                .request()
                .get(String.class));
    }

    private static SSLContext createSslContext(final String id) {
        try {
            final KeyStore keyStore = load("client-" + id + ".keystore");
            final KeyManagerFactory keyManagerFactory = KeyManagerFactory
                    .getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keyManagerFactory.init(keyStore, PASSWORD);
            final TrustManagerFactory trustManagerFactory = TrustManagerFactory
                    .getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagerFactory.init(load("client.truststore"));
            final SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(keyManagerFactory.getKeyManagers(), trustManagerFactory.getTrustManagers(), null);
            return sslContext;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create the SSLContext for client-" + id, e);
        }
    }

    private static KeyStore load(final String name) throws Exception {
        final KeyStore keyStore = KeyStore.getInstance("JKS");
        try (InputStream in = ClientConfigProviderAuthenticationResource.class.getClassLoader()
                .getResourceAsStream(name)) {
            keyStore.load(in, PASSWORD);
        }
        return keyStore;
    }

    private static Response error(final Exception e) {
        final StringWriter writer = new StringWriter();
        e.printStackTrace(new PrintWriter(writer));
        return Response.serverError().entity(writer.toString()).build();
    }
}
