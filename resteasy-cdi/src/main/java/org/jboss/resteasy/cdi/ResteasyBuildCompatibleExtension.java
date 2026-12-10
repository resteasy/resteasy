/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.cdi;

import java.lang.annotation.Annotation;
import java.lang.annotation.Inherited;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Predicate;

import jakarta.decorator.Decorator;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.NormalScope;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Default;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Stereotype;
import jakarta.enterprise.inject.build.compatible.spi.AnnotationBuilder;
import jakarta.enterprise.inject.build.compatible.spi.BeanInfo;
import jakarta.enterprise.inject.build.compatible.spi.BuildCompatibleExtension;
import jakarta.enterprise.inject.build.compatible.spi.ClassConfig;
import jakarta.enterprise.inject.build.compatible.spi.DeclarationConfig;
import jakarta.enterprise.inject.build.compatible.spi.Discovery;
import jakarta.enterprise.inject.build.compatible.spi.Enhancement;
import jakarta.enterprise.inject.build.compatible.spi.FieldConfig;
import jakarta.enterprise.inject.build.compatible.spi.MetaAnnotations;
import jakarta.enterprise.inject.build.compatible.spi.MethodConfig;
import jakarta.enterprise.inject.build.compatible.spi.ParameterConfig;
import jakarta.enterprise.inject.build.compatible.spi.Parameters;
import jakarta.enterprise.inject.build.compatible.spi.Registration;
import jakarta.enterprise.inject.build.compatible.spi.Synthesis;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticBeanCreator;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticBeanDisposer;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticComponents;
import jakarta.enterprise.inject.build.compatible.spi.Types;
import jakarta.enterprise.inject.spi.InjectionPoint;
import jakarta.enterprise.lang.model.AnnotationInfo;
import jakarta.enterprise.lang.model.declarations.ClassInfo;
import jakarta.enterprise.lang.model.declarations.DeclarationInfo;
import jakarta.enterprise.lang.model.declarations.FieldInfo;
import jakarta.enterprise.lang.model.declarations.MethodInfo;
import jakarta.enterprise.lang.model.declarations.ParameterInfo;
import jakarta.enterprise.lang.model.types.ParameterizedType;
import jakarta.enterprise.lang.model.types.Type;
import jakarta.enterprise.lang.model.types.TypeVariable;
import jakarta.enterprise.util.Nonbinding;
import jakarta.inject.Inject;
import jakarta.inject.Scope;
import jakarta.inject.Singleton;
import jakarta.interceptor.Interceptor;
import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.MatrixParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.client.ClientResponseFilter;
import jakarta.ws.rs.client.RxInvokerProvider;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.container.DynamicFeature;
import jakarta.ws.rs.container.ResourceContext;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Application;
import jakarta.ws.rs.core.Configurable;
import jakarta.ws.rs.core.Configuration;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Feature;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ContextResolver;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.MessageBodyWriter;
import jakarta.ws.rs.ext.ParamConverterProvider;
import jakarta.ws.rs.ext.Provider;
import jakarta.ws.rs.ext.Providers;
import jakarta.ws.rs.ext.ReaderInterceptor;
import jakarta.ws.rs.ext.RuntimeDelegate;
import jakarta.ws.rs.ext.WriterInterceptor;
import jakarta.ws.rs.sse.Sse;

import org.jboss.resteasy.cdi.i18n.LogMessages;
import org.jboss.resteasy.cdi.i18n.Messages;
import org.jboss.resteasy.core.ResteasyContext;
import org.jboss.resteasy.plugins.providers.RegisterBuiltin;
import org.jboss.resteasy.plugins.providers.sse.SseImpl;
import org.jboss.resteasy.spi.AsyncClientResponseProvider;
import org.jboss.resteasy.spi.AsyncResponseProvider;
import org.jboss.resteasy.spi.AsyncStreamProvider;
import org.jboss.resteasy.spi.ContextInjector;
import org.jboss.resteasy.spi.HttpRequest;
import org.jboss.resteasy.spi.RequiredContextTypes;
import org.jboss.resteasy.spi.metadata.ResourceClassProcessor;

/**
 * Integrates Jakarta REST resources, providers and {@link Application} subclasses with a CDI container, using only
 * the build compatible extension API.
 * <p>
 * The extension gives these classes a default scope when they do not declare one, and records those which are CDI
 * beans. The recorded classes are published as a {@link Singleton @Singleton} {@link ResteasyBeanContainer} bean.
 * </p>
 * <p>
 * The extension registers {@link Context @Context} and the Jakarta REST parameter annotations as CDI qualifiers, and
 * adds the beans for the Jakarta REST context types, {@link Sse}, the {@link Application} and a {@link Client}. The
 * beans for the Jakarta Servlet types are added by the {@link ResteasyCdiExtension}.
 * </p>
 * <p>
 * A scope is declared when the class, one of its stereotypes, or an {@link Inherited @Inherited} scope or stereotype
 * of a superclass carries a {@link Scope @Scope} or {@link NormalScope @NormalScope} annotation. The
 * {@link Path @Path}, {@link Provider @Provider} and {@link ApplicationPath @ApplicationPath} stereotypes are ignored.
 * Scopes and stereotypes registered with {@code BeforeBeanDiscovery.addScope()} or
 * {@code BeforeBeanDiscovery.addStereotype()} are not seen, so such a class gets the default scope. Stateless and
 * singleton session beans do not get a default scope, as CDI restricts their scopes, while a stateful session bean
 * does. No session bean is recorded, as the EJB container creates them.
 * </p>
 *
 * @since 8.0
 */
public class ResteasyBuildCompatibleExtension implements BuildCompatibleExtension {
    // Context types which change per request or per deployment, resolved on each invocation by a proxy
    private static final List<Class<?>> PROXIED_CONTEXT_TYPES = List.of(
            Configuration.class,
            HttpHeaders.class,
            HttpRequest.class,
            Providers.class,
            Request.class,
            ResourceContext.class,
            ResourceInfo.class,
            SecurityContext.class,
            UriInfo.class);
    private static final String JAKARTA_EJB_STATEFUL = "jakarta.ejb.Stateful";
    private static final String JAKARTA_EJB_STATELESS = "jakarta.ejb.Stateless";
    private static final String JAKARTA_EJB_SINGLETON = "jakarta.ejb.Singleton";
    private static final Set<String> JAKARTA_REST_STEREOTYPES = Set.of(Path.class.getName(), Provider.class.getName(),
            ApplicationPath.class.getName());

