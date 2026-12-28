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

package org.eclipse.fennec.services.examples.payment.internal;

import java.net.URI;
import java.util.Arrays;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.Registration;
import org.eclipse.fennec.services.common.FrameworkShutdown;
import org.eclipse.fennec.services.common.RetryLaterException;
import org.eclipse.fennec.services.BoolProperty;
import org.eclipse.fennec.services.ServicesFactory;
import org.eclipse.fennec.services.UpdatePolicy;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.DoubleProperty;
import org.eclipse.fennec.services.FlavorKind;
import org.eclipse.fennec.services.FloatProperty;
import org.eclipse.fennec.services.HttpMethod;
import org.eclipse.fennec.services.IntProperty;
import org.eclipse.fennec.services.LongProperty;
import org.eclipse.fennec.services.RestFlavor;
import org.eclipse.fennec.services.RestOperationFlavor;
import org.eclipse.fennec.services.RestParameterBinding;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ShortProperty;
import org.eclipse.fennec.services.StringListProperty;
import org.eclipse.fennec.services.StringProperty;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ParameterBinding;
import org.eclipse.fennec.services.ServiceProvider;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.ComponentServiceObjects;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.jakartars.runtime.JakartarsServiceRuntime;
import org.osgi.service.jakartars.runtime.dto.ApplicationDTO;
import org.osgi.service.jakartars.runtime.dto.ResourceDTO;
import org.osgi.service.jakartars.runtime.dto.RuntimeDTO;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * Publishes the Java Payment implementation into the DDSR broker. Two
 * steps:
 * <ol>
 *   <li><b>Ensure catalog entry:</b> builds a Payment ServiceInterface
 *       (operations, parameters) and posts it via {@link BrokerCatalog#addCatalogEntry}.
 *       Idempotent: an {@code ALREADY_EXISTS} response is swallowed so
 *       the publisher can coexist with other publishers (TS colleague,
 *       another Java instance) that already registered Payment.</li>
 *   <li><b>Publish implementation:</b> builds a ServiceProvider with a
 *       RestFlavor pointing at this bundle's {@code PaymentResource}
 *       and calls {@code DdsrProvider.publish}.</li>
 * </ol>
 * Both run once the Jakarta REST whiteboard lists the resource, not on
 * activation: a provider is announced only while it can be called (FR-P3).
 * Activation and every change of the runtime's {@code service.changecount}
 * ask again, on a thread of this component. So does a failed attempt: a
 * broker or a token issuer that is not up yet is no reason to stay unknown
 * until the next restart (#389).
 *
 * <p>On deactivate the publication is withdrawn.
 */
@Component(
		service = PaymentPublisher.class,
		configurationPid = "org.eclipse.fennec.services.examples.payment",
		// REQUIRE, not OPTIONAL: with an optional configuration the
		// component activates BEFORE the configurator applies the baked-in
		// config and publishes a ghost registration with the OCD defaults
		// (LAN IPs), then re-activates and publishes again — consumers can
		// briefly discover the stale endpoint (O2). The configuration is
		// embedded in the bundle, so requiring it costs nothing.
		configurationPolicy = ConfigurationPolicy.REQUIRE,
		immediate = true)
@Designate(ocd = PaymentPublisher.Config.class)
public final class PaymentPublisher {

	private static final Logger LOG = Logger.getLogger(PaymentPublisher.class.getName());

	@ObjectClassDefinition(name = "DDSR Example Payment Publisher",
			description = "Publishes the Java Payment service into the broker once its resource is served")
	public @interface Config {

		@AttributeDefinition(
				name = "Public URL",
				description = "External URL where the PaymentResource is reachable, e.g. http://192.168.1.6:9091/payments")
		String public_url() default "http://192.168.1.6:9091/payments";

		@AttributeDefinition(
				name = "Broker URL",
				description = "Base URL of the DDSR broker. Used to build the canonical "
						+ "per-catalog-entry URL for SI references in the publish body.")
		String broker_url() default "http://192.168.1.6:8887/ddsr/rest";

		@AttributeDefinition(
				name = "Provider name",
				description = "Symbolic name used for the published ServiceProvider")
		String provider_name() default "payments-java";

		@AttributeDefinition(
				name = "Implementation version",
				description = "Version of the published ServiceImplementation. A second instance with another "
						+ "version coexists (EVERGREEN) or supersedes the first (see update.policy / replaces.version).",
				required = false)
		String impl_version() default "1.0.0";

		@AttributeDefinition(
				name = "Update policy",
				description = "UNSPECIFIED (inherit / broker default DEPRECATE_AND_DRAIN), EVERGREEN, "
						+ "DEPRECATE_AND_DRAIN or HARD_CUTOVER — UPDATE_POLICY.md §2. Only meaningful with replaces.version.",
				required = false)
		String update_policy() default "UNSPECIFIED";

		@AttributeDefinition(
				name = "Replaces version",
				description = "Version of the previously published implementation this one supersedes "
						+ "(same provider.name). Empty = plain publish.",
				required = false)
		String replaces_version() default "";
	}

	// Both are used while activating — the catalog entry is added and the
	// provider published there — so a reference that may arrive later is
	// not resilience but a publisher that runs before it can publish.
	// They were dynamic to survive "transient restarts of downstream
	// services during launch bootstrap"; those restarts were the
	// configuration flapping fixed in #107, and nothing flaps now.
	@Reference
	private DdsrClient client;

	@Reference(target = "(ddsr.broker.transport=rest)")
	private BrokerCatalog catalog;

	@Reference(target = "(emf.name=services)")
	private ComponentServiceObjects<ResourceSet> rsObjects;

	/**
	 * The whiteboard that serves {@link PaymentResource}. Announce only once
	 * it lists the resource (FR-P3): before that, a consumer that finds this
	 * provider gets 404 (seen in the harness, #381). The runtime says that
	 * its deployment changed through {@code service.changecount}, which DS
	 * hands to {@link #runtimeChanged} - for a dynamic reference with
	 * methods, as in the generic distribution; a static field reference
	 * never hears the update.
	 */
	private final AtomicReference<JakartarsServiceRuntime> runtime = new AtomicReference<>();

	/** The name {@link PaymentResource} is registered under. */
	private static final String RESOURCE_NAME = "ddsr-example-payment";

	/** Publishing calls the broker; not on the whiteboard's thread. */
	private final ScheduledThreadPoolExecutor publishing = new ScheduledThreadPoolExecutor(1,
			r -> new Thread(r, "payment-publisher"),
			// The whiteboard may still say something when this is gone.
			new ThreadPoolExecutor.DiscardPolicy());

	private static final long FIRST_WAIT = 1_000;
	private static final long LONGEST_WAIT = 30_000;
	private static final long ASKED_WAIT = 2_000;

	private long wait = FIRST_WAIT;
	private int attempts;
	private ScheduledFuture<?> retry;

	private Config config;
	private boolean closed;
	private BooleanSupplier stopping;

	private Registration registration;

	/**
	 * Held for the life of the registration, not just the publish call:
	 * emf.osgi clears every Resource of a prototype ResourceSet on
	 * ungetService, which would detach paymentApi from its catalog-URL
	 * Resource and leave impl.serviceInterfaces dangling for the next
	 * serialization, e.g. the re-publish on reconnect (#50).
	 */
	private ResourceSet catalogEntryResourceSet;

	@Activate
	void activate(BundleContext context, Config config) {
		// A retry still waiting must not outlive the component.
		publishing.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
		synchronized (this) {
			this.config = config;
			this.stopping = FrameworkShutdown.isUnderWay(context);
		}
		publishing.execute(this::publishOnceServed);
	}

	@Reference(policy = ReferencePolicy.DYNAMIC, updated = "runtimeChanged")
	void bindRuntime(JakartarsServiceRuntime bound) {
		runtime.set(bound);
		publishing.execute(this::publishOnceServed);
	}

	void runtimeChanged(JakartarsServiceRuntime changed) {
		publishing.execute(this::publishOnceServed);
	}

	void unbindRuntime(JakartarsServiceRuntime gone) {
		runtime.compareAndSet(gone, null);
	}

	private synchronized void publishOnceServed() {
		try {
			if (config == null || closed || stopping.getAsBoolean() || registration != null || !served()) {
				return;
			}
			publish(config);
		} catch (RuntimeException failure) {
			LOG.log(Level.WARNING, "[DDSR-Payment-Java] cannot tell whether the resource is served", failure);
		}
	}

	private boolean served() {
		JakartarsServiceRuntime current = runtime.get();
		if (current == null) {
			return false;
		}
		RuntimeDTO dto = current.getRuntimeDTO();
		return Stream.concat(Stream.of(dto.defaultApplication), Arrays.stream(dto.applicationDTOs))
				.filter(Objects::nonNull)
				.map((ApplicationDTO application) -> application.resourceDTOs)
				.filter(Objects::nonNull)
				.flatMap(Arrays::stream)
				.map((ResourceDTO resource) -> resource.name)
				.anyMatch(RESOURCE_NAME::equals);
	}

	private void publish(Config config) {
		attempts++;
		try {
			ServiceInterface paymentApi = ensurePaymentCatalogEntry();

			// Park paymentApi in a Resource whose URI is the canonical
			// catalog-entry URL on the broker. EMF will then serialise
			// every cross-reference to paymentApi (impl.serviceInterfaces,
			// operationFlavors[i].operation) as a cross-document
			// `href="<broker>/catalog/Payment"` rather than embedding the
			// whole SI in the publish body. The broker recognises the
			// URI and rewires to its live catalog entry.
			ResourceSet rs = rsObjects.getService();
			catalogEntryResourceSet = rs;
			String entryUrl = config.broker_url().replaceFirst("/+$", "")
					+ "/catalog/" + paymentApi.getName();
			Resource catalogEntryRes = rs.createResource(
					org.eclipse.emf.common.util.URI.createURI(entryUrl));
			catalogEntryRes.getContents().add(paymentApi);

			URI url = URI.create(config.public_url());
			ServiceProvider provider = buildProvider(config, url, paymentApi);
			ServiceImplementation impl = provider.getImplementations().get(0);

			this.registration = client.provider().publish(provider, impl);
			LOG.info("[DDSR-Payment-Java] published " + config.provider_name()
					+ " at " + url + " (SI ref → " + entryUrl
					+ ") — registration=" + (registration != null ? "ok" : "null")
					+ (attempts > 1 ? " after " + attempts + " attempts" : ""));
		} catch (RuntimeException failure) {
			LOG.log(attempts == 1 ? Level.WARNING : Level.FINE,
					"[DDSR-Payment-Java] publish FAILED (attempt " + attempts + "), it is tried again", failure);
			releaseResourceSet();
			retryAfter(failure);
		}
	}

	/** One retry waits at a time; the resource being deployed anew may have asked in between. */
	private void retryAfter(RuntimeException failure) {
		if (retry != null) {
			retry.cancel(false);
		}
		OptionalLong asked = RetryLaterException.pauseAfter(failure, ASKED_WAIT, LONGEST_WAIT);
		long pause = asked.orElse(wait);
		wait = asked.isPresent() ? FIRST_WAIT : Math.min(wait * 2, LONGEST_WAIT);
		if (!publishing.isShutdown()) {
			retry = publishing.schedule(this::publishOnceServed, pause, TimeUnit.MILLISECONDS);
		}
	}

	@Deactivate
	void deactivate() {
		publishing.shutdown();
		synchronized (this) {
			closed = true;
			withdraw();
		}
	}

	private void withdraw() {
		if (registration != null) {
			try {
				// Deliberately synchronous: deactivation returns only after
				// the broker acknowledged the withdrawal, so consumers are
				// informed while this provider's endpoint is still up
				// (DECISIONS_PARITY FR-P3/D2).
				Diagnostic d = registration.withdraw();
				// stdout, not JUL: shutdown path — JUL's cleanup hook may
				// already have reset the LogManager (DECISIONS_PARITY D14).
				System.out.println("[DDSR-Payment-Java] withdrawn from broker: "
						+ (d == null ? "null" : d.getSeverity() + "/" + d.getCode()));
				if (d != null && d.getSeverity() == DiagnosticSeverity.ERROR) {
					LOG.log(Level.WARNING, "withdraw rejected by the broker: code={0} {1}",
							new Object[] { d.getCode(), d.getMessage() });
				}
			} catch (Exception withdrawFailure) {
				// Shutdown must proceed even against a dead broker — but a
				// failed withdrawal leaves a dangling registration behind
				// and has to be visible, not swallowed. Deliberately NOT
				// only via LOG: on the JVM-shutdown path JUL's own cleanup
				// hook may already have reset the LogManager, and the
				// warning would vanish without a trace (D14).
				System.err.println("[DDSR-Payment-Java] withdraw failed, broker may still list this provider: "
						+ withdrawFailure);
				withdrawFailure.printStackTrace();
				LOG.log(Level.WARNING, "withdraw failed, broker may still list this provider",
						withdrawFailure);
			}
			registration = null;
		}
		releaseResourceSet();
	}

	private void releaseResourceSet() {
		if (catalogEntryResourceSet != null) {
			rsObjects.ungetService(catalogEntryResourceSet);
			catalogEntryResourceSet = null;
		}
	}

	// ------------------------------------------------------------

	private ServiceInterface ensurePaymentCatalogEntry() {
		ServiceInterface payment = ServicesFactory.eINSTANCE.createServiceInterface();
		payment.setName("Payment");
		payment.setVersion("1.0.0");
		payment.setDescription("Payment processing service — charges accounts and reports balances.");
		// The tag overlay's Payment example (#281): paying at once. Not part
		// of the sd1 — the golden fixture stays what it is.
		payment.getTags().add("payment/terms/instant");

		ServiceOperation charge = ServicesFactory.eINSTANCE.createServiceOperation();
		charge.setName("charge");
		charge.setReturnValue(returnValue("double"));
		charge.setDescription("Charge an amount. Returns the remaining balance.");
		charge.getParameters().add(parameter("amount",   0, "double", false, null, "Amount to charge."));
		charge.getParameters().add(parameter("currency", 1, "string", true,  "EUR", "ISO 4217 currency code."));
		payment.getOperations().add(charge);

		ServiceOperation getBalance = ServicesFactory.eINSTANCE.createServiceOperation();
		getBalance.setName("getBalance");
		getBalance.setReturnValue(returnValue("double"));
		getBalance.setDescription("Get current account balance.");
		getBalance.getParameters().add(parameter("accountId", 0, "string", false, null, "The account identifier."));
		payment.getOperations().add(getBalance);

		Diagnostic d = catalog.addCatalogEntry(payment, "payments-java-publisher");
		if (d.getSeverity() == DiagnosticSeverity.ERROR
				&& d.getCode() == 202 /* CODE_CATALOG_ENTRY_ALREADY_EXISTS */) {
			// Someone else (TS colleague, prior run) already added Payment.
			// Fine — keep going with the impl publish.
			LOG.info("[DDSR-Payment-Java] Payment catalog entry already exists, reusing");
			return payment;
		}
		if (d.getSeverity() == DiagnosticSeverity.ERROR
				|| d.getSeverity() == DiagnosticSeverity.CANCEL) {
			throw new IllegalStateException("could not add Payment to catalog: " + d.getMessage());
		}
		LOG.info("[DDSR-Payment-Java] Payment catalog entry added");
		return payment;
	}

	/**
	 * The return slot, a Parameter of its own since #41. NamedElement
	 * forces a name on it; {@code result} is the convention both SDKs
	 * use, and the name never reaches the fingerprint — it has no wire
	 * role.
	 */
	private static Parameter returnValue(String type) {
		Parameter p = ServicesFactory.eINSTANCE.createParameter();
		p.setName("result");
		p.setType(type);
		return p;
	}

	private static Parameter parameter(String name, int index, String type, boolean optional,
			String defaultValue, String description) {
		Parameter p = ServicesFactory.eINSTANCE.createParameter();
		p.setName(name);
		p.setIndex(index);
		p.setType(type);
		p.setOptional(optional);
		if (defaultValue != null) {
			p.setDefaultValue(defaultValue);
		}
		if (description != null) {
			p.setDescription(description);
		}
		return p;
	}

	private static String blankToDefault(String value, String fallback) {
		return value == null || value.isBlank() ? fallback : value;
	}

	private static ServiceProvider buildProvider(Config config, URI url, ServiceInterface paymentApi) {
		ServiceProvider provider = ServicesFactory.eINSTANCE.createServiceProvider();
		provider.setName(config.provider_name());
		provider.setVersion("1.0.0");
		provider.setSymbolicName("org.eclipse.fennec.services.examples.payment");

		ServiceImplementation impl = ServicesFactory.eINSTANCE.createServiceImplementation();
		impl.setName(config.provider_name() + "-rest");
		impl.setVersion(blankToDefault(config.impl_version(), "1.0.0"));
		impl.setImplementationId("org.eclipse.fennec.services.examples.payment.rest");
		impl.setDescription("Java reference Payment implementation");
		// Update policy (UPDATE_POLICY.md §2, harness scenario G): an
		// instance that supersedes an earlier version names it via replaces
		// — a (name, version) stub the broker resolves against the live
		// registration; the SDK ships it as a sibling root of the body.
		UpdatePolicy policy = UpdatePolicy.getByName(blankToDefault(config.update_policy(), "UNSPECIFIED").trim());
		impl.setUpdatePolicy(policy != null ? policy : UpdatePolicy.UNSPECIFIED);
		String replacesVersion = config.replaces_version();
		if (replacesVersion != null && !replacesVersion.isBlank()) {
			ServiceImplementation predecessor = ServicesFactory.eINSTANCE.createServiceImplementation();
			predecessor.setName(impl.getName());
			predecessor.setVersion(replacesVersion.trim());
			predecessor.setImplementationId(impl.getImplementationId());
			impl.setReplaces(predecessor);
		}
		// Use the full paymentApi (not a name-only stub) — the wire side
		// includes it as a sibling root in the bundle so the impl's
		// operation cross-refs below resolve intra-document.
		impl.getServiceInterfaces().add(paymentApi);

		RestFlavor flavor = ServicesFactory.eINSTANCE.createRestFlavor();
		flavor.setName("payments-java-rest");
		flavor.setKind(FlavorKind.REST);
		flavor.setHost(url.getScheme() + "://" + url.getAuthority());
		flavor.setBasePath(url.getPath() != null ? url.getPath() : "");
		flavor.getContentTypes().add("application/json");

		flavor.getOperationFlavors().add(opFlavor("charge",     HttpMethod.POST, "/charge",
				findOperation(paymentApi, "charge")));
		flavor.getOperationFlavors().add(opFlavor("getBalance", HttpMethod.GET,  "/balance",
				findOperation(paymentApi, "getBalance")));

		impl.getFlavors().add(flavor);
		addExampleProperties(impl);
		provider.getImplementations().add(impl);
		return provider;
	}

	/**
	 * A representative set covering every {@code Property} subclass. The
	 * broker copies implementation properties onto the ServiceReference,
	 * where consumers read them and LDAP filters match them. The TS
	 * example provider sets the same keys (with {@code ddsr.provider.lang
	 * = typescript}), so the cross-language tests can assert typed
	 * round-trip fidelity in both directions.
	 */
	private static void addExampleProperties(ServiceImplementation impl) {
		StringProperty lang = ServicesFactory.eINSTANCE.createStringProperty();
		lang.setName("ddsr.provider.lang");
		lang.setValue("java");
		impl.getProperties().add(lang);

		IntProperty ranking = ServicesFactory.eINSTANCE.createIntProperty();
		ranking.setName("service.ranking");
		ranking.setValue(10);
		impl.getProperties().add(ranking);

		LongProperty maxAmount = ServicesFactory.eINSTANCE.createLongProperty();
		maxAmount.setName("payments.maxAmountCents");
		maxAmount.setValue(5_000_000_000L);
		impl.getProperties().add(maxAmount);

		DoubleProperty feeRate = ServicesFactory.eINSTANCE.createDoubleProperty();
		feeRate.setName("payments.feeRate");
		feeRate.setValue(0.025d);
		impl.getProperties().add(feeRate);

		FloatProperty timeout = ServicesFactory.eINSTANCE.createFloatProperty();
		timeout.setName("payments.timeoutSeconds");
		timeout.setValue(1.5f);
		impl.getProperties().add(timeout);

		ShortProperty retries = ServicesFactory.eINSTANCE.createShortProperty();
		retries.setName("payments.maxRetries");
		retries.setValue((short) 3);
		impl.getProperties().add(retries);

		BoolProperty sandbox = ServicesFactory.eINSTANCE.createBoolProperty();
		sandbox.setName("payments.sandbox");
		sandbox.setValue(true);
		impl.getProperties().add(sandbox);

		StringListProperty tags = ServicesFactory.eINSTANCE.createStringListProperty();
		tags.setName("payments.tags");
		tags.getValue().add("demo");
		tags.getValue().add("payments");
		impl.getProperties().add(tags);

		// The tag overlay's Payment example (#281): this provider is the
		// PayPal one. The scheme is what a rule can read; the tag is what
		// it asks for itself.
		StringProperty scheme = ServicesFactory.eINSTANCE.createStringProperty();
		scheme.setName("payment.scheme");
		scheme.setValue("paypal");
		impl.getProperties().add(scheme);
		impl.getTags().add("payment/method/paypal");
	}

	private static RestOperationFlavor opFlavor(String name, HttpMethod method, String path,
			ServiceOperation operation) {
		RestOperationFlavor of = ServicesFactory.eINSTANCE.createRestOperationFlavor();
		of.setName(name);
		of.setMethod(method);
		of.setPath(path);
		of.setOperation(operation);
		of.getProduces().add("application/json");
		// This demo serves every argument as a query parameter. Saying so
		// binds the endpoint to the catalog instead of to a convention: a
		// consumer reads where each value goes instead of guessing from its
		// type (#74).
		for (Parameter parameter : operation.getParameters()) {
			RestParameterBinding binding = ServicesFactory.eINSTANCE.createRestParameterBinding();
			binding.setParameter(parameter);
			binding.setBinding(ParameterBinding.QUERY);
			of.getParameterBindings().add(binding);
		}
		return of;
	}

	private static ServiceOperation findOperation(ServiceInterface iface, String name) {
		for (ServiceOperation op : iface.getOperations()) {
			if (name.equals(op.getName())) {
				return op;
			}
		}
		throw new IllegalStateException("operation '" + name + "' not found on " + iface.getName());
	}
}
