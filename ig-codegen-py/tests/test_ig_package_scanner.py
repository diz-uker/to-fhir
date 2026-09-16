"""Tests for ig_package_scanner: resource reading, classification and the resource filter."""

from __future__ import annotations

import json
import os
import re
from pathlib import Path

import pytest

from ig_codegen.ig_package_model import ConceptConstant, ExtensionValueType
from ig_codegen.ig_package_scanner import resolve_package_content_dir, scan

READ_PACKAGE_NAME = "de.example.onkologie"
READ_PACKAGE_VERSION = "1.0.0"

CODE_SYSTEM = """
{
  "resourceType": "CodeSystem",
  "id": "mii-cs-onko-intention",
  "url": "https://example.org/CodeSystem/mii-cs-onko-intention",
  "version": "1.0.0",
  "content": "complete",
  "concept": [{"code": "K", "display": "kurativ"}]
}
"""


def _package_content_dir(tmp_path: Path) -> Path:
    content_dir = tmp_path / READ_PACKAGE_NAME
    content_dir.mkdir()
    return content_dir


def _scan(tmp_path: Path):
    return scan(
        resolve_package_content_dir(tmp_path, READ_PACKAGE_NAME, READ_PACKAGE_VERSION),
        READ_PACKAGE_NAME,
        READ_PACKAGE_VERSION,
    )


class TestReadResources:
    def test_raises_on_a_malformed_resource_file(self, tmp_path: Path) -> None:
        content_dir = _package_content_dir(tmp_path)
        (content_dir / "CodeSystem-broken.json").write_text("{not json", encoding="utf-8")

        with pytest.raises(ValueError, match=re.escape("CodeSystem-broken.json")):
            _scan(tmp_path)

    @pytest.mark.skipif(
        hasattr(os, "geteuid") and os.geteuid() == 0,
        reason="root bypasses file permissions",
    )
    def test_raises_on_an_unreadable_resource_file(self, tmp_path: Path) -> None:
        content_dir = _package_content_dir(tmp_path)
        unreadable = content_dir / "CodeSystem-unreadable.json"
        unreadable.write_text(CODE_SYSTEM, encoding="utf-8")
        unreadable.chmod(0o000)

        try:
            with pytest.raises(OSError):
                _scan(tmp_path)
        finally:
            unreadable.chmod(0o644)

    def test_ignores_resource_types_it_generates_nothing_from(self, tmp_path: Path) -> None:
        content_dir = _package_content_dir(tmp_path)
        (content_dir / "CodeSystem-mii-cs-onko-intention.json").write_text(
            CODE_SYSTEM, encoding="utf-8"
        )
        # Library.type is a CodeableConcept, where StructureDefinition.type is a plain code.
        (content_dir / "Library-mii-lib-onko-synthesize-tnm.json").write_text(
            """
            {
              "resourceType": "Library",
              "id": "mii-lib-onko-synthesize-tnm",
              "url": "https://example.org/Library/mii-lib-onko-synthesize-tnm",
              "type": {"coding": [{"code": "logic-library"}]}
            }
            """,
            encoding="utf-8",
        )

        model = _scan(tmp_path)

        assert model.code_systems["MII_CS_ONKO_INTENTION"] == (
            "https://example.org/CodeSystem/mii-cs-onko-intention"
        )
        assert model.profiles == {}
        assert model.extensions == {}

    def test_reads_a_naming_system_whose_type_is_a_codeable_concept(self, tmp_path: Path) -> None:
        content_dir = _package_content_dir(tmp_path)
        (content_dir / "NamingSystem-mii-ns-onko-beispiel.json").write_text(
            """
            {
              "resourceType": "NamingSystem",
              "id": "mii-ns-onko-beispiel",
              "kind": "identifier",
              "description": "Beispiel-Namenssystem",
              "type": {"coding": [{"code": "NI"}]},
              "uniqueId": [{"type": "uri", "value": "https://example.org/ns/beispiel"}]
            }
            """,
            encoding="utf-8",
        )

        model = _scan(tmp_path)

        naming_system = model.naming_systems["MII_NS_ONKO_BEISPIEL"]
        assert naming_system.description == "Beispiel-Namenssystem"
        assert naming_system.by_type["uri"] == ["https://example.org/ns/beispiel"]


