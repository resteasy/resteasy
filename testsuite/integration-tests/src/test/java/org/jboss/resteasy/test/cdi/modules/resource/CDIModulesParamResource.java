/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.modules.resource;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

/**
 * Injects a {@link CDIModulesParamValue}, whose class each WAR bundles, with CDI.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
@Path("/param")
public class CDIModulesParamResource {

    @Inject
    @QueryParam("value")
    private CDIModulesParamValue value;

    @GET
    public String get() {
        return String.valueOf(value);
    }
}
