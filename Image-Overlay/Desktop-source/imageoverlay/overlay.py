"""The floating image, its toolbar, and the corner grip.

Edit mode: drag the image to move it, scroll (or drag the bottom-right corner) to resize it,
and use the toolbar for opacity. After 2 seconds without using it, the overlay locks:
the toolbar hides and clicks pass through the image to the window underneath, so you can
draw over it. Double-click the small corner grip to unlock it again.
"""

import sys

from PySide6.QtCore import QElapsedTimer, QObject, QPoint, QRect, QSize, Qt, QTimer, Signal
from PySide6.QtGui import QColor, QCursor, QGuiApplication, QImageReader, QPainter, QPen, QPixmap
from PySide6.QtWidgets import QApplication, QFrame, QHBoxLayout, QLabel, QSlider, QToolButton, QWidget

from . import theme

LOCK_DELAY_MS = 2000
MIN_SIDE = 40
MAX_LOAD_SIDE = 4096
RESIZE_CORNER = 22
GAP = 6

OVERLAY_FLAGS = (
    Qt.WindowType.Tool
    | Qt.WindowType.FramelessWindowHint
    | Qt.WindowType.WindowStaysOnTopHint
)


def load_image(path: str):
    """Loads an image (respecting EXIF rotation), scaled down if it's huge. Returns QPixmap or None."""
    reader = QImageReader(path)
    reader.setAutoTransform(True)
    size = reader.size()
    if size.isValid() and max(size.width(), size.height()) > MAX_LOAD_SIDE:
        reader.setScaledSize(size.scaled(MAX_LOAD_SIDE, MAX_LOAD_SIDE, Qt.AspectRatioMode.KeepAspectRatio))
    image = reader.read()
    if image.isNull():
        return None
    return QPixmap.fromImage(image)


def set_click_through(widget: QWidget, on: bool):
    """Makes a window ignore the mouse so clicks reach the window underneath, without re-creating it."""
    flags = widget.windowFlags()
    flags = (flags | Qt.WindowType.WindowTransparentForInput) if on else (
        flags & ~Qt.WindowType.WindowTransparentForInput
    )
    widget.overrideWindowFlags(flags)
    handle = widget.windowHandle()
    if handle is not None:
        handle.setFlags(flags)
    if sys.platform == "win32":
        _win_set_click_through(int(widget.winId()), on)


def _win_set_click_through(hwnd: int, on: bool):
    """Windows: make sure the extended styles are set too (WS_EX_LAYERED | WS_EX_TRANSPARENT)."""
    import ctypes

    user32 = ctypes.windll.user32
    get_style = getattr(user32, "GetWindowLongPtrW", user32.GetWindowLongW)
    set_style = getattr(user32, "SetWindowLongPtrW", user32.SetWindowLongW)
    get_style.restype = ctypes.c_ssize_t
    get_style.argtypes = [ctypes.c_void_p, ctypes.c_int]
    set_style.restype = ctypes.c_ssize_t
    set_style.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_ssize_t]

    gwl_exstyle, ws_ex_transparent, ws_ex_layered = -20, 0x20, 0x80000
    style = get_style(hwnd, gwl_exstyle)
    style = (style | ws_ex_transparent | ws_ex_layered) if on else (style & ~ws_ex_transparent)
    set_style(hwnd, gwl_exstyle, style)


