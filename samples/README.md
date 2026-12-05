# AAOS SystemUI Sample Runtime Resource Overlays (RROs)

This directory contains sample configurations and Runtime Resource Overlays (RROs) that demonstrate how to override configs and manage panel layouts in Android Automotive OS (AAOS) SystemUI.

---

## 🛠️ Building and Installing RROs

These runtime RROs are used to enable and disable system bars or change system bar persistency behaviors.

### 1. Enable RROs via ADB
```bash
# Enable RRO for User 0
adb shell cmd overlay enable --user 0 com.android.systemui.rro.bottom
adb shell cmd overlay enable --user 0 com.android.systemui.rro.bottom.rounded
adb shell cmd overlay enable --user 0 com.android.systemui.rro.right
adb shell cmd overlay enable --user 0 com.android.systemui.rro.left
adb shell cmd overlay enable --user 0 com.android.car.systemui.systembar.transparency.navbar.translucent
adb shell cmd overlay enable --user 0 com.android.car.systemui.systembar.transparency.statusbar.translucent
```

### 2. Make System Bars Persistent
Apply the following overlays to both User 0 and User 10:
```bash
adb shell cmd overlay enable --user 0 com.android.systemui.controls.systembar.insets.rro
adb shell cmd overlay enable --user 10 com.android.systemui.controls.systembar.insets.rro
```

Verify the insets controller:
```bash
adb shell dumpsys window | grep mRemoteInsetsControllerControlsSystemBars
```

Adjust persistency styles:
```bash
adb shell cmd overlay enable --user 0 com.android.car.systemui.systembar.persistency.immersive_with_nav
adb shell cmd overlay enable --user 0 com.android.car.systemui.systembar.persistency.non_immersive
adb shell cmd overlay enable --user 0 com.android.car.systemui.systembar.persistency.immersive
```

### 3. Build and Deploy Workflow
```bash
# Crash SystemUI if a force-restart is necessary
adb shell am crash com.android.systemui

# Build all sample RROs
mmma <path-to-samples-directory>

# Install a sample RRO APK
adb install <path-to-rro-apk>

# Restart SystemUI cleanly
adb shell pkill -TERM -f com.android.systemui
```

---

## 📐 ScalableUI Panel Configuration Management

### 🎯 Goals & Principles
1. **Default Enablement**: ScalableUI is enabled by default in `CarSystemUI`.
2. **Clean Base Implementation**: The base `CarSystemUI` does not include any implementation details or resources specific to ScalableUI references (like Landscape, Portrait, or others panel configs), allowing OEMs to easily strip out reference ScalableUI resources.
3. **Centralized Panel Configuration**: Configs for reference panels are kept as close as possible to `packages/apps/Car/SystemUI`.
4. **Adherence to OEM Guidelines**: OEMs can adapt `CarSystemUI` without violating the strict no-change rules.

---

## 📁 Configuration Directory Structure

### SystemUI Core & Libraries
* **`packages/apps/Car/SystemUI/libs/dewd-res-core/`**: Base library containing core strings and configs requiring parsing.
* **`packages/apps/Car/SystemUI/CarSystemUI-static-libs/`**: Includes `dewd-res-core`.
* **`packages/apps/Car/SystemUI/CarSystemUI-core/`**: Includes `CarSystemUI-static-libs`.

### Samples Directory Structure
* **`DewdCommon/`**: Shared resources for panels and controllers (`dewd-res-common`).
* **`DewdLand/`**: Landscape panel configuration (uses `dewd-res-common`). Contains RRO and library implementations.
* **`DewdPort/`**: Portrait panel configuration (uses `dewd-res-common`). Contains RRO and library implementations.
* **`DewdDynamic/`**: Combines `DewdLand` and `DewdPort`. Dynamic switching between layouts via window states.
### Main Grouped Samples (`samples/main/`)
* **`samples/main/SmallLand/`**: Small Landscape unified panel implementation for landscape screen with width < 1044px. Contains `SmallLand-lib`.
* **`samples/main/LargeLand/`**: Large Landscape unified panel implementation for landscape screen with width >= 1044px. Contains `LargeLand-lib`.
* **`samples/reference/ClusterLargeLand/`**: Cluster Large Landscape reference panel implementation based on `LargeLand`, allocating the left 30% of the display to the instrument cluster panel (`cluster_panel`) and shifting the rest to the right 70%.
* **`samples/main/LargePort/`**: Large Portrait unified panel implementation for portrait screen with height >= 1092px. Contains `LargePort-lib`.
* **`samples/main/Dynamic/`**: Unified dynamic layout adapting to screen configurations using android qualified resources. Contains `SmallLand-lib`, `LargeLand-lib` and `LargePort-lib`.

> [!IMPORTANT]
> **Resource Naming in Dynamic Configurations:** For sample libraries used in the `Dynamic` configuration (combining `SmallLand`, `LargeLand`, and `LargePort`), all panel resources are placed in the base `xml/` folder without resource qualifiers. Therefore, **XML file names cannot be reused across these libraries** to avoid resource conflicts. They may share the same `id` name within the XML structure as panelId, but each XML file must have a unique file name (e.g., `app_drawer_panel.xml`, `small_app_panel.xml`, and `app_panel.xml`).

---

## 🚀 Activation and Usage

### Static Reference Overlays (`DewdLand`, `DewdPort`, `DewdDynamic`, `SmallLand`, `LargeLand`, `LargePort`, `Dynamic`)
Activated statically via system properties:
```xml
android:requiredSystemPropertyName="ro.boot.car.dewd.config"
android:requiredSystemPropertyValue="[land|port|dynamic|smallland|largeland|largeport|maindynamic]"
```

