/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic.resource;

import java.util.UUID;

import jakarta.enterprise.context.Dependent;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;

/**
 * A {@link Dependent @Dependent} provider with two contracts.
 * <p>
 * Each instance has its own id, which it sets as a request property and as response headers, so a client can tell
 * which instances filtered the request and the response.
 * </p>
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 *
 * @since 8.0
 */
@Provider
@Dependent
public class DependentProviderFilter implements ContainerRequestFilter, ContainerResponseFilter {
    public static final String REQUEST_INSTANCE_HEADER = "X-Request-Filter-Instance";
    public static final String RESPONSE_INSTANCE_HEADER = "X-Response-Filter-Instance";

    private final String id = UUID.randomUUID().toString();

    @Override
    public void filter(final ContainerRequestContext requestContext) {
        requestContext.setProperty(REQUEST_INSTANCE_HEADER, id);
    }

    @Override
    public void filter(final ContainerRequestContext requestContext, final ContainerResponseContext responseContext) {
        responseContext.getHeaders().add(REQUEST_INSTANCE_HEADER, requestContext.getProperty(REQUEST_INSTANCE_HEADER));
        responseContext.getHeaders().add(RESPONSE_INSTANCE_HEADER, id);
    }
}
