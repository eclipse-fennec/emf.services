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

import { X509Certificate } from 'node:crypto';
import type { VerifiedPrincipal } from '../internal/jwt-verifier.js';

/** A certificate as a host has it: Node's X509Certificate, or a TLS peer certificate with its DER. */
export type ClientCertificate = X509Certificate | { raw: Buffer };

export interface CertificateVerifierOptions {
  /**
   * DNs of the authorities whose client certificates are accepted, written
   * from either end — `CN=Fennec CA,O=Fennec` and `O=Fennec, CN=Fennec CA`
   * are one authority. Empty: whatever the TLS layer admitted.
   */
  trustedIssuers?: readonly string[];
  /**
   * The roles a certificate's CN holds here, whichever trusted issuer it is
   * from — a certificate carries none. Name one trusted issuer, or make
   * sure no two of them issue the same CN.
   * Either a map, or entries `subject=role,role` as the Java node's
   * DDSR_MTLS_ROLES spells them.
   */
  roles?: Readonly<Record<string, readonly string[]>> | readonly string[];
}

/** A certificate that does not prove anybody here. */
export class CertificateRejectedError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'CertificateRejectedError';
  }
}

export interface CertificateVerifier {
  /** The holder, or a CertificateRejectedError saying why not. */
  verify(certificate: ClientCertificate): VerifiedPrincipal;
}

/**
 * What a client certificate says about its holder, as this node reads it
 * (SECURITY.md §7d) — the twin of the Java node's mapping:
 *
 * - the subject is the certificate's most specific CN, the twin of a token's azp;
 * - the issuer is the issuing authority's DN, so the same CN from
 *   another authority is somebody else;
 * - the roles are this node's mapping of subjects.
 *
 * Verifying the chain is the TLS layer's job (the server's `ca` with
 * `requestCert` and `rejectUnauthorized`); this narrows by issuer, checks
 * the validity again, and names the holder.
 */
export function createCertificateVerifier(options: CertificateVerifierOptions = {}): CertificateVerifier {
  const trusted = (options.trustedIssuers ?? []).filter(dn => dn.trim() !== '');
  const roles = rolesOf(options.roles);
  return {
    verify(certificate: ClientCertificate): VerifiedPrincipal {
      const x509 = certificate instanceof X509Certificate ? certificate : new X509Certificate(certificate.raw);
      const now = Date.now();
      if (now < Date.parse(x509.validFrom) || now > Date.parse(x509.validTo)) {
        throw new CertificateRejectedError(`certificate outside its validity (${x509.validFrom} – ${x509.validTo})`);
      }
      const issuer = rfc2253(x509.issuer);
      if (trusted.length > 0 && !trusted.some(dn => sameName(dn, x509.issuer))) {
        throw new CertificateRejectedError(`issuer ${issuer} is not trusted`);
      }
      const subject = commonName(x509.subject);
      if (!subject) {
        throw new CertificateRejectedError(`the certificate names no one CN: ${rfc2253(x509.subject)}`);
      }
      return { subject, issuer, scopes: roles.get(subject) ?? [] };
    },
  };
}

/** One `type=value`; a relative name (RDN) is one of them, or several joined by `+`. */
interface NamePart {
  type: string;
  value: string;
}

/**
 * A distinguished name, part by part: Node's form (a line per part, from
 * the root) as well as RFC 2253's (separated by commas, from the entry).
 * Both escape a separator inside a value with a backslash.
 */
function partsOf(dn: string): NamePart[][] {
  const name: NamePart[][] = [];
  let parts: NamePart[] = [];
  let text = '';
  let keep = 0;
  let quoted = false;
  let bytes: number[] = [];
  const flush = () => {
    if (bytes.length > 0) text += Buffer.from(bytes).toString('utf8');
    bytes = [];
  };
  const endPart = () => {
    flush();
    // White space around a value is not part of it, unless it was escaped.
    const trimmed = text.slice(0, keep) + text.slice(keep).trimEnd();
    const at = trimmed.indexOf('=');
    if (at > 0) parts.push({ type: trimmed.slice(0, at).trim().toUpperCase(), value: trimmed.slice(at + 1).replace(/^ +/, '') });
    text = '';
    keep = 0;
  };
  const endName = () => {
    endPart();
    if (parts.length > 0) name.push(parts);
    parts = [];
  };
  for (let i = 0; i < dn.length; i++) {
    const c = dn[i]!;
    if (c === '\\' && i + 1 < dn.length) {
      const hex = dn.slice(i + 1, i + 3);
      if (/^[0-9a-f]{2}$/i.test(hex)) {
        bytes.push(parseInt(hex, 16));
        i += 2;
        continue;
      }
      flush();
      text += dn[++i];
      keep = text.length;
      continue;
    }
    flush();
    if (c === '"') quoted = !quoted;
    else if (quoted) text += c;
    else if (c === ',' || c === ';' || c === '\n') endName();
    else if (c === '+') endPart();
    else text += c;
  }
  endName();
  return name;
}

/**
 * One authority, however its name is written: compared part by part, case
 * and spacing aside, in this order or the reverse — `openssl` prints a name
 * from the root, RFC 2253 writes it from the entry. As the Java node does.
 */
function sameName(one: string, other: string): boolean {
  const canonical = (dn: string) => partsOf(dn).map(parts => parts
    .map(({ type, value }) => JSON.stringify([type, value.trim().replace(/\s+/g, ' ').toLowerCase()])).sort().join('+'));
  const a = canonical(one);
  const b = canonical(other);
  return a.join() === b.join() || a.join() === b.reverse().join();
}

/**
 * The most specific CN: a directory writes the containers of an entry as
 * CNs too (`CN=alice,CN=Users,DC=example`), and those everybody in them
 * shares. Undefined without one, or with two in one place.
 */
function commonName(subject: string): string | undefined {
  for (const parts of partsOf(subject).reverse()) {
    const names = parts.filter(part => part.type === 'CN');
    if (names.length > 0) {
      return names.length === 1 ? names[0]!.value : undefined;
    }
  }
  return undefined;
}

/** Node's form as the Java node writes a DN: RFC 2253, from the entry. */
function rfc2253(dn: string): string {
  return partsOf(dn).reverse()
    .map(parts => parts.map(({ type, value }) => `${type}=${value.replace(/[,+"\\<>;]/g, '\\$&')}`).join('+'))
    .join(',');
}

function rolesOf(roles: CertificateVerifierOptions['roles']): Map<string, string[]> {
  const mapped = new Map<string, string[]>();
  if (!roles) return mapped;
  if (!Array.isArray(roles)) {
    for (const [subject, granted] of Object.entries(roles as Record<string, readonly string[]>)) {
      mapped.set(subject, [...granted]);
    }
    return mapped;
  }
  // subject=role,role per entry; a subject named twice gets both entries' roles.
  for (const entry of roles as readonly string[]) {
    if (entry.trim() === '') continue;
    const at = entry.indexOf('=');
    const subject = (at < 0 ? entry : entry.slice(0, at)).trim();
    const granted = mapped.get(subject) ?? [];
    if (at >= 0) {
      granted.push(...entry.slice(at + 1).split(/[,\s]+/).filter(role => role !== ''));
    }
    mapped.set(subject, granted);
  }
  return mapped;
}
