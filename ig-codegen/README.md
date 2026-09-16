# ig-codegen

Generates Java constant classes from FHIR Implementation Guide (IG) packages, so canonical
`CodeSystem`/`StructureDefinition` (Profile)/`Extension` URLs don't have to be hand-transcribed
into application config — and silently go stale when the upstream IG renames or adds/removes a
resource.

## How it works

1. You restore the IG packages you depend on locally, either with the Firely Terminal CLI
   (`fhir restore`), which reads a package manifest's `dependencies` map and populates
   `~/.fhir/packages/<package-name>#<version>/package/*.json`, or with `npm install` against the
   same `package.json` (FHIR package manifests are npm-manifest-shaped), which populates
   `node_modules/<package-name>/*.json` instead (no version segment, no nested `package`
   directory). `ig-codegen` tries both layouts under whichever directory it's given.
2. `ig-codegen` reads that same manifest, scans each restored package's resource files, and
   classifies them:

   | Condition | Constant | Value |
   | ---------------------------------------------------------------------------------------------------- | ------------- | -------- | ------------ |
   | `resourceType == "CodeSystem"` | `CodeSystems` | `url` |
   | `StructureDefinition`, `kind == "complex-type"`, `derivation == "constraint"`, `type == "Extension"` | `Extensions` | `url` |
   | `StructureDefinition`, `kind == "resource"`, `derivation == "constraint"` | `Profiles` | `url + " | " + version` |

   `kind == "logical"` (logical models) and `derivation == "specialization"` (base type
   definitions) are skipped — they show up in real packages but aren't IG profiles.

   `hl7.fhir.r4.core` is skipped: it has no IG-specific canonical prefix of its own.

   Only `CodeSystem`, `StructureDefinition`, `ValueSet` and `NamingSystem` resources are read at
   all. A package directory also holds resource types nothing is generated from (`Library`,
   `OperationDefinition`, examples, ...) plus the package's own `package.json`/`.index.json`, and
   those are skipped before parsing: FHIR reuses field names across resource types with
   incompatible shapes (`StructureDefinition.type` is a `code`, `Library.type` a `CodeableConcept`,
   `OperationDefinition.type` a `boolean`), so one stray resource must not fail the whole scan.

