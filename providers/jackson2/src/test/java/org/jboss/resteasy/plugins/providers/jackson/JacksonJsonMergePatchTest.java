/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.plugins.providers.jackson;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Tests the <a href="https://www.rfc-editor.org/rfc/rfc7396">RFC 7396</a> semantics of {@link JacksonJsonMergePatch}.
 */
public class JacksonJsonMergePatchTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void nestedObjectIsMerged() throws Exception {
        assertPatched("{\"a\": {\"y\": 2, \"z\": 3}}",
                "{\"a\": {\"x\": 1, \"y\": 2}}",
                "{\"a\": {\"x\": null, \"z\": 3}}");
    }

    @Test
    public void arrayIsReplaced() throws Exception {
        assertPatched("{\"a\": [9]}",
                "{\"a\": [1, 2]}",
                "{\"a\": [9]}");
    }

    @Test
    public void nonObjectPatchReplacesTarget() throws Exception {
        assertPatched("[1]",
                "{\"a\": 1}",
                "[1]");
    }

    @Test
    public void nullsAreRemovedFromNewNestedObject() throws Exception {
        assertPatched("{\"a\": {\"bb\": {}}}",
                "{}",
                "{\"a\": {\"bb\": {\"ccc\": null}}}");
    }

    @Test
    public void nullsAreRemovedWhenObjectReplacesScalar() throws Exception {
        assertPatched("{\"a\": {\"y\": 2}}",
                "{\"a\": 1}",
                "{\"a\": {\"x\": null, \"y\": 2}}");
    }

    @Test
    public void nullsAreRemovedWhenTargetIsNotAnObject() throws Exception {
        assertPatched("{\"a\": \"b\"}",
                "[1, 2]",
                "{\"a\": \"b\", \"c\": null}");
    }

    private static void assertPatched(final String expected, final String target, final String patch)
            throws JsonProcessingException {
        final JsonNode result = new JacksonJsonMergePatch(MAPPER.readTree(patch)).apply(MAPPER.readTree(target));
        Assertions.assertEquals(MAPPER.readTree(expected), result);
    }
}
