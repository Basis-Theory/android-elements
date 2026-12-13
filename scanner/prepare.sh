#!/bin/bash
set -eu
cd "$(dirname "$0")"
mkdir -p src/main/assets
curl -fsSL https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_rec_onnx/resolve/2612ab37152ae0a677521bae4e1e3d4fb4cf7c30/inference.onnx -o src/main/assets/tiny.onnx
echo '9ef676d6ed3c88256a2d92c640c44f25b0c40947e111b14b8be8f594091563e6  src/main/assets/tiny.onnx' | shasum -a 256 -c -
curl -fsSL https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_det_onnx/resolve/e6f4fa85f00e168c862bc462aebca69eef9b3d3d/inference.onnx -o src/main/assets/detector.onnx
echo 'a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d  src/main/assets/detector.onnx' | shasum -a 256 -c -
