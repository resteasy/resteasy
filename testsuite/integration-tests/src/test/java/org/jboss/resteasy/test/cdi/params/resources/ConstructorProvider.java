/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.Provider;

/**
 * A provider with {@link Context @Context} constructors of different sizes, which reports the constructor it was
 * created with in a response header.
 *
 * @since 8.0
 */
@Provider
public class ConstructorProvider implements ContainerResponseFilter {
    public static final String HEADER_NAME = "X-Constructor";

    private final String constructor;

    public ConstructorProvider() {
        constructor = "none";
    }

    public ConstructorProvider(@Context final UriInfo uriInfo) {
        constructor = "one";
    }

    public ConstructorProvider(@Context final UriInfo uriInfo, @Context final HttpHeaders headers) {
        constructor = "two";
    }

    @Override
    public void filter(final ContainerRequestContext requestContext, final ContainerResponseContext responseContext) {
        responseContext.getHeaders().putSingle(HEADER_NAME, constructor);
    }
}
