"""The PC side of the collector's program on the phone (agente/Agent.java): puts it there, starts it over adb and talks
to it through a forwarded socket. The program ends by itself when this side disconnects; nothing is installed.

  python tools/coletor/motor.py         # starts it, says how long a screenshot takes, stops it (touches nothing)
"""
import os
import re
import socket
import subprocess
import threading
import time
import zlib

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
JAR = os.path.join(HERE, 'agente', 'agente.jar')
REMOTE = '/data/local/tmp/wrbm-agente.jar'


class MotorError(Exception):
    """The program on the phone did not start, stopped or refused a request."""


class OutOfGame(Exception):
    """A touch was refused: the window with the focus is not the game's."""


class Motor:
    def __init__(self, adb, game):
        self.adb = adb
        self.sock = self.proc = self.port = None
        name = 'wrbm-coletor-%d' % (os.getpid() % 100000)
        try:
            for line in self._adb('forward', '--list').splitlines():   # what a killed run left behind (one runs at a time)
                if 'localabstract:wrbm-coletor-' in line:
                    self._adb('forward', '--remove', line.split()[1])
            self._adb('push', JAR, REMOTE)
            self.proc = subprocess.Popen(adb + ['shell', 'CLASSPATH=%s exec app_process / wrbm.Agent %s %s' % (REMOTE, name, game)],
                                         stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            self.said = []
            ready = threading.Event()
            threading.Thread(target=self._listen, args=(ready,), daemon=True).start()
            if not ready.wait(12) or not any('pronto' in s for s in self.said):
                raise MotorError('o programa do celular não começou: ' + ' '.join(self.said[-3:]))
            self.port = int(self._adb('forward', 'tcp:0', 'localabstract:' + name).strip())
            self.sock = socket.create_connection(('127.0.0.1', self.port), timeout=20)
            self.sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            self.file = self.sock.makefile('rb', 1 << 20)
            r, _ = self.ask('info')
            self.size = int(r['w']), int(r['h'])
            self.focus = r.get('foco', '')
        except Exception:
            self.close()
            raise

    def _adb(self, *args):
        r = subprocess.run(self.adb + list(args), capture_output=True, timeout=30)
        if r.returncode:
            raise MotorError('adb %s falhou: %s' % (args[0], r.stderr.decode(errors='replace').strip()))
        return r.stdout.decode(errors='replace')

    def _listen(self, ready):
        for line in self.proc.stdout:
            self.said.append(line.decode(errors='replace').strip())
            if 'pronto' in self.said[-1]:
                ready.set()
        ready.set()

    def send(self, *words):
        try:
            self.sock.sendall((' '.join(str(w) for w in words) + '\n').encode())
        except OSError as e:
            raise MotorError('a conexão com o celular caiu: %s' % e)

    def receive(self):
        """One answer: its words ({key: text}) and its bytes (the bands of an image)."""
        try:
            line = self.file.readline()
            if not line:
                raise MotorError('o programa do celular parou: ' + ' '.join(self.said[-3:]))
            r = dict(p.split('=', 1) for p in line.decode().split() if '=' in p)
            sizes = [int(n) for n in r.pop('bytes', '0').split(',')]
            body = [self.file.read(n) if n else b'' for n in sizes]
        except OSError as e:
            raise MotorError('a conexão com o celular caiu: %s' % e)
        if [len(b) for b in body] != sizes:
            raise MotorError('a resposta do celular não veio inteira')
        if r.get('erro') == 'fora':
            raise OutOfGame(r.get('foco', '?').replace('_', ' '))
        if r.get('erro'):
            raise MotorError(r.get('motivo', '?').replace('_', ' '))
        return r, body

    def ask(self, *words):
        self.send(*words)
        return self.receive()

    @staticmethod
    def image(body, w):
        """The pixels of an answer: bands of rows, each row the difference to the row above."""
        bands = [np.add.accumulate(np.frombuffer(zlib.decompress(b), dtype=np.uint8).reshape(-1, w, 3), axis=0, dtype=np.uint8) for b in body]
        return Image.fromarray(np.concatenate(bands) if len(bands) > 1 else bands[0], 'RGB')

    def shot(self, box=None):
        x0, y0, x1, y1 = box or (0, 0) + self.size
        _, body = self.ask('print', x0, y0, x1, y1)
        return self.image(body, x1 - x0)

    def close(self):
        if self.sock:
            try:
                self.sock.close()
            except OSError:
                pass
            self.sock = None
        if self.port:
            subprocess.run(self.adb + ['forward', '--remove', 'tcp:%d' % self.port], capture_output=True, timeout=30)
            self.port = None
        if self.proc:
            try:
                self.proc.wait(3)
            except subprocess.TimeoutExpired:
                self.proc.kill()
            self.proc = None


def main():
    import coletor
    m = Motor([coletor.find_adb()] + (['-s', coletor.load_config()['serial']] if coletor.load_config().get('serial') else []), coletor.GAME)
    try:
        print('tela %d x %d; janela: %s' % (m.size + (m.focus,)))
        for _ in range(5):
            t = time.time()
            img = m.shot()
            print('print em %.3f s' % (time.time() - t))
        img.save(os.path.join(os.environ.get('TEMP', '.'), 'motor.png'))
    finally:
        m.close()


if __name__ == '__main__':
    main()
