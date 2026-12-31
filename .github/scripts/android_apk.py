"""Restore CI signing material outside the checkout and publish verified APKs only."""
import argparse
import base64
import binascii
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
from datetime import datetime, timezone
from zipfile import ZipFile


ABIS = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}
SIGNING_SECRETS = (
    "ANDROID_KEYSTORE_BASE64", "ANDROID_KEYSTORE_PASSWORD", "ANDROID_KEY_ALIAS", "ANDROID_KEY_PASSWORD",
)


def run_tool(command, failure):
    # Do not echo passwords, alias values, keystore contents or tool diagnostics.
    try:
        result = subprocess.run(command, stdin=subprocess.DEVNULL, capture_output=True, check=False)
    except OSError as error:
        raise ValueError(failure) from error
    if result.returncode:
        raise ValueError(failure)
    return result.stdout


def write_outputs(environment, **values):
    output = environment.get("GITHUB_OUTPUT")
    if output:
        with Path(output).open("a", encoding="utf-8") as stream:
            for key, value in values.items():
                if "\n" in str(value) or "\r" in str(value):
                    raise ValueError("Invalid workflow output.")
                stream.write(f"{key}={value}\n")


def restore_signing(environment):
    missing = [name for name in SIGNING_SECRETS if not environment.get(name)]
    if missing:
        raise ValueError("Configure repository signing secrets: " + ", ".join(missing))
    try:
        material = base64.b64decode("".join(environment["ANDROID_KEYSTORE_BASE64"].split()), validate=True)
    except (binascii.Error, ValueError) as error:
        raise ValueError("ANDROID_KEYSTORE_BASE64 is not valid Base64.") from error
    if not material or len(material) > 10 * 1024 * 1024:
        raise ValueError("The Android keystore is empty or exceeds 10 MiB.")
    root = Path(environment["RUNNER_TEMP"]).resolve()
    directory = root / "evilo-android-signing"
    directory.mkdir(mode=0o700)
    keystore = directory / "release.keystore"
    try:
        descriptor = os.open(keystore, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
        with os.fdopen(descriptor, "wb") as stream:
            stream.write(material)
        certificate = run_tool([
            "keytool", "-exportcert", "-alias", environment["ANDROID_KEY_ALIAS"],
            "-keystore", str(keystore), "-storepass:env", "ANDROID_KEYSTORE_PASSWORD",
        ], "Cannot read the official certificate; check the keystore, alias and store password.")
        if not certificate:
            raise ValueError("The Android keystore returned no certificate.")
        fingerprint = hashlib.sha256(certificate).hexdigest()
        write_outputs(environment, keystore_file=keystore, certificate_sha256=fingerprint)
        print("Official Android keystore restored; certificate SHA-256: " + fingerprint)
        return keystore, fingerprint
    except Exception:
        keystore.unlink(missing_ok=True)
        directory.rmdir()
        raise


def verify_apk(apksigner, apk, expected_certificate):
    output = run_tool([str(apksigner), "verify", "--print-certs", str(apk)],
                      "APK signature verification failed.").decode("utf-8", errors="replace")
    # SDK 37 labels each scheme as "V2 Signer:"; older tools number the signers.
    certificates = re.findall(
        r"^(?:Signer #\d+|V[0-9.]+ Signer):? certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$",
        output, re.MULTILINE,
    )
    if {value.lower() for value in certificates} != {expected_certificate.lower()}:
        raise ValueError("APK certificate does not match the official Android keystore.")


def native_abis(apk):
    with ZipFile(apk) as archive:
        for required in ("AndroidManifest.xml", "classes.dex"):
            if not archive.getinfo(required).file_size:
                raise ValueError("APK is missing application content.")
        return {entry.filename.split("/")[1] for entry in archive.infolist()
                if re.fullmatch(r"lib/[^/]+/[^/]+\.so", entry.filename) and entry.file_size}


def expected_application_id(variant, base_application_id=None):
    if base_application_id is None:
        properties = Path(__file__).resolve().parents[2] / "project.properties"
        values = [line.partition("=")[2].strip() for line in properties.read_text(encoding="utf-8").splitlines()
                  if line.partition("=")[0].strip() == "EVILO_APPLICATION_ID"]
        if len(values) != 1:
            raise ValueError("Expected one EVILO_APPLICATION_ID in project.properties.")
        base_application_id = values[0]
    if variant not in {"debug", "release"} or not re.fullmatch(
            r"[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+", base_application_id):
        raise ValueError("Invalid Android application identity.")
    return base_application_id + (".debug" if variant == "debug" else "")


def package_apks(apk_directory, output_directory, variant, abi, certificate, apksigner,
                 environment, build_date=None, base_application_id=None):
    if variant not in {"debug", "release"} or abi not in ABIS | {"universal"}:
        raise ValueError("Unsupported APK variant or ABI.")
    if not re.fullmatch(r"[0-9a-fA-F]{64}", certificate):
        raise ValueError("Invalid signing certificate fingerprint.")
    stamp = build_date or datetime.now(timezone.utc).strftime("%y%m%d")
    if not re.fullmatch(r"[0-9]{6}", stamp):
        raise ValueError("Use a yyMMdd build date.")
    metadata = json.loads((apk_directory / "output-metadata.json").read_text(encoding="utf-8"))
    if metadata.get("variantName") != variant:
        raise ValueError("APK metadata is for another build variant.")
    application_id = expected_application_id(variant, base_application_id)
    if metadata.get("applicationId") != application_id:
        raise ValueError("APK application ID does not match the isolated build variant.")
    elements = metadata.get("elements", [])
    if len(elements) != 1:
        raise ValueError("Expected one APK for the selected ABI.")
    element = elements[0]
    version = element.get("versionName", "")
    if not re.fullmatch(r"[0-9A-Za-z][0-9A-Za-z._+\-]*", version):
        raise ValueError("Invalid APK version name.")
    filename = element.get("outputFile", "")
    if not filename.endswith(".apk") or Path(filename).name != filename:
        raise ValueError("Invalid APK output filename.")
    source = apk_directory / filename
    if source.is_symlink() or not source.is_file():
        raise ValueError("APK output must be a regular file.")
    expected_abis = ABIS if abi == "universal" else {abi}
    actual_abis = native_abis(source)
    if actual_abis != expected_abis:
        raise ValueError("Packaged native architectures do not match the APK filename.")
    verify_apk(apksigner, source, certificate)
    name = f"evilo-{version}-{stamp}-{variant}-{abi}.apk"
    output_directory.mkdir(parents=True)
    destination = output_directory / name
    shutil.copyfile(source, destination)
    verify_apk(apksigner, destination, certificate)
    with destination.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    (output_directory / "SHA256SUMS").write_text(f"{digest}  {name}\n", encoding="utf-8")
    record = {
        "filename": name, "versionName": version, "versionCode": element.get("versionCode"),
        "applicationId": application_id, "variant": variant, "abis": sorted(actual_abis), "buildDate": stamp,
        "apkSha256": digest, "signingCertificateSha256": certificate.lower(),
        "sourceCommit": environment.get("GITHUB_SHA", ""),
    }
    (output_directory / "apk-info.json").write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    write_outputs(environment, artifact_name=name.removesuffix(".apk"), apk_name=name)
    summary = environment.get("GITHUB_STEP_SUMMARY")
    if summary:
        with Path(summary).open("a", encoding="utf-8") as stream:
            stream.write(f"### Officially signed Android APK\n\n- File: `{name}`\n"
                         f"- Application ID: `{application_id}`\n- Source: `{record['sourceCommit']}`\n"
                         f"- Certificate SHA-256: `{certificate.lower()}`\n"
                         f"- APK SHA-256: `{digest}`\n")
    print(f"Verified official APK: {name}; {destination.stat().st_size} bytes")
    return record


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="operation", required=True)
    commands.add_parser("restore-signing")
    package = commands.add_parser("package")
    package.add_argument("--apk-directory", required=True, type=Path)
    package.add_argument("--output-directory", required=True, type=Path)
    package.add_argument("--variant", required=True, choices=("debug", "release"))
    package.add_argument("--abi", required=True, choices=("universal", *sorted(ABIS)))
    package.add_argument("--certificate-sha256", required=True)
    package.add_argument("--apksigner", required=True, type=Path)
    args = parser.parse_args()
    try:
        if args.operation == "restore-signing":
            restore_signing(os.environ)
        else:
            package_apks(args.apk_directory, args.output_directory, args.variant, args.abi,
                         args.certificate_sha256, args.apksigner, os.environ)
    except (OSError, ValueError, KeyError) as error:
        # Metadata and tool failures must not print signing inputs.
        parser.exit(1, "Android APK preparation failed. " + str(error) + "\n")


if __name__ == "__main__":
    main()
