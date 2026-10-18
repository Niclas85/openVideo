#!/system/bin/sh
# Loaded only by an explicitly enabled debug build, and only on an emulator.
if [ "$(getprop ro.kernel.qemu)" = "1" ]; then
    compat_dir="${0%/*}"
    export LD_PRELOAD="$compat_dir/libopenvideo_emulator_cpu.so${LD_PRELOAD:+:$LD_PRELOAD}"
fi
exec "$@"
