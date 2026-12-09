/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.context;

import java.net.URI;
import java.net.URISyntaxException;

import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.resteasy.test.cdi.context.resources.ClientProviderResource;
import org.jboss.resteasy.test.cdi.context.resources.NotABeanClientFilter;
import org.jboss.resteasy.test.cdi.context.resources.ServerClientFilter;
import org.jboss.resteasy.utils.TestApplication;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.wildfly.arquillian.junit.annotations.RequiresModule;

/**
 * Tests provider classes registered on a client created in a deployment with CDI.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 */
@ArquillianTest
@RequiresModule(value = "org.jboss.resteasy.resteasy-cdi", minVersion = "8.0.0.Alpha2")
public class CdiClientProviderTest {

    @ArquillianResource
    private URI baseUri;

    @Deployment
    public static WebArchive deployment() {
        return ShrinkWrap.create(WebArchive.class, CdiClientProviderTest.class.getSimpleName() + ".war")
                .addClasses(TestApplication.class,
                        TestUtil.class,
                        ClientProviderResource.class,
                        NotABeanClientFilter.class,
                        ServerClientFilter.class);
    }

    /**
     * A {@code @Dependent} client filter discovered by the deployment is owned by the deployment. Closing a client
     * created during a request does not destroy it, and the next client uses the same instance.
     */
    @Test
    public void serverClientFilterSurvivesClientClose() throws Exception {
        try (Client client = ClientBuilder.newClient()) {
            final String id = serverFilter(client);
            Assertions.assertNotNull(id);
            Assertions.assertFalse(ServerClientFilter.isDestroyed(id));
            Assertions.assertEquals(id, serverFilter(client));
        }
    }

    /**
     * A provider class which is not a CDI bean is created by RESTEasy.
     */
    @Test
    public void notABeanProviderCreated() throws Exception {
        try (Client client = ClientBuilder.newClient().register(NotABeanClientFilter.class)) {
            Assertions.assertEquals("created", header(client, "Not-A-Bean"));
        }
    }

    private String header(final Client client, final String name) throws URISyntaxException {
        return client.target(TestUtil.generateUri(baseUri, "client-provider/header/" + name))
                .request()
                .get(String.class);
    }

    private String serverFilter(final Client client) throws URISyntaxException {
        return client.target(TestUtil.generateUri(baseUri, "client-provider/server-filter"))
                .request()
                .get(String.class);
    }
}