class ImageWindow(QWidget):
    """The image itself. Its size always keeps the image's aspect ratio."""

    def __init__(self, controller: "OverlayController"):
        super().__init__(None, OVERLAY_FLAGS)
        self.controller = controller
        self.setAttribute(Qt.WidgetAttribute.WA_ShowWithoutActivating)
        self.setMouseTracking(True)
        self.setWindowTitle("Image Overlay")
        self.source = QPixmap()
        self.editing = True
        self._scaled = QPixmap()
        self._mode = None  # "move" or "resize" while a mouse button is held
        self._press_global = QPoint()
        self._press_geometry = QRect()

    @property
    def aspect(self) -> float:
        if self.source.isNull() or self.source.height() == 0:
            return 1.0
        return self.source.width() / self.source.height()

    def set_image(self, pixmap: QPixmap):
        self.source = pixmap
        self._scaled = QPixmap()
        self.update()

    def set_editing(self, editing: bool):
        self.editing = editing
        self.setCursor(Qt.CursorShape.SizeAllCursor if editing else Qt.CursorShape.ArrowCursor)
        self.update()

    def resizeEvent(self, event):
        self._scaled = QPixmap()
        super().resizeEvent(event)

    def paintEvent(self, event):
        painter = QPainter(self)
        if not self.source.isNull():
            dpr = self.devicePixelRatioF()
            target = QSize(round(self.width() * dpr), round(self.height() * dpr))
            if self._scaled.isNull() or self._scaled.size() != target:
                self._scaled = self.source.scaled(
                    target, Qt.AspectRatioMode.IgnoreAspectRatio, Qt.TransformationMode.SmoothTransformation
                )
                self._scaled.setDevicePixelRatio(dpr)
            painter.drawPixmap(0, 0, self._scaled)

        if self.editing:
            accent = theme.current().accent
            painter.setRenderHint(QPainter.RenderHint.Antialiasing)
            painter.setPen(QPen(accent, 2))
            painter.drawRect(self.rect().adjusted(1, 1, -1, -1))
            # Resize corner (bottom-right)
            painter.setPen(Qt.PenStyle.NoPen)
            painter.setBrush(accent)
            w, h = self.width(), self.height()
            painter.drawPolygon([QPoint(w, h - RESIZE_CORNER), QPoint(w, h), QPoint(w - RESIZE_CORNER, h)])

    def _in_resize_corner(self, pos: QPoint) -> bool:
        return pos.x() >= self.width() - RESIZE_CORNER and pos.y() >= self.height() - RESIZE_CORNER

    def mousePressEvent(self, event):
        if event.button() == Qt.MouseButton.LeftButton and self.editing:
            pos = event.position().toPoint()
            self._mode = "resize" if self._in_resize_corner(pos) else "move"
            self._press_global = event.globalPosition().toPoint()
            self._press_geometry = self.geometry()
        self.controller.touch()

    def mouseMoveEvent(self, event):
        if not self.editing:
            return
        global_pos = event.globalPosition().toPoint()
        delta = global_pos - self._press_global
        if self._mode == "move":
            self.move(self._press_geometry.topLeft() + delta)
            self.controller.follow()
            self.controller.touch()
        elif self._mode == "resize":
            start = self._press_geometry
            width = max(start.width() + delta.x(), round((start.height() + delta.y()) * self.aspect))
            self.controller.set_image_size(width, anchor=start.topLeft())
            self.controller.touch()
        else:
            pos = event.position().toPoint()
            self.setCursor(
                Qt.CursorShape.SizeFDiagCursor if self._in_resize_corner(pos) else Qt.CursorShape.SizeAllCursor
            )

    def mouseReleaseEvent(self, event):
        if self._mode is not None:
            self._mode = None
            self.controller.remember_geometry()
        self.controller.touch()

    def wheelEvent(self, event):
        if not self.editing:
            return
        steps = event.angleDelta().y() / 120
        if steps:
            self.controller.scale_around(1.1 ** steps, event.globalPosition().toPoint())
        self.controller.touch()

    def keyPressEvent(self, event):
        key = event.key()
        step = 10 if event.modifiers() & Qt.KeyboardModifier.ShiftModifier else 1
        moves = {
            Qt.Key.Key_Left: QPoint(-step, 0),
            Qt.Key.Key_Right: QPoint(step, 0),
            Qt.Key.Key_Up: QPoint(0, -step),
            Qt.Key.Key_Down: QPoint(0, step),
        }
        if key == Qt.Key.Key_Escape:
            self.controller.close()
        elif key in moves and self.editing:
            self.move(self.pos() + moves[key])
            self.controller.follow()
            self.controller.remember_geometry()
        elif key in (Qt.Key.Key_Plus, Qt.Key.Key_Equal) and self.editing:
            self.controller.scale_around(1.1, self.geometry().center())
        elif key == Qt.Key.Key_Minus and self.editing:
            self.controller.scale_around(1 / 1.1, self.geometry().center())
        else:
            super().keyPressEvent(event)
            return
        self.controller.touch()


