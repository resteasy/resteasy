package org.jboss.resteasy.core;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.WebApplicationException;

import org.jboss.resteasy.resteasy_jaxrs.i18n.Messages;
import org.jboss.resteasy.spi.ApplicationException;
import org.jboss.resteasy.spi.Failure;
import org.jboss.resteasy.spi.HttpRequest;
import org.jboss.resteasy.spi.HttpResponse;
import org.jboss.resteasy.spi.InternalServerErrorException;
import org.jboss.resteasy.spi.MethodInjector;
import org.jboss.resteasy.spi.ResteasyAsynchronousContext;
import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.jboss.resteasy.spi.ValueInjector;
import org.jboss.resteasy.spi.metadata.MethodParameter;
import org.jboss.resteasy.spi.metadata.ResourceLocator;
import org.jboss.resteasy.spi.validation.GeneralValidator;
import org.jboss.resteasy.spi.validation.GeneralValidatorCDI;

/**
 * @author <a href="mailto:bill@burkecentral.com">Bill Burke</a>
 * @version $Revision: 1 $
 */
public class MethodInjectorImpl implements MethodInjector {
    protected ValueInjector[] params;
    protected ResteasyProviderFactory factory;
    protected ResourceLocator method;
    protected Method interfaceBasedMethod;
    protected boolean expectsBody;

    public MethodInjectorImpl(final ResourceLocator resourceMethod, final ResteasyProviderFactory factory) {
        this.factory = factory;
        this.method = resourceMethod;
        this.interfaceBasedMethod = findInterfaceBasedMethod(resourceMethod.getResourceClass().getClazz(),
                resourceMethod.getMethod());
        params = new ValueInjector[resourceMethod.getParams().length];
        int i = 0;
        for (MethodParameter parameter : resourceMethod.getParams()) {
            params[i] = factory.getInjectorFactory().createParameterExtractor(parameter, factory);
            if (params[i] instanceof MessageBodyParameterInjector)
                expectsBody = true;
            i++;
        }
    }

    @Override
    public boolean expectsBody() {
        return expectsBody;
    }

    public static Method findInterfaceBasedMethod(Class<?> root, Method method) {
        if (method.getDeclaringClass().isInterface() || root.isInterface())
            return method;

        for (Class<?> intf : root.getInterfaces()) {
            try {
                return intf.getMethod(method.getName(), method.getParameterTypes());
            } catch (NoSuchMethodException ignored) {
            }
        }

        if (root.getSuperclass() == null || root.getSuperclass().equals(Object.class))
            return method;
        return findInterfaceBasedMethod(root.getSuperclass(), method);

    }

    public ValueInjector[] getParams() {
        return params;
    }

    @SuppressWarnings("unchecked")
    @Override
    public Object injectArguments(HttpRequest input, HttpResponse response) {
        try {
            if (params != null && params.length > 0) {
                Object[] args = new Object[params.length];
                int i = 0;
                CompletionStage<Object> ret = null;
                for (ValueInjector extractor : params) {
                    int j = i++;
                    Object injectedObject = extractor.inject(input, response, true);
                    if (injectedObject != null && injectedObject instanceof CompletionStage) {
                        if (ret == null)
                            ret = CompletableFuture.completedFuture(null);
                        ret = ret.thenCompose(v -> ((CompletionStage<Object>) injectedObject)
                                .thenApply(value -> args[j] = CompletionStageHolder.resolve(value)));
                    } else {
                        args[j] = CompletionStageHolder.resolve(injectedObject);
                    }
                }
                if (ret == null)
                    return args;
                else
                    return ret.thenApply(v -> args);
            } else
                return null;
        } catch (WebApplicationException we) {
            throw we;
        } catch (Failure f) {
            throw f;
        } catch (Exception e) {
            BadRequestException badRequest = new BadRequestException(
                    Messages.MESSAGES.failedProcessingArguments(method.toString()), e);
            throw badRequest;
        }
    }

