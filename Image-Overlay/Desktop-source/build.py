"""Builds a single-file app for the current system with PyInstaller.

    pip install -r requirements.txt pyinstaller pillow
    python build.py

Windows: dist/ImageOverlay.exe      Linux: dist/ImageOverlay
"""

import os

import PyInstaller.__main__

HERE = os.path.dirname(os.path.abspath(__file__))

PyInstaller.__main__.run([
    os.path.join(HERE, "ImageOverlay.spec"),
    "--noconfirm",
    "--clean",
    "--distpath", os.path.join(HERE, "dist"),
    "--workpath", os.path.join(HERE, "build"),
])
