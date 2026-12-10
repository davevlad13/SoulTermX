# Devices, networks, and acting inside one

Ahmed, 12:18pm: the antenna card appeared in the app and he could not work out how to use it, he
cannot tell the phone's own card from the OTG antenna, everything is flat and shown from outside
with no per-item control. His goal in his own words: stop going round in circles. He also said the
app does not feel smart.

This is the design for that: three levels, one selection at a time, and every action running
against the thing he is inside rather than against everything.

## Why it feels flat today

- `RadioScreen` is one screen with one global list. `Radio.live` is a single list fed by whichever
  eye is present, so the phone's radio and the card write into the same place. Nothing on screen
  says whose list he is reading, and the only way to know the card is working is a chip at the top
  that says "محول USB".
- There is no selection. The buttons at the top act on the session as a whole: scan, watch, export.
  Nothing acts on one network.
- The screen holds its own state in composition (`busy`, `note`, `exportPath`), so leaving the tab
  resets it: the same mistake that lost his terminal session (see `term/TermSurface.kt`). There is
  no memory of where he was, so every visit starts at the top of a flat list.
- The mind sees the same flat shape: `radio_scan` and `radio_now` return everything it can see,
  with no way to ask about one thing.

That is the whole "not smart": no state, no scope, no drill-down.

## The model

Three nouns and one verb.

- **Device** — a radio the phone has: the internal Wi-Fi radio, Bluetooth, the USB card. A device is
  a thing with its own state and its own list.
- **Network** — an access point (or a BLE/other device) seen *by one device*. The same SSID seen by
  two radios is two rows, not one, because they are two different observations.
- **Pin** — the one thing he is currently inside: a device, optionally with one network inside it.
  Held in a single object, not in a screen.

Every action is evaluated against the pin. Nothing acts globally.

```kotlin
// radio/Target.kt (new)
sealed interface Dev {
    data object Internal : Dev                                  // wlan0, Android's radio
    data object Bluetooth : Dev                                 // the phone's BT adapter
    data class Usb(val key: String, val chipset: String, val iface: String) : Dev
    data object Cell : Dev                                      // the phone's cellular radio
}

object Target {
    var pin by mutableStateOf<Pin?>(null)          // null = the device list
    var level by mutableStateOf(Level.DEVICES)     // DEVICES | DEVICE | NET
    private val stack = ArrayDeque<Pin>()

    fun enter(d: Dev); fun enter(n: Obs); fun up(): Boolean
    fun env(): Array<String>        // ST_DEVICE, ST_IFACE, ST_BSSID, ST_CH, ST_SSID
    fun line(): String              // one Arabic line naming the pin, for the terminal strip
}
```

`Target` is an object for the same reason `Session` is: the tab is thrown away on every switch, so
state that must survive a switch cannot live in the screen. Android back calls `Target.up()`.

## The three levels

### 1. الأجهزة — the devices

One row per radio, each with its own name, its own state, and one line saying what it can see.

```
الأجهزة
┌───────────────────────────────────────────────┐
│ ▮ راديو الأندرويد        wlan0      شغال      │
│   شبكات ظاهرة بس · مسح كل ٣٠ ثانية            │
│   متصل بـ: BESHTAK_5G                         │
├───────────────────────────────────────────────┤
│ ▮ بلوتوث                 hci0       شغال      │
│   ٣ أجهزة حواليها · إعلانات بس                │
├───────────────────────────────────────────────┤
│ ▮ شريحة الموبايل          —         شغالة     │
│   خلايا حواليها · قراءة بس                    │
├───────────────────────────────────────────────┤
│ ▮ كارت USB  RT5370      wlan1     متصل        │
│   إطارات خام · بيسمع البروب · الإرسال مش مدعوم│
│   مشغل: MonitorLive · قناة مقفولة: —          │
└───────────────────────────────────────────────┘
```

The USB row is absent, not greyed, when no card is in: an empty list of one is not a device.

### 2. inside a device — الشبكات

Everything on this level belongs to that device and nothing else.

```
← كارت USB · RT5370
┌───────────────────────────────────────────────┐
│ بيسمع على القنوات ١–١٣ · يقف ٢٠٠ms على كل قناة│
│ [ اقفل على قناة ▾ ]  [ وقّف ]  [ صدّر WiGLE ] │
├───────────────────────────────────────────────┤
│ ١٤ شبكة · ٣٢ جهاز · ٤ مخفية                   │
│ • BESHTAK_5G        -48 dBm  ch 44   👥 ٦      │
│ • WE_7A2C           -61 dBm  ch 6    👥 ٢      │
│ • (مخفية)           -70 dBm  ch 11   👥 ٠      │
│ • (جهاز)  9c:..     -55 dBm           بروب: ٣  │
└───────────────────────────────────────────────┘
```

