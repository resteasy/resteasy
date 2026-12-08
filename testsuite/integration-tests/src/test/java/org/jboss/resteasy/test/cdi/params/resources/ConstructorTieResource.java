/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

/**
 * A resource with two {@link QueryParam @QueryParam} constructors of the same size.
 *
 * @since 8.0
 */
@Path("tie")
public class ConstructorTieResource {
    private final String constructor;

    public ConstructorTieResource() {
        constructor = "none";
    }

    public ConstructorTieResource(@QueryParam("value") final String value) {
        constructor = "string";
    }

    public ConstructorTieResource(@QueryParam("value") final Integer value) {
        constructor = "integer";
    }

    @GET
    public String constructor() {
        return constructor;
    }
}
