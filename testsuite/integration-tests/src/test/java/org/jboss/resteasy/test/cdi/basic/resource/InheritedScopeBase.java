/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.test.cdi.basic.resource;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Declares the {@link ApplicationScoped @ApplicationScoped} scope, which is {@link java.lang.annotation.Inherited
 * &#64;Inherited} by subclasses.
 *
 * @since 8.0
 */
@ApplicationScoped
public abstract class InheritedScopeBase {
    private final String id = UUID.randomUUID().toString();

    public String id() {
        return id;
    }
}
