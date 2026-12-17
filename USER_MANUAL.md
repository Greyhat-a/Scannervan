# SCANNER VAN: User Manual

## What the app does
SCANNER VAN listens for nearby **Bluetooth LE advertisements** and **Wi-Fi access points** using your device's own radios, and shows them as a live radar, a list, a "find this one" tool and a recorded inspection (sweep). Everything is stored on the device. Nothing is sent anywhere. It works offline.

## What it cannot do (please read)
- It cannot see anything that is not Bluetooth LE or Wi-Fi (no cellular, sub-GHz, wired or most analogue transmitters).
- Distance is an **estimate from signal strength**. Walls, people and antennas change it a lot. Only Wi-Fi access points that support RTT can be genuinely measured, and only on hardware that supports it.
- Android gives **no direction** for Bluetooth or Wi-Fi signals. Radar marker angles are arbitrary.
- Bluetooth addresses rotate, so one device can appear as several entries.
- A signal being present is **not** evidence of surveillance or wrongdoing. The app never labels anything "suspicious".

## First start
1. Open the app. It asks for **Bluetooth** and **Location** permission. Location is required by Android for Wi-Fi results; the app does not read, store or send your location.
2. Make sure Bluetooth, Wi-Fi and Location switches are on in system settings (Settings tab shows their status).
3. Scanning starts automatically. If not, tap **Start scanning** on Radar.

## The five tabs
**Radar**: rings show estimated distance bands (about 1, 3, 10, 30 m, 40 m+). Circles = Bluetooth, squares = Wi-Fi, hollow = low confidence. Tap a marker for details. The panel shows scan status per radio, signal count and time of last scan data. Pause/Resume/Stop are here.

**Detections**: all observed signals. Search by name, address or class; filter Bluetooth/Wi-Fi; sort by strongest, nearest, recent or name. Tap a row for details: estimated distance range, confidence, stability, signal chart, channel, security, manufacturer ID and so on. "Clear list" empties the live list.

**Find**: open a signal's details and tap **FIND this signal**, or pick one on the Find tab. Find watches only that signal and builds a baseline from its first readings. It shows the trend (stronger, weaker, steady, fluctuating, lost), a 60-second graph, and gives beeps (faster when stronger), spoken updates and optional vibration. **Reset baseline** starts a new reference. For Wi-Fi access points that support RTT it also shows a genuinely measured distance, labelled separately.
- *Movement-assisted homing*: stand still, hold the tablet flat, tap **Mark position**, walk a few steps, stop, mark again. After several clear, consistent comparisons it may suggest a direction as a hint. Otherwise it says "inconclusive".
- *Test beacon*: makes this tablet advertise a test signal so you can practise with a second device.

**Sweep**: a recorded inspection of an area.
1. Type a name, optionally choose an earlier session as the **baseline**, tap **Start inspection**.
2. Walk the area. Set your **approximate position** as you go; new observations are labelled with it.
3. Each signal gets first/last seen times, sightings, strongest reading and position. Tap **Mark** to flag a signal for physical inspection. Add notes.
4. **Stop and save**. Compare with a baseline to see "New since baseline" and "In baseline but not seen" (Bluetooth rotation can cause false "new" entries).
5. **Save report** (text file) or **Share**. Past sessions can be reopened or deleted.

**Settings**: permissions and system state; theme; Bluetooth scan mode; Wi-Fi scan interval; how long signals are kept; background scanning (shows a notification); Find alerts; smoothing; **distance calibration**; stored-data retention and clear-all; hardware capabilities of this device; limitations.

## Calibrating distance
Place a signal at a distance you measured, keep the device still, wait for at least 8 readings, pick it in Settings > Distance calibration, enter the distance and tap Calibrate. This improves estimates for similar signals in similar surroundings. You can also set values manually, save profiles and reset to defaults.

## Tips
- Bluetooth updates fast. Wi-Fi refreshes only every ~30 s because Android limits Wi-Fi scanning.
- For Find, use Bluetooth signals and walk slowly. Watch the trend, not single readings.
- If scanning shows "Permission needed" or "Turned off", the status panel has an Open settings button.
- Data: Settings > Stored data lets you keep 7/30/90 days or forever, or clear everything.
