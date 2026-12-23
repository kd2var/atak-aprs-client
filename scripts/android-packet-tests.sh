#!/bin/bash
# Run JUnit against the actual APK DEX in a separate ART process. No ATAK data.
set -euo pipefail
cd "$(dirname "$0")/.."
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
export JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/temurin-17-jdk-amd64}
export PATH="$JAVA_HOME/bin:$sdk/platform-tools:$PATH"
adb_device=(adb -s "${1:?Specify the development device serial}")
apk=(app/build/outputs/apk/civ/debug/*.apk)
candidate=${2:-${apk[0]}}
cache=$HOME/.gradle/caches/modules-2/files-2.1
junit=( "$cache"/junit/junit/4.13.2/*/*.jar )
hamcrest=( "$cache"/org.hamcrest/hamcrest-core/1.3/*/*.jar )
core=core/build/libs/core-0.1.0.jar
out=$(mktemp -d build/art.XXXXXXXX)
mkdir "$out/classes"
tests=core/src/test/java/org/takx/aprs
suites=(Ax25Decoder AprsDecoder AprsPacketParser AprsReceiver AprsBroadcast PositionBeacon StationRepository)
names=()
for test in "${suites[@]}"; do
    names+=("org.takx.aprs.core.${test}Test")
    # Only adapt desktop fixture helpers in temporary copies. Never rewrite production DEX.
    sed -E -e '/import java.util.HexFormat;/d' -e 's/HexFormat.of\(\).parseHex/Fixtures.hex/g' \
      -e 's/"(.)"\.repeat\(([0-9]+)\)/Fixtures.repeat("\1", \2)/g' \
      -e 's/\.toList\(\)/.collect(java.util.stream.Collectors.toList())/g' \
      -e 's/output.writeBytes\((.*)\);/byte[] bytes = \1; output.write(bytes,0,bytes.length);/' \
      "$tests/core/${test}Test.java" > "$out/${test}Test.java"
done
cat > "$out/Fixtures.java" <<'JAVA'
package org.takx.aprs.core;
class Fixtures {
    static String repeat(String c,int n){return String.join("",java.util.Collections.nCopies(n,c));}
    static byte[] hex(String s){
        byte[] b=new byte[s.length()/2];
        for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(s.substring(2*i,2*i+2),16);
        return b;
    }
}
JAVA
cat > "$out/Run.java" <<'JAVA'
public class Run {
    public static void main(String[] args) throws Exception {
        Thread.setDefaultUncaughtExceptionHandler((thread,error) -> {error.printStackTrace(System.err); System.exit(2);});
        System.setProperty("java.io.tmpdir",args[0]);
        int count=0;
        try(var input=new java.io.BufferedReader(new java.io.FileReader(args[0]+"/classes.txt"))){
            String name;
            while((name=input.readLine())!=null){Class.forName(name);count++;}
        }
        System.out.println("Initialized "+count+" production classes");
        RegexFixtures.check();
        org.junit.runner.JUnitCore.main(java.util.Arrays.copyOfRange(args,1,args.length));
    }
}
JAVA
# Static patterns run via Class.forName. Compile inline Java regex literals
# from both source sets on Android too, including the two conditional alternatives.
python3 - "$out/RegexFixtures.java" <<'PYTHON'
import re, sys
from pathlib import Path
patterns = set()
for root in ('app/src/main/java', 'core/src/main/java'):
    for path in Path(root).rglob('*.java'):
        source = path.read_text()
        for arg in re.findall(r'\.(?:matches|split|replaceFirst|replaceAll)\(([^\n]*)', source):
            if not arg.startswith('"') and '?' not in arg:
                continue
            literals = re.findall(r'"(?:[^"\\]|\\.)*"', arg)
            patterns.update(literals[:2 if not arg.startswith('"') else 1])
with open(sys.argv[1], 'w') as out:
    print('class RegexFixtures {static void check(){', file=out)
    for literal in sorted(patterns):
        print('java.util.regex.Pattern.compile('+literal+');', file=out)
    print('System.out.println("Compiled %d inline regex literals");}}' % len(patterns), file=out)
PYTHON
jar tf "$core" | sed -n '/^org\/.*\.class$/ {s/\.class$//;s|/|.|g;p;}' > "$out/classes.txt"
printf '%s\n' org.takx.aprs.plugin.DeviceKiss{,'$Classic','$Ble','$Serial'} >> "$out/classes.txt"
javac --release 17 -cp "$core:$junit:$hamcrest" -d "$out/classes" "$out"/*.java "$tests/plugin/PacketRuntimeTest.java"
jar cf "$out/tests.jar" -C "$out/classes" .
"$sdk/build-tools/36.0.0/d8" --min-api 26 --lib "$sdk/platforms/android-36/android.jar" \
    --classpath "$core" --output "$out/runner.zip" "$out/tests.jar" "$junit" "$hamcrest"
remote=$("${adb_device[@]}" shell mktemp -d /data/local/tmp/aprs-art.XXXXXXXX)
[[ $remote =~ ^/data/local/tmp/aprs-art\.[a-zA-Z0-9]+$ ]] || exit 1
trap '"${adb_device[@]}" shell rm -rf "$remote"' EXIT
"${adb_device[@]}" push "$out/runner.zip" "$out/classes.txt" "$remote/"
"${adb_device[@]}" push "$candidate" "$remote/client.apk"
"${adb_device[@]}" shell "cd $remote && chmod 444 client.apk runner.zip && CLASSPATH=$remote/client.apk:$remote/runner.zip app_process /system/bin Run $remote ${names[*]} org.takx.aprs.plugin.PacketRuntimeTest"
