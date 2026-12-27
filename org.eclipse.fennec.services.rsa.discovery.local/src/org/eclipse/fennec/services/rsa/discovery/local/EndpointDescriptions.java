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

package org.eclipse.fennec.services.rsa.discovery.local;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.osgi.service.remoteserviceadmin.EndpointDescription;
import org.osgi.service.remoteserviceadmin.RemoteConstants;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Endpoint descriptions as 122.6.2 writes them down.
 *
 * <p>The format is a property list with types spelled out, because an
 * endpoint's properties are matched by LDAP filters and a filter
 * compares typed values: {@code endpoint.service.id} has to come back a
 * {@code Long}, not the text of one.
 *
 * <p>Parsing is separate from the extender that uses it so that it can
 * be tested against the exact documents the specification's own tests
 * produce — this is a wire format like any other, and a reader that is
 * nearly right is a service nobody finds.
 *
 * <p>The parser is told to trust nothing: no doctype, no external
 * entities, secure processing. A description file travels in a bundle
 * from somewhere, and the same reasoning applies as to a body off the
 * network.
 */
public final class EndpointDescriptions {

	static final String NAMESPACE = "http://www.osgi.org/xmlns/rsa/v1.0.0";

	private static final Logger LOG = Logger.getLogger(EndpointDescriptions.class.getName());

	private EndpointDescriptions() {
	}

	/**
	 * Every description in one document. One that says too little to be an
	 * endpoint is named in the log and left out; the others are not.
	 */
	public static List<EndpointDescription> read(InputStream document) throws IOException {
		Element root = parse(document);
		List<EndpointDescription> endpoints = new ArrayList<>();
		for (Element description : childrenNamed(root, "endpoint-description")) {
			Map<String, Object> properties = new LinkedHashMap<>();
			for (Element property : childrenNamed(description, "property")) {
				String name = property.getAttribute("name");
				if (name == null || name.isEmpty()) {
					continue;
				}
				Object value = valueOf(property);
				if (value != null) {
					properties.put(name, value);
				}
			}
			if (!properties.isEmpty()) {
				try {
					endpoints.add(new EndpointDescription(properties));
				} catch (IllegalArgumentException incomplete) {
					LOG.warning("[DDSR] leaving out the endpoint description of "
							+ properties.get(RemoteConstants.ENDPOINT_ID) + ": " + incomplete.getMessage());
				}
			}
		}
		return endpoints;
	}

	private static Element parse(InputStream document) throws IOException {
		try {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
			factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
			factory.setXIncludeAware(false);
			factory.setExpandEntityReferences(false);
			factory.setNamespaceAware(true);
			DocumentBuilder builder = factory.newDocumentBuilder();
			builder.setEntityResolver((publicId, systemId) -> {
				throw new SAXException("this document may not fetch " + systemId);
			});
			return builder.parse(document).getDocumentElement();
		} catch (ParserConfigurationException | SAXException malformed) {
			throw new IOException("not an endpoint description document: " + malformed.getMessage(), malformed);
		}
	}

	/**
	 * One property's value: a scalar said in the attribute, a piece of
	 * XML kept as text, or several values in an array, list or set.
	 */
	private static Object valueOf(Element property) {
		String type = property.getAttribute("value-type");
		if (type == null || type.isEmpty()) {
			type = "String";
		}
		List<Element> array = childrenNamed(property, "array");
		if (!array.isEmpty()) {
			return asArray(values(array.get(0)), type);
		}
		List<Element> list = childrenNamed(property, "list");
		if (!list.isEmpty()) {
			return scalars(values(list.get(0)), type);
		}
		List<Element> set = childrenNamed(property, "set");
		if (!set.isEmpty()) {
			return new LinkedHashSet<>(scalars(values(set.get(0)), type));
		}
		List<Element> xml = childrenNamed(property, "xml");
		if (!xml.isEmpty()) {
			// Kept as the text it is: the property is a document, and
			// re-serialising it would change it.
			return contentOf(xml.get(0)).trim();
		}
		if (property.hasAttribute("value")) {
			return scalar(property.getAttribute("value"), type);
		}
		return null;
	}

