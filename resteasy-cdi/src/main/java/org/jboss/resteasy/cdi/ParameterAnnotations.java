/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.cdi;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.enterprise.util.AnnotationLiteral;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.MatrixParam;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

/**
 * The Jakarta REST parameter annotations, such as {@link QueryParam @QueryParam}, which are CDI qualifiers, and the
 * RESTEasy parameter annotations ({@code org.jboss.resteasy.annotations.jaxrs.*Param}), whose qualifier is their
 * Jakarta REST equivalent. Annotations are looked up by the name of their type, as a build compatible extension
 * reads annotations without loading their classes.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 */
final class ParameterAnnotations {
    /**
     * The Jakarta REST parameter annotations, which are CDI qualifiers matched on the annotation alone.
     */
    static final List<Class<? extends Annotation>> QUALIFIERS = List.of(
            BeanParam.class,
            CookieParam.class,
            FormParam.class,
            HeaderParam.class,
            MatrixParam.class,
            PathParam.class,
            QueryParam.class);

    private static final Set<String> QUALIFIER_NAMES = QUALIFIERS.stream()
            .map(Class::getName)
            .collect(Collectors.toUnmodifiableSet());
    private static final Map<String, Class<? extends Annotation>> JAKARTA_EQUIVALENTS = Map.of(
            org.jboss.resteasy.annotations.jaxrs.CookieParam.class.getName(), CookieParam.class,
            org.jboss.resteasy.annotations.jaxrs.FormParam.class.getName(), FormParam.class,
            org.jboss.resteasy.annotations.jaxrs.HeaderParam.class.getName(), HeaderParam.class,
            org.jboss.resteasy.annotations.jaxrs.MatrixParam.class.getName(), MatrixParam.class,
            org.jboss.resteasy.annotations.jaxrs.PathParam.class.getName(), PathParam.class,
            org.jboss.resteasy.annotations.jaxrs.QueryParam.class.getName(), QueryParam.class);

    private ParameterAnnotations() {
    }

    /**
     * Checks if the annotation type is a Jakarta REST parameter annotation.
     *
     * @param name the name of the annotation type
     *
     * @return {@code true} if the annotation is one of the {@link #QUALIFIERS}
     */
    static boolean isQualifier(final String name) {
        return QUALIFIER_NAMES.contains(name);
    }

    /**
     * Checks if the annotation type is a Jakarta REST or a RESTEasy parameter annotation.
     *
     * @param name the name of the annotation type
     *
     * @return {@code true} if the annotation is a Jakarta REST or a RESTEasy parameter annotation
     */
    static boolean isParameterAnnotation(final String name) {
        return isQualifier(name) || JAKARTA_EQUIVALENTS.containsKey(name);
    }

    /**
     * Returns the Jakarta REST equivalent of a RESTEasy parameter annotation type.
     *
     * @param name the name of the annotation type
     *
     * @return the Jakarta REST annotation type, or {@code null} if the type is not a RESTEasy parameter annotation
     */
    static Class<? extends Annotation> jakartaEquivalent(final String name) {
        return JAKARTA_EQUIVALENTS.get(name);
    }

    /**
     * Returns the Jakarta REST equivalent of a RESTEasy parameter annotation, with the same value.
     *
     * @param annotation the annotation
     *
     * @return the Jakarta REST annotation, or {@code null} if the annotation is not a RESTEasy parameter annotation
     */
    static Annotation jakartaEquivalent(final Annotation annotation) {
        if (annotation instanceof org.jboss.resteasy.annotations.jaxrs.CookieParam cookie) {
            return new CookieParamLiteral(cookie.value());
        }
        if (annotation instanceof org.jboss.resteasy.annotations.jaxrs.FormParam form) {
            return new FormParamLiteral(form.value());
        }
        if (annotation instanceof org.jboss.resteasy.annotations.jaxrs.HeaderParam header) {
            return new HeaderParamLiteral(header.value());
        }
        if (annotation instanceof org.jboss.resteasy.annotations.jaxrs.MatrixParam matrix) {
            return new MatrixParamLiteral(matrix.value());
        }
        if (annotation instanceof org.jboss.resteasy.annotations.jaxrs.PathParam path) {
            return new PathParamLiteral(path.value());
        }
        if (annotation instanceof org.jboss.resteasy.annotations.jaxrs.QueryParam query) {
            return new QueryParamLiteral(query.value());
        }
        return null;
    }

    @SuppressWarnings("ClassExplicitlyAnnotation")
    private static class CookieParamLiteral extends AnnotationLiteral<CookieParam> implements CookieParam {
        private final String value;

        private CookieParamLiteral(final String value) {
            this.value = value;
        }

        @Override
        public String value() {
            return value;
        }
    }

    @SuppressWarnings("ClassExplicitlyAnnotation")
    private static class FormParamLiteral extends AnnotationLiteral<FormParam> implements FormParam {
        private final String value;

        private FormParamLiteral(final String value) {
            this.value = value;
        }

        @Override
        public String value() {
            return value;
        }
    }

    @SuppressWarnings("ClassExplicitlyAnnotation")
    private static class HeaderParamLiteral extends AnnotationLiteral<HeaderParam> implements HeaderParam {
        private final String value;

        private HeaderParamLiteral(final String value) {
            this.value = value;
        }

        @Override
        public String value() {
            return value;
        }
    }

    @SuppressWarnings("ClassExplicitlyAnnotation")
    private static class MatrixParamLiteral extends AnnotationLiteral<MatrixParam> implements MatrixParam {
        private final String value;

        private MatrixParamLiteral(final String value) {
            this.value = value;
        }

        @Override
        public String value() {
            return value;
        }
    }

    @SuppressWarnings("ClassExplicitlyAnnotation")
    private static class PathParamLiteral extends AnnotationLiteral<PathParam> implements PathParam {
        private final String value;

        private PathParamLiteral(final String value) {
            this.value = value;
        }

        @Override
        public String value() {
            return value;
        }
    }

    @SuppressWarnings("ClassExplicitlyAnnotation")
    private static class QueryParamLiteral extends AnnotationLiteral<QueryParam> implements QueryParam {
        private final String value;

        private QueryParamLiteral(final String value) {
            this.value = value;
        }

        @Override
        public String value() {
            return value;
        }
    }
}
