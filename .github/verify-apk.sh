#!/usr/bin/env bash
set -euo pipefail
apk=$1
tools="$ANDROID_HOME/build-tools/35.0.0"
"$tools/apksigner" verify "$apk"
badging=$("$tools/aapt" dump badging "$apk")
grep -F "application-label:'makro-god'" <<< "$badging"
grep -F "launchable-activity: name='dev.danial.MainActivity'" <<< "$badging"
if grep -Eq '^application-debuggable|^application-testOnly' <<< "$badging"; then
    echo "Unexpected debug or test-only package" >&2
    exit 1
fi
"$tools/zipalign" -c -P 16 4 "$apk"
unzip -tq "$apk"
python3 - "$apk" <<'PY'
from zipfile import ZipFile
import sys
with ZipFile(sys.argv[1]) as apk:
    required = ['AndroidManifest.xml','resources.arsc','classes.dex']
    from pathlib import Path
    expected = {
        'makro-god-arm64.apk': {'arm64-v8a'},
        'makro-god-x86.apk': {'x86', 'x86_64'},
        'makro-god-universal.apk': {'arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64'},
    }[Path(sys.argv[1]).name]
    actual = {name.split('/')[1] for name in apk.namelist() if name.startswith('lib/') and name.endswith('.so')}
    if actual != expected:
        sys.exit(f'Wrong CPU set {actual}, expected {expected}')
    print('Verified CPUs:', sorted(actual))
    for abi in expected:
        for lib in ['libopencv_java4.so','libmlkit_google_ocr_pipeline.so','libc++_shared.so']:
            required.append(f'lib/{abi}/{lib}')
    for name in required:
        if apk.getinfo(name).file_size == 0:
            sys.exit(f'Empty APK entry {name}')
    if not any(e.filename.startswith('assets/mlkit-google-ocr-models/') and e.filename.endswith('lstm_model.fb') and e.file_size for e in apk.infolist()):
        sys.exit('Missing OCR model')
PY