### Change RRO on boot time for Emulator Targets (Goldfish and Cuttlefish)
For Cuttlefish targets, you can pass extra arguments to set the property during creation:
```bash
acloud create \
  --branch git_main \
  --build-target cf_x86_64_auto-trunk_staging-userdebug \
  --build-id <build_id> \
  --launch-args "--extra_bootconfig_args \"androidboot.car.dewd.config=split2\""
```
This sets `ro.boot.car.dewd.config` to the given value. Note that boot config arguments like `androidboot.*` translate to `ro.boot.*` at runtime.

#### Multi-Display (Auto MD) Cuttlefish Targets (`cf_x86_64_only_auto_md`)

To launch an Auto MD Cuttlefish device with **Scalable UI Enabled** (e.g. LargePort):
```bash
cvd create \
  --display0=width=1080,height=1920,dpi=140 \
  --display1=width=400,height=600,dpi=120 \
  --extra_bootconfig_args=androidboot.car.dewd.config=largeport
```

To launch an Auto MD Cuttlefish device with **Scalable UI Disabled** (Default / Legacy System Bars):
```bash
cvd create
```
Scalable UI is disabled by default for `md` targets (`DEWD_CONFIG := dewd_disabled` in `systemui_sample_rros.mk`), which activates `CarDewdDisabledRRO` and `CarUpdatableDewdDisabledRRO` to restore legacy system bars (`config_enableTopSystemBar` / `config_enableBottomSystemBar`).

For Goldfish targets, a similar result can be achieved via the emulator command line flag:
```bash
emulator -append-userspace-opt "androidboot.car.dewd.config=split2"
```

### Dynamic / Custom Configurations
Other panel configs should:
1. Be built as dynamic RROs.
2. Be enabled dynamically via `adb shell cmd overlay enable`.
3. Build on top of `dewd-res-common`, `DewdLand-lib`, or `DewdPort-lib`.

### 🔄 Toggling Configurations at Runtime (for maindynamic config testing)

You can toggle between different screen configurations on a running device using `adb` commands to change rotation and screen size. Note that these instructions are for testing the `maindynamic` configuration, and a SystemUI restart is currently required to apply the changes.

#### Large Portrait (Default)
* **Orientation**: Portrait (0)
* **Resolution**: 1080 x 1920
```bash
adb shell settings put system user_rotation 0
adb shell wm size 1080x1920
adb shell am crash com.android.systemui
```

#### Large Landscape
* **Orientation**: Landscape (1)
* **Resolution**: 1920 x 1080 (1080 x 1920 rotated)
```bash
adb shell settings put system user_rotation 1
adb shell wm size 1080x1920
adb shell am crash com.android.systemui
```

#### Cluster Large Landscape
* **Orientation**: Landscape (1)
* **Resolution**: 1920 x 1080 (1080 x 1920 rotated)
```bash
adb shell settings put system user_rotation 1
adb shell wm size 1080x1920
adb shell cmd overlay enable --user 0 com.android.systemui.rro.sample.clusterlargeland
adb shell am crash com.android.systemui
```

#### Legacy Small Landscape
* **Orientation**: Landscape (1)
* **Resolution**: 1600 x 800 (800 x 1600 rotated)
```bash
adb shell settings put system user_rotation 1
adb shell wm size 800x1600
adb shell am crash com.android.systemui
```

### 💻 Emulator Setup with Specific Dimensions

#### Goldfish Emulator (Gcar)
Launch the emulator with the appropriate skin dimensions:
* **Large Portrait**: `emulator -skin 1080x1920`
* **Large Landscape**: `emulator -skin 1920x1080`
* **Small Landscape**: `emulator -skin 1600x800`

---

## 🔄 Component Name Handling

### AOSP Default Placeholders (`dewd-res-common`)
```xml
<!-- AOSP Packages -->
<string name="home_componentName">com.android.car.stub.launcher/.StubHome</string>
<string name="config_appGridComponentName">@string/appgrid_componentName</string>
<string name="appgrid_componentName" translatable="false">com.android.car.portraitlauncher/com.android.car.carlauncher.AppGridActivity</string>
<string name="default_config">DEFAULT</string>
<string name="calmMode_componentName">com.android.car.portraitlauncher/com.android.car.portraitlauncher.calmmode.PortraitCalmModeActivity</string>
<string name="config_calmModeComponentName">@string/calmMode_componentName</string>
<string name="widget_component">com.android.car.portraitlauncher/.controlbar.ControlBarActivity</string>

<!-- GAS Placeholders (Left empty for AOSP builds) -->
<string name="camera_package"></string>
<string name="default_map_componentName"></string>
<string name="default_limited_map_componentName"></string>
<string name="projected_package"></string>
<string name="suw_package"></string>
<string name="additional_suw_componentName"></string>
```


### XML Parsing Support
`MapPanelController` layout configuration:
```xml
<Controller id="map_panel_controller">
    <ControllerName>com.android.systemui.car.wm.scalableui.panel.controller.MapsPanelController</ControllerName>
    <DefaultComponent>@string/default_map_componentName</DefaultComponent>
    <PersistentActivity>@string/default_map_componentName</PersistentActivity>
</Controller>
```

---

## 🔄 Rotation & Multi-Window Layout Support

Using `CarReferenceDynamicRRO` (designed for internal testing on `cf_auto`) as a reference for orientation-aware layouts:

1. **Shared Library (`reference-res-common`)**: Declares string resources and base controllers.
2. **Layout-Specific Libraries (`SmallLand-lib`, `LargeLand-lib`, `LargePort-lib`)**: Provide layout-specific layouts mapping base controllers to concrete panels.
3. **Dynamic Overlay (`CarReferenceDynamicRRO`)**: Uses window states to switch between the layout-specific panels based on the device configuration (`config-port`, `config-w1920dp`).

