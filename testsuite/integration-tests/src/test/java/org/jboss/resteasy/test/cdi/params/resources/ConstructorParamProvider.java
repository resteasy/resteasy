/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.Provider;

/**
 * A provider with a {@link Context @Context} constructor and a larger constructor which also has a
 * {@link QueryParam @QueryParam} parameter, which reports the constructor it was created with in a response header.
 *
 * @since 8.0
 */
@Provider
public class ConstructorParamProvider implements ContainerResponseFilter {
    public static final String HEADER_NAME = "X-Param-Constructor";

    private final String constructor;

    public ConstructorParamProvider() {
        constructor = "none";
    }

    public ConstructorParamProvider(@Context final UriInfo uriInfo) {
        constructor = "context";
    }

    public ConstructorParamProvider(@Context final UriInfo uriInfo, @QueryParam("value") final String value) {
        constructor = "param";
    }

    @Override
    public void filter(final ContainerRequestContext requestContext, final ContainerResponseContext responseContext) {
        responseContext.getHeaders().putSingle(HEADER_NAME, constructor);
    }
}
