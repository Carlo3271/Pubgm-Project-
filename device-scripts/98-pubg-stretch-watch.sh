#!/system/bin/sh
# Auto-toggle stretch resolution for PUBG Mobile (com.tencent.ig)
PKG="com.tencent.ig"
STRETCH_W="1080"
STRETCH_H="1440"
STRETCH_D="432"

is_pubg_front() {
  dumpsys window 2>/dev/null | grep -qE "mCurrentFocus=.*${PKG}|mFocusedApp=.*${PKG}"
}

apply_stretch() {
  wm size ${STRETCH_W}x${STRETCH_H}
  wm density ${STRETCH_D}
}

reset_normal() {
  wm size reset
  wm density reset
}

state="unknown"
until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 2; done
sleep 5

while true; do
  if is_pubg_front; then
    if [ "$state" != "stretched" ]; then
      apply_stretch
      state="stretched"
    fi
  else
    if [ "$state" = "stretched" ] || [ "$state" = "unknown" ]; then
      reset_normal
      state="normal"
    fi
  fi
  sleep 2
done
