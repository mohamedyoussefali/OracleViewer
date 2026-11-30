"""Build, align, sign and optionally install the read-only item lookup APK.

Uses only the Android toolchain already vendored in android-sdk/:
  javac -> d8 -> aapt2 compile/link -> zipalign -> apksigner

Run:  python build_viewer.py            -> out/items-lookup.apk
      python build_viewer.py --install  -> build + adb install -r
"""

import glob
import math
import os
import shutil
import struct
import subprocess
import sys
import zipfile
import zlib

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
ADB = os.path.join(SDK, "platform-tools", "adb.exe")

SRC = os.path.join(HERE, "app", "src", "main")
LIBS = os.path.join(HERE, "libs")
OUT = os.path.join(HERE, "out")
DIST = os.path.join(HERE, "dist")
APK_NAME = "items-lookup.apk"

CONFIG = {
    "version_code": 2,
    "version_name": "1.1",
    "min_sdk": 21,
    "target_sdk": 33,
    "package": "com.micropos.qviewer",
    "keystore": os.path.join(OUT, "viewer-key.p12"),
    "ks_alias": "viewer",
    "ks_pass": "android",
}

ICON_SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

# d8 only dexes classes, so the driver's message bundles and charset tables have
# to be copied into the APK root to stay reachable through the class loader.
JAR_RESOURCES = (
    "oracle/jdbc/driver/Messages.properties",
    "oracle/jdbc/driver/Messages_ar.properties",
    "oracle/jdbc/defaultConnectionProperties.properties",
    "oracle/sql/converter_xcharset/lx200b2.glb",
)

NAVY = (10, 37, 64)
WHITE = (255, 255, 255)
BARS = [3, 1, 1, 2, 1, 3, 1, 2, 2, 1, 3, 1, 1, 2]


def _chunk(tag, data):
    return (struct.pack(">I", len(data)) + tag + data
            + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))


def _write_png(path, width, height, rows):
    raw = b"".join(b"\x00" + bytes(v for px in row for v in px) for row in rows)
    png = b"\x89PNG\r\n\x1a\n"
    png += _chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
    png += _chunk(b"IDAT", zlib.compress(raw, 9))
    png += _chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as fh:
        fh.write(png)


def make_icon(path, size):
    """App-mark icon: rounded navy tile with a white barcode in the middle."""
    radius = size * 0.22
    total_units = float(sum(BARS))
    unit = (size * 0.62) / total_units
    bar_top = size * 0.30
    bar_bottom = size * 0.70

    columns = []
    x = (size - total_units * unit) / 2.0
    for index, units in enumerate(BARS):
        columns.append((x, x + units * unit, index % 2 == 0))
        x += units * unit

    rows = []
    for py in range(size):
        row = []
        y = py + 0.5
        for px in range(size):
            xf = px + 0.5
            cxp = min(max(xf, radius), size - radius)
            cyp = min(max(y, radius), size - radius)
            inside = math.hypot(xf - cxp, y - cyp) <= radius
            if not inside:
                row.append((0, 0, 0, 0))
                continue
            color = NAVY + (255,)
            if bar_top <= y <= bar_bottom:
                for start, end, filled in columns:
                    if filled and start <= xf <= end:
                        color = WHITE + (255,)
                        break
            row.append(color)
        rows.append(row)
    _write_png(path, size, size, rows)


def run(cmd, what, quiet=True):
    proc = subprocess.run(cmd, capture_output=True, text=True)
    if proc.returncode != 0:
        raise RuntimeError("%s failed (%d)\n%s\n%s" % (
            what, proc.returncode, " ".join(str(c) for c in cmd),
            (proc.stderr or proc.stdout).strip()))
    if not quiet:
        out = (proc.stderr or "").strip()
        if out:
            print("  %s: %s" % (what, out.replace("\n", " ")[:200]))
    return proc


def compile_dex(cfg):
    obj = os.path.join(DIST, "obj")
    dex_dir = os.path.join(DIST, "dex")
    shutil.rmtree(obj, ignore_errors=True)
    shutil.rmtree(dex_dir, ignore_errors=True)
    os.makedirs(obj)
    os.makedirs(dex_dir)

    jars = glob.glob(os.path.join(LIBS, "*.jar"))
    if not jars:
        raise SystemExit("Missing library jar in %s (expected zxing core)" % LIBS)
    java_files = glob.glob(os.path.join(SRC, "java", "**", "*.java"), recursive=True)
    run(["javac", "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8",
         "-bootclasspath", ANDROID_JAR,
         "-classpath", os.pathsep.join(jars), "-d", obj] + java_files, "javac")

    classes = glob.glob(os.path.join(obj, "**", "*.class"), recursive=True)
    run(["java", "-Xmx1024M", "-cp", D8_JAR, "com.android.tools.r8.D8",
         "--min-api", str(cfg["min_sdk"]), "--release", "--lib", ANDROID_JAR,
         "--output", dex_dir] + classes + jars, "d8")
    dex = os.path.join(dex_dir, "classes.dex")
    print("  dex: %d classes + %d jar(s) -> %d bytes"
          % (len(classes), len(jars), os.path.getsize(dex)))
    return dex


