/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params;

import java.net.URI;

import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.Response;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.resteasy.test.cdi.params.resources.GenericParamBase;
import org.jboss.resteasy.test.cdi.params.resources.GenericParamResource;
import org.jboss.resteasy.test.cdi.params.resources.ParamApplication;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that parameters declared with a type variable of a generic superclass receive the type the resource resolves it
 * to.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
@ArquillianTest
class GenericParamTest {

    @ArquillianResource
    private URI baseUri;

    @Deployment(testable = false)
    public static WebArchive createDeployment() {
        return ShrinkWrap.create(WebArchive.class, GenericParamTest.class.getSimpleName() + ".war")
                .addClasses(ParamApplication.class, GenericParamBase.class, GenericParamResource.class)
                .addAsWebInfResource(TestUtil.createBeansXml(), "beans.xml");
    }

    @Test
    void injectedField() throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, "generic/field"))
                        .queryParam("value", 5)
                        .request()
                        .get()) {
            Assertions.assertEquals(Response.Status.OK, response.getStatusInfo().toEnum());
            Assertions.assertEquals("Long:5", response.readEntity(String.class));
        }
    }

    @Test
    void methodParameter() throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, "generic/method/5"))
                        .request()
                        .get()) {
            Assertions.assertEquals(Response.Status.OK, response.getStatusInfo().toEnum());
            Assertions.assertEquals("Long:5", response.readEntity(String.class));
        }
    }
}
