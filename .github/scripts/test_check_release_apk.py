import io
import unittest
from pathlib import Path
from unittest import mock

import check_release_apk

RELEASE_SHA256 = "df647a9fe39b57589db8405efeaba62c097d5de2ca053dd01f90f155426bb251"
OTHER_SHA256 = "0528892983b4becd285996108fc1be4f63ca39fd6ec173262055aac3fffefdc6"
FIXTURES = Path(__file__).parent / "fixtures"


def signer(prefix, sha256, name="CN=Example"):
    return f"{prefix}: certificate DN: {name}\n{prefix}: certificate SHA-256 digest: {sha256}\n"


class CertificateTest(unittest.TestCase):
    def check(self, output):
        with (
            mock.patch.object(check_release_apk, "run_build_tool", return_value=output),
            mock.patch("sys.stdout", io.StringIO()),
        ):
            check_release_apk.main(["certificate", "app.apk", RELEASE_SHA256.upper()])

    def failure(self, output):
        with self.assertRaises(SystemExit) as raised:
            self.check(output)
        return raised.exception.code

    def test_accepts_the_expected_certificate(self):
        self.check(signer("V2 Signer", RELEASE_SHA256))
        self.check(signer("Signer #1", RELEASE_SHA256))

    def test_rejects_the_debug_certificate(self):
        output = signer("V2 Signer", RELEASE_SHA256, "C=US, O=Android, CN=Android Debug")
        self.assertEqual(self.failure(output), "::error::app.apk is signed with the debug certificate")

    def test_rejects_another_certificate(self):
        self.assertEqual(
            self.failure(signer("V2 Signer", OTHER_SHA256)),
            f"::error::app.apk has certificate SHA-256 {OTHER_SHA256}, expected {RELEASE_SHA256}",
        )

    def test_rejects_an_additional_signer(self):
        output = signer("Signer #1", RELEASE_SHA256) + signer("Signer #2", OTHER_SHA256)
        self.assertIn(OTHER_SHA256, self.failure(output))

    def test_rejects_output_without_a_certificate(self):
        self.assertIn("certificate SHA-256 none", self.failure("Verifies\n"))


class ManifestTest(unittest.TestCase):
    def check(self, output):
        with (
            mock.patch.object(check_release_apk, "run_build_tool", return_value=output),
            mock.patch("sys.stdout", io.StringIO()),
        ):
            check_release_apk.main(["manifest", "app.apk"])

    def failure(self, output):
        with self.assertRaises(SystemExit) as raised:
            self.check(output)
        return raised.exception.code

    def test_rejects_the_ml_kit_init_provider(self):
        output = (FIXTURES / "xmltree_mlkit_init_provider.txt").read_text(encoding="utf-8")
        self.assertEqual(
            self.failure(output),
            "::error::app.apk: the manifest declares com.google.mlkit.common.internal.MlKitInitProvider",
        )

    def test_accepts_a_manifest_without_it(self):
        self.check('E: manifest (line=17)\n  E: application (line=43)\n    E: provider (line=90)\n')

    def test_rejects_output_without_an_application(self):
        self.assertIn("no application element", self.failure(""))


if __name__ == "__main__":
    unittest.main()
