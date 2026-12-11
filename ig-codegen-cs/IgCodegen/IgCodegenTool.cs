namespace IgCodegen;

/// <summary>
/// Generates one C# constant class per FHIR IG package declared in a package manifest's
/// <c>dependencies</c>.
/// </summary>
/// <remarks>
/// A manifest's optional <c>igCodegen</c> section sets per-package options, see
/// <see cref="PackageOptions"/>, e.g. to generate a few CodeSystems of a large terminology package
/// under a better class name:
/// <code>
/// "igCodegen": {
///   "hl7.terminology.r4": {
///     "className": "Terminology",
///     "include": ["http://terminology.hl7.org/CodeSystem/v2-0203"],
///     "naming": "name"
///   }
/// }
/// </code>
/// </remarks>
public sealed class IgCodegenTool
{
    private static readonly List<string> SkippedPackages = ["hl7.fhir.r4.core"];

    private readonly IgPackageScanner _scanner = new();

    public List<string> Generate(string packageJsonFile, string fhirPackagesDir, string outputDir)
    {
        var manifest = PackageManifest.Read(packageJsonFile);
        if (manifest.IgCodegen is not null)
        {
            var unknown = manifest
                .IgCodegen.Keys.Where(name => !manifest.Dependencies.ContainsKey(name))
                .Order(StringComparer.Ordinal)
                .ToList();
            if (unknown.Count > 0)
                throw new ArgumentException(
                    $"{packageJsonFile}: igCodegen options for packages that aren't dependencies: {string.Join(", ", unknown)}"
                );
        }
        var generated = new List<string>();

        foreach (var (packageName, packageVersion) in manifest.Dependencies)
        {
            if (SkippedPackages.Contains(packageName))
                continue;

            string contentDir = _scanner.ResolvePackageContentDir(
                fhirPackagesDir,
                packageName,
                packageVersion
            );
            var options = manifest.OptionsFor(packageName);
            var model = Scan(contentDir, packageName, packageVersion, options);

            string csharpNamespace = ToCSharpNamespace(packageName);
            string className =
                options.ClassName ?? NameUtils.ToPascalCase(LastSegment(packageName));
            generated.Add(
                CSharpConstantsGenerator.WriteTo(model, csharpNamespace, className, outputDir)
            );
        }

        return generated;
    }

    private IgPackageModel Scan(
        string contentDir,
        string packageName,
        string packageVersion,
        PackageOptions options
    )
    {
        var naming = options.ResourceNaming;
        if (options.Include is null)
            return _scanner.Scan(contentDir, packageName, packageVersion, _ => true, naming);

        var wanted = options.Include.ToHashSet(StringComparer.Ordinal);
        var found = new HashSet<string>(StringComparer.Ordinal);
        var model = _scanner.Scan(
            contentDir,
            packageName,
            packageVersion,
            resource =>
            {
                bool match = resource.Url is not null && wanted.Contains(resource.Url);
                if (match)
                    found.Add(resource.Url!);
                return match;
            },
            naming
        );
        var missing = wanted.Except(found).Order(StringComparer.Ordinal).ToList();
        if (missing.Count > 0)
            throw new ArgumentException(
                $"igCodegen.include for {packageName} lists URLs not in the package: {string.Join(", ", missing)}"
            );
        return model;
    }

    private static string ToCSharpNamespace(string packageName) =>
        string.Join(".", packageName.Split('.').Select(NameUtils.ToPascalCase));

    private static string LastSegment(string name)
    {
        int dot = name.LastIndexOf('.');
        return dot < 0 ? name : name[(dot + 1)..];
    }

    public static string DefaultFhirPackagesDir()
    {
        string home =
            Environment.GetEnvironmentVariable("HOME")
            ?? Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        return DefaultFhirPackagesDir(home, Directory.GetCurrentDirectory());
    }

    internal static string DefaultFhirPackagesDir(string homeDir, string cwd)
    {
        var home = Path.Combine(homeDir, ".fhir", "packages");
        if (Directory.Exists(home))
            return home;
        var local = Path.Combine(cwd, ".fhir", "packages");
        if (Directory.Exists(local))
            return local;
        return Path.Combine(cwd, "node_modules");
    }
}
