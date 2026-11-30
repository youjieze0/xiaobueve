package com.dafeiyu.eve;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * 模块设置界面：
 *  - 顶部：LSPosed 框架 / 小布输入法进程 / Hook 安装状态（像 KernelSU 的“工作中”）
 *  - 中部：光效透明度、模糊强度、强制夜间玻璃、模块开关
 *  - 底部：作用域与生效说明
 */
public final class MainActivity extends Activity {

    private int colorBg;
    private int colorCard;
    private int colorTitle;
    private int colorText;
    private int colorSub;
    private int colorGreen;
    private int colorRed;
    private int colorAmber;
    private int colorBlue;

    private TextView statusFramework;
    private TextView statusHost;
    private TextView statusHooks;
    private TextView alphaValue;
    private TextView blurValue;
    private SeekBar alphaSeek;
    private SeekBar blurSeek;
    private Switch nightSwitch;
    private TextView statusTip;
    private Button stopHostButton;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean gotPong;
    private String lastHooks = "";
    private String lastStats = "";
    private String lastStack = "";

    private final BroadcastReceiver pongReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Prefs.ACTION_PONG.equals(intent.getAction())) {
                return;
            }
            gotPong = true;
            handler.removeCallbacksAndMessages(null);
            String hooks = intent.getStringExtra(Prefs.EXTRA_HOOKS);
            String stats = intent.getStringExtra("stats");
            lastHooks = hooks == null ? "" : hooks;
            lastStats = stats == null ? "" : stats;
            String stack = intent.getStringExtra("stack500");
            lastStack = stack == null ? "" : stack;
            String detail = lastHooks.isEmpty() ? "hook 状态未知" : lastHooks;
            if (stats != null && !stats.isEmpty()) {
                detail = detail + "\n" + stats;
            }
            if (!lastStack.isEmpty()) {
                detail = detail + "\n500> " + lastStack;
            }
            setStatus(statusHost, "已连接", "小布输入法进程已响应", colorGreen);
            setStatus(statusHooks, "已安装", detail, colorGreen);
            setStatus(statusFramework, "已注入", "LSPosed 已把模块加载进输入法进程", colorGreen);
            hideStopButton();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        applyColors();
        applySystemBars();
        setContentView(buildUi());
        loadPrefs();

        if (isLsposedManagerInstalled()) {
            setStatus(statusFramework, "管理器已装", "是否注入以下方输入法进程响应为准", colorAmber);
        } else {
            setStatus(statusFramework, "未检测到", "没找到 LSPosed 管理器（org.lsposed.manager）", colorAmber);
        }
        setStatus(statusHost, "检测中", "正在向小布输入法进程发 ping", colorAmber);
        setStatus(statusHooks, "检测中", "等待宿主回应", colorAmber);
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerPongReceiver();
        pingHost();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            unregisterReceiver(pongReceiver);
        } catch (Throwable ignored) {
        }
        handler.removeCallbacksAndMessages(null);
    }

    // ------------------------------------------------------------------ ping

    private void registerPongReceiver() {
        IntentFilter filter = new IntentFilter(Prefs.ACTION_PONG);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(pongReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(pongReceiver, filter);
        }
    }

    private void pingHost() {
        gotPong = false;
        try {
            Intent ping = new Intent(Prefs.ACTION_PING);
            ping.setPackage(Prefs.HOST_PKG);
            sendBroadcast(ping);
        } catch (Throwable ignored) {
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!gotPong) {
                    setStatus(statusFramework, "未注入", "输入法进程没有回应，hook 没进进程", colorRed);
                    setStatus(statusHost, "未响应", "多半是输入法进程还在用旧代码", colorRed);
                    setStatus(statusHooks, "未确认", "请先强制停止小布输入法，再弹出一次键盘", colorRed);
                    showStopButton();
                }
            }
        }, 1500);
        // 再补发一次，防止第一次广播丢失
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!gotPong) {
                    try {
                        Intent ping = new Intent(Prefs.ACTION_PING);
                        ping.setPackage(Prefs.HOST_PKG);
                        sendBroadcast(ping);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }, 600);
    }

    private boolean isLsposedManagerInstalled() {
        try {
            getPackageManager().getPackageInfo("org.lsposed.manager", 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void showStopButton() {
        if (stopHostButton != null) {
            stopHostButton.setVisibility(View.VISIBLE);
        }
        if (statusTip != null) {
            statusTip.setVisibility(View.VISIBLE);
        }
    }

    private void hideStopButton() {
        if (stopHostButton != null) {
            stopHostButton.setVisibility(View.GONE);
        }
        if (statusTip != null) {
            statusTip.setVisibility(View.GONE);
        }
    }

    private void openHostAppInfo() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + Prefs.HOST_PKG));
            startActivity(intent);
        } catch (Throwable ignored) {
        }
    }

    private void sendSettings() {
        try {
            Intent intent = new Intent(Prefs.ACTION_SETTINGS);
            intent.setPackage(Prefs.HOST_PKG);
            intent.putExtra(Prefs.EXTRA_ALPHA, prefs().getInt(Prefs.KEY_ALPHA, Prefs.DEFAULT_ALPHA));
            intent.putExtra(Prefs.EXTRA_BLUR, prefs().getInt(Prefs.KEY_BLUR, Prefs.DEFAULT_BLUR));
            intent.putExtra(Prefs.EXTRA_NIGHT,
                    prefs().getBoolean(Prefs.KEY_FORCE_NIGHT, Prefs.DEFAULT_FORCE_NIGHT));
            intent.putExtra(Prefs.EXTRA_PHRASE_LIMIT,
                    prefs().getInt(Prefs.KEY_PHRASE_LIMIT, Prefs.DEFAULT_PHRASE_LIMIT));
            sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    private void restartIme() {
        try {
            Intent intent = new Intent(Prefs.ACTION_RESTART);
            intent.setPackage(Prefs.HOST_PKG);
            sendBroadcast(intent);
            android.widget.Toast.makeText(this, "已通知小布输入法重启，重新弹出键盘即可",
                    android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
            android.widget.Toast.makeText(this, "发送重启广播失败", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void resetDefaults() {
        SharedPreferences.Editor editor = prefs().edit();
        editor.putInt(Prefs.KEY_ALPHA, Prefs.DEFAULT_ALPHA);
        editor.putInt(Prefs.KEY_BLUR, Prefs.DEFAULT_BLUR);
        editor.putBoolean(Prefs.KEY_FORCE_NIGHT, Prefs.DEFAULT_FORCE_NIGHT);
        editor.putInt(Prefs.KEY_PHRASE_LIMIT, Prefs.DEFAULT_PHRASE_LIMIT);
        editor.apply();
        if (alphaSeek != null) {
            alphaSeek.setProgress(Prefs.DEFAULT_ALPHA);
        }
        if (blurSeek != null) {
            blurSeek.setProgress(Prefs.DEFAULT_BLUR);
        }
        if (nightSwitch != null) {
            nightSwitch.setChecked(Prefs.DEFAULT_FORCE_NIGHT);
        }
        alphaValue.setText(Prefs.DEFAULT_ALPHA + "%");
        blurValue.setText(String.valueOf(Prefs.DEFAULT_BLUR));
        sendSettings();
        android.widget.Toast.makeText(this, "已恢复默认，重启小布输入法后生效",
                android.widget.Toast.LENGTH_SHORT).show();
    }

    private void copyHookInfo() {
        String text = "Hooks: " + lastHooks + "\n"
                + "Stats: " + lastStats + "\n"
                + "500Stack: " + lastStack;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("HookInfo", text));
                android.widget.Toast.makeText(this, "Hook 信息已复制", android.widget.Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {
        }
    }

    private void copyDiagnostics() {
        String text = "肥鱼输入法 v1 诊断\n"
                + "LSPosed 管理器: " + (isLsposedManagerInstalled() ? "已安装" : "未检测到") + "\n"
                + "输入法进程: " + (gotPong ? "已响应" : "未响应") + "\n"
                + "Hook: " + (lastHooks.isEmpty() ? "无" : lastHooks) + "\n"
                + "透明度: " + prefs().getInt(Prefs.KEY_ALPHA, Prefs.DEFAULT_ALPHA) + "%\n"
                + "模糊: " + prefs().getInt(Prefs.KEY_BLUR, Prefs.DEFAULT_BLUR) + "\n"
                + "强制夜间: " + prefs().getBoolean(Prefs.KEY_FORCE_NIGHT, Prefs.DEFAULT_FORCE_NIGHT) + "\n"
                + "模块启用: " + prefs().getBoolean(Prefs.KEY_ENABLED, Prefs.DEFAULT_ENABLED) + "\n"
                + "设备: " + Build.MANUFACTURER + " " + Build.MODEL
                + " / Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("小布全局光效诊断", text));
                android.widget.Toast.makeText(this, "诊断信息已复制", android.widget.Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ prefs

    private SharedPreferences prefs() {
        return getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE);
    }

    private void loadPrefs() {
        SharedPreferences p = prefs();
        alphaValue.setText(p.getInt(Prefs.KEY_ALPHA, Prefs.DEFAULT_ALPHA) + "%");
        blurValue.setText(String.valueOf(p.getInt(Prefs.KEY_BLUR, Prefs.DEFAULT_BLUR)));
    }

    private void saveInt(String key, int value) {
        prefs().edit().putInt(key, value).apply();
    }

    private void saveBoolean(String key, boolean value) {
        prefs().edit().putBoolean(key, value).apply();
    }

    /** 让状态栏 / 导航栏 / 窗口底色都和页面背景一致，去掉上下两条色块。 */
    private void applySystemBars() {
        try {
            android.view.Window window = getWindow();
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(colorBg));
            window.setStatusBarColor(colorBg);
            window.setNavigationBarColor(colorBg);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ 深浅色

    private void applyColors() {
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (night) {
            colorBg = 0xFF0F1115;
            colorCard = 0xFF1A1D23;
            colorTitle = 0xFFF2F4F8;
            colorText = 0xFFC9CFDA;
            colorSub = 0xFF8A93A3;
            colorGreen = 0xFF34D399;
            colorRed = 0xFFF87171;
            colorAmber = 0xFFFBBF24;
            colorBlue = 0xFF60A5FA;
        } else {
            colorBg = 0xFFF3F5F9;
            colorCard = 0xFFFFFFFF;
            colorTitle = 0xFF1B1F24;
            colorText = 0xFF4B5563;
            colorSub = 0xFF8A94A6;
            colorGreen = 0xFF16A34A;
            colorRed = 0xFFDC2626;
            colorAmber = 0xFFD97706;
            colorBlue = 0xFF2563EB;
        }
    }

    // ------------------------------------------------------------------ ui

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(colorBg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, dp(28), pad, dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("输入法设置", 26, colorTitle, true);
        root.addView(title);

        TextView subtitle = text("适配 1.9.25.17 · v1", 13, colorSub, false);
        LinearLayout.LayoutParams subtitleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleLp.topMargin = dp(4);
        subtitleLp.bottomMargin = dp(20);
        root.addView(subtitle, subtitleLp);

        // 状态卡片
        LinearLayout statusCard = card();
        statusCard.setPadding(dp(16), dp(14), dp(16), dp(14));

        statusCard.addView(sectionTitle("运行状态"));
        statusFramework = statusRow(statusCard, "LSPosed 管理器");
        statusHost = statusRow(statusCard, "小布输入法进程");
        statusHooks = statusRow(statusCard, "Hook");

        statusTip = text("启用模块后，输入法进程可能还是旧的。\n"
                + "先点下面的按钮去强制停止小布输入法，\n"
                + "再随便找个输入框弹出一次键盘。", 12, colorAmber, false);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = dp(12);
        statusTip.setVisibility(View.GONE);
        statusTip.setLineSpacing(dp(3), 1f);
        statusCard.addView(statusTip, tipLp);

        stopHostButton = new Button(this);
        stopHostButton.setText("去强制停止小布输入法");
        stopHostButton.setAllCaps(false);
        stopHostButton.setVisibility(View.GONE);
        stopHostButton.setOnClickListener(v -> openHostAppInfo());
        LinearLayout.LayoutParams stopLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stopLp.topMargin = dp(10);
        statusCard.addView(stopHostButton, stopLp);

        Button copyHookButton = new Button(this);
        copyHookButton.setText("复制 Hook 信息");
        copyHookButton.setAllCaps(false);
        copyHookButton.setOnClickListener(v -> copyHookInfo());
        LinearLayout.LayoutParams copyHookLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyHookLp.topMargin = dp(8);
        statusCard.addView(copyHookButton, copyHookLp);

        root.addView(statusCard, marginBottom(dp(16)));

        // 设置卡片
        LinearLayout settingCard = card();
        settingCard.setPadding(dp(16), dp(14), dp(16), dp(8));

        settingCard.addView(sectionTitle("光效设置"));

        LinearLayout alphaHeader = new LinearLayout(this);
        alphaHeader.setOrientation(LinearLayout.HORIZONTAL);
        alphaHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams alphaHeaderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alphaHeaderLp.topMargin = dp(10);
        TextView alphaLabel = text("光效透明度", 15, colorTitle, false);
        alphaValue = text("100%", 15, colorBlue, true);
        alphaHeader.addView(alphaLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        alphaHeader.addView(alphaValue);
        settingCard.addView(alphaHeader, alphaHeaderLp);

        alphaSeek = new SeekBar(this);
        alphaSeek.setMax(100);
        alphaSeek.setProgress(prefs().getInt(Prefs.KEY_ALPHA, Prefs.DEFAULT_ALPHA));
        alphaSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                alphaValue.setText(progress + "%");
                saveInt(Prefs.KEY_ALPHA, progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                sendSettings();
            }
        });
        settingCard.addView(alphaSeek);

        LinearLayout blurHeader = new LinearLayout(this);
        blurHeader.setOrientation(LinearLayout.HORIZONTAL);
        blurHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blurHeaderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blurHeaderLp.topMargin = dp(14);
        TextView blurLabel = text("模糊强度", 15, colorTitle, false);
        blurValue = text("150", 15, colorBlue, true);
        blurHeader.addView(blurLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        blurHeader.addView(blurValue);
        settingCard.addView(blurHeader, blurHeaderLp);

        blurSeek = new SeekBar(this);
        blurSeek.setMax(200);
        blurSeek.setProgress(prefs().getInt(Prefs.KEY_BLUR, Prefs.DEFAULT_BLUR));
        blurSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                blurValue.setText(String.valueOf(progress));
                saveInt(Prefs.KEY_BLUR, progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                sendSettings();
            }
        });
        settingCard.addView(blurSeek);

        nightSwitch = switchRow(settingCard, "强制夜间玻璃", "与系统应用里的材质键盘保持一致");
        nightSwitch.setChecked(prefs().getBoolean(Prefs.KEY_FORCE_NIGHT, Prefs.DEFAULT_FORCE_NIGHT));
        nightSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            saveBoolean(Prefs.KEY_FORCE_NIGHT, isChecked);
            sendSettings();
        });

        Switch enabledSwitch = switchRow(settingCard, "启用模块", "关闭后需要重启小布输入法进程");
        enabledSwitch.setChecked(prefs().getBoolean(Prefs.KEY_ENABLED, Prefs.DEFAULT_ENABLED));
        enabledSwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                saveBoolean(Prefs.KEY_ENABLED, isChecked));

        Button restartButton = new Button(this);
        restartButton.setText("重启小布输入法");
        restartButton.setAllCaps(false);
        restartButton.setOnClickListener(v -> restartIme());
        LinearLayout.LayoutParams restartLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        restartLp.topMargin = dp(14);
        settingCard.addView(restartButton, restartLp);

        Button resetButton = new Button(this);
        resetButton.setText("恢复光效默认值");
        resetButton.setAllCaps(false);
        resetButton.setOnClickListener(v -> resetDefaults());
        settingCard.addView(resetButton);

        root.addView(settingCard, marginBottom(dp(16)));

        // 剪贴板设置卡片
        LinearLayout clipboardCard = card();
        clipboardCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        clipboardCard.addView(sectionTitle("剪贴板设置"));

        LinearLayout phraseRow = new LinearLayout(this);
        phraseRow.setOrientation(LinearLayout.HORIZONTAL);
        phraseRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams phraseLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phraseLp.topMargin = dp(12);

        LinearLayout phraseText = new LinearLayout(this);
        phraseText.setOrientation(LinearLayout.VERTICAL);
        phraseText.addView(text("常用语字数上限", 15, colorTitle, false));
        phraseText.addView(text("0 = 不限制，仅对「常用语」生效", 12, colorSub, false));
        phraseRow.addView(phraseText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        EditText limitInput = new EditText(this);
        limitInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        limitInput.setGravity(Gravity.END);
        limitInput.setText(String.valueOf(prefs().getInt(Prefs.KEY_PHRASE_LIMIT, Prefs.DEFAULT_PHRASE_LIMIT)));
        limitInput.setTextColor(colorTitle);
        limitInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        limitInput.setMinWidth(dp(90));
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(colorBg);
        inputBg.setCornerRadius(dp(8));
        limitInput.setBackground(inputBg);
        limitInput.setPadding(dp(10), dp(6), dp(10), dp(6));
        limitInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                int value = 0;
                try {
                    String str = s.toString().trim();
                    if (!str.isEmpty()) {
                        value = Integer.parseInt(str);
                    }
                } catch (Throwable ignored) {
                }
                saveInt(Prefs.KEY_PHRASE_LIMIT, Math.max(0, value));
            }
        });
        phraseRow.addView(limitInput, new LinearLayout.LayoutParams(dp(110),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        clipboardCard.addView(phraseRow, phraseLp);
        root.addView(clipboardCard, marginBottom(dp(16)));

        // 说明卡片
        LinearLayout tipCard = card();
        tipCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        tipCard.addView(sectionTitle("生效说明"));
        tipCard.addView(tip("1. 在 LSPosed 里启用本模块，作用域勾选「小布输入法」。"));
        tipCard.addView(tip("2. 强制停止小布输入法，或重启手机。"));
        tipCard.addView(tip("3. 修改透明度/模糊/夜间后，重新弹出一次键盘即可生效。"));
        tipCard.addView(tip("4. 若「小布输入法进程」显示未响应，请先打开一次键盘再回来。"));
        root.addView(tipCard);

        Button copyButton = new Button(this);
        copyButton.setText("复制诊断信息");
        copyButton.setAllCaps(false);
        copyButton.setOnClickListener(v -> copyDiagnostics());
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyLp.topMargin = dp(16);
        root.addView(copyButton, copyLp);

        TextView version = text("com.dafeiyu.eve · v1", 12, colorSub, false);
        LinearLayout.LayoutParams versionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        versionLp.topMargin = dp(18);
        versionLp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(version, versionLp);

        return scroll;
    }

    private TextView statusRow(LinearLayout parent, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(10);

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.addView(text(label, 14, colorText, false));

        TextView detailView = text("", 12, colorSub, false);
        textColumn.addView(detailView);
        row.addView(textColumn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView valueView = text("", 14, colorSub, true);
        valueView.setGravity(Gravity.END);
        valueView.setTag(detailView);
        row.addView(valueView);

        parent.addView(row, rowLp);
        return valueView;
    }

    private void setStatus(TextView view, String state, String detail, int color) {
        if (view == null) {
            return;
        }
        view.setText(state);
        view.setTextColor(color);
        Object tag = view.getTag();
        if (tag instanceof TextView) {
            ((TextView) tag).setText(detail);
        }
    }

    private Switch switchRow(LinearLayout parent, String title, String desc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(14);

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.addView(text(title, 15, colorTitle, false));
        textColumn.addView(text(desc, 12, colorSub, false));
        row.addView(textColumn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch switchView = new Switch(this);
        row.addView(switchView);
        parent.addView(row, rowLp);
        return switchView;
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colorCard);
        bg.setCornerRadius(dp(18));
        layout.setBackground(bg);
        layout.setElevation(dp(1));
        return layout;
    }

    private TextView sectionTitle(String text) {
        return text(text, 13, colorSub, true);
    }

    private TextView tip(String text) {
        TextView view = text(text, 13, colorText, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        view.setLayoutParams(lp);
        view.setLineSpacing(dp(2), 1f);
        return view;
    }

    private TextView text(String content, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(content);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        }
        return view;
    }

    private LinearLayout.LayoutParams marginBottom(int px) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px;
        return lp;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
