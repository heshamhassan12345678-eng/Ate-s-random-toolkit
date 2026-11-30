# Image Overlay for Windows and Linux — source

The desktop version of Image Overlay: float an image above your other windows as a drawing or tracing reference.
Written in Python with Qt (PySide6).

## Run it from source

```
pip install -r requirements.txt
python run.py                 # or: python run.py path/to/image.png
```

## Build a single-file app

```
pip install -r requirements.txt pyinstaller pillow
python build.py
```

The result is `dist/ImageOverlay.exe` on Windows or `dist/ImageOverlay` on Linux.
Build on the system you're building for (a Windows build has to be made on Windows).
`ImageOverlay.spec` holds the build settings and leaves out parts of Qt the app doesn't use.

On Linux, install Qt's X11 libraries before building so they get bundled into the app:

```
sudo apt install libxcb-cursor0 libxkbcommon-x11-0 libxcb-icccm4 libxcb-image0 libxcb-keysyms1 \
  libxcb-render-util0 libxcb-xinerama0 libxcb-xkb1 libxcb-shape0 libxcb-randr0 libegl1
```

## Files

| File | What it does |
| --- | --- |
| `run.py` | Starts the app |
| `imageoverlay/app.py` | App startup, tray icon, switching between the home window and the overlay |
| `imageoverlay/home.py` | Home window: Add button, image history, drag and drop |
| `imageoverlay/overlay.py` | The floating image, toolbar, corner grip, and click-through lock |
| `imageoverlay/store.py` | Saves the history, opacity and overlay positions |
| `imageoverlay/theme.py` | Light and dark colors |
| `packaging/linux/install.sh` | Adds the Linux build to the app menu |

## How click-through works

The image window gets Qt's `WindowTransparentForInput` flag when it locks. On Windows that sets
`WS_EX_LAYERED | WS_EX_TRANSPARENT`; on Linux (X11) it gives the window an empty input shape.
Either way, mouse clicks go to the window underneath. The corner grip is a separate small window that
stays clickable, so you can unlock the image again.

On Linux the app runs through X11 (XWayland on Wayland desktops), because Wayland doesn't let apps keep
a window on top or place it themselves.

Settings are stored in `%LOCALAPPDATA%\ImageOverlay\settings.json` on Windows and
`~/.config/ImageOverlay/settings.json` on Linux.
