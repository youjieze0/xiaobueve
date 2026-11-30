package de.robv.android.xposed;

import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * Compile-time stub of the classic Xposed API. The real interface is provided
 * by LSPosed / Xposed at runtime; this file is never packaged into the module.
 */
public interface IXposedHookLoadPackage {
    void handleLoadPackage(LoadPackageParam lpparam) throws Throwable;
}
