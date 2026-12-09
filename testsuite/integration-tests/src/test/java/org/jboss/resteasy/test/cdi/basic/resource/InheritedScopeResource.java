/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic.resource;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * A resource which declares no scope of its own and inherits the scope of {@link InheritedScopeBase}.
 *
 * @since 8.0
 */
@Path("/inherited")
public class InheritedScopeResource extends InheritedScopeBase {

    @GET
    public String get() {
        return id();
    }
}
