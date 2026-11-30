package de.robv.android.xposed;

import java.util.Set;

/**
 * Compile-time stub of the classic Xposed API. Never packaged: runtime uses
 * the framework-provided XposedBridge.
 */
public final class XposedBridge {
    private XposedBridge() {
    }

    public static void log(String text) {
        throw new RuntimeException("stub");
    }

    public static void log(Throwable t) {
        throw new RuntimeException("stub");
    }

    public static Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> hookClass,
                                                          String methodName,
                                                          XC_MethodHook callback) {
        throw new RuntimeException("stub");
    }

    public static Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> hookClass,
                                                               XC_MethodHook callback) {
        throw new RuntimeException("stub");
    }
}
