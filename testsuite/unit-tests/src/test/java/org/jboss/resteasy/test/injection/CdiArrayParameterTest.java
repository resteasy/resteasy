/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.injection;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import org.jboss.resteasy.cdi.ResteasyCdiExtension;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Tests that an array type annotated with a parameter annotation resolves to its bean in the Weld SE container.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 *
 * @since 8.0
 */
@Tag("cdi")
class CdiArrayParameterTest {

    /**
     * A field of an array type annotated with {@link QueryParam @QueryParam} resolves to its bean.
     */
    @Test
    void arrayParameter() {
        try (WeldContainer container = initialize(ArrayResource.class)) {
            Assertions.assertTrue(container.isRunning(), "Expected the container to be running");
        }
    }

    @SuppressWarnings("unchecked")
    private static WeldContainer initialize(final Class<?> resource) {
        return new Weld()
                .disableDiscovery()
                // Disabling discovery also disables the service loaded portable extensions
                .addExtensions(ResteasyCdiExtension.class)
                .addBeanClasses(resource)
                .initialize();
    }

    @Path("/plain")
    public static class ArrayResource {
        @QueryParam("b")
        String[] values;

        @GET
        public String get() {
            return String.join(",", values);
        }
    }
}
