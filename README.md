# xiaobueve

小布输入法（`com.oplus.keyboard`）的 LSPosed / Xposed 模块。

让原本只在部分系统应用里出现的「液态玻璃 / 描边光效」在所有应用里生效，
并解除剪贴板常用语的 500 字限制。

- 适配版本：**小布输入法 1.9.25.17-mkt**
- 模块包名：`com.dafeiyu.eve`
- 入口类：`com.dafeiyu.eve.GlowModule`
- 使用传统 Xposed API（`xposedminversion=82`），兼容 LSPosed 1.x / 2.x

---

## 功能

- **全局光效**：强制系统应用白名单、材质光效开关、夜间玻璃标志，让第三方应用也走系统应用同一套渲染路径
- **光效透明度 / 模糊强度**：缩放 `COUIShadowEdgeDrawable` 的线条/渐隐 alpha 与 `bgColorBlur` 背景色 alpha，调整 `ViewRootManager.setBlurRadius`
- **剪贴板常用语不限字数**：解除 500 字限制，默认上限 0（无限），可在模块界面设定正数上限
- **深色模式自动适配**
- **运行状态页**：显示 LSPosed 注入、输入法进程响应、各 hook 安装状态与运行时命中统计
- **复制诊断信息 / 复制 Hook 信息**：一键复制，方便反馈

## 原理（逆向自 1.9.25.17）

### 光效

1. `com.oplus.keyboard.input.manager.v.a(EditorInfo, boolean)` 调
   `com.oplus.drs.core.db.a.D(EditorInfo)`。`D()` 里写死系统应用白名单：
   `com.android.settings`、`com.android.mms`、`com.android.contacts`、
   `com.oplus.tips`、`com.coloros.filemanager`、`com.heytap.quicksearchbox`、
   `com.heytap.speechassist`、`com.oplus.aimemory`、`com.heytap.market`。
   命中才得到 `blurApp`（`base.util.f.c`）。
2. 材质光效入口 `base.util.f.b()` 要求「COUI 版本 >= 40」+「跟随系统深色」+`blurApp`。
3. `v.a()` 里还有第二道包名条件：只有 `com.heytap.quicksearchbox`，或
   `com.android.settings` 且 `inputType == 0x280001`、`imeOptions & 0xff == 6`，
   才把夜间材质标志 `base.theme.util.g.b` 置 true。
4. `COUIShadowEdgeDrawable` 的描边 / 光效只在 `f.b()` 为 true 时创建。

模块处理：hook `D()` 恒 true、`f.b()` 恒 true；`v.a()` 执行期间把包名伪装成
`com.heytap.quicksearchbox`，返回后还原；结束后同步 `f.c` / `g.b`。

### 常用语 500 字限制

限制散落在四处：

1. `com.oplus.keyboard.input.view.head.V.filter` —— 编辑框 InputFilter 截断
2. `com.oplus.keyboard.input.event.k.x()` —— 按键事件检查，返回 true 表示超限
3. `InputFilter.LengthFilter` —— 布局 XML `android:maxLength="500"` 生成的静默截断
4. `PhraseHeaderView$initEditText$11$onTextChanged$1` —— 文本变化协程把超过 500 的内容
   `setText(subSequence(0, 500))` 截回 500

模块在无限模式（上限 0）下放行 1–3，并跳过 4 的协程、自己更新 `x/∞` 计数。

## 安装

1. 安装 APK
2. 打开 LSPosed → 模块 → 启用「肥鱼输入法」
3. 作用域勾选 **小布输入法（com.oplus.keyboard）**
4. 强制停止小布输入法，或重启手机
5. 打开桌面上的「肥鱼输入法」，确认 Hook 行全部为 `OK`

> 模块 APK 安装/更新后，小布输入法进程必须重启（强制停止或重启手机），
> LSPosed 才会把新 hook 注入进去。

## 构建

需要：

- JDK 11+（build-tools 34 的 d8 需要 JDK 11+）
- Android SDK build-tools（`aapt2`、`d8`、`zipalign`、`apksigner`）
- `android.jar`（platform 29+，本仓库在 platform 34 上验证）

```bash
export ANDROID_JAR=/path/to/android.jar
export BUILD_TOOLS=/path/to/build-tools
export JAVA_HOME=/path/to/jdk
./build.sh
```

输出 `dist/xiaobueve-v1.apk`。

## 目录结构

```
.
├── AndroidManifest.xml
├── assets/xposed_init          # 入口类 com.dafeiyu.eve.GlowModule
├── res/                        # 图标、xposedscope
├── src/com/dafeiyu/eve/
│   ├── GlowModule.java         # Xposed 入口与全部 hook
│   ├── MainActivity.java       # 设置界面
│   └── Prefs.java              # 设置键 / 广播常量
├── stub/                       # 传统 Xposed API 编译桩（不打包）
└── build.sh
```

## 已知问题

- 非无限模式下的常用语计数显示仍沿用输入法原逻辑
- 键盘圆角外偶有半透明底色（输入法背景 View 层，视主题而定）

## 免责声明

本项目仅供学习交流，请勿用于商业用途。修改系统/应用行为有风险，
使用前请自行备份。作者不对任何数据丢失或设备损坏负责。

## License

MIT
