package com.dafeiyu.eve;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spanned;
import android.view.inputmethod.EditorInfo;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * 大肥鱼 · 小布输入法全局光效
 *
 * 逆向自 com.oplus.keyboard 1.9.25.17-mkt：
 *  1. com.oplus.keyboard.input.manager.v.a(EditorInfo, boolean) 调
 *     com.oplus.drs.core.db.a.D(EditorInfo)，D() 里写死系统应用白名单；
 *     命中才得到 blurApp（base.util.f.c）。
 *  2. 材质光效入口 base.util.f.b() 要求 版本>=40 + 跟随系统深色 + blurApp。
 *  3. v.a() 里还有第二道包名条件：只有 com.heytap.quicksearchbox 或
 *     「设置 + 特定输入框」才把夜间材质标志 base.theme.util.g.b 置 true。
 *  4. COUIShadowEdgeDrawable 的描边光效只在 f.b() 为 true 时创建。
 *
 * 本模块：
 *  - D() 恒 true；f.b() 恒 true；
 *  - v.a() 执行期间把包名伪装成 com.heytap.quicksearchbox，返回后还原；
 *  - 按设置缩放 COUIShadowEdgeDrawable 的线条/渐隐透明度；
 *  - 按设置修改 ViewRootManager 的模糊半径；
 *  - 注册 ping 广播接收器，让模块 UI 能显示“LSPosed 是否真的连上了”。
 *
 * 传统 Xposed API（xposedminversion=82），兼容 LSPosed 1.x / 2.x。
 */
public final class GlowModule implements IXposedHookLoadPackage {

    private static final String TAG = "DafeiyuGlow";
    private static final String TARGET_PACKAGE = "com.oplus.keyboard";

    private static final String CLS_GATE = "com.oplus.drs.core.db.a";
    private static final String CLS_BLUR_UTILS = "com.oplus.keyboard.base.util.f";
    private static final String CLS_INPUT_CONNECT = "com.oplus.keyboard.input.manager.v";
    private static final String CLS_THEME_UTIL = "com.oplus.keyboard.base.theme.util.g";
    private static final String CLS_SHADOW_EDGE = "com.coui.appcompat.shadowedge.COUIShadowEdgeDrawable";
    private static final String CLS_VIEW_ROOT_MANAGER = "com.oplus.view.ViewRootManager";

    private static final String FAKE_SYSTEM_PACKAGE = "com.heytap.quicksearchbox";
    private static final String ORIGINAL_PACKAGE = "dafeiyu_original_package";

    private static volatile boolean sEnabled = Prefs.DEFAULT_ENABLED;
    private static volatile float sAlpha = Prefs.DEFAULT_ALPHA / 100f;
    private static volatile int sBlur = Prefs.DEFAULT_BLUR;
    private static volatile boolean sForceNight = Prefs.DEFAULT_FORCE_NIGHT;
    private static volatile int sPhraseLimit = Prefs.DEFAULT_PHRASE_LIMIT;

    private static final AtomicBoolean sReceiverRegistered = new AtomicBoolean(false);
    private static final AtomicInteger sFilterHits = new AtomicInteger();
    private static final AtomicInteger sKAHits = new AtomicInteger();
    private static final AtomicInteger sKAFindFails = new AtomicInteger();
    private static final AtomicInteger sManualInserts = new AtomicInteger();
    private static final AtomicInteger s500Toasts = new AtomicInteger();
    private static final AtomicInteger sKXHits = new AtomicInteger();
    private static final AtomicInteger sLFHits = new AtomicInteger();
    private static final AtomicInteger sTFHits = new AtomicInteger();
    private static final AtomicInteger sEnableHits = new AtomicInteger();
    private static final AtomicInteger sTextChanges = new AtomicInteger();
    private static volatile int sLastTextLength = -1;
    private static final AtomicInteger sPhraseTruncSkips = new AtomicInteger();
    private static final AtomicInteger sBlurHits = new AtomicInteger();
    private static volatile int sLastBlurRadius = -1;
    private static final AtomicInteger sBgColorHits = new AtomicInteger();
    private static volatile String s500Stack = "";
    private static volatile String sHookStatus = "";

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        if (lpparam == null || !TARGET_PACKAGE.equals(lpparam.packageName)) {
            return;
        }
        if (lpparam.classLoader == null) {
            log("classLoader is null, skip");
            return;
        }

        reloadPrefs();
        log("loaded in " + lpparam.packageName
                + " enabled=" + sEnabled + " alpha=" + sAlpha
                + " blur=" + sBlur + " night=" + sForceNight);

        if (!sEnabled) {
            log("module disabled by user, skip hooks");
            return;
        }

        final ClassLoader cl = lpparam.classLoader;

        Class<?> gateClass = null;
        Class<?> blurUtils = null;
        Class<?> themeUtil = null;
        Class<?> inputConnect = null;

