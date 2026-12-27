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

package org.eclipse.fennec.services.cloudevents;

import java.util.Date;
import java.util.UUID;

import org.eclipse.emf.ecore.EObject;

import io.cloudevents.model.ce.CloudEvent;
import io.cloudevents.model.ce.CloudEventsFactory;

/**
 * The names this registry puts into a CloudEvents envelope, and the two
 * builders that fill one.
 *
 * <p>Everything here is wire surface and therefore worth stating once
 * rather than per transport. The {@code type} values are new with #101
 * and deliberately carry the final package name: unlike the frozen
 * {@code ddsr.*} names of #4 they were never published, so there is
 * nothing to rename later.
 *
 * <p>Two attributes that a reader may expect and will not find:
 * CloudEvents defines no reply address and no correlation identifier,
 * because in most bindings the transport has them. MQTT 3.1.1 does not
 * (they arrive with MQTT 5, which the Paho v3 client does not speak),
 * so both travel as extension attributes — {@link #EXTENSION_REPLY_TO}
 * and {@link #EXTENSION_CORRELATION_ID}. The names are lower case
 * without separators because the specification requires that of every
 * extension name.
 */
public final class CloudEvents {

	private CloudEvents() {
	}

	/** The only spec version this registry writes or accepts. */
	public static final String SPEC_VERSION = "1.0";

	/** Media type of a structured-mode message, JSON event format. */
	public static final String STRUCTURED_MEDIA_TYPE = "application/cloudevents+json";

	/** Prefix of the binary-mode attribute headers over HTTP. */
	public static final String HEADER_PREFIX = "ce-";

	private static final String TYPE_PREFIX = "org.eclipse.fennec.services.";

	/** A call, as an event of its own (ACQUISITION.md §1, stage 3). */
	public static final String TYPE_INVOKE = TYPE_PREFIX + "invoke";

	/** The answer to a call, correlated by {@link #EXTENSION_CORRELATION_ID}. */
	public static final String TYPE_INVOKE_REPLY = TYPE_PREFIX + "invoke.reply";

	/**
	 * One value of a stream shared by every receiver (#252), published on
	 * the operation's channel; its document is a ServiceInvocationResult,
	 * and one holding a Diagnostic is the last — the stream failed.
	 */
	public static final String TYPE_BROADCAST = TYPE_PREFIX + "broadcast";

	/** A stream shared by every receiver is over; carries no document. */
	public static final String TYPE_BROADCAST_END = TYPE_PREFIX + "broadcast.end";

	/** Extension carrying the id of the request an answer belongs to. */
	public static final String EXTENSION_CORRELATION_ID = "correlationid";

	/** Extension carrying the topic an answer is expected on. */
	public static final String EXTENSION_REPLY_TO = "replyto";

	/**
	 * Extension carrying the caller's bearer token on a call over messaging
	 * (#345): the compact JWT, without a {@code Bearer} prefix — what the
	 * {@code Authorization} header carries over REST. Written only where the
	 * flavor names a bearer scheme, never copied into an answer.
	 */
	public static final String EXTENSION_BEARER_TOKEN = "bearertoken";

	/**
	 * Say which schema the payload adheres to: the namespace URI of the
	 * package its root belongs to, as the envelope's {@code dataschema}.
	 *
	 * <p>The package and not the class. The attribute is an absolute URI,
	 * which has no fragment, and it is the package whose URI changes
	 * when the schema changes incompatibly — which is exactly what the
	 * specification asks of it. A reader that knows the content type
	 * knows how to decode the payload; one that knows the schema too
	 * knows what it is decoding into, before it has opened it.
	 *
	 * @param root the root of the document the envelope carries; an
	 *             object without a package leaves the envelope as it is
	 * @return the envelope, for chaining
	 */
	public static CloudEvent describing(CloudEvent envelope, EObject root) {
		if (root != null && root.eClass() != null && root.eClass().getEPackage() != null) {
			String namespace = root.eClass().getEPackage().getNsURI();
			if (namespace != null && !namespace.isBlank()) {
				envelope.setDataschema(namespace);
			}
		}
		return envelope;
	}

	/**
	 * An envelope with the four required attributes filled, a fresh id
	 * and the current time.
	 *
	 * @param type            the event type
	 * @param source          the context the event happened in, a URI reference
	 * @param datacontenttype the payload encoding, or {@code null} when
	 *                        there is no payload
	 */
	public static CloudEvent newEnvelope(String type, String source, String datacontenttype) {
		CloudEvent envelope = CloudEventsFactory.eINSTANCE.createCloudEvent();
		envelope.setSpecVersion(SPEC_VERSION);
		envelope.setEventId(UUID.randomUUID().toString());
		envelope.setType(type);
		envelope.setSource(source);
		envelope.setTime(new Date());
		if (datacontenttype != null && !datacontenttype.isBlank()) {
			envelope.setDatacontenttype(datacontenttype);
		}
		return envelope;
	}

	/**
	 * The envelope of an answer to {@code request}: a new event, of the
	 * reply type, pointing back at the request through the correlation
	 * extension.
	 *
	 * <p>It is a second event and not a mutation of the first, which is
	 * what position 3 of #101 decided to say out loud: a call is
	 * modelled as two events, and the pair is held together by an
	 * attribute rather than by a connection.
	 */
	public static CloudEvent replyTo(CloudEvent request, String source, String datacontenttype) {
		CloudEvent envelope = newEnvelope(TYPE_INVOKE_REPLY, source, datacontenttype);
		envelope.getExtensions().put(EXTENSION_CORRELATION_ID, request.getEventId());
		return envelope;
	}
}
