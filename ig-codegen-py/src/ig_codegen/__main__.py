"""CLI entry point: generates Python FHIR IG constants from a package.json manifest."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from .ig_package_model import IgPackageModel
from .ig_package_scanner import resolve_package_content_dir, scan
from .name_utils import to_pascal_case
from .python_constants_generator import write_to

_SKIPPED_PACKAGES: frozenset[str] = frozenset({"hl7.fhir.r4.core"})
_OPTION_KEYS: frozenset[str] = frozenset({"className", "include", "naming"})


def main() -> None:
    parser = argparse.ArgumentParser(
        prog="ig-codegen",
        description="Generate Python FHIR IG constants from a package.json manifest.",
    )
    parser.add_argument(
        "package_json",
        type=Path,
        help="Path to the package.json with FHIR IG dependencies.",
    )
    parser.add_argument(
        "fhir_packages_dir",
        type=Path,
        help=(
            "Directory containing the resolved FHIR packages "
            "(Firely Terminal cache or npm node_modules)."
        ),
    )
    parser.add_argument(
        "output_dir",
        type=Path,
        help="Output directory for the generated Python source files.",
    )
    args = parser.parse_args()

    try:
        generated = generate(args.package_json, args.fhir_packages_dir, args.output_dir)
    except (OSError, json.JSONDecodeError) as e:
        print(f"error: could not read {args.package_json}: {e}", file=sys.stderr)
        sys.exit(1)
    except ValueError as e:
        print(f"error: {e}", file=sys.stderr)
        sys.exit(1)
    for path in generated:
        print(f"Generated: {path}")


def generate(package_json: Path, fhir_packages_dir: Path, output_dir: Path) -> list[Path]:
    """Generates one module per non-skipped dependency in ``package_json``.

    The manifest's optional ``igCodegen`` section sets per-package options, e.g. to
    generate a few CodeSystems of a large terminology package under a better class
    name::

        "igCodegen": {
          "hl7.terminology.r4": {
            "className": "Terminology",
            "include": ["http://terminology.hl7.org/CodeSystem/v2-0203"],
            "naming": "name"
          }
        }

    ``className`` replaces the PascalCase last segment of the package name.
    ``include``, if set, limits the CodeSystems, StructureDefinitions and NamingSystems
    that get constants to those with one of these canonical URLs; every URL must match
    a resource in the package. ``naming`` is ``"id"`` (the default) or ``"name"``, see
    :func:`ig_codegen.ig_package_scanner.scan`. Unknown option keys, options for
    packages that aren't dependencies, and unmatched URLs raise ``ValueError``.
    """
    manifest = json.loads(package_json.read_text(encoding="utf-8"))
    dependencies: dict[str, str] = manifest.get("dependencies", {})
    all_options: dict[str, dict] = manifest.get("igCodegen") or {}
    unknown_packages = sorted(set(all_options) - set(dependencies))
    if unknown_packages:
        raise ValueError(
            f"{package_json}: igCodegen options for packages that aren't dependencies:"
            f" {unknown_packages}"
        )
    for package_name, options in all_options.items():
        unknown_keys = sorted(set(options) - _OPTION_KEYS)
        if unknown_keys:
            raise ValueError(f"igCodegen options for {package_name}: unknown keys {unknown_keys}")

    output_dir.mkdir(parents=True, exist_ok=True)
    generated: list[Path] = []
    for package_name, package_version in dependencies.items():
        if package_name in _SKIPPED_PACKAGES:
            continue
        content_dir = resolve_package_content_dir(fhir_packages_dir, package_name, package_version)
        if not content_dir.is_dir():
            print(
                f"warning: package directory not found for {package_name}@{package_version}:"
                f" {content_dir}",
                file=sys.stderr,
            )
            continue

        options = all_options.get(package_name, {})
        model = _scan(
            content_dir,
            package_name,
            package_version,
            options.get("include"),
            options.get("naming", "id"),
        )
        class_name = options.get("className") or to_pascal_case(package_name.split(".")[-1])
        generated.append(write_to(model, class_name, output_dir))
    return generated


def _scan(
    content_dir: Path,
    package_name: str,
    package_version: str,
    include: list[str] | None,
    naming: str,
) -> IgPackageModel:
    if include is None:
        return scan(content_dir, package_name, package_version, naming=naming)
    wanted = set(include)
    found: set[str] = set()

    def accept(resource: dict) -> bool:
        url = resource.get("url")
        if url in wanted:
            found.add(url)
            return True
        return False

    model = scan(content_dir, package_name, package_version, accept, naming)
    missing = sorted(wanted - found)
    if missing:
        raise ValueError(
            f"igCodegen.include for {package_name} lists URLs not in the package: {missing}"
        )
    return model


if __name__ == "__main__":
    main()
