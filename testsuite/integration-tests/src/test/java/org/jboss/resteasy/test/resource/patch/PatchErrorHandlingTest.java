package org.jboss.resteasy.test.resource.patch;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import jakarta.json.Json;
import jakarta.json.JsonStructure;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.resteasy.plugins.server.servlet.ResteasyContextParameters;
import org.jboss.resteasy.spi.HttpResponseCodes;
import org.jboss.resteasy.utils.PortProviderUtil;
import org.jboss.resteasy.utils.TestUtil;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.wildfly.arquillian.junit.annotations.RequiresModule;

@ExtendWith(ArquillianExtension.class)
@RunAsClient
public class PatchErrorHandlingTest {
    private static final String JACKSON_DEPLOYMENT = "PatchErrorHandlingJackson";

    static Client client;

    @BeforeAll
    public static void setup() {
        client = ClientBuilder.newClient();
    }

    @AfterAll
    public static void close() {
        client.close();
        client = null;
    }

    @Deployment
    public static Archive<?> deploy() {
        WebArchive war = TestUtil.prepareArchive(PatchErrorHandlingTest.class.getSimpleName());
        return TestUtil.finishContainerPrepare(war, null, StudentResource.class, Student.class);
    }

    /**
     * Deployment with Jackson set as the preferred JSON provider, which activates the Jackson PATCH filter.
     */
    @Deployment(name = JACKSON_DEPLOYMENT)
    public static Archive<?> deployJackson() {
        WebArchive war = TestUtil.prepareArchive(JACKSON_DEPLOYMENT);
        return TestUtil.finishContainerPrepare(war,
                Map.of(ResteasyContextParameters.RESTEASY_PREFER_JACKSON_OVER_JSONB, "true"), StudentResource.class,
                Student.class);
    }

    private String generateURL(String path) {
        return PortProviderUtil.generateURL(path, PatchErrorHandlingTest.class.getSimpleName());
    }

