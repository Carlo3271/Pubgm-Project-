#!/system/bin/sh
# Performance + input-latency tuning for PUBG Mobile (Exynos 9810 / starlte)
# Applied on boot via Magisk service.d

# Wait for boot to finish
until [ "$(getprop sys.boot_completed)" = "1" ]; do
  sleep 2
done
sleep 5

# CPU: lock all cores to max frequency
for cpu in 0 1 2 3 4 5 6 7; do
  echo 1950000 > /sys/devices/system/cpu/cpu$cpu/cpufreq/scaling_min_freq 2>/dev/null
done

# GPU (Mali-G72): lock to max frequency
echo 572000 > /sys/devices/platform/17500000.mali/dvfs_min_lock 2>/dev/null
echo 572000 > /sys/devices/platform/17500000.mali/dvfs_max_lock 2>/dev/null

# Devfreq (memory interface & internal bus): lock to max
echo 1794000 > /sys/class/devfreq/17000010.devfreq_mif/scaling_devfreq_min 2>/dev/null
echo 534000 > /sys/class/devfreq/17000020.devfreq_int/scaling_devfreq_min 2>/dev/null

# Vibrance handled by VisorX module (SurfaceFlinger saturation)

# System settings: disable animations
settings put global window_animation_scale 0
settings put global transition_animation_scale 0
settings put global animator_duration_scale 0
settings put global background_process_limit 0

# Input latency: max touch booster
echo 0 > /sys/class/input_booster/touch/level 2>/dev/null
echo 0 > /sys/class/input_booster/multitouch/level 2>/dev/null

# SurfaceFlinger low-latency props (runtime best-effort)
setprop debug.sf.latch_unsignaled 1
setprop debug.sf.disable_backpressure 1

# Persistent props via resetprop (take full effect after reboot)
if command -v resetprop >/dev/null 2>&1; then
  resetprop -n debug.sf.latch_unsignaled 1
  resetprop -n debug.sf.disable_backpressure 1
  resetprop -n debug.sf.early_phase_offset_ns 0
  resetprop -n debug.sf.early_app_phase_offset_ns 0
  resetprop -n debug.sf.early_gl_phase_offset_ns 0
  resetprop -n debug.sf.early_gl_app_phase_offset_ns 0
  resetprop -n debug.sf.high_fps_early_phase_offset_ns 0
  resetprop -n debug.sf.high_fps_early_gl_phase_offset_ns 0
  resetprop -n debug.sf.high_fps_late_app_phase_offset_ns 0
  resetprop -n debug.sf.phase_offset_threshold_for_next_vsync_ns 0
fi
