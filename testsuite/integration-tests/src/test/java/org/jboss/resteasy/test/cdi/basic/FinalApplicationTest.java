/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic;

import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.resteasy.test.cdi.basic.resource.FinalApplication;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.wildfly.arquillian.junit.annotations.RequiresModule;

/**
 * Tests an {@link jakarta.ws.rs.core.Application} which cannot be proxied, and declares no scope, is a
 * {@link Singleton @Singleton} bean.
 *
 * @since 8.0
 */
@ArquillianTest
@RequiresModule(value = "org.jboss.resteasy.resteasy-cdi", minVersion = "8.0.0.Alpha2")
public class FinalApplicationTest {

    @Inject
    private BeanManager beanManager;

    @Deployment
    public static WebArchive createTestArchive() {
        return ShrinkWrap.create(WebArchive.class, FinalApplicationTest.class.getSimpleName() + ".war")
                .addClasses(FinalApplication.class)
                // Discovers the application without a CDI annotation, so its scope is the one the extension assigns
                // This can be removed when WildFly 43 is the baseline
                .addAsWebInfResource(TestUtil.createBeansXml("all"), "beans.xml");
    }

    /**
     * The application is a {@link Singleton @Singleton} bean, as it cannot be proxied.
     */
    @Test
    public void singleton() {
        Assertions.assertEquals(Singleton.class, bean(FinalApplication.class).getScope());
    }

    private Bean<?> bean(final Class<?> type) {
        return beanManager.resolve(beanManager.getBeans(type));
    }
}
