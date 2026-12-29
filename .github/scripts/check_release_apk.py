import argparse
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

CERTIFICATE_DIGEST = re.compile(r"^(?!Source Stamp).*certificate SHA-256 digest: ([0-9a-f]{64})$", re.MULTILINE)
DEBUG_CERTIFICATE = re.compile(r"^(?!Source Stamp).*certificate DN: .*CN=Android Debug\b", re.MULTILINE)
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


def run_build_tool(name, *args):
    result = subprocess.run([build_tool(name), *args], capture_output=True, text=True, encoding="utf-8", errors="replace")
    if result.returncode != 0:
        fail(f"{name} failed with exit code {result.returncode}:\n{result.stdout}{result.stderr}")
    return result.stdout


def check_certificate(apk, expected):
    output = run_build_tool("apksigner", "verify", "--print-certs", apk)
    if DEBUG_CERTIFICATE.search(output):
        fail(f"{apk} is signed with the debug certificate")
    digests = set(CERTIFICATE_DIGEST.findall(output))
    if digests != {expected.lower()}:
        fail(f"{apk} has certificate SHA-256 {', '.join(sorted(digests)) or 'none'}, expected {expected.lower()}")
    print(f"{apk}: signed with the expected certificate")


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
    manifest = checks.add_parser("manifest")
    manifest.add_argument("apk")
    args = parser.parse_args(argv)
    match args.check:
        case "certificate":
            check_certificate(args.apk, args.sha256)
        case "manifest":
            check_manifest(args.apk)


if __name__ == "__main__":
    main()
