/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.fallback;

import java.net.URI;

import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.Response;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.resteasy.test.cdi.fallback.resource.ClientBeanResource;
import org.jboss.resteasy.test.cdi.fallback.resource.ClientProducer;
import org.jboss.resteasy.utils.TestApplication;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a {@code @Default} {@link Client} bean of the application replaces the one RESTEasy provides.
 *
 * @since 8.0
 */
@ArquillianTest
@RunAsClient
public class ClientBeanTest {

    @ArquillianResource
    private URI baseUri;

    @Deployment(testable = false)
    public static WebArchive createDeployment() {
        return ShrinkWrap.create(WebArchive.class, ClientBeanTest.class.getSimpleName() + ".war")
                .addClasses(ClientBeanResource.class, ClientProducer.class, TestApplication.class);
    }

    /**
     * The application's {@link Client} is the {@code @Default} bean.
     */
    @Test
    public void applicationClient() throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, "client-bean")).request().get()) {
            final String entity = response.readEntity(String.class);
            Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus(), entity);
            Assertions.assertEquals(ClientProducer.class.getName(), entity);
        }
    }
}