    // Names only pre-filter the beans; classes of different modules, e.g. the WARs of an EAR, may share a name
    private final Set<String> resourceTypeNames = ConcurrentHashMap.newKeySet();
    private final Set<String> providerTypeNames = ConcurrentHashMap.newKeySet();
    private final Set<String> applicationTypeNames = ConcurrentHashMap.newKeySet();
    private final Queue<ClassInfo> managedTypes = new ConcurrentLinkedQueue<>();
    private final Queue<ClassInfo> applications = new ConcurrentLinkedQueue<>();
    // The types of the fields and parameters with a parameter annotation, rebuilt without their type annotations, so
    // that equal types are equal and the types of classes with the same name from different modules are not
    private final Set<Type> parameterTypes = ConcurrentHashMap.newKeySet();
    private volatile boolean defaultApplication;
    private volatile boolean defaultClient;

    /**
     * Registers {@link Context @Context} and the Jakarta REST parameter annotations, such as
     * {@link QueryParam @QueryParam}, as CDI qualifiers. The members of a parameter annotation are
     * {@link Nonbinding @Nonbinding}, so an injection point matches the parameter bean whatever the parameter name.
     *
     * @param metaAnnotations the registry of qualifiers, scopes, stereotypes and interceptor bindings
     */
    @Discovery
    public void registerQualifiers(final MetaAnnotations metaAnnotations) {
        metaAnnotations.addQualifier(Context.class);
        for (Class<? extends Annotation> qualifier : ParameterAnnotations.QUALIFIERS) {
            metaAnnotations.addQualifier(qualifier)
                    .methods()
                    .forEach(method -> method.addAnnotation(Nonbinding.class));
        }
    }

    /**
     * Gives a class which uses {@link Path @Path} on the class or on a method a default scope:
     * <ul>
     * <li>A resource which is also a {@link Provider @Provider} or an {@link Application} subclass is
     * {@link ApplicationScoped @ApplicationScoped}, {@link Dependent @Dependent} if it declares type variables, or
     * {@link Singleton @Singleton} if it cannot be proxied.</li>
     * <li>Any other resource is {@link RequestScoped @RequestScoped}, or {@link Dependent @Dependent} if it declares
     * type variables or cannot be proxied.</li>
     * </ul>
     *
     * @param config the class being discovered
     */
    @Enhancement(types = Object.class, withSubtypes = true, withAnnotations = Path.class)
    public void resourceScope(final ClassConfig config) {
        final ClassInfo type = config.info();
        resourceTypeNames.add(type.name());
        if (!isScopeCandidate(type) || isScopeDeclared(type)) {
            return;
        }
        final boolean provider = type.hasAnnotation(Provider.class);
        if (provider || isApplication(type)) {
            addDefaultScope(config, type, provider);
        } else if (isGeneric(type)) {
            if (type.hasAnnotation(Path.class)) {
                LogMessages.LOGGER.genericBean(type.name());
            }
            config.addAnnotation(Dependent.class);
        } else if (isUnproxyable(type)) {
            if (type.hasAnnotation(Path.class)) {
                LogMessages.LOGGER.unproxyableResource(type.name());
            }
            config.addAnnotation(Dependent.class);
        } else {
            config.addAnnotation(RequestScoped.class);
        }
    }

    /**
     * Gives a {@link Provider @Provider} which is not a resource the
     * {@link ApplicationScoped @ApplicationScoped} scope, {@link Dependent @Dependent} if it declares type variables, or
     * {@link Singleton @Singleton} if it cannot be proxied.
     *
     * @param config the class being discovered
     */
    @Enhancement(types = Object.class, withSubtypes = true, withAnnotations = Provider.class)
    public void providerScope(final ClassConfig config) {
        final ClassInfo type = config.info();
        providerTypeNames.add(type.name());
        if (!isResource(type) && isScopeCandidate(type) && !isScopeDeclared(type)) {
            addDefaultScope(config, type, true);
        }
    }

    /**
     * Gives a class which implements a provider contract, and is neither annotated with {@link Provider @Provider} nor
     * a resource, the {@link ApplicationScoped @ApplicationScoped} scope, {@link Dependent @Dependent} if it declares
     * type variables, or {@link Singleton @Singleton} if it cannot be proxied.
     *
     * @param config the class being discovered
     */
    @Enhancement(types = {
            // Jakarta REST
            ClientRequestFilter.class,
            ClientResponseFilter.class,
            ContainerRequestFilter.class,
            ContainerResponseFilter.class,
            ContextResolver.class,
            DynamicFeature.class,
            ExceptionMapper.class,
            Feature.class,
            MessageBodyReader.class,
            MessageBodyWriter.class,
            ParamConverterProvider.class,
            ReaderInterceptor.class,
            RuntimeDelegate.HeaderDelegate.class,
            RxInvokerProvider.class,
            WriterInterceptor.class,
            // RESTEasy
            AsyncClientResponseProvider.class,
            AsyncResponseProvider.class,
            AsyncStreamProvider.class,
            ContextInjector.class,
            ResourceClassProcessor.class
    }, withSubtypes = true)
    public void providerContractScope(final ClassConfig config) {
        final ClassInfo type = config.info();
        if (type.hasAnnotation(Provider.class) || isResource(type)) {
            return;
        }
        providerTypeNames.add(type.name());
        if (isScopeCandidate(type) && !isScopeDeclared(type)) {
            addDefaultScope(config, type, false);
        }
    }

    /**
     * Gives an {@link Application} subclass which is neither a resource nor a provider the
     * {@link ApplicationScoped @ApplicationScoped} scope, {@link Dependent @Dependent} if it declares type variables, or
     * {@link Singleton @Singleton} if it cannot be proxied.
     *
     * @param config the class being discovered
     */
    @Enhancement(types = Application.class, withSubtypes = true)
    public void applicationScope(final ClassConfig config) {
        final ClassInfo type = config.info();
        applicationTypeNames.add(type.name());
        if (isResource(type) || type.hasAnnotation(Provider.class) || isProviderContract(type)) {
            return;
        }
        if (isScopeCandidate(type) && !isScopeDeclared(type)) {
            addDefaultScope(config, type, false);
        }
    }

