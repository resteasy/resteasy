/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.context.resources;

import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.UriInfo;

/**
 * Returns request headers set by client filters, and sends a request with a client created during a request.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 */
@Path("client-provider")
@RequestScoped
public class ClientProviderResource {

    /**
     * Returns the value of a request header.
     *
     * @param name    the name of the header
     * @param headers the request headers
     *
     * @return the value of the header, or {@code null} if the request does not have it
     */
    @GET
    @Path("header/{name}")
    public String header(@PathParam("name") final String name, final HttpHeaders headers) {
        return headers.getHeaderString(name);
    }

    /**
     * Sends a request with a client created during this request, then closes the client.
     *
     * @param uriInfo the request URI information
     *
     * @return the {@code Server-Filter-Instance} header the {@link ServerClientFilter} set on the client request
     */
    @GET
    @Path("server-filter")
    public String serverFilter(final UriInfo uriInfo) {
        try (Client client = ClientBuilder.newClient()) {
            return client.target(uriInfo.getBaseUriBuilder()
                    .path(ClientProviderResource.class)
                    .path("header/Server-Filter-Instance"))
                    .request()
                    .get(String.class);
        }
    }
}
