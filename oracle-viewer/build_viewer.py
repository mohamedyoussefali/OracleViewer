"""Build, align, sign and optionally install the read-only item lookup APK.

Uses only the Android toolchain already vendored in android-sdk/:
  javac -> d8 -> aapt2 compile/link -> zipalign -> apksigner

Run:  python build_viewer.py            -> out/items-lookup.apk
      python build_viewer.py --install  -> build + adb install -r
"""

import glob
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
    "version_code": 39,
    "version_name": "2.28",
    "min_sdk": 21,
    "target_sdk": 33,
    "package": "com.micropos.qviewer",
    "keystore": os.path.join(OUT, "viewer-key.p12"),
    "ks_alias": "viewer",
    "ks_pass": "android",
}

ICON_SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ICON_SOURCE = os.path.join(ROOT, "Resala.ico")

# d8 only dexes classes, so every other file in the driver jar (message bundles,
# errorMap.xml and the charset converters) has to be copied into the APK root to
# stay reachable through the class loader.
def jar_resources(jar):
    with zipfile.ZipFile(jar) as source:
        for name in source.namelist():
            if name.endswith("/") or name.endswith(".class"):
                continue
            if name.startswith("META-INF/"):
                continue
            yield name, source.read(name)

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


def png_pixels(png):
    """Decode an 8-bit non-interlaced RGB/RGBA PNG into (width, height, rgba rows)."""
    if png[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("icon entry is not a PNG")
    pos = 8
    width = height = color = None
    chunks = []
    while pos + 8 <= len(png):
        length = struct.unpack(">I", png[pos:pos + 4])[0]
        tag = png[pos + 4:pos + 8]
        body = png[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, color, _, _, interlace = struct.unpack(">IIBBBBB", body)
            if depth != 8 or color not in (2, 6) or interlace:
                raise ValueError("unsupported icon PNG format")
        elif tag == b"IDAT":
            chunks.append(body)
        elif tag == b"IEND":
            break
    if width is None or not chunks:
        raise ValueError("icon PNG is incomplete")

    channels = 4 if color == 6 else 3
    stride = width * channels
    raw = zlib.decompress(b"".join(chunks))
    rows = []
    previous = bytearray(stride)
    offset = 0
    for _ in range(height):
        filter_type = raw[offset]
        offset += 1
        line = bytearray(raw[offset:offset + stride])
        offset += stride
        for x in range(stride):
            left = line[x - channels] if x >= channels else 0
            up = previous[x]
            up_left = previous[x - channels] if x >= channels else 0
            if filter_type == 1:
                line[x] = (line[x] + left) & 0xFF
            elif filter_type == 2:
                line[x] = (line[x] + up) & 0xFF
            elif filter_type == 3:
                line[x] = (line[x] + ((left + up) >> 1)) & 0xFF
            elif filter_type == 4:
                estimate = left + up - up_left
                to_left = abs(estimate - left)
                to_up = abs(estimate - up)
                to_up_left = abs(estimate - up_left)
                if to_left <= to_up and to_left <= to_up_left:
                    line[x] = (line[x] + left) & 0xFF
                elif to_up <= to_up_left:
                    line[x] = (line[x] + up) & 0xFF
                else:
                    line[x] = (line[x] + up_left) & 0xFF
        previous = line
        if channels == 4:
            rows.append([(line[i], line[i + 1], line[i + 2], line[i + 3])
                         for i in range(0, stride, 4)])
        else:
            rows.append([(line[i], line[i + 1], line[i + 2], 255)
                         for i in range(0, stride, 3)])
    return width, height, rows


def ico_pixels(path):
    """Read the largest PNG frame of a Windows .ico file."""
    with open(path, "rb") as fh:
        data = fh.read()
    reserved, kind, count = struct.unpack("<HHH", data[:6])
    if reserved != 0 or kind != 1:
        raise ValueError("not a Windows icon file: %s" % path)
    frames = []
    for index in range(count):
        entry = data[6 + index * 16:6 + (index + 1) * 16]
        width, _, _, _, _, _, size, offset = struct.unpack("<BBBBHHII", entry)
        png = data[offset:offset + size]
        if png[:8] != b"\x89PNG\r\n\x1a\n":
            continue        # the older BMP frames are skipped; the PNG ones carry alpha
        frames.append((width or 256, png))
    if not frames:
        raise ValueError("icon has no PNG frame: %s" % path)
    frames.sort(key=lambda frame: frame[0])
    return png_pixels(frames[-1][1])


_SOURCE_ICON = None


def source_icon():
    """The project's Resala.ico mark, decoded once per build."""
    global _SOURCE_ICON
    if _SOURCE_ICON is None:
        _SOURCE_ICON = ico_pixels(ICON_SOURCE)
    return _SOURCE_ICON


def scale_icon(image, size):
    """Box-filter the source mark down to one launcher size (alpha-weighted)."""
    width, height, rows = image
    scaled = []
    for y in range(size):
        top = y * height // size
        bottom = max(top + 1, (y + 1) * height // size)
        row = []
        for x in range(size):
            left = x * width // size
            right = max(left + 1, (x + 1) * width // size)
            red = green = blue = alpha = pixels = 0
            for source_y in range(top, bottom):
                line = rows[source_y]
                for source_x in range(left, right):
                    r, g, b, a = line[source_x]
                    red += r * a
                    green += g * a
                    blue += b * a
                    alpha += a
                    pixels += 1
            if alpha:
                row.append((red // alpha, green // alpha, blue // alpha,
                            alpha // pixels))
            else:
                row.append((0, 0, 0, 0))
        scaled.append(row)
    return scaled


def make_icon(path, size):
    """Write one launcher density from the project's Resala.ico mark."""
    _write_png(path, size, size, scale_icon(source_icon(), size))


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
    # Windows caps a command line at 32K, and the app now has more classes than
    # that allows one by one, so d8 reads them from a jar instead.
    class_jar = os.path.join(DIST, "classes.jar")
    with zipfile.ZipFile(class_jar, "w", compression=zipfile.ZIP_DEFLATED) as bundle:
        for path in classes:
            bundle.write(path, os.path.relpath(path, obj).replace(os.sep, "/"))
    run(["java", "-Xmx1024M", "-cp", D8_JAR, "com.android.tools.r8.D8",
         "--min-api", str(cfg["min_sdk"]), "--release", "--lib", ANDROID_JAR,
         "--output", dex_dir, class_jar] + jars, "d8")
    dex = os.path.join(dex_dir, "classes.dex")
    print("  dex: %d classes + %d jar(s) -> %d bytes"
          % (len(classes), len(jars), os.path.getsize(dex)))
    return dex


def add_jar_resources(apk, jars):
    """Copy the driver's non-class files into the APK root."""
    added = 0
    with zipfile.ZipFile(apk, "a", compression=zipfile.ZIP_DEFLATED) as target:
        existing = set(target.namelist())
        for jar in jars:
            for name, data in jar_resources(jar):
                if name in existing:
                    continue
                target.writestr(name, data)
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
    missing = [tool for tool in (AAPT2, AAPT, ZIPALIGN, APKSIGNER_JAR, D8_JAR, ANDROID_JAR,
                                 ICON_SOURCE)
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
