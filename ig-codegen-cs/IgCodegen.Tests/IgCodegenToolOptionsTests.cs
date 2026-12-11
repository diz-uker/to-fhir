using System.Text.Json;
using IgCodegen;
using Xunit;

namespace IgCodegen.Tests;

/// <summary>
/// Exercises the manifest's <c>igCodegen</c> per-package options, against a synthetic package in
/// the npm <c>node_modules</c> layout.
/// </summary>
public sealed class IgCodegenToolOptionsTests : IDisposable
{
    private const string Package = "org.example.terminology.r4";
    private const string WantedCs = "https://example.org/CodeSystem/wanted";

    private readonly string _dir = Directory
        .CreateTempSubdirectory("ig-codegen-options-test-")
        .FullName;

    public void Dispose() => Directory.Delete(_dir, recursive: true);

    [Fact]
    public void IncludeAndClassNameLimitAndRenameTheGeneratedClass()
    {
        var packageJson = Manifest(
            $$"""
            "igCodegen": {
              "{{Package}}": {"className": "Terminology", "include": ["{{WantedCs}}"]}
            }
            """
        );

        var generated = Generate(packageJson);

        var expected = Path.Combine(
            _dir,
            "out",
            "Org",
            "Example",
            "Terminology",
            "R4",
            "Terminology.cs"
        );
        Assert.Equal([expected], generated);
        var source = File.ReadAllText(expected);
        Assert.Contains("public static class Terminology", source);
        Assert.Contains("Wanted =>", source);
        Assert.DoesNotContain("unwanted", source);
    }

    [Fact]
    public void WithoutOptionsGeneratesEverythingUnderTheDefaultClassName()
    {
        var generated = Generate(Manifest(""));

        var expected = Path.Combine(_dir, "out", "Org", "Example", "Terminology", "R4", "R4.cs");
        Assert.Equal([expected], generated);
        Assert.Contains("Unwanted =>", File.ReadAllText(expected));
    }

    [Fact]
    public void RejectsIncludeUrlsThatMatchNoResource()
    {
        var packageJson = Manifest(
            $$$"""
            "igCodegen": {"{{{Package}}}": {"include": ["{{{WantedCs}}}", "https://example.org/CodeSystem/renamed"]}}
            """
        );

        var e = Assert.Throws<ArgumentException>(() => Generate(packageJson));
        Assert.Contains("https://example.org/CodeSystem/renamed", e.Message);
    }

    [Fact]
    public void RejectsOptionsForPackagesThatAreNotDependencies()
    {
        var packageJson = Manifest("\"igCodegen\": {\"org.example.typo\": {}}");

        var e = Assert.Throws<ArgumentException>(() => Generate(packageJson));
        Assert.Contains("org.example.typo", e.Message);
    }

    [Fact]
    public void RejectsUnknownOptionKeys()
    {
        var packageJson = Manifest(
            $$$"""
            "igCodegen": {"{{{Package}}}": {"inclde": ["{{{WantedCs}}}"]}}
            """
        );

        Assert.Throws<JsonException>(() => Generate(packageJson));
    }

    [Fact]
    public void NamingNameTakesConstantNamesFromTheNameAndFallsBackToTheId()
    {
        var packageJson = Manifest(
            $$$"""
            "igCodegen": {"{{{Package}}}": {"naming": "name"}}
            """
        );

        var source = File.ReadAllText(Generate(packageJson).Single());

        Assert.Contains("WantedSystem =>", source);
        // The "unwanted" fixture has no name.
        Assert.Contains("Unwanted =>", source);
    }

    [Fact]
    public void NamingIdIsTheDefault()
    {
        var source = File.ReadAllText(Generate(Manifest("")).Single());

        Assert.Contains("Wanted =>", source);
        Assert.DoesNotContain("WantedSystem", source);
    }

    [Fact]
    public void RejectsTwoResourcesWithTheSameName()
    {
        var packageJson = Manifest(
            $$$"""
            "igCodegen": {"{{{Package}}}": {"naming": "name"}}
            """
        );
        File.WriteAllText(
            Path.Combine(_dir, "node_modules", Package, "CodeSystem-duplicate.json"),
            """
            {"resourceType": "CodeSystem", "id": "duplicate", "name": "WantedSystem", "url": "https://example.org/CodeSystem/duplicate", "content": "not-present"}
            """
        );

        var e = Assert.Throws<ArgumentException>(() => Generate(packageJson));
        Assert.Contains("WANTED_SYSTEM", e.Message);
    }

    [Fact]
    public void RejectsUnknownNamingValues()
    {
        var packageJson = Manifest(
            $$$"""
            "igCodegen": {"{{{Package}}}": {"naming": "title"}}
            """
        );

        var e = Assert.Throws<ArgumentException>(() => Generate(packageJson));
        Assert.Contains("title", e.Message);
    }

    private List<string> Generate(string packageJson) =>
        new IgCodegenTool().Generate(
            packageJson,
            Path.Combine(_dir, "node_modules"),
            Path.Combine(_dir, "out")
        );

    /// <summary>Writes the package fixture and a manifest depending on it, with <paramref name="extra"/> top-level.</summary>
    private string Manifest(string extra)
    {
        var packageDir = Directory
            .CreateDirectory(Path.Combine(_dir, "node_modules", Package))
            .FullName;
        File.WriteAllText(
            Path.Combine(packageDir, "CodeSystem-wanted.json"),
            $$"""
            {"resourceType": "CodeSystem", "id": "wanted", "name": "WantedSystem", "url": "{{WantedCs}}", "content": "not-present"}
            """
        );
        File.WriteAllText(
            Path.Combine(packageDir, "CodeSystem-unwanted.json"),
            """
            {"resourceType": "CodeSystem", "id": "unwanted", "url": "https://example.org/CodeSystem/unwanted", "content": "not-present"}
            """
        );
        string separator = string.IsNullOrWhiteSpace(extra) ? "" : ",\n" + extra;
        var packageJson = Path.Combine(_dir, "package.json");
        File.WriteAllText(
            packageJson,
            $$"""
            {
              "name": "example",
              "version": "0.1.0",
              "dependencies": {"{{Package}}": "1.0.0"}{{separator}}
            }
            """
        );
        return packageJson;
    }
}
