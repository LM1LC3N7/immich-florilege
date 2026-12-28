#!/usr/bin/env bash
# Rebuilds the two ONNX face models from Google's published bundle (Apache 2.0).
# Only needed to check or update them: the result is committed.
#
# Network.kt runs them rather than MediaPipe Tasks, whose Android library sends usage metrics to Google.
set -euo pipefail

root=$(cd "$(dirname "$0")/../.." && pwd)
out="$root/faces/src/main/resources/co/milcent/florilege/faces"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

url=https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task
curl -fsSL -o "$work/face_landmarker.task" "$url"
# Google could change what is behind this address: another file is to be looked at, not converted.
echo "64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff  $work/face_landmarker.task" | sha256sum --check --quiet
unzip -q "$work/face_landmarker.task" -d "$work"
python3 -m venv "$work/venv"
"$work/venv/bin/pip" -q install tf2onnx==1.18.0 tensorflow-cpu==2.22.1
for model in face_landmarks_detector face_blendshapes; do
    "$work/venv/bin/python" -m tf2onnx.convert --opset 17 \
        --tflite "$work/$model.tflite" --output "$out/$model.onnx"
done
"$work/venv/bin/python" "$root/scripts/dev/halve-weights.py" "$out"/*.onnx
