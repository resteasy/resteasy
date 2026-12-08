/*
 * Copyright The RESTEasy Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.jboss.resteasy.cdi.i18n;

import java.lang.annotation.Annotation;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Type;
import java.util.Set;

import jakarta.enterprise.inject.spi.Bean;

import org.jboss.logging.annotations.Message;
import org.jboss.logging.annotations.Message.Format;
import org.jboss.logging.annotations.MessageBundle;

@MessageBundle(projectCode = "RESTEASY")
public interface Messages {
    Messages MESSAGES = org.jboss.logging.Messages.getBundle(MethodHandles.lookup(), Messages.class);

    @Message(id = 10500, value = "ProcessInjectionTarget.getAnnotatedType() returned null. As a result, property injection will not work.")
    String annotatedTypeNull();

    @Message(id = 10505, value = "Bean {0} does not have the scope defined. Binding to {1}.", format = Format.MESSAGE_FORMAT)
    String beanDoesNotHaveScopeDefined(Class<?> clazz, Annotation scope);

    @Message(id = 10510, value = "Bean {0} has a scope defined.", format = Format.MESSAGE_FORMAT)
    String beanHasScopeDefined(Class<?> clazz);

    @Message(id = 10515, value = "Bean {0} is a SLSB or Singleton. Leaving scope unmodified.", format = Format.MESSAGE_FORMAT)
    String beanIsSLSBOrSingleton(Class<?> clazz);

    @Message(id = 10520, value = "Beans found for {0} : {1}", format = Format.MESSAGE_FORMAT)
    String beansFound(Type type, Set<Bean<?>> beans);

    @Message(id = 10525, value = "Discovered CDI bean which is jakarta.ws.rs.core.Application subclass {0}.", format = Format.MESSAGE_FORMAT)
    String discoveredCDIBeanApplication(String classname);

    @Message(id = 10530, value = "Discovered CDI bean which is a provider {0}.", format = Format.MESSAGE_FORMAT)
    String discoveredCDIBeanJaxRsProvider(String classname);

    @Message(id = 10535, value = "Discovered CDI bean which is a resource {0}.", format = Format.MESSAGE_FORMAT)
    String discoveredCDIBeanJaxRsResource(String classname);

    @Message(id = 10540, value = "Doing a lookup for BeanManager in {0}", format = Format.MESSAGE_FORMAT)
    String doingALookupForBeanManager(String name);

    @Message(id = 10545, value = "Error occurred trying to look up via ServletContext.")
    String errorOccurredLookingUpServletContext();

    @Message(id = 10550, value = "Error occurred trying to look up via CDI util.")
    String errorOccurredLookingUpViaCDIUtil();

    @Message(id = 10555, value = "Found BeanManager at java:app/BeanManager")
    String foundBeanManagerAtJavaApp();

    @Message(id = 10560, value = "Found BeanManager at java:comp/BeanManager")
    String foundBeanManagerAtJavaComp();

    @Message(id = 10565, value = "Found BeanManager in ServletContext")
    String foundBeanManagerInServletContext();

    @Message(id = 10570, value = "Found BeanManager via CDI Util")
    String foundBeanManagerViaCDI();

    @Message(id = 10575, value = "No CDI beans found for {0}. Using default ConstructorInjector.", format = Format.MESSAGE_FORMAT)
    String noCDIBeansFound(Class<?> clazz);

    @Message(id = 10580, value = "No lookup interface found for {0}", format = Format.MESSAGE_FORMAT)
    String noLookupInterface(Class<?> clazz);

    @Message(id = 10585, value = "JaxrsInjectionTarget skipping validation outside of Resteasy context")
    String skippingValidationOutsideResteasyContext();

    @Message(id = 10590, value = "{0} will be used for {1} lookup", format = Format.MESSAGE_FORMAT)
    String typeWillBeUsedForLookup(Type type, Class<?> clazz);

    @Message(id = 10595, value = "Unable to find CDI class ")
    String unableToFindCDIClass();

    @Message(id = 10600, value = "Unable to find ServletContext class.")
    String unableToFindServletContextClass();

    @Message(id = 10605, value = "Unable to lookup BeanManager.")
    String unableToLookupBeanManager();

    @Message(id = 10610, value = "Unable to obtain BeanManager from {0}", format = Format.MESSAGE_FORMAT)
    String unableToObtainBeanManager(String name);

    @Message(id = 10615, value = "Unable to obtain ResteasyCdiExtension instance.")
    String unableToObtainResteasyCdiExtension();

    @Message(id = 10620, value = "Unable to perform JNDI lookups. You are probably running on GAE.")
    String unableToPerformJNDILookups();

    @Message(id = 10625, value = "Using CdiConstructorInjector for class {0}.", format = Format.MESSAGE_FORMAT)
    String usingCdiConstructorInjector(Class<?> clazz);

    @Message(id = 10630, value = "Using {0} for lookup of Session Bean {1}.", format = Format.MESSAGE_FORMAT)
    String usingInterfaceForLookup(Type type, Class<?> clazz);

    @Message(id = 10635, value = "Unable to resolve CDI bean for resource class %s.")
    IllegalStateException unableToResolveBean(String classname);

    @Message(id = 10640, value = "Cannot resolve parameter name from annotation @%s(\"%s\"). Ensure -parameters was passed when compiling.")
    IllegalStateException cannotResolveParamName(String annotationName, String value);

    @Message(id = 10645, value = "Cannot resolve annotation @%s on %s")
    IllegalStateException failedToFindAnnotation(String annotationName, String typeDescription);

    @Message(id = 10650, value = "Cannot inject %s with @Context. The deployed Application is %s.")
    IllegalStateException applicationTypeNotDeployed(String requestedType, String deployedType);

    @Message(id = 10655, value = "Unable to find contextual data of type %s. The type is only available while a request is being processed.")
    IllegalStateException unableToFindContextualData(String type);

    // @Message(id = 10660, value = "%s is a bean of type %s. Beans for the Jakarta REST context types are provided by the implementation and must not be defined by applications.")
    // DefinitionException contextTypeBeanDefined(Bean<?> bean, String type);

    @Message(id = 10665, value = "Unable to resolve a CDI bean of type %s with the qualifiers %s.")
    IllegalStateException unableToResolveBeanType(String type, String qualifiers);

    // @Message(id = 10670, value = "%s is a provider declared @Dependent. Providers must be @ApplicationScoped or @Singleton.")
    // DefinitionException dependentProvider(String type);

    @Message(id = 10675, value = "%s declares @Inject, but has neither a constructor without parameters nor a constructor annotated with @Inject, so it cannot be a CDI bean. Annotate one of its constructors with @Inject.")
    String noBeanConstructor(String type);
}
