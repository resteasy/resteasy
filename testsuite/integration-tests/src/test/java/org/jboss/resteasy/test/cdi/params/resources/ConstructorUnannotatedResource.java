/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

/**
 * A resource whose largest constructor has a parameter without an annotation.
 *
 * @since 8.0
 */
@Path("unannotated")
public class ConstructorUnannotatedResource {
    private final String constructor;

    public ConstructorUnannotatedResource() {
        constructor = "none";
    }

    public ConstructorUnannotatedResource(@QueryParam("value") final String value) {
        constructor = "param";
    }

    public ConstructorUnannotatedResource(@QueryParam("value") final String value, final String unannotated) {
        constructor = "unannotated";
    }

    @GET
    public String constructor() {
        return constructor;
    }
}
