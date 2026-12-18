# Civic Launcher

Blue Civic instrument-cluster home screen for the **2016 Honda Civic Display Audio** (Android 4.2.2, API 17, 800×480).

## Display modes
Use **Mode** on Home or **Settings → Display mode** to select Honda Civic, Porsche 918 Spyder or Race. The choice persists across launches. Race uses a black Home and HUD with electric blue details, a widebody Civic and angled RPM segments. Switching back restores the background you selected. All three styles use the same Civic OBD data, units and alert thresholds.

## Phone and vehicle connections
- Park before setup. Use **Phone & audio** for Android Auto, Bluetooth Audio, pairing help and the dialer. Projection and Bluetooth music stay with Honda. Connect Android Auto by USB, or connect HandsFreeLink and select Bluetooth Audio on Honda Audio. Try the media buttons with a track playing. Honda firmware may keep controls or metadata private.
- **Choose factory shortcuts** lets you map each source to a launchable activity. Automatic selection requires an unambiguous matching system app. If the unit hides these functions, use the Honda menus.
- **Settings → Adapter access** pauses the direct reader for Torque. For a direct test, disconnect Torque, select the paired Bluetooth Classic SPP ELM327 under **OBD adapter**, choose Civic launcher for access and disable **OBD simulator**. BLE and Wi-Fi adapters are outside this transport.
- **OBD report** shows the latest sensor replies in metric units. Dashes indicate no valid reply. Adapter voltage alone cannot establish a vehicle connection. Boost uses manifold minus barometric pressure and economy is estimated. The report makes no vehicle changes. Do not clear trouble codes for this test.
- Parked test sequence: verify the simulator label, switch it off and confirm readings disappear, check the report, pause for Torque and check the report again. Verify the factory launcher remains accessible.

## Build
Open this folder in Android Studio, then **Build → Build APK(s)**, or run `./gradlew assembleRelease`.
Pushes to `main` also build `app-debug.apk` and `app-release.apk` via GitHub Actions (downloadable from the **Actions** tab).
The release APK is R8-shrunk and has no libraries besides the Kotlin stdlib.

## Install
Sideload the APK with your Honda hack or `adb install -r app-release.apk`, open **Civic** from the app list and keep the factory default during testing.

## What it does
- Home: clock/date with quick controls (volume −/+, Day/Night dimming toggle, Settings), now playing with prev/play/next, Maps card with Home/Work/Saved Places navigation, blue 2016 Civic sedan with live speed, RPM bar, warning alerts and a dedicated Drive HUD button, phone, app drawer, and an optional pinned favorites dock
- Drive Mode HUD: minimalist low-glare highway/night screen with segmented RPM shift bar, giant digital speedo, boost/coolant/volts/trip readouts, and a slim bottom media strip
- Apps drawer: long-press any app to pin up to 4 favorites to Home or hide unused factory apps
- Car stats & OBD Pro: 10 live gauges (speed, RPM, boost/vac PSI, coolant, intake, throttle, load, fuel, battery voltage, live MPG/L per 100km), trip computer (distance, duration, avg/max speed, avg economy, reset), Check Engine DTC scanner & clearer (Mode 03/04), overheat/low-battery/low-fuel alerts, and an offline OBD Simulator mode
- Settings: OBD adapter & simulator toggle, mph/km/h, 3 Aurora themes + custom wallpaper picker (RenderScript glass blur), Day/Night/Auto dimming & night brightness, preferred Music/Navigation apps, Home/Work/Saved Places, and enhanced Diagnostic Probe (with AIDL binder descriptor recon)

## Limits on this head unit
- **HVAC**: the climate strip talks to the climate module over the car's B-CAN bus. The head unit gives apps no way to send commands, so the launcher can't control HVAC.
- **Rear camera**: the factory firmware shows it automatically in reverse, on top of any app. Leave it to the factory.
- **Maps**: the installed Google Maps must be an old version that still runs on 4.2. The launcher just sends the navigation request to it.
- **Media**: track info depends on the player sending the old "metachanged" broadcasts. Spotify only does this when *Device Broadcast Status* is turned on in its settings.

## Lightweight by design
- No AndroidX and no XML layouts. Screens are built in code.
- The background is blurred once with RenderScript. Each glass panel then reuses that blurred image at its own position, so the blur costs nothing per frame.
- OBD polling runs on one low-priority thread. Animations only run when you touch something or a value changes.
