/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.UriInfo;

/**
 * A resource with a {@link QueryParam @QueryParam} constructor and a larger {@link Context @Context} constructor.
 *
 * @since 8.0
 */
@Path("context")
public class ConstructorContextResource {
    private final String constructor;

    public ConstructorContextResource() {
        constructor = "none";
    }

    public ConstructorContextResource(@QueryParam("value") final String value) {
        constructor = "param";
    }

    public ConstructorContextResource(@Context final UriInfo uriInfo, @Context final HttpHeaders headers) {
        constructor = "context";
    }

    @GET
    public String constructor() {
        return constructor;
    }
}
