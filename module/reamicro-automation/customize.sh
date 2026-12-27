#!/system/bin/sh

[ "$BOOTMODE" = true ] || abort "请在已启动的 Android 系统中通过 Root 管理器安装，不支持 Recovery 安装"
MODDIR=$MODPATH
ui_print "阅微本地任务 Root 独立执行器（实验性）"
if [ "$APATCH" = true ] || [ "$APATCH" = 1 ] || [ -n "$KERNELPATCH" ]; then
  ui_print "- APatch"
elif [ "$KSU" = true ] || [ "$KSU" = 1 ]; then
  ui_print "- KernelSU"
elif [ -n "$MAGISK_VER" ]; then
  ui_print "- Magisk"
else
  abort "仅支持 KernelSU / Magisk / APatch 模块安装器"
fi
api=${API:-$(getprop ro.build.version.sdk)}
case "$api" in ''|*[!0-9]*) abort "无法读取 Android API 版本" ;; esac
[ "$api" -ge 26 ] || abort "此模块需要 Android 8.0（API 26）及以上"
for required in lifecycle.sh stop.sh common.sh service.sh watchdog.sh runner.sh uninstall.sh action.sh; do
  [ -f "$MODPATH/$required" ] && [ -s "$MODPATH/$required" ] &&
    [ ! -L "$MODPATH/$required" ] || abort "模块包不完整：$required"
done
[ -s "$MODPATH/bin/wake-timer" ] && [ ! -L "$MODPATH/bin/wake-timer" ] || abort "模块包不完整：bin/wake-timer"
[ "$(getprop ro.product.cpu.abi)" = arm64-v8a ] || abort "此模块的内核唤醒组件需要 arm64 设备"
[ "$(sed -n 's/^id=//p' "$MODPATH/module.prop")" = reamicro_automation ] || abort "模块 ID 不匹配"
. "$MODPATH/common.sh"
module_version_code=$(sed -n 's/^versionCode=//p' "$MODPATH/module.prop")
[ "$module_version_code" = "$REAMICRO_MODULE_VERSION" ] || \
  abort "脚本与模块版本不匹配：module.prop=$module_version_code，common.sh=$REAMICRO_MODULE_VERSION"
BUSYBOX=$(find_busybox) || abort "未找到包含 sh / flock / timeout / nohup 的 BusyBox，不能安全运行任务"
ui_print "- BusyBox: $BUSYBOX"
for script in "$MODPATH"/*.sh; do
  "$BUSYBOX" sh -n "$script" || abort "模块脚本语法错误：${script##*/}"
done
printf '%s\n' "$BUSYBOX" >"$MODPATH/busybox.path" || abort "无法保存 BusyBox 运行器路径"
set_perm_recursive "$MODPATH" 0 0 0755 0644
for script in "$MODPATH"/*.sh; do
  set_perm "$script" 0 0 0755
done
set_perm "$MODPATH/bin/wake-timer" 0 0 0755
touch "$MODPATH/skip_mount" || abort "无法设置纯脚本模块标记"
. "$MODPATH/lifecycle.sh"
reamicro_cleanup_legacy || abort "无法清理旧版唤醒脚本"
# All three installers stage files before switching the active module.
touch "$MODPATH/reset-on-start" || abort "无法标记首次启动"
ui_print "- 独立执行器和内核唤醒组件，不挂载 system，不需要 Metamodule"
ui_print "- 更新生效时保留任务配置、进度和近期记录，清理旧日志与临时状态"
ui_print "- 请按管理器提示重启，再到独立应用的任务设置中检测 Root"
ui_print "- 首次安装后请手动开启 Root 增强"
ui_print "- Action 按钮打开主界面；卸载前请先在应用内关闭 Root 增强"
