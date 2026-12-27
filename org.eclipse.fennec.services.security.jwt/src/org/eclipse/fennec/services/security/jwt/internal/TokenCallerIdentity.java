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

package org.eclipse.fennec.services.security.jwt.internal;

import org.eclipse.fennec.services.Principal;
import org.eclipse.fennec.services.common.CallerIdentity;
import org.eclipse.fennec.services.common.LocalServices;
import org.eclipse.fennec.services.common.TokenSupplier;
import org.eclipse.fennec.services.security.jwt.JwtVerifier;
import org.eclipse.fennec.services.security.jwt.JwtVerifier.TokenRejectedException;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * This node as a caller, the way a provider would see it (#340): the token
 * the node would show for an audience, verified by the node's own
 * verifier.
 *
 * <p>Both are mandatory and static: without a token source or a verifier
 * there is no identity to speak of, and none is registered — a local call
 * that demands a caller then goes over the network as before. Which token
 * source is meant says {@code tokens.target}, by default the OAuth one,
 * the same that provides tokens to providers.
 */
@Designate(ocd = TokenCallerIdentity.Config.class)
@Component(configurationPid = TokenCallerIdentity.PID, configurationPolicy = ConfigurationPolicy.OPTIONAL)
public final class TokenCallerIdentity implements CallerIdentity {

	public static final String PID = "org.eclipse.fennec.services.security.identity";

	@ObjectClassDefinition(name = "Fennec Services Caller Identity",
			description = "Which token source stands for this node when it calls a service in its own framework.")
	public @interface Config {

		@AttributeDefinition(name = "Token source", description = "Target filter on the TokenSupplier.")
		String tokens_target() default "(" + TokenSupplier.KIND + "=" + TokenSupplier.KIND_OAUTH + ")";
	}

	@Reference(name = "tokens", target = "(" + TokenSupplier.KIND + "=" + TokenSupplier.KIND_OAUTH + ")")
	TokenSupplier tokens;

	@Reference(target = LocalServices.TARGET)
	JwtVerifier verifier;

	@Override
	public Principal principal(String audience) {
		if (audience == null || audience.isBlank()) {
			throw new IllegalStateException("the provider names no audience a token could be asked for");
		}
		// The token stays in this framework, so the broker's own audience is
		// no exception here: a contract served beside the broker names it.
		String token = tokens.token(audience);
		if (token == null || token.isBlank()) {
			throw new IllegalStateException("no token for audience " + audience);
		}
		try {
			return verifier.verify(token).model();
		} catch (TokenRejectedException rejected) {
			throw new IllegalStateException("this node's own token for audience " + audience
					+ " did not verify: " + rejected.getMessage(), rejected);
		}
	}
}
