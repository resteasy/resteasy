/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * Returns the constructor the {@link ConstructorBeanParam} or {@link ConstructorNestedBeanParam} was created with.
 *
 * @since 8.0
 */
@Path("beanparam")
@RequestScoped
public class ConstructorBeanParamResource {

    @GET
    public String constructor(@BeanParam final ConstructorBeanParam param) {
        return param.constructor();
    }

    @GET
    @Path("values")
    public String values(@BeanParam final ConstructorBeanParam param) {
        return param.values();
    }

    @GET
    @Path("nested")
    public String nested(@BeanParam final ConstructorNestedBeanParam param) {
        return param.constructor();
    }
}
