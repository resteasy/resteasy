/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.cdi;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import jakarta.decorator.Decorator;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.NormalScope;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.AmbiguousResolutionException;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Default;
import jakarta.enterprise.inject.Stereotype;
import jakarta.enterprise.inject.literal.InjectLiteral;
import jakarta.enterprise.inject.spi.AfterBeanDiscovery;
import jakarta.enterprise.inject.spi.AfterDeploymentValidation;
import jakarta.enterprise.inject.spi.AfterTypeDiscovery;
import jakarta.enterprise.inject.spi.Annotated;
import jakarta.enterprise.inject.spi.AnnotatedConstructor;
import jakarta.enterprise.inject.spi.AnnotatedField;
import jakarta.enterprise.inject.spi.AnnotatedMethod;
import jakarta.enterprise.inject.spi.AnnotatedParameter;
import jakarta.enterprise.inject.spi.AnnotatedType;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.DeploymentException;
import jakarta.enterprise.inject.spi.Extension;
import jakarta.enterprise.inject.spi.InjectionTarget;
import jakarta.enterprise.inject.spi.ProcessAnnotatedType;
import jakarta.enterprise.inject.spi.ProcessInjectionTarget;
import jakarta.enterprise.inject.spi.ProcessSessionBean;
import jakarta.enterprise.inject.spi.WithAnnotations;
import jakarta.enterprise.inject.spi.configurator.AnnotatedConstructorConfigurator;
import jakarta.enterprise.inject.spi.configurator.AnnotatedFieldConfigurator;
import jakarta.enterprise.inject.spi.configurator.AnnotatedMethodConfigurator;
import jakarta.enterprise.inject.spi.configurator.AnnotatedParameterConfigurator;
import jakarta.enterprise.inject.spi.configurator.AnnotatedTypeConfigurator;
import jakarta.inject.Inject;
import jakarta.inject.Scope;
import jakarta.inject.Singleton;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.MatrixParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Application;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.ext.Provider;

import org.jboss.resteasy.cdi.i18n.LogMessages;
import org.jboss.resteasy.cdi.i18n.Messages;
import org.jboss.resteasy.core.ResteasyContext;
import org.jboss.resteasy.spi.RequiredContextTypes;

/**
 * A CDI {@link Extension} that integrates Jakarta REST components with CDI where a build compatible extension cannot.
 * The default scopes and the {@link jakarta.inject.Inject @Inject} added to legacy injection points are handled by
 * {@link ResteasyBuildCompatibleExtension}. This extension:
 * <ul>
 * <li>Makes a stateless or singleton session bean which is a resource, provider or
 * {@link jakarta.ws.rs.core.Application Application} subclass {@link Dependent @Dependent} if it does not declare a
 * scope</li>
 * <li>Registers the {@link Context @Context} and {@link Default @Default} beans for the Jakarta Servlet types</li>
 * <li>Wraps {@link InjectionTarget} instances for Jakarta REST components within {@link JaxrsInjectionTarget}
 * to handle property injection and validation</li>
 * <li>Registers the session beans which are Jakarta REST components, and their lookup interfaces, as a bean used
 * by {@link CdiInjectorFactory} for EJB lookup</li>
 * <li>Makes each {@link BeanParam @BeanParam} aggregator of a resource which CDI did not discover a
 * {@link Dependent @Dependent} bean, adds {@link Inject @Inject} to its {@code @*Param}-annotated members and to the
 * constructor chosen for injection, and warns about aggregators with a normal scope</li>
 * </ul>
 *
 * @author Jozef Hartinger
 * @author <a href="mailto:jperkins@ibm.com">James R. Perkins</a>
 */
@SuppressWarnings("removal")
public class ResteasyCdiExtension implements Extension {
    private static final String JAKARTA_EJB_STATELESS = "jakarta.ejb.Stateless";
    private static final String JAKARTA_EJB_SINGLETON = "jakarta.ejb.Singleton";
    private static final String BEAN_PARAM_ID = ResteasyCdiExtension.class.getName() + ".beanParam";

