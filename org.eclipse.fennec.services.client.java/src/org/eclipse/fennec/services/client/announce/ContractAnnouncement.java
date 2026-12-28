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

package org.eclipse.fennec.services.client.announce;

import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.eclipse.emf.common.util.URI;
import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.DiagnosticSeverity;
import org.eclipse.fennec.services.ServiceImplementation;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceProvider;
import org.eclipse.fennec.services.broker.core.BrokerCatalog;
import org.eclipse.fennec.services.broker.core.ContractAddressing;
import org.eclipse.fennec.services.common.FrameworkShutdown;
import org.eclipse.fennec.services.common.RetryLaterException;
import org.eclipse.fennec.services.client.DdsrClient;
import org.eclipse.fennec.services.client.Registration;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;

/**
 * Announces one contract a distribution serves, for as long as it is to
 * be announced.
 *
 * <p>Serving and announcing are two jobs, and this is the second — one
 * component for every transport. It needs three things and has no life
 * without any of them, so all three are mandatory, static references:
 * <ul>
 * <li>the {@linkplain ServedContract served contract}, with a target
 * that only matches while its {@code publish} is {@code true} — the
 * distribution raises that once the contract is reachable;</li>
 * <li>the client, to publish through;</li>
 * <li>the broker's catalog over REST, to enter the contract in.</li>
 * </ul>
 * So it announces in {@code activate} and withdraws in
 * {@code deactivate}, and the order FR-P3 asks for is the order
 * Declarative Services brings a component up and takes it down in:
 * served first, then told; withdrawn first, then gone. What it is
 * waiting for is readable in the component runtime instead of being a
 * condition checked on every binding.
 *
 * <p>Nobody writes this component's configuration by hand: the
 * distribution derives it from its own when that says
 * {@code publish}, and deletes it again
 * ({@link ServedContract#announcementFor}).
 */
@Component(
		configurationPid = ServedContract.ANNOUNCEMENT_PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE)
public class ContractAnnouncement {

	private static final Logger LOG = Logger.getLogger(ContractAnnouncement.class.getName());

	/** What is announced — selected by {@code served.target} from the configuration. */
	@Reference(name = "served")
	ServedContract served;

	@Reference
	DdsrClient client;

	/**
	 * The REST proxy explicitly: a deployment that carries broker.core
	 * for the interface alone also has that bundle's own in-process
	 * catalog to offer, and announcing into an empty local broker looks
	 * like success and reaches nobody.
	 */
	@Reference(target = "(ddsr.broker.transport=rest)")
	BrokerCatalog catalog;

	/** First wait after a failed attempt; it doubles up to {@link #longestWait}. */
	long firstWait = 1_000;

	/** The longest wait between two attempts, and the wait after a refusal. */
	long longestWait = 30_000;

	/** The shortest wait when the broker asked to come back later; up to half of it is added at random. */
	long askedWait = 2_000;

	/** How long going down waits for an attempt that is on its way; it is then withdrawn by that attempt. */
	long patience = 10_000;

	/** Whether the framework is going down: DS may build this once more then, and nothing is announced any more. */
	BooleanSupplier stopping = () -> false;

	/** Guards the four below. Nothing is asked of the broker under it. */
	private final Object state = new Object();
	private boolean closed;
	/** Going down has not waited any longer: what is published now, the attempt takes back itself. */
	private boolean abandoned;
	private Registration registration;
	private Thread thread;

	/** Used on the thread only. */
	private boolean deployed;
	private String entryUrl;
	private String where;
	private int attempts;
	private long wait;
	/** What the broker asked for with its last answer, if anything. */
	private OptionalLong asked = OptionalLong.empty();
	private String reported;

	/**
	 * Announce the implementation the distribution serves.
	 *
	 * <p>With this, a provider is a configuration and a service: nothing
	 * states the contract twice, because what is announced is the same
	 * document the distribution serves from. Only the deployment facts
	 * are filled in — where this instance is reachable is not contract.
	 *
	 * <p>The contract moves into a resource named by its catalog URL
	 * before publishing, so the body references it instead of carrying a
	 * second copy of it. The broker recognises that URL and rewires to
	 * its own entry.
	 *
	 * <p>A failure here leaves the contract served. That is deliberate:
	 * an unreachable broker is a reason not to be discovered, not a
	 * reason to stop answering the consumers that already found us. It
	 * is tried again (#304) — after one second, doubling up to thirty —
	 * until it is announced or this component goes; a broker that refused
	 * the contract is asked again only at the longest interval, since a
	 * refusal seldom changes by itself. One that cannot answer yet and says
	 * when to come back is asked again about then (#389).
	 *
	 * <p>All of it on a thread of its own: a broker that does not answer
	 * holds up nobody but this contract.
	 */
	@Activate
	void activateIn(BundleContext context) {
		stopping = FrameworkShutdown.isUnderWay(context);
		activate();
	}

