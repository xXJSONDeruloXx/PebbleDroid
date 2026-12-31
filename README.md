# PebbleDroid

Run PebbleOS on ARM64 Android. The watch firmware runs in a native QEMU process on the device. Android supplies the buttons, screen and launch-time timezone offset.

[Download the signed APK](https://github.com/xXJSONDeruloXx/PebbleDroid/releases/latest)

| Time 2 launcher | Firmware information |
| --- | --- |
| ![Launcher](docs/menu.png) | ![System information](docs/version.png) |

## Getting started

Install on Android 9+ with 64-bit ARM support. **Get Time 2** is the best place to start. Confirm the one-time download if you have permission to use the firmware. The app fetches two emulator flash images from a [pinned revision of ericmigi/pebble-qemu-wasm](https://github.com/ericmigi/pebble-qemu-wasm/tree/aefa8f180c31c63e3271fbde60ec2021a4878677/firmware), checks both SHA-256 hashes and keeps the working copies in private storage. No Pebble firmware is packaged in the APK. Opening a previously configured watch works offline.

Press **OK** to open the launcher. Use the arrows to scroll, OK to select and Back to return. The Watches link closes QEMU. Startup may take several seconds. The watch screen itself does not take touch input.

| Model | Firmware | Tested on Retroid Pocket Duo, Android 16 |
| --- | --- | --- |
| Time 2 | Full Emery emulator image | Booted to the launcher, navigated to System → Information, confirmed v4.9.124-11-g59512018, opened Alarms |
| Time | Basalt SDK | Booted and navigated Watchfaces → TicToc |
| Time Round | Chalk SDK | Booted and navigated Watchfaces → TicToc |

| Time SDK | Time Round SDK |
| --- | --- |
| ![Basalt](docs/basalt.png) | ![Chalk](docs/chalk.png) |

The SDK watches may say “Install an app to continue” at rest. They only expose a small watchface menu. All three watches were reopened after an app update. Android background and resume were checked on Time 2.

There is no companion phone bridge, Bluetooth pairing, app installer, notification forwarding or physical sensor integration. Guest apps that depend on those services have limited functionality. Alarms are not reliable reminders. The emulator pauses in the background and may use substantial CPU while active. Physical gamepad input is mapped but untested.

## Building

On Ubuntu 24.04 x86-64 or WSL install build-essential, gcc-aarch64-linux-gnu, g++-aarch64-linux-gnu, pkg-config, ninja-build, git, patch, curl and python3-venv. Run `bash native.sh "$HOME/pebbledroid-build"` with a new work directory on a Linux filesystem. The script fetches QEMU 10.1.0 and the pinned device sources, applies the STM32 and Pebble models and builds a static ARM64 executable. The release also supplies patched native sources and library source packages.

From the same checkout on Windows run `./build.ps1` in PowerShell 7.4+ with a JDK, ANDROID_HOME, Android platform 35 and Build Tools 36.0.0. The output is `out/PebbleDroid.apk`. Keep the signing key created in LocalAppData for your own updates.

## Credits

The hardware models and flash support come from [ericmigi/pebble-qemu-wasm](https://github.com/ericmigi/pebble-qemu-wasm) and Pebble Technology. Uses [QEMU](https://www.qemu.org/) and adapts the Android display and input client from [ZuneDroid](https://github.com/xXJSONDeruloXx/ZuneDroid). This port is GPL-2.0-only. Third-party sources retain their licenses. Unofficial project.
