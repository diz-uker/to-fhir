package io.github.dizuker.igcodegen;

/** Where {@link IgPackageScanner} takes the generated constant name of each resource from. */
public enum ResourceNaming {
  /** The resource's {@code id}, e.g. {@code V20203} for {@code v2-0203}. The default. */
  ID,

  /**
   * The resource's {@code name}, which FHIR intends to be usable as an identifier by code
   * generators (invariant {@code cnl-0}), e.g. {@code IdentifierType} for {@code v2-0203}. Falls
   * back to the {@code id} for a resource without a {@code name}. Names aren't unique within a
   * package, so two resources that get the same constant name fail the scan.
   */
  NAME
}
