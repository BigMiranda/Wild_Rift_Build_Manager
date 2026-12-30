"""The phone's picture as it already is on this PC, which costs the phone nothing (docs/ao-vivo-celular.md): the app's own
screen of the phone (docs/ao-vivo-estudio.md, at FORJA_APP), else scrcpy's window. The window may be behind others, but not minimized. Windows only; with no window, `shot`
is None and the reader goes back to adb.
"""
import ctypes
import io
import os
import sys
import time
import urllib.error
import urllib.request

import numpy as np
from PIL import Image

import tela

AGAIN = 3.0        # s between searches for the window while there is none
PROGRAM = 'scrcpy.exe'
CONSOLE = 'ConsoleWindowClass'     # scrcpy's other window, the black one with its messages


def content(w, h, size=(tela.W, tela.H)):
    """Where the phone's screen is inside a window: the biggest centered box with its proportion (scrcpy paints the rest black)."""
    k = min(w / size[0], h / size[1])
    cw, ch = round(size[0] * k), round(size[1] * k)
    x, y = (w - cw) // 2, (h - ch) // 2
    return x, y, x + cw, y + ch


class App:
    """The phone's screen inside the app: `shot` is None while the app is not showing it."""

    def __init__(self, size=(tela.W, tela.H), address=None):
        address = address if address is not None else os.environ.get('FORJA_APP', '')
        self.size, self.next = size, 0.0
        self.url = address.rstrip('/') + '/api/aovivo/tela/quadro' if address else None

    def shot(self):
        if not self.url or time.time() < self.next:
            return None
        try:
            with urllib.request.urlopen(self.url, timeout=3) as r:
                data = r.read()
            if data:
                img = Image.open(io.BytesIO(data)).convert('RGB')
                w, h = img.size
                if h >= 400 and w > h:
                    return img.resize((tela.W, tela.H), Image.BILINEAR, box=content(w, h, self.size))
        except (OSError, ValueError, urllib.error.URLError):
            pass
        self.next = time.time() + AGAIN
        return None


class Window:
    def __init__(self, size=(tela.W, tela.H), program=PROGRAM):
        self.size, self.program = size, program.lower()
        self.hwnd, self.next, self.app = None, 0.0, App(size)
        self.on = sys.platform == 'win32'
        if self.on:
            self.user, self.gdi, self.kernel = (ctypes.WinDLL(n) for n in ('user32', 'gdi32', 'kernel32'))
            for f in (self.user.GetDC, self.gdi.CreateCompatibleDC, self.gdi.CreateDIBSection, self.gdi.SelectObject, self.kernel.OpenProcess):
                f.restype = ctypes.c_void_p
            try:
                ctypes.windll.shcore.SetProcessDpiAwareness(2)      # sizes in real pixels
            except (OSError, AttributeError):
                pass

    def _program(self, hwnd):
        pid = ctypes.c_ulong()
        self.user.GetWindowThreadProcessId(ctypes.c_void_p(hwnd), ctypes.byref(pid))
        p = self.kernel.OpenProcess(0x1000, False, pid.value)      # only to ask its name
        if not p:
            return ''
        name, n = ctypes.create_unicode_buffer(1024), ctypes.c_ulong(1024)
        ok = self.kernel.QueryFullProcessImageNameW(ctypes.c_void_p(p), 0, name, ctypes.byref(n))
        self.kernel.CloseHandle(ctypes.c_void_p(p))
        return os.path.basename(name.value).lower() if ok else ''

    def find(self):
        found = []

        @ctypes.WINFUNCTYPE(ctypes.c_bool, ctypes.c_void_p, ctypes.c_void_p)
        def each(hwnd, _):
            if self.user.IsWindowVisible(ctypes.c_void_p(hwnd)):
                kind = ctypes.create_unicode_buffer(256)
                self.user.GetClassNameW(ctypes.c_void_p(hwnd), kind, 256)
                if kind.value != CONSOLE and self._program(hwnd) == self.program:
                    found.append(hwnd)
            return True
        self.user.EnumWindows(each, None)
        return found[0] if found else None

    def client(self):
        r = (ctypes.c_long * 4)()
        return (r[2], r[3]) if self.user.GetClientRect(ctypes.c_void_p(self.hwnd), r) else (0, 0)

    def shot(self):
        """The phone's screen at 2756 x 1268, or None: no window, a minimized one, or the phone standing up in it."""
        img = self.app.shot()
        if img is not None or not self.on:
            return img
        if not self.hwnd or not self.user.IsWindow(ctypes.c_void_p(self.hwnd)):
            self.hwnd = None
            if time.time() < self.next:
                return None
            self.next = time.time() + AGAIN
            self.hwnd = self.find()
            if not self.hwnd:
                return None
        if self.user.IsIconic(ctypes.c_void_p(self.hwnd)):
            return None
        w, h = self.client()
        if h < 400 or w < h:
            return None
        a = self.pixels(w, h)
        if a is None or not a.any():
            return None
        return Image.fromarray(a).resize((tela.W, tela.H), Image.BILINEAR, box=content(w, h, self.size))

    def pixels(self, w, h):
        class Header(ctypes.Structure):
            _fields_ = [('size', ctypes.c_uint32), ('w', ctypes.c_int32), ('h', ctypes.c_int32), ('planes', ctypes.c_uint16), ('bits', ctypes.c_uint16),
                        ('rest', ctypes.c_uint32 * 6)]
        p = ctypes.c_void_p
        screen = self.user.GetDC(None)
        dc = self.gdi.CreateCompatibleDC(p(screen))
        data = p()
        bmp = self.gdi.CreateDIBSection(p(dc), ctypes.byref(Header(40, w, -h, 1, 32)), 0, ctypes.byref(data), None, 0)
        old = self.gdi.SelectObject(p(dc), p(bmp)) if bmp else None
        try:
            # 3 = the client area, and what the graphics card draws too
            if not bmp or not self.user.PrintWindow(p(self.hwnd), p(dc), 3):
                return None
            self.gdi.GdiFlush()
            a = np.ctypeslib.as_array(ctypes.cast(data, ctypes.POINTER(ctypes.c_uint8)), (h, w, 4))
            return a[:, :, 2::-1].copy()
        finally:
            if bmp:
                self.gdi.SelectObject(p(dc), p(old))
                self.gdi.DeleteObject(p(bmp))
            self.gdi.DeleteDC(p(dc))
            self.user.ReleaseDC(None, p(screen))
