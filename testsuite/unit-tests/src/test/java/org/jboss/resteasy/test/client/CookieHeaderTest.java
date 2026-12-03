package org.jboss.resteasy.test.client;

import java.net.URI;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.client.jaxrs.ResteasyClientBuilder;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import dev.resteasy.junit.extension.annotations.RequestPath;
import dev.resteasy.junit.extension.annotations.RestBootstrap;
import dev.resteasy.junit.extension.annotations.RestResource;

/**
 * Tests the {@code Cookie} request header the client sends for a cookie it received in a {@code Set-Cookie} header.
 */
@RestBootstrap(CookieHeaderTest.CookieResource.class)
class CookieHeaderTest {

    /**
     * Checks that a cookie set with a {@code Version} attribute is sent as {@code name=value}.
     */
    @Test
    void versionCookieSentAsNameValue(@RestResource @RequestPath("cookie") final URI uri) {
        Assertions.assertEquals("session=abc", sendCookie(uri, "session=abc;Version=1;Path=/"));
    }

    /**
     * Checks that a cookie set with a {@code Max-Age} attribute and no {@code Expires} attribute is sent as
     * {@code name=value}.
     */
    @Test
    void maxAgeCookieSentAsNameValue(@RestResource @RequestPath("cookie") final URI uri) {
        Assertions.assertEquals("session=abc", sendCookie(uri, "session=abc; Max-Age=3600; Path=/"));
    }

    /**
     * Receives the given {@code Set-Cookie} header, then returns the {@code Cookie} header of the next request.
     */
    private static String sendCookie(final URI uri, final String setCookie) {
        try (Client client = ((ResteasyClientBuilder) ClientBuilder.newBuilder()).enableCookieManagement().build()) {
            try (Response response = client.target(uri).path("set").queryParam("header", setCookie).request().get()) {
                Assertions.assertEquals(200, response.getStatus());
            }
            try (Response response = client.target(uri).path("echo").request().get()) {
                Assertions.assertEquals(200, response.getStatus());
                return response.readEntity(String.class);
            }
        }
    }

    @Path("/cookie")
    public static class CookieResource {

        /**
         * Returns a response with the given {@code Set-Cookie} header, written as is.
         */
        @GET
        @Path("set")
        public Response set(@QueryParam("header") final String header) {
            return Response.ok("set").header(HttpHeaders.SET_COOKIE, header).build();
        }

        /**
         * Returns the {@code Cookie} header of the request, or {@code none} if it has none.
         */
        @GET
        @Path("echo")
        public String echo(@HeaderParam(HttpHeaders.COOKIE) final String cookie) {
            return cookie == null ? "none" : cookie;
        }
    }
}
