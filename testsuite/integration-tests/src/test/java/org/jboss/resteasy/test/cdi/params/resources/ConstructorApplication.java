/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.UriInfo;

/**
 * An {@link Application} with a {@link Context @Context} constructor, which is not made an injection point.
 *
 * @since 8.0
 */
@ApplicationPath("/")
public class ConstructorApplication extends Application {
    private final String constructor;

    public ConstructorApplication() {
        constructor = "none";
    }

    public ConstructorApplication(@Context final UriInfo uriInfo) {
        constructor = "context";
    }

    public String constructor() {
        return constructor;
    }
}
