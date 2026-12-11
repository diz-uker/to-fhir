package io.github.dizuker.igcodegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.palantir.javapoet.JavaFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JavaConstantsGeneratorTest {

  @Test
  void generatesAccessorClassesOnlyForNonEmptyCategories() {
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put(
        "MII_CS_ONKO_INTENTION", "https://example.org/CodeSystem/mii-cs-onko-intention");
    IgPackageModel model = model(codeSystems, new TreeMap<>(), new TreeMap<>(), Map.of());

    JavaFile javaFile = JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie");
    String source = javaFile.toString();

    assertTrue(source.contains("class CodeSystems"));
    assertFalse(source.contains("class Profiles"));
    assertFalse(source.contains("class Extensions"));
    assertTrue(source.contains("String miiCsOnkoIntention()"));
    assertTrue(source.contains("https://example.org/CodeSystem/mii-cs-onko-intention"));
  }

  @Test
  void rootClassIsAnnotatedAsGenerated() {
    IgPackageModel model = model(new TreeMap<>(), new TreeMap<>(), new TreeMap<>(), Map.of());

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("import jakarta.annotation.Generated;"));
    int annotationIndex = source.indexOf("@Generated(");
    assertTrue(
        annotationIndex >= 0 && annotationIndex < source.indexOf("public final class Onkologie"),
        "expected @Generated on the root class");
    assertTrue(
        source.contains("value = \"io.github.dizuker.igcodegen.JavaConstantsGenerator\""), source);
    assertTrue(source.contains("comments = \"from de.example.onkologie 1.0.0\""), source);
  }

  @Test
  void accessorMethodHasJavadocWithTheUrlValue() {
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put(
        "MII_CS_ONKO_INTENTION", "https://example.org/CodeSystem/mii-cs-onko-intention");
    IgPackageModel model = model(codeSystems, new TreeMap<>(), new TreeMap<>(), Map.of());

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    int javadocIndex = source.indexOf("/**");
    int methodIndex = source.indexOf("String miiCsOnkoIntention()");
    assertTrue(
        javadocIndex >= 0 && javadocIndex < methodIndex,
        "expected a javadoc comment before the accessor method");
    assertTrue(
        source.contains("{@code https://example.org/CodeSystem/mii-cs-onko-intention}"),
        "expected the javadoc to contain the URL value");
  }

  @Test
  void profileValuesCarryVersionSuffix() {
    TreeMap<String, String> profiles = new TreeMap<>();
    profiles.put(
        "MII_PR_ONKO_OPERATION",
        "https://example.org/StructureDefinition/mii-pr-onko-operation|1.0.0");
    IgPackageModel model = model(new TreeMap<>(), profiles, new TreeMap<>(), Map.of());

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("String miiPrOnkoOperation()"));
    assertTrue(source.contains("mii-pr-onko-operation|1.0.0"));
  }

  @Test
  void profilesHaveVersionlessNestedClassWithoutVersionSuffix() {
    TreeMap<String, String> profiles = new TreeMap<>();
    profiles.put(
        "MII_PR_ONKO_OPERATION",
        "https://example.org/StructureDefinition/mii-pr-onko-operation|1.0.0");
    profiles.put(
        "MII_PR_UNVERSIONED", "https://example.org/StructureDefinition/mii-pr-unversioned");
    IgPackageModel model = model(new TreeMap<>(), profiles, new TreeMap<>(), Map.of());

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    int versionlessIndex = source.indexOf("public static final class Versionless");
    assertTrue(versionlessIndex > source.indexOf("public static final class Profiles"));
    String versionless = source.substring(versionlessIndex);
    assertTrue(versionless.contains("String miiPrOnkoOperation()"));
    assertTrue(
        versionless.contains(
            "return \"https://example.org/StructureDefinition/mii-pr-onko-operation\";"));
    assertTrue(
        versionless.contains(
            "return \"https://example.org/StructureDefinition/mii-pr-unversioned\";"));
    assertFalse(versionless.contains("|1.0.0"));
  }

  @Test
  void writeToProducesFileAtExpectedJavaPackagePath(@TempDir Path tempDir) throws Exception {
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put("FOO", "https://example.org/CodeSystem/foo");
    IgPackageModel model = model(codeSystems, new TreeMap<>(), new TreeMap<>(), Map.of());

    Path written =
        JavaConstantsGenerator.writeTo(model, "de.example.onkologie", "Onkologie", tempDir);

    assertEquals(tempDir.resolve("de/example/onkologie/Onkologie.java"), written);
    assertTrue(Files.exists(written));
    String source = Files.readString(written);
    assertTrue(source.contains("package de.example.onkologie;"));
    assertTrue(source.contains("String foo()"));
  }

  @Test
  void generatesEnumWithCodingAccessorForCodeSystemConcepts() {
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put(
        "MII_CS_ONKO_INTENTION", "https://example.org/CodeSystem/mii-cs-onko-intention");
    Map<String, List<ConceptConstant>> codeSystemConcepts =
        Map.of(
            "MII_CS_ONKO_INTENTION",
            List.of(
                new ConceptConstant("K", "K", "kurativ"),
                new ConceptConstant("P", "P", "palliativ")));
    IgPackageModel model = model(codeSystems, new TreeMap<>(), new TreeMap<>(), codeSystemConcepts);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("import org.hl7.fhir.r4.model.Coding;"));
    assertFalse(source.contains("import java.lang."), "java.lang types must not be imported");
    assertTrue(source.contains("enum MiiCsOnkoIntention"));
    assertTrue(source.contains("{@code K} - kurativ"));
    assertTrue(source.contains("K(\"K\", \"kurativ\")"));
    assertTrue(source.contains("{@code P} - palliativ"));
    assertTrue(source.contains("P(\"P\", \"palliativ\")"));
    assertTrue(source.contains("public @NonNull String system(@NonNull MiiCsOnkoIntention this)"));
    assertTrue(source.contains("return \"https://example.org/CodeSystem/mii-cs-onko-intention\""));
    assertTrue(source.contains("public @NonNull Coding coding(@NonNull MiiCsOnkoIntention this)"));
    assertTrue(
        source.contains(
            "return new Coding(\"https://example.org/CodeSystem/mii-cs-onko-intention\", code,"
                + " display)"));
  }

  @Test
  void generatesFromValueLookupOnConceptEnum() {
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put(
        "MII_CS_ONKO_INTENTION", "https://example.org/CodeSystem/mii-cs-onko-intention");
    Map<String, List<ConceptConstant>> codeSystemConcepts =
        Map.of(
            "MII_CS_ONKO_INTENTION",
            List.of(
                new ConceptConstant("K", "K", "kurativ"),
                new ConceptConstant("P", "P", "palliativ")));
    IgPackageModel model = model(codeSystems, new TreeMap<>(), new TreeMap<>(), codeSystemConcepts);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(
        source.contains(
            "public static Optional<@NonNull MiiCsOnkoIntention> fromValue(@NonNull String code)"));
    assertTrue(source.contains("for (MiiCsOnkoIntention value : values())"));
    assertTrue(source.contains("if (value.code.equals(code))"));
    assertTrue(source.contains("return Optional.of(value)"));
    assertTrue(source.contains("return Optional.empty()"));
    assertTrue(
        source.contains(
            "public static @NonNull MiiCsOnkoIntention fromValueOrThrow(@NonNull String code)"));
    assertTrue(
        source.contains(
            "return fromValue(code).orElseThrow(() -> new IllegalArgumentException(\"Unknown"
                + " code: \" + code))"));
  }

  @Test
  void extensionWithFixedValueTypeGetsATypedFactoryMethod() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_EINZELDOSIS",
        "https://example.org/StructureDefinition/mii-ex-onko-einzeldosis");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of("MII_EX_ONKO_EINZELDOSIS", ExtensionValueType.fixed("decimal"));
    IgPackageModel model =
        model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of(), extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("import org.hl7.fhir.r4.model.DecimalType;"));
    assertTrue(source.contains("import org.hl7.fhir.r4.model.Extension;"));
    assertTrue(
        source.contains(
            "public static @NonNull Extension miiExOnkoEinzeldosis(@NonNull DecimalType value)"));
    assertTrue(
        source.contains(
            "return new Extension(\"https://example.org/StructureDefinition/mii-ex-onko-einzeldosis\","
                + " value)"));
  }

  @Test
  void extensionWithCodeableConceptValueTypeTakesACodeableConceptParameter() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_INTENTION", "https://example.org/StructureDefinition/mii-ex-onko-intention");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of("MII_EX_ONKO_INTENTION", ExtensionValueType.fixed("CodeableConcept"));
    IgPackageModel model =
        model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of(), extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("import org.hl7.fhir.r4.model.CodeableConcept;"));
    assertTrue(
        source.contains(
            "public static @NonNull Extension miiExOnkoIntention(@NonNull CodeableConcept"
                + " value)"));
    assertTrue(
        source.contains(
            "return new Extension(\"https://example.org/StructureDefinition/mii-ex-onko-intention\","
                + " value)"));
  }

  @Test
  void extensionWithCodingValueTypeTakesACodingParameter() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_STATUS", "https://example.org/StructureDefinition/mii-ex-onko-status");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of("MII_EX_ONKO_STATUS", ExtensionValueType.fixed("Coding"));
    IgPackageModel model =
        model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of(), extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("import org.hl7.fhir.r4.model.Coding;"));
    assertTrue(
        source.contains("public static @NonNull Extension miiExOnkoStatus(@NonNull Coding value)"));
  }

  @Test
  void codeableConceptExtensionBoundToALocalCodeSystemTakesItsGeneratedEnum() {
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put(
        "MII_CS_ONKO_INTENTION", "https://example.org/CodeSystem/mii-cs-onko-intention");
    Map<String, List<ConceptConstant>> codeSystemConcepts =
        Map.of("MII_CS_ONKO_INTENTION", List.of(new ConceptConstant("K", "K", "kurativ")));
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_INTENTION", "https://example.org/StructureDefinition/mii-ex-onko-intention");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of(
            "MII_EX_ONKO_INTENTION",
            ExtensionValueType.boundCoding(
                "CodeableConcept", "https://example.org/CodeSystem/mii-cs-onko-intention"));
    IgPackageModel model =
        model(codeSystems, new TreeMap<>(), extensions, codeSystemConcepts, extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("import org.hl7.fhir.r4.model.CodeableConcept;"));
    assertTrue(source.contains("public static @NonNull Extension miiExOnkoIntention("));
    assertTrue(source.contains("CodeSystems. @NonNull MiiCsOnkoIntention value)"));
    assertTrue(
        source.contains(
            "return new Extension(\"https://example.org/StructureDefinition/mii-ex-onko-intention\","
                + " new CodeableConcept(value.coding()))"));
  }

  @Test
  void codingExtensionBoundToALocalCodeSystemTakesItsGeneratedEnum() {
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put(
        "MII_CS_ONKO_INTENTION", "https://example.org/CodeSystem/mii-cs-onko-intention");
    Map<String, List<ConceptConstant>> codeSystemConcepts =
        Map.of("MII_CS_ONKO_INTENTION", List.of(new ConceptConstant("K", "K", "kurativ")));
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_INTENTION", "https://example.org/StructureDefinition/mii-ex-onko-intention");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of(
            "MII_EX_ONKO_INTENTION",
            ExtensionValueType.boundCoding(
                "Coding", "https://example.org/CodeSystem/mii-cs-onko-intention"));
    IgPackageModel model =
        model(codeSystems, new TreeMap<>(), extensions, codeSystemConcepts, extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("public static @NonNull Extension miiExOnkoIntention("));
    assertTrue(source.contains("CodeSystems. @NonNull MiiCsOnkoIntention value)"));
    assertTrue(
        source.contains(
            "return new Extension(\"https://example.org/StructureDefinition/mii-ex-onko-intention\","
                + " value.coding())"));
  }

  @Test
  void extensionBoundToCodeSystemWithoutAGeneratedEnumFallsBackToTheGenericDatatype() {
    // A CodeSystem present in the model but without concepts (e.g. an external terminology like
    // SNOMED CT) has no generated enum to bind to.
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put("SNOMED_CT", "http://snomed.info/sct");
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_PROZEDUR_INTENTION",
        "https://example.org/StructureDefinition/mii-ex-prozedur-intention");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of(
            "MII_EX_PROZEDUR_INTENTION",
            ExtensionValueType.boundCoding("Coding", "http://snomed.info/sct"));
    IgPackageModel model =
        model(codeSystems, new TreeMap<>(), extensions, Map.of(), extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(
        source.contains(
            "public static @NonNull Extension miiExProzedurIntention(@NonNull Coding value)"));
  }

  @Test
  void extensionWithChoiceValueTypeFallsBackToGenericHapiType() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_CHOICE", "https://example.org/StructureDefinition/mii-ex-onko-choice");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of("MII_EX_ONKO_CHOICE", ExtensionValueType.CHOICE);
    IgPackageModel model =
        model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of(), extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("import org.hl7.fhir.r4.model.Type;"));
    assertTrue(
        source.contains("public static @NonNull Extension miiExOnkoChoice(@NonNull Type value)"));
  }

  @Test
  void complexExtensionWithNoValueGetsANoArgFactoryMethod() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_COMPLEX", "https://example.org/StructureDefinition/mii-ex-onko-complex");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of("MII_EX_ONKO_COMPLEX", ExtensionValueType.NONE);
    IgPackageModel model =
        model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of(), extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("public static @NonNull Extension miiExOnkoComplex()"));
    assertTrue(
        source.contains(
            "return new Extension(\"https://example.org/StructureDefinition/mii-ex-onko-complex\")"));
  }

  @Test
  void extensionWithNoRecordedValueTypeDefaultsToNoArgFactoryMethod() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_UNKNOWN", "https://example.org/StructureDefinition/mii-ex-onko-unknown");
    IgPackageModel model = model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of());

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("public static @NonNull Extension miiExOnkoUnknown()"));
  }

  @Test
  void extensionUrlsClassIsGeneratedInsideExtensionsClass() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_EINZELDOSIS",
        "https://example.org/StructureDefinition/mii-ex-onko-einzeldosis");
    IgPackageModel model = model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of());

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("class Urls"));
    assertTrue(source.contains("public static @NonNull String miiExOnkoEinzeldosis()"));
    assertTrue(
        source.contains(
            "return \"https://example.org/StructureDefinition/mii-ex-onko-einzeldosis\""));
  }

  @Test
  void extensionWithFixedValueTypeGetsATypedGetterMethod() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_EINZELDOSIS",
        "https://example.org/StructureDefinition/mii-ex-onko-einzeldosis");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of("MII_EX_ONKO_EINZELDOSIS", ExtensionValueType.fixed("decimal"));
    IgPackageModel model =
        model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of(), extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(source.contains("import org.hl7.fhir.instance.model.api.IBaseHasExtensions;"));
    assertTrue(source.contains("public static @Nullable DecimalType getMiiExOnkoEinzeldosis("));
    assertTrue(source.contains("@NonNull IBaseHasExtensions resource)"));
    assertTrue(source.contains("return (DecimalType) ((Extension) e).getValue()"));
  }

  @Test
  void complexExtensionGetsAGetterMethodReturningExtension() {
    TreeMap<String, String> extensions = new TreeMap<>();
    extensions.put(
        "MII_EX_ONKO_COMPLEX", "https://example.org/StructureDefinition/mii-ex-onko-complex");
    Map<String, ExtensionValueType> extensionValueTypes =
        Map.of("MII_EX_ONKO_COMPLEX", ExtensionValueType.NONE);
    IgPackageModel model =
        model(new TreeMap<>(), new TreeMap<>(), extensions, Map.of(), extensionValueTypes);

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertTrue(
        source.contains(
            "public static @Nullable Extension getMiiExOnkoComplex("
                + "@NonNull IBaseHasExtensions resource)"));
    assertTrue(
        source.contains(
            "\"https://example.org/StructureDefinition/mii-ex-onko-complex\".equals(e.getUrl())"));
  }

  @Test
  void doesNotGenerateEnumWhenCodeSystemHasNoConcepts() {
    TreeMap<String, String> codeSystems = new TreeMap<>();
    codeSystems.put(
        "MII_CS_ONKO_INTENTION", "https://example.org/CodeSystem/mii-cs-onko-intention");
    IgPackageModel model = model(codeSystems, new TreeMap<>(), new TreeMap<>(), Map.of());

    String source =
        JavaConstantsGenerator.generate(model, "de.example.onkologie", "Onkologie").toString();

    assertFalse(source.contains("enum"));
  }

  private static IgPackageModel model(
      TreeMap<String, String> codeSystems,
      TreeMap<String, String> profiles,
      TreeMap<String, String> extensions,
      Map<String, List<ConceptConstant>> codeSystemConcepts) {
    return model(codeSystems, profiles, extensions, codeSystemConcepts, Map.of());
  }

  @Test
  void generatesNamingSystemsClassWithSingleUniqueId() {
    TreeMap<String, NamingSystemUniqueIds> namingSystems = new TreeMap<>();
    namingSystems.put(
        "ELIGIBILITY_OBSERVATION_ID",
        new NamingSystemUniqueIds(
            "The identifier system for eligibility Observations",
            Map.of("uri", List.of("https://example.org/identifiers/eid"))));
    IgPackageModel model =
        new IgPackageModel(
            "de.example",
            "1.0.0",
            new TreeMap<>(),
            new TreeMap<>(),
            new TreeMap<>(),
            Map.of(),
            Map.of(),
            namingSystems);

    String source = JavaConstantsGenerator.generate(model, "de.example", "Example").toString();

    assertTrue(source.contains("class NamingSystems"));
    assertTrue(source.contains("class EligibilityObservationId"));
    assertFalse(source.contains("class UniqueId"));
    assertTrue(source.contains("public static @NonNull String uri()"));
    assertTrue(source.contains("return \"https://example.org/identifiers/eid\""));
  }

  @Test
  void generatesNamingSystemsListAccessorWhenMultipleUniqueIdsOfSameType() {
    TreeMap<String, NamingSystemUniqueIds> namingSystems = new TreeMap<>();
    TreeMap<String, List<String>> byType = new TreeMap<>();
    byType.put("oid", List.of("1.2.3", "4.5.6"));
    namingSystems.put("MY_NS", new NamingSystemUniqueIds(null, byType));
    IgPackageModel model =
        new IgPackageModel(
            "de.example",
            "1.0.0",
            new TreeMap<>(),
            new TreeMap<>(),
            new TreeMap<>(),
            Map.of(),
            Map.of(),
            namingSystems);

    String source = JavaConstantsGenerator.generate(model, "de.example", "Example").toString();

    assertTrue(source.contains("public static @NonNull List<@NonNull String> oid()"));
    assertTrue(source.contains("return List.of(\"1.2.3\", \"4.5.6\")"));
  }

  @Test
  void doesNotGenerateNamingSystemsClassWhenEmpty() {
    IgPackageModel model = model(new TreeMap<>(), new TreeMap<>(), new TreeMap<>(), Map.of());

    String source = JavaConstantsGenerator.generate(model, "de.example", "Example").toString();

    assertFalse(source.contains("class NamingSystems"));
  }

  private static IgPackageModel model(
      TreeMap<String, String> codeSystems,
      TreeMap<String, String> profiles,
      TreeMap<String, String> extensions,
      Map<String, List<ConceptConstant>> codeSystemConcepts,
      Map<String, ExtensionValueType> extensionValueTypes) {
    return new IgPackageModel(
        "de.example.onkologie",
        "1.0.0",
        codeSystems,
        profiles,
        extensions,
        codeSystemConcepts,
        extensionValueTypes,
        new TreeMap<>());
  }
}