    private final Map<Class<?>, Type> sessionBeanInterface = new HashMap<>();
    private final Set<Class<?>> sessionBeans = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<Class<?>> beanParamTypes = ConcurrentHashMap.newKeySet();
    private final Set<Class<?>> discoveredTypes = ConcurrentHashMap.newKeySet();

    /**
     * Registers the bean which holds the session beans that are Jakarta REST components.
     *
     * @param event the after bean discovery event
     */
    public void registerBeans(@Observes final AfterBeanDiscovery event) {
        // Copied here, as the beans may be created after the extension clears its state
        final SessionBeans sessionBeanState = new SessionBeans(sessionBeans, sessionBeanInterface);
        event.addBean().types(SessionBeans.class)
                .scope(Singleton.class)
                .createWith(context -> sessionBeanState);
    }

    /**
     * Registers producers for the Jakarta Servlet types which are required to be injectable. The
     * {@link Context @Context} bean is always registered, and the {@link Default @Default} bean only if no other bean
     * provides the type, as another specification may define the beans for the Servlet types.
     *
     * @param event       the after bean discovery event
     * @param beanManager the bean manager
     */
    public void registerContextProducers(@Observes final AfterBeanDiscovery event, final BeanManager beanManager) {
        registerContextProducer(event, beanManager, HttpServletRequest.class);
        registerContextProducer(event, beanManager, HttpServletResponse.class);
        registerContextProducer(event, beanManager, ServletContext.class);
        registerContextProducer(event, beanManager, ServletConfig.class);
    }

    /**
     * Makes a stateless or singleton session bean resource {@link Dependent @Dependent} if it does not declare a scope.
     *
     * @param <T>         type
     * @param event       event
     * @param beanManager the bean manager
     */
    public <T> void observeResources(@WithAnnotations({ Path.class }) @Observes ProcessAnnotatedType<T> event,
            final BeanManager beanManager) {
        final AnnotatedType<T> annotatedType = event.getAnnotatedType();
        final Class<T> javaClass = annotatedType.getJavaClass();
        // Abstract classes, interfaces and decorators are not managed as resource beans
        if (Modifier.isAbstract(javaClass.getModifiers()) || annotatedType.isAnnotationPresent(Decorator.class)) {
            return;
        }
        if (isSessionBean(annotatedType)) {
            makeSessionBeanDependent(event, beanManager);
        } else {
            LogMessages.LOGGER.debug(Messages.MESSAGES.discoveredCDIBeanJaxRsResource(javaClass.getCanonicalName()));
        }
    }

    /**
     * Makes a stateless or singleton session bean provider {@link Dependent @Dependent} if it does not declare a scope.
     *
     * @param <T>         type
     * @param event       event
     * @param beanManager the bean manager
     */
    public <T> void observeProviders(@WithAnnotations({ Provider.class }) @Observes ProcessAnnotatedType<T> event,
            final BeanManager beanManager) {
        final AnnotatedType<T> annotatedType = event.getAnnotatedType();
        final Class<T> javaClass = annotatedType.getJavaClass();
        // Abstract classes, interfaces and decorators are not managed as provider beans
        if (Modifier.isAbstract(javaClass.getModifiers()) || annotatedType.isAnnotationPresent(Decorator.class)) {
            return;
        }
        if (isSessionBean(annotatedType)) {
            makeSessionBeanDependent(event, beanManager);
        } else {
            LogMessages.LOGGER.debug(Messages.MESSAGES.discoveredCDIBeanJaxRsProvider(javaClass.getCanonicalName()));
        }
    }

    /**
     * Makes a stateless or singleton session bean {@link Application} subclass {@link Dependent @Dependent} if it does
     * not declare a scope.
     *
     * @param <T>         type
     * @param event       event
     * @param beanManager the bean manager
     */
    public <T extends Application> void observeApplications(@Observes ProcessAnnotatedType<T> event,
            final BeanManager beanManager) {
        final AnnotatedType<T> annotatedType = event.getAnnotatedType();
        final Class<T> applicationClass = annotatedType.getJavaClass();
        if (Modifier.isAbstract(applicationClass.getModifiers())) {
            return;
        }
        if (isSessionBean(annotatedType)) {
            makeSessionBeanDependent(event, beanManager);
        }
    }