class DragHandle(QLabel):
    """The "IMG" area on the toolbar: drag it to move the whole overlay."""

    def __init__(self, controller: "OverlayController"):
        super().__init__("IMG")
        self.controller = controller
        self.setObjectName("dragHandle")
        self.setCursor(Qt.CursorShape.SizeAllCursor)
        self.setToolTip("Drag to move the image")
        self._last = None

    def mousePressEvent(self, event):
        if event.button() == Qt.MouseButton.LeftButton:
            self._last = event.globalPosition().toPoint()
        self.controller.touch()

    def mouseMoveEvent(self, event):
        if self._last is not None:
            now = event.globalPosition().toPoint()
            self.controller.move_by(now - self._last)
            self._last = now
            self.controller.touch()

    def mouseReleaseEvent(self, event):
        self._last = None
        self.controller.remember_geometry()
        self.controller.touch()


class ToolbarWindow(QWidget):
    """Fixed-size toolbar that floats next to the image and never scales with it."""

    def __init__(self, controller: "OverlayController"):
        super().__init__(None, OVERLAY_FLAGS)
        self.controller = controller
        self.setAttribute(Qt.WidgetAttribute.WA_TranslucentBackground)
        self.setAttribute(Qt.WidgetAttribute.WA_ShowWithoutActivating)

        panel = QFrame(self)
        panel.setObjectName("toolbarPanel")
        outer = QHBoxLayout(self)
        outer.setContentsMargins(0, 0, 0, 0)
        outer.addWidget(panel)

        row = QHBoxLayout(panel)
        row.setContentsMargins(6, 4, 6, 4)
        row.setSpacing(4)

        row.addWidget(DragHandle(controller))

        opacity_icon = QLabel("◐")
        opacity_icon.setToolTip("Image opacity")
        row.addWidget(opacity_icon)

        self.slider = QSlider(Qt.Orientation.Horizontal)
        self.slider.setRange(10, 100)
        self.slider.setFixedWidth(130)
        self.slider.setToolTip("Image opacity")
        self.slider.valueChanged.connect(self._opacity_changed)
        self.slider.sliderReleased.connect(controller.touch)
        row.addWidget(self.slider)

        self.value = QLabel("100%")
        self.value.setFixedWidth(40)
        row.addWidget(self.value)

        lock = QToolButton()
        lock.setObjectName("lockButton")
        lock.setText("Lock")
        lock.setToolTip("Lock now: clicks go through the image (double-click the corner grip to unlock)")
        lock.clicked.connect(lambda: controller.lock())
        row.addWidget(lock)

        home = QToolButton()
        home.setText("⌂")
        home.setToolTip("Open the Image Overlay window")
        home.clicked.connect(lambda: controller.home_requested.emit())
        row.addWidget(home)

        close = QToolButton()
        close.setObjectName("closeButton")
        close.setText("×")
        close.setToolTip("Close the overlay")
        close.clicked.connect(lambda: controller.close())
        row.addWidget(close)

        self.adjustSize()
        self.setFixedSize(self.sizeHint())

    def set_opacity(self, percent: int):
        self.slider.blockSignals(True)
        self.slider.setValue(percent)
        self.slider.blockSignals(False)
        self.value.setText(f"{percent}%")

    def _opacity_changed(self, percent: int):
        self.value.setText(f"{percent}%")
        self.controller.set_opacity(percent)
        self.controller.touch()

    def enterEvent(self, event):
        # Moving the mouse onto the toolbar gives you time to use it.
        self.controller.touch()
        super().enterEvent(event)

    def mousePressEvent(self, event):
        self.controller.touch()
        super().mousePressEvent(event)


