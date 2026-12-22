/*
 * JBoss, Home of Professional Open Source.
 *
 * Copyright 2023 Red Hat, Inc., and individual contributors
 * as indicated by the @author tags.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jboss.resteasy.plugins.providers.jackson._private;

import java.lang.invoke.MethodHandles;

import jakarta.ws.rs.BadRequestException;

import org.jboss.logging.BasicLogger;
import org.jboss.logging.Logger;
import org.jboss.logging.annotations.Cause;
import org.jboss.logging.annotations.LogMessage;
import org.jboss.logging.annotations.Message;
import org.jboss.logging.annotations.MessageLogger;
import org.jboss.logging.annotations.Property;
import org.jboss.resteasy.resteasy_jaxrs.i18n.LoggingSupport;
import org.jboss.resteasy.spi.Failure;
import org.jboss.resteasy.spi.HttpResponseCodes;

/**
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 */
@MessageLogger(projectCode = "RESTEASY-JACKSON")
public interface JacksonLogger extends BasicLogger {

    JacksonLogger LOGGER = LoggingSupport.getMessageLogger(MethodHandles.lookup(), JacksonLogger.class,
            "org.jboss.resteasy.plugins.providers.jackson");

    /**
     * Returns a message indicating the data could not be deserialized.
     *
     * @return a message indicating the data could not be deserialized
     */
    // Note we must use Message.NONE here. Otherwise, a prefix is added, and we do not want to expose where this is
    // coming from in the response.
    @Message(id = Message.NONE, value = "Not able to deserialize data provided.")
    String cannotDeserialize();

    /**
     * Logs a message indicating the data could not be deserialized.
     *
     * @param cause the cause of the error
     */
    @LogMessage(level = Logger.Level.ERROR)
    @Message(id = 100, value = "Not able to deserialize data provided")
    void logCannotDeserialize(@Cause Throwable cause);

    // The resteasy-jackson-provider project has the same project code and uses the IDs 100 and 200-216. Do not use those
    // IDs for different messages.
    /**
     * Creates an exception indicating a valid patch could not be applied to the target resource. The message is sent to
     * the client, so it does not include the reason.
     *
     * @return the exception, with a status of 409
     */
    @Message(id = 120, value = "The patch could not be applied to the target resource")
    @Property(name = "errorCode", intValue = HttpResponseCodes.SC_CONFLICT)
    Failure patchNotApplied();

    @Message(id = 121, value = "Unknown patch operation %s")
    BadRequestException unknownPatchOperation(String op);

    @Message(id = 122, value = "Patch operation is missing field '%s'")
    BadRequestException missingField(String field);

    @Message(id = 123, value = "Operation at index %d is not an object")
    BadRequestException operationNotObject(int index);

    @Message(id = 124, value = "Invalid JSON Pointer in '%s': %s")
    BadRequestException invalidJsonPointer(String field, String value);

    @Message(id = 125, value = "A JSON Patch document must be an array")
    BadRequestException patchNotArray();
}
