import argparse
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

CERTIFICATE_DIGEST = re.compile(r"^(?!Source Stamp).*certificate SHA-256 digest: ([0-9a-f]{64})$", re.MULTILINE)
DEBUG_CERTIFICATE = re.compile(r"^(?!Source Stamp).*certificate DN: .*CN=Android Debug\b", re.MULTILINE)
BUNDLE_DIGEST = re.compile(r"^\s*SHA256: ([0-9A-F]{2}(?::[0-9A-F]{2}){31})$", re.MULTILINE)
BUNDLE_DEBUG_CERTIFICATE = re.compile(r"^Owner: .*CN=Android Debug\b", re.MULTILINE)
FORBIDDEN_PROVIDER = "com.google.mlkit.common.internal.MlKitInitProvider"


def fail(message):
    sys.exit(f"::error::{message}")


def build_tool(name):
    sdk = os.environ.get("ANDROID_HOME")
    if not sdk:
        fail("ANDROID_HOME is not set")
    versions = [path for path in Path(sdk, "build-tools").glob("*") if re.fullmatch(r"\d+(\.\d+)*", path.name)]
    if not versions:
        fail(f"no build tools under {sdk}")
    newest = max(versions, key=lambda path: [int(part) for part in path.name.split(".")])
    tool = shutil.which(name, path=str(newest))
    if not tool:
        fail(f"no {name} in {newest}")
    return tool


def run_tool(tool, *args):
    result = subprocess.run([tool, *args], capture_output=True, text=True, encoding="utf-8", errors="replace")
    if result.returncode != 0:
        name = Path(tool).stem
        fail(f"{name} failed with exit code {result.returncode}:\n{result.stdout}{result.stderr}")
    return result.stdout


def run_build_tool(name, *args):
    return run_tool(build_tool(name), *args)


def run_keytool(*args):
    tool = shutil.which("keytool")
    if not tool:
        fail("no keytool on the PATH")
    # The parsed labels are translated in other locales.
    return run_tool(tool, "-J-Duser.language=en", *args)


def check_signer(path, debug_signed, digests, expected):
    if debug_signed:
        fail(f"{path} is signed with the debug certificate")
    if digests != {expected.lower()}:
        fail(f"{path} has certificate SHA-256 {', '.join(sorted(digests)) or 'none'}, expected {expected.lower()}")
    print(f"{path}: signed with the expected certificate")


def check_certificate(apk, expected):
    output = run_build_tool("apksigner", "verify", "--print-certs", apk)
    check_signer(apk, DEBUG_CERTIFICATE.search(output), set(CERTIFICATE_DIGEST.findall(output)), expected)


def check_bundle_certificate(bundle, expected):
    # A bundle carries a JAR signature, which apksigner does not read. keytool exits 0 for an unsigned file.
    output = run_keytool("-printcert", "-jarfile", bundle)
    digests = {digest.replace(":", "").lower() for digest in BUNDLE_DIGEST.findall(output)}
    check_signer(bundle, BUNDLE_DEBUG_CERTIFICATE.search(output), digests, expected)


def check_manifest(apk):
    output = run_build_tool("aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml", apk)
    if "E: application" not in output:
        fail(f"{apk}: aapt2 lists no application element")
    if f'"{FORBIDDEN_PROVIDER}"' in output:
        fail(f"{apk}: the manifest declares {FORBIDDEN_PROVIDER}")
    print(f"{apk}: the manifest declares no {FORBIDDEN_PROVIDER}")


def main(argv=None):
    parser = argparse.ArgumentParser()
    checks = parser.add_subparsers(dest="check", required=True)
    certificate = checks.add_parser("certificate")
    certificate.add_argument("apk")
    certificate.add_argument("sha256")
    bundle = checks.add_parser("bundle-certificate")
    bundle.add_argument("aab")
    bundle.add_argument("sha256")
    manifest = checks.add_parser("manifest")
    manifest.add_argument("apk")
    args = parser.parse_args(argv)
    match args.check:
        case "certificate":
            check_certificate(args.apk, args.sha256)
        case "bundle-certificate":
            check_bundle_certificate(args.aab, args.sha256)
        case "manifest":
            check_manifest(args.apk)


if __name__ == "__main__":
    main()
