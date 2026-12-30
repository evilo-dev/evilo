"""Regression tests for the performance APK check. No Android SDK required."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZIP_DEFLATED, ZipFile


CHECK = Path(__file__).with_name("check-performance-apk.py")


class PerformanceApkTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.apk = Path(directory.name) / "app.apk"
        self.seeds = self.apk.with_name("seeds.txt")

    def build(self, *abis, omit=None):
        with ZipFile(self.apk, "w", compression=ZIP_DEFLATED) as archive:
            archive.writestr("AndroidManifest.xml", b"manifest")
            archive.writestr("classes.dex", b"code" * 512)
            for abi in abis:
                for lib in ("libsqliteJni.so", "libwasmline.so"):
                    if (abi, lib) != omit:
                        archive.writestr(f"lib/{abi}/{lib}", b"native")

    def check(self, abi, *args, error=None):
        result = subprocess.run(
            [sys.executable, CHECK, self.apk, "--abi", abi, *args],
            text=True, capture_output=True,
        )
        if error:
            self.assertNotEqual(result.returncode, 0)
            self.assertIn(error, result.stderr)
        else:
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn(f"{self.apk.stat().st_size:,} bytes (", result.stdout)

    def test_budget_includes_zip_overhead_and_allows_exact_size(self):
        self.build("arm64-v8a")
        size = self.apk.stat().st_size
        self.check("arm64-v8a", "--max-bytes", str(size))
        self.check("arm64-v8a", "--max-bytes", str(size - 1), error="exceeds budget")

    def test_universal_and_single_abi_are_distinct(self):
        self.build("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
        self.check("universal")
        self.check("arm64-v8a", error="expected ABIs")
        self.build("arm64-v8a")
        self.check("universal", error="expected ABIs")

    def test_required_libraries_are_checked_per_abi(self):
        self.build("arm64-v8a", "armeabi-v7a", "x86", "x86_64", omit=("x86", "libwasmline.so"))
        self.check("universal", error="x86 missing")

    def test_r8_must_keep_callback_with_exact_descriptor(self):
        self.build("arm64-v8a")
        self.seeds.write_text("crow.wasmline.Host: byte[] dispatch(byte[])\n")
        self.check("arm64-v8a", "--seeds", self.seeds, error="Wasmline host callback")
        self.seeds.write_text("crow.wasmline.Host: byte[] dispatch(java.lang.String,byte[])\n")
        self.check("arm64-v8a", "--seeds", self.seeds)


if __name__ == "__main__":
    unittest.main()
