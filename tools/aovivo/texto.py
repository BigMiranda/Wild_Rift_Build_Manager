"""Text of a screenshot by the reader that comes with Windows (texto.ps1, kept open; nothing leaves the PC).

`rows` reads several small boxes of the screen in one go: they are stacked in one picture, and each answer line goes back
to its box by its height. `closest` says which of the known names a reading is.
"""
import base64
import difflib
import io
import json
import os
import subprocess
import threading
import unicodedata

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROW, GAP, ZOOM = 70, 40, 2


def plain(s):
    s = unicodedata.normalize('NFD', s.lower())
    return ''.join(c for c in s if c.isalnum())


def closest(text, names, cut=0.72):
    """The name (of `names`) a reading is, or None: accents, case, spaces and one or two wrong letters do not matter."""
    t = plain(text or '')
    if not t:
        return None
    best = max(names, key=lambda n: difflib.SequenceMatcher(None, t, plain(n)).ratio())
    return best if difflib.SequenceMatcher(None, t, plain(best)).ratio() >= cut else None


def letters(img):
    """Light letters over anything darker, as dark letters on white, ZOOM times bigger."""
    a = np.asarray(img.convert('L'), dtype=np.float32)
    lo, hi = np.percentile(a, 30), a.max()
    a = 255 - np.clip((a - lo - (hi - lo) * 0.25) / max(20, (hi - lo) * 0.6), 0, 1) * 255
    p = Image.fromarray(a.astype(np.uint8))
    return p.resize((p.size[0] * ZOOM, p.size[1] * ZOOM), Image.BICUBIC)


class Reader:
    """None of this is needed for the portraits: with no reader on the PC every answer is empty."""

    def __init__(self):
        self.proc, self.lock = None, threading.Lock()

    def start(self):
        if self.proc is None:
            try:
                self.proc = subprocess.Popen(['powershell', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', os.path.join(HERE, 'texto.ps1')],
                                             stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, encoding='utf-8')
                if self.proc.stdout.readline().strip().lstrip('\ufeff') != 'pronto':
                    self.close()
                    self.proc = False
            except OSError:
                self.proc = False
        return bool(self.proc)

    def ask(self, sheet):
        """The lines of a picture of dark letters on white: [{t, x, y, h}] in its pixels."""
        png = io.BytesIO()
        sheet.save(png, 'PNG')
        with self.lock:
            if not self.start():
                return []
            try:
                self.proc.stdin.write(base64.b64encode(png.getvalue()).decode() + '\n')
                self.proc.stdin.flush()
                lines = json.loads(self.proc.stdout.readline() or '[]')
            except (OSError, ValueError):
                self.close()
                return []
        return lines if isinstance(lines, list) else [lines]

    def lines(self, img, box):
        """The lines of text of one box, top to bottom."""
        return [ln['t'] for ln in sorted(self.ask(letters(img.crop(box))), key=lambda ln: ln['y'])]

    def rows(self, img, boxes):
        """The text of each box (x0, y0, x1, y1) of the screen, '' where there is none."""
        if not boxes:
            return []
        w = max(b[2] - b[0] for b in boxes)
        step = ROW + GAP
        sheet = Image.new('L', ((w + 40) * ZOOM, (step * len(boxes) + GAP) * ZOOM), 255)
        for i, b in enumerate(boxes):
            sheet.paste(letters(img.crop(b)), (20 * ZOOM, (GAP + i * step) * ZOOM))
        out = [''] * len(boxes)
        for ln in self.ask(sheet):
            i = int((ln['y'] + ln['h'] / 2) / ZOOM - GAP / 2) // step
            if 0 <= i < len(out):
                out[i] = (out[i] + ' ' + ln['t']).strip()
        return out

    def close(self):
        if self.proc:
            try:
                self.proc.stdin.close()
                self.proc.wait(3)
            except (OSError, subprocess.TimeoutExpired):
                self.proc.kill()
        self.proc = None
