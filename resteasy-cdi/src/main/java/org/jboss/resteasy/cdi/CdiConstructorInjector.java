package org.jboss.resteasy.cdi;

import java.lang.reflect.Type;
import java.util.Map;

import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.ws.rs.WebApplicationException;

import org.jboss.resteasy.cdi.i18n.LogMessages;
import org.jboss.resteasy.cdi.i18n.Messages;
import org.jboss.resteasy.spi.ApplicationException;
import org.jboss.resteasy.spi.ConstructorInjector;
import org.jboss.resteasy.spi.Failure;
import org.jboss.resteasy.spi.HttpRequest;
import org.jboss.resteasy.spi.HttpResponse;
import org.jboss.resteasy.spi.ResteasyProviderFactory;

/**
 * This ConstructorInjector implementation uses CDI's BeanManager to obtain
 * a contextual instance of a bean.
 *
 * @author Jozef Hartinger
 *
 */
public class CdiConstructorInjector implements ConstructorInjector {
    private final BeanManager manager;
    private final Type type;
    private final ResteasyProviderFactory providerFactory;
    private final Map<Type, BeanReference> instances;

    /**
     * Creates an injector which obtains the instances of the type from CDI.
     *
     * @param type            the type of the bean
     * @param manager         the bean manager
     * @param providerFactory the factory which closes the {@link Dependent @Dependent} instance created without a
     *                        request
     * @param instances       the {@link Dependent @Dependent} instances created without a request, shared by the
     *                        injectors of the deployment so each type has one instance
     */
    CdiConstructorInjector(final Type type, final BeanManager manager, final ResteasyProviderFactory providerFactory,
            final Map<Type, BeanReference> instances) {
        this.type = type;
        this.manager = manager;
        this.providerFactory = providerFactory;
        this.instances = instances;
    }

    @Override
    public Object construct(boolean unwrapAsync) {
        return construct((HttpRequest) null);
    }

    @Override
    public Object construct(HttpRequest request, HttpResponse response, boolean unwrapAsync)
            throws Failure, WebApplicationException, ApplicationException {
        return construct(request);
    }

    @Override
    public Object injectableArguments(boolean unwrapAsync) {
        return null;
    }

    @Override
    public Object injectableArguments(HttpRequest request, HttpResponse response, boolean unwrapAsync) throws Failure {
        return injectableArguments(unwrapAsync);
    }

    private Object construct(final HttpRequest request) {
        if (LogMessages.LOGGER.isDebugEnabled()) //keep this check for performance reasons, as toString() is expensive on CDI Bean
        {
            LogMessages.LOGGER.debug(Messages.MESSAGES.beansFound(type, manager.getBeans(type)));
        }

        // Ambiguous dependency may occur if a resource has subclasses, which findBean() excludes
        final Bean<?> bean = BeanManagerSupport.findBean(manager, type);
        // Only a provider is created once for each of its contracts. Other types created without a request, e.g. a
        // StringParameterUnmarshaller for each parameter, need their own instance.
        if (request == null && bean != null && bean.getScope() == Dependent.class && type instanceof Class<?> clazz
                && Utils.isProviderContract(clazz)) {
            return dependentInstance(bean);
        }
        return BeanManagerSupport.resolveBean(request, manager, type, bean);
    }

    /**
     * Returns the one instance of a {@link Dependent @Dependent} provider created without a request. The provider
     * factory creates a provider once for each of its contracts, and destroys the instance when it is closed.
     */
    private Object dependentInstance(final Bean<?> bean) {
        final BeanReference existing = instances.get(type);
        if (existing != null) {
            return existing.instance();
        }
        // Not computeIfAbsent(), as creating the instance may create another instance of the deployment
        final BeanReference created = BeanManagerSupport.createReference(manager, type, bean);
        final BeanReference previous = instances.putIfAbsent(type, created);
        if (previous != null) {
            created.close();
            return previous.instance();
        }
        providerFactory.addCloseable(() -> {
            instances.remove(type, created);
            created.close();
        });
        return created.instance();
    }
}
