#!/usr/bin/env bash
# Explicit allowlist. Never recurse through the project root or follow SDK links.
set -euo pipefail
cd "$(dirname "$0")/.."
python3 - "$@" <<'PY'
import hashlib, pathlib, re, sys, zipfile
from pathlib import Path
version=re.search(r'ext.PLUGIN_VERSION\s*=\s*"([0-9.]+)"', Path("app/build.gradle").read_text())[1]
prefix='atak-aprs-client/'
out=Path('build')/('atak-aprs-client-v'+version+'.zip')
files=set(map(Path,('README.md','LICENSE','NOTICE','settings.gradle','build.gradle','gradle.properties',
    'gradlew','gradlew.bat','gradle/wrapper/gradle-wrapper.jar','gradle/wrapper/gradle-wrapper.properties',
    'app/build.gradle','core/build.gradle','app/proguard-gradle.txt','app/proguard-gradle-repackage.txt',
    'scripts/check-java.sh','scripts/package-source.sh','scripts/DeviceRuntimeTest.java','scripts/art-fixtures.py','scripts/android-packet-tests.sh',
    'scripts/check-apk-api.py','scripts/desktop-build.sh')))
for root in ('app/src','core/src','docs'):
    for p in Path(root).rglob('*'):
        if p.suffix.lower() not in {'.java','.xml','.png','.md','.txt','.json','.properties'}:continue
        if any(x.startswith('.') or x=='build' for x in p.parts):continue
        if p.name in {'local.properties','built_manifest.txt'}:continue
        files.add(p)
required={'app/src/main/AndroidManifest.xml','app/src/main/assets/plugin.xml',
 'app/src/main/java/com/kd2var/atak/aprsclient/AprsClientPlugin.java',
 'core/src/test/java/org/takx/aprs/plugin/MobileTest.java'}
if not required <= set(map(str,files)):sys.exit('Missing required source')
for p in files:
    if not p.is_file() or p.resolve()!=p.absolute():sys.exit('Invalid path '+str(p))
    if p.suffix not in {'.jar','.png'}:
        text=p.read_text()
        if re.search(r'BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY|^\s*(?:sdk\.dir|takrepo\.(?:password|user)|storePassword|keyPassword)\s*=\s*\S|/home/[a-zA-Z0-9_-]+/',text,re.M):
            sys.exit('Review sensitive or machine-specific content in '+str(p))
print('Reviewed source manifest:',len(files),'files')
if sys.argv[1:]==['--check']:sys.exit(0)
if sys.argv[1:]:sys.exit('Usage: scripts/package-source.sh [--check]')
out.parent.mkdir(exist_ok=True)
with zipfile.ZipFile(out,'x',zipfile.ZIP_DEFLATED) as archive:
    for p in sorted(files):archive.write(p,prefix+str(p))
with zipfile.ZipFile(out) as archive:
    if archive.testzip() or set(archive.namelist())!={prefix+str(p) for p in files}:sys.exit('Archive check failed')
    print(*archive.namelist(),sep='\n')
print(hashlib.sha256(out.read_bytes()).hexdigest(),out)
PY
