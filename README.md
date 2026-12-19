# Civic Launcher

## Launcher 1.13 and Companion 1.8

Panorama is the new default for dashboards without an explicit layout selection. Existing layout preferences remain available. Tap the model name or **More → Mode & layout → Dashboard layout → Panorama**. Tap the car, directions or music for a full view. Back returns home. A long press on the car opens Drive HUD. The weather beside the clock is for the destination town set in Companion. Tap the clock for details. Previously configured layouts can also switch via Maps → Dashboard layout.

### Personal test updates

No setup is needed for the shared test builds. The Actions archives contain app-release.apk and phone-release.apk. After merge, main publishes civic-launcher.apk and civic-companion.apk to GitHub Releases with the same test identity unless private signing is configured. Both workflows use elapsed seconds since January 2020 as the version code. The phone checks release asset hashes and both devices still check signatures and versions.

**The test key is public.** Anyone can sign an APK with it. Use only builds from your trusted repository. The certificate alone cannot establish who made an APK. Never reuse this fixture for another project. Older random debug keys cannot be reproduced. Keep the working installation if Android reports a conflict.

Companion has an adaptive instrument icon and a **Civic updates** card. Tap **Check GitHub for both apps** to compare the phone and connected Honda with the latest signed release. Enable daily checks to refresh the status when opening Companion. Downloads and installation always require your action.

### Optional private signing for a separate installation

Keep the original signing key if you have it. Android checks the package name and certificate on every update. A new key cannot replace a differently signed debug install. Keep the working copy if Android reports a conflict. Always keep the factory Home available. Private keys cannot update public test installations.

