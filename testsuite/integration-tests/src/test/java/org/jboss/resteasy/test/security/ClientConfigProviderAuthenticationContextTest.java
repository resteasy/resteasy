package org.jboss.resteasy.test.security;

import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

import javax.security.auth.x500.X500Principal;

import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.Response;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.as.arquillian.api.ServerSetup;
import org.jboss.as.arquillian.container.ManagementClient;
import org.jboss.as.arquillian.setup.SnapshotServerSetupTask;
import org.jboss.as.controller.client.helpers.Operations;
import org.jboss.as.controller.client.helpers.Operations.CompositeOperationBuilder;
import org.jboss.dmr.ModelNode;
import org.jboss.resteasy.test.security.resource.ClientCertificateResource;
import org.jboss.resteasy.test.security.resource.ClientConfigProviderAuthenticationResource;
import org.jboss.resteasy.test.security.resource.CookieResource;
import org.jboss.resteasy.utils.TestApplication;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.wildfly.arquillian.junit.annotations.RequiresModule;
import org.wildfly.security.x500.cert.SelfSignedX509CertificateAndSigningKey;

/**
 * Tests that the Elytron {@code ClientConfigProvider} supplies the client certificate of the
 * {@link org.wildfly.security.auth.client.AuthenticationContext} that is active when a request is sent.
 * <p>
 * The HTTPS listener requires a client certificate and the {@link ClientCertificateResource} returns the subject it
 * received. The deployment imports the Elytron RESTEasy client module, which WildFly does not add to deployments.
 * </p>
 * <p>
 * The certificates are generated when the test class is loaded.
 * </p>
 */
@ArquillianTest
@RunAsClient
@ServerSetup(ClientConfigProviderAuthenticationContextTest.ClientAuthenticationSetupTask.class)
public class ClientConfigProviderAuthenticationContextTest extends SslTestBase {
    private static final Path WORK_DIR = Path.of("target", ClientConfigProviderAuthenticationContextTest.class.getSimpleName());
    private static final Path SERVER_KEYSTORE = WORK_DIR.resolve("server.keystore");
    private static final Path SERVER_TRUSTSTORE = WORK_DIR.resolve("server.truststore");
    private static final Path CLIENT_TRUSTSTORE = WORK_DIR.resolve("client.truststore");
    private static final String[] CLIENT_IDS = { "a", "b" };

    public static class ClientAuthenticationSetupTask extends SnapshotServerSetupTask {
        @Override
        protected void doSetup(final ManagementClient client, final String containerId) throws Exception {
            secureServer(client.getControllerClient(), SERVER_KEYSTORE.toString());

            final CompositeOperationBuilder builder = CompositeOperationBuilder.create();
            final ModelNode password = new ModelNode();
            password.get("clear-text").set(PASSWORD);

            final ModelNode tsAddress = Operations.createAddress("subsystem", "elytron", "key-store", "clientAuthTS");
            final ModelNode addTrustStore = Operations.createAddOperation(tsAddress);
            addTrustStore.get("path").set(SERVER_TRUSTSTORE.toAbsolutePath().toString());
            addTrustStore.get("type").set("JKS");
            addTrustStore.get("credential-reference").set(password);
            builder.addStep(addTrustStore);

            final ModelNode tmAddress = Operations.createAddress("subsystem", "elytron", "trust-manager", "clientAuthTM");
            final ModelNode addTrustManager = Operations.createAddOperation(tmAddress);
            addTrustManager.get("key-store").set("clientAuthTS");
            builder.addStep(addTrustManager);

            final ModelNode sscAddress = Operations.createAddress("subsystem", "elytron", "server-ssl-context",
                    "applicationSSC");
            builder.addStep(Operations.createWriteAttributeOperation(sscAddress, "trust-manager", "clientAuthTM"));
            builder.addStep(Operations.createWriteAttributeOperation(sscAddress, "need-client-auth", true));

            final ModelNode result = client.getControllerClient().execute(builder.build());
            if (!Operations.isSuccessfulOutcome(result)) {
                Assertions.fail("Failed to require client authentication: "
                        + Operations.getFailureDescription(result).asString());
            }
        }
    }

    @ArquillianResource
    private URI baseUri;

