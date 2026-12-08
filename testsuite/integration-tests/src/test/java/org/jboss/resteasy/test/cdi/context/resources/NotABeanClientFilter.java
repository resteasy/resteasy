/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.context.resources;

import jakarta.enterprise.inject.Vetoed;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientRequestFilter;

/**
 * A client filter which is not a CDI bean. It sets the {@code Not-A-Bean} header to {@code created}.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 */
@Vetoed
public class NotABeanClientFilter implements ClientRequestFilter {

    @Override
    public void filter(final ClientRequestContext requestContext) {
        requestContext.getHeaders().putSingle("Not-A-Bean", "created");
    }
}
