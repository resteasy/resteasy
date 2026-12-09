/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.context.resources;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.Dependent;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.ext.Provider;

/**
 * A {@link Dependent @Dependent} client filter discovered by the deployment, so a client created during a request to
 * the deployment uses it. Each instance sets its own id in the {@code Server-Filter-Instance} header.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 */
@Provider
@Dependent
public class ServerClientFilter implements ClientRequestFilter {
    private static final Set<String> DESTROYED = ConcurrentHashMap.newKeySet();

    private final String id = UUID.randomUUID().toString();

    @Override
    public void filter(final ClientRequestContext requestContext) {
        requestContext.getHeaders().putSingle("Server-Filter-Instance", id);
    }

    /**
     * Returns whether the instance with the id has been destroyed.
     *
     * @param id the id the instance set in the {@code Server-Filter-Instance} header
     *
     * @return {@code true} if the instance has been destroyed, otherwise {@code false}
     */
    public static boolean isDestroyed(final String id) {
        return DESTROYED.contains(id);
    }

    @PreDestroy
    private void destroy() {
        DESTROYED.add(id);
    }
}
