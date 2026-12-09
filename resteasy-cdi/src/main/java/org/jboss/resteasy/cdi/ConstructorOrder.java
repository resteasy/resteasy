/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.cdi;

import java.util.List;

/**
 * Orders constructors with the same number of parameters by the names of their parameter types, so the constructor
 * chosen for {@link jakarta.inject.Inject @Inject} does not depend on the order the constructors are discovered in.
 */
final class ConstructorOrder {

    private ConstructorOrder() {
    }

    /**
     * Compares the parameter types of two constructors. The names are compared one by one, and a shorter list orders
     * first when it is a prefix of the longer one.
     *
     * @param left  the names of the parameter types of the first constructor, in declaration order
     * @param right the names of the parameter types of the second constructor, in declaration order
     *
     * @return a negative number if the first constructor orders first, a positive number if the second one does, or
     *         {@code 0} if the names are equal
     */
    static int compare(final List<String> left, final List<String> right) {
        final int size = Math.min(left.size(), right.size());
        for (int i = 0; i < size; i++) {
            final int result = left.get(i).compareTo(right.get(i));
            if (result != 0) {
                return result;
            }
        }
        return Integer.compare(left.size(), right.size());
    }
}
