/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.container.annotation.ArquillianTest;
import org.jboss.resteasy.test.cdi.basic.resource.InheritedScopeBase;
import org.jboss.resteasy.test.cdi.basic.resource.InheritedScopeResource;
import org.jboss.resteasy.utils.TestApplication;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests a resource which declares no scope of its own keeps the scope it inherits from its superclass through
 * {@link java.lang.annotation.Inherited @Inherited}.
 *
 * @since 8.0
 */
@ArquillianTest
public class InheritedScopeTest {

    @Inject
    private BeanManager beanManager;

    @Deployment
    public static WebArchive createTestArchive() {
        return ShrinkWrap.create(WebArchive.class, InheritedScopeTest.class.getSimpleName() + ".war")
                .addClasses(TestApplication.class, InheritedScopeBase.class, InheritedScopeResource.class);
    }

    /**
     * The resource keeps the inherited {@link ApplicationScoped @ApplicationScoped} scope.
     */
    @Test
    public void inheritedScope() {
        Assertions.assertEquals(ApplicationScoped.class, bean(InheritedScopeResource.class).getScope());
    }

    private Bean<?> bean(final Class<?> type) {
        return beanManager.resolve(beanManager.getBeans(type));
    }
}
