/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.cdi;

import java.lang.annotation.Annotation;
import java.lang.reflect.Parameter;
import java.lang.reflect.Type;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.inject.AmbiguousResolutionException;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.spi.Annotated;
import jakarta.enterprise.inject.spi.AnnotatedField;
import jakarta.enterprise.inject.spi.AnnotatedMethod;
import jakarta.enterprise.inject.spi.AnnotatedParameter;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.InjectionPoint;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.Encoded;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.MatrixParam;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

import org.jboss.resteasy.cdi.i18n.Messages;
import org.jboss.resteasy.core.FormInjector;
import org.jboss.resteasy.core.extractors.ParameterExtractors;
import org.jboss.resteasy.core.extractors.RequestParameterExtractor;
import org.jboss.resteasy.spi.HttpRequest;
import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.jboss.resteasy.spi.util.Types;

/**
 * Creates the values of the beans for injection points qualified with a Jakarta REST parameter annotation, such as
 * {@link QueryParam @QueryParam}, from the current request. One instance exists for each container, and caches the
 * extractors it resolves.
 *
 * @author <a href="mailto:jperkins@redhat.com">James R. Perkins</a>
 */
final class ParameterBeans {
    private final Map<CacheKey, RequestParameterExtractor> extractorCache = new ConcurrentHashMap<>();
    private final Map<Class<?>, FormInjector> formInjectorCache = new ConcurrentHashMap<>();

    /**
     * Creates the value for the injection point.
     *
     * @param lookup         the lookup of the synthetic bean, whose {@code @Dependent} instances are destroyed with it
     * @param injectionPoint the injection point
     * @param qualifier      the parameter annotation the injection point is qualified with
     *
     * @return the value, or {@code null} if there is no current request or the type cannot be extracted
     */
    Object create(final Instance<Object> lookup, final InjectionPoint injectionPoint,
            final Class<? extends Annotation> qualifier) {
        if (qualifier == BeanParam.class) {
            return beanParam(lookup, injectionPoint);
        }
        final Annotation param = findAnnotation(injectionPoint, qualifier);
        final String name = resolveName(injectionPoint.getAnnotated(), value(param), qualifier);
        return extractParam(injectionPoint, qualifier, name);
    }

    /**
     * Creates a {@link BeanParam @BeanParam} aggregator. If the aggregator is a bean, CDI creates it through the
     * lookup, so a {@code @Dependent} instance is destroyed with the injection target. Otherwise RESTEasy creates it.
     */
    private Object beanParam(final Instance<Object> lookup, final InjectionPoint injectionPoint) {
        if (!(injectionPoint.getType() instanceof Class<?> beanParamClass)) {
            return null;
        }
        final Instance<?> candidates = lookup.select(beanParamClass);
        final Bean<?> bean = findBeanParamBean(lookup.select(BeanManager.class).get(), beanParamClass, candidates);
        if (bean != null) {
            return candidates.handlesStream()
                    .filter(handle -> handle.getBean().equals(bean))
                    .findFirst()
                    .orElseThrow()
                    .get();
        }
        final ResteasyProviderFactory rpf = ResteasyProviderFactory.getInstance();
        final HttpRequest request = rpf.getContextData(HttpRequest.class);
        if (request == null) {
            return null;
        }
        final FormInjector formInjector = formInjectorCache.computeIfAbsent(beanParamClass,
                (ignored) -> new FormInjector(beanParamClass, rpf));
        return formInjector.inject(request, null, false);
    }

    /**
     * Extracts a parameter value from the current HTTP request for the given injection point. The
     * {@link RequestParameterExtractor} is resolved once and cached for subsequent requests.
     *
     * @param injectionPoint the CDI injection point requesting the value
     * @param annotationType the parameter annotation type (e.g. {@code QueryParam.class})
     * @param paramName      the resolved parameter name
     *
     * @return the extracted and converted parameter value, or {@code null} if the request or type is unavailable
     */
    private Object extractParam(final InjectionPoint injectionPoint, final Class<? extends Annotation> annotationType,
            final String paramName) {
        final Type genericType = injectionPoint.getType();
        final ResteasyProviderFactory rpf = ResteasyProviderFactory.getInstance();
        final HttpRequest request = rpf.getContextData(HttpRequest.class);
        if (request == null) {
            return null;
        }
        final Class<?> rawType = Types.getRawTypeNoException(genericType);
        if (rawType == null) {
            return null;
        }
        final Bean<?> bean = injectionPoint.getBean();
        final boolean encode = injectionPoint.getAnnotated().isAnnotationPresent(Encoded.class) ||
                (bean != null && bean.getBeanClass().isAnnotationPresent(Encoded.class));
        final String defaultValue = findDefaultValue(injectionPoint.getAnnotated());
        // The qualifiers do not include annotations such as @Separator, which the extractor requires
        final Set<Annotation> annotations = new HashSet<>(injectionPoint.getQualifiers());
        annotations.addAll(injectionPoint.getAnnotated().getAnnotations());
        // For a setter method, the annotations are on the method rather than the parameter
        if (injectionPoint.getAnnotated() instanceof AnnotatedParameter<?> parameter
                && parameter.getDeclaringCallable() instanceof AnnotatedMethod<?> method) {
            annotations.addAll(method.getAnnotations());
        }
        final CacheKey key = new CacheKey(annotationType, paramName, genericType, encode, defaultValue, annotations);
        final RequestParameterExtractor extractor = extractorCache.computeIfAbsent(key,
                (current) -> ParameterExtractors.of(rawType, genericType, annotations, encode,
                        paramName, defaultValue, annotationType, rpf));
        return extractor.extract(request);
    }

