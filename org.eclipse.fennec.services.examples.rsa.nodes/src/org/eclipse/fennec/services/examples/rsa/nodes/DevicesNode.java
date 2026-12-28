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

package org.eclipse.fennec.services.examples.rsa.nodes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;

/**
 * The node that calls devices, there while its certificate is.
 *
 * <p>A role is a configuration, so a node that has to wait for something
 * is a role written when that something is there. Here it is a file; it may
 * as well be a certificate somebody hands over. Until then the framework
 * has no invoker, no client and no import for this node — nothing that
 * could try to connect without a certificate — and the other node does
 * not notice either way.
 */
@Component(immediate = true, configurationPid = "org.eclipse.fennec.services.examples.rsa.nodes.devices",
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class DevicesNode {

	private static final Logger LOG = Logger.getLogger(DevicesNode.class.getName());

	private static final String ROLE = "org.eclipse.fennec.services.rsa.consumer";

	private static final String NODE = "devices";

	@interface Config {
		String keystore();

		String _keystore_password();

		String truststore() default "";

		String _truststore_password() default "";

		String mqtt_url();

		String broker_url();

		String token_uri() default "";

		String client_id() default "";

		String _client_secret() default "";

		String scope() default "";
	}

	@Reference
	private ConfigurationAdmin configurations;

	private Config config;

	private Configuration role;

	private ScheduledExecutorService watch;

	@Activate
	void activate(Config config) {
		this.config = config;
		watch = Executors.newSingleThreadScheduledExecutor(
				task -> Thread.ofPlatform().daemon().name("rsa-example-devices-certificate").unstarted(task));
		watch.scheduleWithFixedDelay(this::look, 0, 1, TimeUnit.SECONDS);
	}

	@Deactivate
	void deactivate() throws InterruptedException {
		watch.shutdown();
		if (watch.awaitTermination(5, TimeUnit.SECONDS)) {
			leave();
		}
	}

	private void look() {
		boolean certified = Files.isReadable(Path.of(config.keystore()));
		try {
			if (certified && role == null) {
				join();
			} else if (!certified && role != null) {
				LOG.info("[RSA-Nodes] the certificate is gone, and the node '" + NODE + "' with it");
				leave();
			}
		} catch (IOException | RuntimeException failed) {
			LOG.log(Level.WARNING, "[RSA-Nodes] could not bring the node '" + NODE + "' in line", failed);
		}
	}

	private void join() throws IOException {
		LOG.info("[RSA-Nodes] there is a certificate now, so there is a node '" + NODE + "'");
		Dictionary<String, Object> settings = new Hashtable<>();
		settings.put("broker.url", config.broker_url());
		settings.put("registry.name", "rsa-devices");
		settings.put("import.interfaces", new String[] { "org.eclipse.fennec.services.examples.rsa.api.*" });
		settings.put("consumer.id", config.client_id().isEmpty() ? "rsa-devices" : config.client_id());
		settings.put("import.flavors", new String[] { "fennec.mqtt" });
		settings.put("discovery.flavor", "fennec.rest");
		settings.put("mqtt.url", config.mqtt_url());
		settings.put("tls.keystore", config.keystore());
		settings.put(".tls.keystore.password", config._keystore_password());
		settings.put("tls.truststore", config.truststore());
		settings.put(".tls.truststore.password", config._truststore_password());
		settings.put("token.uri", config.token_uri());
		settings.put("client.id", config.client_id());
		settings.put(".client.secret", config._client_secret());
		settings.put("scope", config.scope());
		role = configurations.getFactoryConfiguration(ROLE, NODE, "?");
		role.update(settings);
	}

	private void leave() {
		if (role == null) {
			return;
		}
		try {
			role.delete();
		} catch (IOException | IllegalStateException gone) {
			LOG.log(Level.FINE, "[RSA-Nodes] the role was already gone", gone);
		}
		role = null;
	}
}