    /**
     * @tpTestDetails When the server determines that the patch document provided by the client is not properly formatted,
     *                it SHOULD return a 400 (Bad Request) response.
     * @tpSince RESTEasy 3.5.0
     */
    @Test
    public void testMalformedPatchDocument() throws Exception {
        WebTarget base = client.target(generateURL("/students"));
        Student newStudent = new Student().setId(1L).setFirstName("Taylor").setSchool("school1");
        base.request().post(Entity.entity(newStudent, MediaType.APPLICATION_JSON_TYPE));

        WebTarget patchTarget = client.target(generateURL("/students/1"));
        jakarta.json.JsonArray patchRequest = Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("op", "copyyy").add("from", "/firstName").add("path", "/lastName").build())
                .build();
        Response res = patchTarget.request()
                .build(HttpMethod.PATCH, Entity.entity(patchRequest, MediaType.APPLICATION_JSON_PATCH_JSON)).invoke();
        Assertions.assertEquals(HttpResponseCodes.SC_BAD_REQUEST, res.getStatus());
    }

    /**
     * @tpTestDetails Client sends PATCH request in the format which is not supported for the resource.
     *                Server should return 415 (Unsupported media type)
     * @tpSince RESTEasy 3.5.0
     */
    @Test
    public void testUnsupportedPatchDocument() throws Exception {
        WebTarget patchTarget = client.target(generateURL("/students/1"));
        Student student = new Student().setFirstName("test");
        Response res = patchTarget.request().build(HttpMethod.PATCH, Entity.entity(student, MediaType.APPLICATION_JSON_TYPE))
                .invoke();
        Assertions.assertEquals(HttpResponseCodes.SC_UNSUPPORTED_MEDIA_TYPE, res.getStatus());
    }

    /**
     * @tpTestDetails Client sends valid Patch request with with valid format descriptor, but the resource doesn't exists.
     *                Server should return 404 (Not found).
     * @tpSince RESTEasy 3.5.0
     */
    @Test
    public void testResourceNotFound() throws Exception {
        WebTarget base = client.target(generateURL("/students"));
        Student newStudent = new Student().setId(1L).setFirstName("Taylor").setSchool("school1");
        base.request().post(Entity.entity(newStudent, MediaType.APPLICATION_JSON_TYPE));

        WebTarget patchTarget = client.target(generateURL("/students/1088"));
        jakarta.json.JsonArray patchRequest = Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("op", "copy").add("from", "/firstName").add("path", "/lastName").build())
                .build();
        Response res = patchTarget.request()
                .build(HttpMethod.PATCH, Entity.entity(patchRequest, MediaType.APPLICATION_JSON_PATCH_JSON)).invoke();
        Assertions.assertEquals(HttpResponseCodes.SC_NOT_FOUND, res.getStatus());
    }

    /**
     * @tpTestDetails Client sends Patch request to patch property of the object which doesn't exists.
     *                Server should return 409 (Conflict)
     * @tpSince RESTEasy 3.5.0
     */
    @Test
    public void testConflictingState() throws Exception {
        WebTarget base = client.target(generateURL("/students"));
        Student newStudent = new Student().setId(1L).setFirstName("Taylor").setSchool("school1");
        base.request().post(Entity.entity(newStudent, MediaType.APPLICATION_JSON_TYPE));

        WebTarget patchTarget = client.target(generateURL("/students/1"));
        jakarta.json.JsonArray patchRequest = Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("op", "replace").add("path", "/wrongProperty").add("value", "John").build())
                .build();
        Response res = patchTarget.request()
                .build(HttpMethod.PATCH, Entity.entity(patchRequest, MediaType.APPLICATION_JSON_PATCH_JSON)).invoke();
        Assertions.assertEquals(HttpResponseCodes.SC_CONFLICT, res.getStatus());
    }

    /**
     * A replace operation on a path which does not exist is a well-formed patch that cannot be applied.
     */
    @Test
    public void jacksonReplaceMissingPath() {
        createJacksonStudent();
        final JsonStructure patch = Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("op", "replace").add("path", "/wrongProperty").add("value", "John"))
                .build();
        assertJacksonPatchStatus(HttpResponseCodes.SC_CONFLICT, patch);
    }

    /**
     * A test operation with a value which does not match is a well-formed patch that cannot be applied.
     */
    @Test
    public void jacksonTestOperationMismatch() {
        createJacksonStudent();
        final JsonStructure patch = Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("op", "test").add("path", "/firstName").add("value", "John"))
                .build();
        assertJacksonPatchStatus(HttpResponseCodes.SC_CONFLICT, patch);
    }

    /**
     * An unknown operation is a malformed patch.
     */
    @Test
    public void jacksonUnknownOperation() {
        createJacksonStudent();
        final JsonStructure patch = Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("op", "copyyy").add("from", "/firstName").add("path", "/lastName"))
                .build();
        assertJacksonPatchStatus(HttpResponseCodes.SC_BAD_REQUEST, patch);
    }

    /**
     * A JSON Patch document must be an array, anything else is a malformed patch.
     */
    @Test
    public void jacksonPatchNotAnArray() {
        createJacksonStudent();
        final JsonStructure patch = Json.createObjectBuilder().add("op", "remove").add("path", "/school").build();
        assertJacksonPatchStatus(HttpResponseCodes.SC_BAD_REQUEST, patch);
    }

    /**
     * A JSON Patch document must be an array, a JSON {@code null} is a malformed patch.
     */
    @RequiresModule(value = "org.jboss.resteasy.resteasy-jackson2-provider", minVersion = "8.0.0.Alpha3")
    @Test
    public void jacksonPatchNull() throws Exception {
        createJacksonStudent();
        Assertions.assertEquals(HttpResponseCodes.SC_BAD_REQUEST,
                sendRawJacksonPatch("null", MediaType.APPLICATION_JSON_PATCH_JSON));
    }

    /**
     * A JSON Patch document which is not valid JSON is a malformed patch.
     */
    @Test
    public void jacksonPatchInvalidJson() throws Exception {
        createJacksonStudent();
        Assertions.assertEquals(HttpResponseCodes.SC_BAD_REQUEST,
                sendRawJacksonPatch("[{\"op\":", MediaType.APPLICATION_JSON_PATCH_JSON));
    }

    /**
     * A JSON Merge Patch document which is not valid JSON is a malformed patch.
     */
    @Test
    public void jacksonMergePatchInvalidJson() throws Exception {
        createJacksonStudent();
        Assertions.assertEquals(HttpResponseCodes.SC_BAD_REQUEST,
                sendRawJacksonPatch("{\"firstName\":", "application/merge-patch+json"));
    }

    private static void createJacksonStudent() {
        final Student student = new Student().setId(1L).setFirstName("Taylor").setSchool("school1");
        try (Response response = client.target(PortProviderUtil.generateURL("/students", JACKSON_DEPLOYMENT)).request()
                .post(Entity.entity(student, MediaType.APPLICATION_JSON_TYPE))) {
            Assertions.assertEquals(HttpResponseCodes.SC_OK, response.getStatus());
        }
    }

    private static void assertJacksonPatchStatus(final int expectedStatus, final JsonStructure patch) {
        try (Response response = client.target(PortProviderUtil.generateURL("/students/1", JACKSON_DEPLOYMENT)).request()
                .build(HttpMethod.PATCH, Entity.entity(patch, MediaType.APPLICATION_JSON_PATCH_JSON)).invoke()) {
            Assertions.assertEquals(expectedStatus, response.getStatus());
        }
    }

    // Uses the Java HttpClient so that no MessageBodyWriter can turn the invalid document into a valid JSON string
    private static int sendRawJacksonPatch(final String body, final String contentType)
            throws IOException, InterruptedException {
        final HttpRequest request = HttpRequest
                .newBuilder(URI.create(PortProviderUtil.generateURL("/students/1", JACKSON_DEPLOYMENT)))
                .header("Content-Type", contentType)
                .header("Accept", MediaType.APPLICATION_JSON)
                .method(HttpMethod.PATCH, HttpRequest.BodyPublishers.ofString(body))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
