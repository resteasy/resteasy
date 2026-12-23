/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.plugins.providers.jackson;

import java.util.function.Function;

import jakarta.ws.rs.BadRequestException;

import org.jboss.resteasy.plugins.providers.jackson._private.JacksonLogger;
import org.jboss.resteasy.spi.Failure;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NumericNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * JSON Patch (RFC 6902) implementation using pure Jackson.
 * <p>
 * The HTTP status for a patch that fails is one of the following:
 * </p>
 * <ul>
 * <li>409 (Conflict) - a valid patch that cannot be applied, including a test operation that does not match</li>
 * <li>400 (Bad Request) - a malformed patch</li>
 * </ul>
 *
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
class JacksonJsonPatch implements Function<JsonNode, JsonNode> {

    private final ArrayNode operations;

    /**
     * Constructs a JSON Patch from an array of operations.
     *
     * @param operations the patch operations as a JsonNode array
     */
    JacksonJsonPatch(final ArrayNode operations) {
        this.operations = operations;
    }

    /**
     * Applies this patch to the target document per RFC 6902.
     * <p>
     * Operations are applied sequentially and atomically - if any operation fails, the entire patch is rejected
     * and the target remains unchanged.
     * </p>
     *
     * @param target the target document to patch
     * @return the patched document
     * @throws Failure             with status 409 if an operation cannot be applied to the document
     * @throws BadRequestException if an operation is malformed
     */
    @Override
    public JsonNode apply(final JsonNode target) {
        // Deep copy to preserve transactional semantics (all-or-nothing on failure)
        JsonNode current = target.deepCopy();

        for (int i = 0; i < operations.size(); i++) {
            final JsonNode operation = operations.get(i);

            if (!operation.isObject()) {
                throw JacksonLogger.LOGGER.operationNotObject(i);
            }

            final JsonNode opNode = operation.get("op");
            if (opNode == null || !opNode.isTextual()) {
                throw JacksonLogger.LOGGER.missingField("op");
            }

            final String op = opNode.asText();
            current = applyOperation(current, operation, op);
        }

        return current;
    }

    private JsonNode applyOperation(final JsonNode target, final JsonNode operation, final String op) {
        switch (op) {
            case "add":
                return applyAdd(target, operation);
            case "remove":
                return applyRemove(target, operation);
            case "replace":
                return applyReplace(target, operation);
            case "move":
                return applyMove(target, operation);
            case "copy":
                return applyCopy(target, operation);
            case "test":
                return applyTest(target, operation);
            default:
                throw JacksonLogger.LOGGER.unknownPatchOperation(op);
        }
    }

    private JsonNode applyAdd(final JsonNode target, final JsonNode operation) {
        final JsonPointer path = getPointer(operation, "path");
        final JsonNode value = getValue(operation);

        return addValue(target, path, value);
    }

