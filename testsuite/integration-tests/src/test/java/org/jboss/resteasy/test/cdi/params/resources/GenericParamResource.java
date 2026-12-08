/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.params.resources;

import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.Path;

/**
 * A resource which resolves the type variable of {@link GenericParamBase} to {@link Long}.
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
@Path("generic")
@RequestScoped
public class GenericParamResource extends GenericParamBase<Long> {
}
