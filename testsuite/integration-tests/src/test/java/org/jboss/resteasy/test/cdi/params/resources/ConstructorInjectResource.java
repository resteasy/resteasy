/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

/**
 * A resource which declares an {@link Inject @Inject} constructor and has a {@link QueryParam @QueryParam} constructor.
 *
 * @since 8.0
 */
@Path("inject")
public class ConstructorInjectResource {
    private final String constructor;

    @Inject
    public ConstructorInjectResource() {
        constructor = "inject";
    }

    public ConstructorInjectResource(@QueryParam("value") final String value) {
        constructor = "param";
    }

    @GET
    public String constructor() {
        return constructor;
    }
}
