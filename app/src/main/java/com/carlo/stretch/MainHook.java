package com.carlo.stretch;

import android.graphics.Rect;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {
    static {
        try { XposedBridge.log("Stretch: class loaded"); } catch (Throwable t) { }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if ("android".equals(lp.packageName)) {
            hookDisplayProjection(lp);
        } else {
            fixActionBarFullscreenNpe(lp);
        }
    }

    private void hookDisplayProjection(XC_LoadPackage.LoadPackageParam lp) {
        Class<?> c = XposedHelpers.findClass(
                "com.android.server.display.DisplayDevice", lp.classLoader);
        XC_MethodHook h = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    Object info = p.thisObject.getClass()
                            .getMethod("getDisplayDeviceInfoLocked").invoke(p.thisObject);
                    if (XposedHelpers.getIntField(info, "type") != 1) return;
                    int w = XposedHelpers.getIntField(info, "width");
                    int hgt = XposedHelpers.getIntField(info, "height");
                    // Android 16 signature:
                    // setProjectionLocked(Transaction, int rotation, Rect layerStackRect,
                    //                     Rect displayRect, DebugTransactionDetails)
                    int rot = -1;
                    for (Object a : p.args) {
                        if (a instanceof Integer) { rot = (Integer) a; break; }
                    }
                    if (rot < 0) return;
                    Rect target = null;
                    for (Object a : p.args) {
                        if (a instanceof Rect) target = (Rect) a;
                    }
                    // target now points at the last Rect arg (displayRect)
                    if (target == null) return;
                    boolean side = rot == 1 || rot == 3;
                    target.set(0, 0, side ? hgt : w, side ? w : hgt);
                    XposedBridge.log("Stretch: " + target + " rot=" + rot);
                } catch (Throwable t) {
                    XposedBridge.log("Stretch err: " + t);
                }
            }
        };
        int count = XposedBridge.hookAllMethods(c, "setProjectionLocked", h).size();
        XposedBridge.log("Stretch hooks: " + count);
    }

    /**
     * Android 10 bug: WindowDecorActionBar.init() installs the visibility callback
     * before assigning mContainerView / mContext. If the window is already fullscreen,
     * that callback immediately runs hideForSystem() -> doHide(), which dereferences
     * those still-null fields and throws NullPointerException.
     *
     * PUBG's Facebook login flow opens com.facebook.CustomTabActivity, which uses a
     * normal action-bar theme; with fullscreen forced, that NPE kills the process.
     *
     * Fix: while the bar is uninitialised (mContext == null) skip the hide/show
     * animation, then re-apply the correct visibility once init() has finished.
     */
    private void fixActionBarFullscreenNpe(XC_LoadPackage.LoadPackageParam lp) {
        try {
            Class<?> bar = XposedHelpers.findClass(
                    "com.android.internal.app.WindowDecorActionBar", lp.classLoader);
            final Field contextField = bar.getDeclaredField("mContext");
            final Field nowShowingField = bar.getDeclaredField("mNowShowing");
            final Method updateVisibility =
                    bar.getDeclaredMethod("updateVisibility", boolean.class);
            contextField.setAccessible(true);
            nowShowingField.setAccessible(true);
            updateVisibility.setAccessible(true);

            XC_MethodHook skipWhileUninitialized = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        if (contextField.get(p.thisObject) == null) {
                            p.setResult(null);
                        }
                    } catch (Throwable t) {
                        XposedBridge.log("Stretch guard err: " + t);
                    }
                }
            };
            XposedBridge.hookAllMethods(bar, "doHide", skipWhileUninitialized);
            XposedBridge.hookAllMethods(bar, "doShow", skipWhileUninitialized);

            XposedBridge.hookAllMethods(bar, "init", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        // init() fires the visibility callback before mContext and
                        // mContainerView are assigned, so the hide/show was skipped.
                        // Re-apply it now that the action bar is fully built.
                        nowShowingField.setBoolean(p.thisObject, true);
                        updateVisibility.invoke(p.thisObject, true);
                    } catch (Throwable t) {
                        XposedBridge.log("Stretch guard err: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("Stretch guard err: " + t);
        }
    }

}
