/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic.resource;

import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;

/**
 * An {@link Application} which cannot be proxied, as it is final, and declares no scope.
 *
 * @since 8.0
 */
@ApplicationPath("/")
public final class FinalApplication extends Application {
}
