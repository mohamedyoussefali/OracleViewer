"""Write an encrypted connection file for one customer.

Compiles tools/MakeConn.java with the JDK the build already uses and runs it.

Run:
    python oracle-viewer/tools/make_conn.py --customer "محل النور" \
        --host 192.168.1.20 --port 1521 --sid xe --user s2026 --password s \
        [--branch "فرع الجيزة"] [--year S2026] [--out conn-nour.qvc]

One file per branch: the app keeps every imported file as its own saved
connection, so a customer with several stores loads one file per store and
switches between them from the connection screen.

    python oracle-viewer/tools/make_conn.py --selftest
"""

import os
import shutil
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.join(HERE, "MakeConn.java")
BUILD = os.path.join(HERE, "build")


def compile_tool():
    javac = shutil.which("javac")
    if not javac:
        raise SystemExit("javac not found: install a JDK or run this from the Android build shell.")
    os.makedirs(BUILD, exist_ok=True)
    subprocess.run([javac, "-encoding", "UTF-8", "-d", BUILD, SOURCE], check=True)


def main():
    compile_tool()
    java = shutil.which("java") or "java"
    return subprocess.call([java, "-cp", BUILD, "MakeConn"] + sys.argv[1:])


if __name__ == "__main__":
    sys.exit(main())
