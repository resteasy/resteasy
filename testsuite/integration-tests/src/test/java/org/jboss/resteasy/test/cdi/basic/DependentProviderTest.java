/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic;

import java.net.URI;

import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.Response;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.resteasy.test.cdi.basic.resource.DependentProviderFilter;
import org.jboss.resteasy.test.cdi.basic.resource.DependentProviderResource;
import org.jboss.resteasy.utils.TestApplication;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.wildfly.arquillian.junit.annotations.RequiresModule;

/**
 * Tests a {@link jakarta.ws.rs.ext.Provider @Provider} declared {@link jakarta.enterprise.context.Dependent @Dependent}.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 *
 * @since 8.0
 */
@ArquillianTest
@RequiresModule(value = "org.jboss.resteasy.resteasy-cdi", minVersion = "8.0.0.Alpha2")
@RunAsClient
public class DependentProviderTest {

    @ArquillianResource
    private URI baseUri;

    @Deployment(testable = false)
    public static WebArchive createDeployment() {
        return ShrinkWrap.create(WebArchive.class, DependentProviderTest.class.getSimpleName() + ".war")
                .addClasses(TestApplication.class, DependentProviderFilter.class, DependentProviderResource.class);
    }

    /**
     * One instance of a {@link jakarta.enterprise.context.Dependent @Dependent} provider serves both of its contracts on
     * every request.
     */
    @Test
    public void oneInstance() throws Exception {
        try (Client client = ClientBuilder.newClient()) {
            final String first = get(client);
            final String second = get(client);
            Assertions.assertEquals(first, second, "Expected one instance of the @Dependent provider for each request");
        }
    }

    private String get(final Client client) throws Exception {
        try (Response response = client.target(TestUtil.generateUri(baseUri, "dependent-provider")).request().get()) {
            Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
            final String requestInstance = response.getHeaderString(DependentProviderFilter.REQUEST_INSTANCE_HEADER);
            Assertions.assertNotNull(requestInstance, "Expected the request to be filtered by the @Dependent provider");
            Assertions.assertEquals(requestInstance,
                    response.getHeaderString(DependentProviderFilter.RESPONSE_INSTANCE_HEADER),
                    "Expected the request and response filters to be the same instance");
            return requestInstance;
        }
    }
}
