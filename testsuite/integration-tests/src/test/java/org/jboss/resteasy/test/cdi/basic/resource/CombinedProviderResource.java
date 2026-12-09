/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic.resource;

import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

/**
 * A resource which is also a provider and declares no scope.
 *
 * @since 8.0
 */
@Path("/combined")
@Provider
public class CombinedProviderResource implements ContainerResponseFilter {
    public static final String HEADER_NAME = "X-Combined-Provider";

    private final String id = UUID.randomUUID().toString();

    @Override
    public void filter(final ContainerRequestContext requestContext, final ContainerResponseContext responseContext) {
        responseContext.getHeaders().putSingle(HEADER_NAME, id);
    }

    @GET
    public String id() {
        return id;
    }
}