    /**
     * Wrap InjectionTarget of JAX-RS components within JaxrsInjectionTarget
     * which takes care of JAX-RS property injection.
     *
     * @param <T>   type
     * @param event event
     */
    public <T> void observeInjectionTarget(@Observes ProcessInjectionTarget<T> event) {
        if (Utils.isJaxrsComponent(event.getAnnotatedType().getJavaClass())) {
            event.setInjectionTarget(wrapInjectionTarget(event));
        }
    }

    /**
     * Observes ProcessSessionBean events and creates a (Bean class {@literal ->} Local
     * interface) map for Session beans with local interfaces. This map is
     * necessary since RESTEasy identifies a bean class as JAX-RS components
     * while CDI requires a local interface to be used for lookup.
     *
     * @param <T>   type
     * @param event event
     */
    public <T> void observeSessionBeans(@Observes ProcessSessionBean<T> event) {
        Bean<Object> sessionBean = event.getBean();

        if (Utils.isJaxrsComponent(sessionBean.getBeanClass())) {
            sessionBeans.add(sessionBean.getBeanClass());
            addSessionBeanInterface(sessionBean);
        }
    }

    /**
     * Records the {@link BeanParam @BeanParam} aggregator types of Jakarta REST resource types, so that
     * {@link #addBeanParamTypes(AfterTypeDiscovery)} can make the aggregators which are not beans
     * {@link Dependent @Dependent} beans.
     *
     * @param event the annotated type being processed
     * @param <T>   the type being processed
     */
    public <T> void observeParamResources(@WithAnnotations({ Path.class }) @Observes ProcessAnnotatedType<T> event) {
        final AnnotatedType<T> annotatedType = event.getAnnotatedType();
        collectBeanParamTypes(annotatedType.getJavaClass());
    }

    /**
     * Records the discovered types which may be {@link BeanParam @BeanParam} aggregators, so that
     * {@link #addBeanParamTypes(AfterTypeDiscovery)} does not add a type which is already a bean. The scope and
     * stereotype meta-annotations match a type with a bean defining annotation, which may have only
     * {@link Context @Context} members or none. Any other type without these annotations has nothing for CDI to inject.
     *
     * @param event the annotated type being processed
     * @param <T>   the type being processed
     */
    public <T> void observeBeanParamCandidates(@WithAnnotations({ BeanParam.class, CookieParam.class, FormParam.class,
            HeaderParam.class, MatrixParam.class, PathParam.class, QueryParam.class, Inject.class, Context.class,
            NormalScope.class, Scope.class, Stereotype.class,
            org.jboss.resteasy.annotations.jaxrs.CookieParam.class, org.jboss.resteasy.annotations.jaxrs.FormParam.class,
            org.jboss.resteasy.annotations.jaxrs.HeaderParam.class, org.jboss.resteasy.annotations.jaxrs.MatrixParam.class,
            org.jboss.resteasy.annotations.jaxrs.PathParam.class,
            org.jboss.resteasy.annotations.jaxrs.QueryParam.class }) @Observes final ProcessAnnotatedType<T> event) {
        // Types added by an extension are recorded too, as they are beans as well
        discoveredTypes.add(event.getAnnotatedType().getJavaClass());
    }

    /**
     * Makes each {@link BeanParam @BeanParam} aggregator of a resource which is not a bean a {@link Dependent @Dependent}
     * bean, and adds {@link Inject @Inject} to its {@code @*Param}-annotated members. CDI then creates the aggregator,
     * and injects all its members, as for an aggregator which is a bean. An aggregator which declares {@code @Inject}
     * is not changed, and a warning names its {@code @*Param}-annotated members without {@code @Inject}. An
     * aggregator which does not declare {@code @Inject} and which CDI cannot create, e.g. one with only constructors
     * whose parameters cannot all be injected, is left to RESTEasy. One which declares {@code @Inject} is a
     * deployment error, see {@link #validateBeanParamTypes(AfterDeploymentValidation, BeanManager)}.
     *
     * @param event the after type discovery event
     */
    public void addBeanParamTypes(@Observes final AfterTypeDiscovery event) {
        for (Class<?> type : beanParamTypes) {
            if (!discoveredTypes.contains(type) && hasBeanConstructor(type)) {
                final AnnotatedTypeConfigurator<?> configurator = event.addAnnotatedType(type,
                        "%s.%s".formatted(BEAN_PARAM_ID, type.getName()));
                configurator.add(Dependent.Literal.INSTANCE);
                if (declaresInject(type)) {
                    final List<String> members = parameterMembers(type);
                    if (!members.isEmpty()) {
                        LogMessages.LOGGER.injectNotAdded(type.getName(), members);
                    }
                } else {
                    addInject(configurator);
                    addConstructorInject(type, configurator);
                }
            }
        }
    }

