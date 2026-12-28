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

package org.eclipse.fennec.services.models.atlas.local;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.logging.Logger;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.fennec.emf.osgi.fingerprint.FingerprintService;
import org.eclipse.fennec.model.atlas.mgmt.management.ObjectMetadata;
import org.eclipse.fennec.model.atlas.registry.api.RegistryReader;
import org.eclipse.fennec.model.atlas.registry.api.RegistryRequests;
import org.eclipse.fennec.services.models.ModelDocument;
import org.eclipse.fennec.services.models.ModelSource;
import org.eclipse.fennec.services.models.PinnedModels;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/**
 * The Model Atlas as the source of a broker's payload models, when the
 * atlas runs in the same framework (#354).
 *
 * <p>Reads through the atlas's {@link RegistryReader} instead of its REST
 * API, with the same rules as the REST variant: one scope at one stage,
 * {@code release} unless configured otherwise; a pinned question is
 * answered only by that version, the fingerprint of the answer is
 * computed here over the package, and a pinned answer is kept. Shares
 * that logic with the REST variant through {@link PinnedModels}.
 *
 * <p>Configured by the same PID as the REST variant, so a broker that
 * names its atlas scope once gets whichever of the two applies. It exists
 * only where the atlas does: the reader is a mandatory reference. It
 * registers only with a scope, and ranks above the REST variant, so that
 * a node holding the atlas never asks it over HTTP.
 */
@Component(name = LocalAtlasModelSource.NAME, configurationPid = LocalAtlasModelSource.PID,
		configurationPolicy = ConfigurationPolicy.REQUIRE, service = {})
public final class LocalAtlasModelSource implements ModelSource {

	static final String NAME = "org.eclipse.fennec.services.models.atlas.local";

	/** The REST variant's PID: one configuration says where the models come from. */
	static final String PID = "org.eclipse.fennec.services.models.atlas";

	/** Above the REST variant, which registers without a ranking. */
	static final int RANKING = 100;

	private static final Logger LOG = Logger.getLogger(LocalAtlasModelSource.class.getName());

	@ObjectClassDefinition(name = "Fennec Services Model Atlas source (in-process)",
			description = "Reads the payload models a broker's contracts pin from a Model Atlas in the same framework")
	@interface Config {

		@AttributeDefinition(required = false, description = "The atlas scope the models are read from; empty = no source")
		String scope() default "";

		@AttributeDefinition(description = "The stage a model must have reached")
		String stage() default "release";
	}

	private final PinnedModels models;
	private final ServiceRegistration<ModelSource> registration;

	@Activate
	public LocalAtlasModelSource(Config config, BundleContext context, @Reference RegistryReader atlas,
			@Reference FingerprintService fingerprints) {
		this(readingFrom(atlas, config.scope(), config.stage()), fingerprints::fingerprint, config.scope(),
				config.stage(), config.scope().isBlank() ? null : context);
		if (registration == null) {
			LOG.fine("[DDSR] the Model Atlas is here, but no scope is configured to read payload models from");
		} else {
			LOG.info(() -> "[DDSR] payload models come from the Model Atlas in this framework, "
					+ models.origin());
		}
	}

	LocalAtlasModelSource(PinnedModels.Read atlas, Function<EPackage, String> fingerprints, String scope,
			String stage, BundleContext context) {
		this.models = new PinnedModels(atlas, fingerprints, "atlas " + scope + "/" + stage);
		this.registration = context == null ? null
				: context.registerService(ModelSource.class, this, FrameworkUtil.asDictionary(
						Map.of(ModelSource.PROPERTY, "atlas", Constants.SERVICE_RANKING, RANKING)));
	}

	/**
	 * A read through the reader, as the atlas's own REST endpoint for a
	 * stage's content does it: the metadata first, which a pin is held
	 * against before any content is read, then the package under its
	 * object id.
	 */
	static PinnedModels.Read readingFrom(RegistryReader atlas, String scope, String stage) {
		return (nsURI, fingerprint) -> {
			ObjectMetadata metadata = atlas.packageMetadata(RegistryRequests.packageAddress(scope, stage, nsURI));
			if (metadata == null) {
				return Optional.empty();
			}
			if (fingerprint != null && !fingerprint.equals(metadata.getFingerprint())) {
				LOG.fine(() -> "[DDSR] the atlas holds " + nsURI + " in another version than " + fingerprint);
				return Optional.empty();
			}
			EObject content = atlas.content(RegistryRequests.objectAddress(scope, atlas.schemaRegistry(scope),
					stage, metadata.getObjectId()));
			return content instanceof EPackage ePackage
					? Optional.of(new PinnedModels.Found(ePackage, metadata.getVersion()))
					: Optional.empty();
		};
	}

	@Deactivate
	void deactivate() {
		if (registration != null) {
			registration.unregister();
		}
	}

	@Override
	public Optional<ModelDocument> resolve(String nsURI, String fingerprint) {
		return models.resolve(nsURI, fingerprint);
	}
}