1. Use a trusted computer with Bash, JDK 17 and GitHub CLI. Sign in with `gh auth login` using a repository administrator account. Review the release workflow and restrict write access to trusted maintainers.
2. In a trusted checkout run `bash tools/setup-releases.sh` to reuse the personal PKCS12 key at `~/.civic-signing/personal.p12` (alias `civic`, shared store and key password). Set CIVIC_KEYSTORE for a different absolute path. Only when starting a new signing identity use `bash tools/setup-releases.sh --create`. Back up the file and password separately and securely. Never paste them into chats, issues or source control.
3. Confirm the fingerprint. The script asks before storing the keystore and password as encrypted Actions secrets. It refuses to overwrite existing secrets. If either secret already exists, check the repository settings and restore the original pair. Workflows with secret access must remain trusted.
4. Once merged, run **Actions → Signed Civic release → Run workflow** on main. Subsequent main pushes automatically publish both APKs after the release job tests and verifies them. Without credentials the job uses the public test key and refuses to supersede an existing private Civic release.
5. For the first installation use **civic-companion.apk** and **civic-launcher.apk** from the same [GitHub release](https://github.com/Flexingg/Honda-Headunit/releases/latest). Later, use Companion to update in place. Do not mix public test builds with private releases.

### Verify on a parked vehicle

- Choose **Update phone** to download, verify and open Android's installer. Android may first ask to allow this source. Return and tap the update again. Confirm that pairing and preferences survive.
- Reconnect Companion. On Honda select **Mode → Wireless update**, then choose **Send to Honda** on the phone. Confirm installation on the head unit. Older launchers cannot report their build number and check the version during transfer instead.
- Reopen Companion and check again. Both should show **Up to date** after reconnecting. If signing fails, keep the installed app. No update path uninstalls either package.
- The updater accepts only the public latest stable release tagged `civic-<build number>` containing both expected APKs with GitHub SHA-256 digests. The receiving device checks package identity, version and signing certificate.

## Launcher 1.11 and Companion 1.7

Park first. Use Head unit + phone, keep direct OBD polling off, close Torque and pair your Bluetooth Classic ELM327 with the phone. Connect Companion to Honda. In OBD discovery tap Scan adapter and choose the adapter. Stop reader releases it. A new scan is required after disconnecting. The share button sends only the last completed capability report to a destination you choose.

The phone checks nine standard current-data readings and polls the ones that answer. A scan is a snapshot, so unconfirmed readings can be retried. No code clearing or writes to vehicle settings. No enhanced Honda data or body controls. Use the factory instruments for driving.

In Race mode open the car panel and select Dials. With verified RPM the center arc represents 0–8000 RPM and the large digits still show speed. The side gauges use available engine load and throttle position. Coolant below 60 °C tints the detail line blue as a display cue only. Test GPS fallback with Stop reader. Older clients continue without the engine extension.

## Launcher 1.10 and Companion 1.6

Install both updates for sharper music art. A new launcher asks for larger art on an idle frame. Older pairs continue with thumbnails. The phone sends a center crop of the best available media bitmap up to 352 px and 56 KiB. A source thumbnail can still look soft.

While parked, open Music, change tracks, scrub and pause. Check that Up next follows the song and Back returns to the player. In Playlists, try paging, cancelling and confirming playback. Compare Car and Dials with no route or OBD connection. Missing readings should disappear or switch to a labeled available value.

## Launcher 1.9 and Companion 1.5

Update both apps together. Install this first version manually while parked and leave the factory Home accessible. The new telemetry format requires matching versions. Earlier version notes below describe their original behavior.

### Wireless launcher updates

1. Connect Companion once. On the parked Honda tap **Mode → Wireless update**. If guidance covers the toolbar, end the route first.
2. On the phone choose **Wireless launcher update**. Import an APK or an Actions launcher ZIP (prefers app-debug.apk), or check the latest public GitHub release for app-release.apk or civic-launcher.apk. The release check requires an accessible published asset. An Actions build is a separate download.
3. Check the selected Honda and send. The independent paired Bluetooth channel checks file length and SHA-256. Honda checks the package name, signing certificate and version. Try the exact same APK to verify transfer without installing. A valid newer version is staged in Downloads. Confirm the Android installer or choose the verified file in Honda Hack. Keep both devices powered and stay parked.
4. **Never uninstall to resolve a signing mismatch without a recovery plan.** Hosted CI debug keys can change. An old receiver cannot accept updates until this version is installed. Companion itself is updated manually. New protocol versions still need both apps updated.

For a consistent signing identity use a trusted checkout on a computer with Bash, JDK 17 and Android SDK 34. Run `bash tools/personal-build.sh --create` once, then `bash tools/personal-build.sh` for later versions. This creates a private certificate in ~/.civic-signing/personal.p12. Keep a private backup and remember your password. Never upload the key. Existing personal key owners can set CIVIC_KEYSTORE and CIVIC_ALIAS. Personal release builds are a separate signing lineage from Actions debug builds. A new key cannot update a differently signed existing install. For each later release, increase the application version code. The APKs are under app/build/outputs/apk/release and phone/build/outputs/apk/release.

### Appearance and navigation

- Tap the vehicle, then **Dials** to swap the detailed car view for circular instruments. The center uses the existing speed source. Use the factory instruments for driving. The startup animation runs once per process. **Mode → Appearance** controls startup lights, a skyline based on local time, season and selected destination weather, album accent colors, and dial options. Unknown sensor values remain blank or dashed.
- Route progress estimates completion since the first usable remaining distance. It requires a distinct distance field and ETA or duration in the phone notification. Rerouting can change the baseline. When the information disappears, the estimate is hidden.
- **Assistant** requires opting in on the phone. It opens the phone voice assistant when Companion is in front or posts a short-lived notification to tap while parked. The selected phone assistant must support Android voice or assist intents.

### Music

- Keep queue-only access if desired. To use playlists and Save, disconnect any existing Spotify link and relink with **Library**. The public Spotify app Client ID and loopback redirect are described below. Review the additional playlist, playback and library permissions. Music sharing must be enabled. Expand music to browse playlists, start one on the active Spotify device, or save the current track. Queue and playback controls still work independently when supported. API access depends on the Spotify account and app.
- The visualizer is optional. Enable it before connecting and grant Android audio permission. Android Visualizer analyzes the playback mix while music plays, which may include other apps. Only 16 band levels are transmitted. No microphone recorder or audio file is used. Some phones restrict output mix access. If unavailable the player still works without bars.

### Private drive journal

- In Companion, enable GPS speed and Record trips. Separately enable route replay, acceleration, listening history or destination learning as desired. End sharing to finish a session. A summary appears on the phone. **Drive journal** shows up to 20 saved sessions. A listening-only session needs music sharing and listening history. Tracks are capped at 200 entries per session.
- Route replay stores up to 6,000 GPS samples locally, about one every three seconds. A north-up route plot and speed graph share a playback cursor. Green marks the start, orange the end and white the selected instant. No map tiles or GPS uploads are required. Clear saved drives to erase the journal. Disabling recording stops future collection.
- A phone motion estimate requires at least 30 moving intervals with acceleration samples. Average interval motion above 0.07 g progressively reduces the score up to 0.31 g. Mounting, vibration and the road affect it. It is not a safety rating.
- Suggested destinations use only addresses opened from Companion, including confirmed Honda requests. At least two uses of the same address are needed. The phone weighs the latest 80 visits by day and hour. **Forget learned places** clears them separately.
- **Maintenance and odometer** uses manually entered miles and service dates. Due items appear in Companion. Record completed work with **Done today**. The app does not read the factory odometer.

## Earlier releases

### Launcher 1.8 and Companion 1.4

Install both APKs together. The additional trip and destination fields change the Bluetooth protocol. The Honda still runs Android 4.2.2. Keep the factory launcher accessible during testing.

### Optional delayed preview

Android 14+ phones with single-app sharing can send a small preview over the existing paired Bluetooth connection. Open the map first. While connected and parked, choose Drive → Share map preview in Companion. Choose **A single app** and select only the navigation app. Cancel if only entire screen is available. Android controls the selection and the app cannot verify which window you chose. Anything selected may be visible on the Honda. Expand guidance to request pictures. Preview frames are compressed in memory and updated at most once every 1.5 seconds. They can freeze or lag. Follow live guidance on the phone. Stop with the Android sharing control or Companion → Stop map preview. A dropped connection ends capture.
### Setup and testing



- Honda → Maps → Guidance controls the dashboard. Minimal replaces the toolbar with a tappable banner during guidance. Expanded uses the side card. Phone only hides the instructions. To prevent directions from being shared at all, turn off navigation sharing on the phone. Maps → Dashboard layout changes column sizes or moves media to the left.
- Choose the navigation app in Companion → Drive. Google Maps, OsmAnd, OsmAnd+ and Organic Maps run on your phone. Install your preferred app and download offline regions there before going offline. Use Find a destination, or send Home, Work or a saved place from the Honda and confirm in Companion within two minutes. Search and routing depend on the selected app. Notification sharing reads only ongoing navigation notifications from that provider. Turn symbols use recognized English phrases. Route text, ETA and remaining distance depend on available notification fields. Use the phone for the moving map.
- Check destination weather searches for a town or postal code at your request. Selecting a result fetches current conditions for that town. The summary expires after one hour. View it under Maps → Trip & destination weather or in expanded guidance. Weather by [Open-Meteo](https://open-meteo.com/), location data by [GeoNames](https://www.geonames.org/).
- Start sharing manually. Interrupted connections retry the selected device up to six times. Stop sharing cancels retries. GPS and motion collection pause between connections.
- Enable GPS speed and then optional trip recording, phone acceleration or parking before connecting. Travel over 5 km/h starts a trip. Distance integrates GPS speed, ignoring long gaps. Summaries of at least 50 metres are saved at session end, up to 20 locally. Times include stops. The optional acceleration figure measures phone linear acceleration in all directions, including vibration. Mount the phone securely. Never use it as calibrated instrumentation.
- Parking remembers a possible spot locally when a connection ends after at least five seconds stopped with a recent fix within 25 m accuracy. A dropped link at a light can give a false pin. Show parking pin opens it in the selected app. Forget parking pin and Clear history remove saved data.
- Test while parked. Confirm the player and queue still work. Start guidance on the phone, cycle all three dashboard modes and end navigation. Check that the banner disappears. Interrupt the link briefly and check reconnection. Review trips and parking only after parking.
## Launcher 1.7 and Companion 1.3

Update both apps together. The new Bluetooth frame adds an on-demand queue to the full-screen player. The car uses its original single view in all three modes with speed-responsive rims. Rotation is decorative and stops below 3 km/h or if speed updates expire.

### Up next

Enable music sharing, play Spotify on the paired phone, expand music and tap **Up next** while parked. The read-only list shows up to ten upcoming items. Back closes it. Android queues can be partial or absent. The companion looks for a known current item before listing subsequent entries.

If Android supplies no upcoming items, you can optionally connect Spotify. Register a personal Web API app at https://developer.spotify.com/dashboard with the exact redirect `http://127.0.0.1:43827/callback`. In Companion choose **Link Spotify**, paste the public Client ID, and approve read-only playback access in the browser. Return to Companion and check for **Spotify linked**. Never enter a client secret. Sign in to the account playing on the phone.

The phone uses OAuth PKCE, a temporary loopback callback and app-private token storage. The phone uses Internet access for enabled Spotify features, optional weather queries and requested release checks. Only the phone contacts Spotify. It requests the queue while the panel is open with music sharing enabled and a Spotify session, refreshing on track changes or after 30 seconds. Disconnect Spotify removes the phone tokens. Revoke access in your Spotify account to invalidate the grant. The launcher receives queue text only. Existing playback controls, artwork, and navigation behavior are unchanged.

## Launcher 1.5 • expandable dashboard

This update works with Civic Companion 1.1 and keeps the existing Bluetooth format. Only the head-unit launcher needs updating from 1.4.

- Tap the car, music artwork/title or current guidance to expand that panel. The Back button and Android Back return to the current dashboard. Play controls and the scrubber keep their own touch actions. Hold the car for Drive HUD.
- The car occupies all available space with no music or guidance. One active side panel fills the right column. With both active, guidance sits above music. Ending guidance or losing the focused source returns to the dashboard.
- Pausing keeps the dashboard player for 30 seconds. An expanded player stays visible while the session remains available. Music can reopen a paused session. Maps still offers the local navigation app and saved destinations.
- Full-screen guidance shows the text shared by the companion. Use Honda Android Auto separately for the moving map.

## Launcher 1.4 and phone 1.1

Install both APKs from the same build. The Bluetooth frame changed, so earlier companions cannot connect. Leave the factory launcher available while testing. Preserve your settings and the working APKs if Android reports a signing mismatch.

- Volume is controlled by the car. The Home player shows thumbnail artwork, position and duration when supplied by the media session. Drag the progress thumb while parked to seek on supported tracks. The HUD timeline is read-only. Unknown durations hide the timeline.
- In launcher Settings → Vehicle Discovery, **Live** records raw 65536, 65537 and 65541 events for up to two minutes. Stop & save stores the latest recording. Fields show observed values, ranges, event counts and change counts. A quiet field can be an on-change sensor. No units or vehicle state are inferred from vendor fields.
- Each guided test now records transitions from the start of the first hold to the end of the fifth. Position the item before each tap. The log marks hold boundaries. Repeating a test replaces its last result. Use No change before testing a door. Reports cap individual logs to limit storage on the head unit.
- With GPS sharing enabled, a separate series pairs the first raw speed pulse field with recent phone speed once per second using receipt times. This is for analysis only. No speed calibration or change to the speedometer is applied.
- Use **Report → Send to phone** in the launcher. The phone stores only its latest complete report privately. Look for the received timestamp, then choose **Save latest report as TXT** or **Share latest report**. Transfers are manual, limited to 256 KiB and don't include GPS coordinates, song titles or directions. Resend after interruption. The separate Discovery APK still works offline, with local export only.

## Vehicle Discovery • parked test

The separate `discovery-debug.apk` installs as **Vehicle Discovery** beside Civic. It does not register as Home and needs no phone, network or OBD adapter. The same screen is included under launcher Settings. Each app stores its own results, so complete all tests in one app. Storage access is for optional text export.

1. Park securely, set the parking brake and start with doors, windows and trunk closed. Stay parked. Use a helper for the far doors or trunk and keep hands clear of moving windows.
2. Record **No change** first. Tap Capture five times without changing anything. Wait for each prompt.
3. Choose one test. Hold the requested state before tapping Capture and keep it steady for about 1.5 seconds. Use closed, open, closed, open, closed. Use off/on for headlights and closed/halfway for windows. Skip absent equipment. Restart repeats a test. Leaving the activity discards incomplete holds.
4. Open **Report**. Photograph the inventory and results, or use **Save TXT** for a timestamped report in Download. A new completed test replaces that item's previous result.
5. Treat a pattern as a candidate only. Check other doors for the same pattern, and repeat with cabin lighting unchanged. Brightness or a light sensor can track a lamp instead of a latch. Halfway does not establish a calibrated window percentage.

This screen reads Android sensor samples, display configuration and any accessible numeric body-related System settings. It sends no car commands. Missing or noisy readings cannot confirm a closed door. Android Auto's projected Car Hardware API requires a compatible host session on the phone and does not list door or window positions. The head-unit report leaves those projection capabilities untested.
## Civic Companion setup

The head unit and phone are separate installs. Build both with `./gradlew assembleDebug`. Install `app-debug.apk` on the parked Honda and `phone-debug.apk` on an Android 8+ phone. Keep the factory launcher accessible. CI debug signing keys may differ across builds.

1. **Car stats** opens a live, read-only head-unit report. Check the GPS provider and Android sensor list before adding the phone. No GPS fix, a missing sensor or denied access is shown as unavailable. Ambient light, air pressure and ambient temperature are Android sensors, not engine readings. No private Honda bus access is assumed.
2. Pair the devices through Honda HandsFreeLink. In **Phone → Companion**, explicitly select the paired phone. The selected device can reconnect until you turn off the link there. Some factory systems do not expose HandsFreeLink pairings or a usable Bluetooth serial service to Android apps.
3. On the phone open **Civic Companion**. For the first test leave all optional switches off. Tap **Connect to paired Honda**, grant Nearby devices access, then choose Honda. Both screens should show a connection and Car stats should show phone battery.
4. Stop sharing before changing options. For GPS fallback enable precise location, then reconnect. For music grant notification access only if comfortable with this broad Android permission. The app queries active media sessions for title, artist, play state and playback controls. Optionally enable Google Maps directions before connecting. Navigation text can include addresses. Only ongoing Google Maps guidance fields are forwarded, without notification history. Start navigation on the phone. The Maps card shows guidance instead of shortcuts and the HUD adds a guidance line. Ending guidance restores the shortcuts. Spotify has priority among active sessions. Select Honda Bluetooth Audio or Android Auto separately for sound.
5. Check **Drive HUD**, then stop sharing. Phone readings should disappear within a few seconds. The phone service runs during a user-started session and pauses location and motion collection during reconnect attempts. No coordinates or paired-device identifiers are transmitted in telemetry. No cloud or internet access is required.

**Settings → Dashboard data** defaults to **Head unit + phone**. GPS speed prioritizes recent head-unit samples, then recent phone samples. Use the factory instruments for driving. Course and altitude are from the head unit only. The prior OBD and simulator preferences remain available under **OBD / simulator**.


Blue Civic instrument-cluster home screen for the **2016 Honda Civic Display Audio** (Android 4.2.2, API 17, 800×480).

## Display modes
Use **Mode** on Home or **Settings → Display mode** to select Honda Civic, Porsche 918 Spyder or Race. The choice persists across launches. Race uses a black Home and HUD with electric blue details, a widebody Civic and angled RPM segments. Switching back restores the background you selected. All three styles use the same Civic OBD data, units and alert thresholds.

## Phone and vehicle connections
- Park before setup. Use **Phone** for Android Auto, Bluetooth Audio, pairing help and the dialer. Projection and Bluetooth music stay with Honda. Connect Android Auto by USB, or connect HandsFreeLink and select Bluetooth Audio on Honda Audio. Try the media buttons with a track playing. Honda firmware may keep controls or metadata private.
- **Choose factory shortcuts** lets you map each source to a launchable activity. Automatic selection requires an unambiguous matching system app. If the unit hides these functions, use the Honda menus.
- **Settings → Adapter access** pauses the direct reader for Torque. For a direct test, disconnect Torque, select the paired Bluetooth Classic SPP ELM327 under **OBD adapter**, choose Civic launcher for access and disable **OBD simulator**. BLE and Wi-Fi adapters are outside this transport.
- **OBD report** shows the latest sensor replies in metric units. Dashes indicate no valid reply. Adapter voltage alone cannot establish a vehicle connection. Boost uses manifold minus barometric pressure and economy is estimated. The report makes no vehicle changes. Do not clear trouble codes for this test.
- Parked test sequence: verify the simulator label, switch it off and confirm readings disappear, check the report, pause for Torque and check the report again. Verify the factory launcher remains accessible.

## Build
Open this folder in Android Studio, then **Build → Build APK(s)**, or run `./gradlew assembleRelease`.
Use GitHub Releases for signed upgrades. The Actions downloads are temporary debug builds.
The release APK is R8-shrunk and has no libraries besides the Kotlin stdlib.

## Install
Sideload the APK with your Honda hack or `adb install -r app-release.apk`, open **Civic** from the app list and keep the factory default during testing.

## What it does
- Home: clock/date with quick controls (Day/Night dimming toggle, Settings), now playing with prev/play/next, Maps card with Home/Work/Saved Places navigation, blue 2016 Civic sedan with live speed, RPM bar, warning alerts and a dedicated Drive HUD button, phone, app drawer, and an optional pinned favorites dock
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
