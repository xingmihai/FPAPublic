# FPA
 FPA 免root xposed框架
开源仅供参考,BUG反馈请移步FunBox群组
 https://t.me/QToolC

详细编译与打包说明见 [BUILD.md](./BUILD.md)。

## Gradle 打包

现在完整编译与打包流程已经整合到根工程，可直接在项目根目录执行：

### 生成未签名 APK

```powershell
.\gradlew.bat packageFpaReleaseUnsigned
```

输出文件默认位于：`release/~FPAApp-unsigned.Apk`

### 生成签名 APK

仓库不附带任何签名密钥与本地配置，请自行准备 keystore：

```powershell
.\gradlew.bat packageFpaRelease -PfpaKeystore=<path-to-keystore> -PfpaKeyAlias=<alias> -PfpaKeyPassword=<password>
```

输出文件默认位于：`release/~FPAApp.Apk`

应用内的默认签名已移除，请在应用内导入自己的 jks 后再使用重打包签名功能。

### 可选属性

- `-Pfpa.signing.keystore=...` 或 `-PfpaKeystore=...`（必填，无默认值）
- `-Pfpa.output.signed=...` 或 `-PfpaOutput=...`
- `-Pfpa.output.unsigned=...` 或 `-PfpaUnsignedOutput=...`
- `-Pfpa.tools.d8=...` 或 `-PfpaD8=...`
- `-Pfpa.tools.androidJar=...` 或 `-PfpaAndroidJar=...`
- `-Pfpa.tools.zipalign=...` 或 `-PfpaZipalign=...`
- `-Pfpa.tools.apksigner=...` 或 `-PfpaApksigner=...`

### 校验打包内容

```powershell
.\gradlew.bat verifyFpaPackaging
```

## 构建工具

仓库不附带 `android.jar`、`d8.jar`、`apksigner.jar`、`zipalign.exe` 等第三方构建工具。请通过上面的 `-Pfpa.tools.*` 属性指向本机 Android SDK 中的对应文件，或自行放置到工程根目录。


## 自动打包（GitHub Actions）

推送到 `main` 会自动触发 `.github/workflows/build.yml`，产出已签名 APK 并上传到 Actions Artifacts。

版本号完全由提交推导，无需手工维护：

- `versionCode` = `git rev-list --count HEAD`（第一次提交即 `1`，之后每次提交 +1）
- `versionName` = 提交日期 `yy.mm.dd` + `.` + 7 位短提交哈希，例如 `26.12.01.a1b2c3d`

签名信息全部放在仓库的 Actions Secrets 中，工作流只在运行时解码到临时目录，仓库内不含发布密钥：

| Secret | 内容 |
| --- | --- |
| `SIGNING_KEYSTORE_BASE64` | JKS 文件的 Base64 文本 |
| `SIGNING_KEYSTORE_PASSWORD` | 密钥库口令 |
| `SIGNING_KEY_ALIAS` | 密钥别名 |
| `SIGNING_KEY_ALIAS_PASSWORD` | 别名口令 |

本地构建时若不传 `-PfpaVersionCode` / `-PfpaVersionName`，`AppManager/build.gradle` 会直接读 Git 信息自动计算。
