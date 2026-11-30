# PyInstaller build recipe for Image Overlay (used by build.py). Works on Windows and Linux.
import os

HERE = os.path.abspath(SPECPATH)
ICON = os.path.join(HERE, "imageoverlay", "icon.png")

# Parts of Qt this app never uses. Leaving them out makes the download much smaller.
DROP = (
    "Qt6Network", "Qt6Pdf", "qpdf",              # networking and PDF
    "opengl32sw",                                 # Windows software OpenGL (the app draws without OpenGL)
    "platformthemes/libqgtk3", "libgtk-3", "libgdk-3",  # GTK theme bridge (Qt's own dialogs are used)
    "platforms/libqeglfs", "platforms/libqlinuxfb", "platforms/libqminimal",
    "platforms/libqvnc", "platforms/libqvkkhrdisplay", "egldeviceintegrations/",
    "plugins/generic/",                           # kiosk / framebuffer input plugins
)

a = Analysis(
    [os.path.join(HERE, "run.py")],
    pathex=[HERE],
    datas=[(ICON, "imageoverlay")],
    excludes=[
        "tkinter",
        "PySide6.QtNetwork", "PySide6.QtQml", "PySide6.QtQuick", "PySide6.QtOpenGL",
        "PySide6.QtSql", "PySide6.QtTest", "PySide6.QtXml", "PySide6.QtDBus",
    ],
)


def keep(entry):
    name = entry[0].replace("\\", "/")
    return not any(part in name for part in DROP)


a.binaries = [b for b in a.binaries if keep(b)]
a.datas = [d for d in a.datas if keep(d)]

pyz = PYZ(a.pure)

exe = EXE(
    pyz,
    a.scripts,
    a.binaries,
    a.datas,
    [],
    name="ImageOverlay",
    icon=ICON,
    console=False,
    upx=False,
)
