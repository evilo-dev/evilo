"""Tests for signing input handling and APK publication. No real keys or SDK required."""
import base64
import hashlib
import importlib.util
import json
from pathlib import Path
import stat
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile


spec = importlib.util.spec_from_file_location("android_apk", Path(__file__).with_name("android_apk.py"))
apk = importlib.util.module_from_spec(spec)
spec.loader.exec_module(apk)


class AndroidApkTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.directory = self.root / "outputs"
        self.directory.mkdir()
        self.output = self.root / "public"
        self.environment = {"GITHUB_OUTPUT": str(self.root / "github-output"), "GITHUB_SHA": "b" * 40}
        self.certificate = "a" * 64
        self.base_application_id = "crow.fixture.app"

    def build(self, abis, variant="debug", version="1.0.0", filename="app.apk", application_id=None):
        with ZipFile(self.directory / "app.apk", "w") as archive:
            archive.writestr("AndroidManifest.xml", b"manifest")
            archive.writestr("classes.dex", b"code")
            for abi in abis:
                archive.writestr(f"lib/{abi}/libwasmline.so", b"native")
        if application_id is None:
            application_id = self.base_application_id + (".debug" if variant == "debug" else "")
        (self.directory / "output-metadata.json").write_text(json.dumps({
            "variantName": variant, "applicationId": application_id,
            "elements": [{"versionName": version, "versionCode": 2, "outputFile": filename}],
        }))

    def package(self, variant="debug", abi="universal"):
        return apk.package_apks(self.directory, self.output, variant, abi, self.certificate,
                                Path("apksigner"), self.environment, build_date="261231",
                                base_application_id=self.base_application_id)

    def signing_environment(self):
        return {**self.environment, "RUNNER_TEMP": str(self.root),
                "ANDROID_KEYSTORE_BASE64": base64.b64encode(b"synthetic-keystore").decode(),
                "ANDROID_KEYSTORE_PASSWORD": "synthetic-store-password", "ANDROID_KEY_ALIAS": "synthetic-alias",
                "ANDROID_KEY_PASSWORD": "synthetic-key-password"}

    def test_restore_keeps_keys_outside_outputs_with_private_permissions(self):
        environment = self.signing_environment()
        with patch.object(apk, "run_tool", return_value=b"synthetic-public-certificate") as tool:
            keystore, fingerprint = apk.restore_signing(environment)
        self.assertEqual(stat.S_IMODE(keystore.stat().st_mode), 0o600)
        self.assertEqual(stat.S_IMODE(keystore.parent.stat().st_mode), 0o700)
        self.assertEqual(fingerprint, hashlib.sha256(b"synthetic-public-certificate").hexdigest())
        self.assertNotIn(str(keystore), str(self.output))
        command = tool.call_args.args[0]
        self.assertIn("-storepass:env", command)
        for secret in (environment["ANDROID_KEYSTORE_PASSWORD"], environment["ANDROID_KEY_PASSWORD"]):
            self.assertNotIn(secret, command)
        self.assertIn("certificate_sha256=" + fingerprint, Path(environment["GITHUB_OUTPUT"]).read_text())

    def test_missing_secret_and_bad_base64_fail_before_writing(self):
        environment = self.signing_environment()
        environment.pop("ANDROID_KEY_PASSWORD")
        with self.assertRaisesRegex(ValueError, "ANDROID_KEY_PASSWORD"):
            apk.restore_signing(environment)
        environment = self.signing_environment()
        environment["ANDROID_KEYSTORE_BASE64"] = "not-valid-base64!"
        with self.assertRaisesRegex(ValueError, "not valid Base64"):
            apk.restore_signing(environment)
        self.assertFalse((self.root / "evilo-android-signing").exists())

    def test_certificate_failure_removes_the_restored_key(self):
        with patch.object(apk, "run_tool", side_effect=ValueError("Cannot read certificate")):
            with self.assertRaisesRegex(ValueError, "Cannot read certificate"):
                apk.restore_signing(self.signing_environment())
        self.assertFalse((self.root / "evilo-android-signing").exists())

    def test_verification_requires_exactly_the_official_certificate(self):
        good = f"Signer #1 certificate SHA-256 digest: {self.certificate}\n".encode()
        modern = (f"V2 Signer: certificate SHA-256 digest: {self.certificate}\n"
                  f"V3 Signer: certificate SHA-256 digest: {self.certificate}\n").encode()
        for valid in (good, modern):
            with patch.object(apk, "run_tool", return_value=valid):
                apk.verify_apk("apksigner", Path("app.apk"), self.certificate)
        other = f"Signer #2 certificate SHA-256 digest: {'c' * 64}\n".encode()
        for bad in (b"", good.replace(b"a", b"c"), good + other):
            with patch.object(apk, "run_tool", return_value=bad):
                with self.assertRaisesRegex(ValueError, "does not match"):
                    apk.verify_apk("apksigner", Path("app.apk"), self.certificate)

    def test_universal_debug_name_and_checksums_describe_actual_apk(self):
        self.build(apk.ABIS)
        with patch.object(apk, "verify_apk") as verify:
            record = self.package()
        name = "evilo-1.0.0-261231-debug-universal.apk"
        self.assertEqual(record["filename"], name)
        self.assertEqual(record["abis"], sorted(apk.ABIS))
        self.assertEqual(record["signingCertificateSha256"], self.certificate)
        self.assertEqual(verify.call_count, 2)
        self.assertEqual({p.name for p in self.output.iterdir()}, {name, "SHA256SUMS", "apk-info.json"})
        digest = hashlib.sha256((self.output / name).read_bytes()).hexdigest()
        self.assertEqual((self.output / "SHA256SUMS").read_text(), f"{digest}  {name}\n")
        self.assertEqual(record["sourceCommit"], "b" * 40)
        self.assertEqual(record["applicationId"], self.base_application_id + ".debug")

    def test_debug_and_release_application_ids_are_distinct(self):
        self.assertEqual(apk.expected_application_id("release", self.base_application_id), self.base_application_id)
        self.assertEqual(apk.expected_application_id("debug", self.base_application_id), self.base_application_id + ".debug")

    def test_wrong_application_id_prevents_artifact_creation(self):
        for variant, suffix in [("debug", ""), ("release", ".debug")]:
            with self.subTest(variant=variant):
                self.build(apk.ABIS, variant=variant, application_id=self.base_application_id + suffix)
                with self.assertRaisesRegex(ValueError, "APK application ID"):
                    self.package(variant)
                self.assertFalse(self.output.exists())

    def test_release_single_abi_is_not_mislabeled_universal(self):
        self.build({"arm64-v8a"}, variant="release", version="1.2.3")
        with patch.object(apk, "verify_apk"):
            record = self.package("release", "arm64-v8a")
        self.assertEqual(record["filename"], "evilo-1.2.3-261231-release-arm64-v8a.apk")
        self.assertEqual(record["applicationId"], self.base_application_id)

    def test_wrong_abi_wrong_variant_and_filename_escape_do_not_publish(self):
        for abis, built_variant, output_name in [
            ({"arm64-v8a"}, "debug", "app.apk"),
            (apk.ABIS, "release", "app.apk"),
            (apk.ABIS, "debug", "../app.apk"),
        ]:
            self.build(abis, built_variant, filename=output_name)
            with self.assertRaises(ValueError):
                self.package()
            self.assertFalse(self.output.exists())

    def test_wrong_signature_prevents_artifact_creation(self):
        self.build(apk.ABIS)
        with patch.object(apk, "verify_apk", side_effect=ValueError("Wrong certificate")):
            with self.assertRaisesRegex(ValueError, "Wrong certificate"):
                self.package()
        self.assertFalse(self.output.exists())


if __name__ == "__main__":
    unittest.main()
