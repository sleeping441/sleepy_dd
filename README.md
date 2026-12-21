# dd睡眠室 · sleepy dd

**睡前选好想听的 B 站主播，手机锁屏后也能尝试自动播放。**

本项目完全由 Codex 开发。

> [!WARNING]
> **请勿接收或运行来历不明的 APK、脚本和其他可执行文件。** 本项目提供源码，建议按[文末说明](#ai-build)用 AI 辅助审查源码并在本机打包。先用安全工具扫描源码，打包后再扫描 APK。AI 和扫描工具都可能漏报。

> [!IMPORTANT]
> **请允许 dd睡眠室 在后台运行。** 否则锁屏后应用可能无法按时唤醒，等你亮屏才开始播放。

<a name="xiaomi-background"></a>

**小米 / 红米**　打开「设置 → 电池」，在耗电列表点「dd睡眠室」，选「无限制」。找不到时，试试「设置 → 应用管理 → dd睡眠室 → 省电策略 → 无限制」。[查看小米说明](https://www.mi.com/global/support/faq/details/KA-538010/)

## 如何使用

在 Android 8.0 及以上的手机上安装检查过的 APK。内置播放器只支持公开直播间，无需安装或登录 B 站。

1. **添加主播**　在主播的 B 站主页或直播间点「分享 → 更多 → dd睡眠室」。找不到分享入口，就复制链接，回到应用点「添加主播 → 粘贴」。
2. **设置时段**　想从晚上 11 点听到次日早上 6 点，就填 `2300` 和 `0600`。也可以添加多个时段或选「全天监听」，然后点「保存」。
3. **先试听**　保留「熄屏听直播」，调低手机媒体音量。找一位正在直播的主播，点「立刻试听」，锁屏确认有声音后点「停止试听」。
4. **睡前点「开始监听」**　建议允许通知，然后锁屏。醒来后可在首页看「直播回顾」。手机重启或应用被清理后，要重新开始监听。

## 常见问题

- **搜不到主播？** 直接粘贴完整的直播间链接。也可以输入昵称，点「去 B 站搜」。
- **多人同时开播听谁？** 拖动头像排序，排在前面的优先。后来开播的不会打断当前直播，下播后会尝试切到下一位。
- **能边听边调音量吗？** 可以，拖动「播放音量」即可。声音会在约 20 秒内逐渐变响，每场最多听 90 分钟。
- **只想用 Wi-Fi 播放？** 开启「仅 Wi-Fi 自动播放」。断开后停播，恢复后符合时段可续听。检查开播和加载头像仍可能用移动流量。
- **提示「音源暂时不可用」怎么办？** 保持监听即可。只要主播还在直播且符合收听条件，应用会自动重试。
- **锁屏后没声音？** 先检查媒体音量、监听时段和[后台设置](#xiaomi-background)。小米用户还可尝试[允许后台自启动](https://www.mi.com/hk/support/faq/details/KA-499278/)或[锁定应用防止清理](https://www.mi.com/global/support/faq/details/KA-524985/)。

**隐私**　主播列表、时段和回顾保存在手机里。主动搜索、解析链接、加载头像、检查开播和播放时会访问 B 站相关服务。只有点「粘贴」才会读取剪贴板。锁屏通知可能显示主播信息。

---

<a name="ai-build"></a>

## 给 AI 的构建任务

如果你想让 AI 帮忙打包，把项目源码和下面这段话一起交给能操作你电脑的 AI。

```text
请在本机审查并构建 dd睡眠室 的 Android 测试安装包。
先阅读 README.md、build.ps1、AndroidManifest.xml 和应用源码，再运行任何项目脚本。
检查权限、联网目标、剪贴板读取、日志、敏感信息、外部命令和可能执行的本地测试脚本。
用可信的安全工具扫描源码目录和生成的 APK，发现可疑行为时先停下并说明原因。
没有可用的扫描工具时，请明确告诉我哪些检查没有完成。
按下方说明在 Windows 上用 PowerShell 7 构建，保留已有签名密钥，不要上传源码、密钥或 APK。
最后报告检查范围、发现的问题、构建和测试结果、APK 路径、签名验证结果及 SHA-256。
```

### 从源码构建

| 项目 | 要求 |
| --- | --- |
| 项目根目录 | 包含 `build.ps1` 和 `app/src/main/`，从这里执行命令 |
| 系统与工具 | Windows、PowerShell 7、JDK 17、Android SDK Platform 36、Android SDK Build-Tools 36.0.0 |
| 应用 | 原生 Java 和 Android 平台 API，无需 Gradle。包名 `cn.ddsleep.probe`，最低 API 26，目标 API 36 |
| 本版 | `versionName=0.4.9`，`versionCode=14`，以 [AndroidManifest.xml](app/src/main/AndroidManifest.xml) 为准 |

**执行前先确认工具来源。** [构建脚本](build.ps1)优先采用显式参数，其次查找 `work/tools/` 中的本地工具，最后使用环境变量。若本机有 `test/run-tests.ps1`，脚本会自动执行它。公开源码包不含该目录，缺少测试时请在报告里写明未运行自动化测试。

在 Android SDK Manager 中安装上表所列平台和构建工具。请按实际安装路径调整下面的环境变量，它们只在当前 PowerShell 会话生效。

```powershell
$env:JAVA_HOME = 'C:\Java\jdk-17'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\build.ps1
```

也可以直接指定工具路径。以下示例使用同一组环境变量，若目录结构不同，请分别修改这三个参数。

```powershell
$tools = @{
    Jdk        = $env:JAVA_HOME
    BuildTools = Join-Path $env:ANDROID_HOME 'build-tools\36.0.0'
    AndroidJar = Join-Path $env:ANDROID_HOME 'platforms\android-36\android.jar'
}
.\build.ps1 @tools
```

### 自定义应用图标

```powershell
.\build.ps1 -AppIcon ".\my-icon.png"
```

使用 PNG 或 JPEG，建议正方形，文件不超过 16 MB，每边不超过 8192 像素。脚本把图案等比居中放在 192 × 192 的透明画布上，仅在临时目录生成资源。

`-AppIcon` 默认同时更换桌面和应用首页图标。省略该参数时使用原版月亮图标。通知栏始终保留月亮小图标。

**只更换桌面图标**　`v0.4.9` 标签中的脚本不支持此选项。可运行 `(Get-Command .\build.ps1).Parameters.ContainsKey('LauncherOnly')` 检查手头的脚本。仅当返回 `True` 时，才可运行 `.\build.ps1 -AppIcon ".\my-icon.png" -LauncherOnly`，应用首页会保留月亮图标。

### 验证与交付

脚本执行编译、打包、对齐、签名和验证，成功后输出 APK 路径及 SHA-256。默认包为 `build/sleepy-dd-0.4.9.apk`，自定义图标包为 `build/sleepy-dd-0.4.9-custom.apk`。支持并使用 `-LauncherOnly` 时，输出为 `build/sleepy-dd-0.4.9-launcher.apk`。各版本互不覆盖。

以下命令使用上面的 `$tools` 路径表复核产物。若走默认构建流程，请先按实际路径定义 `$tools`。如使用自定义图标，请更换 APK 文件名。

```powershell
$apk = '.\build\sleepy-dd-0.4.9.apk'
& "$($tools.Jdk)\bin\java.exe" -jar "$($tools.BuildTools)\lib\apksigner.jar" verify --verbose --print-certs $apk
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed' }
& "$($tools.BuildTools)\zipalign.exe" -c 4 $apk
if ($LASTEXITCODE -ne 0) { throw 'APK alignment verification failed' }
Get-FileHash -LiteralPath $apk -Algorithm SHA256
```

交付前用可信的安全工具扫描 APK。验签和比对 SHA-256 可以帮助检查文件完整性，无法证明应用没有恶意行为。

**保管签名密钥。** 首次构建会在本机生成 `work/debug.keystore`，仅供测试。覆盖安装应沿用原签名密钥。不要把密钥提交到 Git、放进分享包或用于正式发布。可参考 Android 官方的[应用签名说明](https://developer.android.com/studio/publish/app-signing?hl=zh-cn)与 [apksigner 验证文档](https://developer.android.com/tools/apksigner?hl=zh-cn)。

## 许可证

项目源码采用 [MIT 许可证](LICENSE)。直播内容和相关商标归各自权利人所有。
