package io.github.dizuker.igcodegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.core.JacksonException;

/**
 * Exercises the manifest's {@code igCodegen} per-package options, against a synthetic package in
 * the npm {@code node_modules} layout.
 */
class IgCodegenOptionsTest {

  private static final String PACKAGE = "org.example.terminology.r4";
  private static final String WANTED_CS = "https://example.org/CodeSystem/wanted";

  @Test
  void includeAndClassNameLimitAndRenameTheGeneratedClass(@TempDir Path dir) throws Exception {
    Path packageJson =
        manifest(
            dir,
            """
            "igCodegen": {
              "%s": {"className": "Terminology", "include": ["%s"]}
            }
            """
                .formatted(PACKAGE, WANTED_CS));

    List<Path> generated = generate(dir, packageJson);

    Path expected = dir.resolve("out/org/example/terminology/r4/Terminology.java");
    assertEquals(List.of(expected), generated);
    String source = Files.readString(expected);
    assertTrue(source.contains("public final class Terminology"));
    assertTrue(source.contains("String wanted()"));
    assertFalse(source.contains("unwanted"));
  }

  @Test
  void withoutOptionsGeneratesEverythingUnderTheDefaultClassName(@TempDir Path dir)
      throws Exception {
    Path packageJson = manifest(dir, "");

    List<Path> generated = generate(dir, packageJson);

    Path expected = dir.resolve("out/org/example/terminology/r4/R4.java");
    assertEquals(List.of(expected), generated);
    assertTrue(Files.readString(expected).contains("String unwanted()"));
  }

  @Test
  void rejectsIncludeUrlsThatMatchNoResource(@TempDir Path dir) throws Exception {
    Path packageJson =
        manifest(
            dir,
            """
            "igCodegen": {"%s": {"include": ["%s", "https://example.org/CodeSystem/renamed"]}}
            """
                .formatted(PACKAGE, WANTED_CS));

    IllegalArgumentException e =
        assertThrows(IllegalArgumentException.class, () -> generate(dir, packageJson));
    assertTrue(e.getMessage().contains("https://example.org/CodeSystem/renamed"), e.getMessage());
  }

  @Test
  void rejectsOptionsForPackagesThatAreNotDependencies(@TempDir Path dir) throws Exception {
    Path packageJson = manifest(dir, "\"igCodegen\": {\"org.example.typo\": {}}");

    IllegalArgumentException e =
        assertThrows(IllegalArgumentException.class, () -> generate(dir, packageJson));
    assertTrue(e.getMessage().contains("org.example.typo"), e.getMessage());
  }

  @Test
  void rejectsUnknownOptionKeys(@TempDir Path dir) throws Exception {
    Path packageJson =
        manifest(
            dir, "\"igCodegen\": {\"%s\": {\"inclde\": [\"%s\"]}}".formatted(PACKAGE, WANTED_CS));

    assertThrows(JacksonException.class, () -> generate(dir, packageJson));
  }

  @Test
  void namingNameTakesConstantNamesFromTheNameAndFallsBackToTheId(@TempDir Path dir)
      throws Exception {
    Path packageJson =
        manifest(dir, "\"igCodegen\": {\"%s\": {\"naming\": \"name\"}}".formatted(PACKAGE));

    String source = Files.readString(generate(dir, packageJson).getFirst());

    assertTrue(source.contains("String wantedSystem()"), source);
    // The "unwanted" fixture has no name.
    assertTrue(source.contains("String unwanted()"), source);
  }

  @Test
  void namingIdIsTheDefault(@TempDir Path dir) throws Exception {
    String source = Files.readString(generate(dir, manifest(dir, "")).getFirst());

    assertTrue(source.contains("String wanted()"), source);
    assertFalse(source.contains("wantedSystem"), source);
  }

  @Test
  void rejectsTwoResourcesWithTheSameName(@TempDir Path dir) throws Exception {
    Path packageJson =
        manifest(dir, "\"igCodegen\": {\"%s\": {\"naming\": \"name\"}}".formatted(PACKAGE));
    Files.writeString(
        dir.resolve("node_modules").resolve(PACKAGE).resolve("CodeSystem-duplicate.json"),
        """
        {
          "resourceType": "CodeSystem",
          "id": "duplicate",
          "name": "WantedSystem",
          "url": "https://example.org/CodeSystem/duplicate",
          "content": "not-present"
        }
        """);

    IllegalArgumentException e =
        assertThrows(IllegalArgumentException.class, () -> generate(dir, packageJson));
    assertTrue(e.getMessage().contains("WANTED_SYSTEM"), e.getMessage());
  }

  @Test
  void rejectsUnknownNamingValues(@TempDir Path dir) throws Exception {
    Path packageJson =
        manifest(dir, "\"igCodegen\": {\"%s\": {\"naming\": \"title\"}}".formatted(PACKAGE));

    IllegalArgumentException e =
        assertThrows(IllegalArgumentException.class, () -> generate(dir, packageJson));
    assertTrue(e.getMessage().contains("title"), e.getMessage());
  }

  private static List<Path> generate(Path dir, Path packageJson) throws Exception {
    return new IgCodegen().generate(packageJson, dir.resolve("node_modules"), dir.resolve("out"));
  }

  /** Writes the package fixture and a manifest depending on it, with {@code extra} top-level. */
  private static Path manifest(Path dir, String extra) throws Exception {
    Path packageDir = Files.createDirectories(dir.resolve("node_modules").resolve(PACKAGE));
    Files.writeString(
        packageDir.resolve("CodeSystem-wanted.json"),
        """
        {
          "resourceType": "CodeSystem",
          "id": "wanted",
          "name": "WantedSystem",
          "url": "%s",
          "content": "not-present"
        }
        """
            .formatted(WANTED_CS));
    Files.writeString(
        packageDir.resolve("CodeSystem-unwanted.json"),
        """
        {
          "resourceType": "CodeSystem",
          "id": "unwanted",
          "url": "https://example.org/CodeSystem/unwanted",
          "content": "not-present"
        }
        """);
    String separator = extra.isBlank() ? "" : ",\n" + extra;
    return Files.writeString(
        dir.resolve("package.json"),
        """
        {
          "name": "example",
          "version": "0.1.0",
          "dependencies": {"%s": "1.0.0"}%s
        }
        """
            .formatted(PACKAGE, separator));
  }
}
