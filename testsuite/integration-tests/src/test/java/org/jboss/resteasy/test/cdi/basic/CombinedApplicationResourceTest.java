/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Application;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.resteasy.test.cdi.basic.resource.CombinedApplicationResource;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.wildfly.arquillian.junit.annotations.RequiresModule;

/**
 * Tests a class which is both a resource and the {@link Application} of the deployment, and declares no scope, is an
 * {@link ApplicationScoped @ApplicationScoped} bean.
 *
 * @since 8.0
 */
@ArquillianTest
@RequiresModule(value = "org.jboss.resteasy.resteasy-cdi", minVersion = "8.0.0.Alpha2")
public class CombinedApplicationResourceTest {

    @Inject
    private BeanManager beanManager;

    @Deployment
    public static WebArchive createTestArchive() {
        return ShrinkWrap.create(WebArchive.class, CombinedApplicationResourceTest.class.getSimpleName() + ".war")
                .addClasses(CombinedApplicationResource.class)
                // Discovers the resource without a CDI annotation on it, so its scope is the one the extension assigns
                // This can be removed when WildFly 43 is the baseline
                .addAsWebInfResource(TestUtil.createBeansXml("all"), "beans.xml");
    }

    /**
     * The class is an {@link ApplicationScoped @ApplicationScoped} bean.
     */
    @Test
    public void applicationScoped() {
        Assertions.assertEquals(ApplicationScoped.class, bean(CombinedApplicationResource.class).getScope());
    }

    /**
     * The {@code @Default} {@link Application} bean is the class which is both the resource and the application.
     */
    @Test
    public void defaultApplication() {
        Assertions.assertEquals(CombinedApplicationResource.class, bean(Application.class).getBeanClass());
    }

    private Bean<?> bean(final Class<?> type) {
        return beanManager.resolve(beanManager.getBeans(type));
    }
}
