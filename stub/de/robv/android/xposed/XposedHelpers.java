package de.robv.android.xposed;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Compile-time stub of the classic Xposed API helpers. */
public final class XposedHelpers {
    private XposedHelpers() {
    }

    public static Class<?> findClass(String className, ClassLoader classLoader) {
        throw new RuntimeException("stub");
    }

    public static XC_MethodHook.Unhook findAndHookMethod(Class<?> clazz,
                                                         String methodName,
                                                         Object... parameterTypesAndCallback) {
        throw new RuntimeException("stub");
    }

    public static XC_MethodHook.Unhook findAndHookMethod(String className,
                                                         ClassLoader classLoader,
                                                         String methodName,
                                                         Object... parameterTypesAndCallback) {
        throw new RuntimeException("stub");
    }

    public static Object getStaticObjectField(Class<?> clazz, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static void setStaticObjectField(Class<?> clazz, String fieldName, Object value) {
        throw new RuntimeException("stub");
    }

    public static boolean getStaticBooleanField(Class<?> clazz, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static void setStaticBooleanField(Class<?> clazz, String fieldName, boolean value) {
        throw new RuntimeException("stub");
    }

    public static int getStaticIntField(Class<?> clazz, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static int getIntField(Object obj, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static void setIntField(Object obj, String fieldName, int value) {
        throw new RuntimeException("stub");
    }

    public static Object callStaticMethod(Class<?> clazz, String methodName, Object... args) {
        throw new RuntimeException("stub");
    }

    public static void setStaticIntField(Class<?> clazz, String fieldName, int value) {
        throw new RuntimeException("stub");
    }

    public static Object getObjectField(Object obj, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static void setObjectField(Object obj, String fieldName, Object value) {
        throw new RuntimeException("stub");
    }

    public static boolean getBooleanField(Object obj, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static void setBooleanField(Object obj, String fieldName, boolean value) {
        throw new RuntimeException("stub");
    }

    public static Object newInstance(Class<?> clazz, Object... args) {
        throw new RuntimeException("stub");
    }

    public static Field findField(Class<?> clazz, String fieldName) {
        throw new RuntimeException("stub");
    }

    public static Method findMethodExact(Class<?> clazz, String methodName, Object... parameterTypes) {
        throw new RuntimeException("stub");
    }

    public static Object callMethod(Object obj, String methodName, Object... args) {
        throw new RuntimeException("stub");
    }
}
