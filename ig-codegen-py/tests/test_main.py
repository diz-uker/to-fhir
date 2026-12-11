"""Tests for the manifest's igCodegen per-package options, against a synthetic package."""

from __future__ import annotations

import json
import re
from pathlib import Path

import pytest

from ig_codegen.__main__ import generate

PACKAGE = "org.example.terminology.r4"
WANTED_CS = "https://example.org/CodeSystem/wanted"


def _manifest(tmp_path: Path, ig_codegen: dict | None = None) -> Path:
    package_dir = tmp_path / "node_modules" / PACKAGE
    package_dir.mkdir(parents=True)
    for rid, url in [
        ("wanted", WANTED_CS),
        ("unwanted", "https://example.org/CodeSystem/unwanted"),
    ]:
        resource = {"resourceType": "CodeSystem", "id": rid, "url": url, "content": "not-present"}
        if rid == "wanted":
            resource["name"] = "WantedSystem"
        (package_dir / f"CodeSystem-{rid}.json").write_text(json.dumps(resource), encoding="utf-8")
    manifest: dict = {"name": "example", "version": "0.1.0", "dependencies": {PACKAGE: "1.0.0"}}
    if ig_codegen is not None:
        manifest["igCodegen"] = ig_codegen
    package_json = tmp_path / "package.json"
    package_json.write_text(json.dumps(manifest), encoding="utf-8")
    return package_json


def _generate(tmp_path: Path, package_json: Path) -> list[Path]:
    return generate(package_json, tmp_path / "node_modules", tmp_path / "out")


class TestIgCodegenOptions:
    def test_include_and_class_name_limit_and_rename_the_generated_class(
        self, tmp_path: Path
    ) -> None:
        package_json = _manifest(
            tmp_path, {PACKAGE: {"className": "Terminology", "include": [WANTED_CS]}}
        )

        generated = _generate(tmp_path, package_json)

        expected = tmp_path / "out" / "org" / "example" / "terminology" / "r4" / "r4.py"
        assert generated == [expected]
        source = expected.read_text(encoding="utf-8")
        assert "class Terminology:" in source
        assert "WANTED" in source
        assert "UNWANTED" not in source

    def test_without_options_generates_everything_under_the_default_class_name(
        self, tmp_path: Path
    ) -> None:
        generated = _generate(tmp_path, _manifest(tmp_path))

        source = generated[0].read_text(encoding="utf-8")
        assert "class R4:" in source
        assert "UNWANTED" in source

    def test_rejects_include_urls_that_match_no_resource(self, tmp_path: Path) -> None:
        renamed = "https://example.org/CodeSystem/renamed"
        package_json = _manifest(tmp_path, {PACKAGE: {"include": [WANTED_CS, renamed]}})

        with pytest.raises(ValueError, match=re.escape(renamed)):
            _generate(tmp_path, package_json)

    def test_rejects_options_for_packages_that_are_not_dependencies(self, tmp_path: Path) -> None:
        package_json = _manifest(tmp_path, {"org.example.typo": {}})

        with pytest.raises(ValueError, match=re.escape("org.example.typo")):
            _generate(tmp_path, package_json)

    def test_rejects_unknown_option_keys(self, tmp_path: Path) -> None:
        package_json = _manifest(tmp_path, {PACKAGE: {"inclde": [WANTED_CS]}})

        with pytest.raises(ValueError, match="inclde"):
            _generate(tmp_path, package_json)

    def test_naming_name_takes_constant_names_from_the_name_and_falls_back_to_the_id(
        self, tmp_path: Path
    ) -> None:
        package_json = _manifest(tmp_path, {PACKAGE: {"naming": "name"}})

        source = _generate(tmp_path, package_json)[0].read_text(encoding="utf-8")

        assert "WANTED_SYSTEM = " in source
        # The "unwanted" fixture has no name.
        assert "UNWANTED = " in source

    def test_naming_id_is_the_default(self, tmp_path: Path) -> None:
        source = _generate(tmp_path, _manifest(tmp_path))[0].read_text(encoding="utf-8")

        assert "WANTED = " in source
        assert "WANTED_SYSTEM" not in source

    def test_rejects_two_resources_with_the_same_name(self, tmp_path: Path) -> None:
        package_json = _manifest(tmp_path, {PACKAGE: {"naming": "name"}})
        duplicate = {
            "resourceType": "CodeSystem",
            "id": "duplicate",
            "name": "WantedSystem",
            "url": "https://example.org/CodeSystem/duplicate",
            "content": "not-present",
        }
        (tmp_path / "node_modules" / PACKAGE / "CodeSystem-duplicate.json").write_text(
            json.dumps(duplicate), encoding="utf-8"
        )

        with pytest.raises(ValueError, match="WANTED_SYSTEM"):
            _generate(tmp_path, package_json)

    def test_rejects_unknown_naming_values(self, tmp_path: Path) -> None:
        package_json = _manifest(tmp_path, {PACKAGE: {"naming": "title"}})

        with pytest.raises(ValueError, match="title"):
            _generate(tmp_path, package_json)
