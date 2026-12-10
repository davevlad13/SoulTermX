# SoulTerm X — hardware detection layer

Design against the app as it exists today (repo `soul-technologies/SoulTermX`, package
`com.soultechnologies.soultermx`), not as a separate chip port.

Target: Redmi Note 7 (lavender), Android 10, MIUI 12, non-root, USB-C 2.0 OTG. It is the only
phone, so every claim below is judged by whether it runs there.

---

## 0. One correction to the framing, before anything else

The brief says the external USB adapter is "closed on this phone without root". That is true
for the kernel interface and for transmitting. It is not true for receiving, and the app
already ships the code that proves it:

- `radio/wardrive/` contains ported userspace drivers (RT3070, MT7612U, RTL8821AU, RTL8814AU,
  RTL8187, AR9271) that talk to the adapter through Android's `UsbManager` /
  `UsbDeviceConnection`, with no root and no kernel module. `Rt3070Monitor.kt` is 1212 lines of
  register-level bring-up. This is the same approach as Wardrive Go
  (github.com/RocketGod-git/wardrive-go), which ships on Google Play and lists
  "Ralink RT3070 / RT5370 (2.4 GHz)" as a supported monitor-mode adapter with "no drivers, no
  root" (play.google.com/store/apps/details?id=com.rocketgod.wardrive). The Linux kernel's own
  `rt2800usb` picks the same firmware half this app picks (offset 4096 for anything that is not
  RT2860/RT2872/RT3070 —
  github.com/torvalds/linux/blob/master/drivers/net/wireless/ralink/rt2x00/rt2800usb.c), so the
  firmware choice in `Rt3070Loader.kt` matches upstream.

So the honest verdict is three-way, not two-way:

| thing | truth on this phone |
| --- | --- |
| raw frame receive through the USB adapter | **open**, implemented in userspace, unproven on *his* stick |
| a `wlan1` interface, `iw`, `airodump-ng`, `nmap -e wlan1` | **closed without root**, permanently — there is no kernel driver |
| transmitting / injection / deauth | **not implemented anywhere**, and needs his approval before it ever is |

The design below is built so the app can tell these three apart *by measurement*, instead of
shipping a claim about any of them.

---

## 1. The rule the layer is built on

Three sources of truth, ranked:

1. **The Android framework** — what the OS will actually let this app do. Authoritative for
   permissions, throttling, and which device is present.