    /**
     * Adds {@link Inject @Inject} to the legacy injection points of a resource, provider or {@link Application}
     * subclass, so that CDI injects them.
     * <p>
     * First, in any class except an interface, the parameter of a setter method annotated with {@code @Inject} and
     * {@link Context @Context} or a parameter annotation gets that annotation. The Jakarta REST specification requires
     * that parameter to be qualified, while CDI does not apply the qualifiers of an initializer method to its
     * parameters. A RESTEasy parameter annotation gives the parameter its Jakarta REST equivalent.
     * </p>
     * <p>
     * A class which declares {@code @Inject} on a field, method or constructor, or
     * whose superclass declares it on a field or method, is not changed, and a warning names its legacy injection
     * points which are not annotated with {@code @Inject}. Such a class which has neither a constructor without
     * parameters nor a constructor annotated with {@code @Inject} cannot be a CDI bean, and is a deployment error.
     * </p>
     * <p>
     * The constructor CDI uses for a resource or provider is chosen from its public constructors whose parameters are
     * each annotated with {@link Context @Context} and have a context type, or, for a resource, are annotated with a
     * parameter annotation such as {@link QueryParam @QueryParam} or {@link BeanParam @BeanParam}. The candidate with
     * the most parameters is chosen. Of candidates with the same number of parameters, the first by the names of its
     * parameter types is chosen, and a warning is logged. No constructor of an {@code Application} subclass is chosen.
     * </p>
     * <p>
     * A field annotated with {@code @Context} is injected when its type is a context type. A setter method annotated
     * with {@code @Context} is injected when its parameter has a context type. A setter method is a non-static,
     * non-generic method with one parameter whose name starts with {@code set}. A field or method of a resource
     * annotated with a parameter annotation is injected. The parameter of an injected setter gets its qualifier as
     * described above.
     * </p>
     * <p>
     * A RESTEasy parameter annotation on an injected member or constructor parameter gets its Jakarta REST equivalent,
     * which is the CDI qualifier.
     * </p>
     * <p>
     * In any class except an interface, the type of each field, method parameter and constructor parameter with a
     * parameter annotation is recorded, so {@link #registerParameterBeans(SyntheticComponents)} adds its beans. A
     * primitive type is recorded as its wrapper type.
     * </p>
     *
     * @param config   the class being discovered
     * @param types    the factory for the wrapper types of primitive types
     * @param messages the reporter of the deployment error for a class which cannot be a CDI bean
     */
    @Enhancement(types = Object.class, withSubtypes = true, withAnnotations = {
            Context.class,
            BeanParam.class,
            CookieParam.class,
            FormParam.class,
            HeaderParam.class,
            MatrixParam.class,
            PathParam.class,
            QueryParam.class,
            org.jboss.resteasy.annotations.jaxrs.CookieParam.class,
            org.jboss.resteasy.annotations.jaxrs.FormParam.class,
            org.jboss.resteasy.annotations.jaxrs.HeaderParam.class,
            org.jboss.resteasy.annotations.jaxrs.MatrixParam.class,
            org.jboss.resteasy.annotations.jaxrs.PathParam.class,
            org.jboss.resteasy.annotations.jaxrs.QueryParam.class
    })
    public void legacyInjection(final ClassConfig config, final Types types,
            final jakarta.enterprise.inject.build.compatible.spi.Messages messages) {
        final ClassInfo type = config.info();
        if (type.isInterface()) {
            return;
        }
        // A bean also has the injection points of its superclasses, and decorators and interceptors are injected too
        qualifySetters(config);
        recordParameterTypes(config, types);
        if (type.isAbstract() || type.hasAnnotation(Decorator.class) || type.hasAnnotation(Interceptor.class)) {
            return;
        }
        final boolean resource = isResource(type);
        final boolean provider = type.hasAnnotation(Provider.class) || isProviderContract(type);
        final boolean application = isApplication(type);
        if (!resource && !provider && !application) {
            return;
        }
        if (declaresInject(type)) {
            if (!hasBeanConstructor(type)) {
                messages.error(Messages.MESSAGES.noBeanConstructor(type.name()), type);
            }
            final List<String> members = legacyMembers(type, resource);
            if (!members.isEmpty()) {
                LogMessages.LOGGER.injectNotAdded(type.name(), members);
            }
            return;
        }
        if (!application) {
            injectConstructor(config, provider);
        }
        injectMembers(config, resource);
    }

    /**
     * Records the class beans which are resources, providers or {@link Application} subclasses, whatever their scope,
     * as RESTEasy obtains them from the CDI container. A declared normal scope on a class which cannot be proxied is
     * not worked around, as CDI cannot create a reference to such a bean. EJB session beans, decorators and
     * interceptors are not recorded.
     *
     * @param bean the bean being registered
     */
    @Registration(types = Object.class)
    public void recordManagedTypes(final BeanInfo bean) {
        if (!bean.isClassBean()) {
            return;
        }
        final ClassInfo type = bean.declaringClass();
        final String name = type.name();
        final boolean resource = resourceTypeNames.contains(name) && isResource(type);
        final boolean provider = providerTypeNames.contains(name)
                && (type.hasAnnotation(Provider.class) || isProviderContract(type));
        final boolean application = applicationTypeNames.contains(name) && isApplication(type);
        if (!resource && !provider && !application) {
            return;
        }
        if (type.isAbstract() || isSessionBean(type) || type.hasAnnotation(Decorator.class)
                || type.hasAnnotation(Interceptor.class)) {
            return;
        }
        managedTypes.add(type);
    }

    /**
     * Records the class beans of type {@link Application}. A {@link Default @Default} class bean of an
     * {@code Application} subclass means the {@code @Default} {@code Application} bean of RESTEasy is not added. Any
     * other {@code @Default} bean, e.g. a producer method, is ambiguous with the bean of RESTEasy or of the subclass.
     * An {@code Application} subclass which is a normal scoped bean,
     * can be proxied, and is neither a provider nor a session bean, gets a {@link Context @Context} bean of its own
     * type.
     *
     * @param bean the bean being registered
     */
    @Registration(types = Application.class)
    public void recordApplications(final BeanInfo bean) {
        if (!bean.isClassBean()) {
            return;
        }
        if (hasQualifier(bean, Default.class)) {
            defaultApplication = true;
        }
        final ClassInfo type = bean.declaringClass();
        if (bean.scope().isNormal() && !type.hasAnnotation(Provider.class) && !isProviderContract(type)
                && !isSessionBean(type) && !isUnproxyable(type)) {
            applications.add(type);
        }
    }

