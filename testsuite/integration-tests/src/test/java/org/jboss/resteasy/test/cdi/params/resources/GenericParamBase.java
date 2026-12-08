/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

/**
 * A generic base resource whose parameter types are resolved by its subclass.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
public abstract class GenericParamBase<T> {

    @Inject
    @QueryParam("value")
    private T value;

    @GET
    @Path("field")
    @Produces(MediaType.TEXT_PLAIN)
    public String field() {
        return describe(value);
    }

    @GET
    @Path("method/{id}")
    @Produces(MediaType.TEXT_PLAIN)
    public String method(@PathParam("id") final T id) {
        return describe(id);
    }

    private static String describe(final Object value) {
        return value == null ? "null" : value.getClass().getSimpleName() + ":" + value;
    }
}
