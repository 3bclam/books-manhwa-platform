#!/usr/bin/env python3
"""Deterministic builder and Ed25519 signer for Books & Manhwa Official Repository.

Strictly enforces:
- Draft 2020-12 JSON Schema validation for every extension.json and repository.json
- Deterministic .bmext ZIP archive creation (sorted entries, fixed DOS timestamp)
- RFC 8785 (JCS) canonicalization matching Kotlin JsonCanonicalizer byte-for-byte
- Ed25519 signing using raw 32-byte seed Base64 from OFFICIAL_REPO_ED25519_PRIVATE_KEY
- Zero private-key logging or repo writes
"""

from __future__ import annotations

import base64
import hashlib
import io
import json
import math
import os
import sys
import zipfile
from datetime import datetime, timezone
from decimal import Decimal
from pathlib import Path
from typing import Any

from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
from cryptography.hazmat.primitives.serialization import Encoding, PublicFormat
from jsonschema import Draft202012Validator, FormatChecker

FIXED_ZIP_DATE = (2027, 1, 1, 0, 0, 0)
MAX_BUNDLE_BYTES = 10_485_760


def _utf16_key(s: str) -> bytes:
    """RFC 8785 Section 3.2.3 sorts object keys by UTF-16 code units."""
    return s.encode("utf-16-be")


def _format_jcs_number(val: int | float) -> str:
    if isinstance(val, bool):
        raise ValueError("Boolean passed to number formatter")
    if isinstance(val, int):
        d = Decimal(val)
    else:
        if not math.isfinite(val):
            raise ValueError(f"Non-finite JSON number rejected: {val}")
        if val == 0.0:
            return "0"
        d = Decimal(repr(val))
    if d == 0:
        return "0"
    stripped = d.normalize()
    sign, digits, exponent = stripped.as_tuple()
    exp = len(digits) + exponent - 1
    if -6 <= exp <= 20:
        return format(stripped, "f")
    digit_str = "".join(str(x) for x in digits)
    mantissa = digit_str[0] + (("." + digit_str[1:]) if len(digit_str) > 1 else "")
    prefix = "-" if sign else ""
    exp_sign = "+" if exp >= 0 else ""
    return f"{prefix}{mantissa}e{exp_sign}{exp}"


def _escape_jcs_string(s: str) -> str:
    out = ['"']
    for ch in s:
        code = ord(ch)
        if ch == '"':
            out.append('\\"')
        elif ch == "\\":
            out.append("\\\\")
        elif code == 0x08:
            out.append("\\b")
        elif code == 0x0C:
            out.append("\\f")
        elif code == 0x0A:
            out.append("\\n")
        elif code == 0x0D:
            out.append("\\r")
        elif code == 0x09:
            out.append("\\t")
        elif code < 0x20:
            out.append(f"\\u{code:04x}")
        else:
            out.append(ch)
    out.append('"')
    return "".join(out)


def jcs_canonicalize(value: Any) -> str:
    if value is None:
        return "null"
    if isinstance(value, bool):
        return "true" if value else "false"
    if isinstance(value, (int, float)):
        return _format_jcs_number(value)
    if isinstance(value, str):
        return _escape_jcs_string(value)
    if isinstance(value, list):
        return "[" + ",".join(jcs_canonicalize(item) for item in value) + "]"
    if isinstance(value, dict):
        items = sorted(value.items(), key=lambda kv: _utf16_key(kv[0]))
        return "{" + ",".join(f"{_escape_jcs_string(k)}:{jcs_canonicalize(v)}" for k, v in items) + "}"
    raise TypeError(f"Unsupported JSON type: {type(value)}")


def jcs_bytes(value: Any) -> bytes:
    return jcs_canonicalize(value).encode("utf-8")


