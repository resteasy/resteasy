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
import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorBeanParam;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorBeanParamResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorNestedBeanParam;
import org.jboss.resteasy.test.cdi.params.resources.ParamApplication;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.wildfly.arquillian.junit.annotations.RequiresModule;

/**
 * Tests which constructor CDI uses for a {@link jakarta.ws.rs.BeanParam @BeanParam} class which is not a bean, and
 * which RESTEasy therefore makes a bean.
 *
 * @since 8.0
 */
@ArquillianTest
@RequiresModule(value = "org.jboss.resteasy.resteasy-cdi", minVersion = "8.0.0.Alpha2")
@RunAsClient
public class CdiBeanParamConstructorTest {

    @ArquillianResource
    private URI baseUri;

    @Deployment(testable = false)
    public static WebArchive createDeployment() {
        return ShrinkWrap.create(WebArchive.class, CdiBeanParamConstructorTest.class.getSimpleName() + ".war")
                .addClasses(ParamApplication.class, ConstructorBeanParam.class, ConstructorBeanParamResource.class,
                        ConstructorNestedBeanParam.class)
                // The @BeanParam class has no bean defining annotation, so it is not discovered
                .addAsWebInfResource(TestUtil.createBeansXml(), "beans.xml");
    }

    /**
     * The constructor of the {@link jakarta.ws.rs.BeanParam @BeanParam} class with the most parameters is used.
     */
    @Test
    public void mostParameters() throws Exception {
        Assertions.assertEquals("two", get("beanparam"));
    }

    /**
     * A constructor of a {@link jakarta.ws.rs.BeanParam @BeanParam} class with a {@code @BeanParam} parameter is not
     * used.
     */
    @Test
    public void beanParamParameter() throws Exception {
        Assertions.assertEquals("param", get("beanparam/nested"));
    }

    /**
     * The constructor of a {@link jakarta.ws.rs.BeanParam @BeanParam} class is invoked for each request, so each
     * request gets the values of its own query parameters.
     */
    @Test
    public void valuesPerRequest() throws Exception {
        Assertions.assertEquals("a,b", get("beanparam/values?first=a&second=b"));
        Assertions.assertEquals("c,d", get("beanparam/values?first=c&second=d"));
    }

    private String get(final String path) throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, path)).request().get()) {
            Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
            return response.readEntity(String.class);
        }
    }
}
