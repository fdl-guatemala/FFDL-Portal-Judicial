#!/bin/sh
set -eu
umask 077
base=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
mode=${1:?Modo D4.3 requerido}
case "$mode" in
  check)
    exec /usr/bin/node "$base/run.mjs" "$@"
    ;;
  backup|retry|recover|finalize)
    : "${D43_SOURCE:?Origen sintético requerido}"
    case "$D43_SOURCE" in /*) ;; *) exit 1 ;; esac
    test -f "$D43_SOURCE/instance.json"
    conflict=75
    if [ "$mode" = finalize ]; then conflict=0; fi
    exec /usr/bin/flock --exclusive --nonblock --conflict-exit-code "$conflict" --no-fork \
      "$D43_SOURCE/.d43.lock" /usr/bin/node "$base/run.mjs" "$@"
    ;;
  *)
    exit 2
    ;;
esac
