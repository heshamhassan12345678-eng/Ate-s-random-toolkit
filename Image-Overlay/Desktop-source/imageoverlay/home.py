"""The main window: an Add button and every image you've opened, newest first."""

import os

from PySide6.QtCore import QSize, Qt, QTimer, QUrl, Signal
from PySide6.QtGui import QDesktopServices, QIcon, QImageReader, QPainter, QPainterPath, QPixmap
from PySide6.QtWidgets import (
    QFileDialog,
    QHBoxLayout,
    QLabel,
    QListWidget,
    QListWidgetItem,
    QMenu,
    QMessageBox,
    QPushButton,
    QStackedWidget,
    QVBoxLayout,
    QWidget,
)

from . import theme

THUMB = 112
PATH_ROLE = Qt.ItemDataRole.UserRole


def image_filter() -> str:
    formats = sorted({bytes(f).decode() for f in QImageReader.supportedImageFormats()})
    patterns = " ".join(f"*.{f}" for f in formats)
    return f"Images ({patterns});;All files (*)"


def is_image_file(path: str) -> bool:
    suffix = os.path.splitext(path)[1].lower().lstrip(".")
    return suffix in {bytes(f).decode().lower() for f in QImageReader.supportedImageFormats()}


def make_thumbnail(path: str, dpr: float) -> QPixmap | None:
    """Square, center-cropped, rounded thumbnail; decoded small so big photos stay fast."""
    side = round(THUMB * dpr)
    reader = QImageReader(path)
    reader.setAutoTransform(True)
    size = reader.size()
    if size.isValid() and size.width() > 0 and size.height() > 0:
        scale = max(side / size.width(), side / size.height())
        if scale < 1:
            reader.setScaledSize(QSize(max(1, round(size.width() * scale)), max(1, round(size.height() * scale))))
    image = reader.read()
    if image.isNull():
        return None
    image = image.scaled(
        side, side, Qt.AspectRatioMode.KeepAspectRatioByExpanding, Qt.TransformationMode.SmoothTransformation
    )
    x = (image.width() - side) // 2
    y = (image.height() - side) // 2
    image = image.copy(x, y, side, side)

    result = QPixmap(side, side)
    result.fill(Qt.GlobalColor.transparent)
    painter = QPainter(result)
    painter.setRenderHint(QPainter.RenderHint.Antialiasing)
    clip = QPainterPath()
    clip.addRoundedRect(0, 0, side, side, 12 * dpr, 12 * dpr)
    painter.setClipPath(clip)
    painter.drawImage(0, 0, image)
    painter.end()
    result.setDevicePixelRatio(dpr)
    return result


def placeholder(dpr: float, text: str) -> QPixmap:
    c = theme.current()
    side = round(THUMB * dpr)
    result = QPixmap(side, side)
    result.fill(Qt.GlobalColor.transparent)
    painter = QPainter(result)
    painter.setRenderHint(QPainter.RenderHint.Antialiasing)
    painter.setPen(Qt.PenStyle.NoPen)
    painter.setBrush(c.thumbnail)
    painter.drawRoundedRect(0, 0, side, side, 12 * dpr, 12 * dpr)
    painter.setPen(c.text_secondary)
    font = painter.font()
    font.setPointSizeF(10 * dpr)
    painter.setFont(font)
    painter.drawText(result.rect(), Qt.AlignmentFlag.AlignCenter, text)
    painter.end()
    result.setDevicePixelRatio(dpr)
    return result


