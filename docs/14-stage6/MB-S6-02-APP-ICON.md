# AVELOR 桌面图标资源规范

**状态**：当前生效  
**品牌资源**：AVELOR 原始透明标志  
**适用包名**：`com.culinary`

## 1. 当前视觉规范

所有桌面图标变体共用同一份原始标志，不再使用旧版厨师帽 / 字母 M 几何图案。

| 图层 | 资源 / 色值 | 用途 |
|---|---|---|
| 品牌图案 | `drawable-nodpi/avelor_mark.png`，酒红 `#572638` | AVELOR 原始标志，保持原轮廓 |
| 背景 | 暖白 `#FBF7F0` | 自适应图标与备用图标背景 |
| 边缘 | `#E6DAC9` | 仅用于备用图标的轻微边缘区分 |
| 主题单色层 | 同一标志的白色 Alpha 图层 | Android 13+ 主题图标，由系统着色 |
| 通知小图标 | 同一标志的白色单色 Alpha 图层 | Android 状态栏通知图标 |

品牌图案与背景独立管理。更换配色时只调整 tint 和背景资源，不重绘标志。

## 2. Android 资源结构

- `mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml`：自适应图标，包含暖白背景、酒红前景和 monochrome 主题层。
- `drawable/ic_launcher_foreground.xml`：引用酒红着色后的原始标志，并保留自适应图标安全区。
- `drawable/ic_launcher_monochrome.xml`：同一标志的白色 Alpha 图层，供 Android 13+ 主题图标使用。
- `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.xml` 与 `ic_launcher_round.xml`：备用图标 XML，直接引用相同标志，不再保留旧版 PNG 图案。
- `drawable/ic_stat_notification.xml`：通知栏单色白色标志。

`AndroidManifest.xml` 的 `android:icon` 和 `android:roundIcon` 均指向上述 launcher 资源。应用最低 API 为 26，正常运行设备使用自适应图标。

## 3. 通知图标规则

Android 通知栏的小图标使用系统 Alpha mask，必须采用单色前景；不能把酒红色桌面图标直接用作通知小图标。当前统一使用白色 AVELOR 标志资源 `ic_stat_notification`。

以下四个通知入口已核对，均引用同一个资源：

- `PlanReminderScheduler`
- `ExpiryReminderAlarmReceiver`
- `ExpiryReminderWorker`
- `ExpiryTestNotificationWorker`

## 4. 资源生成

仓库脚本 `scripts/generate-app-icon.py` 以 `drawable-nodpi/avelor_mark.png` 为唯一图案源，生成自适应图标、主题单色层和各密度 XML 备用图标：

```powershell
python scripts\generate-app-icon.py --assets
```

脚本不会绘制或近似品牌图案，也不会重新生成另一套厨师帽图标。

## 5. 品牌文字与图标的边界

开屏与首次权限介绍中的 `AVELOR` 是排版字标（wordmark），不是遗漏的旧图标资源；保留文字形式，以免把图形标志错误地替代品牌字标。

通知栏使用白色单色版本是 Android 系统规范，不属于旧配色残留。
