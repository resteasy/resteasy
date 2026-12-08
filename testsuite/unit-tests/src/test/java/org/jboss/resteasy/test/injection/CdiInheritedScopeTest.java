/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.injection;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import dev.resteasy.junit.extension.annotations.RequestPath;
import dev.resteasy.junit.extension.annotations.RestBootstrap;
import dev.resteasy.junit.extension.annotations.RestResource;

/**
 * Tests a resource which declares no scope of its own keeps the scope it inherits from its superclass through
 * {@link java.lang.annotation.Inherited @Inherited} in the Weld SE container of the embedded server.
 *
 * @since 8.0
 */
@RestBootstrap(CdiInheritedScopeTest.InheritedScopeResource.class)
@Tag("cdi")
class CdiInheritedScopeTest {

    /**
     * Each request is handled by the same instance of the resource, as it inherits the
     * {@link ApplicationScoped @ApplicationScoped} scope.
     */
    @Test
    void inheritedScope(@RestResource @RequestPath("inherited") final WebTarget target) {
        Assertions.assertEquals(get(target), get(target));
    }

    private static String get(final WebTarget target) {
        try (Response response = target.request().get()) {
            Assertions.assertEquals(Response.Status.OK, response.getStatusInfo());
            return response.readEntity(String.class);
        }
    }

    @ApplicationScoped
    public abstract static class InheritedScopeBase {
        private final String id = UUID.randomUUID().toString();

        public String id() {
            return id;
        }
    }

    @Path("/inherited")
    public static class InheritedScopeResource extends InheritedScopeBase {

        @GET
        public String get() {
            return id();
        }
    }
}