    /**
     * Logs a warning for each {@link BeanParam @BeanParam} aggregator whose bean has a normal scope. The aggregator is
     * then a client proxy, whose fields do not hold the parameter values, e.g. when validating a {@code @Valid}
     * aggregator.
     * <p>
     * An aggregator which declares {@link Inject @Inject}, but has neither a constructor without parameters nor a
     * constructor annotated with {@code @Inject}, cannot be a CDI bean, and is a deployment error.
     * </p>
     *
     * @param event       the after deployment validation event
     * @param beanManager the bean manager
     */
    public void validateBeanParamTypes(@Observes final AfterDeploymentValidation event, final BeanManager beanManager) {
        for (Class<?> type : beanParamTypes) {
            if (declaresInject(type) && !hasBeanConstructor(type)) {
                event.addDeploymentProblem(new DeploymentException(Messages.MESSAGES.noBeanConstructor(type.getName())));
                continue;
            }
            try {
                final Bean<?> bean = beanManager.resolve(beanManager.getBeans(type));
                if (bean != null && beanManager.isNormalScope(bean.getScope())) {
                    LogMessages.LOGGER.normalScopedBeanParam(type.getName(), "@" + bean.getScope().getSimpleName());
                }
            } catch (AmbiguousResolutionException ignore) {
                // The aggregator is obtained through its @BeanParam qualified bean, so another bean of its type is
                // not an error here
            }
        }
        beanParamTypes.clear();
        // Cleared here rather than after type discovery, as the types added then are processed afterward
        discoveredTypes.clear();
    }

    public Map<Class<?>, Type> getSessionBeanInterface() {
        return sessionBeanInterface;
    }

    @SuppressWarnings("removal")
    protected <T> InjectionTarget<T> wrapInjectionTarget(ProcessInjectionTarget<T> event) {
        final AnnotatedType<T> annotatedType = event.getAnnotatedType();
        return new JaxrsInjectionTarget<>(event.getInjectionTarget(), annotatedType.getJavaClass(),
                cdiInjectedMembers(annotatedType));
    }

    private void addSessionBeanInterface(Bean<?> bean) {
        for (Type type : bean.getTypes()) {
            if ((type instanceof Class<?>) && ((Class<?>) type).isInterface()) {
                Class<?> clazz = (Class<?>) type;
                final Class<?> beanClass = bean.getBeanClass();
                if (Utils.isJaxrsAnnotatedClass(beanClass) || Utils.hasEndpointMethod(clazz)) {
                    sessionBeanInterface.put(bean.getBeanClass(), type);
                    LogMessages.LOGGER.debug(Messages.MESSAGES.typeWillBeUsedForLookup(type, beanClass));
                    return;
                }
            }
        }
        LogMessages.LOGGER.debug(Messages.MESSAGES.noLookupInterface(bean.getBeanClass()));
    }

    private boolean isSessionBean(AnnotatedType<?> annotatedType) {
        for (Annotation annotation : annotatedType.getAnnotations()) {
            Class<?> annotationType = annotation.annotationType();
            if (annotationType.getName().equals(JAKARTA_EJB_STATELESS)
                    || annotationType.getName().equals(JAKARTA_EJB_SINGLETON)) {
                LogMessages.LOGGER.debug(Messages.MESSAGES.beanIsSLSBOrSingleton(annotatedType.getJavaClass()));
                return true; // Do not modify scopes of SLSBs and Singletons
            }
        }
        return false;
    }

