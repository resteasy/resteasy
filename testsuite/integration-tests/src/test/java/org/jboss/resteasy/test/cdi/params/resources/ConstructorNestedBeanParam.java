/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.QueryParam;

/**
 * A {@link BeanParam @BeanParam} class with a {@link QueryParam @QueryParam} constructor and a larger constructor
 * which also has a {@link BeanParam @BeanParam} parameter.
 *
 * @since 8.0
 */
public class ConstructorNestedBeanParam {
    private final String constructor;

    public ConstructorNestedBeanParam() {
        constructor = "none";
    }

    public ConstructorNestedBeanParam(@QueryParam("first") final String first) {
        constructor = "param";
    }

    public ConstructorNestedBeanParam(@QueryParam("first") final String first,
            @BeanParam final ConstructorBeanParam nested) {
        constructor = "nested";
    }

    public String constructor() {
        return constructor;
    }
}