3. One Java class is generated per FHIR package, in a Java package with the **same name** as the
   FHIR package (e.g. FHIR package `de.medizininformatikinitiative.kerndatensatz.onkologie` →
   Java package `de.medizininformatikinitiative.kerndatensatz.onkologie`, class `Onkologie`),
   with one nested utility class per non-empty category (`CodeSystems` / `Profiles` /
   `Extensions`). Each `CodeSystems`/`Profiles` canonical URL becomes a static no-arg accessor
   method, named in record-accessor style (lowerCamelCase, no `get` prefix), e.g. the FHIR id
   `mii-pr-diagnose-condition` becomes `miiPrDiagnoseCondition()`:

   ```java
   Onkologie.Profiles.miiPrDiagnoseCondition()
   // -> "https://www.medizininformatik-initiative.de/.../StructureDefinition/mii-pr-diagnose-condition|2026.0.0"
   ```

   Profile URLs carry their `|version` suffix. `Profiles` has a nested `Versionless` class with
   the same accessors, which return the URL without the suffix:

   ```java
   Onkologie.Profiles.Versionless.miiPrDiagnoseCondition()
   // -> "https://www.medizininformatik-initiative.de/.../StructureDefinition/mii-pr-diagnose-condition"
   ```

   `Extensions` instead get a static **factory method** that returns a HAPI
   `org.hl7.fhir.r4.model.Extension` missing only the value, so the URL never has to be
   hand-transcribed at the call site either. The generator reads each extension's
   `StructureDefinition.snapshot` to determine the shape of `Extension.value[x]`:

   - A simple extension with exactly one `value[x]` type takes that type as its `value`
     parameter, e.g. `Extension.value[x]: decimal` becomes:

     ```java
     Onkologie.Extensions.miiExOnkoStrahlentherapieBestrahlungEinzeldosis(new DecimalType(2.5))
     // -> Extension{url=".../mii-ex-onko-strahlentherapie-bestrahlung-einzeldosis", value=DecimalType(2.5)}
     ```

   - If a `CodeableConcept`/`Coding`-typed `value[x]` is pinned to one CodeSystem, and that
     CodeSystem ships its own concepts (so it has a generated enum, see item 4 below) in the
     **same** IG package, the `value` parameter is typed to that enum directly instead of the
     generic datatype:

     ```java
     Onkologie.Extensions.miiExOnkoStrahlentherapieIntention(MiiCsOnkoIntention.K)
     // -> Extension{url=".../mii-ex-onko-strahlentherapie-intention", value=CodeableConcept(Coding{system=".../mii-cs-onko-intention", code="K"})}
     ```

     Two profile-authoring patterns are recognized, since IGs use both interchangeably: a
     `fixedUri` pinning the (only, unsliced) nested `Coding.system` element directly, or a
     `required`-strength `binding` to a ValueSet whose `compose.include` draws from exactly one
     CodeSystem (no `exclude`, no nested `valueSet` imports; a `concept`/`filter` restriction to a
     subset of that CodeSystem's codes is ignored - the generated enum is a permissive superset,
     the same looseness the `fixedUri` case already has). An `extensible`/`preferred` binding is
     _not_ followed, since those explicitly allow codes outside the bound ValueSet.

     Either way, this only applies when the bound CodeSystem is defined in the same FHIR package
     as the extension (so its enum lives in the same generated Java class) and has inline concepts;
     otherwise (external terminology, a CodeSystem from a different package, or a ValueSet spanning
     more than one CodeSystem) the factory method falls back to the generic `CodeableConcept`/
     `Coding` parameter.

   - A choice-typed `value[x]` (more than one allowed type) falls back to the generic HAPI
     `Type` parameter.
   - A complex extension (nested sub-extensions, no `value[x]` of its own) gets a no-arg
     overload, for further population via `Extension#addExtension`:

     ```java
     Onkologie.Extensions.miiExOnkoSomeComplexExtension()
         .addExtension("teil", new StringType("..."))
     ```

   Because the generated `Extensions` factory methods return HAPI types, depending on this
   generator's output pulls in `hapi-fhir-structures-r4` as a runtime dependency wherever any
   Extension is generated.

4. A CodeSystem that ships its own concepts inline (`content == "complete"`) additionally gets a
   nested enum, named after the CodeSystem, with one constant per concept and a `coding()`
   accessor returning a HAPI `org.hl7.fhir.r4.model.Coding`:

   ```java
   Onkologie.CodeSystems.MiiCsOnkoIntention.K.coding()
   // -> Coding{system=".../CodeSystem/mii-cs-onko-intention", code="K", display="kurativ"}
   ```

   External terminologies (SNOMED CT, LOINC, ICD-10, ...) ship with `content == "not-present"` —
   FHIR doesn't redistribute those, so there's nothing to expand; they keep just the URL accessor.

   Concept codes that aren't valid Java identifiers as-is are sanitized (`NameUtils.toEnumConstantName`):
   leading digits get a `_` prefix (`"2"` → `_2`), and codes ending in `+`/`-` (common for
   receptor-status codes like `mol+`/`mol-`) get a `_POS`/`_NEG` suffix instead of just stripping the
   sign — otherwise `"i+"` and `"i-"` would both sanitize to the same identifier. Any remaining
   collision within a CodeSystem is disambiguated with a numeric suffix (`_2`, `_3`, ...). Nested
   concept hierarchies are flattened (both group and leaf concepts become constants).

   Because the generated `coding()` accessor returns a HAPI type, depending on this generator's
   output pulls in `hapi-fhir-structures-r4` as a runtime dependency wherever any CodeSystem enum
   is generated.

