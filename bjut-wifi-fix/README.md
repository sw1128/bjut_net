# Android 3.8 兼容性修复

本目录提供校园网认证和计费自服务的适配源码。构建以原版 3.8（版本号 38）APK 为输入，通过 Apktool 更新入口和资源，再加入本目录的 Java、JavaScript 代码。脚本会校验输入 APK 的 SHA-256。也可使用校验通过的 3.8-wifi.6 作为本地升级构建的输入。

请从[上游 README 的下载链接](https://wwbsw.lanzoub.com/iRAcJ4d2lw3g)获取 `bjut_net_v3.8.apk`。发布包的 SHA-256 为 `24119D90ED67BD2E3A1C40FF7AD0CE5629AB49769962E88EDAC204ABD77E615B`。

在 Windows PowerShell 7 中运行以下命令。工具目录需要包含 `apktool.jar`、`android.jar`、以 `zulu` 开头的 JDK 17 目录及 `android-15` 下的 Android 构建工具（D8、zipalign、apksigner 和 aapt）。

```powershell
.\build.ps1 -OriginalApk <原版APK路径> -ToolsDir <工具目录>
```

默认输出 `BJUT-WiFi-Fix-3.8-wifi.7.apk`。它使用独立包名。覆盖此前安装的修复版需要沿用当时的签名。

JavaScript 回归测试可用 `node --test *.test.cjs` 运行。额度与封顶分类可使用 JDK 单独运行。

```powershell
javac -encoding UTF-8 -d test-classes Usage.java UsageTest.java
java -cp test-classes org.bjutfix.UsageTest
```

预约列表和流量额度随学校自服务页面更新。按月付费的不限量套餐和当月网费封顶分别显示。封顶状态要求当前账期内有明确的当月网费金额，余额和消费保护设置不会触发封顶。 [学校现行资费通知](https://xxh.bjut.edu.cn/info/1047/2467.htm)