def add_jar_resources(apk, jars):
    """Copy the driver's .properties/.glb files into the APK root."""
    added = 0
    with zipfile.ZipFile(apk, "a", compression=zipfile.ZIP_DEFLATED) as target:
        existing = set(target.namelist())
        for jar in jars:
            with zipfile.ZipFile(jar) as source:
                names = set(source.namelist())
                for name in JAR_RESOURCES:
                    if name in existing or name not in names:
                        continue
                    target.writestr(name, source.read(name))
                    existing.add(name)
                    added += 1
    return added


def package_apk(cfg):
    icons = os.path.join(DIST, "res-icons")
    shutil.rmtree(icons, ignore_errors=True)
    for density, size in ICON_SIZES.items():
        make_icon(os.path.join(icons, "mipmap-" + density, "ic_launcher.png"), size)

    units = []
    for index, res_dir in enumerate((os.path.join(SRC, "res"), icons)):
        compiled = os.path.join(DIST, "res%d.zip" % index)
        run([AAPT2, "compile", "--dir", res_dir, "-o", compiled], "aapt2 compile")
        units.append(compiled)

    assets = os.path.join(SRC, "assets")
    asset_args = ["-A", assets] if os.path.isdir(assets) else []

    linked = os.path.join(DIST, "app-linked.apk")
    run([AAPT2, "link", "-o", linked,
         "--manifest", os.path.join(SRC, "AndroidManifest.xml"),
         *asset_args,
         "-I", ANDROID_JAR,
         "--min-sdk-version", str(cfg["min_sdk"]),
         "--target-sdk-version", str(cfg["target_sdk"]),
         "--version-code", str(cfg["version_code"]),
         "--version-name", cfg["version_name"]] + units, "aapt2 link")

    with zipfile.ZipFile(linked, "a", compression=zipfile.ZIP_STORED) as zf:
        zf.write(os.path.join(DIST, "dex", "classes.dex"), "classes.dex")
    copied = add_jar_resources(linked, glob.glob(os.path.join(LIBS, "*.jar")))
    if copied:
        print("  jar resources: %d file(s)" % copied)
    return linked


def ensure_keystore(cfg):
    if os.path.exists(cfg["keystore"]):
        return cfg["keystore"]
    os.makedirs(OUT, exist_ok=True)
    run(["keytool", "-genkeypair", "-v",
         "-keystore", cfg["keystore"], "-storetype", "PKCS12",
         "-storepass", cfg["ks_pass"], "-keypass", cfg["ks_pass"],
         "-alias", cfg["ks_alias"],
         "-keyalg", "RSA", "-keysize", "2048", "-sigalg", "SHA256withRSA",
         "-validity", "10000",
         "-dname", "CN=MicroPOS Item Lookup, OU=Viewer, O=Local, L=Local, C=EG"],
        "keytool")
    return cfg["keystore"]


def report(apk):
    run([ZIPALIGN, "-c", "-p", "4", apk], "zipalign check")
    proc = run([AAPT, "dump", "badging", apk], "aapt badging")
    for line in proc.stdout.splitlines():
        if line.startswith(("package:", "sdkVersion", "targetSdkVersion",
                            "application-label:", "launchable-activity:")):
            print("  " + line.strip()[:170])


def install(apk):
    if not os.path.exists(ADB):
        print("  adb not found: %s" % ADB)
        return
    proc = run([ADB, "install", "-r", "-g", apk], "adb install")
    print("  " + (proc.stdout or proc.stderr).strip())


def main():
    cfg = dict(CONFIG)
    missing = [tool for tool in (AAPT2, AAPT, ZIPALIGN, APKSIGNER_JAR, D8_JAR, ANDROID_JAR)
               if not os.path.exists(tool)]
    if missing:
        raise SystemExit("Android SDK pieces missing under %s:\n  %s"
                         % (SDK, "\n  ".join(missing)))

    os.makedirs(DIST, exist_ok=True)
    os.makedirs(OUT, exist_ok=True)
    for name in ("obj", "dex"):
        shutil.rmtree(os.path.join(DIST, name), ignore_errors=True)

    print("1/5 java -> classes.dex")
    compile_dex(cfg)
    print("2/5 aapt2: manifest + resources")
    linked = package_apk(cfg)
    print("3/5 zipalign")
    aligned = os.path.join(DIST, "app-aligned.apk")
    run([ZIPALIGN, "-f", "-p", "4", linked, aligned], "zipalign")
    print("4/5 apksigner (v1 + v2 + v3)")
    final = os.path.join(OUT, APK_NAME)
    run(["java", "-jar", APKSIGNER_JAR, "sign",
         "--ks", ensure_keystore(cfg), "--ks-type", "PKCS12",
         "--ks-pass", "pass:" + cfg["ks_pass"], "--ks-key-alias", cfg["ks_alias"],
         "--v1-signing-enabled", "true", "--v2-signing-enabled", "true",
         "--v3-signing-enabled", "true", "--out", final, aligned], "apksigner sign")
    print("5/5 checks")
    proc = run(["java", "-jar", APKSIGNER_JAR, "verify", "--verbose", final], "apksigner verify")
    for line in proc.stdout.splitlines():
        if line.startswith("Verifies") or "Verified using v" in line:
            print("  " + line.strip())
    report(final)
    print("APK: %s (%d bytes)" % (final, os.path.getsize(final)))

    if "--install" in sys.argv:
        install(final)
    return 0


if __name__ == "__main__":
    sys.exit(main())
