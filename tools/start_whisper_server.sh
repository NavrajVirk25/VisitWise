#!/bin/sh
# Starts whisper.cpp's server for VisitWise's live transcription, on this computer only.
# Leave it running while you use the app; stop it with Ctrl+C.
#
# One-time setup (Mac with Homebrew):
#   brew install whisper-cpp
#   mkdir -p "$HOME/Library/Application Support/whisper.cpp"
#   curl -L -o "$HOME/Library/Application Support/whisper.cpp/ggml-large-v3-turbo-q5_0.bin" \
#     https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin
#
# The emulator reaches it at http://10.0.2.2:8178/ (the app's default). For a real phone over
# USB, run "adb reverse tcp:8178 tcp:8178" and set whisper.url=http://127.0.0.1:8178/ in
# local.properties.
MODEL="${WHISPER_MODEL:-$HOME/Library/Application Support/whisper.cpp/ggml-large-v3-turbo-q5_0.bin}"
exec whisper-server --host 127.0.0.1 --port 8178 --model "$MODEL" --language en --threads 8 --no-timestamps
