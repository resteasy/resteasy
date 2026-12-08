/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.cdi;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.Set;

/**
 * Holds the EJB session beans of a deployment which are Jakarta REST components, and the interface used to look up
 * each one. A single instance is registered as a {@link jakarta.inject.Singleton @Singleton} bean, so the runtime does
 * not need a reference to the CDI extension which discovered the session beans.
 * <p>
 * Instances are immutable and safe to share between threads.
 * </p>
 */
final class SessionBeans {
    private final Set<Class<?>> beanClasses;
    private final Map<Class<?>, Type> interfaces;

    SessionBeans(final Set<Class<?>> beanClasses, final Map<Class<?>, Type> interfaces) {
        this.beanClasses = Set.copyOf(beanClasses);
        this.interfaces = Map.copyOf(interfaces);
    }

    /**
     * Checks if the class is a session bean which is a Jakarta REST component. Session beans are created by the
     * container, but are not in the {@link ResteasyBeanContainer}.
     *
     * @param type the class to check
     *
     * @return {@code true} if the class is such a session bean
     */
    boolean contains(final Class<?> type) {
        return beanClasses.contains(type);
    }

    /**
     * Returns the session bean classes mapped to the interface used to look up each one. A session bean without such
     * an interface has no entry.
     *
     * @return an unmodifiable map of the bean classes to their lookup interfaces
     */
    Map<Class<?>, Type> interfaces() {
        return interfaces;
    }
}
