package io.github.dizuker.igcodegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

/**
 * Exercises {@link IgPackageScanner#scan(Path, String, String, java.util.function.Predicate)}'s
 * resource filter, against synthetic fixtures rather than real restored packages.
 */
class IgPackageScannerFilterTest {

  private static final String PACKAGE_NAME = "de.example.terminology";
  private static final String PACKAGE_VERSION = "1.0.0";
  private static final String WANTED_CS = "https://example.org/CodeSystem/wanted";
  private static final String UNWANTED_CS = "https://example.org/CodeSystem/unwanted";
  private static final String EXTENSION = "https://example.org/StructureDefinition/ex-wanted";

  private final IgPackageScanner scanner = new IgPackageScanner(new ObjectMapper());

  @Test
  void keepsOnlyTheCodeSystemsTheFilterAccepts(@TempDir Path packageContentDir) throws Exception {
    writeFixtures(packageContentDir);

    IgPackageModel model =
        scanner.scan(
            packageContentDir,
            PACKAGE_NAME,
            PACKAGE_VERSION,
            resource -> !UNWANTED_CS.equals(resource.url()));

    assertEquals(Set.of("WANTED"), model.codeSystems().keySet());
    assertEquals(Set.of("WANTED"), model.codeSystemConcepts().keySet());
    assertEquals(
        List.of(new ConceptConstant("A", "A", "Alpha")), model.codeSystemConcepts().get("WANTED"));
  }

  @Test
  void stillResolvesBindingsThroughValueSetsTheFilterRejects(@TempDir Path packageContentDir)
      throws Exception {
    writeFixtures(packageContentDir);

    IgPackageModel model =
        scanner.scan(
            packageContentDir,
            PACKAGE_NAME,
            PACKAGE_VERSION,
            // NamingSystems have no url; check the type before Set.contains, which rejects null.
            resource ->
                !"NamingSystem".equals(resource.resourceType())
                    && Set.of(WANTED_CS, EXTENSION).contains(resource.url()));

    assertEquals(
        ExtensionValueType.boundCoding("CodeableConcept", WANTED_CS),
        model.extensionValueTypes().get("EX_WANTED"));
  }

  @Test
  void appliesToStructureDefinitionsAndNamingSystemsToo(@TempDir Path packageContentDir)
      throws Exception {
    writeFixtures(packageContentDir);

    IgPackageModel model =
        scanner.scan(
            packageContentDir,
            PACKAGE_NAME,
            PACKAGE_VERSION,
            resource -> "CodeSystem".equals(resource.resourceType()));

    assertEquals(Set.of("UNWANTED", "WANTED"), model.codeSystems().keySet());
    assertTrue(model.extensions().isEmpty());
    assertTrue(model.namingSystems().isEmpty());
  }

  @Test
  void scanWithoutAFilterKeepsEverything(@TempDir Path packageContentDir) throws Exception {
    writeFixtures(packageContentDir);

    IgPackageModel model = scanner.scan(packageContentDir, PACKAGE_NAME, PACKAGE_VERSION);

    assertEquals(Set.of("UNWANTED", "WANTED"), model.codeSystems().keySet());
    assertEquals(Set.of("EX_WANTED"), model.extensions().keySet());
    assertEquals(Set.of("EXAMPLE_ID"), model.namingSystems().keySet());
  }

  private static void writeFixtures(Path dir) throws Exception {
    Files.writeString(
        dir.resolve("CodeSystem-wanted.json"),
        """
        {
          "resourceType": "CodeSystem",
          "id": "wanted",
          "url": "%s",
          "content": "complete",
          "concept": [{"code": "A", "display": "Alpha"}]
        }
        """
            .formatted(WANTED_CS));
    Files.writeString(
        dir.resolve("CodeSystem-unwanted.json"),
        """
        {
          "resourceType": "CodeSystem",
          "id": "unwanted",
          "url": "%s",
          "content": "complete",
          "concept": [{"code": "B", "display": "Beta"}]
        }
        """
            .formatted(UNWANTED_CS));
    Files.writeString(
        dir.resolve("ValueSet-wanted.json"),
        """
        {
          "resourceType": "ValueSet",
          "id": "wanted",
          "url": "https://example.org/ValueSet/wanted",
          "compose": {"include": [{"system": "%s"}]}
        }
        """
            .formatted(WANTED_CS));
    Files.writeString(
        dir.resolve("StructureDefinition-ex-wanted.json"),
        """
        {
          "resourceType": "StructureDefinition",
          "id": "ex-wanted",
          "url": "%s",
          "kind": "complex-type",
          "type": "Extension",
          "derivation": "constraint",
          "snapshot": {
            "element": [
              {
                "id": "Extension.value[x]",
                "path": "Extension.value[x]",
                "max": "1",
                "type": [{"code": "CodeableConcept"}],
                "binding": {
                  "strength": "required",
                  "valueSet": "https://example.org/ValueSet/wanted|1.0.0"
                }
              }
            ]
          }
        }
        """
            .formatted(EXTENSION));
    Files.writeString(
        dir.resolve("NamingSystem-example-id.json"),
        """
        {
          "resourceType": "NamingSystem",
          "id": "example-id",
          "type": {"coding": [{"code": "MR"}]},
          "uniqueId": [{"type": "uri", "value": "https://example.org/identifiers/example-id"}]
        }
        """);
  }
}
