# 自己编译 Ifboard

## Android

Android 端需要 JDK 17、Android SDK（platform 36）、NDK `28.0.13004108`、CMake `3.31.6`、[extra-cmake-modules](https://github.com/KDE/extra-cmake-modules) 以及 GNU gettext（`msgfmt`）；Windows 上请在 Git Bash 中运行构建脚本。

```bash
git clone --recurse-submodules https://github.com/Wlaina/Ifboard.git
cd Ifboard

# 准备签名环境变量（或直接在环境中导出 SIGN_KEY_FILE / SIGN_KEY_ALIAS / SIGN_KEY_PWD）
export SIGN_ENV=/path/to/sign.env
export ANDROID_HOME=/path/to/android-sdk
export ECM_DIR=/path/to/ecm/share/ECM/cmake
export RIME_ICE_DIR=/path/to/rime-ice

bash ifboard/build.sh
```

- `ifboard/build.sh` 会拉取校验离线语音原生库、编译 `:plugin:rime`，随后调用 `ifboard/stage-data.sh` 整理 Rime 引擎与雾凇拼音数据并生成 `app/src/main/assets`，最终打出签名 APK。
- 想用比 `RIME_ICE_DIR` 里更新的雾凇词典，把官方仓库的 `cn_dicts` 放进 `RIME_ICE_DICTS` 指定的目录（默认是仓库旁边的 `rime-ice-dicts`），打包时会覆盖进去。
- 仓库自带全拼方案 `ifboard/data/rime_ice.schema.yaml`，`RIME_ICE_DIR` 缺少该文件时会自动补齐。
- 万象语法模型与离线语音模型均不打进 APK，由应用在运行时按需下载校验。
- 输出路径：`app/build/outputs/apk/release/io.github.wlaina.ifboard-<版本>-arm64-v8a-release.apk`。

## Windows

见 [windows/README.md](../windows/README.md)。

## iOS

代码在 [`ios-port`](https://github.com/Wlaina/Ifboard/tree/ios-port) 分支，由 GitHub Actions 编译出未签名的 ipa。
