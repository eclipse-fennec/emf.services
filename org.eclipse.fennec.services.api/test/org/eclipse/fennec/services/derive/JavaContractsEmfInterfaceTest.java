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

package org.eclipse.fennec.services.derive;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Date;

import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EOperation;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EParameter;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.fennec.services.Parameter;
import org.eclipse.fennec.services.ServiceInterface;
import org.eclipse.fennec.services.ServiceOperation;
import org.eclipse.fennec.services.ServicesPackage;
import org.eclipse.fennec.services.fingerprint.ServiceDescriptionFingerprint;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A service interface that EMF generated from an EClass (#364).
 *
 * <p>Such an interface is an {@link EObject}, so reflection also finds
 * everything {@code EObject} and {@code Notifier} declare. None of that
 * is what the service offers: the consumer holds the same interface, its
 * proxy is an EObject of its own, and only the interface's own
 * operations ever cross the wire.
 *
 * <p>Where the interface is a modelled type, the model says more than
 * the class file does — the parameter names, and which EDataType a Java
 * type stands for — and the contract takes it from there.
 */
class JavaContractsEmfInterfaceTest {

    /** What a generated interface looks like to reflection, without a model behind it. */
    interface Greeter extends EObject {
        String greet(String name, int times);

        void reset();
    }

    /** The same operations on an interface that is no EObject. */
    interface PlainGreeter {
        String greet(String name, int times);

        void reset();
    }

    enum Level {
        COARSE, FINE
    }

    /**
     * The interface of {@link #catalogClass}. Its parameter names are
     * deliberately not the model's, so a name that reads as the model
     * says it can only have come from the model.
     */
    interface Catalog extends EObject {
        String describe(String n, int d);

        Date modifiedSince(Date d, Instant i);

        EList<String> names(Level l, EList<String> p);

        ServiceInterface contractOf(ServiceInterface c);
    }

    private static final String NS_URI = "http://example.org/fennec/services/test/catalog/1.0";

    private static EPackage catalogPackage;
    private static EClass catalogClass;
    private static EDataType instantType;
    private static EEnum levelType;

    @BeforeAll
    static void registerTheCatalogModel() {
        EcoreFactory ecore = EcoreFactory.eINSTANCE;
        EcorePackage types = EcorePackage.eINSTANCE;

        catalogPackage = ecore.createEPackage();
        catalogPackage.setName("catalog");
        catalogPackage.setNsPrefix("catalog");
        catalogPackage.setNsURI(NS_URI);
        // As a generated package is: in a resource named by its nsURI, which
        // is what makes a classifier's URI <nsURI>#//<Name>.
        new ResourceImpl(URI.createURI(NS_URI)).getContents().add(catalogPackage);

        instantType = ecore.createEDataType();
        instantType.setName("Instant");
        instantType.setInstanceClass(Instant.class);
        catalogPackage.getEClassifiers().add(instantType);

        levelType = ecore.createEEnum();
        levelType.setName("Level");
        levelType.setInstanceClass(Level.class);
        for (Level level : Level.values()) {
            EEnumLiteral literal = ecore.createEEnumLiteral();
            literal.setName(level.name());
            literal.setValue(level.ordinal());
            levelType.getELiterals().add(literal);
        }
        catalogPackage.getEClassifiers().add(levelType);

        catalogClass = ecore.createEClass();
        catalogClass.setName("Catalog");
        catalogClass.setInterface(true);
        catalogClass.setAbstract(true);
        catalogClass.setInstanceClass(Catalog.class);
        catalogPackage.getEClassifiers().add(catalogClass);

        EOperation describe = operation("describe", types.getEString());
        describe.getEParameters().add(parameter("name", types.getEString(), 1));
        describe.getEParameters().add(parameter("depth", types.getEInt(), 1));

        EOperation modifiedSince = operation("modifiedSince", types.getEDate());
        modifiedSince.getEParameters().add(parameter("day", types.getEDate(), 1));
        modifiedSince.getEParameters().add(parameter("moment", instantType, 1));

        EOperation names = operation("names", types.getEString());
        names.setUpperBound(-1);
        names.getEParameters().add(parameter("level", levelType, 1));
        names.getEParameters().add(parameter("prefixes", types.getEString(), -1));

        EOperation contractOf = operation("contractOf", ServicesPackage.eINSTANCE.getServiceInterface());
        contractOf.getEParameters().add(parameter("contract", ServicesPackage.eINSTANCE.getServiceInterface(), 1));

        EPackage.Registry.INSTANCE.put(NS_URI, catalogPackage);
    }

    @AfterAll
    static void forgetTheCatalogModel() {
        EPackage.Registry.INSTANCE.remove(NS_URI);
    }

    private static EOperation operation(String name, EClassifier returned) {
        EOperation operation = EcoreFactory.eINSTANCE.createEOperation();
        operation.setName(name);
        operation.setEType(returned);
        catalogClass.getEOperations().add(operation);
        return operation;
    }

    private static EParameter parameter(String name, EClassifier type, int upperBound) {
        EParameter parameter = EcoreFactory.eINSTANCE.createEParameter();
        parameter.setName(name);
        parameter.setEType(type);
        parameter.setUpperBound(upperBound);
        return parameter;
    }

    private static ServiceOperation operation(ServiceInterface contract, String name) {
        return contract.getOperations().stream()
                .filter(o -> name.equals(o.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no operation " + name));
    }

    private static Parameter parameter(ServiceOperation operation, int index) {
        return operation.getParameters().get(index);
    }

    /**
     * The reported failure: eGet is declared twice by EObject, and a
     * contract refuses a name that means two things. Nothing of EObject
     * is an operation, so there is nothing to refuse.
     */
    @Test
    void whatEObjectDeclaresIsNoOperation() {
        ServiceInterface contract = JavaContracts.contractOf(Greeter.class, "1.0.0");

        assertThat(contract.getOperations()).extracting(ServiceOperation::getName)
                .containsExactly("greet", "reset");
    }

    /**
     * That the interface is an EObject is how it was produced, not what
     * it offers: a provider exporting the generated interface and a
     * consumer written against a plain one of the same operations
     * describe — and find — the same contract.
     */
    @Test
    void beingAnEObjectDoesNotChangeTheContract() {
        ServiceInterface generated = JavaContracts.contractOf(Greeter.class, "1.0.0");
        ServiceInterface plain = JavaContracts.contractOf(PlainGreeter.class, "1.0.0");
        plain.setName(generated.getName());

        assertThat(ServiceDescriptionFingerprint.canonicalForm(generated))
                .isEqualTo(ServiceDescriptionFingerprint.canonicalForm(plain));
    }

    @Test
    void aModelledInterfaceOffersItsEOperations() {
        ServiceInterface contract = JavaContracts.contractOf(Catalog.class, "1.0.0");

        assertThat(contract.getOperations()).extracting(ServiceOperation::getName)
                .containsExactly("contractOf", "describe", "modifiedSince", "names");
    }

    /**
     * A class file only has the source names when it was compiled with
     * {@code -parameters}; the model always has them.
     */
    @Test
    void aModelledInterfaceNamesItsParametersAsTheModelDoes() {
        ServiceInterface contract = JavaContracts.contractOf(Catalog.class, "1.0.0");

        assertThat(operation(contract, "describe").getParameters()).extracting(Parameter::getName)
                .containsExactly("name", "depth");
        assertThat(operation(contract, "modifiedSince").getParameters()).extracting(Parameter::getName)
                .containsExactly("day", "moment");
    }

    /**
     * EString and EInt are the neutral {@code string} and {@code int},
     * exactly as a String and an int of a plain interface are — so the
     * same operation has one fingerprint, whichever way it was derived.
     */
    @Test
    void anEcoreTypeWithANeutralNameTravelsUnderThatName() {
        ServiceOperation describe = operation(JavaContracts.contractOf(Catalog.class, "1.0.0"), "describe");

        assertThat(parameter(describe, 0).getType()).isEqualTo("string");
        assertThat(parameter(describe, 0).getEType()).isNull();
        assertThat(parameter(describe, 1).getType()).isEqualTo("int");
        assertThat(parameter(describe, 1).getEType()).isNull();
        assertThat(describe.getReturnValue().getType()).isEqualTo("string");
    }

    /**
     * A Date has no neutral name. Reflection alone could not say which
     * data type a java.util.Date stands for; the model says EDate.
     */
    @Test
    void anEcoreDataTypeTravelsAsItself() {
        ServiceOperation modifiedSince = operation(JavaContracts.contractOf(Catalog.class, "1.0.0"),
                "modifiedSince");

        assertThat(parameter(modifiedSince, 0).getEType()).isSameAs(EcorePackage.eINSTANCE.getEDate());
        assertThat(modifiedSince.getReturnValue().getEType()).isSameAs(EcorePackage.eINSTANCE.getEDate());
    }

    @Test
    void aDataTypeOfTheServicesOwnModelTravelsAsItself() {
        ServiceOperation modifiedSince = operation(JavaContracts.contractOf(Catalog.class, "1.0.0"),
                "modifiedSince");

        assertThat(parameter(modifiedSince, 1).getEType()).isSameAs(instantType);
    }

    @Test
    void anEnumTravelsAsItsEEnum() {
        ServiceOperation names = operation(JavaContracts.contractOf(Catalog.class, "1.0.0"), "names");

        assertThat(parameter(names, 0).getEType()).isSameAs(levelType);
    }

    @Test
    void anEClassTravelsAsItself() {
        ServiceOperation contractOf = operation(JavaContracts.contractOf(Catalog.class, "1.0.0"), "contractOf");

        assertThat(parameter(contractOf, 0).getEType()).isSameAs(ServicesPackage.eINSTANCE.getServiceInterface());
        assertThat(contractOf.getReturnValue().getEType())
                .isSameAs(ServicesPackage.eINSTANCE.getServiceInterface());
    }

    /** The model's multiplicity, where reflection would only see an EList. */
    @Test
    void aManyValuedSlotOfTheModelIsAMultiValuedSlot() {
        ServiceOperation names = operation(JavaContracts.contractOf(Catalog.class, "1.0.0"), "names");

        assertThat(parameter(names, 1).getUpperBound()).isEqualTo(-1);
        assertThat(parameter(names, 1).getType()).isEqualTo("string");
        assertThat(names.getReturnValue().getUpperBound()).isEqualTo(-1);
        assertThat(names.getReturnValue().getType()).isEqualTo("string");
    }

    /**
     * The fingerprint identifies the contract, so it has to render what
     * the data types say: an operation taking a Date is another contract
     * than one taking a moment.
     */
    @Test
    void theDataTypesAreInTheCanonicalForm() {
        String canonical = ServiceDescriptionFingerprint
                .canonicalForm(JavaContracts.contractOf(Catalog.class, "1.0.0"));

        assertThat(canonical)
                .contains("eType=" + EcorePackage.eNS_URI + "#//EDate")
                .contains("eType=" + NS_URI + "#//Instant")
                .contains("eType=" + NS_URI + "#//Level");
    }
}
