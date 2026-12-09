/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.injection;

import java.util.concurrent.atomic.AtomicInteger;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.Dependent;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import org.jboss.resteasy.cdi.CdiInjectorFactory;
import org.jboss.resteasy.cdi.ResteasyCdiExtension;
import org.jboss.resteasy.core.ResteasyDeploymentImpl;
import org.jboss.resteasy.spi.ResteasyDeployment;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Tests that RESTEasy releases the instance of a {@link Dependent @Dependent} {@link Provider @Provider} it obtained
 * from CDI.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 *
 * @since 8.0
 */
@Tag("cdi")
class CdiDependentProviderTest {
    private static final AtomicInteger DESTROY_COUNT = new AtomicInteger();

    /**
     * Stopping the deployment destroys the {@link Dependent @Dependent} provider instance once. The assertion runs
     * while the container is still open, so only RESTEasy can have destroyed the instance.
     */
    @SuppressWarnings("unchecked")
    @Test
    void destroyedOnStop() {
        DESTROY_COUNT.set(0);
        try (
                WeldContainer container = new Weld()
                        .disableDiscovery()
                        // Disabling discovery also disables the service loaded portable extensions
                        .addExtensions(ResteasyCdiExtension.class)
                        .addBeanClasses(DependentProvider.class)
                        .initialize()) {
            final ResteasyDeployment deployment = new ResteasyDeploymentImpl();
            deployment.setInjectorFactory(new CdiInjectorFactory(container.getBeanManager()));
            deployment.getActualProviderClasses().add(DependentProvider.class);
            deployment.start();
            Assertions.assertInstanceOf(DependentProvider.class,
                    deployment.getProviderFactory().getExceptionMapper(IllegalStateException.class),
                    "Expected the @Dependent provider to be registered");
            deployment.stop();
            Assertions.assertEquals(1, DESTROY_COUNT.get(),
                    "Expected stopping the deployment to destroy the @Dependent provider once");
        }
    }

    @Provider
    @Dependent
    public static class DependentProvider implements ExceptionMapper<IllegalStateException> {

        @Override
        public Response toResponse(final IllegalStateException exception) {
            return Response.serverError().build();
        }

        @PreDestroy
        public void destroy() {
            DESTROY_COUNT.incrementAndGet();
        }
    }
}
