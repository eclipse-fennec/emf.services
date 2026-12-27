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
package org.eclipse.fennec.services.common;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.Enumeration;
import java.util.List;

import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.security.auth.x500.X500Principal;

/**
 * The TLS side of a node's client (SECURITY.md §7d): the certificate it
 * shows (a key store) and the authorities it believes (a trust store).
 * One place for every transport that opens a connection — the REST
 * client and the MQTT connections alike — so a node is configured with
 * one identity, read the same way everywhere.
 *
 * <p>Both are optional and independent. Without a trust store the JVM's
 * own authorities decide, which is right for a broker with a public
 * certificate; without a key store the node shows none, which is right
 * against a broker that only needs server TLS. Neither set means no
 * context at all, and the client stays exactly what it was.
 */
public final class TlsContexts {

	private TlsContexts() {
		// no instances
	}

	/**
	 * The context for these stores, or {@code null} when neither is named.
	 *
	 * @throws IllegalStateException when a named store cannot be read —
	 *         a node configured to prove itself must not quietly call
	 *         without its certificate
	 */
	public static SSLContext of(String keyStore, String keyStorePassword, String keyStoreType, String trustStore,
			String trustStorePassword, String trustStoreType) {
		boolean keys = present(keyStore);
		boolean trust = present(trustStore);
		if (!keys && !trust) {
			return null;
		}
		try {
			KeyManager[] keyManagers = null;
			if (keys) {
				KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
				factory.init(load(keyStore, keyStorePassword, keyStoreType), chars(keyStorePassword));
				keyManagers = factory.getKeyManagers();
			}
			TrustManager[] trustManagers = null;
			if (trust) {
				TrustManagerFactory factory = TrustManagerFactory
						.getInstance(TrustManagerFactory.getDefaultAlgorithm());
				factory.init(load(trustStore, trustStorePassword, trustStoreType));
				trustManagers = factory.getTrustManagers();
			}
			SSLContext context = SSLContext.getInstance("TLS");
			context.init(keyManagers, trustManagers, null);
			return context;
		} catch (GeneralSecurityException | IOException e) {
			throw new IllegalStateException("cannot build the TLS context from "
					+ (keys ? "key store " + keyStore : "") + (keys && trust ? " and " : "")
					+ (trust ? "trust store " + trustStore : "") + ": " + e.getMessage(), e);
		}
	}

	/**
	 * The CN of the certificate in a key store — the node's name wherever
	 * it shows that certificate: the consumer segment of its MQTT reply
	 * topics and the user an MQTT broker's ACL names, which SECURITY.md §8
	 * holds to be one and the same name as its consumer id.
	 *
	 * @return the CN, or {@code null} when no key store is named or its
	 *         first key carries none
	 * @throws IllegalStateException when a named store cannot be read
	 */
	public static String commonName(String keyStore, String keyStorePassword, String keyStoreType) {
		if (!present(keyStore)) {
			return null;
		}
		try {
			KeyStore store = load(keyStore, keyStorePassword, keyStoreType);
			for (Enumeration<String> aliases = store.aliases(); aliases.hasMoreElements();) {
				String alias = aliases.nextElement();
				if (store.isKeyEntry(alias) && store.getCertificate(alias) instanceof X509Certificate certificate) {
					return commonName(certificate.getSubjectX500Principal());
				}
			}
			return null;
		} catch (GeneralSecurityException | IOException e) {
			throw new IllegalStateException("cannot read the certificate in key store " + keyStore + ": "
					+ e.getMessage(), e);
		}
	}

	/**
	 * Who a distinguished name is of: its most specific CN. A directory
	 * writes the containers of an entry as CNs too
	 * ({@code CN=alice,CN=Users,DC=example}), and those everybody in them
	 * shares.
	 *
	 * @return the CN, or {@code null} when the name carries none, or two in
	 *         one place, which leaves open which is meant
	 */
	public static String commonName(X500Principal name) {
		try {
			// From the root to the entry, so the last one is the holder's own.
			List<Rdn> parts = new LdapName(name.getName()).getRdns();
			for (int i = parts.size() - 1; i >= 0; i--) {
				Attribute names = parts.get(i).toAttributes().get("CN");
				if (names != null) {
					return names.size() == 1 && names.get() instanceof String one ? one : null;
				}
			}
			return null;
		} catch (NamingException e) {
			return null;
		}
	}

	private static KeyStore load(String path, String password, String type)
			throws GeneralSecurityException, IOException {
		KeyStore store = KeyStore.getInstance(present(type) ? type.strip() : "PKCS12");
		try (InputStream in = Files.newInputStream(Path.of(path.strip()))) {
			store.load(in, chars(password));
		}
		return store;
	}

	private static boolean present(String value) {
		return value != null && !value.isBlank();
	}

	private static char[] chars(String password) {
		return password == null ? new char[0] : password.toCharArray();
	}
}