5. Every generated root class is annotated with `@jakarta.annotation.Generated` (naming the
   generator and the FHIR package and version it was generated from; no `date`, so regenerating
   an unchanged package yields an identical file). Tools that skip generated code pick this up
   without a hand-maintained path exclusion, e.g. Error Prone's
   `options.errorprone.disableWarningsInGeneratedCode = true`. The annotation has `SOURCE`
   retention, so compiling the generated classes needs
   `jakarta.annotation:jakarta.annotation-api` on the compile classpath (`compileOnly` is
   enough; Spring Boot applications usually have it already), but not at runtime.

   The C# and Python ports mark their output too. The C# generator puts
   `[global::System.CodeDom.Compiler.GeneratedCode]` on every namespace-level class, which Roslyn
   analyzers treat as generated code, nested types included. It doesn't write a
   `// <auto-generated>` header, because CSharpier skips such files when formatting a directory.
   The Python generator starts each file with `# @generated`, the marker that code review and
   diff tools look for. Python has no standard annotation for this.

## Usage

```java
List<Path> generatedFiles = new IgCodegen().generate(
    Path.of("package.json"),                              // your FHIR package manifest
    Path.of(System.getProperty("user.home"), ".fhir", "packages"), // Firely Terminal cache
    Path.of("src/main/java"));                             // where to write generated classes
```

Or run `IgCodegen.main(String[] args)` directly (`args[0]` = package.json, `args[1]` =
`~/.fhir/packages`, `args[2]` = output dir; all optional). If `args[1]` is omitted, it tries, in
order: `~/.fhir/packages`, `./.fhir/packages`, `./node_modules`.

### Per-package options in package.json

The manifest can carry an optional `igCodegen` section with options per FHIR package. npm and
Firely Terminal ignore it. The Java, C# and Python tools all read it.

```json
"igCodegen": {
  "hl7.terminology.r4": {
    "className": "Terminology",
    "include": ["http://terminology.hl7.org/CodeSystem/v2-0203"],
    "naming": "name"
  }
}
```

- `className` replaces the default class name, which is the PascalCase last segment of the
  package name (`R4` for `hl7.terminology.r4`). The Java package, C# namespace and Python module
  path still follow the package name.
- `include` limits the CodeSystems, StructureDefinitions and NamingSystems that get constants to
  those with one of these canonical URLs, using the scan filter described below.
- `naming` is `"id"` (the default) or `"name"`: where each CodeSystem's, profile's, extension's
  and NamingSystem's constant name comes from. FHIR intends `name` to be usable as an identifier
  by code generators (invariant `cnl-0`), so it often reads better: `IdentifierType` instead of
  `V20203` for `v2-0203`. A resource without a `name` falls back to its `id`. The default stays
  `"id"` because switching changes many existing names, e.g. 47 of the 69 profiles in MII ICU 2026.0.2. The
  scanners take the same choice as a parameter (`ResourceNaming` in Java and C#, `naming=` in
  Python).

Generation fails on an unknown option key or `naming` value, on options for a package that isn't a
dependency, and on an `include` URL that matches no resource (e.g. after an upstream rename),
rather than silently generating the whole package. Independently of the options, a scan also fails
if two resources of the same kind get the same constant name, which `naming: "name"` makes more
likely: `hl7.terminology.r4` 7.5.0 has 25 such pairs, e.g. `Confidentiality` for both `v2-0907` and
`v3-Confidentiality`.

### Generating only some of a package's resources

`IgPackageScanner#scan` takes an optional filter on the package's resources, for packages where
you only need a few of them. The main case is a large terminology package such as
`hl7.terminology.r4`, which has around 900 CodeSystems:

```java
Set<String> wanted = Set.of(
    "http://terminology.hl7.org/CodeSystem/v2-0203",
    "http://terminology.hl7.org/CodeSystem/medicationrequest-category");
IgPackageScanner scanner = new IgPackageScanner(new ObjectMapper());
IgPackageModel model = scanner.scan(
    scanner.resolvePackageContentDir(fhirPackagesDir, "hl7.terminology.r4", "7.5.0"),
    "hl7.terminology.r4",
    "7.5.0",
    resource -> "CodeSystem".equals(resource.resourceType()) && wanted.contains(resource.url()));
JavaConstantsGenerator.writeTo(model, "org.hl7.terminology", "Terminology", outputDir);
```

