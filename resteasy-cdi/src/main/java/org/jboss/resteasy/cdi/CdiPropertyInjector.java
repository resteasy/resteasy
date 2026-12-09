package org.jboss.resteasy.cdi;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.concurrent.CompletionStage;

import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.ws.rs.WebApplicationException;

import org.jboss.resteasy.spi.ApplicationException;
import org.jboss.resteasy.spi.Failure;
import org.jboss.resteasy.spi.HttpRequest;
import org.jboss.resteasy.spi.HttpResponse;
import org.jboss.resteasy.spi.PropertyInjector;

/**
 * JAX-RS property injection is performed twice on CDI Beans. Firstly by the JaxrsInjectionTarget
 * wrapper and then again by RESTEasy (which operates on Weld proxies instead of the underlying instances).
 * To eliminate this, we enabled the injector only for non-CDI beans (JAX-RS components outside of BDA) or
 * CDI components that are not JAX-RS components.
 *
 * @author <a href="mailto:jharting@redhat.com">Jozef Hartinger</a>
 */
public class CdiPropertyInjector implements PropertyInjector {

    private final PropertyInjector delegate;
    private final Class<?> clazz;
    private final boolean injectorEnabled;

    public CdiPropertyInjector(final PropertyInjector delegate, final Class<?> clazz,
            final Map<Class<?>, Type> sessionBeanInterface, final BeanManager manager) {
        this(delegate, clazz, sessionBeanInterface,
                BeanManagerSupport.resolveRequiredSingleton(manager, ResteasyBeanContainer.class),
                BeanManagerSupport.resolveRequiredSingleton(manager, SessionBeans.class));
    }

    CdiPropertyInjector(final PropertyInjector delegate, final Class<?> clazz, final ResteasyBeanContainer beanContainer,
            final SessionBeans sessionBeans) {
        this(delegate, clazz, sessionBeans.interfaces(), beanContainer, sessionBeans);
    }

    private CdiPropertyInjector(final PropertyInjector delegate, final Class<?> clazz,
            final Map<Class<?>, Type> sessionBeanInterface, final ResteasyBeanContainer beanContainer,
            final SessionBeans sessionBeans) {
        this.delegate = delegate;
        this.clazz = clazz;
        // Instances created by the container are injected by the JaxrsInjectionTarget. The bean container excludes the
        // classes of Application.getSingletons() instances, which are created by the application and injected here.
        // Session beans are not in the bean container.
        this.injectorEnabled = !sessionBeanInterface.containsKey(clazz)
                && !(Utils.isJaxrsComponent(clazz) && (beanContainer.contains(clazz) || sessionBeans.contains(clazz)));
    }

    @Override
    public CompletionStage<Void> inject(Object target, boolean unwrapAsync) {
        if (injectorEnabled) {
            return delegate.inject(target, unwrapAsync);
        }
        return null;
    }

    @Override
    public CompletionStage<Void> inject(HttpRequest request, HttpResponse response, Object target, boolean unwrapAsync)
            throws Failure, WebApplicationException, ApplicationException {
        if (injectorEnabled) {
            return delegate.inject(request, response, CdiProxyUnwrapper.unwrapIfRequired(target), unwrapAsync);
        }
        return null;
    }

    @Override
    public String toString() {
        return "CdiPropertyInjector (enabled: " + injectorEnabled + ") for " + clazz;
    }
}