PACKAGE_NAME = "de.example.terminology"
PACKAGE_VERSION = "1.0.0"
WANTED_CS = "https://example.org/CodeSystem/wanted"
UNWANTED_CS = "https://example.org/CodeSystem/unwanted"
EXTENSION = "https://example.org/StructureDefinition/ex-wanted"

FIXTURES: dict[str, dict] = {
    "CodeSystem-wanted.json": {
        "resourceType": "CodeSystem",
        "id": "wanted",
        "url": WANTED_CS,
        "content": "complete",
        "concept": [{"code": "A", "display": "Alpha"}],
    },
    "CodeSystem-unwanted.json": {
        "resourceType": "CodeSystem",
        "id": "unwanted",
        "url": UNWANTED_CS,
        "content": "complete",
        "concept": [{"code": "B", "display": "Beta"}],
    },
    "ValueSet-wanted.json": {
        "resourceType": "ValueSet",
        "id": "wanted",
        "url": "https://example.org/ValueSet/wanted",
        "compose": {"include": [{"system": WANTED_CS}]},
    },
    "StructureDefinition-ex-wanted.json": {
        "resourceType": "StructureDefinition",
        "id": "ex-wanted",
        "url": EXTENSION,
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
                        "valueSet": "https://example.org/ValueSet/wanted|1.0.0",
                    },
                }
            ]
        },
    },
    # NamingSystem.type is a CodeableConcept object, unlike StructureDefinition.type.
    "NamingSystem-example-id.json": {
        "resourceType": "NamingSystem",
        "id": "example-id",
        "type": {"coding": [{"code": "MR"}]},
        "uniqueId": [{"type": "uri", "value": "https://example.org/identifiers/example-id"}],
    },
}


@pytest.fixture
def package_dir(tmp_path: Path) -> Path:
    for name, resource in FIXTURES.items():
        (tmp_path / name).write_text(json.dumps(resource), encoding="utf-8")
    return tmp_path


class TestScanFilter:
    def test_keeps_only_the_code_systems_the_filter_accepts(self, package_dir: Path) -> None:
        model = scan(
            package_dir, PACKAGE_NAME, PACKAGE_VERSION, lambda r: r.get("url") != UNWANTED_CS
        )

        assert list(model.code_systems) == ["WANTED"]
        assert model.code_system_concepts == {
            "WANTED": [ConceptConstant(constant_name="A", code="A", display="Alpha")]
        }

    def test_still_resolves_bindings_through_value_sets_the_filter_rejects(
        self, package_dir: Path
    ) -> None:
        model = scan(
            package_dir,
            PACKAGE_NAME,
            PACKAGE_VERSION,
            lambda r: r.get("url") in {WANTED_CS, EXTENSION},
        )

        assert model.extension_value_types["EX_WANTED"] == ExtensionValueType.bound_coding(
            "CodeableConcept", WANTED_CS
        )

    def test_applies_to_structure_definitions_and_naming_systems_too(
        self, package_dir: Path
    ) -> None:
        model = scan(
            package_dir,
            PACKAGE_NAME,
            PACKAGE_VERSION,
            lambda r: r.get("resourceType") == "CodeSystem",
        )

        assert list(model.code_systems) == ["UNWANTED", "WANTED"]
        assert model.extensions == {}
        assert model.naming_systems == {}

    def test_scan_without_a_filter_keeps_everything(self, package_dir: Path) -> None:
        model = scan(package_dir, PACKAGE_NAME, PACKAGE_VERSION)

        assert list(model.code_systems) == ["UNWANTED", "WANTED"]
        assert list(model.extensions) == ["EX_WANTED"]
        assert list(model.naming_systems) == ["EXAMPLE_ID"]
