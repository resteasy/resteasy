/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.ws.rs.QueryParam;

/**
 * A {@link jakarta.ws.rs.BeanParam @BeanParam} class with {@link QueryParam @QueryParam} constructors of different
 * sizes.
 *
 * @since 8.0
 */
public class ConstructorBeanParam {
    private final String constructor;
    private final String values;

    public ConstructorBeanParam() {
        constructor = "none";
        values = null;
    }

    public ConstructorBeanParam(@QueryParam("first") final String first) {
        constructor = "one";
        values = first;
    }

    public ConstructorBeanParam(@QueryParam("first") final String first, @QueryParam("second") final String second) {
        constructor = "two";
        values = first + "," + second;
    }

    public String constructor() {
        return constructor;
    }

    public String values() {
        return values;
    }
}
