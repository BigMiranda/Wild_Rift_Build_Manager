"""Builds agente.jar (the collector's program that runs on the phone) from Agent.java with the Android SDK's d8. Only
needed after changing Agent.java: the jar goes with the project.

  python tools/coletor/agente/compilar.py
"""
import glob
import hashlib
import os
import shutil
import subprocess
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))


def newest(pattern):
    found = sorted(glob.glob(pattern), key=lambda p: [int(n) for n in ''.join(c if c.isdigit() else ' ' for c in os.path.basename(os.path.dirname(p))).split()] or [0])
    if not found:
        raise SystemExit('não achei ' + pattern)
    return found[-1]


def source_mark():
    """What agente.jar was built from (agente.txt): the tests fail when Agent.java changed and the jar did not."""
    text = open(os.path.join(HERE, 'Agent.java'), encoding='utf-8').read().replace('\r\n', '\n')
    return hashlib.sha256(text.encode('utf-8')).hexdigest()


def main():
    sdk = os.environ.get('ANDROID_HOME') or os.path.join(os.environ.get('LOCALAPPDATA', ''), 'Android', 'Sdk')
    android = newest(os.path.join(sdk, 'platforms', 'android-*', 'android.jar'))
    d8 = newest(os.path.join(sdk, 'build-tools', '*', 'lib', 'd8.jar'))
    javac = shutil.which('javac') or os.path.join(os.environ.get('JAVA_HOME', ''), 'bin', 'javac')
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run([javac, '-nowarn', '-source', '8', '-target', '8', '-encoding', 'UTF-8', '-classpath', android,
                        '-d', tmp, os.path.join(HERE, 'Agent.java')], check=True)
        classes = glob.glob(os.path.join(tmp, '**', '*.class'), recursive=True)
        out = os.path.join(HERE, 'agente.jar')
        subprocess.run([shutil.which('java') or 'java', '-cp', d8, 'com.android.tools.r8.D8', '--release', '--min-api', '30',
                        '--lib', android, '--output', out] + classes, check=True)
    open(os.path.join(HERE, 'agente.txt'), 'w', encoding='utf-8', newline='\n').write(source_mark() + '\n')
    print('agente.jar: %d bytes' % os.path.getsize(out))


if __name__ == '__main__':
    main()
