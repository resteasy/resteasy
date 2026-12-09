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
import org.jboss.resteasy.test.cdi.params.resources.ConstructorApplication;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorApplicationResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorBeanParam;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorBeanParamParameterResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorContextResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorContextTypeResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorInjectResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorLargestResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorParamProvider;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorProvider;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorTieResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorUnannotatedResource;
import org.jboss.resteasy.test.cdi.params.resources.ConstructorUserBeanResource;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.wildfly.arquillian.junit.annotations.RequiresModule;

/**
 * Tests which constructor of a resource, provider or {@link jakarta.ws.rs.core.Application} CDI uses when the class
 * declares no {@link jakarta.inject.Inject @Inject} constructor of its own.
 *
 * @since 8.0
 */
@ArquillianTest
@RequiresModule(value = "org.jboss.resteasy.resteasy-cdi", minVersion = "8.0.0.Alpha2")
@RunAsClient
public class CdiConstructorSelectionTest {

    @ArquillianResource
    private URI baseUri;

    @Deployment(testable = false)
    public static WebArchive createDeployment() {
        return ShrinkWrap.create(WebArchive.class, CdiConstructorSelectionTest.class.getSimpleName() + ".war")
                .addClasses(ConstructorApplication.class, ConstructorApplicationResource.class,
                        ConstructorBeanParam.class, ConstructorBeanParamParameterResource.class,
                        ConstructorContextResource.class, ConstructorContextTypeResource.class,
                        ConstructorParamProvider.class, ConstructorInjectResource.class,
                        ConstructorLargestResource.class, ConstructorProvider.class, ConstructorTieResource.class,
                        ConstructorUnannotatedResource.class, ConstructorUserBeanResource.class)
                // Discovers the classes without a CDI annotation, so their constructors are the ones RESTEasy chooses
                // This can be removed when WildFly 43 is the baseline
                .addAsWebInfResource(TestUtil.createBeansXml("all"), "beans.xml");
    }

    /**
     * A declared {@link jakarta.inject.Inject @Inject} constructor is used, and no other constructor is made an
     * injection point.
     */
    @Test
    public void injectConstructor() throws Exception {
        Assertions.assertEquals("inject", get("inject"));
    }

    /**
     * A constructor with a parameter which has no annotation is not used.
     */
    @Test
    public void unannotatedParameter() throws Exception {
        Assertions.assertEquals("param", get("unannotated"));
    }

    /**
     * The constructor with the most parameters is used.
     */
    @Test
    public void mostParameters() throws Exception {
        Assertions.assertEquals("two", get("largest"));
    }

    /**
     * A {@link jakarta.ws.rs.core.Context @Context} constructor with more parameters is used over a
     * {@link jakarta.ws.rs.QueryParam @QueryParam} constructor.
     */
    @Test
    public void contextParameters() throws Exception {
        Assertions.assertEquals("context", get("context"));
    }

    /**
     * A constructor with a {@link jakarta.ws.rs.core.Context @Context} parameter whose type is not a context type is
     * not used.
     */
    @Test
    public void contextParameterType() throws Exception {
        Assertions.assertEquals("param", get("context-type"));
    }

    /**
     * Of two constructors with the same number of parameters, the one which comes first by its parameter type names is
     * used.
     */
    @Test
    public void tieChoice() throws Exception {
        Assertions.assertEquals("integer", get("tie"));
    }

    /**
     * Two constructors with the same number of parameters log a warning which names the class.
     */
    @Test
    public void tieWarning() {
        Assertions.assertTrue(TestUtil.getWarningCount("RESTEASY011035: " + ConstructorTieResource.class.getName(),
                false) > 0, "Expected a warning for the constructors of the same size");
    }

    /**
     * A constructor of a resource with a {@link jakarta.ws.rs.BeanParam @BeanParam} parameter is used.
     */
    @Test
    public void beanParamParameter() throws Exception {
        Assertions.assertEquals("beanparam", get("beanparam-parameter"));
    }

    /**
     * The {@link jakarta.ws.rs.core.Context @Context} constructor of a provider with the most parameters is used.
     */
    @Test
    public void providerConstructor() throws Exception {
        Assertions.assertEquals("two", header("inject", ConstructorProvider.HEADER_NAME));
    }

    /**
     * No constructor of a resource which declares an {@link jakarta.inject.Inject @Inject} member is made an injection
     * point, so the no-argument constructor is used.
     */
    @Test
    public void userBeanConstructor() throws Exception {
        Assertions.assertEquals("none", get("user-bean"));
    }

    /**
     * A resource which declares an {@link jakarta.inject.Inject @Inject} member, and has a
     * {@link jakarta.ws.rs.core.Context @Context} field without {@code @Inject}, logs a warning which names the class.
     */
    @Test
    public void userBeanWarning() {
        Assertions.assertTrue(TestUtil.getWarningCount("RESTEASY011040: " + ConstructorUserBeanResource.class.getName(),
                false) > 0, "Expected a warning for the member without @Inject");
    }

    /**
     * A constructor of a provider with a {@link jakarta.ws.rs.QueryParam @QueryParam} parameter is not used.
     */
    @Test
    public void providerParamConstructor() throws Exception {
        Assertions.assertEquals("context", header("inject", ConstructorParamProvider.HEADER_NAME));
    }

    /**
     * The {@link jakarta.ws.rs.core.Context @Context} constructor of an {@link jakarta.ws.rs.core.Application} is not
     * made an injection point, so the no-argument constructor is used.
     */
    @Test
    public void applicationConstructor() throws Exception {
        Assertions.assertEquals("none", get("application"));
    }

    private String get(final String path) throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, path)).request().get()) {
            Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
            return response.readEntity(String.class);
        }
    }

    private String header(final String path, final String name) throws Exception {
        try (
                Client client = ClientBuilder.newClient();
                Response response = client.target(TestUtil.generateUri(baseUri, path)).request().get()) {
            Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
            return response.getHeaderString(name);
        }
    }
}
