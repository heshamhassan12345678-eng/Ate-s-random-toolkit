"""Light and dark colors (the same ones as the Android app), following the system setting."""

from dataclasses import dataclass

from PySide6.QtCore import Qt
from PySide6.QtGui import QColor, QGuiApplication, QPalette


@dataclass(frozen=True)
class Colors:
    page: QColor
    surface: QColor
    text: QColor
    text_secondary: QColor
    thumbnail: QColor
    accent: QColor
    on_accent: QColor


LIGHT = Colors(
    page=QColor(247, 247, 250),
    surface=QColor(255, 255, 255),
    text=QColor(36, 38, 44),
    text_secondary=QColor(112, 115, 123),
    thumbnail=QColor(235, 236, 240),
    accent=QColor(54, 75, 135),
    on_accent=QColor(255, 255, 255),
)

DARK = Colors(
    page=QColor(20, 21, 26),
    surface=QColor(39, 41, 49),
    text=QColor(244, 245, 248),
    text_secondary=QColor(174, 177, 187),
    thumbnail=QColor(29, 31, 38),
    accent=QColor(116, 145, 220),
    on_accent=QColor(255, 255, 255),
)


def is_dark() -> bool:
    hints = QGuiApplication.styleHints()
    return hasattr(hints, "colorScheme") and hints.colorScheme() == Qt.ColorScheme.Dark


def current() -> Colors:
    return DARK if is_dark() else LIGHT


def apply(app) -> Colors:
    """Sets the palette and style sheet for the whole app and returns the colors used."""
    c = current()
    app.setStyle("Fusion")

    palette = QPalette()
    palette.setColor(QPalette.ColorRole.Window, c.page)
    palette.setColor(QPalette.ColorRole.WindowText, c.text)
    palette.setColor(QPalette.ColorRole.Base, c.surface)
    palette.setColor(QPalette.ColorRole.AlternateBase, c.thumbnail)
    palette.setColor(QPalette.ColorRole.Text, c.text)
    palette.setColor(QPalette.ColorRole.Button, c.surface)
    palette.setColor(QPalette.ColorRole.ButtonText, c.text)
    palette.setColor(QPalette.ColorRole.Highlight, c.accent)
    palette.setColor(QPalette.ColorRole.HighlightedText, c.on_accent)
    palette.setColor(QPalette.ColorRole.ToolTipBase, c.surface)
    palette.setColor(QPalette.ColorRole.ToolTipText, c.text)
    palette.setColor(QPalette.ColorRole.PlaceholderText, c.text_secondary)
    app.setPalette(palette)

    app.setStyleSheet(f"""
        #home {{ background: {c.page.name()}; }}
        #title {{ color: {c.text.name()}; font-size: 22pt; font-weight: 700; }}
        #help, #emptyHint {{ color: {c.text_secondary.name()}; }}
        #emptyTitle {{ color: {c.text.name()}; font-size: 13pt; font-weight: 700; }}
        #card {{ background: {c.surface.name()}; border-radius: 18px; }}
        #addButton {{
            background: {c.accent.name()}; color: {c.on_accent.name()};
            border: none; border-radius: 16px; font-size: 22pt; padding-bottom: 4px;
        }}
        #addButton:hover {{ background: {c.accent.lighter(115).name()}; }}
        #addButton:pressed {{ background: {c.accent.darker(115).name()}; }}
        QListWidget#images {{
            background: transparent; border: none; color: {c.text.name()}; outline: 0;
        }}
        QListWidget#images::item {{ border-radius: 12px; padding: 6px; }}
        QListWidget#images::item:hover {{ background: {c.thumbnail.name()}; }}
        QListWidget#images::item:selected {{ background: {c.thumbnail.name()}; color: {c.text.name()}; }}

        #toolbarPanel {{
            background: {_rgba(c.surface, 240)}; border-radius: 14px;
            border: 1px solid {_rgba(c.text, 40)};
        }}
        #toolbarPanel QLabel {{ color: {c.text.name()}; }}
        #dragHandle {{ font-weight: 700; font-size: 9pt; padding: 0 6px; }}
        #toolbarPanel QToolButton {{
            color: {c.text.name()}; background: transparent; border: none;
            border-radius: 10px; min-width: 30px; min-height: 30px; font-size: 13pt;
        }}
        #toolbarPanel QToolButton:hover {{ background: {_rgba(c.text, 30)}; }}
        #toolbarPanel QToolButton#lockButton {{ font-size: 9pt; font-weight: 700; padding: 0 8px; }}
        #toolbarPanel QToolButton#closeButton:hover {{ background: #d9534f; color: white; }}
    """)
    return c


def _rgba(color: QColor, alpha: int) -> str:
    return f"rgba({color.red()}, {color.green()}, {color.blue()}, {alpha})"