    /**
     * Records whether a {@link Default @Default} bean of type {@link Client} exists, in which case the {@code Client}
     * bean of RESTEasy is not added.
     *
     * @param bean the bean being registered
     */
    @Registration(types = Client.class)
    public void recordClients(final BeanInfo bean) {
        if (hasQualifier(bean, Default.class)) {
            defaultClient = true;
        }
    }

    /**
     * Adds the beans for the Jakarta REST context types, {@link Sse}, the {@link Application} and a {@link Client}:
     * <ul>
     * <li>Each context type which changes per request or per deployment has a {@link Dependent @Dependent}
     * {@link Default @Default} and {@link Context @Context} bean. Its proxy resolves the context object on each
     * invocation, so it is valid on any thread which processes the request.</li>
     * <li>{@code Sse} has an {@link ApplicationScoped @ApplicationScoped} {@code @Default} and {@code @Context}
     * bean.</li>
     * <li>{@code Application} has an {@code @ApplicationScoped} {@code @Context} bean which delegates to the
     * {@code Application} of the current request. A {@code @Default} bean of the same kind is added when no other
     * {@code @Default} bean exists, e.g. when the {@code Application} is only defined in the {@code web.xml}.</li>
     * <li>Each recorded {@code Application} subclass has an {@code @ApplicationScoped} {@code @Context} bean of its
     * own type.</li>
     * <li>{@code Client} has an {@code @ApplicationScoped} {@code @Default} bean when no other {@code @Default} bean
     * exists. The client is built from the {@link ClientBuilder} bean if one resolves, and is closed when the bean is
     * destroyed.</li>
     * </ul>
     *
     * @param components the synthetic components to add the beans to
     * @param types      the factory for the parameterized bean types
     */
    @Synthesis
    public void registerContextBeans(final SyntheticComponents components, final Types types) {
        for (Class<?> type : PROXIED_CONTEXT_TYPES) {
            components.addBean(Object.class)
                    .type(type)
                    .qualifier(Default.Literal.INSTANCE)
                    .qualifier(Context.Literal.INSTANCE)
                    .scope(Dependent.class)
                    .withParam(ContextTypeCreator.TYPE, type)
                    .createWith(ContextTypeCreator.class);
        }
        components.addBean(SseImpl.class)
                .type(Sse.class)
                .qualifier(Default.Literal.INSTANCE)
                .qualifier(Context.Literal.INSTANCE)
                .scope(ApplicationScoped.class)
                .createWith(SseCreator.class);

        // Delegates to the Application of the current request, as the beans are shared by each deployed application
        components.addBean(ContextApplication.class)
                .type(Application.class)
                .qualifier(Context.Literal.INSTANCE)
                .scope(ApplicationScoped.class)
                .createWith(ApplicationCreator.class);
        if (!defaultApplication) {
            components.addBean(ContextApplication.class)
                    .type(Application.class)
                    .qualifier(Default.Literal.INSTANCE)
                    .scope(ApplicationScoped.class)
                    .createWith(ApplicationCreator.class);
        }
        for (ClassInfo type : applications) {
            components.addBean(Application.class)
                    .type(type)
                    .qualifier(Context.Literal.INSTANCE)
                    .scope(ApplicationScoped.class)
                    .withParam(ApplicationTypeCreator.TYPE, type)
                    .createWith(ApplicationTypeCreator.class);
        }

        if (!defaultClient) {
            components.addBean(Client.class)
                    .type(Client.class)
                    .type(types.parameterized(Configurable.class, Client.class))
                    .type(AutoCloseable.class)
                    .qualifier(Default.Literal.INSTANCE)
                    .scope(ApplicationScoped.class)
                    .createWith(ClientCreator.class)
                    .disposeWith(ClientDisposer.class);
        }
        applications.clear();
        defaultApplication = false;
        defaultClient = false;
    }

    /**
     * Adds a {@link Dependent @Dependent} bean for each recorded parameter type and each Jakarta REST parameter
     * annotation. The bean creates its value from the current request when it is injected. A
     * {@link BeanParam @BeanParam} bean obtains the aggregator from CDI if it is a bean, otherwise RESTEasy creates it.
     *
     * @param components the synthetic components to add the beans to
     */
    @Synthesis
    public void registerParameterBeans(final SyntheticComponents components) {
        components.addBean(ParameterBeans.class)
                .type(ParameterBeans.class)
                .scope(Singleton.class)
                .createWith(ParameterBeansCreator.class);
        for (Type type : parameterTypes) {
            for (Class<? extends Annotation> qualifier : ParameterAnnotations.QUALIFIERS) {
                final AnnotationBuilder annotation = AnnotationBuilder.of(qualifier);
                if (qualifier != BeanParam.class) {
                    annotation.value("");
                }
                components.addBean(Object.class)
                        .type(type)
                        .qualifier(annotation.build())
                        .scope(Dependent.class)
                        .withParam(ParameterCreator.QUALIFIER, qualifier)
                        .createWith(ParameterCreator.class);
            }
        }
        parameterTypes.clear();
    }

    /**
     * Adds the {@link ResteasyBeanContainer} bean, which contains the types recorded during registration.
     *
     * @param components the synthetic components to add the bean to
     */
    @Synthesis
    public void registerBeanContainer(final SyntheticComponents components) {
        components.addBean(DefaultResteasyBeanContainer.class)
                .type(ResteasyBeanContainer.class)
                .scope(Singleton.class)
                .withParam(BeanContainerCreator.TYPES, managedTypes.toArray(ClassInfo[]::new))
                .createWith(BeanContainerCreator.class);
        managedTypes.clear();
        resourceTypeNames.clear();
        providerTypeNames.clear();
        applicationTypeNames.clear();
    }