    /**
     * Adds {@link Inject @Inject} to {@code @*Param}-annotated fields and setter methods so that CDI injects the
     * parameter values from the beans {@link ResteasyBuildCompatibleExtension} adds.
     * <p>
     * For Jakarta REST annotations ({@code jakarta.ws.rs.*Param}), only {@code @Inject} is added since these
     * annotations are already registered as CDI qualifiers. For RESTEasy-specific annotations
     * ({@code org.jboss.resteasy.annotations.jaxrs.*Param}), the corresponding Jakarta REST annotation is also
     * added, as it is the CDI qualifier.
     * </p>
     */
    private void addInject(final AnnotatedTypeConfigurator<?> configurator) {
        // Fields
        for (AnnotatedFieldConfigurator<?> fieldConfig : configurator.fields()) {
            final AnnotatedField<?> field = fieldConfig.getAnnotated();
            if (field.isAnnotationPresent(Inject.class)) {
                continue;
            }
            if (ParameterAnnotations.QUALIFIERS.stream().anyMatch(field::isAnnotationPresent)) {
                fieldConfig.add(InjectLiteral.INSTANCE);
            } else {
                final Annotation jakartaEquiv = toJakartaParam(field);
                if (jakartaEquiv != null) {
                    fieldConfig.add(InjectLiteral.INSTANCE);
                    fieldConfig.add(jakartaEquiv);
                }
            }
        }

        // Setter methods
        for (AnnotatedMethodConfigurator<?> methodConfig : configurator.methods()) {
            final AnnotatedMethod<?> method = methodConfig.getAnnotated();
            if (method.isAnnotationPresent(Inject.class)) {
                continue;
            }
            if (ParameterAnnotations.QUALIFIERS.stream().anyMatch(method::isAnnotationPresent)) {
                methodConfig.add(InjectLiteral.INSTANCE);
            } else {
                final Annotation jakartaEquiv = toJakartaParam(method);
                if (jakartaEquiv != null) {
                    methodConfig.add(InjectLiteral.INSTANCE);
                    methodConfig.add(jakartaEquiv);
                }
            }
        }
    }

