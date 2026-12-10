#!/bin/sh
cd "$(dirname "$0")" || exit 1
exec python3 carustore-l7.py "$@"