    private JsonNode applyRemove(final JsonNode target, final JsonNode operation) {
        final JsonPointer path = getPointer(operation, "path");

        if (path.toString().isEmpty()) {
            JacksonLogger.LOGGER.debug("Cannot apply the patch, the root cannot be removed");
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        return removeValue(target, path);
    }

    private JsonNode applyReplace(final JsonNode target, final JsonNode operation) {
        final JsonPointer path = getPointer(operation, "path");
        final JsonNode value = getValue(operation);

        // Replace is remove + add, but must verify path exists first
        final JsonNode existing = target.at(path);
        if (existing.isMissingNode()) {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, path does not exist: %s", path);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        // The root has no parent to remove it from, so the value becomes the document
        if (path.toString().isEmpty()) {
            return value;
        }

        final JsonNode afterRemove = removeValue(target, path);
        return addValue(afterRemove, path, value);
    }

    private JsonNode applyMove(final JsonNode target, final JsonNode operation) {
        final JsonPointer from = getPointer(operation, "from");
        final JsonPointer path = getPointer(operation, "path");

        // Check if 'from' is a proper prefix of 'path'
        if (path.toString().startsWith(from.toString() + "/")) {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, cannot move '%s' to a child of itself: %s", from, path);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        // Get the value to move
        final JsonNode value = target.at(from);
        if (value.isMissingNode()) {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, source path does not exist: %s", from);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        // Moving a value to its own location has no effect. This includes the root, which cannot be removed.
        if (from.equals(path)) {
            return target;
        }

        // Remove from source, add to destination
        final JsonNode afterRemove = removeValue(target, from);
        return addValue(afterRemove, path, value);
    }

    private JsonNode applyCopy(final JsonNode target, final JsonNode operation) {
        final JsonPointer from = getPointer(operation, "from");
        final JsonPointer path = getPointer(operation, "path");

        // Get the value to copy
        final JsonNode value = target.at(from);
        if (value.isMissingNode()) {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, source path does not exist: %s", from);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        return addValue(target, path, value.deepCopy());
    }

    private JsonNode applyTest(final JsonNode target, final JsonNode operation) {
        final JsonPointer path = getPointer(operation, "path");
        final JsonNode expectedValue = getValue(operation);

        final JsonNode actualValue = target.at(path);

        if (!actualValue.equals(JacksonJsonPatch::compareValues, expectedValue)) {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, value does not match at path: %s", path);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        return target; // Test doesn't modify the document
    }

    private JsonNode addValue(final JsonNode target, final JsonPointer path, final JsonNode value) {
        if (path.toString().isEmpty()) {
            // Adding to root replaces the entire document
            return value;
        }

        final JsonPointer parentPath = path.head();
        final String fieldName = getLastSegment(path);

        JsonNode parent = target.at(parentPath);

        if (parent.isMissingNode()) {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, parent path does not exist: %s", parentPath);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        if (parent.isObject()) {
            ((ObjectNode) parent).set(fieldName, value);
        } else if (parent.isArray()) {
            final ArrayNode array = (ArrayNode) parent;
            if ("-".equals(fieldName)) {
                array.add(value);
            } else {
                // An index that is not valid, such as one with a leading zero, is -1
                final int index = path.last().getMatchingIndex();
                if (index < 0 || index > array.size()) {
                    JacksonLogger.LOGGER.debugf("Cannot apply the patch, array index is not valid or out of bounds: %s", path);
                    throw JacksonLogger.LOGGER.patchNotApplied();
                }
                array.insert(index, value);
            }
        } else {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, parent is not an object or array: %s", parentPath);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        return target;
    }

    private JsonNode removeValue(final JsonNode target, final JsonPointer path) {
        final JsonPointer parentPath = path.head();
        final String fieldName = getLastSegment(path);

        final JsonNode parent = target.at(parentPath);

        if (parent.isMissingNode()) {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, parent path does not exist: %s", parentPath);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        if (parent.isObject()) {
            final ObjectNode obj = (ObjectNode) parent;
            if (!obj.has(fieldName)) {
                JacksonLogger.LOGGER.debugf("Cannot apply the patch, path does not exist: %s", path);
                throw JacksonLogger.LOGGER.patchNotApplied();
            }
            obj.remove(fieldName);
        } else if (parent.isArray()) {
            final ArrayNode array = (ArrayNode) parent;
            // An index that is not valid, such as one with a leading zero, is -1
            final int index = path.last().getMatchingIndex();
            if (index < 0 || index >= array.size()) {
                JacksonLogger.LOGGER.debugf("Cannot apply the patch, array index is not valid or out of bounds: %s", path);
                throw JacksonLogger.LOGGER.patchNotApplied();
            }
            array.remove(index);
        } else {
            JacksonLogger.LOGGER.debugf("Cannot apply the patch, parent is not an object or array: %s", parentPath);
            throw JacksonLogger.LOGGER.patchNotApplied();
        }

        return target;
    }

    private JsonPointer getPointer(final JsonNode operation, final String field) {
        final JsonNode pathNode = operation.get(field);
        if (pathNode == null || !pathNode.isTextual()) {
            throw JacksonLogger.LOGGER.missingField(field);
        }
        try {
            return JsonPointer.compile(pathNode.asText());
        } catch (IllegalArgumentException e) {
            throw JacksonLogger.LOGGER.invalidJsonPointer(field, pathNode.asText());
        }
    }

    private JsonNode getValue(final JsonNode operation) {
        final JsonNode value = operation.get("value");
        if (value == null) {
            throw JacksonLogger.LOGGER.missingField("value");
        }
        return value;
    }

    private String getLastSegment(final JsonPointer pointer) {
        return pointer.last().getMatchingProperty();
    }

    /**
     * Compares two values that are not containers. Numbers are compared by value, so {@code 1} and {@code 1.0} are equal.
     *
     * @return {@code 0} if the values are equal, otherwise a non-zero value
     */
    private static int compareValues(final JsonNode a, final JsonNode b) {
        if (a.equals(b)) {
            return 0;
        }
        // A number too large for a double is parsed as infinity, which has no decimal value
        if (a instanceof NumericNode && b instanceof NumericNode) {
            final NumericNode n1 = (NumericNode) a;
            final NumericNode n2 = (NumericNode) b;
            if (!n1.isNaN() && !n2.isNaN()) {
                return n1.decimalValue().compareTo(n2.decimalValue());
            }
        }
        return 1;
    }
}
