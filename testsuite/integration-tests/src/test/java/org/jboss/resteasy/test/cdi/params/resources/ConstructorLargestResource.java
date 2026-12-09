/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

/**
 * A resource with {@link QueryParam @QueryParam} constructors of different sizes.
 *
 * @since 8.0
 */
@Path("largest")
public class ConstructorLargestResource {
    private final String constructor;

    public ConstructorLargestResource() {
        constructor = "none";
    }

    public ConstructorLargestResource(@QueryParam("first") final String first) {
        constructor = "one";
    }

    public ConstructorLargestResource(@QueryParam("first") final String first,
            @QueryParam("second") final String second) {
        constructor = "two";
    }

    @GET
    public String constructor() {
        return constructor;
    }
}