    @Override
    public Object invoke(HttpRequest request, HttpResponse httpResponse, Object resource) throws Failure, ApplicationException {
        Object argsObj = injectArguments(request, httpResponse);
        if (argsObj == null || !(argsObj instanceof CompletionStage)) {
            Object returnObj = invoke(request, httpResponse, resource, (Object[]) argsObj);
            if (returnObj instanceof CompletionStage) {
                @SuppressWarnings("rawtypes")
                CompletionStage cs = (CompletionStage) returnObj;
                return new CompletionStageHolder(cs);
            } else {
                return returnObj;
            }
        }
        @SuppressWarnings("unchecked")
        CompletionStage<Object[]> stagedArgs = (CompletionStage<Object[]>) argsObj;
        return stagedArgs.thenCompose(args -> {
            // The arguments were resolved asynchronously. If the response completed in the meantime, e.g. because of a
            // timeout, the request may already have completed, so the resource method must not be invoked. Otherwise,
            // the invocation is tracked as a dispatch so the request does not complete, e.g. destroying the resource,
            // while the resource method is invoked.
            if (isResponseDone(request) || !RequestCompletion.dispatchResumed(request)) {
                return CompletableFuture.failedStage(
                        Messages.MESSAGES.responseAlreadyCompleted(method.toString()));
            }
            try {
                return CompletableFuture.completedFuture(invoke(request, httpResponse, resource, args));
            } finally {
                RequestCompletion.dispatchEnded(request, httpResponse);
            }
        });
    }

    /**
     * Creates a plain, container-unmanaged instance of the resource class. This is only used when a resource method is
     * declared on the bean class, but is not exposed through any interface implemented by the proxy. An example is a
     * method on a {@code @Stateless @Local(Iface.class)} EJB that is not declared on {@code Iface}. Such a method is
     * not an EJB business method and the proxy cannot be used to invoke it. The method is invoked without any container
     * services such as transactions, security or resource injection.
     */
    private Object createPlainInstance() {
        final Class<?> beanClass = method.getResourceClass().getClazz();
        try {
            final Constructor<?> ctor = beanClass.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new InternalServerErrorException(
                    "Unable to create a plain instance of " + beanClass.getName() + " to invoke " + method, e);
        }
    }

    private Object invoke(HttpRequest request, HttpResponse httpResponse, Object resource, Object[] args) {
        GeneralValidator validator = GeneralValidator.class.cast(request.getAttribute(GeneralValidator.class.getName()));
        if (validator != null) {
            validator.validateAllParameters(request, resource, method.getMethod(), args);
        }

        Object target = resource;
        Method invokedMethod = method.getMethod();
        if (!invokedMethod.getDeclaringClass().isAssignableFrom(resource.getClass())) {
            // invokedMethod is for when the target object might be a proxy and
            // resteasy is getting the bean class to introspect.
            // In other words ResourceMethod.getMethod() does not have the same declared class as the proxy:
            // An example is a proxied Spring bean that is a resource
            // interface ProxiedInterface { String get(); }
            // @Path("resource") class MyResource implements ProxiedInterface {
            //     @GET String get() {...}
            // }
            //
            invokedMethod = interfaceBasedMethod;
            // The method is still not invokable on the proxy. It is only declared on the bean class and not on any
            // interface, e.g. a @Local EJB method that is not on the @Local interface. Invoke it on a plain instance.
            if (!invokedMethod.getDeclaringClass().isAssignableFrom(resource.getClass())) {
                target = createPlainInstance();
            }
        }

        Object result = null;
        try {
            result = invokedMethod.invoke(target, args);
        } catch (IllegalAccessException e) {
            throw new InternalServerErrorException(Messages.MESSAGES.notAllowedToReflectOnMethod(method.toString()), e);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (validator instanceof GeneralValidatorCDI) {
                GeneralValidatorCDI.class.cast(validator).checkForConstraintViolations(request, e);
            }
            throw new ApplicationException(cause);
        } catch (IllegalArgumentException e) {
            String msg = Messages.MESSAGES.badArguments(method.toString() + "  (");
            if (args != null) {
                boolean first = false;
                for (Object arg : args) {
                    if (!first) {
                        first = true;
                    } else {
                        msg += ",";
                    }
                    if (arg == null) {
                        msg += " null";
                        continue;
                    }
                    msg += " " + arg.getClass().getName() + " " + arg;
                }
            }
            msg += " )";
            throw new InternalServerErrorException(msg, e);
        }
        if (validator != null) {
            validator.validateReturnValue(request, resource, method.getMethod(), result);
        }
        return result;
    }

    private static boolean isResponseDone(final HttpRequest request) {
        final ResteasyAsynchronousContext asyncContext = request.getAsyncContext();
        return asyncContext.isSuspended() && asyncContext.getAsyncResponse().isDone();
    }

}