def reject_duplicate_keys(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
    obj: dict[str, Any] = {}
    for k, v in pairs:
        if k in obj:
            raise ValueError(f"Duplicate JSON key: {k}")
        obj[k] = v
    return obj


def load_strict_json(path: Path) -> Any:
    raw = path.read_text(encoding="utf-8")
    return json.loads(
        raw,
        object_pairs_hook=reject_duplicate_keys,
        parse_constant=lambda c: (_ for _ in ()).throw(ValueError(f"Non-finite constant: {c}")),
    )


def load_private_key() -> Ed25519PrivateKey:
    b64 = os.environ.get("OFFICIAL_REPO_ED25519_PRIVATE_KEY", "").strip()
    if not b64:
        raise RuntimeError("Missing OFFICIAL_REPO_ED25519_PRIVATE_KEY environment variable")
    raw = base64.b64decode(b64, validate=True)
    if len(raw) != 32:
        raise RuntimeError(f"Expected 32-byte raw Ed25519 seed, got {len(raw)} bytes")
    return Ed25519PrivateKey.from_private_bytes(raw)


def build_deterministic_bmext(ext_dir: Path, manifest: dict[str, Any]) -> bytes:
    entrypoint = manifest["entrypoint"]
    if ".." in entrypoint.split("/") or entrypoint.startswith("/") or "\\" in entrypoint:
        raise ValueError(f"Unsafe entrypoint path: {entrypoint}")
    if not (ext_dir / entrypoint).is_file():
        raise FileNotFoundError(f"Missing declared entrypoint '{entrypoint}' in {ext_dir}")

    buf = io.BytesIO()
    files = sorted(
        (p for p in ext_dir.rglob("*") if p.is_file() and not p.is_symlink()),
        key=lambda p: p.relative_to(ext_dir).as_posix(),
    )
    if not files:
        raise ValueError(f"Extension directory is empty: {ext_dir}")

    with zipfile.ZipFile(buf, mode="w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for file_path in files:
            arcname = file_path.relative_to(ext_dir).as_posix()
            if arcname.startswith("/") or ".." in arcname.split("/") or "\\" in arcname:
                raise ValueError(f"Unsafe archive entry path: {arcname}")
            info = zipfile.ZipInfo(filename=arcname, date_time=FIXED_ZIP_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16  # regular file (no symlink/exec bits)
            zf.writestr(info, file_path.read_bytes())

    data = buf.getvalue()
    if not (1 <= len(data) <= MAX_BUNDLE_BYTES):
        raise ValueError(f"Bundle size {len(data)} exceeds limit {MAX_BUNDLE_BYTES}")
    return data


def main() -> int:
    repo_root = Path(__file__).resolve().parents[2]
    out_dir = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else (repo_root / "build" / "official-repo-dist")
    v1_dir = out_dir / "official" / "v1"
    bundles_dir = v1_dir / "bundles"
    bundles_dir.mkdir(parents=True, exist_ok=True)

    config = load_strict_json(repo_root / "official-repository" / "repository-config.json")
    pub_info = load_strict_json(repo_root / config["publicKeyPath"])
    repo_schema = load_strict_json(repo_root / "official-repository" / "schemas" / "repository-manifest.schema.json")
    ext_schema = load_strict_json(repo_root / "official-repository" / "schemas" / "extension-manifest.schema.json")

    repo_validator = Draft202012Validator(repo_schema, format_checker=FormatChecker())
    ext_validator = Draft202012Validator(ext_schema, format_checker=FormatChecker())

    priv_key = load_private_key()
    derived_pub_raw = priv_key.public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)
    derived_pub_b64 = base64.b64encode(derived_pub_raw).decode("ascii")
    derived_fp = "sha256:" + hashlib.sha256(derived_pub_raw).hexdigest()

    if derived_pub_b64 != pub_info["publicKeyBase64"]:
        raise RuntimeError(
            "Private key in OFFICIAL_REPO_ED25519_PRIVATE_KEY does NOT match committed public key "
            f"(expected {pub_info['fingerprintSha256']}, got {derived_fp})"
        )

    ext_root = repo_root / "official-repository" / "extensions"
    ext_dirs = sorted(p for p in ext_root.iterdir() if p.is_dir())
    if not ext_dirs:
        raise RuntimeError("No extensions found under official-repository/extensions/")

    entries: list[dict[str, Any]] = []
    seen_ids: set[str] = set()
    base_url = config["baseUrl"].rstrip("/") + "/"

    for ext_dir in ext_dirs:
        manifest_path = ext_dir / "extension.json"
        if not manifest_path.is_file():
            raise FileNotFoundError(f"Missing extension.json in {ext_dir}")
        ext_manifest = load_strict_json(manifest_path)
        ext_errors = sorted(ext_validator.iter_errors(ext_manifest), key=lambda e: list(e.path))
        if ext_errors:
            msgs = "; ".join(f"{list(e.path)}: {e.message}" for e in ext_errors)
            raise ValueError(f"Invalid {manifest_path}: {msgs}")

        ext_id = ext_manifest["id"]
        if ext_id in seen_ids:
            raise ValueError(f"Duplicate extension id: {ext_id}")
        seen_ids.add(ext_id)

        # Ensure declarative pipeline JSON parses cleanly.
        if ext_manifest["runtimeType"] == "DECLARATIVE_PIPELINE":
            pipeline = load_strict_json(ext_dir / ext_manifest["entrypoint"])
            if not isinstance(pipeline, dict) or "mode" not in pipeline or "searchUrlTemplate" not in pipeline:
                raise ValueError(f"Invalid declarative pipeline.json in {ext_dir}")
            if not str(pipeline["searchUrlTemplate"]).startswith("https://"):
                raise ValueError(f"Pipeline searchUrlTemplate must be HTTPS in {ext_dir}")

        bundle_bytes = build_deterministic_bmext(ext_dir, ext_manifest)
        bundle_filename = f"{ext_id}-{ext_manifest['versionName']}.bmext"
        (bundles_dir / bundle_filename).write_bytes(bundle_bytes)

        sha256_hex = hashlib.sha256(bundle_bytes).hexdigest()
        bundle_sig_b64 = base64.b64encode(priv_key.sign(bundle_bytes)).decode("ascii")

        entry: dict[str, Any] = {
            "id": ext_id,
            "name": ext_manifest["name"],
            "versionName": ext_manifest["versionName"],
            "versionCode": ext_manifest["versionCode"],
            "apiVersion": ext_manifest["apiVersion"],
            "runtimeType": ext_manifest["runtimeType"],
            "contentKinds": ext_manifest["contentKinds"],
            "languages": ext_manifest["languages"],
            "nsfw": False,
            "deprecated": False,
            "packageUrl": f"{base_url}bundles/{bundle_filename}",
            "sha256": sha256_hex,
            "sizeBytes": len(bundle_bytes),
            "permissions": ext_manifest["permissions"],
            "bundleSignatureBase64": bundle_sig_b64,
        }
        if "description" in ext_manifest:
            entry["summary"] = ext_manifest["description"][:240]
        if "minAppVersionCode" in ext_manifest:
            entry["minAppVersionCode"] = ext_manifest["minAppVersionCode"]
        if "maxAppVersionCode" in ext_manifest:
            entry["maxAppVersionCode"] = ext_manifest["maxAppVersionCode"]

        entries.append(entry)
        print(f"BUILT {bundle_filename} size={len(bundle_bytes)} sha256={sha256_hex}")

    entries.sort(key=lambda e: e["id"])
    generated_at = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    unsigned_manifest: dict[str, Any] = {
        "schemaVersion": config["schemaVersion"],
        "repositoryId": config["repositoryId"],
        "name": config["name"],
        "description": config["description"],
        "publisher": config["publisher"],
        "baseUrl": base_url,
        "healthEndpoint": config["healthEndpoint"],
        "signing": {
            "algorithm": "Ed25519",
            "keyId": pub_info["keyId"],
            "publicKeyBase64": pub_info["publicKeyBase64"],
        },
        "generatedAt": generated_at,
        "minAppVersionCode": config["minAppVersionCode"],
        "extensions": entries,
    }

    canonical_bytes = jcs_bytes(unsigned_manifest)
    manifest_sig_b64 = base64.b64encode(priv_key.sign(canonical_bytes)).decode("ascii")

    signed_manifest = dict(unsigned_manifest)
    signed_manifest["signature"] = {
        "algorithm": "Ed25519",
        "keyId": pub_info["keyId"],
        "canonicalization": "RFC8785-JCS",
        "sigBase64": manifest_sig_b64,
    }

    repo_errors = sorted(repo_validator.iter_errors(signed_manifest), key=lambda e: list(e.path))
    if repo_errors:
        msgs = "; ".join(f"{list(e.path)}: {e.message}" for e in repo_errors)
        raise ValueError(f"Generated repository.json failed schema validation: {msgs}")

    (v1_dir / "repository.json").write_text(
        json.dumps(signed_manifest, indent=2, ensure_ascii=False) + "\n",
        encoding="utf-8",
    )

    health_doc = {
        "status": "ok",
        "repositoryId": config["repositoryId"],
        "keyId": pub_info["keyId"],
        "keyFingerprintSha256": derived_fp,
        "extensionCount": len(entries),
        "generatedAt": generated_at,
    }
    (v1_dir / "health.json").write_text(
        json.dumps(health_doc, indent=2, ensure_ascii=False) + "\n",
        encoding="utf-8",
    )
    # Helpful landing page pointing to manifest & docs (no fake stats)
    (out_dir / "index.html").write_text(
        "<!doctype html><html lang='en'><meta charset='utf-8'>"
        "<title>Books &amp; Manhwa Official Extension Repository</title>"
        "<body style='font-family:system-ui;max-width:680px;margin:48px auto;padding:0 16px;line-height:1.6'>"
        "<h1>Books &amp; Manhwa Official Extension Repository</h1>"
        "<p>Add this manifest URL in the Android app under <strong>Settings &rarr; Repositories</strong>:</p>"
        f"<pre>{base_url}repository.json</pre>"
        f"<p>Health endpoint: <a href='{base_url}health.json'>{base_url}health.json</a></p>"
        f"<p>Pinned Ed25519 Key ID: <code>{pub_info['keyId']}</code><br>"
        f"Fingerprint: <code>{derived_fp}</code></p>"
        f"<p>Published extensions: {len(entries)}</p>"
        "</body></html>\n",
        encoding="utf-8",
    )
    (out_dir / ".nojekyll").write_text("", encoding="utf-8")

    print(f"SIGNED repository.json ({len(entries)} extensions) key={pub_info['keyId']} fp={derived_fp}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
