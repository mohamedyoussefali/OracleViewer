"""Build the offline WebView APK for the 2026-2027 inspection seniority page.

The whole packaging job is done by the official Android toolchain vendored in
android-sdk/ (downloaded into this project), so nothing about the file format
is hand-guessed:

  javac -bootclasspath android.jar  ->  .class
  d8                                ->  classes.dex
  aapt2 compile + link              ->  binary AndroidManifest.xml,
                                         resources.arsc, res/, assets/
  zipalign                          ->  4-byte alignment for mmap
  apksigner                         ->  v1 + v2 + v3 signatures

App content lives in app/src/main: AndroidManifest.xml (package, SDK levels,
launcher activity), res/values/strings.xml (the Arabic app name) and
java/com/judges/qadem/MainActivity.java (WebView + FLAG_SECURE).

Run:  python build.py            ->  out/aqdamiat-altaftish.apk
"""

import glob
import os
import shutil
import subprocess
import sys
import zipfile

import icon
import fonts

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SDK = os.path.join(ROOT, "android-sdk")
BUILD_TOOLS = os.path.join(SDK, "build-tools", "33.0.2")
ANDROID_JAR = os.path.join(SDK, "platforms", "android-33", "android.jar")
AAPT2 = os.path.join(BUILD_TOOLS, "aapt2.exe")
AAPT = os.path.join(BUILD_TOOLS, "aapt.exe")
ZIPALIGN = os.path.join(BUILD_TOOLS, "zipalign.exe")
APKSIGNER_JAR = os.path.join(BUILD_TOOLS, "lib", "apksigner.jar")
D8_JAR = os.path.join(BUILD_TOOLS, "lib", "d8.jar")

SRC = os.path.join(HERE, "app", "src", "main")
OUT = os.path.join(HERE, "out")
DIST = os.path.join(HERE, "dist")
APK_NAME = "aqdamiat-altaftish.apk"
# Launcher icon px per density bucket for a 48dp icon.
ICON_SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

CONFIG = {
    "version_code": 1,
    "version_name": "1.0",
    "min_sdk": 21,
    "target_sdk": 33,
    "source_html": os.path.join(ROOT, "index.html"),
    "embed_fonts": True,          # inline subsetted Cairo so the page is offline
    "font_dir": "C:/Windows/Fonts",
    "keystore": os.path.join(OUT, "release-key.p12"),
    "ks_alias": "qadem",
    "ks_pass": "android",
}

TOOLS = [AAPT2, AAPT, ZIPALIGN, APKSIGNER_JAR, D8_JAR, ANDROID_JAR]


def _run(cmd, what):
    proc = subprocess.run(cmd, capture_output=True, text=True)
    if proc.returncode != 0:
        raise RuntimeError("%s failed (%d)\n%s\n%s" %
                           (what, proc.returncode, " ".join(cmd),
                            (proc.stderr or proc.stdout).strip()))
    out = (proc.stderr or "").strip()
    if out:
        print("  %s: %s" % (what, out.replace("\n", " ")[:200]))
    return proc