    @Deployment(testable = false)
    public static WebArchive deployment() throws Exception {
        createKeyStores();
        final WebArchive war = ShrinkWrap
                .create(WebArchive.class, ClientConfigProviderAuthenticationContextTest.class.getSimpleName() + ".war")
                .addClasses(TestApplication.class, ClientCertificateResource.class,
                        ClientConfigProviderAuthenticationResource.class, CookieResource.class)
                .addAsResource(CLIENT_TRUSTSTORE.toFile(), "client.truststore")
                .addAsManifestResource(new StringAsset("Manifest-Version: 1.0\n"
                        + "Dependencies: org.wildfly.security.jakarta.client.resteasy services, org.wildfly.security.elytron\n"),
                        "MANIFEST.MF");
        for (String id : CLIENT_IDS) {
            war.addAsResource(clientKeyStore(id).toFile(), "client-" + id + ".keystore");
        }
        return war;
    }

    /**
     * A request does not reuse a connection opened with the client certificate of a different
     * {@code AuthenticationContext}.
     */
    @Test
    public void identityNotSharedAcrossRequests() throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, "client/sequence")).request().get()) {
            final String body = response.readEntity(String.class);
            Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus(), body);
            Assertions.assertEquals("CN=client-a|CN=client-b", body);
        }
    }

    /**
     * A cookie received with the client certificate of one {@code AuthenticationContext} is not sent with a request of
     * the same client that uses the client certificate of a different {@code AuthenticationContext}.
     */
    @Test
    @RequiresModule(value = "org.jboss.resteasy.resteasy-client", minVersion = "8.0.0.Alpha2")
    public void cookiesNotSharedAcrossIdentities() throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, "client/cookie")).request().get()) {
            final String body = response.readEntity(String.class);
            Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus(), body);
            Assertions.assertEquals("none", body);
        }
    }

    /**
     * A cookie received with the client certificate of one {@code AuthenticationContext} is sent with a later request
     * of the same client in the same {@code AuthenticationContext}.
     */
    @Test
    public void cookiesSentForSameIdentity() throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, "client/cookie"))
                        .queryParam("as", "a")
                        .request()
                        .get()) {
            final String body = response.readEntity(String.class);
            Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus(), body);
            Assertions.assertEquals("1", body);
        }
    }

    private static void createKeyStores() throws Exception {
        Files.createDirectories(WORK_DIR);

        final KeyStore serverKeyStore = createKeyStore();
        final KeyStore clientTrustStore = createKeyStore();
        addCertificate("localhost", serverKeyStore, clientTrustStore);
        store(serverKeyStore, SERVER_KEYSTORE);
        store(clientTrustStore, CLIENT_TRUSTSTORE);

        final KeyStore serverTrustStore = createKeyStore();
        for (String id : CLIENT_IDS) {
            final KeyStore clientKeyStore = createKeyStore();
            addCertificate("client-" + id, clientKeyStore, serverTrustStore);
            store(clientKeyStore, clientKeyStore(id));
        }
        store(serverTrustStore, SERVER_TRUSTSTORE);
    }

    private static void addCertificate(final String commonName, final KeyStore keyStore, final KeyStore trustStore)
            throws Exception {
        final SelfSignedX509CertificateAndSigningKey certificateAndKey = SelfSignedX509CertificateAndSigningKey.builder()
                .setKeyAlgorithmName("RSA")
                .setSignatureAlgorithmName("SHA256withRSA")
                .setDn(new X500Principal("CN=" + commonName))
                .setKeySize(2048)
                .build();
        final X509Certificate certificate = certificateAndKey.getSelfSignedCertificate();
        keyStore.setKeyEntry(commonName, certificateAndKey.getSigningKey(), PASSWORD.toCharArray(),
                new X509Certificate[] { certificate });
        trustStore.setCertificateEntry(commonName, certificate);
    }

    private static KeyStore createKeyStore() throws Exception {
        final KeyStore keyStore = KeyStore.getInstance("JKS");
        keyStore.load(null, null);
        return keyStore;
    }

    private static void store(final KeyStore keyStore, final Path file) throws Exception {
        try (OutputStream out = Files.newOutputStream(file)) {
            keyStore.store(out, PASSWORD.toCharArray());
        }
    }

    private static Path clientKeyStore(final String id) {
        return WORK_DIR.resolve("client-" + id + ".keystore");
    }
}
