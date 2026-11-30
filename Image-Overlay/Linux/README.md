# Image Overlay for Linux

Float any image above your other windows, so you can use it as a drawing or tracing reference.

> **⚠️ Untested:** this version hasn't been tested on a real Linux desktop yet, only on a virtual display.
> It might not work at all on some distros or desktops. If it doesn't work for you, use it at your own risk
> or try the Windows or Android version.

## Download

[ImageOverlay-Linux-v1.0-x86_64.tar.gz](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/image-overlay-desktop-v1.0/ImageOverlay-Linux-v1.0-x86_64.tar.gz): the app (64-bit), with an install script.
The source code is in [`Desktop-source`](../Desktop-source/), shared with the Windows version.

## Features

**Overlay**
- Shows a picture above all your other windows
- Drag the image to move it, scroll the mouse wheel to resize it (or drag its bottom-right corner)
- Opacity slider to make the image see-through (10–100%)
- The toolbar stays the same size when you resize the image

**Drawing mode (click-through)**
- After 2 seconds without using the overlay, it locks: the toolbar hides and clicks go through the image
  to the app underneath, so you can draw in it
- Or press **Lock** on the toolbar to lock it right away
- A small corner grip stays on the image. Double-click it to unlock

**Image history**
- Every image you open is saved on the home screen, newest first
- Click one to open it again, or right-click for **Show in folder** and **Remove from list**
- Drag image files onto the window to open them
- Each image remembers where you last put it and how big it was

**Other**
- Follows your desktop's light or dark theme
- Tray icon (on desktops that have one) to edit, lock or close the overlay
- Supports PNG, JPG, WebP, GIF, BMP, TIFF, SVG and more

## Toolbar

| Button | What it does |
| --- | --- |
| `IMG` | Drag to move the image |
| `◐` + slider | Image opacity |
| `Lock` | Lock now (clicks go through the image) |
| `⌂` | Open the Image Overlay window |
| `×` | Close the overlay |
| `↗` (corner grip) | Double-click to unlock |

Keyboard (while editing): arrow keys move the image (hold Shift for bigger steps), `+` / `-` resize it,
`Esc` closes it.

## Install

```
tar -xzf ImageOverlay-Linux-v1.0-x86_64.tar.gz
cd ImageOverlay-Linux-v1.0
./install.sh
```

`install.sh` adds **Image Overlay** to your app menu (for your user only, no sudo).
You can also skip it and just run `./ImageOverlay`.

## How to use

1. Open **Image Overlay**
2. Click **+** and pick an image (or drag one onto the window)
3. Move and resize the image where you want it
4. Wait 2 seconds (or click **Lock**) and start drawing in the app underneath
5. To change the image again, double-click the corner grip

## Good to know

- **Wayland:** Wayland doesn't let apps keep a window on top, so the app runs through XWayland automatically.
  This should work on GNOME, KDE and most other desktops, but hasn't been tested
- **Opacity and see-through corners** need a compositor, which all common desktops have
- If it won't start and says `xcb` couldn't be loaded, install: `sudo apt install libxcb-cursor0`
- The first start takes a few seconds while the app unpacks itself
- Settings are saved in `~/.config/ImageOverlay`
- Built for 64-bit distros about as new as Ubuntu 22.04, Debian 12 or Fedora 36, but not tested on any of them

## Building from source

1. Install Python 3.12
2. Open the [`Desktop-source`](../Desktop-source/) folder
3. Run `pip install -r requirements.txt pyinstaller pillow`
4. Run `python build.py`
5. The app is at `dist/ImageOverlay`

GitHub Actions builds it automatically when the source changes.
