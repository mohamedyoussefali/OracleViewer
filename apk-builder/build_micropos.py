"""Decode, patch, rebuild, align, sign, and verify the MicroPOS APK."""

import os
from pathlib import Path
import shutil
import subprocess
import sys


HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
SDK = ROOT / "android-sdk"
BUILD_TOOLS = SDK / "build-tools" / "33.0.2"
APKTOOL = HERE / "tools" / "apktool_3.0.3.jar"
FRAMEWORK = HERE / "tools" / "framework"
SOURCE_APK = ROOT / "micropos.apk"
WORK = HERE / "work" / "micropos-apktool"
DIST = HERE / "work" / "micropos-dist"
OUT = HERE / "out"
FINAL_APK = OUT / "micropos-unlocked.apk"
KEYSTORE = OUT / "micropos-key.p12"
KEY_ALIAS = "micropos"
KEY_PASS = "android"
ZIPALIGN = BUILD_TOOLS / "zipalign.exe"
APKSIGNER = BUILD_TOOLS / "lib" / "apksigner.jar"
AAPT = BUILD_TOOLS / "aapt.exe"


def run(cmd, label):
    print(">> %s" % label)
    proc = subprocess.run([str(part) for part in cmd], capture_output=True, text=True)
    if proc.returncode:
        raise RuntimeError(
            "%s failed (%d)\n%s\n%s"
            % (label, proc.returncode, " ".join(str(part) for part in cmd),
               (proc.stderr or proc.stdout).strip())
        )
    output = (proc.stderr or proc.stdout).strip()
    if output:
        print(output[:4000])
    return proc


def ensure_keystore():
    if KEYSTORE.exists():
        return
    OUT.mkdir(parents=True, exist_ok=True)
    run([
        "keytool", "-genkeypair", "-v",
        "-keystore", KEYSTORE,
        "-storetype", "PKCS12",
        "-storepass", KEY_PASS,
        "-keypass", KEY_PASS,
        "-alias", KEY_ALIAS,
        "-keyalg", "RSA", "-keysize", "2048", "-sigalg", "SHA256withRSA",
        "-validity", "10000",
        "-dname", "CN=MicroPOS Local Build, OU=Local, O=Local, L=Local, C=EG",
    ], "generate MicroPOS signing key")


def main():
    for tool in (APKTOOL, ZIPALIGN, APKSIGNER, AAPT):
        if not tool.exists():
            raise SystemExit("Missing build input: %s" % tool)

    if SOURCE_APK.exists():
        if WORK.exists():
            shutil.rmtree(WORK)
        if DIST.exists():
            shutil.rmtree(DIST)
        WORK.parent.mkdir(parents=True, exist_ok=True)
        DIST.mkdir(parents=True, exist_ok=True)
        run([
            "java", "-jar", APKTOOL, "d", "-f",
            "-p", FRAMEWORK, "-o", WORK, SOURCE_APK,
        ], "decode MicroPOS APK")
    elif WORK.is_dir():
        print("Original APK missing; reusing decoded project: %s" % WORK)
        if DIST.exists():
            shutil.rmtree(DIST)
        DIST.mkdir(parents=True, exist_ok=True)
    else:
        raise SystemExit("Missing build input: %s" % SOURCE_APK)
    OUT.mkdir(parents=True, exist_ok=True)
    run([
        sys.executable, HERE / "patch_micropos.py", WORK,
    ], "remove activation and trial gates")
    unsigned = DIST / "micropos-unsigned.apk"
    run([
        "java", "-jar", APKTOOL, "b", "-f",
        "-p", FRAMEWORK, "-o", unsigned, WORK,
    ], "rebuild MicroPOS APK")

    aligned = DIST / "micropos-aligned.apk"
    run([
        ZIPALIGN, "-f", "-p", "4", unsigned, aligned,
    ], "zipalign")

    ensure_keystore()
    run([
        "java", "-jar", APKSIGNER, "sign",
        "--ks", KEYSTORE, "--ks-type", "PKCS12",
        "--ks-pass", "pass:" + KEY_PASS,
        "--ks-key-alias", KEY_ALIAS,
        "--v1-signing-enabled", "true",
        "--v2-signing-enabled", "true",
        "--v3-signing-enabled", "true",
        "--out", FINAL_APK, aligned,
    ], "sign MicroPOS APK")

    verified = run([
        "java", "-jar", APKSIGNER, "verify", "--verbose", FINAL_APK,
    ], "verify APK signature")
    for line in verified.stdout.splitlines():
        if line.startswith("Verifies") or "Verified using v" in line:
            print(line)

    run([ZIPALIGN, "-c", "-p", "4", FINAL_APK], "verify zipalignment")
    badging = run([AAPT, "dump", "badging", FINAL_APK], "read APK metadata")
    for line in badging.stdout.splitlines():
        if line.startswith(("package:", "sdkVersion", "targetSdkVersion",
                            "application-label:", "launchable-activity:")):
            print(line.strip()[:200])

    deliverable = ROOT / "micropos-unlocked.apk"
    shutil.copy2(FINAL_APK, deliverable)
    print("APK: %s (%d bytes)" % (deliverable, deliverable.stat().st_size))
    return 0


if __name__ == "__main__":
    sys.exit(main())
