package org.jboss.resteasy.test.security.resource;

import java.security.cert.X509Certificate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * Returns the subject of the client certificate of the request, or {@code none} if the client did not send one.
 */
@Path("/certificate")
public class ClientCertificateResource {

    @GET
    public String subject(final HttpServletRequest request) {
        final X509Certificate[] certificates = (X509Certificate[]) request
                .getAttribute("jakarta.servlet.request.X509Certificate");
        if (certificates == null || certificates.length == 0) {
            return "none";
        }
        return certificates[0].getSubjectX500Principal().getName();
    }
}
