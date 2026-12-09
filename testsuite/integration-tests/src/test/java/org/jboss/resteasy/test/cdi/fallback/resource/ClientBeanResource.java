/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.fallback.resource;

import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.core.MediaType;

/**
 * Returns the class of the {@code @Default} {@link Client} bean.
 *
 * @since 8.0
 */
@Path("client-bean")
public class ClientBeanResource {

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String beanClass() {
        final BeanManager beanManager = CDI.current().getBeanManager();
        return beanManager.resolve(beanManager.getBeans(Client.class)).getBeanClass().getName();
    }
}