class GripWindow(QWidget):
    """The small corner grip that stays clickable while the image lets clicks through."""

    SIZE = 32

    def __init__(self, controller: "OverlayController"):
        super().__init__(None, OVERLAY_FLAGS | Qt.WindowType.WindowDoesNotAcceptFocus)
        self.controller = controller
        self.setAttribute(Qt.WidgetAttribute.WA_TranslucentBackground)
        self.setAttribute(Qt.WidgetAttribute.WA_ShowWithoutActivating)
        self.setFixedSize(self.SIZE, self.SIZE)
        self.setCursor(Qt.CursorShape.PointingHandCursor)
        self.setToolTip("Double-click to edit or move the image")
        self._last_click = QElapsedTimer()

    def paintEvent(self, event):
        c = theme.current()
        painter = QPainter(self)
        painter.setRenderHint(QPainter.RenderHint.Antialiasing)
        painter.setPen(QPen(QColor(c.text.red(), c.text.green(), c.text.blue(), 60), 1))
        painter.setBrush(c.surface)
        painter.drawRoundedRect(self.rect().adjusted(1, 1, -1, -1), 9, 9)
        painter.setPen(c.text)
        font = painter.font()
        font.setPointSizeF(13)
        painter.setFont(font)
        painter.drawText(self.rect(), Qt.AlignmentFlag.AlignCenter, "↗")

    def mousePressEvent(self, event):
        # Count the clicks ourselves, so a double-click works even where the system doesn't report one.
        if event.button() != Qt.MouseButton.LeftButton:
            return
        if self._last_click.isValid() and self._last_click.elapsed() <= QApplication.doubleClickInterval():
            self._last_click.invalidate()
            self.controller.unlock()
        else:
            self._last_click.start()

    def mouseDoubleClickEvent(self, event):
        self._last_click.invalidate()
        self.controller.unlock()


