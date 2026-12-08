/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;

/**
 * A resource with a {@link QueryParam @QueryParam} constructor and a larger constructor which also has a
 * {@link Context @Context} parameter whose type is not a context type.
 *
 * @since 8.0
 */
@Path("context-type")
public class ConstructorContextTypeResource {
    private final String constructor;

    public ConstructorContextTypeResource() {
        constructor = "none";
    }

    public ConstructorContextTypeResource(@QueryParam("value") final String value) {
        constructor = "param";
    }

    public ConstructorContextTypeResource(@QueryParam("value") final String value, @Context final String other) {
        constructor = "context";
    }

    @GET
    public String constructor() {
        return constructor;
    }
}
