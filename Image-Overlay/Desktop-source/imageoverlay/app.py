"""Starts the app: home window, overlay, and a tray icon where the desktop has one."""

import os
import sys
from pathlib import Path

from PySide6.QtGui import QAction, QGuiApplication, QIcon
from PySide6.QtWidgets import QApplication, QMenu, QSystemTrayIcon

from . import VERSION, theme
from .home import HomeWindow
from .overlay import OverlayController
from .store import Store

ICON = Path(__file__).with_name("icon.png")


def prefer_x11_on_wayland():
    """Wayland doesn't let apps keep a window on top or move it themselves, so use XWayland when it's there."""
    if not sys.platform.startswith("linux") or os.environ.get("QT_QPA_PLATFORM"):
        return
    wayland = os.environ.get("WAYLAND_DISPLAY") or os.environ.get("XDG_SESSION_TYPE") == "wayland"
    if wayland and os.environ.get("DISPLAY"):
        os.environ["QT_QPA_PLATFORM"] = "xcb"


class ImageOverlayApp:
    def __init__(self, app: QApplication):
        self.app = app
        self.store = Store()
        theme.apply(app)

        self.overlay = OverlayController(self.store)
        self.home = HomeWindow(self.store)
        self.home.open_requested.connect(self.open_image)
        self.home.closeEvent = self._home_close_event
        self.overlay.home_requested.connect(self.show_home)
        self.overlay.closed.connect(self._overlay_closed)

        hints = QGuiApplication.styleHints()
        if hasattr(hints, "colorSchemeChanged"):
            hints.colorSchemeChanged.connect(self._theme_changed)

        self.tray = self._make_tray()

    def _make_tray(self):
        if not QSystemTrayIcon.isSystemTrayAvailable():
            return None
        tray = QSystemTrayIcon(QIcon(str(ICON)), self.app)
        tray.setToolTip("Image Overlay")
        menu = QMenu()
        show = QAction("Open Image Overlay", menu, triggered=lambda: self.show_home())
        self.edit_action = QAction("Edit overlay", menu, triggered=lambda: self.overlay.unlock())
        self.lock_action = QAction("Lock overlay", menu, triggered=lambda: self.overlay.lock())
        self.close_action = QAction("Close overlay", menu, triggered=lambda: self.overlay.close())
        quit_action = QAction("Quit", menu, triggered=lambda: self.app.quit())
        menu.addAction(show)
        menu.addSeparator()
        menu.addActions([self.edit_action, self.lock_action, self.close_action])
        menu.addSeparator()
        menu.addAction(quit_action)
        menu.aboutToShow.connect(self._update_tray_menu)
        tray.setContextMenu(menu)
        tray.activated.connect(self._tray_activated)
        self._tray_menu = menu  # Keep a reference so it isn't garbage collected.
        tray.show()
        return tray

    def _update_tray_menu(self):
        self.edit_action.setEnabled(self.overlay.is_locked)
        self.lock_action.setEnabled(self.overlay.is_open and not self.overlay.is_locked)
        self.close_action.setEnabled(self.overlay.is_open)

    def _tray_activated(self, reason):
        if reason == QSystemTrayIcon.ActivationReason.Trigger:
            if self.overlay.is_locked:
                self.overlay.unlock()
            else:
                self.show_home()

    def _theme_changed(self, *_):
        theme.apply(self.app)
        self.home.refresh()
        for window in (self.overlay.image, self.overlay.grip):
            window.update()

    def show_home(self):
        self.home.showNormal()
        self.home.raise_()
        self.home.activateWindow()

    def open_image(self, path: str):
        if self.overlay.open(path):
            self.store.add_recent(path)
            self.home.refresh()
            self.home.showMinimized()
        else:
            self.show_home()
            self.home.show_error(path)

    def _overlay_closed(self):
        if not self.home.isVisible():
            self.app.quit()

    def _home_close_event(self, event):
        if self.overlay.is_open:
            # Keep the overlay running; the toolbar's ⌂ button (or the tray icon) brings this window back.
            event.accept()
            self.home.hide()
        else:
            event.accept()
            self.app.quit()


def main():
    prefer_x11_on_wayland()
    QApplication.setApplicationName("ImageOverlay")
    QApplication.setApplicationDisplayName("Image Overlay")
    QApplication.setApplicationVersion(VERSION)
    QApplication.setDesktopFileName("image-overlay")
    app = QApplication(sys.argv)
    app.setQuitOnLastWindowClosed(False)
    app.setWindowIcon(QIcon(str(ICON)))

    main_app = ImageOverlayApp(app)
    files = [a for a in sys.argv[1:] if not a.startswith("-") and os.path.isfile(a)]
    if files:
        main_app.home.show()
        main_app.open_image(os.path.abspath(files[0]))
    else:
        main_app.show_home()
    return app.exec()