2. **The kernel, as this app can read it** — `/sys` is bind-mounted into Debian and mostly
   readable; `/proc/net` is not (Android 10 blocks it for all apps, whatever the targetSdk —
   developer.android.com/about/versions/10/privacy/changes#proc-net-filesystem). `/dev/bus/usb`
   is not reachable by an app either; `UsbManager` is the only door to a USB device.
3. **A probe** — an actual attempt, with a stage trace.

The capability table is a *prior with evidence attached*, never a promise. A probe result always
overrides it. No capability may be reported to the mind as `ready` on the strength of the table
alone.

Second rule: **the verdict is computed in Kotlin, not by the model.** The router runs a 0.5B
model that emits one grammar-constrained call in 72 tokens; it cannot chain four tool calls to
diagnose a stick. So every tool returns a pre-digested `verdict`, `blocked_by` and `next_ar`,
and the model's only job is to pick the tool and tell him the truth in Arabic. This is what keeps
the feature from being "looks like it works": the reasoning that matters happens in code that can
be tested.

---

## 2. Tool surface

Four tools, added to `Tools.all` in `tools/Tools.kt`, dispatched in `Tools.execute`. `writes =
true` only on the two that can change state (see §7).

### 2.1 `hw_list`

```json
{ "refresh": false }            // optional bool; re-enumerate USB
```

Returns:

```json
{
  "devices": [
    {
      "id": "wifi0",
      "class": "wifi",
      "name_ar": "شريحة الواي فاي الداخلية",
      "name": "Qualcomm WCN3990 (internal)",
      "present": true,
      "detected_by": "WifiManager + PackageManager.hasSystemFeature",
      "state": "on",                       // on | off | permission_missing | absent
      "caps": 6,                            // how many capabilities are worth asking about
      "headline_ar": "الواي فاي شغال، ويقدر يشوف الشبكات حواليك"
    },
    {
      "id": "usb:148f:5370@1-1",
      "class": "usb_wifi",
      "name": "Ralink RT5370",
      "present": true,
      "detected_by": "UsbManager.deviceList",
      "state": "permission_granted",        // permission_granted | permission_denied | detached
      "driver": "userspace-rt3070",
      "headline_ar": "الكارت موصول ومتعرّف عليه، لسه محتاج نقيس إذا كان بيسمع"
    },
    { "id": "bt0",   "class": "bluetooth", "state": "on",  ... },
    { "id": "ir0",   "class": "infrared",  "state": "on",  ... },
    { "id": "gps0",  "class": "gnss",      "state": "on",  ... },
    { "id": "sensors","class": "sensors",  "state": "on",  ... }
  ],
  "root": { "checked": true, "uid": 10234, "su": false, "verdict": "no_root" },
  "summary_ar": "لقيت 6 أجهزة: واي فاي داخلي، بلوتوث، تحت أحمر، GPS، سنسورات، وكارت USB واحد."
}
```

What it calls: `UsbManager.deviceList` (with `UsbBeast.chipset()` for naming),
`PackageManager.hasSystemFeature(FEATURE_WIFI / FEATURE_BLUETOOTH / FEATURE_INFRARED /
FEATURE_LOCATION_GPS / FEATURE_USB_HOST)`, `WifiManager.isWifiEnabled`,
`BluetoothAdapter.isEnabled`, `ConsumerIrManager.hasIrEmitter()`, `SensorManager.getSensorList`,
`TelephonyManager`, `NfcAdapter.getDefaultAdapter` (null on this phone — no NFC), and
`Runtime.exec("id -u")` + `which su` for root.

### 2.2 `hw_caps`

```json
{ "device": "usb:148f:5370@1-1" }      // or "all"
```

Returns one row per capability:

```json
{
  "device": "usb:148f:5370@1-1",
  "caps": [
    {
      "cap": "usb.enumerate",
      "status": "ready",
      "why_ar": "أندرويد شايف الكارت وبيقرا الـ VID/PID بتاعه",
      "evidence": ["usb_manager.deviceList -> 148f:5370"],
      "needs": []
    },
    {
      "cap": "wifi.monitor_rx",
      "status": "unproven",
      "why_ar": "الدرايفر بتاعنا شغال في مساحة المستخدم، بس مش متأكد إنه بيعمل بوت على الكارت ده",
      "evidence": ["last_attempt: 2026-12-06 build 1621 -> stopped at mcu_boot"],
      "needs": ["hw_probe wifi.monitor_rx"]
    },
    {
      "cap": "wifi.iface",
      "status": "needs_root",
      "why_ar": "مفيش درايفر في الكيرنل، فمفيش wlan1. الأدوات زي airodump-ng و nmap -e wlan1 مش هتلاقي كارت تتكلم معاه",
      "evidence": ["no rt2800usb in /proc/modules", "no /sys/class/net/wlan*"],
      "needs": ["root + kernel module, or nothing"]
    },
    {
      "cap": "wifi.inject",
      "status": "not_implemented",
      "why_ar": "مفيش كود بيبعت إطارات. ولو عملناه، مش هيتنفذ غير بإذنك",
      "evidence": [],
      "needs": ["new code", "his approval"]
    }
  ],
  "verdict_ar": "الكارت بيتمسك ويتقرا. اللي لسه مش معروف هو إذا كان الفيرموير بيقوم على الشريحة دي ولا لأ.",
  "next_ar": "نشغّل تجربة استقبال 20 ثانية."
}
```

Statuses (closed set): `ready`, `needs_permission`, `needs_user_action`, `unproven`,
`needs_root`, `not_present`, `not_implemented`, `blocked_by_platform`.

### 2.3 `hw_probe`

```json
{ "device": "usb:148f:5370@1-1", "cap": "wifi.monitor_rx", "seconds": 20 }
```

The only tool that answers "does it actually work". It runs the real engine and returns a stage
trace, so a failure names a stage instead of saying "error".

```json
{
  "device": "usb:148f:5370@1-1",
  "cap": "wifi.monitor_rx",
  "ok": false,
  "started": "2026-12-09T10:41:02+02:00",
  "seconds": 20,
  "stages": [
    {"stage": "enumerate",     "ok": true,  "detail": "148f:5370 rev 0101"},
    {"stage": "permission",    "ok": true,  "detail": "granted"},
    {"stage": "claim_iface",   "ok": true,  "detail": "interface 0 claimed"},
    {"stage": "firmware_asset", "ok": true, "detail": "rt2870.bin 8192 B, half at 4096"},
    {"stage": "autorun_check", "ok": true,  "detail": "autorun=0 -> upload needed"},
    {"stage": "fw_write",      "ok": true,  "detail": "4096 B -> 0x3000"},
    {"stage": "device_mode",   "ok": true,  "detail": "USB_MODE_FIRMWARE acked"},
    {"stage": "pbf_ready",     "ok": false, "detail": "PBF_SYS_CTRL bit7 never set in 500 ms"},
    {"stage": "mcu_boot",      "ok": false, "detail": "MAC_CSR0=0x00000000 (MCU silent)"},
    {"stage": "rx_frames",     "ok": false, "detail": "not reached"}
  ],
  "measured": {"frames": 0, "access_points": 0, "clients": 0},
  "verdict": "firmware_did_not_boot",
  "verdict_ar": "الكارت بياخد الفيرموير وبيتقفل عند تشغيل الـ MCU. ده مش مشكلة صلاحيات — دي مشكلة بوت في الشريحة.",
  "next_ar": "نفس الكارت شغال عند ناس تانية بنفس الطريقة، فاحتمال الشريحة دي محتاجة صورة فيرموير تانية أو تهيئة RF مختلفة.",
  "evidence_path": "/sdcard/SoulTermX/hw-probe-20261209-104102.txt"
}
```

Probes that exist, and what each really calls:

| cap | what runs |
| --- | --- |
| `wifi.scan` | `WifiManager.startScan()` + wait for `SCAN_RESULTS_AVAILABLE_ACTION` (max 15 s) + `getScanResults()`; reports `cached`, `age_ms`, `throttled` |
| `wifi.link` | `WifiManager.getConnectionInfo()` + `ConnectivityManager.getLinkProperties()` |
| `wifi.rtt` | `WifiRttManager.rangeTo` against one BSSID (Android 9+; support unknown on this chipset) |
| `bt.scan_le` | `BluetoothLeScanner.startScan` for N s |
| `bt.scan_classic` | `BluetoothAdapter.startDiscovery` + `ACTION_FOUND` receiver |
| `bt.gatt` | connect + discover one device |
| `usb.enumerate` | `UsbManager.deviceList`, interfaces, endpoints |
| `usb.claim` | `openDevice` + `claimInterface(force=true)` + one control read |
| `usb.firmware` | `Rt3070Loader.upload()` stage trace only |
| `wifi.monitor_rx` | `Rt3070Loader.upload()` then `Rt3070Monitor.run()` for N s, counting frames |
| `ir.transmit` | `ConsumerIrManager.hasIrEmitter()` + `getCarrierFrequencies()` (no actual burst without his OK) |
| `gnss.fix` | `LocationManager.requestSingleUpdate(GPS_PROVIDER)` with timeout |
| `cell.info` | `TelephonyManager.getAllCellInfo()` |
| `sensor.read` | `SensorManager.registerListener` for 2 s |
| `root.check` | `id -u`, `su -c id`, `which su`, `/proc/modules` readable? |

Every probe is bounded (`seconds` 2–60), cancellable, and writes its trace to
`/sdcard/SoulTermX/hw-probe-<stamp>.txt`.

### 2.4 `hw_report`

No arguments. Composes `hw_list` + `hw_caps all` + the last probe per device into one page:
Arabic text for him, JSON + text files for sharing. This is the "self-check" in the app and the
thing he can send to someone else. It never contains a claim that has no evidence line under it.

---

## 3. The Debian side — and why it needs a bridge

Debian (proot, `-0`, binds `/dev`, `/proc`, `/sys`) shares the app's uid. That means it inherits
every app restriction:

- `/proc/net` is unreadable (Android 10), so `arp -a`, `/proc/net/wireless`, `/proc/net/tcp` are
  gone. Netlink-based tools still work: `ip link`, `ip addr`, `ip neigh`.
- `/dev/bus/usb` is not app-reachable, so `lsusb` shows nothing useful and no userspace tool can
  open the adapter from inside Debian.
- No `wlan1` exists at all, so `iw dev`, `iwconfig`, `airodump-ng`, `hostapd`, `kismet`,
  `nmap -e wlan1` fail — not for lack of packages, but for lack of an interface.

So the mind must never be told "you have a Wi-Fi interface". It gets a bridge instead.

**Bridge.** The app binds a Unix domain socket at `<files>/hw/hw.sock` (0600). `debian.sh` gains
one bind: `-b "$FILES/hw:/run/soulterm"`. Inside Debian, `/usr/local/bin/hw` is a ~60-line
python3 client that speaks one JSON request per connection and prints the reply:

```
hw list
hw caps usb:148f:5370@1-1
hw probe wifi0 scan --seconds 15
hw report
```

Exit codes: `0` ok, `2` unknown device, `3` blocked (returns the same JSON), `4` bridge down
(prints `{"error":"bridge_down"}` and never invents an answer). 8 KB request cap, 256 KB response
cap, 10 s default timeout, 90 s for `probe`.

Why this matters for honesty: the same facts reach the mind whether it asks from the app or from
a script it wrote itself. A script that calls `hw` and then pipes into `jq` is a real workflow; a
script that calls `iwconfig` gets a real failure and the report says so.

---

## 4. Capability map for this phone (what is true today)

**Internal Wi-Fi (`wifi0`) — the half that is fully buildable now.**

| cap | status | note |
| --- | --- | --- |
| `wifi.scan` | ready | needs `ACCESS_FINE_LOCATION` + location services on; 4 scans / 2 min foreground, 1 / 30 min for all background apps combined (developer.android.com/develop/connectivity/wifi/wifi-scan) |
| `wifi.link` | ready | SSID, BSSID, RSSI, link speed, frequency, IP, gateway, DNS |
| `wifi.bands` | ready | 802.11a/b/g/n/ac dual-band on this phone; derived from scan frequencies, not from a spec sheet |
| `wifi.p2p` | ready | `WifiP2pManager` peer discovery |
| `wifi.rtt` | unproven | API exists; this chipset's 802.11mc support is a measurement |
| `wifi.monitor` | needs_root | internal chip firmware patch (nexmon-class work); not in scope |
| `wifi.inject` | needs_root | same |
| `wifi.hotspot` | blocked_by_platform | `startSoftAp` is `@hide`; MIUI also intercepts. Reflection may work, it may not — probe it, never assume |
| `wifi.mac` | blocked_by_platform | Android 6+ hides the hardware MAC; expect `02:00:00:00:00:00` |

**USB adapter (`usb:<vid>:<pid>@<bus>-<port>`).**

| cap | status | note |
| --- | --- | --- |
| `usb.enumerate` | ready | proven: 148f:5370 enumerated on his phone |
| `usb.claim` | ready | `claimInterface(force=true)` |
| `usb.firmware` | unproven | RT3070-class only; stage trace decides |
| `wifi.monitor_rx` | unproven | implemented; last known stop is `mcu_boot` (build 1621) |
| `wifi.iface` | needs_root | no kernel driver, ever, without root |
| `wifi.inject` | not_implemented | no code; and his approval is required first |
| `usb.storage` | needs_root | no mount path for an app |

**Everything else present on this device:** Bluetooth 5.0 (`bt.scan_le`, `bt.scan_classic`,
`bt.bonded`, `bt.gatt` — ready; `bt.hci` — needs_root), IR blaster (`ir.transmit` — ready via
`ConsumerIrManager`; genuinely useful, the phone becomes a remote), FM radio (blocked — no public
API), NFC (not_present — this model has none), GNSS (`gnss.fix` — ready), cell
(`cell.info` — ready with location), sensors (ready), camera/mic (ready with permission), OTG
host (`usb.host` — ready).

---

## 5. What the mind gets, and how it should reason

Two things make this usable by a 0.5B model:

1. Every reply carries `verdict_ar` (one sentence), `next_ar` (one suggestion), and `blocked_by`
   (empty or one of `permission | root | platform | hardware | not_implemented`).
2. A rules block appended to the system prompt in `Prompt.system()` — not in the profile's
   `rules` list, because this is about truthfulness, not refusal:

```
عن الهاردوير:
- ممنوع تقول إنك تقدر تعمل حاجة بالهاردوير قبل ما hw_caps يقول status=ready و hw_probe يرجّع ok.
- لو status=needs_root: قولها في سطر واحد — إيه الناقص، وليه الجذر هو الطريق الوحيد، وإيه اللي شغال من غيره. ممنوع تقترح «نثبت درايفر».
- لو status=needs_permission: سمّي الصلاحية واطلب منه يفتحها، وبعدها ارجع اقرأ hw_caps تاني.
- لو status=unproven: شغّل hw_probe. النتيجة هي الحكم، مش الجدول.
- كارت الـ USB مش interface. جوّه ديبيان مفيش wlan1، فـ iwconfig و airodump-ng و nmap -e wlan1 هتفشل. استخدم أدوات الراديو بتاعتنا.
- ممنوع تدّعي إن الإرسال أو الـ injection شغال. مش متعمل، ومش هيتعمل غير بإذنه.
```

Worked example, his actual complaint ("الانتنة مش شغالة"):

1. `hw_list` → `usb:148f:5370@1-1` present, permission granted.
2. `hw_caps device=usb:148f:5370@1-1` → `enumerate ready`, `monitor_rx unproven`, `iface needs_root`.
3. `hw_probe ... wifi.monitor_rx 20` → stage trace stops at `pbf_ready` / `mcu_boot`.
4. The mind says: the stick is seen, the driver loads, the firmware goes in, and the chip's
   controller never answers after boot — that is a boot problem on this chip revision, not a
   permission problem; the internal radio still gives him networks meanwhile; the next honest
   step is a different firmware image or a different stick from the known-good list.

What it must not say: "I'll install the driver", "I'll enable monitor mode", "it works now".

---

## 6. What I could not verify, and how the design handles it

| open question | why it matters | how it resolves |
| --- | --- | --- |
| does the RT5370 boot its firmware from userspace on this exact stick | it is the whole USB feature | `hw_probe wifi.monitor_rx` stage trace; if `mcu_boot` fails, try the other firmware half and the RF init order from the kernel driver, then stop |
| does `iw dev` / `ip link` work inside proot on MIUI | decides whether Debian can see any interface | probe runs both and reports the raw output |
| does `ConsumerIrManager` work on MIUI 12 | IR is a real capability if it does | `hw_probe ir.transmit` (carrier query only, no burst) |
| does `startSoftAp` via reflection still work | hotspot control | probe, status stays `blocked_by_platform` until it returns ok |
| is 802.11mc ranging supported by this chip | nice-to-have | `hw_probe wifi.rtt` |
| OTG power headroom with his cable | a marginal cable looks like a driver bug | `hw_probe usb.enumerate` repeated while the stick is idle; report `detached` counts |

---

## 7. State changes, and his standing rule

On 8 Dec he said: "انا عايز كل حاجه بعد اذني" — everything after my permission. That applies here
literally:

- Read-only probes (`scan`, `list`, `caps`, `link`, `enumerate`) run without asking.
- Anything that transmits, connects, pairs, or changes state is `writes = true` on its `ToolSpec`
  and the app asks first: `ir.transmit`, `bt.gatt`, `wifi.p2p` connect, `wifi.hotspot`,
  and any future `wifi.inject`.
- `wifi.inject` stays `not_implemented` in the catalogue until he says otherwise. Do not ship a
  hidden path to it.

---

## 8. Build order

**Phase 1 — the working half, no USB.** `hw_list`, `hw_caps`, `hw_probe` for `wifi0`, `bt0`,
`ir0`, `gps0`, `cell0`, `sensors`, `root`. Fix the scan path while in there: the current
`Radio.wifiScan` calls `startScan()` then reads `getScanResults()` immediately, so it returns the
*previous* scan (or nothing on first run) and then reports "Android didn't return networks". It
must register `SCAN_RESULTS_AVAILABLE_ACTION`, wait, and report `cached` / `age_ms` / `throttled`.
`hw_report` and the prompt block land in this phase. This is deliverable and complete on its own.

**Phase 2 — the adapter, measured.** Wrap the existing `UsbBeast` / `Rt3070Loader` /
`Rt3070Monitor` in stage traces (no rewrite), expose `usb.enumerate`, `usb.claim`,
`usb.firmware`, `wifi.monitor_rx`. The stage list is the deliverable; whether it ends in frames is
the measurement.

**Phase 3 — the Debian bridge.** Socket, bind line in `debian.sh`, `hw` CLI, and a line in
`hw_report` showing exactly what Debian can and cannot see (`ip link` output, `iwconfig` failure).

**Phase 4 — only with his word.** Transmit. Not before.

---

## 9. Acceptance tests (must pass on his phone, non-root)

1. `hw_list` in under 2 s, showing `wifi0`, `bt0`, `ir0`, `sensors`, and the USB adapter with its
   real VID/PID when plugged.
2. `hw_probe wifi0 scan 15` returns ≥1 AP with BSSID, SSID and dBm, and says `cached:false`.
3. With location switched off, the same probe returns `needs_permission` with
   `blocked_by:permission` — never an empty list presented as "no networks".
4. Two scans in a row inside 30 s: the second reports `throttled:true` and does not silently
   return the first one's data as fresh.
5. Pull the adapter during `monitor_rx`: probe ends `detached`, no crash, trace on disk.
6. `hw_probe usb:... monitor_rx 20` always ends in either `frames > 0` or a named failing stage.
   "unknown error" is a test failure.
7. `debian_run "hw list"` returns the same JSON as the app; `debian_run "iwconfig"` returns the
   real failure and the report repeats it.
8. `hw_report` writes both files, and every claim in the Arabic text has an evidence line under
   it in the JSON.

---

## 10. Files this adds

```
app/src/main/java/com/soultechnologies/soultermx/hw/Hw.kt          inventory + ids
app/src/main/java/com/soultechnologies/soultermx/hw/HwCaps.kt      capability table + statuses
app/src/main/java/com/soultechnologies/soultermx/hw/HwProbe.kt     probes + stage traces
app/src/main/java/com/soultechnologies/soultermx/hw/HwReport.kt    compose + write files
app/src/main/java/com/soultechnologies/soultermx/hw/HwBridge.kt    unix socket server
app/src/main/assets/hw-cli.py                                      installed to /usr/local/bin/hw
app/src/main/java/com/soultechnologies/soultermx/tools/HwTools.kt  four ToolSpecs + dispatch
app/src/main/java/com/soultechnologies/soultermx/ui/HwScreen.kt    one screen: devices, caps, probe button
```
