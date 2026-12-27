#!/system/bin/sh
MODDIR=${0%/*}
[ ! -L "$MODDIR" ] || exit 1
. "$MODDIR/common.sh"
. "$MODDIR/lifecycle.sh"
[ ! -L "$STATE" ] && [ ! -L "$STATE/state.json" ] || exit 1
if [ -e "$MODDIR/disable" ] || [ -e "$MODDIR/remove" ] || [ ! -d "$STATE" ]; then
  [ "$1" != start ] || exit 1
  exit 0
fi
umask 077
chmod 700 "$STATE" || exit 1
reamicro_safe_mode && exit 1
BUSYBOX=$(find_busybox) || {
  echo "ReaMicro: compatible BusyBox unavailable" >&2
  exit 1
}
export ASH_STANDALONE=1

if [ "$1" != --reamicro-ash ]; then
  exec "$BUSYBOX" sh "$0" --reamicro-ash "$@"
fi
shift
exec 9>"$STATE/lifecycle.lock"
reamicro_lock_lifecycle || exit 1
[ ! -e "$MODDIR/disable" ] && [ ! -e "$MODDIR/remove" ] || exit 1
reamicro_safe_mode && exit 1
if [ "$1" = start ]; then rm -f "$STATE/stop" || exit 1; fi
reamicro_daemon_alive && exit 0
reamicro_module_ready || { echo "ReaMicro: module/runtime version mismatch" >&2; exit 1; }
reamicro_reset_on_start || { echo "ReaMicro: runtime reset failed" >&2; exit 1; }
if ! reamicro_active; then
  [ "$1" != start ] || exit 1
  exit 0
fi

# Remove any orphaned helper left by a killed/replaced daemon before restarting.
reamicro_stop wake || exit 1
rm -f "$STATE/wake.pid" "$STATE/wake-at" "$STATE/wake-mode"

"$BUSYBOX" nohup "$BUSYBOX" sh "$MODDIR/watchdog.sh" --reamicro-ash 9>&- </dev/null >/dev/null 2>&1 &
tries=0
while [ "$tries" -lt 30 ]; do
  reamicro_daemon_alive && exit 0
  sleep 0.2
  tries=$((tries + 1))
done
reamicro_log MODULE "startup_timeout"
echo "ReaMicro: scheduler did not acknowledge startup" >&2
exit 1