    /**
     * Records the types of the {@link BeanParam @BeanParam} fields, setter methods and method and constructor
     * parameters of the type and its super types, including those of nested aggregators.
     *
     * @param type the resource or aggregator type
     */
    private void collectBeanParamTypes(final Class<?> type) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isAnnotationPresent(BeanParam.class)) {
                    addBeanParamType(field.getType());
                }
            }
            for (Method method : current.getDeclaredMethods()) {
                if (method.isAnnotationPresent(BeanParam.class) && method.getParameterCount() == 1) {
                    addBeanParamType(method.getParameterTypes()[0]);
                }
                collectBeanParamTypes(method.getParameters());
            }
            for (Constructor<?> constructor : current.getDeclaredConstructors()) {
                collectBeanParamTypes(constructor.getParameters());
            }
        }
    }

    private void collectBeanParamTypes(final Parameter[] parameters) {
        for (Parameter parameter : parameters) {
            if (parameter.isAnnotationPresent(BeanParam.class)) {
                addBeanParamType(parameter.getType());
            }
        }
    }

    private void addBeanParamType(final Class<?> type) {
        if (type.isInterface() || type.isPrimitive() || type.isArray() || Modifier.isAbstract(type.getModifiers())
                || (type.getEnclosingClass() != null && !Modifier.isStatic(type.getModifiers()))) {
            return;
        }
        if (beanParamTypes.add(type)) {
            collectBeanParamTypes(type);
        }
    }

    /**
     * Makes a stateless or singleton session bean which does not declare a scope {@link Dependent @Dependent}. The
     * default scopes of the {@link ApplicationPath @ApplicationPath}, {@link Path @Path} and
     * {@link Provider @Provider} stereotypes are not allowed on these session beans, and {@code @Dependent} is the
     * scope they have without the stereotypes.
     *
     * @param event       the event for the session bean
     * @param beanManager the bean manager
     * @param <T>         the type
     */
    private static <T> void makeSessionBeanDependent(final ProcessAnnotatedType<T> event, final BeanManager beanManager) {
        if (!Utils.isScopeDeclared(event.getAnnotatedType(), beanManager, ApplicationPath.class, Path.class,
                Provider.class)) {
            event.configureAnnotatedType().add(Dependent.Literal.INSTANCE);
        }
    }

    private static void registerContextProducer(final AfterBeanDiscovery event, final BeanManager beanManager,
            final Class<?> beanType) {
        registerContextProducer(event, beanManager, beanType, RequestScoped.class);
    }

    private static void registerContextProducer(final AfterBeanDiscovery event, final BeanManager beanManager,
            final Class<?> beanType, final Class<? extends Annotation> scope) {
        if (beanManager.getBeans(beanType).isEmpty()) {
            registerContextProducer(event, beanType, scope);
        }
        // Register a synthetic producer for the @Context CDI qualifier
        event.addBean().addType(beanType)
                .addQualifier(Any.Literal.INSTANCE)
                .addQualifier(Context.Literal.INSTANCE)
                .scope(scope)
                .produceWith(instance -> ResteasyContext.getRequiredContextData(beanType));
    }

    private static void registerContextProducer(final AfterBeanDiscovery event, final Class<?> beanType,
            final Class<? extends Annotation> scope) {
        // Only the required type is added. Adding the transitive type closure would resolve super types, e.g.
        // ServletRequest, which are neither required to be injectable nor checked for an existing bean.
        event.addBean().addType(beanType)
                .addQualifier(Any.Literal.INSTANCE)
                .addQualifier(Default.Literal.INSTANCE)
                .scope(scope)
                .produceWith(instance -> ResteasyContext.getRequiredContextData(beanType));
    }

    /**
     * Creates a filter for RESTEasy property injection which returns {@code true} for the members CDI injects. These are
     * the fields and methods annotated with {@link Inject @Inject} on the final annotated type, which includes the
     * {@code @Inject} annotations the RESTEasy extensions added, e.g. on {@link Context @Context} and {@code @*Param}
     * members.
     *
     * @param annotatedType the annotated type of the bean
     *
     * @return the filter for members RESTEasy should skip
     */
    private static Predicate<Member> cdiInjectedMembers(final AnnotatedType<?> annotatedType) {
        final Set<Member> members = new HashSet<>();
        annotatedType.getFields().stream()
                .filter(f -> f.isAnnotationPresent(Inject.class))
                .forEach(f -> members.add(f.getJavaMember()));
        annotatedType.getMethods().stream()
                .filter(m -> m.isAnnotationPresent(Inject.class))
                .forEach(m -> members.add(m.getJavaMember()));
        return members::contains;
    }

    /**
     * Adds {@link Inject @Inject} to the constructor CDI uses for an aggregator which does not declare an
     * {@code @Inject} constructor. A public constructor is a candidate when each of its parameters is annotated with
     * a parameter annotation, such as {@link QueryParam @QueryParam}, or with {@link Context @Context} and has a
     * context type. The candidate with the most parameters is chosen. Of candidates with the same number of
     * parameters, the first by the names of its parameter types is chosen, and a warning is logged. A RESTEasy
     * parameter annotation on a parameter of the chosen constructor gets its Jakarta REST equivalent, which is the CDI
     * qualifier.
     *
     * @param type         the aggregator type
     * @param configurator the configurator of the aggregator type
     */
    private static void addConstructorInject(final Class<?> type, final AnnotatedTypeConfigurator<?> configurator) {
        final var constructors = configurator.constructors();
        if (constructors.stream().anyMatch(constructor -> constructor.getAnnotated().isAnnotationPresent(Inject.class))) {
            return;
        }
        AnnotatedConstructorConfigurator<?> chosen = null;
        List<String> chosenTypes = List.of();
        boolean ambiguous = false;
        for (AnnotatedConstructorConfigurator<?> constructor : constructors) {
            final AnnotatedConstructor<?> annotated = constructor.getAnnotated();
            final List<? extends AnnotatedParameter<?>> parameters = annotated.getParameters();
            if (!isInjectableConstructor(annotated.getJavaMember())) {
                continue;
            }
            final List<String> types = parameters.stream()
                    .map(parameter -> parameter.getJavaParameter().getType().getTypeName())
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
            LogMessages.LOGGER.ambiguousConstructors(type.getName(), chosenTypes);
        }
        chosen.add(InjectLiteral.INSTANCE);
        for (AnnotatedParameterConfigurator<?> parameter : chosen.params()) {
            final Annotation jakartaEquiv = toJakartaParam(parameter.getAnnotated());
            if (jakartaEquiv != null) {
                parameter.add(jakartaEquiv);
            }
        }
    }

    /**
     * Checks if the type declares {@link Inject @Inject} on a constructor, or if the type or a superclass declares it
     * on a field or method.
     */
    private static boolean declaresInject(final Class<?> type) {
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (constructor.isAnnotationPresent(Inject.class)) {
                return true;
            }
        }
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isAnnotationPresent(Inject.class)) {
                    return true;
                }
            }
            for (Method method : current.getDeclaredMethods()) {
                if (method.isAnnotationPresent(Inject.class)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns the names of the {@code @*Param}-annotated fields and methods of the type and its superclasses which are
     * not annotated with {@link Inject @Inject}.
     */
    private static List<String> parameterMembers(final Class<?> type) {
        final List<String> members = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!field.isAnnotationPresent(Inject.class) && isParameterAnnotated(field)) {
                    members.add(field.getName());
                }
            }
            for (Method method : current.getDeclaredMethods()) {
                if (!method.isAnnotationPresent(Inject.class) && isParameterAnnotated(method)) {
                    members.add(method.getName() + "()");
                }
            }
        }
        return members;
    }

    private static boolean isParameterAnnotated(final AnnotatedElement element) {
        return Arrays.stream(element.getAnnotations())
                .anyMatch(annotation -> ParameterAnnotations.isParameterAnnotation(annotation.annotationType().getName()));
    }

    /**
     * Checks if a constructor of an aggregator is a candidate for {@link Inject @Inject}: it is public, and has
     * parameters which can all be injected.
     */
    private static boolean isInjectableConstructor(final Constructor<?> constructor) {
        return Modifier.isPublic(constructor.getModifiers()) && constructor.getParameterCount() > 0
                && Arrays.stream(constructor.getParameters()).allMatch(ResteasyCdiExtension::isInjectable);
    }

    /**
     * Checks if a constructor parameter of an aggregator can be injected: it is annotated with a parameter
     * annotation other than {@link BeanParam @BeanParam}, or with {@link Context @Context} and has a context type.
     */
    private static boolean isInjectable(final Parameter parameter) {
        if (parameter.isAnnotationPresent(Context.class)) {
            return RequiredContextTypes.isContextType(parameter.getType());
        }
        return Arrays.stream(parameter.getAnnotations())
                .map(annotation -> annotation.annotationType().getName())
                .anyMatch(name -> !name.equals(BeanParam.class.getName())
                        && ParameterAnnotations.isParameterAnnotation(name));
    }

    /**
     * Checks if CDI can create the type: it has a constructor without parameters, one annotated with
     * {@link Inject @Inject}, or, unless the type declares {@code @Inject}, one whose parameters can all be
     * injected.
     */
    private static boolean hasBeanConstructor(final Class<?> type) {
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (constructor.getParameterCount() == 0 || constructor.isAnnotationPresent(Inject.class)
                    || (isInjectableConstructor(constructor) && !declaresInject(type))) {
                return true;
            }
        }
        return false;
    }

    /**
     * If the annotated element has a RESTEasy-specific {@code @*Param} annotation, returns the corresponding
     * Jakarta REST annotation literal with the same value. Returns {@code null} if no RESTEasy annotation is present.
     */
    private static Annotation toJakartaParam(final Annotated annotated) {
        for (Annotation annotation : annotated.getAnnotations()) {
            final Annotation equivalent = ParameterAnnotations.jakartaEquivalent(annotation);
            if (equivalent != null) {
                return equivalent;
            }
        }
        return null;
    }

}