	private static List<String> values(Element container) {
		List<String> values = new ArrayList<>();
		for (Element value : childrenNamed(container, "value")) {
			values.add(value.getTextContent().trim());
		}
		return values;
	}

	private static List<Object> scalars(List<String> values, String type) {
		List<Object> scalars = new ArrayList<>(values.size());
		for (String value : values) {
			scalars.add(scalar(value, type));
		}
		return scalars;
	}

	/**
	 * An array of the type the document says, primitive where it names a
	 * primitive. When a value is not of that type the array is one of texts,
	 * as {@link #scalar} keeps the text of a single one.
	 */
	private static Object asArray(List<String> values, String type) {
		List<Object> scalars = scalars(values, type);
		Class<?> component = COMPONENTS.getOrDefault(type, String.class);
		Class<?> boxed = MethodType.methodType(component).wrap().returnType();
		if (!scalars.stream().allMatch(boxed::isInstance)) {
			return values.toArray(String[]::new);
		}
		Object array = Array.newInstance(component, scalars.size());
		for (int i = 0; i < scalars.size(); i++) {
			Array.set(array, i, scalars.get(i));
		}
		return array;
	}

	/** The names the schema knows, those of the primitive types among them. */
	private static final Map<String, Class<?>> COMPONENTS = Map.ofEntries(
			Map.entry("Long", Long.class), Map.entry("long", long.class),
			Map.entry("Double", Double.class), Map.entry("double", double.class),
			Map.entry("Float", Float.class), Map.entry("float", float.class),
			Map.entry("Integer", Integer.class), Map.entry("int", int.class),
			Map.entry("Byte", Byte.class), Map.entry("byte", byte.class),
			Map.entry("Character", Character.class), Map.entry("char", char.class),
			Map.entry("Boolean", Boolean.class), Map.entry("boolean", boolean.class),
			Map.entry("Short", Short.class), Map.entry("short", short.class));

	private static Object scalar(String value, String type) {
		try {
			return switch (type) {
			case "Long", "long" -> Long.valueOf(value);
			case "Double", "double" -> Double.valueOf(value);
			case "Float", "float" -> Float.valueOf(value);
			case "Integer", "int" -> Integer.valueOf(value);
			case "Byte", "byte" -> Byte.valueOf(value);
			case "Character", "char" -> value.isEmpty() ? null : Character.valueOf(value.charAt(0));
			case "Boolean", "boolean" -> Boolean.valueOf(value);
			case "Short", "short" -> Short.valueOf(value);
			default -> value;
			};
		} catch (NumberFormatException notANumber) {
			// The document says a type its value does not have. Keeping
			// the text is more useful than dropping the property: a
			// filter can still match it, and the mistake stays visible.
			return value;
		}
	}

	private static List<Element> childrenNamed(Element parent, String name) {
		List<Element> children = new ArrayList<>();
		NodeList nodes = parent.getChildNodes();
		for (int i = 0; i < nodes.getLength(); i++) {
			Node node = nodes.item(i);
			if (node instanceof Element element && name.equals(element.getLocalName() == null
					? element.getNodeName()
					: element.getLocalName())) {
				children.add(element);
			}
		}
		return children;
	}

	/** What an {@code <xml>} property holds, as a document again. */
	private static String contentOf(Element element) {
		StringBuilder content = new StringBuilder();
		NodeList nodes = element.getChildNodes();
		for (int i = 0; i < nodes.getLength(); i++) {
			Node node = nodes.item(i);
			if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE) {
				content.append(escaped(node.getNodeValue()));
			} else if (node instanceof Element nested) {
				content.append(markupOf(nested));
			}
		}
		return content.toString();
	}

	private static String markupOf(Element element) {
		StringBuilder markup = new StringBuilder("<").append(element.getNodeName());
		for (int i = 0; i < element.getAttributes().getLength(); i++) {
			Node attribute = element.getAttributes().item(i);
			markup.append(' ').append(attribute.getNodeName()).append("=\"")
					.append(escaped(attribute.getNodeValue()).replace("\"", "&quot;")).append('"');
		}
		markup.append('>').append(contentOf(element)).append("</").append(element.getNodeName()).append('>');
		return markup.toString();
	}

	private static String escaped(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
