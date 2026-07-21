---
name: testflight
description: 发布 MangaReader iOS App 到 TestFlight，覆盖发布前检查、版本号递增、Kotlin Multiplatform Archive、自动签名、App Store Connect 上传和测试者后续操作。用户提到 TestFlight、上传 iOS build、发布测试版、Archive 或执行 /testflight 时使用。
---

# MangaReader TestFlight 发布

按“本地预检 → 用户确认发布参数 → 修改版本配置 → Archive → 上传 → 回传结果”的顺序执行。默认执行完整发布；用户明确说“只检查”时停在预检，不修改仓库文件、不构建、不上传。注意 `xcodebuild -list` 仍可能写入 Xcode 自身的日志或缓存，不要把 check-only 描述成操作系统层面的零副作用。

## 安全边界

- 不把 Apple ID、App Store Connect API 私钥、Key ID、Issuer ID 或其他凭据写入仓库、日志和提交信息。
- 不打印 `.p8` 内容。只检查私钥文件存在且权限为仅当前用户可读。
- Archive 和上传会访问 Apple 服务并产生外部状态；执行前明确展示 Bundle ID、Team ID、版本号、build 号并取得用户确认。
- 每次上传使用新的 `CURRENT_PROJECT_VERSION`。不要覆盖或删除已有 Archive。
- 优先使用 `mktemp -d` 创建本次发布目录，不对固定路径执行递归删除。

## 1. 收集发布参数

从工程配置读取已有值，只询问缺失或冲突的项目：

- `BUNDLE_ID`：必须与 Apple Developer 和 App Store Connect 中的 App 记录一致。
- `TEAM_ID`：10 位 Apple Developer Team ID。
- `API_KEY_ID`、`API_ISSUER_ID`、`API_KEY_PATH`：用于无交互自动签名和上传；若 Xcode 已登录正确账号，也可由用户明确选择使用 Xcode 账号。
- `MARKETING_VERSION`：面向测试者的版本号。
- `CURRENT_PROJECT_VERSION`：本次唯一 build 号。

API Key 至少需要能上传 build 的角色。管理外部测试组需要 Account Holder、Admin 或 App Manager 权限，不要把“能上传”误认为“能管理所有测试者”。

用户必须明确选择“API Key”或“Xcode 已登录账号”之一；两者都未确认时，预检结论必须是阻断，不能跳过认证检查后宣称通过。

## 2. 只读预检

在仓库根目录检查：

```bash
xcodebuild -version
test -f iosApp/iosApp.xcodeproj/project.pbxproj
test -f iosApp/iosApp.xcodeproj/xcshareddata/xcschemes/iosApp.xcscheme
xcodebuild -list -project iosApp/iosApp.xcodeproj
sed -n '1,120p' iosApp/Configuration/Config.xcconfig
security find-identity -v -p codesigning
```

选择可用 JDK，并确保 `java -version` 能运行：

```bash
if test -x /opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home/bin/java; then
  export JAVA_HOME=/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home
elif /usr/libexec/java_home -v 21 >/dev/null 2>&1; then
  export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
elif /usr/libexec/java_home -v 17 >/dev/null 2>&1; then
  export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
else
  echo "ERROR: 未找到项目支持的 JDK"
  exit 1
fi
"$JAVA_HOME/bin/java" -version
JAVA_HOME="$JAVA_HOME" ./gradlew --version
```

若使用 API Key，再检查：

```bash
test -f "$API_KEY_PATH"
key_mode="$(stat -f '%Lp' "$API_KEY_PATH")"
test "$key_mode" = "600" -o "$key_mode" = "400"
```

私钥权限不符合时停止，并建议用户执行 `chmod 600 "$API_KEY_PATH"`；不要自行放宽权限。

同时核对以下事实：

- `TEAM_ID`、`PRODUCT_BUNDLE_IDENTIFIER`、`MARKETING_VERSION`、`CURRENT_PROJECT_VERSION` 均非空且无模板值。`org.example.*` 视为尚未确认的示例 Bundle ID。
- `Config.xcconfig` 中的 `TEAM_ID` 为空时，即使 `project.pbxproj` 有 `DEVELOPMENT_TEAM` 也视为配置来源不完整；两个非空值不一致则视为冲突。
- scheme 包含 `buildForArchiving = "YES"`。
- 当前 `IPHONEOS_DEPLOYMENT_TARGET` 会限制可安装 TestFlight build 的设备系统版本；回报时明确该最低版本。
- 当前分支工作区干净；若不干净，先说明未提交内容，不把无关变更带入发布提交。

