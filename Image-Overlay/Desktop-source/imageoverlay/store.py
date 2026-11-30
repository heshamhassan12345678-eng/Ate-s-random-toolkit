"""Saves the image history, opacity and overlay positions in a small JSON file."""

import json
import os
from pathlib import Path

from PySide6.QtCore import QStandardPaths

MAX_RECENTS = 500


class Store:
    def __init__(self):
        base = QStandardPaths.writableLocation(QStandardPaths.StandardLocation.AppConfigLocation)
        self.path = Path(base) / "settings.json"
        self.data = self._load()

    def _load(self) -> dict:
        try:
            data = json.loads(self.path.read_text(encoding="utf-8"))
            return data if isinstance(data, dict) else {}
        except (OSError, ValueError):
            return {}

    def save(self):
        try:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            tmp = self.path.with_suffix(".tmp")
            tmp.write_text(json.dumps(self.data, indent=1), encoding="utf-8")
            os.replace(tmp, self.path)
        except OSError:
            pass  # Settings are a convenience; the app keeps working without them.

    # ---- Image history (newest first) ----

    @property
    def recents(self) -> list[str]:
        items = self.data.get("recents", [])
        return [p for p in items if isinstance(p, str)]

    def add_recent(self, path: str):
        path = os.path.abspath(path)
        items = [path] + [p for p in self.recents if p != path]
        self.data["recents"] = items[:MAX_RECENTS]
        self.save()

    def remove_recent(self, path: str):
        self.data["recents"] = [p for p in self.recents if p != path]
        self.data.get("geometry", {}).pop(path, None)
        self.save()

    # ---- Opacity (percent) ----

    @property
    def opacity(self) -> int:
        try:
            return max(10, min(100, int(self.data.get("opacity", 100))))
        except (TypeError, ValueError):
            return 100

    @opacity.setter
    def opacity(self, value: int):
        self.data["opacity"] = max(10, min(100, int(value)))
        self.save()

    # ---- Last overlay position and size for each image ----

    def geometry(self, path: str):
        rect = self.data.get("geometry", {}).get(os.path.abspath(path))
        if isinstance(rect, list) and len(rect) == 4 and all(isinstance(v, int) for v in rect):
            return rect
        return None

    def set_geometry(self, path: str, x: int, y: int, w: int, h: int):
        self.data.setdefault("geometry", {})[os.path.abspath(path)] = [x, y, w, h]
        self.save()