    /**
     * Records the type of each field, method parameter and constructor parameter of the class and its superclasses with
     * a Jakarta REST or RESTEasy parameter annotation. A setter method annotated with one records the type of its
     * parameter. A type variable of a superclass is replaced with the type argument the class gives it, and a type
     * which still contains a type variable or a wildcard is not recorded, as it cannot be the type of a bean. The types
     * are read from the declarations, as the types of {@code BeanInfo.injectionPoints()} in Weld do not match the
     * injection point for an array type.
     */
    private void recordParameterTypes(final ClassConfig config, final Types types) {
        final ClassInfo type = config.info();
        for (MethodInfo constructor : type.constructors()) {
            for (ParameterInfo parameter : constructor.parameters()) {
                recordParameterType(parameter, parameter.type(), Map.of(), types);
            }
        }
        Map<String, Type> resolved = Map.of();
        for (ClassInfo current = type; current != null
                && !current.name().equals(Object.class.getName()); current = current.superClassDeclaration()) {
            final String name = current.name();
            for (FieldInfo field : current.fields()) {
                if (field.declaringClass().name().equals(name)) {
                    recordParameterType(field, field.type(), resolved, types);
                }
            }
            for (MethodInfo method : current.methods()) {
                if (!method.declaringClass().name().equals(name)) {
                    continue;
                }
                if (isSetter(method)) {
                    recordParameterType(method, method.parameters().getFirst().type(), resolved, types);
                }
                for (ParameterInfo parameter : method.parameters()) {
                    recordParameterType(parameter, parameter.type(), resolved, types);
                }
            }
            resolved = superClassTypeArguments(current, resolved, types);
        }
    }

    private void recordParameterType(final DeclarationInfo declaration, final Type type, final Map<String, Type> resolved,
            final Types types) {
        if (declaration.hasAnnotation(annotation -> ParameterAnnotations.isParameterAnnotation(annotation.name()))) {
            final Type actual = resolve(type, resolved, types);
            if (actual != null) {
                parameterTypes.add(canonical(boxed(actual, types), types));
            }
        }
    }

    /**
     * Adds the default scope of a provider or {@link Application} subclass: {@link ApplicationScoped @ApplicationScoped},
     * or {@link Dependent @Dependent} if the type declares type variables, or {@link Singleton @Singleton} if it cannot
     * be proxied. When {@code warn} is {@code true}, a type that cannot be proxied is logged as a provider warning.
     */
    private static void addDefaultScope(final ClassConfig config, final ClassInfo type, final boolean warn) {
        if (isGeneric(type)) {
            config.addAnnotation(Dependent.class);
        } else if (isUnproxyable(type)) {
            if (warn) {
                LogMessages.LOGGER.unproxyableProvider(type.name());
            }
            config.addAnnotation(Singleton.class);
        } else {
            config.addAnnotation(ApplicationScoped.class);
        }
    }

    private static boolean isScopeCandidate(final ClassInfo type) {
        return !type.isInterface() && !type.isAbstract() && !type.hasAnnotation(Decorator.class)
                && !type.hasAnnotation(Interceptor.class) && !isStatelessOrSingletonBean(type);
    }

    /**
     * Qualifies the parameter of each setter method annotated with {@link Inject @Inject}, see
     * {@link #legacyInjection(ClassConfig, Types, jakarta.enterprise.inject.build.compatible.spi.Messages)}.
     */
    private static void qualifySetters(final ClassConfig config) {
        for (MethodConfig method : config.methods()) {
            final MethodInfo info = method.info();
            if (info.hasAnnotation(Inject.class) && isSetter(info)) {
                qualifySetterParameter(method);
            }
        }
    }

    /**
     * Adds the {@link Context @Context} or Jakarta REST parameter annotation of a setter method to its parameter, as
     * CDI reads the qualifiers of an initializer method from its parameters. A RESTEasy parameter annotation adds its
     * Jakarta REST equivalent. The annotations are read from the method as declared, not as changed by this extension.
     */
    private static void qualifySetterParameter(final MethodConfig method) {
        final ParameterConfig parameter = method.parameters().get(0);
        final Set<String> added = new HashSet<>();
        for (AnnotationInfo annotation : method.info().annotations()) {
            final AnnotationInfo qualifier = isQualifier(annotation) ? annotation
                    : jakartaParameterAnnotation(annotation);
            if (qualifier != null && added.add(qualifier.name())
                    && !parameter.info().hasAnnotation(existing -> existing.name().equals(qualifier.name()))) {
                parameter.addAnnotation(qualifier);
            }
        }
    }

    /**
     * Adds {@link Inject @Inject} to the constructor CDI uses for a resource or provider, see
     * {@link #legacyInjection(ClassConfig, Types, jakarta.enterprise.inject.build.compatible.spi.Messages)}.
     */
    private static void injectConstructor(final ClassConfig config, final boolean provider) {
        MethodConfig chosen = null;
        List<String> chosenTypes = List.of();
        boolean ambiguous = false;
        for (MethodConfig constructor : config.constructors()) {
            final List<ParameterInfo> parameters = constructor.info().parameters();
            if (!Modifier.isPublic(constructor.info().modifiers()) || parameters.isEmpty()
                    || !parameters.stream().allMatch(parameter -> isInjectable(parameter, provider))) {
                continue;
            }
            final List<String> types = parameters.stream()
                    .map(parameter -> typeName(parameter.type()))
                    .toList();
            if (types.size() > chosenTypes.size()) {
                chosen = constructor;
                chosenTypes = types;
                ambiguous = false;
            } else if (types.size() == chosenTypes.size()) {
                ambiguous = true;
                if (ConstructorOrder.compare(types, chosenTypes) < 0) {
                    chosen = constructor;
                    chosenTypes = types;
                }
            }
        }
        if (chosen == null) {
            return;
        }
        if (ambiguous) {
            LogMessages.LOGGER.ambiguousConstructors(config.info().name(), chosenTypes);
        }
        chosen.addAnnotation(Inject.class);
        for (ParameterConfig parameter : chosen.parameters()) {
            addJakartaParameterAnnotation(parameter);
        }
    }

