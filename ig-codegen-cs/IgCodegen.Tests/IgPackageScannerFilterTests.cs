using IgCodegen;
using Xunit;

namespace IgCodegen.Tests;

/// <summary>
/// Exercises <see cref="IgPackageScanner"/>'s resource filter, against synthetic fixtures rather
/// than real restored packages.
/// </summary>
public sealed class IgPackageScannerFilterTests : IDisposable
{
    private const string PackageName = "de.example.terminology";
    private const string PackageVersion = "1.0.0";
    private const string WantedCs = "https://example.org/CodeSystem/wanted";
    private const string UnwantedCs = "https://example.org/CodeSystem/unwanted";
    private const string Extension = "https://example.org/StructureDefinition/ex-wanted";

    private readonly IgPackageScanner _scanner = new();
    private readonly string _dir = Directory
        .CreateTempSubdirectory("ig-codegen-filter-test-")
        .FullName;

    public IgPackageScannerFilterTests() => WriteFixtures(_dir);

    public void Dispose() => Directory.Delete(_dir, recursive: true);

    [Fact]
    public void KeepsOnlyTheCodeSystemsTheFilterAccepts()
    {
        var model = _scanner.Scan(_dir, PackageName, PackageVersion, r => r.Url != UnwantedCs);

        Assert.Equal(["WANTED"], model.CodeSystems.Keys);
        Assert.Equal(["WANTED"], model.CodeSystemConcepts.Keys);
        Assert.Equal([new ConceptConstant("A", "A", "Alpha")], model.CodeSystemConcepts["WANTED"]);
    }

    [Fact]
    public void StillResolvesBindingsThroughValueSetsTheFilterRejects()
    {
        var wanted = new HashSet<string> { WantedCs, Extension };

        var model = _scanner.Scan(
            _dir,
            PackageName,
            PackageVersion,
            r => r.ResourceType != "NamingSystem" && wanted.Contains(r.Url!)
        );

        Assert.Equal(
            ExtensionValueType.BoundCoding("CodeableConcept", WantedCs),
            model.ExtensionValueTypes["EX_WANTED"]
        );
    }

    [Fact]
    public void AppliesToStructureDefinitionsAndNamingSystemsToo()
    {
        var model = _scanner.Scan(
            _dir,
            PackageName,
            PackageVersion,
            r => r.ResourceType == "CodeSystem"
        );

        Assert.Equal(["UNWANTED", "WANTED"], model.CodeSystems.Keys);
        Assert.Empty(model.Extensions);
        Assert.Empty(model.NamingSystems);
    }

    [Fact]
    public void ScanWithoutAFilterKeepsEverything()
    {
        var model = _scanner.Scan(_dir, PackageName, PackageVersion);

        Assert.Equal(["UNWANTED", "WANTED"], model.CodeSystems.Keys);
        Assert.Equal(["EX_WANTED"], model.Extensions.Keys);
        Assert.Equal(["EXAMPLE_ID"], model.NamingSystems.Keys);
    }

    private static void WriteFixtures(string dir)
    {
        File.WriteAllText(
            Path.Combine(dir, "CodeSystem-wanted.json"),
            $$"""
            {
              "resourceType": "CodeSystem",
              "id": "wanted",
              "url": "{{WantedCs}}",
              "content": "complete",
              "concept": [{"code": "A", "display": "Alpha"}]
            }
            """
        );
        File.WriteAllText(
            Path.Combine(dir, "CodeSystem-unwanted.json"),
            $$"""
            {
              "resourceType": "CodeSystem",
              "id": "unwanted",
              "url": "{{UnwantedCs}}",
              "content": "complete",
              "concept": [{"code": "B", "display": "Beta"}]
            }
            """
        );
        File.WriteAllText(
            Path.Combine(dir, "ValueSet-wanted.json"),
            $$"""
            {
              "resourceType": "ValueSet",
              "id": "wanted",
              "url": "https://example.org/ValueSet/wanted",
              "compose": {"include": [{"system": "{{WantedCs}}"}]}
            }
            """
        );
        File.WriteAllText(
            Path.Combine(dir, "StructureDefinition-ex-wanted.json"),
            $$"""
            {
              "resourceType": "StructureDefinition",
              "id": "ex-wanted",
              "url": "{{Extension}}",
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
        );
        // NamingSystem.type is a CodeableConcept object, unlike StructureDefinition.type.
        File.WriteAllText(
            Path.Combine(dir, "NamingSystem-example-id.json"),
            """
            {
              "resourceType": "NamingSystem",
              "id": "example-id",
              "type": {"coding": [{"code": "MR"}]},
              "uniqueId": [{"type": "uri", "value": "https://example.org/identifiers/example-id"}]
            }
            """
        );
    }
}
