# HyperGlass

> 把 HyperOS 系统应用的底部导航栏变成**真正的液态玻璃**。
> Real liquid glass for HyperOS system-app navigation bars — live refraction, lens magnification and chromatic dispersion, built as an LSPosed module.

[![LSPosed](https://img.shields.io/badge/LSPosed-API%20102-2ea44f)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/HyperOS-4.x-ff6900)](https://www.mi.com/hyperos)
![Android](https://img.shields.io/badge/Android-12%2B%20(13%2B%20full%20optics)-3ddc84)
![License](https://img.shields.io/badge/license-MIT-blue)

![HyperGlass preview](docs/preview.png)

## 简介

HyperGlass 是一个面向 HyperOS / HyperOS 4 的 LSPosed 模块。它不改变系统应用的布局，而是把系统应用底部的“深色胶囊导航栏 / 操作栏”替换成一颗**实时渲染的玻璃镜片**：

- 玻璃后面是页面真实的滚动内容，不是贴图或静态取色；
- 内容会被轻微模糊、放大，并在胶囊圆角边缘发生明显弯折；
- 边缘带轻微 RGB 色散，顶部高光、底部内阴影和渐变描边一起形成玻璃厚度感；
- 原有图标、文字、选中胶囊、角标和点击事件全部保留。

项目最初是一个“让它比毛玻璃更透明”的迭代：从 18dp 模糊 + 轻微折射，升级为 **4dp 模糊 + 26dp 边缘折射 + 1.05x 透镜放大 + 色散**。v1.4.0 是当前发布的版本。微信 / QQ 的底栏实现合并自 MIT 许可的 WeChat-LiquidGlass。

![True glass optics](docs/glass-optics.png)

## 已支持的应用

| 应用 | 包名 | 处理的底栏 |
| --- | --- | --- |
| 主题壁纸 | `com.android.thememanager`（入口 `com.miui.themestore`） | 首页 / 分类 / 每日精选 / 我的 |
| 笔记 | `com.miui.notes` | 列表底栏：插入附件 / 语音速记 / 新建笔记 |
| 小米应用商店 | `com.xiaomi.market` | 首页 / 游戏 / 榜单 / 小游戏 / 我的 |
| 日历 | `com.android.calendar` | 年 / 月 / 周 / 日 |
| 时钟 | `com.android.deskclock` | 闹钟 / 世界时钟 / 秒表 / 计时 |
| 小米运动健康 | `com.mi.health` | 健康 / 运动 / 设备 / 我的 |
| 通讯录与拨号 | `com.android.contacts` | 通话 / 联系人 / 营业厅（新建联系人 FAB 保持不变） |
| 文件管理 | `com.android.fileexplorer` | 最近 / 浏览底栏；右侧圆形“搜索”按钮也套用玻璃 |
| 应用信息 | `com.miui.securitycenter` 的 `ApplicationsDetailsActivity` | 结束运行 / 卸载 / 清除数据 |
| 微信 | `com.tencent.mm` | 微信主界面底栏（微信 / 通讯录 / 发现 / 我） |
| QQ | `com.tencent.mobileqq` | QQ 主界面底栏 |
| 抖音 | `com.ss.android.ugc.aweme` | 主界面底栏 |
| 抖音精选 | `com.ss.android.yumme.video` | 主界面底栏 |
| 支付宝 | `com.eg.android.AlipayGphone` | 主界面底栏 |
| 哔哩哔哩 | `tv.danmaku.bili` | 首页底栏；中间“发布”按钮隐藏 |
| 红果短剧 | `com.phoenix.read.oversea.gp` | 首页 / 我的底栏 |

> 上述第三方应用的底栏统一做了“紧凑 + 上移”（0.92× 缩放并上移，保持手势区可点击）；哔哩哔哩额外隐藏中间发布按钮。原 9 个 HyperOS 页面与微信 / QQ 保持原有紧凑悬浮样式，不再额外缩放。

> 微信 / QQ 的玻璃底栏直接合并了 MIT 许可的 [WeChat-LiquidGlass](https://github.com/liuran001/WeChat-LiquidGlass)（`io.github.liuran001.mmliquidglass`）原始实现，保留其原有交互与动效。它已内置在本模块中，**不需要**再安装单独的“底栏液态玻璃”模块；如果同时启用两个模块，微信 / QQ 会被重复处理，请只保留 HyperGlass。

### 相册目前不支持

在本项目测试的 HyperOS 4 设备上，`com.miui.gallery` 由系统 **hyos_spawner** 以原生入口 `libapp_gallery.so` 启动，界面是 **Flutter + Impeller (Vulkan)**，APK 中没有 `classes.dex`，LSPosed 不会向这个进程注入 Java 模块。因此常规 LSPosed Java Hook 无法修改相册底栏。

> 若必须处理相册，需要更重的独立方案（常驻无障碍 / 悬浮窗伴随应用，或改 Flutter/Impeller 渲染层），不属于当前模块范围。

### 小米桌面长按菜单目前不支持

桌面 `com.miui.home` 在 HyperOS 4 上同样是 **HyperOS 运行时 + Flutter** 应用（`libapp_launcher.so`、`libapp.so`，APK 中没有 `classes.dex`），LSPosed 不会向该进程注入 Java 模块。因此桌面长按图标弹出的“编辑图标 / 应用信息 / 卸载”等菜单，无法由本 LSPosed 模块处理。要覆盖它同样需要无障碍 / 悬浮窗伴随应用等独立方案。

### 企业微信目前不支持

`com.tencent.wework` 的底栏是自定义 `SwitchTab`（6 个 `MainBottomTabView`），背景由应用自己的视图层级绘制，当前替换背景后仍会被其内容层覆盖，无法安全得到可见玻璃；为避免把底栏改坏，暂不纳入作用域。

## 功能特性

- **真玻璃光学**：4dp 高斯模糊保留背景细节；1.05x 胶囊内放大；圆角边缘 26dp 向内折射；轻微 RGB 色散。
- **实时背景**：录制页面内容视图到 `RenderNode`，内容滚动、切换页面或播放动画时同步更新。
- **明暗自适应**：深色模式为高透明度深色玻璃 + 白色渐变高光边；浅色模式为高透明度白色玻璃 + 深色渐变边。
- **原生交互**：直接替换底栏 View 的背景，不重排 Tab、不截获触摸；选中态、角标、水波纹仍由应用自己绘制。
- **只处理真正胶囊**：自动识别底栏容器并按面积选择最内层胶囊；不会把整行外层容器也涂上玻璃。
- **文件管理搜索圆钮**：除了“最近 / 浏览”胶囊，文件管理底部右侧的圆形搜索按钮也使用同一套玻璃材质。
- **微信 / QQ 合并**：完整保留 WeChat-LiquidGlass 的底栏玻璃实现与原有功能，并和 HyperOS 应用共用同一个模块入口。
- **第三方应用**：抖音 / 抖音精选 / 支付宝 / 哔哩哔哩 / 红果短剧的底栏采用与系统页相同的真玻璃渲染，并按全宽底栏场景统一紧凑上移；企业微信暂不支持。
- **安全回退**：AGSL / RenderEffect 不可用或渲染异常时自动退化为半透明纯色圆角底，不崩溃宿主应用。
- **纯本地**：没有联网权限、没有数据收集；全部逻辑在设备上的 LSPosed 进程中运行。

## 工作原理

1. **注入入口**：模块使用新版 **libxposed API 102**，在目标应用加载时 Hook：
   - `Instrumentation.callActivityOnResume(Activity)`
   - `Activity.onWindowFocusChanged(boolean)`
2. **定位底栏**：
   - 资源 id：`bottom_navigator`、`bottom_navigation_container`、`tab_container_layout`、`bottomBar`、`split_action_bar`
   - 类名：`miuix.bottomnavigation.BottomNavigator`、`CalendarBottomNavigator`、`BottomTabLayoutMiux4`
   - 通过底部 `navigation_icon` / 可点击图标 / `Button` / `ActionMenuItemView` 分组反推胶囊容器
   - 取条目的最近公共祖先，向上找到带背景或尺寸符合胶囊特征的 ViewGroup；只处理最内层
3. **实时玻璃渲染**：
   - 找到底栏背后真正显示内容的兄弟视图作为 backdrop
   - 把 backdrop 录制到 `RenderNode`，依次应用饱和度滤镜、模糊、AGSL RuntimeShader
   - Shader 完成 1.05x 放大、圆角边缘折射与 RGB 色散
   - 叠加 tint、顶部高光、底部内阴影与渐变描边
4. **自动重绘**：backdrop 的 `OnDrawListener` 在内容脏时触发底栏重绘；应用主题逻辑覆盖底栏背景时自动重新套用。

模块不会修改 APK、不会重打包系统应用，也不会拦截输入事件。

## 安装

### 要求

- 已安装并启用 **LSPosed**（使用新版 API 102；实测版本 2.2.2）
- 通过 Zygisk / Zygisk Next 等注入方式运行的 LSPosed
- HyperOS 4 / Android 13+ 可获得完整折射与色散；Android 12（API 31/32）只能使用基础模糊

### 步骤

1. 从 [Releases](../../releases) 下载 `HyperGlass-1.4.0.apk`。
2. 安装 APK。若 HyperOS 拦截 adb 普通安装，可使用 Root：
   ```bash
   adb push HyperGlass-1.4.0.apk /data/local/tmp/hyperglass.apk
   adb shell su -c 'pm install -r /data/local/tmp/hyperglass.apk'
   ```
3. 打开 LSPosed 管理器 → 模块 → **液态底栏 HyperGlass** → 启用模块。
4. 在作用域中勾选上表中的应用（模块自带推荐作用域，通常会自动勾选）。
5. 强行停止目标应用或重启手机，重新打开应用即可。

## 兼容性

- **实测环境**：REDMI Turbo 4 Pro（`25053RT47C`），HyperOS 4.0.4.0.XOLCNXM，Android 17 / API 37，LSPosed 2.2.2 (7954)，Zygisk Next 1.5.2，KernelSU。
- **模块最低版本**：Android 12 / API 31；完整液态玻璃光学需要 Android 13+。
- 不同机型、系统版本或应用大版本更新后，底栏类名与层级可能变化，模块会自动跳过来处理的页面并保留原底栏；不会破坏原应用。
- HyperOS 4 系统应用与上述第三方应用均在红米 Turbo 4 Pro / HyperOS 4 上实测；其他 ROM、其他应用版本请自行验证。

## 构建

环境要求：

- JDK 17
- Android SDK Platform 34（`android.jar`）
- Android SDK Build-Tools 34.0.0

```bash
# Windows PowerShell 示例
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
$env:ANDROID_HOME = "C:\Users\me\AppData\Local\Android\Sdk"
python build.py
```

```bash
# Linux / macOS 示例
HYPERGLASS_JDK=/opt/jdk-17 ANDROID_HOME=$HOME/Android/Sdk python build.py
```

脚本不依赖 Gradle：`javac` → `d8` → `aapt2` → `zipalign` → `apksigner`，产物位于 `build/HyperGlass.apk`。如果系统路径不同，可通过 `HYPERGLASS_JDK` / `ANDROID_HOME` 环境变量覆盖；未设置时脚本会回退到作者本机的默认路径。请使用 JDK 17（build-tools 34 的 d8 在 JDK 21 下可能会失败）。

## 项目结构

```text
.
├── AndroidManifest.xml
├── build.py
├── res/values/strings.xml
├── docs/
│   ├── preview.png
│   └── glass-optics.png
├── vendor/mmliquidglass.dex          # 合并的微信/QQ 上游 DEX（MIT）
├── THIRD_PARTY_LICENSES/             # 上游 MIT 许可全文
├── stubs/io/github/libxposed/api/     # 编译期 API 桩（不进入 APK）
└── src/dev/hyperglass/
    ├── GlassModule.java               # libxposed 入口与 Hook
    ├── BarInstaller.java              # 底栏扫描、生命周期、自动重装
    ├── GlassDrawable.java             # RenderNode + AGSL 液态玻璃渲染
    └── Backdrop.java                  # 背景视图引用
```

## 故障排查

- 查看模块日志：
  ```bash
  adb logcat -s HyperGlass
  ```
- 成功套用时会出现：
  ```text
  I/HyperGlass: installed glass host=... backdrop=... hostBounds=...
  ```
- 如果某个底栏没有变化，请先确认 LSPosed 中该应用已被勾选，然后强行停止应用重新打开；再看日志中是否有 `no backdrop` 或 `glass render failed`。
- 模块不会导致目标应用崩溃：渲染失败会回退成半透明纯色圆角底。

## Credits

- 微信 / QQ 底栏实现：[liuran001/WeChat-LiquidGlass](https://github.com/liuran001/WeChat-LiquidGlass)（MIT License，原始实现以 `vendor/mmliquidglass.dex` 形式合并）。
- 完整第三方许可文本见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- 感谢 HyperOS / Miuix 提供的底部导航组件与公开机制说明。

## License

[MIT](LICENSE)