Internal radio's version of this level says what it cannot do, once, at the top: `شبكات ظاهرة بس —
مفيش أجهزة ولا شبكات مخفية من غير كارت`. Not a warning banner on every row: one line, at the level
where it matters.

### 3. inside a network — the network and what he can do to it

```
← BESHTAK_5G · كارت USB
┌───────────────────────────────────────────────┐
│ a4:2b:8c:..  ·  ch 44  ·  -48 dBm             │
│ أمان: WPA2  ·  أول مرة: ٣ ديسمبر  ·  آخر مرة: ٢ د│
│ شوهدت بـ: كارت USB · راديو الأندرويد          │
│ 👥 ٦ أجهزة متصلة (٥ أجهزة معروفة بالاسم)      │
├───────────────────────────────────────────────┤
│ [ افتح شل هنا ]      [ افتح ديبيان هنا ]      │
│ [ شغّل أمر… ]        [ انسخ ]                 │
│ [ اقفل على القناة ٤٤ واسمع ]                   │
│ [ راقب الشبكة دي ]                            │
├───────────────────────────────────────────────┤
│ مش متاح على الكارت ده: إرسال، حقن، فصل عميل.   │
│ RT5370 مش بترسل على المسار ده.                │
└───────────────────────────────────────────────┘
```

The unavailable line is the honest one, and it is per network, not a global disclaimer. It names
what he might expect to find and says why it is not there. It never blocks the actions that do work.

## What each device can actually do

This is the capability table the UI is built from. It is read from the code, not from the datasheet.

| Device | Sees | Can | Cannot (in this path) |
|---|---|---|---|
| راديو الأندرويد (`wlan0`) | visible APs, connected network, saved networks | scan (Android throttles to 30s), signal, channel, BSSID, connect, disconnect, forget, Wi-Fi on/off | hidden SSIDs, clients, probe requests, per-channel dwell, raw frames |
| بلوتوث (`hci0`) | LE advertisers with RSSI, bonded devices | scan, address, name, RSSI, stop | any Wi-Fi work, pairing automation |
| كارت USB (RT5370 → `wlan1`) | raw 802.11 frames: probes, hidden networks, clients, handshake material | monitor RX (`MonitorLive`/`MonitorCapture`), channel lock and dwell (`UsbBeast.setLock`/`setDwell`), PMKID capture (passive), per-channel listening | **transmit**: no injection, no deauth, no AP mode. The card does not transmit in this path |
| شريحة الموبايل | cells, signal | read (`CellScan`), stop | everything else: no connect, no scan on demand, no cells beyond what Android reports |

**Full control on the internal radio is real here, and this is why.** He asked for as much control
as the app can do, and connect/disconnect is available because the app pins `targetSdk = 28` on
purpose (it has to, for the mind to execute binaries from app storage). The legacy `WifiManager`
connect API is deprecated at API 29 and restricted for apps targeting Q and above, but a
target-28 app on Android 10 still has it: `addNetwork`, `enableNetwork`, `disconnect`, `forget`,
`setWifiEnabled`. So the internal device gets connect, disconnect, forget and a Wi-Fi switch, not a
read-only view. It still has to be proven on his phone: Android 10 can refuse an operation and the
UI must say it refused rather than pretend it worked. That check is one line of the build's proof
list.

One exception, added at his request: a single **اختبر الإرسال** button inside a network on the card
sends four deauth frames on that channel and reports which of three things happened (USB refused
the transfer, the card reported no TX status, or the card reported success or failure). It is a
probe, not a feature: nothing else depends on it, and the screen keeps saying the card does not
transmit until that probe comes back green.

The transmit row is a fact about the hardware, not a gate on the design: the design does not
depend on transmit anywhere. If a card that transmits ever works on this phone, it becomes one more
capability row and one more button.

## What a scoped action means

The pin is passed as environment, so the command, the shell and the mind all agree on what "here"
is.

```
ST_DEVICE=usb:148f:5370        ST_IFACE=wlan1
ST_BSSID=a4:2b:8c:11:22:33     ST_CH=44
ST_SSID=BESHTAK_5G             ST_SSID_HIDDEN=0
```

- **افتح شل هنا** — `Session.shell` to the device's side (Debian if he is in Debian, Android
  otherwise), `Session.start()` with the pin in `envFor()`, and the terminal strip shows
  `كارت USB · BESHTAK_5G` next to the pty chip, so he can see what the session is pinned to. Same
  session he already has, if it is already running: the pin is what changes, not the shell.
- **افتح ديبيان هنا** — same, inside proot. `debian.sh` inherits the environment through the exec,
  so the vars arrive inside the container without a new flag.
- **شغّل أمر** — a one-line input, prefilled per device with something useful (`iw dev wlan1 info`,
  `dumpsys wifi | head -40`). It goes through `Session.runMine`, so it behaves exactly like typing
  it: his own command, no tap card. If the mind picks it, the card shows, unchanged rule.
- **انسخ** — a compact block for the clipboard: device, chipset, interface, BSSID, channel, RSSI,
  security, first/last seen, client count, and the exact command that targets it. Copying is not
  running: no card.
- **اقفل على القناة واسمع** — `UsbBeast.setLock(ch)` plus a scoped listen, so the card stops
  hopping and stays on that network's channel. USB only, because the internal radio cannot dwell.
- **راقب الشبكة دي** — `RadioMemory.watch(ssid)` already exists; scoped watch means the alert names
  the device that saw it.

### Which actions exist on which device

| Action | راديو الأندرويد | بلوتوث | كارت USB | شريحة الموبايل |
|---|---|---|---|---|
| افتح شل هنا | ✓ | ✓ | ✓ | ✓ |
| افتح ديبيان هنا | ✓ | ✓ | ✓ | ✓ |
| شغّل أمر | ✓ | ✓ | ✓ | ✓ |
| انسخ | ✓ | ✓ | ✓ | ✓ |
| اقفل على القناة واسمع | — (no dwell) | — | ✓ | — |
| وصّل / افصل الشبكة | ✓ | — | — | — |
| راقب الشبكة دي | ✓ | ✓ | ✓ | ✓ |
| إرسال / حقن / فصل عميل | — | — | — (card does not transmit) | — |

The shell and Debian actions are available everywhere because they are not radio operations: they
open a terminal pinned to what he selected. On the cellular and Bluetooth devices the pin is just
the device (no BSSID), and the shell still opens with `ST_DEVICE` set.

## What the mind gets

- `Target.line()` is injected into the user turn the same way `Session.inject` is: one line, before
  the question, saying what he is inside. No prompt change, so the pinned prompt and its hash test
  are untouched.
- `radio_scan` and `radio_now` take an optional target. With one, they scan that device and return
  only its list; without one, they behave as they do today. The `summary` always names the target,
  so a stale answer is visible as a stale answer.
- The mind can act on the pin (`shell_run`, `debian_run` with the pin's env) but it cannot change
  the pin: moving him to another screen is his tap, not the mind's.

## Build plan

Five steps, each one shippable on its own, in this order. None of them needs transmit, root, a new
permission, or a new dependency.

1. **`Target` + the three levels + per-device lists.** New `radio/Target.kt`; `Radio.scanDevice`
   keeps results per device instead of one `live` list; `ui/RadioScreen.kt` becomes the three levels
   (the three screens live in that one file, as `DevicesLevel`, `DeviceLevel`, `NetLevel`). Proves on
   his phone: he can tell the card from the phone's radio, get inside one, and come back to where he
   was.
2. **Network detail.** BSSID, channel, RSSI history, security if known, clients (card only),
   first/last seen, which devices have seen it. Reads `RadioMemory`, writes nothing. Proves: a
   network is a place he can stand in, not a row.
3. **Scoped actions.** Pin into `Session.envFor()`, the pin line in the terminal strip, the run box,
   the copy block. Proves: `ST_BSSID` is really in the shell he opened from that network.
4. **Channel lock and scoped listen on the card.** `UsbBeast.setLock` wired to the network's channel,
   scoped export. Proves: the card stays on one channel and the counts change accordingly.
5. **Mind scoping.** Target in the user turn, target parameter on the radio tools. Proves: asking
   about "the network I'm in" gets that network, not a global list.

Steps 1 to 3 have no hardware dependency at all: they work with the internal radio alone, and the
USB rows appear when the card is in.

## Settled by him (12:22pm)

- **The cellular radio is a fourth device.** "بالنسبة لتبقى حاجة رابعة معاهم ماشي." It is in the
  device list, with `CellScan` behind it and the read-only row in the capability table.
- **The internal radio gets full control, not read-only.** "بالنسبة للراديو لا يبقى فول كنترول اللي
  نقدر نعمله يعني." Connect, disconnect, forget, Wi-Fi on/off, through the legacy `WifiManager`
  path that `targetSdk = 28` keeps open on Android 10. Proven on his phone, not assumed: Android
  can refuse, and the screen says it refused.

## Still open

- **"راقب الشبكة دي":** two buttons proposed, one that alerts him when the network appears again
  and one that keeps capturing on it until he stops it. He is answering that now. The design carries
  both; which ships is his word, and neither changes the rest of it.