    /**
     * Adds {@link Inject @Inject} to the {@link Context @Context} fields and setter methods of a class, and to the
     * parameter-annotated fields and methods of a resource, see
     * {@link #legacyInjection(ClassConfig, Types, jakarta.enterprise.inject.build.compatible.spi.Messages)}.
     */
    private static void injectMembers(final ClassConfig config, final boolean resource) {
        for (FieldConfig field : config.fields()) {
            final FieldInfo info = field.info();
            if (isContextField(info)) {
                field.addAnnotation(Inject.class);
            } else if (resource && isParameterMember(info)) {
                addJakartaParameterAnnotation(field);
                field.addAnnotation(Inject.class);
            }
        }
        for (MethodConfig method : config.methods()) {
            final MethodInfo info = method.info();
            if (isContextSetter(info)) {
                method.addAnnotation(Inject.class);
                qualifySetterParameter(method);
            } else if (!info.hasAnnotation(Context.class) && resource && isParameterMember(info)) {
                addJakartaParameterAnnotation(method);
                method.addAnnotation(Inject.class);
                if (isSetter(info)) {
                    qualifySetterParameter(method);
                }
            }
        }
    }

    /**
     * Checks if CDI can create the class: it has a constructor without parameters or one annotated with
     * {@link Inject @Inject}.
     */
    private static boolean hasBeanConstructor(final ClassInfo type) {
        return type.constructors().stream()
                .anyMatch(constructor -> constructor.parameters().isEmpty() || constructor.hasAnnotation(Inject.class));
    }

    /**
     * Checks if the class declares {@link Inject @Inject} on a constructor, or if the class or a superclass declares it
     * on a field or method.
     */
    private static boolean declaresInject(final ClassInfo type) {
        return type.constructors().stream().anyMatch(constructor -> constructor.hasAnnotation(Inject.class))
                || type.fields().stream().anyMatch(field -> field.hasAnnotation(Inject.class))
                || type.methods().stream().anyMatch(method -> method.hasAnnotation(Inject.class));
    }

    /**
     * Returns the names of the legacy injection points of a class which declares {@link Inject @Inject}: the fields
     * and methods to which {@link #injectMembers(ClassConfig, boolean)} would add {@code @Inject}, unless they are
     * already annotated with it.
     */
    private static List<String> legacyMembers(final ClassInfo type, final boolean resource) {
        final List<String> members = new ArrayList<>();
        for (FieldInfo field : type.fields()) {
            if (!field.hasAnnotation(Inject.class)
                    && (isContextField(field) || (resource && isParameterMember(field)))) {
                members.add(field.name());
            }
        }
        for (MethodInfo method : type.methods()) {
            if (!method.hasAnnotation(Inject.class) && (isContextSetter(method)
                    || (!method.hasAnnotation(Context.class) && resource && isParameterMember(method)))) {
                members.add(method.name() + "()");
            }
        }
        return members;
    }

    private static boolean isContextField(final FieldInfo field) {
        return field.hasAnnotation(Context.class) && isContextType(field.type());
    }

    private static boolean isContextSetter(final MethodInfo method) {
        return method.hasAnnotation(Context.class) && isSetter(method)
                && isContextType(method.parameters().get(0).type());
    }

    private static boolean isParameterMember(final DeclarationInfo member) {
        return member.hasAnnotation(annotation -> ParameterAnnotations.isParameterAnnotation(annotation.name()));
    }

    /**
     * Checks if a constructor parameter can be injected: it is annotated with {@link Context @Context} and has a
     * context type, or, unless the class is a provider, it is annotated with a parameter annotation.
     */
    private static boolean isInjectable(final ParameterInfo parameter, final boolean provider) {
        if (parameter.hasAnnotation(Context.class)) {
            return isContextType(parameter.type());
        }
        return !provider
                && parameter.hasAnnotation(annotation -> ParameterAnnotations.isParameterAnnotation(annotation.name()));
    }

    private static boolean isContextType(final Type type) {
        final ClassInfo declaration;
        if (type.isClass()) {
            declaration = type.asClass().declaration();
        } else if (type.isParameterizedType()) {
            declaration = type.asParameterizedType().genericClass().declaration();
        } else {
            return false;
        }
        return RequiredContextTypes.isContextType(declaration.name()) || isApplication(declaration);
    }

    /**
     * Checks if the method is a setter method: a non-static, non-generic method with one parameter whose name starts
     * with {@code set}. Only these methods annotated with {@link Context @Context} are made initializer methods.
     */
    private static boolean isSetter(final MethodInfo method) {
        return method.name().startsWith("set") && method.parameters().size() == 1 && !method.isStatic()
                && method.typeParameters().isEmpty();
    }

    /**
     * Adds the Jakarta REST equivalent of a RESTEasy parameter annotation to the declaration, as only the Jakarta REST
     * annotations are CDI qualifiers.
     */
    private static void addJakartaParameterAnnotation(final DeclarationConfig declaration) {
        for (AnnotationInfo annotation : declaration.info().annotations()) {
            final AnnotationInfo equivalent = jakartaParameterAnnotation(annotation);
            if (equivalent != null
                    && !declaration.info().hasAnnotation(existing -> existing.name().equals(equivalent.name()))) {
                declaration.addAnnotation(equivalent);
            }
        }
    }

    /**
     * Returns the Jakarta REST equivalent of a RESTEasy parameter annotation, with the same value.
     *
     * @return the equivalent, or {@code null} if the annotation is not a RESTEasy parameter annotation
     */
    private static AnnotationInfo jakartaParameterAnnotation(final AnnotationInfo annotation) {
        final Class<? extends Annotation> equivalent = ParameterAnnotations.jakartaEquivalent(annotation.name());
        if (equivalent == null) {
            return null;
        }
        return AnnotationBuilder.of(equivalent)
                .value(annotation.hasValue() ? annotation.value().asString() : "")
                .build();
    }

    /**
     * Checks if the annotation is {@link Context @Context} or a Jakarta REST parameter annotation, which are the
     * qualifiers this extension registers.
     */
    private static boolean isQualifier(final AnnotationInfo annotation) {
        return annotation.name().equals(Context.class.getName()) || isParameterQualifier(annotation);
    }

    /**
     * Checks if the annotation is a Jakarta REST parameter annotation, such as {@link QueryParam @QueryParam}.
     */
    private static boolean isParameterQualifier(final AnnotationInfo annotation) {
        return ParameterAnnotations.isQualifier(annotation.name());
    }