def wrapped_html(cfg):
    """The page as it ships inside the APK: fonts inlined, remote links gone."""
    with open(cfg["source_html"], "rb") as fh:
        html = fh.read().decode("utf-8")
    if not cfg["embed_fonts"]:
        return html.encode("utf-8")
    out, sizes, note = fonts.inline(html, cfg["font_dir"], os.path.join(OUT, "fonts"))
    if not sizes:
        print("  fonts: none found in %s, keeping the page as-is" % cfg["font_dir"])
        return html.encode("utf-8")
    print("  fonts: %s; %d weights, %d KB total" %
          (note, len(sizes), sum(sizes.values()) // 1024))
    return out.encode("utf-8")


def compile_dex(cfg):
    obj, dex_dir = os.path.join(DIST, "obj"), os.path.join(DIST, "dex")
    shutil.rmtree(obj, ignore_errors=True)
    shutil.rmtree(dex_dir, ignore_errors=True)
    os.makedirs(obj)
    os.makedirs(dex_dir)
    java_files = glob.glob(os.path.join(SRC, "java", "**", "*.java"), recursive=True)
    _run(["javac", "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8",
          "-bootclasspath", ANDROID_JAR, "-d", obj] + java_files, "javac")
    classes = glob.glob(os.path.join(obj, "**", "*.class"), recursive=True)
    _run(["java", "-Xmx1024M", "-cp", D8_JAR, "com.android.tools.r8.D8",
          "--min-api", str(cfg["min_sdk"]), "--release", "--lib", ANDROID_JAR,
          "--output", dex_dir] + classes, "d8")
    dex = os.path.join(dex_dir, "classes.dex")
    print("  dex: %d classes -> %s (%d bytes)" % (len(classes), dex, os.path.getsize(dex)))
    return dex


def package_apk(cfg):
    """Compile resources, link the APK with the manifest and assets, add the dex."""
    icons = os.path.join(DIST, "res-icons")
    shutil.rmtree(icons, ignore_errors=True)
    for density, size in ICON_SIZES.items():
        icon.make_icon(os.path.join(icons, "mipmap-" + density, "ic_launcher.png"), size)
    assets = os.path.join(DIST, "assets")
    os.makedirs(assets, exist_ok=True)
    with open(os.path.join(assets, "index.html"), "wb") as fh:
        fh.write(wrapped_html(cfg))

    units = []
    for i, res_dir in enumerate((os.path.join(SRC, "res"), icons)):
        compiled = os.path.join(DIST, "res%d.zip" % i)
        _run([AAPT2, "compile", "--dir", res_dir, "-o", compiled], "aapt2 compile")
        units.append(compiled)
    linked = os.path.join(DIST, "app-linked.apk")
    _run([AAPT2, "link", "-o", linked,
          "--manifest", os.path.join(SRC, "AndroidManifest.xml"),
          "-I", ANDROID_JAR,
          "--min-sdk-version", str(cfg["min_sdk"]),
          "--target-sdk-version", str(cfg["target_sdk"]),
          "--version-code", str(cfg["version_code"]),
          "--version-name", cfg["version_name"],
          "-A", assets] + units, "aapt2 link")
    with zipfile.ZipFile(linked, "a", compression=zipfile.ZIP_STORED) as zf:
        zf.write(os.path.join(DIST, "dex", "classes.dex"), "classes.dex")
    return linked


def ensure_keystore(cfg):
    if os.path.exists(cfg["keystore"]):
        return cfg["keystore"]
    os.makedirs(OUT, exist_ok=True)
    _run(["keytool", "-genkeypair", "-v",
          "-keystore", cfg["keystore"], "-storetype", "PKCS12",
          "-storepass", cfg["ks_pass"], "-keypass", cfg["ks_pass"],
          "-alias", cfg["ks_alias"],
          "-keyalg", "RSA", "-keysize", "2048", "-sigalg", "SHA256withRSA",
          "-validity", "10000",
          "-dname", "CN=Qadem Inspection, OU=WebView Wrapper, O=Local, L=Local, C=EG"],
         "keytool")
    return cfg["keystore"]


def report(apk):
    _run([ZIPALIGN, "-c", "-v", "4", apk], "zipalign check")
    proc = _run([AAPT, "dump", "badging", apk], "aapt badging")
    for line in proc.stdout.splitlines():
        if line.startswith(("package:", "sdkVersion", "targetSdkVersion",
                            "application-label:", "launchable-activity:")):
            print("  " + line.strip()[:170])


def main():
    cfg = dict(CONFIG)
    missing = [t for t in TOOLS if not os.path.exists(t)]
    if missing:
        raise SystemExit("Android SDK pieces missing under %s:\n  %s" %
                         (SDK, "\n  ".join(missing)))
    os.makedirs(DIST, exist_ok=True)
    os.makedirs(OUT, exist_ok=True)
    for name in ("obj", "dex", "assets"):
        shutil.rmtree(os.path.join(DIST, name), ignore_errors=True)

    print("1/5 java -> classes.dex")
    compile_dex(cfg)
    print("2/5 aapt2: manifest + resources + assets")
    apk = package_apk(cfg)
    print("3/5 zipalign")
    aligned = os.path.join(DIST, "app-aligned.apk")
    _run([ZIPALIGN, "-f", "4", apk, aligned], "zipalign")
    print("4/5 apksigner (v1 + v2 + v3)")
    final = os.path.join(OUT, APK_NAME)
    _run(["java", "-jar", APKSIGNER_JAR, "sign",
          "--ks", ensure_keystore(cfg), "--ks-type", "PKCS12",
          "--ks-pass", "pass:" + cfg["ks_pass"], "--ks-key-alias", cfg["ks_alias"],
          "--v1-signing-enabled", "true", "--v2-signing-enabled", "true",
          "--v3-signing-enabled", "true", "--out", final, aligned], "apksigner sign")
    print("5/5 checks with the official tools")
    proc = _run(["java", "-jar", APKSIGNER_JAR, "verify", "--verbose", final],
                "apksigner verify")
    for line in proc.stdout.splitlines():
        if line.startswith("Verifies") or "Verified using v" in line:
            print("  " + line.strip())
    report(final)
    print("APK:", final, os.path.getsize(final), "bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
