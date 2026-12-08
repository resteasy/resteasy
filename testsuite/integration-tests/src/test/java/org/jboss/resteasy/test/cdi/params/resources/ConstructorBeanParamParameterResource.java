/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * A resource with a no-argument constructor and a constructor with a {@link BeanParam @BeanParam} parameter.
 *
 * @since 8.0
 */
@Path("beanparam-parameter")
public class ConstructorBeanParamParameterResource {
    private final String constructor;

    public ConstructorBeanParamParameterResource() {
        constructor = "none";
    }

    public ConstructorBeanParamParameterResource(@BeanParam final ConstructorBeanParam bean) {
        constructor = "beanparam";
    }

    @GET
    public String constructor() {
        return constructor;
    }
}
