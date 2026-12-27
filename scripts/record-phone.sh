#!/usr/bin/env bash
set -euo pipefail

LABEL="${1:-minesweeper}"
OUT_DIR="${MINESWEEPER_VIDEO_DIR:-$HOME/Videos/minesweeper}"
STAMP="$(date +%Y%m%d_%H%M%S)"
OUT_FILE="$OUT_DIR/${LABEL}_${STAMP}.mp4"

SCRCPY="$(command -v scrcpy || true)"
if [[ -z "$SCRCPY" && -x "$HOME/.local/bin/scrcpy" ]]; then
  SCRCPY="$HOME/.local/bin/scrcpy"
fi
if [[ -z "$SCRCPY" ]]; then
  echo "Error: scrcpy not found. Install it or place it at ~/.local/bin/scrcpy" >&2
  exit 1
fi

export PATH="$HOME/Android/Sdk/platform-tools:$HOME/.local/bin:$PATH"
mkdir -p "$OUT_DIR"

EXTRA_ARGS=()
if [[ "${2:-}" == "--touches" ]]; then
  EXTRA_ARGS+=(--show-touches)
fi

echo "==> Recording to: $OUT_FILE"
echo "==> Close the scrcpy window or press Ctrl+C to stop recording cleanly."
exec "$SCRCPY" \
  --record="$OUT_FILE" \
  --video-bit-rate=12M \
  --max-fps=60 \
  --no-audio \
  --stay-awake \
  "${EXTRA_ARGS[@]}"
