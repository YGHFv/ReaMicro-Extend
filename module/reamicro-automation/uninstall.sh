#!/system/bin/sh
MODDIR=${0%/*}
[ ! -L "$MODDIR" ] || exit 1
. "$MODDIR/common.sh"
. "$MODDIR/lifecycle.sh"
reamicro_shutdown uninstall "$1"
