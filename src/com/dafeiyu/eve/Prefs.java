package com.dafeiyu.eve;

/** 模块常量与设置键。宿主进程与 UI 共用。 */
public final class Prefs {

    private Prefs() {
    }

    public static final String MODULE_PKG = "com.dafeiyu.eve";
    public static final String HOST_PKG = "com.oplus.keyboard";
    public static final String FILE = "settings";

    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_ALPHA = "alpha";            // 0..100，光效透明度
    public static final String KEY_BLUR = "blur";              // 0..200，模糊强度
    public static final String KEY_FORCE_NIGHT = "force_night"; // 强制夜间玻璃
    public static final String KEY_PHRASE_LIMIT = "phrase_limit"; // 常用语字数上限，0=无限

    public static final String ACTION_PING = "com.dafeiyu.eve.PING";
    public static final String ACTION_PONG = "com.dafeiyu.eve.PONG";
    public static final String ACTION_RESTART = "com.dafeiyu.eve.RESTART";
    public static final String ACTION_SETTINGS = "com.dafeiyu.eve.SETTINGS";
    public static final String HOST_PREFS = "feiyu_settings";
    public static final String EXTRA_ALPHA = "alpha";
    public static final String EXTRA_BLUR = "blur";
    public static final String EXTRA_NIGHT = "night";
    public static final String EXTRA_PHRASE_LIMIT = "phrase_limit";
    public static final String EXTRA_HOOKS = "hooks";
    public static final String EXTRA_TIME = "time";

    public static final int DEFAULT_ALPHA = 100;
    public static final int DEFAULT_BLUR = 150;
    public static final boolean DEFAULT_FORCE_NIGHT = true;
    public static final boolean DEFAULT_ENABLED = true;
    public static final int DEFAULT_PHRASE_LIMIT = 0;
}
