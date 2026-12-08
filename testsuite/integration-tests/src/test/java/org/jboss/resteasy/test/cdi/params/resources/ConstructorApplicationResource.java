/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * Returns the constructor the {@link ConstructorApplication} was created with.
 *
 * @since 8.0
 */
@Path("application")
public class ConstructorApplicationResource {

    @Inject
    ConstructorApplication application;

    @GET
    public String constructor() {
        return application.constructor();
    }
}
