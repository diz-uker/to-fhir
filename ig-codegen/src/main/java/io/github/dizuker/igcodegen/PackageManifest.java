package io.github.dizuker.igcodegen;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

/**
 * A FHIR package manifest ({@code package.json}, restored by Firely Terminal's {@code fhir
 * restore}). Despite the filename, this is the FHIR package ecosystem's manifest shape, not npm's.
 *
 * <p>{@code igCodegen} holds optional per-package generator options, keyed by FHIR package name.
 * npm and Firely Terminal ignore the key.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PackageManifest(
    String name,
    String version,
    Map<String, String> dependencies,
    @Nullable Map<String, PackageOptions> igCodegen) {

  /**
   * Generator options for one FHIR package.
   *
   * @param className the generated class name, instead of the PascalCase last segment of the
   *     package name (e.g. {@code Terminology} instead of {@code R4} for {@code
   *     hl7.terminology.r4})
   * @param include if set, only the CodeSystems, StructureDefinitions and NamingSystems with one of
   *     these canonical URLs get constants; every URL must match a resource in the package
   * @param naming {@code "id"} (the default) or {@code "name"}: where each resource's constant name
   *     comes from, see {@link ResourceNaming}
   */
  public record PackageOptions(
      @Nullable String className, @Nullable List<String> include, @Nullable String naming) {
    static final PackageOptions NONE = new PackageOptions(null, null, null);

    /** The parsed {@link #naming}. */
    public ResourceNaming resourceNaming() {
      if (naming == null || "id".equals(naming)) {
        return ResourceNaming.ID;
      }
      if ("name".equals(naming)) {
        return ResourceNaming.NAME;
      }
      throw new IllegalArgumentException(
          "igCodegen naming must be \"id\" or \"name\", not \"" + naming + "\"");
    }
  }

  public static PackageManifest read(Path packageJsonFile, ObjectMapper objectMapper) {
    // Unknown keys fail inside igCodegen options, so a typo like "inclde" doesn't silently generate
    // the whole package. The manifest's own top level still ignores them (fhirVersions, ...).
    return objectMapper
        .readerFor(PackageManifest.class)
        .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .readValue(packageJsonFile.toFile());
  }

  /** The options for {@code packageName}, or empty options if it has none. */
  public PackageOptions optionsFor(String packageName) {
    PackageOptions options = igCodegen == null ? null : igCodegen.get(packageName);
    return options == null ? PackageOptions.NONE : options;
  }
}
