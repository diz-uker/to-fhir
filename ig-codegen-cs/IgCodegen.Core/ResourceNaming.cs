namespace IgCodegen;

/// <summary>Where <see cref="IgPackageScanner"/> takes the generated constant name of each resource from.</summary>
public enum ResourceNaming
{
    /// <summary>The resource's <c>id</c>, e.g. <c>V20203</c> for <c>v2-0203</c>. The default.</summary>
    Id,

    /// <summary>
    /// The resource's <c>name</c>, which FHIR intends to be usable as an identifier by code
    /// generators (invariant <c>cnl-0</c>), e.g. <c>IdentifierType</c> for <c>v2-0203</c>. Falls
    /// back to the <c>id</c> for a resource without a <c>name</c>. Names aren't unique within a
    /// package, so two resources that get the same constant name fail the scan.
    /// </summary>
    Name,
}