    /**
     * Returns the wrapper type of a primitive type, or the type itself.
     */
    private static Type boxed(final Type type, final Types types) {
        if (!type.isPrimitive()) {
            return type;
        }
        return types.of(switch (type.asPrimitive().primitiveKind()) {
            case BOOLEAN -> Boolean.class;
            case BYTE -> Byte.class;
            case CHAR -> Character.class;
            case DOUBLE -> Double.class;
            case FLOAT -> Float.class;
            case INT -> Integer.class;
            case LONG -> Long.class;
            case SHORT -> Short.class;
        });
    }

    /**
     * Returns the type arguments the class gives the type variables of its superclass, by the name of the type
     * variable. A type argument which is itself an unresolved type variable or contains a wildcard is left out.
     */
    private static Map<String, Type> superClassTypeArguments(final ClassInfo type, final Map<String, Type> resolved,
            final Types types) {
        final Type superClass = type.superClass();
        if (superClass == null || !superClass.isParameterizedType()) {
            return Map.of();
        }
        final ParameterizedType parameterized = superClass.asParameterizedType();
        final List<TypeVariable> variables = parameterized.genericClass().declaration().typeParameters();
        final List<Type> arguments = parameterized.typeArguments();
        final Map<String, Type> result = new HashMap<>();
        for (int i = 0; i < variables.size() && i < arguments.size(); i++) {
            final Type argument = resolve(arguments.get(i), resolved, types);
            if (argument != null) {
                result.put(variables.get(i).name(), argument);
            }
        }
        return result;
    }

    /**
     * Replaces the type variables in the type with their type arguments.
     *
     * @return the type, or {@code null} if it contains a type variable without a type argument or a wildcard
     */
    private static Type resolve(final Type type, final Map<String, Type> resolved, final Types types) {
        return switch (type.kind()) {
            case TYPE_VARIABLE -> resolved.get(type.asTypeVariable().name());
            case WILDCARD_TYPE -> null;
            case ARRAY -> resolveArray(type, resolved, types);
            case PARAMETERIZED_TYPE -> resolveParameterized(type.asParameterizedType(), resolved, types);
            default -> type;
        };
    }

    private static Type resolveArray(final Type type, final Map<String, Type> resolved, final Types types) {
        int dimensions = 0;
        Type element = type;
        while (element.isArray()) {
            element = element.asArray().componentType();
            dimensions++;
        }
        final Type resolvedElement = resolve(element, resolved, types);
        if (resolvedElement == null) {
            return null;
        }
        // An unchanged type is kept, as a type created by Types does not match an array injection point in Weld
        return resolvedElement == element ? type : types.ofArray(resolvedElement, dimensions);
    }

    private static Type resolveParameterized(final ParameterizedType type, final Map<String, Type> resolved,
            final Types types) {
        final List<Type> arguments = type.typeArguments();
        final Type[] resolvedArguments = new Type[arguments.size()];
        boolean changed = false;
        for (int i = 0; i < resolvedArguments.length; i++) {
            final Type argument = resolve(arguments.get(i), resolved, types);
            if (argument == null) {
                return null;
            }
            changed |= argument != arguments.get(i);
            resolvedArguments[i] = argument;
        }
        return changed ? types.parameterized(type.genericClass(), resolvedArguments) : type;
    }

    /**
     * Rebuilds the type without its type annotations, as Weld's types are only equal with the same type annotations.
     * An array type is returned as declared, as an array type created by {@link Types} does not match an array
     * injection point in Weld.
     */
    private static Type canonical(final Type type, final Types types) {
        return switch (type.kind()) {
            case CLASS -> types.ofClass(type.asClass().declaration());
            case PARAMETERIZED_TYPE -> {
                final ParameterizedType parameterized = type.asParameterizedType();
                final Type[] arguments = parameterized.typeArguments().stream()
                        .map(argument -> canonical(argument, types))
                        .toArray(Type[]::new);
                yield types.parameterized(types.ofClass(parameterized.genericClass().declaration()), arguments);
            }
            default -> type;
        };
    }

    /**
     * Returns the name of the erasure of the type, used to order constructors with the same number of parameters. The
     * name is the one {@link Class#getTypeName()} returns for the erased type, which {@link ResteasyCdiExtension}
     * uses for the same ordering.
     */
    private static String typeName(final Type type) {
        if (type.isClass()) {
            return type.asClass().declaration().name();
        }
        if (type.isParameterizedType()) {
            return type.asParameterizedType().genericClass().declaration().name();
        }
        if (type.isPrimitive()) {
            return type.asPrimitive().name();
        }
        if (type.isArray()) {
            return typeName(type.asArray().componentType()) + "[]";
        }
        if (type.isTypeVariable()) {
            final List<Type> bounds = type.asTypeVariable().bounds();
            return bounds.isEmpty() ? Object.class.getName() : typeName(bounds.get(0));
        }
        return type.kind().name();
    }

    private static boolean isGeneric(final ClassInfo type) {
        return !type.typeParameters().isEmpty();
    }

    private static boolean isApplication(final ClassInfo type) {
        return hasSupertype(type, Application.class.getName()::equals, new HashSet<>());
    }

    private static boolean isProviderContract(final ClassInfo type) {
        return hasSupertype(type, Utils::isProviderContractName, new HashSet<>());
    }