class OverlayController(QObject):
    """Keeps the image, toolbar and grip together and handles locking."""

    closed = Signal()
    home_requested = Signal()

    def __init__(self, store):
        super().__init__()
        self.store = store
        self.path = None
        self.editing = False
        self.image = ImageWindow(self)
        self.toolbar = ToolbarWindow(self)
        self.grip = GripWindow(self)
        self.toolbar.set_opacity(store.opacity)
        self.lock_timer = QTimer(self)
        self.lock_timer.setSingleShot(True)
        self.lock_timer.setInterval(LOCK_DELAY_MS)
        self.lock_timer.timeout.connect(self._lock_timeout)

    @property
    def is_open(self) -> bool:
        return self.path is not None

    @property
    def is_locked(self) -> bool:
        return self.is_open and not self.editing

    # ---- Open / close ----

    def open(self, path: str) -> bool:
        pixmap = load_image(path)
        if pixmap is None:
            return False
        if self.is_open:
            self.remember_geometry()
        self.path = path
        self.image.set_image(pixmap)
        self.image.setWindowOpacity(self.store.opacity / 100)
        self.toolbar.set_opacity(self.store.opacity)
        self.image.setGeometry(self._initial_geometry(path, pixmap.size()))
        self.image.show()
        self.unlock()
        self.image.activateWindow()
        return True

    def close(self):
        if not self.is_open:
            return
        self.remember_geometry()
        self.lock_timer.stop()
        if not self.editing:
            set_click_through(self.image, False)
        for window in (self.image, self.toolbar, self.grip):
            window.hide()
        self.path = None
        self.editing = False
        self.closed.emit()

    def _initial_geometry(self, path: str, size: QSize) -> QRect:
        saved = self.store.geometry(path)
        if saved:
            rect = QRect(*saved)
            if any(screen.availableGeometry().intersects(rect) for screen in QGuiApplication.screens()):
                rect.setHeight(max(1, round(rect.width() / (size.width() / size.height()))))
                return rect
        screen = QGuiApplication.screenAt(QCursor.pos()) or QGuiApplication.primaryScreen()
        area = screen.availableGeometry()
        fitted = size.scaled(
            min(size.width(), int(area.width() * 0.6)),
            min(size.height(), int(area.height() * 0.6)),
            Qt.AspectRatioMode.KeepAspectRatio,
        )
        if min(fitted.width(), fitted.height()) < MIN_SIDE:
            fitted = size.scaled(MIN_SIDE * 4, MIN_SIDE * 4, Qt.AspectRatioMode.KeepAspectRatio)
        rect = QRect(QPoint(0, 0), fitted)
        rect.moveCenter(area.center())
        return rect

    # ---- Edit mode / locked mode ----

    def touch(self):
        """Any interaction: restart the 2-second countdown to locking."""
        if self.is_open and self.editing:
            self.lock_timer.start()

    def _lock_timeout(self):
        if QApplication.mouseButtons() != Qt.MouseButton.NoButton:
            self.lock_timer.start()  # Still dragging something; wait.
            return
        self.lock()

    def lock(self):
        if not self.is_open or not self.editing:
            return
        self.lock_timer.stop()
        self.editing = False
        self.remember_geometry()
        self.toolbar.hide()
        self.image.set_editing(False)
        set_click_through(self.image, True)
        self.follow()
        self.grip.show()
        self.grip.raise_()

    def unlock(self):
        if not self.is_open:
            return
        if not self.editing:
            set_click_through(self.image, False)
        self.editing = True
        self.grip.hide()
        self.image.set_editing(True)
        self.follow()
        self.toolbar.show()
        self.toolbar.raise_()
        self.touch()

    # ---- Moving and resizing ----

    def move_by(self, delta: QPoint):
        self.image.move(self.image.pos() + delta)
        self.follow()

    def set_image_size(self, width: int, anchor: QPoint):
        area = self._screen_area()
        max_width = max(MIN_SIDE, int(min(area.width() * 3, area.height() * 3 * self.image.aspect)))
        width = max(int(MIN_SIDE * max(1.0, self.image.aspect)), min(width, max_width))
        height = max(1, round(width / self.image.aspect))
        self.image.setGeometry(QRect(anchor, QSize(width, height)))
        self.follow()

    def scale_around(self, factor: float, point: QPoint):
        """Resizes the image while keeping the spot under the mouse in place."""
        geo = self.image.geometry()
        old_width = geo.width()
        self.set_image_size(round(old_width * factor), geo.topLeft())
        real = self.image.width() / old_width
        x = point.x() - round((point.x() - geo.x()) * real)
        y = point.y() - round((point.y() - geo.y()) * real)
        self.image.move(x, y)
        self.follow()
        self.remember_geometry()

    def set_opacity(self, percent: int):
        self.image.setWindowOpacity(percent / 100)
        self.store.opacity = percent

    def follow(self):
        """Places the toolbar above the image (or below it) and the grip on its top-right corner."""
        geo = self.image.frameGeometry()
        area = self._screen_area()

        tb = self.toolbar.size()
        x = min(max(geo.left(), area.left()), area.right() - tb.width() + 1)
        y = geo.top() - tb.height() - GAP
        if y < area.top():
            y = geo.bottom() + GAP
            if y + tb.height() > area.bottom():
                y = max(geo.top(), area.top()) + GAP
        self.toolbar.move(x, y)

        g = self.grip.size()
        gx = min(max(geo.right() - g.width() + 8, area.left()), area.right() - g.width() + 1)
        gy = min(max(geo.top() - 8, area.top()), area.bottom() - g.height() + 1)
        self.grip.move(gx, gy)

    def remember_geometry(self):
        if self.path:
            geo = self.image.geometry()
            self.store.set_geometry(self.path, geo.x(), geo.y(), geo.width(), geo.height())

    def _screen_area(self) -> QRect:
        screen = QGuiApplication.screenAt(self.image.geometry().center()) or QGuiApplication.primaryScreen()
        return screen.availableGeometry()
