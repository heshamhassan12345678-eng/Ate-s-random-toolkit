# Image Overlay for Windows

Float any image above your other windows, so you can use it as a drawing or tracing reference.

## Download

[ImageOverlay-Windows-v1.0.exe](https://github.com/heshamhassan12345678-eng/Ate-s-random-toolkit/releases/download/image-overlay-desktop-v1.0/ImageOverlay-Windows-v1.0.exe): the app. No install needed, just run it.
The source code is in [`Desktop-source`](../Desktop-source/), shared with the Linux version.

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
- Follows Windows' light or dark mode
- Tray icon (bottom-right of the taskbar) to edit, lock or close the overlay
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

## How to use

1. Download `ImageOverlay-Windows-v1.0.exe` and run it
2. Click **+** and pick an image (or drag one onto the window)
3. Move and resize the image where you want it
4. Wait 2 seconds (or click **Lock**) and start drawing in the app underneath
5. To change the image again, double-click the corner grip

## Good to know

- Windows may show a "Windows protected your PC" (SmartScreen) message because the app isn't signed.
  Click **More info**, then **Run anyway**
- The first start takes a few seconds while the app unpacks itself
- Settings are saved in `%LOCALAPPDATA%\ImageOverlay`
- Requires Windows 10 or 11, 64-bit

## Building from source

1. Install Python 3.12
2. Open the [`Desktop-source`](../Desktop-source/) folder
3. Run `pip install -r requirements.txt pyinstaller pillow`
4. Run `python build.py`
5. The app is at `dist\ImageOverlay.exe`

GitHub Actions builds it automatically when the source changes.
