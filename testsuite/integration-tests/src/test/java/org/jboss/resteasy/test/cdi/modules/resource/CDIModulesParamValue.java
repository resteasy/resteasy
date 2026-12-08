/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.modules.resource;

/**
 * A parameter type which each WAR bundles, so each WAR has its own class with the same name.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
public class CDIModulesParamValue {
    private final String value;

    private CDIModulesParamValue(final String value) {
        this.value = value;
    }

    @Override
    public String toString() {
        return value;
    }

    /**
     * Creates the parameter value.
     *
     * @param value the value of the parameter
     *
     * @return the parameter value
     */
    public static CDIModulesParamValue valueOf(final String value) {
        return new CDIModulesParamValue(value);
    }
}