必要时用 `xcodebuild -showBuildSettings` 检查最终展开后的 `PRODUCT_BUNDLE_IDENTIFIER`、`DEVELOPMENT_TEAM` 和版本号；这一步同样可能写 Xcode 缓存。无法访问 App Store Connect 时，只能称为“本地预检通过”，不能据此确认 App 记录、API Key 权限或 build 号唯一性。

任一检查失败时停止发布，给出具体修复项。`--check-only` 或“只检查”到此结束。

## 3. 确认并更新版本配置

向用户展示将使用的 Bundle ID、Team ID、版本号、build 号和认证方式。确认后，只修改 `iosApp/Configuration/Config.xcconfig` 中对应字段；若 `project.pbxproj` 存在冲突的 `DEVELOPMENT_TEAM`，一并对齐。

第二次及以后上传必须递增 build 号。不要假设本地 `1` 一定可用；若无法查询 App Store Connect 当前最大 build 号，让用户确认一个未使用的新值。

修改后执行：

```bash
git diff --check
git diff -- iosApp/Configuration/Config.xcconfig iosApp/iosApp.xcodeproj/project.pbxproj
```

## 4. 创建 Archive

使用临时目录保存本次产物，避免覆盖旧 Archive：

```bash
release_temp="$(mktemp -d /tmp/mangareader-testflight.XXXXXX)"
archive_path="$release_temp/MangaReader.xcarchive"
derived_data_path="$release_temp/DerivedData"
```

使用 API Key 时执行：

```bash
JAVA_HOME="$JAVA_HOME" xcodebuild archive \
  -project iosApp/iosApp.xcodeproj \
  -scheme iosApp \
  -configuration Release \
  -destination 'generic/platform=iOS' \
  -archivePath "$archive_path" \
  -derivedDataPath "$derived_data_path" \
  -allowProvisioningUpdates \
  -authenticationKeyPath "$API_KEY_PATH" \
  -authenticationKeyID "$API_KEY_ID" \
  -authenticationKeyIssuerID "$API_ISSUER_ID" \
  DEVELOPMENT_TEAM="$TEAM_ID" \
  CODE_SIGN_STYLE=Automatic
```

使用 Xcode 已登录账号时，省略三个 `-authenticationKey...` 参数。Archive 成功后检查：

```bash
test -d "$archive_path"
plutil -p "$archive_path/Info.plist"
```

## 5. 上传到 App Store Connect

用当前 Xcode 支持的 `destination=upload` 直接上传 Archive，不复制 API 私钥到其他目录：

```bash
export_options="$release_temp/ExportOptions.plist"
plutil -create xml "$export_options"
plutil -insert method -string app-store-connect "$export_options"
plutil -insert destination -string upload "$export_options"
plutil -insert teamID -string "$TEAM_ID" "$export_options"
plutil -insert signingStyle -string automatic "$export_options"

xcodebuild -exportArchive \
  -archivePath "$archive_path" \
  -exportOptionsPlist "$export_options" \
  -allowProvisioningUpdates \
  -authenticationKeyPath "$API_KEY_PATH" \
  -authenticationKeyID "$API_KEY_ID" \
  -authenticationKeyIssuerID "$API_ISSUER_ID"
```

使用 Xcode 已登录账号时同样省略认证参数。不要把“命令上传成功”直接表述为“TestFlight 已可安装”：build 还要经过 App Store Connect 处理，处理时间不固定，以页面状态或 Apple 通知为准。

## 6. 回传结果与测试者说明

成功后回传：

- 已上传的 `MARKETING_VERSION (CURRENT_PROJECT_VERSION)`。
- Bundle ID、Team ID、最低 iOS 版本。
- 本地 Archive 路径。
- App Store Connect 仍需完成的处理、出口合规或测试信息。

测试者边界必须准确说明：

- 内部测试者是 App Store Connect 用户，最多 100 人，通常不需要 TestFlight App Review。
- 外部测试者最多 10,000 人；需要外部测试组和测试信息，首个 build 需要 TestFlight App Review，后续 build 也可能需要审核。
- 外部测试 build 审核通过后，才能通过邮件或 public link 邀请安装。

## 官方参考

- [Apple：上传 build](https://developer.apple.com/help/app-store-connect/manage-builds/upload-builds)
- [Apple：TestFlight 概览](https://developer.apple.com/help/app-store-connect/test-a-beta-version/testflight-overview/)
- [Apple：邀请外部测试者](https://developer.apple.com/help/app-store-connect/test-a-beta-version/invite-external-testers/)
- [Apple：使用 Xcode 分发 beta 与正式版本](https://developer.apple.com/documentation/xcode/distributing-your-app-for-beta-testing-and-releases)
