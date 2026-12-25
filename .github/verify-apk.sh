#!/usr/bin/env bash
set -euo pipefail
apk=$1
tools="$ANDROID_HOME/build-tools/35.0.0"
"$tools/apksigner" verify "$apk"
badging=$("$tools/aapt" dump badging "$apk")
grep -F "application-label:'makro-god'" <<< "$badging"
grep -F "launchable-activity: name='dev.danial.MainActivity'" <<< "$badging"
unzip -tq "$apk"
python3 - "$apk" <<'PY'
from zipfile import ZipFile
import sys
with ZipFile(sys.argv[1]) as apk:
    required = ['AndroidManifest.xml','resources.arsc','classes.dex']
    for abi in ['arm64-v8a','x86_64']:
        for lib in ['libopencv_java4.so','libmlkit_google_ocr_pipeline.so','libc++_shared.so']:
            required.append(f'lib/{abi}/{lib}')
    for name in required:
        if apk.getinfo(name).file_size == 0:
            sys.exit(f'Empty APK entry {name}')
    if not any(e.filename.startswith('assets/mlkit-google-ocr-models/') and e.filename.endswith('lstm_model.fb') and e.file_size for e in apk.infolist()):
        sys.exit('Missing OCR model')
PY
