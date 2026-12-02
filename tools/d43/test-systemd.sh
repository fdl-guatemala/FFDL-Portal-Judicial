#!/bin/sh
set -eu
work=$(mktemp -d)
export D43_BACKUP_CALENDAR='*-*-* 02:00:00 UTC'
export D43_CHECK_CALENDAR='*-*-* *:00:00 UTC'
base=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
node "$base/render-timers.mjs" "$work"
install -m 0644 "$base"/systemd/*.service "$work"
systemd-analyze verify "$work"/*.service "$work"/*.timer
grep -Fx "OnCalendar=$D43_BACKUP_CALENDAR" "$work/webjudicial-backup.timer"
grep -Fx "OnCalendar=$D43_CHECK_CALENDAR" "$work/webjudicial-backup-check.timer"

export D43_SOURCE="$work/synthetic"
mkdir -p "$D43_SOURCE/documentos"
printf '%s\n' '{"id":"111111111111111111111111","password":"111111111111111111111111111111111111111111111111","kind":"source"}' \
  > "$D43_SOURCE/instance.json"
flock --no-fork "$D43_SOURCE/.d43.lock" sh -c 'touch "$1"; exec sleep 60' sh "$work/locked" &
owner=$!
trap 'kill "$owner" 2>/dev/null || true' EXIT
while [ ! -f "$work/locked" ]; do sleep 0.1; done
for mode in backup retry recover; do
  result=0
  sh "$base/run.sh" "$mode" || result=$?
  test "$result" -eq 75
done
sh "$base/run.sh" finalize
kill "$owner"
wait "$owner" || true
trap - EXIT
sh "$base/run.sh" recover
export D43_LOCAL_ROOT="$work/local" D43_STATE="$work/state" D43_EXTERNAL_ROOT="$work/external"
export D43_EXTERNAL_ID=synthetic D43_MAX_AGE_SECONDS=600
export D43_ALERT_HOOK="$work/hook"
cat > "$D43_ALERT_HOOK" <<'EOF'
#!/bin/sh
cat > "${D43_STATE}/alert.json"
EOF
chmod 700 "$D43_ALERT_HOOK"
mkdir "$D43_STATE" "$D43_LOCAL_ROOT"
result=0
sh "$base/run.sh" check || result=$?
test "$result" -eq 1
grep -F '"code":"SIN_RESPALDO_EXTERNO_VERIFICADO"' "$D43_STATE/alert.json"
cat > "$D43_ALERT_HOOK" <<'EOF'
#!/bin/sh
trap '' TERM
sleep 30
EOF
export D43_ALERT_SECONDS=1 D43_GRACE_SECONDS=1
result=0
sh "$base/run.sh" check 2> "$work/timeout.log" || result=$?
test "$result" -eq 1
grep -F '"event":"alert-hook-failed"' "$work/timeout.log"
printf '%s\n' 'Unidades y horarios válidos. Exclusión, liberación del bloqueo y alerta local verificadas.'
