/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic.resource;

import java.util.UUID;

import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Application;

/**
 * A resource which is also the {@link Application} of the deployment and declares no scope.
 *
 * @since 8.0
 */
@ApplicationPath("/")
@Path("/combined")
public class CombinedApplicationResource extends Application {
    private final String id = UUID.randomUUID().toString();

    @GET
    public String id() {
        return id;
    }
}