    private static boolean hasSupertype(final ClassInfo type, final Predicate<String> match, final Set<String> visited) {
        if (type == null || !visited.add(type.name())) {
            return false;
        }
        if (match.test(type.name()) || hasSupertype(type.superClassDeclaration(), match, visited)) {
            return true;
        }
        for (ClassInfo superInterface : type.superInterfacesDeclarations()) {
            if (hasSupertype(superInterface, match, visited)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isResource(final ClassInfo type) {
        if (type.hasAnnotation(Path.class)) {
            return true;
        }
        for (MethodInfo method : type.methods()) {
            if (method.hasAnnotation(Path.class)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasQualifier(final BeanInfo bean, final Class<? extends Annotation> qualifier) {
        final String name = qualifier.getName();
        return bean.qualifiers().stream().anyMatch(annotation -> annotation.name().equals(name));
    }

    private static boolean isSessionBean(final ClassInfo type) {
        return type.hasAnnotation(annotation -> annotation.name().equals(JAKARTA_EJB_STATEFUL))
                || isStatelessOrSingletonBean(type);
    }

    private static boolean isStatelessOrSingletonBean(final ClassInfo type) {
        return type.hasAnnotation(annotation -> annotation.name().equals(JAKARTA_EJB_STATELESS)
                || annotation.name().equals(JAKARTA_EJB_SINGLETON));
    }

    /**
     * Checks if the type declares a scope directly, through a stereotype other than the Jakarta REST ones, or through
     * an {@link Inherited @Inherited} scope or stereotype of a superclass.
     */
    private static boolean isScopeDeclared(final ClassInfo type) {
        // The Jakarta REST stereotypes are marked as visited, so their default scopes are ignored
        final Set<String> visited = new HashSet<>(JAKARTA_REST_STEREOTYPES);
        if (isScopeDeclared(type.annotations(), false, visited)) {
            return true;
        }
        for (ClassInfo superClass = type.superClassDeclaration(); superClass != null; superClass = superClass
                .superClassDeclaration()) {
            if (isScopeDeclared(superClass.annotations(), true, visited)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isScopeDeclared(final Collection<AnnotationInfo> annotations, final boolean inheritedOnly,
            final Set<String> visited) {
        for (AnnotationInfo annotation : annotations) {
            final ClassInfo declaration = annotation.declaration();
            if (inheritedOnly && !declaration.hasAnnotation(Inherited.class)) {
                continue;
            }
            if (declaration.hasAnnotation(Scope.class) || declaration.hasAnnotation(NormalScope.class)) {
                return true;
            }
            if (declaration.hasAnnotation(Stereotype.class) && visited.add(declaration.name())
                    && isScopeDeclared(declaration.annotations(), false, visited)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if the type cannot be proxied: it is final, has a non-private, non-static final method, or has no
     * non-private no-argument constructor.
     */
    private static boolean isUnproxyable(final ClassInfo type) {
        if (type.isFinal()) {
            return true;
        }
        for (MethodInfo method : type.methods()) {
            final int modifiers = method.modifiers();
            if (Modifier.isFinal(modifiers) && !Modifier.isPrivate(modifiers) && !Modifier.isStatic(modifiers)) {
                return true;
            }
        }
        for (MethodInfo constructor : type.constructors()) {
            if (constructor.parameters().isEmpty() && !Modifier.isPrivate(constructor.modifiers())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Creates the {@link ResteasyBeanContainer} from the types recorded during registration.
     */
    public static class BeanContainerCreator implements SyntheticBeanCreator<DefaultResteasyBeanContainer> {
        static final String TYPES = "types";

        @Override
        public DefaultResteasyBeanContainer create(final Instance<Object> lookup, final Parameters params) {
            final Class<?>[] types = params.get(TYPES, Class[].class);
            // Set.copyOf() accepts duplicates, unlike Set.of()
            return new DefaultResteasyBeanContainer(Set.copyOf(Arrays.asList(types)));
        }
    }

    /**
     * Creates the proxy of a context type, which resolves the context object of the current request on each
     * invocation.
     */
    public static class ContextTypeCreator implements SyntheticBeanCreator<Object> {
        static final String TYPE = "type";

        @Override
        public Object create(final Instance<Object> lookup, final Parameters params) {
            final Class<?> type = params.get(TYPE, Class.class);
            return ContextTypeInvocationHandler.createProxy(type);
        }
    }

    /**
     * Creates the {@link ParameterBeans} of the container.
     */
    public static class ParameterBeansCreator implements SyntheticBeanCreator<ParameterBeans> {
        @Override
        public ParameterBeans create(final Instance<Object> lookup, final Parameters params) {
            return new ParameterBeans();
        }
    }

    /**
     * Creates the value of an injection point qualified with a Jakarta REST parameter annotation.
     */
    public static class ParameterCreator implements SyntheticBeanCreator<Object> {
        static final String QUALIFIER = "qualifier";

        @Override
        @SuppressWarnings("unchecked")
        public Object create(final Instance<Object> lookup, final Parameters params) {
            final Class<? extends Annotation> qualifier = params.get(QUALIFIER, Class.class);
            return lookup.select(ParameterBeans.class).get()
                    .create(lookup, lookup.select(InjectionPoint.class).get(), qualifier);
        }
    }

    /**
     * Creates the {@link Sse}.
     */
    public static class SseCreator implements SyntheticBeanCreator<SseImpl> {
        @Override
        public SseImpl create(final Instance<Object> lookup, final Parameters params) {
            return new SseImpl();
        }
    }

    /**
     * Creates an {@link Application} which delegates to the {@code Application} of the current request.
     */
    public static class ApplicationCreator implements SyntheticBeanCreator<ContextApplication> {
        @Override
        public ContextApplication create(final Instance<Object> lookup, final Parameters params) {
            return new ContextApplication();
        }
    }

    /**
     * Returns the {@link Application} of the current request if it is an instance of the bean type.
     */
    public static class ApplicationTypeCreator implements SyntheticBeanCreator<Application> {
        static final String TYPE = "type";

        @Override
        public Application create(final Instance<Object> lookup, final Parameters params) {
            final Class<?> type = params.get(TYPE, Class.class);
            final Application application = ResteasyContext.getRequiredContextData(Application.class);
            if (type.isInstance(application)) {
                return application;
            }
            throw Messages.MESSAGES.applicationTypeNotDeployed(type.getName(), application.getClass().getName());
        }
    }

    /**
     * Creates the {@link Client} from the {@link ClientBuilder} bean if one resolves, otherwise from a new
     * {@code ClientBuilder}.
     */
    public static class ClientCreator implements SyntheticBeanCreator<Client> {
        @Override
        public Client create(final Instance<Object> lookup, final Parameters params) {
            final Instance<ClientBuilder> builder = lookup.select(ClientBuilder.class);
            if (builder.isResolvable()) {
                return builder.get().build();
            }
            return ClientBuilder.newClient(RegisterBuiltin.getClientInitializedResteasyProviderFactory(classLoader()));
        }

        private static ClassLoader classLoader() {
            final ClassLoader result = Thread.currentThread().getContextClassLoader();
            return result == null ? ResteasyBuildCompatibleExtension.class.getClassLoader() : result;
        }
    }

    /**
     * Closes the {@link Client}.
     */
    public static class ClientDisposer implements SyntheticBeanDisposer<Client> {
        @Override
        public void dispose(final Client instance, final Instance<Object> lookup, final Parameters params) {
            instance.close();
        }
    }
}