class HomeWindow(QWidget):
    open_requested = Signal(str)

    def __init__(self, store):
        super().__init__()
        self.store = store
        self.setObjectName("home")
        self.setWindowTitle("Image Overlay")
        self.setAcceptDrops(True)
        self.resize(760, 560)
        self.setMinimumSize(420, 380)
        self._pending = []
        self._thumb_timer = QTimer(self)
        self._thumb_timer.setInterval(0)
        self._thumb_timer.timeout.connect(self._load_some_thumbnails)

        page = QVBoxLayout(self)
        page.setContentsMargins(24, 22, 24, 20)
        page.setSpacing(16)

        header = QHBoxLayout()
        title = QLabel("Image Overlay")
        title.setObjectName("title")
        header.addWidget(title, 1)
        add = QPushButton("+")
        add.setObjectName("addButton")
        add.setFixedSize(54, 54)
        add.setToolTip("Add an image")
        add.setCursor(Qt.CursorShape.PointingHandCursor)
        add.clicked.connect(self.choose_image)
        header.addWidget(add)
        page.addLayout(header)

        card = QWidget()
        card.setObjectName("card")
        card.setAttribute(Qt.WidgetAttribute.WA_StyledBackground)
        card_layout = QVBoxLayout(card)
        card_layout.setContentsMargins(12, 12, 12, 12)

        self.stack = QStackedWidget()
        self.list = QListWidget()
        self.list.setObjectName("images")
        self.list.setViewMode(QListWidget.ViewMode.IconMode)
        self.list.setIconSize(QSize(THUMB, THUMB))
        self.list.setGridSize(QSize(THUMB + 28, THUMB + 44))
        self.list.setResizeMode(QListWidget.ResizeMode.Adjust)
        self.list.setMovement(QListWidget.Movement.Static)
        self.list.setUniformItemSizes(True)
        self.list.setWordWrap(False)
        self.list.setTextElideMode(Qt.TextElideMode.ElideMiddle)
        self.list.setContextMenuPolicy(Qt.ContextMenuPolicy.CustomContextMenu)
        self.list.customContextMenuRequested.connect(self._context_menu)
        self.list.itemClicked.connect(self._item_opened)
        self.stack.addWidget(self.list)

        empty = QWidget()
        empty_layout = QVBoxLayout(empty)
        empty_layout.addStretch(1)
        empty_title = QLabel("No images yet")
        empty_title.setObjectName("emptyTitle")
        empty_title.setAlignment(Qt.AlignmentFlag.AlignCenter)
        empty_hint = QLabel("Click + to choose your first image, or drop one here")
        empty_hint.setObjectName("emptyHint")
        empty_hint.setAlignment(Qt.AlignmentFlag.AlignCenter)
        empty_layout.addWidget(empty_title)
        empty_layout.addWidget(empty_hint)
        empty_layout.addStretch(1)
        self.stack.addWidget(empty)

        card_layout.addWidget(self.stack)
        page.addWidget(card, 1)

        help_text = QLabel(
            "Click an image to float it above your other windows. Drag it to move it, scroll to resize it "
            "(or drag its bottom-right corner); the toolbar stays the same size. After 2 seconds the toolbar "
            "hides and clicks pass through the image, so you can draw underneath. "
            "Double-click the small corner grip to edit or move it again."
        )
        help_text.setObjectName("help")
        help_text.setWordWrap(True)
        page.addWidget(help_text)

        self.refresh()

    # ---- History list ----

    def refresh(self):
        self._thumb_timer.stop()
        self.list.clear()
        self._pending = []
        recents = self.store.recents
        self.stack.setCurrentIndex(0 if recents else 1)
        dpr = self.devicePixelRatioF()
        loading = placeholder(dpr, "")
        for path in recents:
            item = QListWidgetItem(QIcon(loading), os.path.basename(path))
            item.setData(PATH_ROLE, path)
            item.setToolTip(path)
            item.setSizeHint(self.list.gridSize())
            self.list.addItem(item)
            self._pending.append(item)
        self._thumb_timer.start()

    def _load_some_thumbnails(self):
        """Decodes a few thumbnails per event-loop pass so a long history stays responsive."""
        dpr = self.devicePixelRatioF()
        for _ in range(4):
            if not self._pending:
                self._thumb_timer.stop()
                return
            item = self._pending.pop(0)
            path = item.data(PATH_ROLE)
            if not os.path.exists(path):
                item.setIcon(QIcon(placeholder(dpr, "Missing")))
                item.setToolTip(f"{path}\n(file not found)")
                continue
            thumb = make_thumbnail(path, dpr)
            item.setIcon(QIcon(thumb if thumb is not None else placeholder(dpr, "Can't read")))

    def _item_opened(self, item: QListWidgetItem):
        self.open_path(item.data(PATH_ROLE))

    def _context_menu(self, pos):
        item = self.list.itemAt(pos)
        if item is None:
            return
        path = item.data(PATH_ROLE)
        menu = QMenu(self)
        menu.addAction("Open", lambda: self.open_path(path))
        folder = menu.addAction(
            "Show in folder",
            lambda: QDesktopServices.openUrl(QUrl.fromLocalFile(os.path.dirname(path))),
        )
        folder.setEnabled(os.path.isdir(os.path.dirname(path)))
        menu.addSeparator()
        menu.addAction("Remove from list", lambda: self._remove(path))
        menu.exec(self.list.viewport().mapToGlobal(pos))

    def _remove(self, path: str):
        self.store.remove_recent(path)
        self.refresh()

    # ---- Opening images ----

    def choose_image(self):
        recents = self.store.recents
        start = os.path.dirname(recents[0]) if recents else os.path.expanduser("~")
        path, _ = QFileDialog.getOpenFileName(self, "Choose an image", start, image_filter())
        if path:
            self.open_path(path)

    def open_path(self, path: str):
        if not os.path.exists(path):
            answer = QMessageBox.question(
                self,
                "Image not found",
                f"This image was moved or deleted:\n{path}\n\nRemove it from the list?",
            )
            if answer == QMessageBox.StandardButton.Yes:
                self._remove(path)
            return
        self.open_requested.emit(path)

    def show_error(self, path: str):
        QMessageBox.warning(self, "Can't open image", f"This file couldn't be opened as an image:\n{path}")

    # ---- Drag and drop ----

    def dragEnterEvent(self, event):
        if any(url.isLocalFile() and is_image_file(url.toLocalFile()) for url in event.mimeData().urls()):
            event.acceptProposedAction()

    def dropEvent(self, event):
        paths = [u.toLocalFile() for u in event.mimeData().urls() if u.isLocalFile()]
        images = [p for p in paths if is_image_file(p)]
        # Add every dropped image to the history, and open the first one.
        for path in reversed(images[1:]):
            self.store.add_recent(path)
        if images:
            self.open_path(images[0])
        self.refresh()