        try {
            gateClass = XposedHelpers.findClass(CLS_GATE, cl);
        } catch (Throwable t) {
            log("gate class not found: " + CLS_GATE + " -> " + t);
        }
        try {
            blurUtils = XposedHelpers.findClass(CLS_BLUR_UTILS, cl);
        } catch (Throwable t) {
            log("blur utils not found: " + CLS_BLUR_UTILS + " -> " + t);
        }
        try {
            themeUtil = XposedHelpers.findClass(CLS_THEME_UTIL, cl);
        } catch (Throwable t) {
            log("theme util not found: " + CLS_THEME_UTIL + " -> " + t);
        }
        try {
            inputConnect = XposedHelpers.findClass(CLS_INPUT_CONNECT, cl);
        } catch (Throwable t) {
            log("input connect not found: " + CLS_INPUT_CONNECT + " -> " + t);
        }

        StringBuilder status = new StringBuilder();

        // 1) 系统应用白名单 gate
        if (gateClass != null) {
            try {
                XposedHelpers.findAndHookMethod(gateClass, "D", EditorInfo.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        param.setResult(Boolean.TRUE);
                    }
                });
                status.append("D:OK ");
                log("hook OK: " + CLS_GATE + ".D(EditorInfo) -> true");
            } catch (Throwable t) {
                status.append("D:FAIL ");
                log("hook FAILED: " + CLS_GATE + ".D -> " + t);
            }
        } else {
            status.append("D:NOCLASS ");
        }

        // 2) 材质光效总开关
        if (blurUtils != null) {
            try {
                XposedHelpers.findAndHookMethod(blurUtils, "b", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        param.setResult(Boolean.TRUE);
                    }
                });
                status.append("f.b:OK ");
                log("hook OK: " + CLS_BLUR_UTILS + ".b() -> true");
            } catch (Throwable t) {
                status.append("f.b:FAIL ");
                log("hook FAILED: " + CLS_BLUR_UTILS + ".b -> " + t);
            }
        } else {
            status.append("f.b:NOCLASS ");
        }

        // 3) InputConnectManager.a(EditorInfo, boolean)
        final Class<?> finalBlurUtils = blurUtils;
        final Class<?> finalThemeUtil = themeUtil;
        if (inputConnect != null) {
            try {
                XposedHelpers.findAndHookMethod(inputConnect, "a", EditorInfo.class, boolean.class,
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                Object arg = param.args != null && param.args.length > 0 ? param.args[0] : null;
                                if (arg instanceof EditorInfo) {
                                    EditorInfo info = (EditorInfo) arg;
                                    param.setObjectExtra(ORIGINAL_PACKAGE, info.packageName);
                                    info.packageName = FAKE_SYSTEM_PACKAGE;
                                }
                            }

                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                Object arg = param.args != null && param.args.length > 0 ? param.args[0] : null;
                                if (arg instanceof EditorInfo) {
                                    Object original = param.getObjectExtra(ORIGINAL_PACKAGE);
                                    if (original instanceof String) {
                                        ((EditorInfo) arg).packageName = (String) original;
                                    }
                                }
                                // 每个输入会话刷新一次设置，不用重启输入法
                                reloadPrefs();
                                loadHostPrefsIfPossible();
                                if (sForceNight) {
                                    setTrue(finalBlurUtils, "c");
                                    setTrue(finalThemeUtil, "b");
                                }
                            }
                        });
                status.append("v.a:OK ");
                log("hook OK: " + CLS_INPUT_CONNECT + ".a(EditorInfo, boolean)");
            } catch (Throwable t) {
                status.append("v.a:FAIL ");
                log("hook FAILED: " + CLS_INPUT_CONNECT + ".a -> " + t);
            }
        } else {
            status.append("v.a:NOCLASS ");
        }

        // 4) 光效透明度：缩放 COUIShadowEdgeDrawable 的线条/渐隐 alpha
        try {
            Class<?> edge = XposedHelpers.findClass(CLS_SHADOW_EDGE, cl);
            XposedHelpers.findAndHookMethod(edge, "setLineAlpha", float.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length > 0 && param.args[0] instanceof Float) {
                        param.args[0] = ((Float) param.args[0]) * sAlpha;
                    }
                }
            });
            XposedHelpers.findAndHookMethod(edge, "setFadeAlpha", float.class, float.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.args != null && param.args.length >= 2) {
                                if (param.args[0] instanceof Float) {
                                    param.args[0] = ((Float) param.args[0]) * sAlpha;
                                }
                                if (param.args[1] instanceof Float) {
                                    param.args[1] = ((Float) param.args[1]) * sAlpha;
                                }
                            }
                        }
                    });
            status.append("alpha:OK ");
            log("hook OK: COUIShadowEdgeDrawable line/fade alpha");
        } catch (Throwable t) {
            status.append("alpha:FAIL ");
            log("hook FAILED: shadow edge alpha -> " + t);
        }

        // 4.5) 键盘玻璃背景色透明度：bgColorBlur 的 alpha 按设置缩放
        try {
            Class<?> res = XposedHelpers.findClass("com.bumptech.glide.d", cl);
            Class<?> mode = XposedHelpers.findClass(
                    "com.oplus.keyboard.base.theme.enums.ThemeCompatMode", cl);
            XposedHelpers.findAndHookMethod(res, "P", String.class, mode, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object result = param.getResult();
                    if (result instanceof Integer && param.args != null && param.args.length > 0) {
                        String key = param.args[0] instanceof String ? (String) param.args[0] : "";
                        if (key != null && key.contains("Blur")) {
                            int color = (Integer) result;
                            int alpha = (int) (((color >>> 24) & 0xff) * sAlpha);
                            if (alpha < 0) {
                                alpha = 0;
                            } else if (alpha > 255) {
                                alpha = 255;
                            }
                            param.setResult((alpha << 24) | (color & 0x00ffffff));
                        }
                    }
                }
            });
            status.append("bg:OK ");
            log("hook OK: bgColorBlur alpha");
        } catch (Throwable t) {
            status.append("bg:SKIP ");
            log("hook skipped: bgColorBlur alpha -> " + t);
        }

        // 5) 模糊强度：修改 ViewRootManager 的模糊半径（悬浮键盘 / 背景模糊路径）
        try {
            Class<?> vrm = XposedHelpers.findClass(CLS_VIEW_ROOT_MANAGER, cl);
            XposedHelpers.findAndHookMethod(vrm, "setBlurRadius", int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length > 0) {
                        try {
                            Object old = param.args[0];
                            sLastBlurRadius = old instanceof Integer ? (Integer) old : -1;
                        } catch (Throwable ignored) {
                        }
                        param.args[0] = sBlur;
                        sBlurHits.incrementAndGet();
                    }
                }
            });
            status.append("blur:OK ");
            log("hook OK: ViewRootManager.setBlurRadius -> " + sBlur);
        } catch (Throwable t) {
            status.append("blur:SKIP ");
            log("hook skipped: ViewRootManager.setBlurRadius -> " + t);
        }

        sHookStatus = status.toString().trim();
        log("all hooks: " + sHookStatus);

        installPhraseLimitHooks(cl, status);
        installWindowBackgroundHook(cl, status);
        sHookStatus = status.toString().trim();
        log("all hooks (with phrase): " + sHookStatus);

        registerPingReceiver();
    }

    // ---------------------------------------------------------------- 窗口背景

    /** 键盘圆角外侧那层白色底，来自输入法窗口背景；置成全透明。 */
    private static void installWindowBackgroundHook(ClassLoader cl, StringBuilder status) {
        try {
            Class<?> imeService = XposedHelpers.findClass("com.oplus.keyboard.service.ImeService", cl);
            XC_MethodHook hook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    clearWindowBackground(param.thisObject);
                }
            };
            XposedHelpers.findAndHookMethod(imeService, "onCreate", hook);
            try {
                XposedHelpers.findAndHookMethod(imeService, "onWindowShown", hook);
            } catch (Throwable ignored) {
            }
            status.append("winbg:OK ");
            log("hook OK: ImeService window background -> transparent");
        } catch (Throwable t) {
            status.append("winbg:FAIL ");
            log("hook FAILED: window background -> " + t);
        }
    }

    private static void clearWindowBackground(Object service) {
        if (service == null) {
            return;
        }
        try {
            Object dialog = XposedHelpers.callMethod(service, "getWindow");
            if (dialog == null) {
                return;
            }
            Object window = XposedHelpers.callMethod(dialog, "getWindow");
            if (window == null) {
                return;
            }
            XposedHelpers.callMethod(window, "setBackgroundDrawable", new ColorDrawable(0));
            log("window background cleared");
        } catch (Throwable t) {
            log("clear window background failed: " + t);
        }
    }

    // ---------------------------------------------------------------- 剪贴板常用语

    /**
     * 常用语原本有 500 字限制，散落在三处：
     *  1. PhraseHeaderView 内容编辑框的 InputFilter（com.oplus.keyboard.input.view.head.V）
     *  2. 剪贴板「添加到常用语」的前置检查（com.oplus.keyboard.input.view.body.F.l）
     *  3. 按键输入事件里的长度检查（com.oplus.keyboard.input.event.k.A）
     * sPhraseLimit == 0 表示不限制。
     */
    private static void installPhraseLimitHooks(ClassLoader cl, StringBuilder status) {
        // 1) 编辑框输入限制
        try {
            Class<?> filterCls = XposedHelpers.findClass("com.oplus.keyboard.input.view.head.V", cl);
            XposedHelpers.findAndHookMethod(filterCls, "filter",
                    CharSequence.class, int.class, int.class, Spanned.class, int.class, int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                if (sPhraseLimit <= 0) {
                                    // 无限模式：无条件放行，避免任何分支/异常把原 500 逻辑放回来
                                    param.setResult(null);
                                    sFilterHits.incrementAndGet();
                                    return;
                                }
                                CharSequence source = (CharSequence) param.args[0];
                                if (source == null || source.length() == 0) {
                                    return;
                                }
                                int start = (Integer) param.args[1];
                                int end = (Integer) param.args[2];
                                CharSequence dest = (CharSequence) param.args[3];
                                int dstart = (Integer) param.args[4];
                                int dend = (Integer) param.args[5];
                                int current = dest == null ? 0 : dest.length();
                                int newLength = current - (dend - dstart) + (end - start);
                                if (newLength > sPhraseLimit) {
                                    param.setResult("");
                                }
                            } catch (Throwable t) {
                                log("phrase filter error: " + t);
                            }
                        }
                    });
            status.append("phrase:OK ");
            log("hook OK: phrase content filter");
        } catch (Throwable t) {
            status.append("phrase:FAIL ");
            log("hook FAILED: phrase filter -> " + t);
        }

        // 2) 剪贴板「添加到常用语」的超长拒绝
        try {
            final Class<?> bodyCls = XposedHelpers.findClass("com.oplus.keyboard.input.view.body.F", cl);
            final Class<?> dataCls = XposedHelpers.findClass("com.oplus.keyboard.db.clipboard.f", cl);
            XposedHelpers.findAndHookMethod(bodyCls, "l", dataCls, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object data = param.args != null && param.args.length > 0 ? param.args[0] : null;
                        if (data == null) {
                            return;
                        }
                        String content = clipContent(data);
                        if (content == null) {
                            return;
                        }
                        int limit = sPhraseLimit;
                        if (limit <= 0 && content.length() > 500) {
                            // 原方法会因 500 字直接 return，这里自己启动添加协程
                            if (addClipToCommonPhrase(param.thisObject, data, bodyCls, dataCls, cl)) {
                                param.setResult(null);
                            }
                        } else if (limit > 0 && content.length() > limit) {
                            param.setResult(null); // 超过用户设定值，静默拒绝
                        }
                    } catch (Throwable t) {
                        log("clip phrase hook error: " + t);
                    }
                }
            });
            status.append("clip:OK ");
            log("hook OK: clip -> common phrase");
        } catch (Throwable t) {
            status.append("clip:FAIL ");
            log("hook FAILED: clip add -> " + t);
        }

        // 3) 按键输入事件的 500 字检查
        try {
            final Class<?> eventCls = XposedHelpers.findClass("com.oplus.keyboard.input.event.k", cl);
            final Class<?> entityCls = XposedHelpers.findClass("com.oplus.keyboard.base.entity.f", cl);
            final Class<?> contCls = XposedHelpers.findClass("kotlinx.coroutines.r", cl);
            XposedHelpers.findAndHookMethod(eventCls, "A", entityCls, String.class, contCls,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (sPhraseLimit > 0) {
                                return;
                            }
                            try {
                                sKAHits.incrementAndGet();
                                Object editText = findContentEditText(cl);
                                if (editText == null) {
                                    sKAFindFails.incrementAndGet();
                                    return;
                                }
                                param.setObjectExtra("feiyu_et", editText);
                                param.setObjectExtra("feiyu_len_before", textLength(editText));
                                if (!XposedHelpers.getBooleanField(editText, "b")) {
                                    XposedHelpers.setBooleanField(editText, "b", true);
                                    param.setObjectExtra("feiyu_b_true", editText);
                                }
                            } catch (Throwable t) {
                                log("kA before error: " + t);
                            }
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object editText = param.getObjectExtra("feiyu_b_true");
                            if (editText != null) {
                                try {
                                    XposedHelpers.setBooleanField(editText, "b", false);
                                } catch (Throwable ignored) {
                                }
                            }
                            if (sPhraseLimit > 0) {
                                return;
                            }
                            // 兜底：A 被 500 检查拒绝时，手动把待上屏文本塞进编辑框
                            try {
                                Object et = param.getObjectExtra("feiyu_et");
                                Object beforeObj = param.getObjectExtra("feiyu_len_before");
                                if (et == null || !(beforeObj instanceof Integer)) {
                                    return;
                                }
                                int before = (Integer) beforeObj;
                                int after = textLength(et);
                                Object text = param.args != null && param.args.length > 1 ? param.args[1] : null;
                                if (!(text instanceof String) || ((String) text).isEmpty()) {
                                    return;
                                }
                                if (before >= 499 && after == before) {
                                    Object editable = XposedHelpers.callMethod(et, "getText");
                                    if (editable instanceof Editable) {
                                        Editable ed = (Editable) editable;
                                        int cursor = ed.length();
                                        try {
                                            Object sel = XposedHelpers.callMethod(et, "getSelectionEnd");
                                            if (sel instanceof Integer) {
                                                cursor = (Integer) sel;
                                            }
                                        } catch (Throwable ignored) {
                                        }
                                        cursor = Math.max(0, Math.min(cursor, ed.length()));
                                        ed.insert(cursor, (String) text);
                                        sManualInserts.incrementAndGet();
                                    }
                                }
                            } catch (Throwable t) {
                                log("kA fallback insert error: " + t);
                            }
                        }
                    });
            status.append("kA:OK ");
            log("hook OK: phrase key-event length check");
        } catch (Throwable t) {
            status.append("kA:FAIL ");
            log("hook FAILED: phrase key-event check -> " + t);
        }

        // 3.5) 真正的 500 拦截入口：event.k.x()，返回 true 表示超限
        try {
            final Class<?> eventCls2 = XposedHelpers.findClass("com.oplus.keyboard.input.event.k", cl);
            XposedHelpers.findAndHookMethod(eventCls2, "x", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (sPhraseLimit <= 0) {
                        param.setResult(Boolean.FALSE);
                        sKXHits.incrementAndGet();
                        try {
                            Object et = findContentEditText(cl);
                            if (et != null) {
                                XposedHelpers.callMethod(et, "setEnabled", true);
                                XposedHelpers.callMethod(et, "setFocusable", true);
                                XposedHelpers.callMethod(et, "setFocusableInTouchMode", true);
                                XposedHelpers.callMethod(et, "setTextIsSelectable", true);
                                sEnableHits.incrementAndGet();
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            });
            status.append("kX:OK ");
            log("hook OK: event.k.x() -> false");
        } catch (Throwable t) {
            status.append("kX:FAIL ");
            log("hook FAILED: event.k.x -> " + t);
        }

        // 3.55) 编辑框重新设置 filters 时，把 LengthFilter 全部摘掉
        try {
            Class<?> tvCls = XposedHelpers.findClass("android.widget.TextView", cl);
            final Class<?> customEdit = XposedHelpers.findClass(
                    "com.oplus.keyboard.base.widget.CustomEditText", cl);
            XposedHelpers.findAndHookMethod(tvCls, "setFilters",
                    android.text.InputFilter[].class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (sPhraseLimit > 0) {
                                return;
                            }
                            try {
                                if (param.thisObject == null || !customEdit.isInstance(param.thisObject)) {
                                    return;
                                }
                                android.text.InputFilter[] filters =
                                        (android.text.InputFilter[]) param.args[0];
                                if (filters == null) {
                                    return;
                                }
                                java.util.List<android.text.InputFilter> kept = new java.util.ArrayList<>();
                                for (android.text.InputFilter filter : filters) {
                                    if (filter instanceof android.text.InputFilter.LengthFilter) {
                                        continue;
                                    }
                                    kept.add(filter);
                                }
                                if (kept.size() != filters.length) {
                                    param.args[0] = kept.toArray(new android.text.InputFilter[0]);
                                    sTFHits.incrementAndGet();
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    });
            status.append("tf:OK ");
            log("hook OK: CustomEditText setFilters -> drop LengthFilter");
        } catch (Throwable t) {
            status.append("tf:FAIL ");
            log("hook FAILED: setFilters -> " + t);
        }

        // 3.6) 布局 XML 的 android:maxLength=500 生成的 LengthFilter（静默截断）
        try {
            Class<?> lfCls = XposedHelpers.findClass("android.text.InputFilter$LengthFilter", cl);
            XposedHelpers.findAndHookMethod(lfCls, "filter",
                    CharSequence.class, int.class, int.class, Spanned.class, int.class, int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (sPhraseLimit <= 0) {
                                param.setResult(null);
                                sLFHits.incrementAndGet();
                            }
                        }
                    });
            status.append("lf:OK ");
            log("hook OK: LengthFilter -> unlimited");
        } catch (Throwable t) {
            status.append("lf:FAIL ");
            log("hook FAILED: LengthFilter -> " + t);
        }

        // 3.65) 真正的截断者：PhraseHeaderView 文本变化协程会把 >500 的内容截回 500
        try {
            Class<?> truncCls = XposedHelpers.findClass(
                    "com.oplus.keyboard.input.view.head.PhraseHeaderView$initEditText$11$onTextChanged$1", cl);
            final Class<?> unitCls = XposedHelpers.findClass("kotlin.q", cl);
            XposedHelpers.findAndHookMethod(truncCls, "invokeSuspend", Object.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (sPhraseLimit <= 0) {
                        try {
                            updatePhraseCounter(param.thisObject);
                        } catch (Throwable t) {
                            log("update phrase counter failed: " + t);
                        }
                        try {
                            param.setResult(XposedHelpers.getStaticObjectField(unitCls, "a"));
                            sPhraseTruncSkips.incrementAndGet();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            });
            status.append("trunc:OK ");
            log("hook OK: PhraseHeaderView truncate coroutine skipped");
        } catch (Throwable t) {
            status.append("trunc:FAIL ");
            log("hook FAILED: truncate coroutine -> " + t);
        }

        // 3.68) 按键区容器背景：把不透明底色换成和工具栏一样的半透明模糊色
        try {
            Class<?> resCls = XposedHelpers.findClass("android.content.res.Resources", cl);
            XC_MethodHook colorHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length == 0
                                || !(param.args[0] instanceof Integer)) {
                            return;
                        }
                        int id = (Integer) param.args[0];
                        if (id == 0x7f0601ea) { // color_keyboard_bg_light
                            param.setResult(0x990d0d0d); // 与 color_keyboard_bg_blur_dark 一致
                            sBgColorHits.incrementAndGet();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            };
            XposedHelpers.findAndHookMethod(resCls, "getColor", int.class, colorHook);
            try {
                XposedHelpers.findAndHookMethod(resCls, "getColor", int.class,
                        android.content.res.Resources.Theme.class, colorHook);
            } catch (Throwable ignored) {
            }
            status.append("kbBg:OK ");
            log("hook OK: keyboard bg color -> translucent");
        } catch (Throwable t) {
            status.append("kbBg:FAIL ");
            log("hook FAILED: keyboard bg color -> " + t);
        }

        // 3.7) 文本变化监控：确认输入到底有没有进 EditText
        try {
            Class<?> tvCls2 = XposedHelpers.findClass("android.widget.TextView", cl);
            final Class<?> customEdit2 = XposedHelpers.findClass(
                    "com.oplus.keyboard.base.widget.CustomEditText", cl);
            XposedHelpers.findAndHookMethod(tvCls2, "onTextChanged",
                    CharSequence.class, int.class, int.class, int.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                if (param.thisObject == null || !customEdit2.isInstance(param.thisObject)) {
                                    return;
                                }
                                Object text = param.args != null && param.args.length > 0 ? param.args[0] : null;
                                if (text instanceof CharSequence) {
                                    sLastTextLength = ((CharSequence) text).length();
                                    sTextChanges.incrementAndGet();
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    });
            status.append("tc:OK ");
            log("hook OK: CustomEditText onTextChanged monitor");
        } catch (Throwable t) {
            status.append("tc:FAIL ");
            log("hook FAILED: onTextChanged monitor -> " + t);
        }

        // 4) 诊断：抓 500 提示的调用栈
        try {
            Class<?> toastCls = XposedHelpers.findClass("com.oplus.keyboard.base.manager.C", cl);
            XposedHelpers.findAndHookMethod(toastCls, "b", String.class, boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                Object msg = param.args != null && param.args.length > 0 ? param.args[0] : null;
                                if (!(msg instanceof String) || !((String) msg).contains("500")) {
                                    return;
                                }
                                s500Toasts.incrementAndGet();
                                StringBuilder sb = new StringBuilder();
                                StackTraceElement[] st = new Throwable().getStackTrace();
                                for (int i = 1; i < st.length && sb.length() < 320; i++) {
                                    String cn = st[i].getClassName();
                                    if (cn.startsWith("de.robv") || cn.startsWith("io.github.libxposed")
                                            || cn.contains("Xposed") || cn.startsWith("java.lang")) {
                                        continue;
                                    }
                                    sb.append(cn).append('#').append(st[i].getMethodName()).append(' ');
                                }
                                s500Stack = sb.toString();
                                log("500 toast from: " + s500Stack);
                            } catch (Throwable t) {
                                log("toast hook error: " + t);
                            }
                        }
                    });
            status.append("toast:OK ");
            log("hook OK: 500 toast diagnostics");
        } catch (Throwable t) {
            status.append("toast:FAIL ");
            log("hook FAILED: toast diagnostics -> " + t);
        }
    }

    private static String clipContent(Object data) {
        try {
            Object item = XposedHelpers.getObjectField(data, "a");
            if (item == null) {
                return null;
            }
            Object content = XposedHelpers.getObjectField(item, "c");
            return content instanceof String ? (String) content : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 复刻 F.l() 后半段的“启动添加协程”，用于绕过 500 字前置检查。 */
    private static boolean addClipToCommonPhrase(Object view, Object data,
                                                Class<?> bodyCls, Class<?> dataCls, ClassLoader cl) {
        if (view == null || data == null) {
            return false;
        }
        try {
            Class<?> lifecycleM = XposedHelpers.findClass("androidx.lifecycle.m", cl);
            Class<?> ownerCls = XposedHelpers.findClass("androidx.lifecycle.z", cl);
            java.lang.reflect.Method iMethod = lifecycleM.getDeclaredMethod("i", ownerCls);
            iMethod.setAccessible(true);
            Object scope = iMethod.invoke(null, view);
            Class<?> lambdaCls = XposedHelpers.findClass(
                    "com.oplus.keyboard.input.view.body.ClipBoardView$onAddToCommonPhraseViewClicked$1", cl);
            Class<?> contCls = XposedHelpers.findClass("kotlin.coroutines.b", cl);
            java.lang.reflect.Constructor<?> ctor = lambdaCls.getDeclaredConstructor(dataCls, bodyCls, contCls);
            ctor.setAccessible(true);
            Object lambda = ctor.newInstance(data, view, null);

            Class<?> coroutinesB = XposedHelpers.findClass("kotlinx.coroutines.B", cl);
            Class<?> scopeCls = XposedHelpers.findClass("kotlinx.coroutines.z", cl);
            Class<?> ctxCls = XposedHelpers.findClass("kotlin.coroutines.g", cl);
            Class<?> startCls = XposedHelpers.findClass("kotlinx.coroutines.CoroutineStart", cl);
            Class<?> fnCls = XposedHelpers.findClass("kotlin.jvm.functions.p", cl);
            Class<?> emptyCtxCls = XposedHelpers.findClass("kotlin.coroutines.EmptyCoroutineContext", cl);
            Object emptyCtx = XposedHelpers.getStaticObjectField(emptyCtxCls, "INSTANCE");

            java.lang.reflect.Method w = coroutinesB.getDeclaredMethod(
                    "w", scopeCls, ctxCls, startCls, fnCls, int.class);
            w.setAccessible(true);
            w.invoke(null, scope, emptyCtx, null, lambda, 3);
            log("clip phrase added (bypass 500)");
            return true;
        } catch (Throwable t) {
            log("add clip phrase failed: " + t);
            return false;
        }
    }

    /** 自己更新常用语的 x/∞ 计数，替代被跳过的协程。 */
    private static void updatePhraseCounter(Object lambda) {
        if (lambda == null) {
            return;
        }
        Object s = XposedHelpers.getObjectField(lambda, "$s");
        Object a0 = XposedHelpers.getObjectField(lambda, "this$0");
        if (!(s instanceof CharSequence) || a0 == null) {
            return;
        }
        Object numberView = XposedHelpers.getObjectField(a0, "l");
        if (numberView == null) {
            return;
        }
        int length = ((CharSequence) s).length();
        String text = sPhraseLimit > 0 ? (length + "/" + sPhraseLimit) : (length + "/∞");
        XposedHelpers.callMethod(numberView, "setText", text);
    }

    private static int textLength(Object editText) {
        try {
            Object text = XposedHelpers.callMethod(editText, "getText");
            return text instanceof CharSequence ? ((CharSequence) text).length() : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static Object findContentEditText(ClassLoader cl) {
        try {
            Class<?> f1 = XposedHelpers.findClass("c.a.c.i.obf.F1", cl);
            Object b0 = XposedHelpers.callStaticMethod(f1, "C");
            if (b0 == null) {
                return null;
            }
            Object a0 = XposedHelpers.getObjectField(b0, "a");
            if (a0 == null) {
                return null;
            }
            return XposedHelpers.getObjectField(a0, "f");
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------- prefs

    private static void loadHostPrefsIfPossible() {
        Context ctx = currentApplication();
        if (ctx == null) {
            return;
        }
        try {
            android.content.SharedPreferences sp = ctx.getSharedPreferences(
                    Prefs.HOST_PREFS, Context.MODE_PRIVATE);
            applySettings(
                    sp.getInt(Prefs.EXTRA_ALPHA, Prefs.DEFAULT_ALPHA),
                    sp.getInt(Prefs.EXTRA_BLUR, Prefs.DEFAULT_BLUR),
                    sp.getBoolean(Prefs.EXTRA_NIGHT, Prefs.DEFAULT_FORCE_NIGHT),
                    sp.getInt(Prefs.EXTRA_PHRASE_LIMIT, Prefs.DEFAULT_PHRASE_LIMIT));
        } catch (Throwable t) {
            log("load host prefs failed: " + t);
        }
    }

    private static void applySettings(int alpha, int blur, boolean night, int phraseLimit) {
        int a = alpha < 0 ? 0 : Math.min(alpha, 100);
        sAlpha = a / 100f;
        sBlur = Math.max(0, Math.min(200, blur));
        sForceNight = night;
        sPhraseLimit = Math.max(0, phraseLimit);
        log("settings applied: alpha=" + sAlpha + " blur=" + sBlur
                + " night=" + sForceNight + " phrase=" + sPhraseLimit);
    }

    private static void reloadPrefs() {
        try {
            XSharedPreferences p = new XSharedPreferences(Prefs.MODULE_PKG, Prefs.FILE);
            p.reload();
            sEnabled = p.getBoolean(Prefs.KEY_ENABLED, Prefs.DEFAULT_ENABLED);
            int alpha = p.getInt(Prefs.KEY_ALPHA, Prefs.DEFAULT_ALPHA);
            if (alpha < 0) {
                alpha = 0;
            } else if (alpha > 100) {
                alpha = 100;
            }
            sAlpha = alpha / 100f;
            int blur = p.getInt(Prefs.KEY_BLUR, Prefs.DEFAULT_BLUR);
            sBlur = Math.max(0, Math.min(200, blur));
            sForceNight = p.getBoolean(Prefs.KEY_FORCE_NIGHT, Prefs.DEFAULT_FORCE_NIGHT);
            int phraseLimit = p.getInt(Prefs.KEY_PHRASE_LIMIT, Prefs.DEFAULT_PHRASE_LIMIT);
            sPhraseLimit = Math.max(0, phraseLimit);
        } catch (Throwable t) {
            log("read prefs failed: " + t);
        }
    }

    // ---------------------------------------------------------------- status ping

    private static void registerPingReceiver() {
        final Handler handler = new Handler(Looper.getMainLooper());
        handler.postDelayed(new Runnable() {
            private int attempts = 0;

            @Override
            public void run() {
                Context context = currentApplication();
                if (context == null) {
                    if (attempts++ < 30) {
                        handler.postDelayed(this, 500);
                    }
                    return;
                }
                if (!sReceiverRegistered.compareAndSet(false, true)) {
                    return;
                }
                try {
                    android.content.SharedPreferences sp = context.getSharedPreferences(
                            Prefs.HOST_PREFS, Context.MODE_PRIVATE);
                    applySettings(
                            sp.getInt(Prefs.EXTRA_ALPHA, Prefs.DEFAULT_ALPHA),
                            sp.getInt(Prefs.EXTRA_BLUR, Prefs.DEFAULT_BLUR),
                            sp.getBoolean(Prefs.EXTRA_NIGHT, Prefs.DEFAULT_FORCE_NIGHT),
                            sp.getInt(Prefs.EXTRA_PHRASE_LIMIT, Prefs.DEFAULT_PHRASE_LIMIT));
                } catch (Throwable t) {
                    log("load host prefs failed: " + t);
                }
                try {
                    BroadcastReceiver receiver = new BroadcastReceiver() {
                        @Override
                        public void onReceive(Context c, Intent intent) {
                            if (intent != null && Prefs.ACTION_SETTINGS.equals(intent.getAction())) {
                                try {
                                    int alpha = intent.getIntExtra(Prefs.EXTRA_ALPHA, Prefs.DEFAULT_ALPHA);
                                    int blur = intent.getIntExtra(Prefs.EXTRA_BLUR, Prefs.DEFAULT_BLUR);
                                    boolean night = intent.getBooleanExtra(Prefs.EXTRA_NIGHT,
                                            Prefs.DEFAULT_FORCE_NIGHT);
                                    int phrase = intent.getIntExtra(Prefs.EXTRA_PHRASE_LIMIT,
                                            Prefs.DEFAULT_PHRASE_LIMIT);
                                    applySettings(alpha, blur, night, phrase);
                                    if (c != null) {
                                        android.content.SharedPreferences sp = c.getSharedPreferences(
                                                Prefs.HOST_PREFS, Context.MODE_PRIVATE);
                                        sp.edit()
                                                .putInt(Prefs.EXTRA_ALPHA, alpha)
                                                .putInt(Prefs.EXTRA_BLUR, blur)
                                                .putBoolean(Prefs.EXTRA_NIGHT, night)
                                                .putInt(Prefs.EXTRA_PHRASE_LIMIT, phrase)
                                                .apply();
                                    }
                                } catch (Throwable t) {
                                    log("apply settings failed: " + t);
                                }
                                return;
                            }
                            if (intent != null && Prefs.ACTION_RESTART.equals(intent.getAction())) {
                                log("restart requested, killing ime process");
                                try {
                                    android.os.Process.killProcess(android.os.Process.myPid());
                                } catch (Throwable t) {
                                    log("kill process failed: " + t);
                                }
                                return;
                            }
                            try {
                                Intent pong = new Intent(Prefs.ACTION_PONG);
                                pong.setPackage(Prefs.MODULE_PKG);
                                pong.putExtra(Prefs.EXTRA_HOOKS, sHookStatus);
                                pong.putExtra(Prefs.EXTRA_TIME, System.currentTimeMillis());
                                pong.putExtra("stats", "f=" + sFilterHits.get()
                                        + " ka=" + sKAHits.get()
                                        + " kafail=" + sKAFindFails.get()
                                        + " ins=" + sManualInserts.get()
                                        + " kx=" + sKXHits.get()
                                        + " lf=" + sLFHits.get()
                                        + " tf=" + sTFHits.get()
                                        + " en=" + sEnableHits.get()
                                        + " tc=" + sTextChanges.get()
                                        + " tl=" + sLastTextLength
                                        + " pt=" + sPhraseTruncSkips.get()
                                        + " bh=" + sBlurHits.get()
                                        + " br=" + sLastBlurRadius
                                        + " bgc=" + sBgColorHits.get()
                                        + " a=" + sAlpha
                                        + " b=" + sBlur
                                        + " t500=" + s500Toasts.get());
                                pong.putExtra("stack500", s500Stack);
                                c.sendBroadcast(pong);
                            } catch (Throwable t) {
                                log("send pong failed: " + t);
                            }
                        }
                    };
                    IntentFilter filter = new IntentFilter(Prefs.ACTION_PING);
                    filter.addAction(Prefs.ACTION_RESTART);
                    filter.addAction(Prefs.ACTION_SETTINGS);
                    if (Build.VERSION.SDK_INT >= 33) {
                        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
                    } else {
                        context.registerReceiver(receiver, filter);
                    }
                    log("ping receiver registered");
                } catch (Throwable t) {
                    sReceiverRegistered.set(false);
                    log("register ping receiver failed: " + t);
                }
            }
        }, 800);
    }

    private static Context currentApplication() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Object app = activityThread.getMethod("currentApplication").invoke(null);
            return app instanceof Context ? (Context) app : null;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------- helpers

    private static void setTrue(Class<?> clazz, String field) {
        if (clazz == null) {
            return;
        }
        try {
            XposedHelpers.setStaticBooleanField(clazz, field, true);
        } catch (Throwable t) {
            log("set " + clazz.getName() + "." + field + " failed: " + t);
        }
    }

    private static void log(String message) {
        try {
            XposedBridge.log(TAG + ": " + message);
        } catch (Throwable ignored) {
            // XposedBridge 在极早期可能尚未就绪
        }
    }
}
