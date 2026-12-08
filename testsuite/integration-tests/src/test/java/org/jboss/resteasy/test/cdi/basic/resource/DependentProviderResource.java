/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic.resource;

import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * A resource whose requests are filtered by the {@link DependentProviderFilter}.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 *
 * @since 8.0
 */
@Path("dependent-provider")
@RequestScoped
public class DependentProviderResource {

    @GET
    public String get() {
        return "ok";
    }
}
