/********************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Data In Motion Consulting - initial implementation
 ********************************************************************/

package org.eclipse.fennec.services.m2t.example;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.List;

import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.client.announce.ServedContract;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.jakartars.runtime.JakartarsServiceRuntime;
import org.osgi.service.jakartars.runtime.dto.ApplicationDTO;
import org.osgi.service.jakartars.runtime.dto.ResourceDTO;
import org.osgi.service.jakartars.runtime.dto.RuntimeDTO;

/**
 * What the generated publisher does: when it says that the contract is to
 * be announced, and in which order it goes.
 */
class DirectoryJavaRestPublisherTest {

	@Test
	@DisplayName("it is announced once the whiteboard lists the endpoint, and no longer when the endpoint has gone")
	void announcedWhileTheEndpointIsThere() throws Exception {
		Framework framework = new Framework();
		DirectoryJavaRestPublisher publisher = framework.publisher();
		framework.lists("something-else");
		publisher.bindWhiteboard(framework.whiteboard);
		publisher.activate(framework.context, framework.config());

		assertThat(framework.events)
			.as("registered, saying not yet, and the announcement is configured to wait for it")
			.containsExactly("registered publish=false",
					"configured " + ServedContract.announceTarget(DirectoryJavaRestPublisher.PID));

		framework.events.clear();
		framework.lists("directory-rest");
		publisher.updatedWhiteboard(framework.whiteboard);
		publisher.updatedWhiteboard(framework.whiteboard);
		framework.lists("something-else");
		publisher.updatedWhiteboard(framework.whiteboard);

		assertThat(framework.events).containsExactly("changed publish=true", "changed publish=false");
	}

	@Test
	@DisplayName("on the way down the condition goes first: the withdrawal hangs on it")
	void withdrawnBeforeAnythingElse() throws Exception {
		Framework framework = new Framework();
		DirectoryJavaRestPublisher publisher = framework.publisher();
		framework.lists("directory-rest");
		publisher.bindWhiteboard(framework.whiteboard);
		publisher.activate(framework.context, framework.config());
		framework.events.clear();

		publisher.deactivate();

		assertThat(framework.events).containsExactly("unregistered", "configuration deleted", "resource set returned");
	}

	/** What the component meets, recording what it does with it. */
	private static final class Framework {

		private final List<String> events = new ArrayList<>();

		private final RuntimeDTO listed = new RuntimeDTO();

		private final JakartarsServiceRuntime whiteboard = fake(JakartarsServiceRuntime.class,
				(method, arguments) -> "getRuntimeDTO".equals(method) ? listed : null);

		private final BundleContext context = fake(BundleContext.class, (method, arguments) -> switch (method) {
			case "getBundles" -> new Bundle[] { fake(Bundle.class, (asked, path) -> switch (asked) {
				case "getSymbolicName" -> "the.provider";
				case "getEntry" -> Path.of(String.valueOf(path[0])).toUri().toURL();
				default -> null;
			}) };
			case "registerService" -> registered((Dictionary<?, ?>) arguments[2]);
			default -> null;
		});

		private ServiceRegistration<?> registered(Dictionary<?, ?> properties) {
			events.add("registered publish=" + properties.get("publish"));
			return fake(ServiceRegistration.class, (method, arguments) -> {
				if ("setProperties".equals(method)) {
					events.add("changed publish=" + ((Dictionary<?, ?>) arguments[0]).get("publish"));
				} else if ("unregister".equals(method)) {
					events.add("unregistered");
				}
				return null;
			});
		}

		private void lists(String resource) {
			ResourceDTO answers = new ResourceDTO();
			answers.name = resource;
			listed.defaultApplication = new ApplicationDTO();
			listed.defaultApplication.name = ".default";
			listed.defaultApplication.resourceDTOs = new ResourceDTO[] { answers };
			listed.applicationDTOs = new ApplicationDTO[0];
		}

		private DirectoryJavaRestPublisher publisher() throws Exception {
			DirectoryJavaRestPublisher publisher = new DirectoryJavaRestPublisher();
			inject(publisher, "configurations", fake(ConfigurationAdmin.class,
					(method, arguments) -> fake(Configuration.class, (change, values) -> {
						if ("update".equals(change)) {
							events.add("configured " + ((Dictionary<?, ?>) values[0]).get(ServedContract.SERVED_TARGET));
						} else if ("delete".equals(change)) {
							events.add("configuration deleted");
						}
						return null;
					})));
			inject(publisher, "resourceSets", fake(ComponentServiceObjects.class, (method, arguments) -> {
				if ("getService".equals(method)) {
					ResourceSet resourceSet = new ResourceSetImpl();
					resourceSet.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
					resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().put("xmi",
							new XMIResourceFactoryImpl());
					return resourceSet;
				}
				events.add("resource set returned");
				return null;
			}));
			return publisher;
		}

		private DirectoryJavaRestPublisher.Config config() {
			return fake(DirectoryJavaRestPublisher.Config.class, (method, arguments) -> switch (method) {
				case "model_bundle" -> "the.provider";
				case "model_entry" -> "model/persons-impl.xmi";
				default -> DirectoryJavaRestPublisher.Config.class.getMethod(method).getDefaultValue();
			});
		}

		private static void inject(Object component, String field, Object service) throws Exception {
			Field reference = component.getClass().getDeclaredField(field);
			reference.setAccessible(true);
			reference.set(component, service);
		}

		private interface Answer {
			Object to(String method, Object[] arguments) throws Throwable;
		}

		private static <T> T fake(Class<T> type, Answer answer) {
			return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
					(proxy, method, arguments) -> switch (method.getName()) {
						case "hashCode" -> System.identityHashCode(proxy);
						case "equals" -> proxy == arguments[0];
						default -> answer.to(method.getName(), arguments);
					}));
		}
	}
}
