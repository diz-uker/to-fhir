using System.Text.Json;
using System.Text.Json.Serialization;

namespace IgCodegen;

/// <summary>
/// A FHIR package manifest (<c>package.json</c>, restored by Firely Terminal's <c>fhir restore</c>).
/// </summary>
/// <remarks>
/// <c>igCodegen</c> holds optional per-package generator options, keyed by FHIR package name. npm
/// and Firely Terminal ignore the key.
/// </remarks>
public sealed record PackageManifest(
    [property: JsonPropertyName("name")] string Name,
    [property: JsonPropertyName("version")] string Version,
    [property: JsonPropertyName("dependencies")] Dictionary<string, string> Dependencies,
    [property: JsonPropertyName("igCodegen")] Dictionary<string, PackageOptions>? IgCodegen = null
)
{
    private static readonly JsonSerializerOptions JsonOptions = new()
    {
        AllowTrailingCommas = true,
        ReadCommentHandling = JsonCommentHandling.Skip,
    };

    public static PackageManifest Read(string packageJsonFile)
    {
        using var stream = File.OpenRead(packageJsonFile);
        return JsonSerializer.Deserialize<PackageManifest>(stream, JsonOptions)
            ?? throw new InvalidDataException($"Could not deserialise {packageJsonFile}");
    }

    /// <summary>The options for <paramref name="packageName"/>, or empty options if it has none.</summary>
    public PackageOptions OptionsFor(string packageName) =>
        IgCodegen is not null && IgCodegen.TryGetValue(packageName, out var options)
            ? options
            : PackageOptions.None;
}

/// <summary>Generator options for one FHIR package.</summary>
/// <param name="ClassName">
/// The generated class name, instead of the PascalCase last segment of the package name (e.g.
/// <c>Terminology</c> instead of <c>R4</c> for <c>hl7.terminology.r4</c>).
/// </param>
/// <param name="Include">
/// If set, only the CodeSystems, StructureDefinitions and NamingSystems with one of these
/// canonical URLs get constants; every URL must match a resource in the package.
/// </param>
/// <param name="Naming">
/// <c>"id"</c> (the default) or <c>"name"</c>: where each resource's constant name comes from, see
/// <see cref="ResourceNaming"/>.
/// </param>
// Unknown keys fail, so that a typo like "inclde" doesn't silently generate the whole package.
[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]
public sealed record PackageOptions(
    [property: JsonPropertyName("className")] string? ClassName = null,
    [property: JsonPropertyName("include")] List<string>? Include = null,
    [property: JsonPropertyName("naming")] string? Naming = null
)
{
    public static readonly PackageOptions None = new();

    /// <summary>The parsed <see cref="Naming"/>.</summary>
    public ResourceNaming ResourceNaming =>
        Naming switch
        {
            null or "id" => ResourceNaming.Id,
            "name" => ResourceNaming.Name,
            _ => throw new ArgumentException(
                $"igCodegen naming must be \"id\" or \"name\", not \"{Naming}\""
            ),
        };
}
