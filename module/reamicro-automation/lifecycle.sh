#!/system/bin/sh

reamicro_pid_matches() {
    case "$1" in ''|*[!0-9]*|0|1) return 1 ;; esac
    [ "$1" != "$$" ] || return 1
    [ -r "/proc/$1/cmdline" ] && [ -r "/proc/$1/status" ] || return 1
    IFS= read -r comm <"/proc/$1/comm" 2>/dev/null || return 1
    case "$comm" in sh|ash|bash|busybox|timeout|app_process|app_process32|app_process64|wake-timer) ;; *) return 1 ;; esac
    grep -Eq '^Uid:[[:space:]]+0([[:space:]]|$)' "/proc/$1/status" || return 1
    grep -Eq '^State:[[:space:]]+[XZ]' "/proc/$1/status" && return 1
    args=$(tr '\000' '\n' <"/proc/$1/cmdline" 2>/dev/null)
    case "$2" in
      daemon) printf '%s\n' "$args" | grep -Fxq "$MODDIR/watchdog.sh" ;;
      wake)
        # Match the exact module helper and private-state argument, not just comm.
        printf '%s\n' "$args" | grep -Fxq "$MODDIR/bin/wake-timer" &&
          printf '%s\n' "$args" | grep -Fxq "$STATE"
        ;;
      executor)
        if ! printf '%s\n' "$args" | grep -Fxq 'com.reamicro.fix.cloud.root.RootTaskMain'; then
          printf '%s\n' "$args" | grep -Fxq "$MODDIR/runner.sh"
        fi
        ;;
      legacy) printf '%s\n' "$args" | grep -Fxq /data/adb/service.d/reamicro-watchdog.sh ;;
      *) return 1 ;;
    esac
}

reamicro_pids() {
  for cmdline in /proc/[0-9]*/cmdline; do
    pid=${cmdline#/proc/}
    pid=${pid%/cmdline}
    reamicro_pid_matches "$pid" "$1" && printf '%s\n' "$pid"
  done
}

reamicro_survivors() {
  for pid in $stop_pids; do
    reamicro_pid_matches "$pid" "$stop_target" && printf '%s\n' "$pid"
  done
}

reamicro_stop() {
  stop_target=$1
  stop_pids=$(reamicro_pids "$stop_target")
  [ -n "$stop_pids" ] || return 0
  for signal in TERM KILL; do
    for pid in $stop_pids; do
      # Recheck identity immediately before signalling; PID files alone are not ownership.
      reamicro_pid_matches "$pid" "$stop_target" && kill -"$signal" "$pid" 2>/dev/null
    done
    tries=0
    while [ -n "$stop_pids" ] && [ "$tries" -lt 10 ]; do
      stop_pids=$(reamicro_survivors)
      [ -n "$stop_pids" ] || break
      sleep 0.1
      tries=$((tries + 1))
    done
    # A final sweep catches a child forked while its parent was stopping, without
    # repeatedly scanning every Android process during the bounded grace period.
    stop_pids=$(reamicro_pids "$stop_target")
    [ -n "$stop_pids" ] || return 0
  done
  echo "ReaMicro: could not stop $stop_target" >&2
  return 1
}

reamicro_cleanup_legacy() {
  rm -f /data/adb/service.d/reamicro-watchdog.sh || return 1
  reamicro_stop legacy
}

reamicro_clear_runtime() {
  rm -f "$STATE/daemon.pid" "$STATE/heartbeat" "$STATE/runner.pid" \
    "$STATE/wake.pid" "$STATE/wake-at" "$STATE/wake-mode" "$STATE/.wake.tmp" "$STATE/.root.log.tmp"
}

# Called only with lifecycle.lock held, after the manager activates this copy.
reamicro_reset_on_start() (
  [ -f "$MODDIR/reset-on-start" ] || return 0
  exec 8>"$STATE/daemon.lock"
  "$BUSYBOX" flock -n 8 || return 1
  # Never unlink locks in use, the user's opt-out, or the atomic configuration.
  # Kotlin clears the old request queue under state.lock and rebuilds next-run-at.
  for entry in "$STATE"/* "$STATE"/.[!.]* "$STATE"/..?*; do
    [ -e "$entry" ] || [ -L "$entry" ] || continue
    case "${entry##*/}" in
      state.json|stop|state.lock|execution.lock|daemon.lock|lifecycle.lock) continue ;;
      .state.json.tmp|.next-run-at.tmp) continue ;;
    esac
    rm -rf "$entry" || return 1
  done
  touch "$STATE/reset-queue" && rm -f "$MODDIR/reset-on-start" || return 1
  reamicro_log MODULE "activated version=$REAMICRO_MODULE_VERSION"
)

reamicro_lock_lifecycle() {
  lock_tries=0
  while ! "$BUSYBOX" flock -n 9; do
    [ "$lock_tries" -lt 50 ] || return 1
    sleep 0.1
    lock_tries=$((lock_tries + 1))
  done
}

reamicro_shutdown() {
  [ ! -L "$STATE" ] && [ ! -L "$MODDIR" ] || exit 1
  [ ! -e "$STATE" ] || [ -d "$STATE" ] || exit 1
  umask 077
  if [ -d "$STATE" ]; then
    chmod 700 "$STATE" && touch "$STATE/stop" || exit 1
  fi
  export ASH_STANDALONE=1
  BUSYBOX=$(find_busybox)
  if [ -d "$STATE" ] && [ -z "$BUSYBOX" ] && [ "$1" != uninstall ]; then exit 1; fi

  if [ -n "$BUSYBOX" ] && [ "$2" != --reamicro-ash ]; then
    exec "$BUSYBOX" sh "$0" --reamicro-ash
  fi
  if [ -d "$STATE" ] && [ -n "$BUSYBOX" ]; then
    exec 9>"$STATE/lifecycle.lock"
    reamicro_lock_lifecycle && touch "$STATE/stop" || exit 1
  fi

  stop_result=0
  reamicro_stop daemon || stop_result=1
  reamicro_stop wake || stop_result=1
  reamicro_stop executor || stop_result=1
  if [ "$1" = uninstall ]; then
    reamicro_cleanup_legacy || stop_result=1
  fi
  reamicro_release_wake_lock
  [ "$stop_result" -eq 0 ] || exit 1
  if [ "$1" = uninstall ]; then
    rm -rf "$STATE" && [ ! -e "$STATE" ] && [ ! -L "$STATE" ] || exit 1
    echo "ReaMicro: scheduler, legacy wake script and private credentials removed"
  elif [ -d "$STATE" ]; then
    reamicro_clear_runtime || exit 1
    reamicro_log MODULE "stopped"
  fi
}
