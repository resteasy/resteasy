/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.UriInfo;

/**
 * A resource which declares an {@link Inject @Inject} field, with a {@link QueryParam @QueryParam} constructor and a
 * {@link Context @Context} field without {@code @Inject}.
 *
 * @since 8.0
 */
@Path("user-bean")
public class ConstructorUserBeanResource {
    private final String constructor;

    @Inject
    private BeanManager beanManager;

    @Context
    private UriInfo uriInfo;

    public ConstructorUserBeanResource() {
        constructor = "none";
    }

    public ConstructorUserBeanResource(@QueryParam("value") final String value) {
        constructor = "param";
    }

    @GET
    public String constructor() {
        return constructor;
    }
}