    /**
     * Resolves the bean of a {@link BeanParam @BeanParam} aggregator from the beans of the instance. If subclasses of
     * the aggregator are beans as well, the bean of the aggregator itself is used, see
     * {@link BeanManagerSupport#findBean(BeanManager, Type, Set)}.
     *
     * @param beanManager    the bean manager
     * @param beanParamClass the aggregator type
     * @param candidates     the instance of the aggregator type
     *
     * @return the bean or {@code null} if RESTEasy creates the aggregator
     */
    private static Bean<?> findBeanParamBean(final BeanManager beanManager, final Class<?> beanParamClass,
            final Instance<?> candidates) {
        if (candidates.isUnsatisfied()) {
            return null;
        }
        final Set<Bean<?>> beans = new HashSet<>();
        candidates.handlesStream().forEach(handle -> beans.add(handle.getBean()));
        try {
            return BeanManagerSupport.findBean(beanManager, beanParamClass, beans);
        } catch (AmbiguousResolutionException e) {
            // None of the beans is the aggregator itself, e.g. it is @Vetoed while subclasses of it are beans
            return null;
        }
    }

    private static String findDefaultValue(final Annotated annotated) {
        if (annotated instanceof AnnotatedParameter<?> annotatedParameter) {
            final Parameter parameter = annotatedParameter.getJavaParameter();
            DefaultValue defaultValue = parameter.getAnnotation(DefaultValue.class);
            if (defaultValue != null) {
                return defaultValue.value();
            }
            // Let's see if this parent member is a method, if so check for the annotation on there
            if (annotatedParameter.getDeclaringCallable() instanceof AnnotatedMethod<?> annotatedMethod) {
                defaultValue = annotatedMethod.getAnnotation(DefaultValue.class);
                if (defaultValue != null) {
                    return defaultValue.value();
                }
            }
        } else if (annotated instanceof AnnotatedField<?> annotatedField) {
            final DefaultValue defaultValue = annotatedField.getAnnotation(DefaultValue.class);
            if (defaultValue != null) {
                return defaultValue.value();
            }
        }
        return null;
    }

    private static String resolveName(final Annotated annotated, final String definedName,
            final Class<? extends Annotation> annotationType) {
        // If the name is not defined on the annotation, attempt to resolve the name from the parameter or field
        if (definedName.isBlank()) {
            if (annotated instanceof AnnotatedParameter<?> annotatedParameter) {
                final Parameter parameter = annotatedParameter.getJavaParameter();
                // Check if the annotation is on the parameter itself, rather than on its setter method
                if (isAnnotated(parameter, annotationType)) {
                    if (parameter.isNamePresent()) {
                        return parameter.getName();
                    }
                } else {
                    // Let's see if this parent member is a method, if so check for the annotation on there
                    if (annotatedParameter.getDeclaringCallable() instanceof AnnotatedMethod<?> annotatedMethod) {
                        final String methodName = annotatedMethod.getJavaMember().getName();
                        final int len = methodName.length();
                        if (len > 3 && methodName.startsWith("set")) {
                            if (len == 4) {
                                return String.valueOf(Character.toLowerCase(methodName.charAt(3)));
                            }
                            return Character.toLowerCase(methodName.charAt(3)) + methodName.substring(4);
                        }
                    }
                }
            } else if (annotated instanceof AnnotatedField<?> annotatedField) {
                return annotatedField.getJavaMember().getName();
            }
            throw Messages.MESSAGES.cannotResolveParamName(annotationType.getName(), definedName);
        }
        return definedName;
    }

    /**
     * Checks if the parameter declares the Jakarta REST parameter annotation, or the RESTEasy parameter annotation
     * whose equivalent it is. A RESTEasy parameter annotation is only replaced by its Jakarta REST equivalent in the
     * CDI metadata, not on the Java parameter.
     */
    private static boolean isAnnotated(final Parameter parameter, final Class<? extends Annotation> annotationType) {
        for (Annotation annotation : parameter.getAnnotations()) {
            final Class<? extends Annotation> type = annotation.annotationType();
            if (type == annotationType || ParameterAnnotations.jakartaEquivalent(type.getName()) == annotationType) {
                return true;
            }
        }
        return false;
    }

    private static Annotation findAnnotation(final InjectionPoint ip,
            final Class<? extends Annotation> annotationType) {
        for (Annotation annotation : ip.getQualifiers()) {
            if (annotation.annotationType() == annotationType) {
                return annotation;
            }
        }
        throw Messages.MESSAGES.failedToFindAnnotation(annotationType.getName(), ip.getAnnotated().toString());
    }

    /**
     * Returns the parameter name the annotation declares.
     */
    private static String value(final Annotation param) {
        if (param instanceof CookieParam cookie) {
            return cookie.value();
        }
        if (param instanceof FormParam form) {
            return form.value();
        }
        if (param instanceof HeaderParam header) {
            return header.value();
        }
        if (param instanceof MatrixParam matrix) {
            return matrix.value();
        }
        if (param instanceof PathParam path) {
            return path.value();
        }
        if (param instanceof QueryParam query) {
            return query.value();
        }
        throw new IllegalArgumentException(param.toString());
    }

    private record CacheKey(Class<? extends Annotation> annotationType, String paramName, Type type, boolean encode,
            String defaultValue, Set<Annotation> annotations) {
    }
}
