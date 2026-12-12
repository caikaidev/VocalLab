#!/bin/bash
# macOS Bash 3.2 compatible. Called only through TapHound feedback.mjs exec.
set -euo pipefail

if [ "$#" -lt 2 ] || [ "$#" -gt 4 ]; then
  printf '%s\n' 'Usage: collect.sh SERIAL PREVIEW_MANIFEST [SECONDS=480] [INTERVAL=10]' >&2
  exit 2
fi
if [ -z "${TAPHOUND_EVIDENCE_DIR:-}" ]; then
  printf '%s\n' 'TAPHOUND_EVIDENCE_DIR is required; run this wrapper through feedback.mjs exec.' >&2
  exit 2
fi

script_dir=$(CDPATH= cd "$(dirname "$0")" && pwd)
project_root=$(CDPATH= cd "$script_dir/../../.." && pwd)
exec python3 "$project_root/scripts/live_acceptance.py" collect \
  --serial "$1" --manifest "$2" \
  --out "$TAPHOUND_EVIDENCE_DIR/live" \
  --seconds "${3:-480}" --interval "${4:-10}"
