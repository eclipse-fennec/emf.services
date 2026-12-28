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

package org.eclipse.fennec.services.client.rest.internal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.Executors;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.ComponentServiceObjects;

import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import jakarta.ws.rs.client.ClientBuilder;

/**
 * A transport with the HTTP client our launches carry, and a server for it
 * on the loopback address: what the client does with a connection is not to
 * be seen with a fake of it.
 */
final class RealHttp implements AutoCloseable {

	private final HttpServer server;

	private RestTransport transport;

	RealHttp() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(Executors.newCachedThreadPool(task -> {
			Thread thread = new Thread(task, "real-http");
			thread.setDaemon(true);
			return thread;
		}));
		server.start();
	}

	void serve(String path, HttpHandler handler) {
		server.createContext(path, handler);
	}

	String url(String path) {
		return "http://127.0.0.1:" + server.getAddress().getPort() + path;
	}

	/** A transport whose broker is {@code /broker} of this server. */
	RestTransport transport(Map<String, Object> settings) {
		transport = new RestTransport();
		@SuppressWarnings("unchecked")
		ComponentServiceObjects<ClientBuilder> builders = mock(ComponentServiceObjects.class);
		when(builders.getService()).thenAnswer(call -> ClientBuilder.newBuilder());
		set(transport, "clientBuilders", builders);
		@SuppressWarnings("unchecked")
		ComponentServiceObjects<ResourceSet> resourceSets = mock(ComponentServiceObjects.class);
		when(resourceSets.getService()).thenAnswer(call -> {
			ResourceSet resourceSet = new ResourceSetImpl();
			resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap()
					.put(Resource.Factory.Registry.DEFAULT_EXTENSION, new XMIResourceFactoryImpl());
			resourceSet.getPackageRegistry().put(ServicesPackage.eNS_URI, ServicesPackage.eINSTANCE);
			return resourceSet;
		});
		set(transport, "rsObjects", resourceSets);
		TokenSupplier noTokens = () -> null;
		set(transport, "brokerTokens", noTokens);
		set(transport, "providerTokens", noTokens);
		BundleContext context = mock(BundleContext.class);
		when(context.getProperty(any())).thenReturn("uuid");
		transport.activate(context, config(settings));
		return transport;
	}

	/** The transport's configuration: its defaults, and what the test says by method name. */
	RestTransport.Config config(Map<String, Object> settings) {
		return (RestTransport.Config) Proxy.newProxyInstance(RealHttp.class.getClassLoader(),
				new Class<?>[] { RestTransport.Config.class }, (proxy, method, args) -> {
					if (settings.containsKey(method.getName())) {
						return settings.get(method.getName());
					}
					return "broker_url".equals(method.getName()) ? url("/broker") : method.getDefaultValue();
				});
	}

	static void set(Object target, String name, Object value) {
		try {
			Field field = target.getClass().getDeclaredField(name);
			field.setAccessible(true);
			field.set(target, value);
		} catch (ReflectiveOperationException renamed) {
			throw new IllegalStateException(renamed);
		}
	}

	@Override
	public void close() {
		if (transport != null) {
			transport.deactivate();
		}
		server.stop(0);
	}
}
