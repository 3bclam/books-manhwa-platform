#!/usr/bin/env python3
"""Independent verifier for the Books & Manhwa Official Extension Repository.

Checks:
1. RFC 8785 JCS canonicalization vectors (cross-language parity with Kotlin JsonCanonicalizer)
2. Draft 2020-12 JSON Schema conformance for repository.json and every inner extension.json
3. Ed25519 public key pinning against official-repository/keys/official-public-key.json
4. Valid Ed25519 manifest signature (RFC 8785 JCS without 'signature' field)
5. For every extension: HTTPS URL, exact sizeBytes, exact SHA-256, valid bundle Ed25519 signature,
   zip-slip / symlink / duplicate checks, inner extension.json parity, entrypoint presence, no wildcards
6. Negative tamper tests (modified manifest, modified bundle, wrong key)
7. Optional --live-url <manifest_url> verification against the real published HTTPS host
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import io
import json
import sys
import urllib.request
import zipfile
from pathlib import Path
from typing import Any

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
from jsonschema import Draft202012Validator, FormatChecker

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_and_sign import jcs_bytes, jcs_canonicalize, load_strict_json  # noqa: E402


def verify_ed25519(payload: bytes, sig_b64: str, pub_b64: str) -> bool:
    try:
        pub = base64.b64decode(pub_b64.strip(), validate=True)
        sig = base64.b64decode(sig_b64.strip(), validate=True)
        if len(pub) != 32 or len(sig) != 64:
            return False
        Ed25519PublicKey.from_public_bytes(pub).verify(sig, payload)
        return True
    except (ValueError, InvalidSignature):
        return False


def test_rfc8785_vectors() -> None:
    num_in = {"numbers": [333333333.33333329, 1e30, 4.50, 2e-3, 1e-27]}
    assert jcs_canonicalize(num_in) == '{"numbers":[333333333.33333329,1e+30,4.5,0.002,1e-27]}', jcs_canonicalize(num_in)

    key_in = {"\r": 1, "\u20ac": 2, "1": 3, "\u0080": 4, "\u00f6": 5, "\U0001f600": 6, "\ufb33": 7}
    expected_keys = '{"\\r":1,"1":3,"\u0080":4,"\u00f6":5,"\u20ac":2,"\U0001f600":6,"\ufb33":7}'
    actual_keys = jcs_canonicalize(key_in)
    assert actual_keys == expected_keys, f"{actual_keys!r} != {expected_keys!r}"

    ar_in = {"z": 1, "a": {"b": True, "a": "مرحبا\n\"world\""}, "n": None, "arr": [2.0, 0.0, -0.0, 1e2]}
    expected_ar = '{"a":{"a":"مرحبا\\n\\"world\\"","b":true},"arr":[2,0,0,100],"n":null,"z":1}'
    assert jcs_canonicalize(ar_in) == expected_ar, jcs_canonicalize(ar_in)
    print("PASS: RFC 8785 JCS vectors (numbers, UTF-16 key sort, Arabic Unicode)")


def verify_bundle_zip(bundle_bytes: bytes, entry: dict[str, Any], ext_validator: Draft202012Validator) -> None:
    seen_lower: set[str] = set()
    with zipfile.ZipFile(io.BytesIO(bundle_bytes), "r") as zf:
        infos = zf.infolist()
        assert 1 <= len(infos) <= 128, f"Unexpected entry count: {len(infos)}"
        total_uncompressed = 0
        files: dict[str, bytes] = {}
        for info in infos:
            name = info.filename
            assert "\\" not in name and not name.startswith("/") and ".." not in name.split("/"), f"Path traversal entry: {name}"
            mode = (info.external_attr >> 16) & 0o170000
            assert mode != 0o120000, f"Symlink forbidden: {name}"
            assert name.lower() not in seen_lower, f"Duplicate entry: {name}"
            seen_lower.add(name.lower())
            data = zf.read(info)
            total_uncompressed += len(data)
            assert total_uncompressed <= 32 * 1024 * 1024, "Uncompressed bundle cap exceeded"
            files[name] = data

    assert "extension.json" in files, "Missing extension.json in bundle"
    ext_manifest = json.loads(files["extension.json"].decode("utf-8"))
    errs = list(ext_validator.iter_errors(ext_manifest))
    assert not errs, f"Invalid extension.json in {entry['id']}: {[e.message for e in errs]}"
    assert ext_manifest["id"] == entry["id"], "id mismatch"
    assert ext_manifest["versionCode"] == entry["versionCode"], "versionCode mismatch"
    assert ext_manifest["runtimeType"] == entry["runtimeType"], "runtimeType mismatch"
    assert ext_manifest["permissions"] == entry["permissions"], "permissions mismatch"
    assert ext_manifest["entrypoint"] in files, f"Missing entrypoint {ext_manifest['entrypoint']}"
    for dom in ext_manifest["permissions"]["networkDomains"]:
        assert dom not in ("*", "*.*"), f"Wildcard domain forbidden: {dom}"


def verify_repository(
    manifest_data: dict[str, Any],
    pinned_pub_b64: str,
    repo_root: Path,
    bundle_loader,
) -> None:
    repo_schema = load_strict_json(repo_root / "official-repository" / "schemas" / "repository-manifest.schema.json")
    ext_schema = load_strict_json(repo_root / "official-repository" / "schemas" / "extension-manifest.schema.json")
    repo_validator = Draft202012Validator(repo_schema, format_checker=FormatChecker())
    ext_validator = Draft202012Validator(ext_schema, format_checker=FormatChecker())

    repo_errors = list(repo_validator.iter_errors(manifest_data))
    assert not repo_errors, f"repository.json schema errors: {[e.message for e in repo_errors]}"
    assert manifest_data["signing"]["publicKeyBase64"] == pinned_pub_b64, "Signing public key does NOT match pinned official key!"
    assert manifest_data["signature"]["keyId"] == manifest_data["signing"]["keyId"], "keyId mismatch"

    unsigned = {k: v for k, v in manifest_data.items() if k != "signature"}
    canonical = jcs_bytes(unsigned)
    sig_b64 = manifest_data["signature"]["sigBase64"]
    assert verify_ed25519(canonical, sig_b64, pinned_pub_b64), "Manifest Ed25519 signature verification FAILED!"

    # Negative tamper checks (must reject)
    tampered = dict(unsigned)
    tampered["name"] = unsigned["name"] + " TAMPERED"
    assert not verify_ed25519(jcs_bytes(tampered), sig_b64, pinned_pub_b64), "Tampered manifest unexpectedly verified!"
    wrong_key_b64 = base64.b64encode(bytes([0] * 31 + [1])).decode("ascii")
    assert not verify_ed25519(canonical, sig_b64, wrong_key_b64), "Wrong key unexpectedly verified!"
    print("PASS: Manifest schema, pinned Ed25519 signature, and negative tamper checks")

    for entry in manifest_data["extensions"]:
        pkg_url = entry["packageUrl"]
        assert pkg_url.startswith("https://"), f"Non-HTTPS packageUrl: {pkg_url}"
        bundle_bytes = bundle_loader(entry)
        assert len(bundle_bytes) == entry["sizeBytes"], f"Size mismatch for {entry['id']}: {len(bundle_bytes)} != {entry['sizeBytes']}"
        actual_sha = hashlib.sha256(bundle_bytes).hexdigest()
        assert actual_sha == entry["sha256"], f"SHA-256 mismatch for {entry['id']}: {actual_sha} != {entry['sha256']}"
        assert verify_ed25519(bundle_bytes, entry["bundleSignatureBase64"], pinned_pub_b64), (
            f"Bundle signature verification FAILED for {entry['id']}"
        )
        # Negative tampered-bundle test
        bad_bundle = bytearray(bundle_bytes)
        bad_bundle[-1] ^= 0xFF
        assert not verify_ed25519(bytes(bad_bundle), entry["bundleSignatureBase64"], pinned_pub_b64), (
            f"Tampered bundle unexpectedly verified for {entry['id']}"
        )
        verify_bundle_zip(bundle_bytes, entry, ext_validator)
        print(f"PASS: Bundle {entry['id']} v{entry['versionName']} (size={len(bundle_bytes)}, sha256={actual_sha[:12]}...)")


def http_get_bytes(url: str) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "BooksManhwaPlatform-Verifier/1.0"})
    with urllib.request.urlopen(req, timeout=20) as resp:
        assert resp.status == 200, f"HTTP {resp.status} for {url}"
        return resp.read()


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dist-dir", type=Path, help="Local built official-repo dist dir")
    parser.add_argument("--live-url", type=str, help="Published HTTPS repository.json URL")
    args = parser.parse_args()

    repo_root = Path(__file__).resolve().parents[2]
    pub_info = load_strict_json(repo_root / "official-repository" / "keys" / "official-public-key.json")
    pinned_pub_b64 = pub_info["publicKeyBase64"]

    test_rfc8785_vectors()

    if args.dist_dir:
        v1 = args.dist_dir.resolve() / "official" / "v1"
        manifest = load_strict_json(v1 / "repository.json")
        health = load_strict_json(v1 / "health.json")
        assert health.get("status") == "ok", f"Invalid health.json: {health}"
        verify_repository(
            manifest,
            pinned_pub_b64,
            repo_root,
            lambda e: (v1 / "bundles" / e["packageUrl"].rsplit("/", 1)[-1]).read_bytes(),
        )
        print("PASS: Local dist directory verified 100%")

    if args.live_url:
        assert args.live_url.startswith("https://"), "Live URL must use HTTPS"
        manifest_raw = http_get_bytes(args.live_url).decode("utf-8")
        manifest = json.loads(manifest_raw)
        health_url = manifest.get("healthEndpoint")
        assert health_url and health_url.startswith("https://"), "Missing HTTPS healthEndpoint"
        health = json.loads(http_get_bytes(health_url).decode("utf-8"))
        assert health.get("status") == "ok", f"Health endpoint unhealthy: {health}"
        print(f"PASS: Live health endpoint OK ({health_url})")
        verify_repository(manifest, pinned_pub_b64, repo_root, lambda e: http_get_bytes(e["packageUrl"]))
        print(f"PASS: Live HTTPS repository verified 100% ({args.live_url})")

    if not args.dist_dir and not args.live_url:
        parser.error("Specify --dist-dir and/or --live-url")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