	void activate() {
		wait = firstWait;
		Thread announcing = new Thread(this::announce, "ddsr-announce-" + contract().getName());
		announcing.setDaemon(true);
		synchronized (state) {
			thread = announcing;
		}
		announcing.start();
	}

	private ServiceInterface contract() {
		return served.implementation().getServiceInterfaces().get(0);
	}

	private void announce() {
		while (!attempt()) {
			long next;
			if (asked.isPresent()) {
				// The broker is there and only not ready yet: no reason to ask less often.
				next = asked.getAsLong();
				wait = firstWait;
			} else {
				next = wait;
				wait = Math.min(wait * 2, longestWait);
			}
			if (!pause(next)) {
				return;
			}
		}
	}

	/** @return false when this went down meanwhile */
	private boolean pause(long millis) {
		long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
		synchronized (state) {
			while (!closed) {
				long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
				if (left <= 0) {
					return true;
				}
				try {
					state.wait(left);
				} catch (InterruptedException interrupted) {
					return false;
				}
			}
			return false;
		}
	}

	private boolean isClosed() {
		synchronized (state) {
			return closed;
		}
	}

	/** One try; answers whether there is nothing more to do. */
	private boolean attempt() {
		if (isClosed() || stopping.getAsBoolean()) {
			return true;
		}
		attempts++;
		asked = OptionalLong.empty();
		ServiceImplementation implementation = served.implementation();
		ServiceInterface contract = contract();
		try {
			if (!deployed) {
				Diagnostic added = catalog.addCatalogEntry(contract, served.requestor());
				if (added.getSeverity() == DiagnosticSeverity.ERROR && added.getCode() != 202) {
					wait = longestWait;
					report("the broker refused " + contract.getName() + ": " + added.getMessage()
							+ " — it keeps being served and is asked again every " + longestWait / 1000 + " s", null);
					return false;
				}

				// Named exactly, not by name alone: once a contract of that name has
				// changed, both versions coexist in the catalog (#271), and a bare
				// name is ambiguous there (#301).
				entryUrl = served.brokerUrl().replaceFirst("/+$", "") + "/catalog/" + contract.getName()
						+ "?fingerprint=" + URI.encodeQuery(ContractAddressing.fingerprint(contract), false);
				served.resourceSet().createResource(URI.createURI(entryUrl)).getContents().add(contract);
				// Once: it writes the deployment into the flavor.
				where = served.deploy();
				deployed = true;
			}

			if (isClosed() || stopping.getAsBoolean()) {
				return true;
			}
			Registration published = client.provider().publish(
					(ServiceProvider) implementation.eContainer(), implementation);
			boolean tooLate;
			synchronized (state) {
				tooLate = abandoned;
				registration = tooLate ? null : published;
			}
			if (tooLate) {
				withdraw(published);
				return true;
			}
			LOG.info("[DDSR] published " + contract.getName() + " " + where + " (contract → "
					+ entryUrl + ")" + (attempts > 1 ? " after " + attempts + " attempts" : ""));
			return true;
		} catch (RuntimeException failure) {
			asked = RetryLaterException.pauseAfter(failure, askedWait, longestWait);
			report("publishing " + contract.getName() + " failed — it keeps being served and is tried again", failure);
			return false;
		}
	}

	/**
	 * Says why it did not work: when the reason is a new one, and now and
	 * then while it stays the same. The first reason is often that the broker
	 * was not up yet, and hides the one that lasts.
	 */
	private void report(String what, RuntimeException failure) {
		String reason = what + (failure == null ? "" : failure.toString());
		boolean loud = !reason.equals(reported) || attempts % 20 == 0;
		reported = reason;
		LOG.log(loud ? Level.WARNING : Level.FINE, "[DDSR] " + what + " (attempt " + attempts + ")", failure);
	}

	/** Consumers hear of it while the contract is still served. */
	@Deactivate
	void deactivate() {
		Thread announcing;
		synchronized (state) {
			closed = true;
			state.notifyAll();
			announcing = thread;
		}
		if (announcing != null) {
			try {
				announcing.join(patience);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			}
		}
		Registration published;
		synchronized (state) {
			abandoned = true;
			published = registration;
			registration = null;
		}
		if (published != null) {
			withdraw(published);
		}
	}

	private void withdraw(Registration published) {
		try {
			Diagnostic answer = published.withdraw();
			if (answer != null && (answer.getSeverity() == DiagnosticSeverity.ERROR
					|| answer.getSeverity() == DiagnosticSeverity.CANCEL)) {
				LOG.warning("[DDSR] the broker refused to withdraw " + contract().getName() + ": " + answer.getMessage()
						+ " — it is no longer kept alive there, and tried again while the client lives");
				return;
			}
			LOG.info("[DDSR] withdrew " + contract().getName());
		} catch (RuntimeException failure) {
			LOG.log(Level.WARNING, "[DDSR] withdrawing " + contract().getName()
					+ " failed; it is no longer kept alive at the broker, and tried again while the client lives",
					failure);
		}
	}
}