The filter decides which CodeSystems, StructureDefinitions and NamingSystems get constants.
NamingSystems have no `url`, so check `resourceType()` before `url()` as above:
`Set.of(...).contains(null)` throws.
ValueSets never get constants, so the filter doesn't apply to them: all of them are still used to
resolve extension bindings. An extension bound to a CodeSystem that the filter rejects gets the
generic `CodeableConcept`/`Coding` parameter, since that CodeSystem has no enum.

The C# and Python scanners take the same filter:

```csharp
scanner.Scan(dir, "hl7.terminology.r4", "7.5.0",
    r => r.ResourceType == "CodeSystem" && wanted.Contains(r.Url!));
```

```python
scan(directory, "hl7.terminology.r4", "7.5.0",
     lambda r: r.get("resourceType") == "CodeSystem" and r.get("url") in wanted)
```

The Python filter receives each resource's raw JSON `dict`.

### As a manually-invoked Gradle task

This module wires up `generateSampleIgConstants` (see `build.gradle`) as an example. Consumers
should add an equivalent `JavaExec` task in their own build, pointing `outputDir` at a **checked-in
source root**, and treat it as a "generate, review, commit" dev tool rather than a build-graph
participant:

- Don't write a custom `Task` type with `@OutputDirectory` pointing at that checked-in directory —
  Gradle's task validation will (correctly) flag an undeclared implicit dependency with
  `compileJava`, since the generated sources are meant to be committed, not regenerated on every
  build. Use `@Internal` instead if you do write a custom task.
- Mark the task `notCompatibleWithConfigurationCache(...)`: it reads from outside the project
  (`~/.fhir/packages`, `user.home`).
- If your build uses Spotless (or another formatter) with a project-wide `target`/`targetExclude`,
  make sure it doesn't recursively reformat the generated package.

## Diffing two IG package versions

Comparing two versions of a FHIR package can surface real upstream changes that are easy to miss
in a hand-maintained config file — renamed resource ids, or a package that quietly never made it
into the dependency manifest at all, despite being used. `IgDiff` reports, per category
(CodeSystems/Profiles/Extensions), what was added, removed, or — heuristically — renamed:

```java
IgPackageScanner scanner = new IgPackageScanner(new ObjectMapper());
IgPackageModel oldModel = scanner.scan(
    scanner.resolvePackageContentDir(fhirPackagesDir, packageName, "2025.0.0"), packageName, "2025.0.0");
IgPackageModel newModel = scanner.scan(
    scanner.resolvePackageContentDir(fhirPackagesDir, packageName, "2026.0.0"), packageName, "2026.0.0");

List<CategoryDiff> diffs = IgDiff.diff(oldModel, newModel);
```

Or from the command line: `IgDiffMain <fhirPackagesDir> <packageName> <oldVersion> <newVersion>`.

The rename heuristic flags an added/removed pair in the same category as a likely rename when one
constant's normalized id is fully contained in the other's (e.g. `VITALSTATUS` →
`MII_PR_PERSON_VITALSTATUS`, a real rename seen between MII kernel dataset versions). It's
best-effort: an IG author is free to rename an id beyond what containment can detect, in which case
it will surface as a plain add + remove instead.

## Known consumer-side gotcha: versioned Profile constants

`Profiles` constants bake in `|<version>` (FHIR's canonical-with-version convention used in
`meta.profile`). If you snapshot/golden-file test serialized FHIR JSON, you'll see spurious diffs
on every IG version bump. This is intentional — don't strip the version in the generator — instead
normalize/strip it in your test comparisons, e.g. a regex scrubber over `\|\d.*"` in your
golden-file approver.
