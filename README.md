# SetemyOS

基于 Android 17（API 37）的定制手机系统，含自研桌面、系统界面（状态栏 + 通知中心）、设置中心，
以及写入 `/system` 的开机动画与系统属性。

本仓库只放源码与构建脚本，产物由 GitHub Actions 构建：

| 产物 | 说明 |
|---|---|
| `SetemyOS-1.0-arm64-v8a-system.img` | arm64-v8a 的 ext4 system 镜像（GSI 风格，可直接 `fastboot flash system`） |
| `SetemyOS-1.0-arm64-v8a-flashable.zip` | 刷机包（recovery 刷入，或 adb 覆盖层安装） |
| `launcher.apk` / `shell.apk` / `settings.apk` | 三个应用的构建产物 |

## 构建流水线

`.github/workflows/build-arm64.yml`（workflow_dispatch / push to main）：

1. 安装 Android SDK：platform 37、build-tools 37、`system-images;android-37.0;google_apis;arm64-v8a`
2. `build/build-app.sh` 用纯 SDK 工具链编译三个 APK（aapt2 → javac → d8 → zipalign → apksigner）
3. `tools/make_bootanimation.py` 生成极光开机动画（Pillow + numpy）
4. `tools/make_flashable.py` 组装刷机包
5. `tools/build_arm64_gsi.py`：
   - 解析 SDK 镜像的 GPT 表，找到 `super`（动态分区）分区
   - 扫描其中的 ext4 / EROFS 文件系统，按内容（`bin/app_process64` + `framework/framework.jar` + `priv-app`）
     认出 `system` 分区
   - `cp -a` 复制整棵树（保留权限与 SELinux xattr）
   - 覆盖 SetemyOS 载荷（开机动画、三个 priv-app、权限白名单、`ro.setemyos.*` 属性），`chcon` 打标签
   - `mke2fs -t ext4 -d tree` 生成独立镜像，`e2fsck -fn` + 挂载校验
6. 拆分上传（镜像超过单个 Release 资产 2 GiB 限制）

## 本地构建

需要 Linux（WSL / 容器 / CI）：

```bash
export ANDROID_SDK_ROOT=$HOME/android-sdk
./build/build-app.sh all
pip install pillow numpy && python3 tools/make_bootanimation.py
python3 tools/make_flashable.py
sudo python3 tools/build_arm64_gsi.py \
  --disk "$ANDROID_SDK_ROOT/system-images/android-37.0/google_apis/arm64-v8a/system.img" \
  --payload system/overlay \
  --out artifacts/SetemyOS-1.0-arm64-v8a-system.img
```

## 刷入

```bash
# 镜像（需要设备已解锁 bootloader、system 分区可写）
fastboot flash system SetemyOS-1.0-arm64-v8a-system.img

# 或刷机包
adb root && adb remount && powershell -File install-overlay.ps1
```

首次开机后：

```bash
adb shell sh /system/etc/setemyos/setup.sh
```

## 目录

```
apps/{launcher,shell,settings}   三个应用（纯 Java，无第三方依赖）
build/build-app.sh               纯 SDK 工具链构建
packaging/flashable/             刷机包骨架（update-binary / updater-script）
system/overlay/                  写入 /system 的载荷
tools/                           开机动画、刷机包、arm64 镜像构建脚本
```

## 已知限制

- **镜像是 GSI 风格**：从 Android 17 官方 arm64 系统镜像里取出 system 树重新打包，
  不是从 AOSP 源码编译。刷到真机需要设备支持 Treble、system 分区可写、vendor 匹配。
- **构建在 CI 上，未在真机验证**：本机是 x86_64，模拟器不支持 arm64 guest，
  所以镜像只做了结构校验（`e2fsck` + 挂载列目录 + SELinux 标签检查）。
- **SELinux 标签**：新增文件统一打 `u:object_r:system_file:s0`，与原分区一致；
  非 system 分区（vendor/product）未改动。
