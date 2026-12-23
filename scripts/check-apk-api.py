#!/usr/bin/env python3
"""Check final DEX platform references against the installed SDK API history."""
import os
import struct
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

sdk = Path(os.environ.get('ANDROID_HOME', Path.home() / 'Android/Sdk'))
history = ET.parse(sdk / 'platforms/android-36/data/api-versions.xml')
classes = {c.get('name'): c for c in history.findall('class')}
minimum = 26
refs = set()

def scan(data):
    def word(i):
        return struct.unpack_from('<I', data, i)[0]

    def table(i, size):
        return range(word(i+4), word(i+4) + size * word(i), size)

    def string(i):
        while data[i] >= 128:
            i += 1
        return data[i+1:data.index(0, i+1)].decode('utf8', 'replace')

    strings = [string(word(i)) for i in table(56, 4)]
    types = [strings[word(i)] for i in table(64, 4)]
    for t in types:
        if t.startswith('L'):
            refs.add((t[1:-1], 'class', ''))
    protos = []
    for i in table(72, 12):
        p = word(i+8)
        args = struct.unpack_from('<%dH' % word(p), data, p+4) if p else []
        protos.append('(' + ''.join(types[a] for a in args) + ')' + types[word(i+4)])
    for offset, kind in [(80, 'field'), (88, 'method')]:
        for i in table(offset, 8):
            owner, proto, name = struct.unpack_from('<HHI', data, i)
            member = strings[name] + (protos[proto] if kind == 'method' else '')
            refs.add((types[owner][1:-1], kind, member))

def introduced(owner, kind, member):
    c = classes.get(owner)
    if c is None:
        return None
    base = int(c.get('since', 1))
    if kind == 'class':
        return base
    candidates = []
    for node in c:
        if node.tag == kind and node.get('name') == member:
            candidates.append(int(node.get('since', base)))
        elif node.tag in ('extends', 'implements') and not member.startswith('<init>'):
            parent = introduced(node.get('name'), kind, member)
            if parent:
                candidates.append(max(parent, int(node.get('since', base))))
    return min(candidates, default=None)

with zipfile.ZipFile(sys.argv[1]) as apk:
    for name in apk.namelist():
        if name.endswith('.dex'):
            scan(apk.read(name))
# Desugar 2.0.3 emits optional platform conversion wrappers. Only exempt
# Flow when every referencing class is one of those generated adapters.
def flow_wrappers_only():
    tool = sdk / 'build-tools/36.0.0/dexdump'
    owner = ''
    seen = False
    with subprocess.Popen([tool, '-d', sys.argv[1]], stdout=subprocess.PIPE,
                          text=True, errors='replace') as proc:
        safe = True
        for line in proc.stdout:
            if 'Class descriptor  :' in line:
                owner = line.split("'")[1]
            if 'java/util/concurrent/Flow$' in line:
                seen = True
                safe &= owner.startswith('Lj$/util/concurrent/Flow$') and owner.endswith(('Wrapper;',))
    return seen and safe and proc.returncode == 0

wrappers = flow_wrappers_only()
errors = 0
for owner, kind, member in sorted(refs):
    if not owner.startswith(('java/', 'javax/', 'android/', 'dalvik/', 'org/xml/', 'org/json/')):
        continue
    if owner.startswith('dalvik/annotation/') and kind == 'class':
        continue  # DEX metadata
    if wrappers and owner.startswith('java/util/concurrent/Flow$'):
        continue
    level = introduced(owner, kind, member)
    if level is None or level > minimum:
        print(level or 'unknown', owner, member)
        errors += 1
print(errors, 'platform references require review')
sys.exit(bool(errors))
