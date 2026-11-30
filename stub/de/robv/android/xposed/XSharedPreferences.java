package de.robv.android.xposed;

import java.io.File;

/** Compile-time stub of the classic Xposed shared-preferences bridge. */
public class XSharedPreferences {
    public XSharedPreferences(String packageName, String prefsName) {
    }

    public XSharedPreferences(File prefsFile) {
    }

    public void reload() {
    }

    public boolean getBoolean(String key, boolean defValue) {
        return defValue;
    }

    public String getString(String key, String defValue) {
        return defValue;
    }

    public int getInt(String key, int defValue) {
        return defValue;
    }

    public long getLong(String key, long defValue) {
        return defValue;
    }

    public float getFloat(String key, float defValue) {
        return defValue;
    }

    public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) {
        return defValues;
    }

    public boolean contains(String key) {
        return false;
    }

    public java.util.Map<String, ?> getAll() {
        return null;
    }

    public boolean makeWorldReadable() {
        return false;
    }
}
