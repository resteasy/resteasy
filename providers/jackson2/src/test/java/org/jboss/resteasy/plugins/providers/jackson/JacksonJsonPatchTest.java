/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.plugins.providers.jackson;

import org.jboss.resteasy.spi.Failure;
import org.jboss.resteasy.spi.HttpResponseCodes;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

/**
 * Tests the <a href="https://www.rfc-editor.org/rfc/rfc6902">RFC 6902</a> operations of {@link JacksonJsonPatch}.
 * <p>
 * The HTTP status of a failed patch is tested in the integration tests.
 * </p>
 */
public class JacksonJsonPatchTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void addField() throws Exception {
        assertPatched("{\"a\": 1, \"b\": 2}",
                "{\"a\": 1}",
                "[{\"op\": \"add\", \"path\": \"/b\", \"value\": 2}]");
    }

    @Test
    public void addNullValue() throws Exception {
        assertPatched("{\"a\": null}",
                "{\"a\": 1}",
                "[{\"op\": \"add\", \"path\": \"/a\", \"value\": null}]");
    }

    @Test
    public void addInsertsIntoArray() throws Exception {
        assertPatched("{\"a\": [1, 9, 2]}",
                "{\"a\": [1, 2]}",
                "[{\"op\": \"add\", \"path\": \"/a/1\", \"value\": 9}]");
    }

    @Test
    public void addAppendsToArray() throws Exception {
        assertPatched("{\"a\": [1, 2, 9]}",
                "{\"a\": [1, 2]}",
                "[{\"op\": \"add\", \"path\": \"/a/-\", \"value\": 9}]");
    }

    @Test
    public void addReplacesRoot() throws Exception {
        assertPatched("{\"b\": 2}",
                "{\"a\": 1}",
                "[{\"op\": \"add\", \"path\": \"\", \"value\": {\"b\": 2}}]");
    }

    @Test
    public void removeArrayElement() throws Exception {
        assertPatched("{\"a\": [2]}",
                "{\"a\": [1, 2]}",
                "[{\"op\": \"remove\", \"path\": \"/a/0\"}]");
    }

    @Test
    public void replaceArrayElement() throws Exception {
        assertPatched("{\"a\": [1, 9]}",
                "{\"a\": [1, 2]}",
                "[{\"op\": \"replace\", \"path\": \"/a/1\", \"value\": 9}]");
    }

    @Test
    public void replaceRoot() throws Exception {
        assertPatched("{\"b\": 2}",
                "{\"a\": 1}",
                "[{\"op\": \"replace\", \"path\": \"\", \"value\": {\"b\": 2}}]");
    }

    @Test
    public void moveField() throws Exception {
        assertPatched("{\"b\": 1}",
                "{\"a\": 1}",
                "[{\"op\": \"move\", \"from\": \"/a\", \"path\": \"/b\"}]");
    }

    @Test
    public void moveOntoItself() throws Exception {
        assertPatched("{\"a\": 1}",
                "{\"a\": 1}",
                "[{\"op\": \"move\", \"from\": \"/a\", \"path\": \"/a\"}]");
    }

    @Test
    public void moveRootOntoItself() throws Exception {
        assertPatched("{\"a\": 1}",
                "{\"a\": 1}",
                "[{\"op\": \"move\", \"from\": \"\", \"path\": \"\"}]");
    }

    @Test
    public void copyIsIndependentOfSource() throws Exception {
        assertPatched("{\"a\": {\"x\": 1}, \"b\": {\"x\": 2}}",
                "{\"a\": {\"x\": 1}}",
                "[{\"op\": \"copy\", \"from\": \"/a\", \"path\": \"/b\"}, "
                        + "{\"op\": \"replace\", \"path\": \"/b/x\", \"value\": 2}]");
    }

    @Test
    public void testMatchingValue() throws Exception {
        assertPatched("{\"a\": \"x\"}",
                "{\"a\": \"x\"}",
                "[{\"op\": \"test\", \"path\": \"/a\", \"value\": \"x\"}]");
    }

    @Test
    public void testNumbersAreNumericallyEqual() throws Exception {
        assertPatched("{\"a\": 1}",
                "{\"a\": 1}",
                "[{\"op\": \"test\", \"path\": \"/a\", \"value\": 1.0}]");
    }

    @Test
    public void testNestedNumbersAreNumericallyEqual() throws Exception {
        assertPatched("{\"a\": {\"b\": [1]}}",
                "{\"a\": {\"b\": [1]}}",
                "[{\"op\": \"test\", \"path\": \"/a\", \"value\": {\"b\": [1.0]}}]");
    }

    @Test
    public void escapedPath() throws Exception {
        assertPatched("{\"a/b\": 3}",
                "{\"a/b\": 1, \"m~n\": 2}",
                "[{\"op\": \"replace\", \"path\": \"/a~1b\", \"value\": 3}, {\"op\": \"remove\", \"path\": \"/m~0n\"}]");
    }

    @Test
    public void testStringIsNotEqualToNumber() throws Exception {
        assertRejected("{\"a\": 1}",
                "[{\"op\": \"test\", \"path\": \"/a\", \"value\": \"1\"}]");
    }

    @Test
    public void addWithMissingParent() throws Exception {
        assertRejected("{\"a\": 1}",
                "[{\"op\": \"add\", \"path\": \"/b/c\", \"value\": 2}]");
    }

    @Test
    public void addPastEndOfArray() throws Exception {
        assertRejected("{\"a\": [1]}",
                "[{\"op\": \"add\", \"path\": \"/a/2\", \"value\": 2}]");
    }

    @Test
    public void addWithLeadingZeroIndex() throws Exception {
        assertRejected("{\"a\": [1, 2, 3]}",
                "[{\"op\": \"add\", \"path\": \"/a/01\", \"value\": 9}]");
    }

    @Test
    public void removeWithLeadingZeroIndex() throws Exception {
        assertRejected("{\"a\": [1, 2, 3]}",
                "[{\"op\": \"remove\", \"path\": \"/a/01\"}]");
    }

    @Test
    public void removeWithSignedIndex() throws Exception {
        assertRejected("{\"a\": [1, 2, 3]}",
                "[{\"op\": \"remove\", \"path\": \"/a/+1\"}]");
    }

    @Test
    public void moveIntoChild() throws Exception {
        assertRejected("{\"a\": {\"b\": 1}}",
                "[{\"op\": \"move\", \"from\": \"/a\", \"path\": \"/a/c\"}]");
    }

    @Test
    public void failedPatchLeavesTargetUnchanged() throws Exception {
        final JsonNode target = MAPPER.readTree("{\"a\": 1}");
        final JacksonJsonPatch patch = patch("[{\"op\": \"replace\", \"path\": \"/a\", \"value\": 2}, "
                + "{\"op\": \"remove\", \"path\": \"/missing\"}]");
        Assertions.assertThrows(Failure.class, () -> patch.apply(target));
        Assertions.assertEquals(MAPPER.readTree("{\"a\": 1}"), target);
    }

    private static void assertPatched(final String expected, final String target, final String patch)
            throws JsonProcessingException {
        Assertions.assertEquals(MAPPER.readTree(expected), patch(patch).apply(MAPPER.readTree(target)));
    }

    private static void assertRejected(final String target, final String patch) throws JsonProcessingException {
        final JacksonJsonPatch jsonPatch = patch(patch);
        final JsonNode targetNode = MAPPER.readTree(target);
        final Failure failure = Assertions.assertThrows(Failure.class, () -> jsonPatch.apply(targetNode));
        Assertions.assertEquals(HttpResponseCodes.SC_CONFLICT, failure.getErrorCode());
    }

    private static JacksonJsonPatch patch(final String patch) throws JsonProcessingException {
        return new JacksonJsonPatch(MAPPER.readValue(patch, ArrayNode.class));
    }
}
