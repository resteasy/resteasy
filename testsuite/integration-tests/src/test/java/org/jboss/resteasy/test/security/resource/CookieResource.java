package org.jboss.resteasy.test.security.resource;

import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;

/**
 * Sets a cookie, and returns the value of the cookie a request sends.
 */
@Path("/cookie")
public class CookieResource {
    static final String NAME = "identity-cookie";

    /**
     * Returns a response which sets the cookie to {@code 1}.
     */
    @GET
    @Path("set")
    public Response set() {
        return Response.ok("set")
                .cookie(new NewCookie.Builder(NAME).value("1").path("/").build())
                .build();
    }

    /**
     * Returns the value of the cookie the request sent, or {@code none} if it did not send one.
     */
    @GET
    @Path("echo")
    public String echo(@CookieParam(NAME) final String value) {
        return value == null ? "none" : value;
    }
}
