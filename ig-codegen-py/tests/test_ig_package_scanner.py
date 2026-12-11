"""Tests for ig_package_scanner's resource filter, against synthetic fixtures."""

from __future__ import annotations

import json
from pathlib import Path

import pytest

from ig_codegen.ig_package_model import ConceptConstant, ExtensionValueType
from ig_codegen.ig_package_scanner import scan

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
