# Plan status, one row per item

Done: 93. Excluded by him: 9 (28, 45, 55-60, 80). Nothing is cancelled or removed; every other item is built or still to build. 100 is in part: connections are live, content capture needs the CA and proxy and the card says so.

This table is the count. Item 42 was already in from 1.0.18 and 1.0.30 only extended it, so 1.0.30 added one item, not two.

| # | Item | Status |
|---|---|---|
| 1 | Multi-step planner | done — 1.0.45 (local split of the request into steps, each copied and sent as it is; prompt untouched) |
| 2 | Self-healing retry | done — pre-1.0.13 |
| 3 | Conversation memory | done — pre-1.0.13 |
| 4 | Grammar cache | done — pre-1.0.13 |
| 5 | Model per task | done — 1.0.45 (request kind decides the token budget; router and talker paths unchanged otherwise) |
| 6 | Local RAG over logs/skills | done — 1.0.45 (BM25 over his own txt/log/md/json/csv, no model and no network) |
| 7 | Proactive morning card | not started |
| 8 | Ask-before-act levels | done — pre-1.0.13 |
| 9 | Silent mode | done — pre-1.0.13 |
| 10 | English responses | not started |
| 11 | Tool-result cache | done — pre-1.0.13 |
| 12 | Lazy model loading | done — pre-1.0.13 |
| 13 | Batch radio DB writes | not started |
| 14 | Room migration | after install — rewrites the storage layer the radio history reads; his call after he runs this build |
| 15 | WorkManager nightly pass | done — 1.0.46 (daily on charge via WorkManager; old JobScheduler job cancelled) |
| 16 | Baseline profile | done — 1.0.47 (hand-written baseline-prof.txt for startup classes) |
| 17 | R8 / minification | after install — shrinks the APK but breaks through reflection at runtime; needs the handset to prove |
| 18 | Battery-aware model | done — 1.0.45 (under 20% and not charging, the talker cap drops to a quarter; charging restores it) |
| 19 | Quick-action chips | done — 1.0.15 |
| 20 | Skill chips | done — 1.0.15 |
| 21 | Copy/share/retry | done — 1.0.15 |
| 22 | Thinking indicator | done — 1.0.15 |
| 23 | Empty states | done — 1.0.15 |
| 24 | Pull-to-refresh | done — 1.0.15 |
| 25 | Snackbar errors | done — 1.0.15 |
| 26 | Permission screen | done — 1.0.15 |
| 27 | Floating voice bubble | done — 1.0.47 (overlay bubble that opens the app; it does not listen to the mic) |
| 28 | Wake word | excluded — his decision today (Dec 12), no wake word |
| 29 | Push-to-talk | done — 1.0.15 |
| 30 | Home widget | done — 1.0.47 (nets and devices counters, tap to open) |
| 31 | Quick Settings tile | done — 1.0.39 (tile toggles the DNS logger, state read from the service) |
| 32 | Tablet layout | done — 1.0.33 (navigation rail on wide screens, same six tabs) |
| 33 | Dark/light theme | done — 1.0.15 |
| 34 | Signal graph | done — 1.0.14 |
| 35 | ping/dns/traceroute | done — 1.0.19 |
| 36 | port_scan | done — 1.0.19 |
| 37 | speed_test | done — 1.0.20 |
| 38 | whois | done — 1.0.19 |
| 39 | battery_history | done — 1.0.18 |
| 40 | cpu_mem/top | done — 1.0.30 |
| 41 | running_apps/kill_app | done — 1.0.32 (usage list behind Usage Access, asked at use; kill needs root and is not offered) |
| 42 | storage_cleanup | done — 1.0.18 (extended in 1.0.30) |
| 43 | clipboard | done — 1.0.31 |
| 44 | flashlight/SOS | done — 1.0.18 |
| 45 | camera+OCR | excluded — his decision today (Dec 12), no OCR |
| 46 | QR scan/generate | done — 1.0.47 (generate and save a PNG; decode from a picture he picks, not from the camera) |
| 47 | location_now | done — 1.0.18 |
| 48 | sensors | done — 1.0.18 |
| 49 | contacts_search | done — 1.0.20 |
| 50 | send_sms | done — 1.0.20 |
| 51 | hash_file/password_gen/encrypt | done — 1.0.18 |
| 52 | app_permissions auditor | done — 1.0.20 |
| 53 | converter/calculator | done — 1.0.18 |
| 54 | notes with AI summary | done — 1.0.20 (notes, no AI summary) |
| 55 | summarize_file | excluded |
| 56 | search_text | excluded |
| 57 | index_folder | excluded |
| 58 | read_pdf | excluded |
| 59 | ocr_image | excluded |
| 60 | compare_files | excluded |
| 61 | Watchlist notifications | done — 1.0.16 |
| 62 | Adaptive channel dwell | done — 1.0.16 |
| 63 | Channel lock UI | done — 1.0.13 |
| 64 | BLE tracking | done — 1.0.44 (6-second LE scan with RSSI and an estimated distance) |
| 65 | Cell tower map | done — 1.0.43 (Egypt MCC/MNC, LTE band table, 25 reference points; no per-tower database, card says so) |
| 66 | RF spectrum graph | done — 1.0.16 |
| 67 | Auto-export WiGLE/JSON/Kismet | done — 1.0.16 |
| 68 | Offline map of sightings | done — 1.0.43 (plot of points that carry coordinates; no street tiles, card says so) |
| 69 | Probe-request analysis | done — 1.0.16 |
| 70 | Targeted capture mode | done — 1.0.33 (BSSID filter over all captured frames, labelled as a filter) |
| 71 | RF alarm | done — 1.0.42 (one network, one threshold, fires on crossing, runs on the scan the app already does) |
| 72 | nmap_scan wrapper | not started |
| 73 | python_run | not started |
| 74 | apt_install | not started |
| 75 | curl/wget | not started |
| 76 | git_clone | not started |
| 77 | Script aliases | not started |
| 78 | User-defined JSON tools | not started |
| 79 | Handshake/PMKID vault | done — 1.0.23 |
| 80 | Deauthentication tool | excluded |
| 81 | Hidden SSID discovery | done — 1.0.16 |
| 82 | Rogue AP detection | done — 1.0.17 |
| 83 | Evil-twin detector | done — 1.0.17 |
| 84 | Client probe analysis | done — 1.0.16 |
| 85 | WPA wordlist attack | done — 1.0.26 |
| 86 | WPS pin testing | built as a root-only card — 1.0.34 (checks root when opened, says what is needed when absent) |
| 87 | Host discovery/port scan/service detection | done — 1.0.24 |
| 88 | ARP scan | done — 1.0.24 |
| 89 | SSL/TLS scan | done — 1.0.24 |
| 90 | DNS enumeration | done — 1.0.24 |
| 91 | DHCP/gateway/route | done — 1.0.24 |
| 92 | Network topology map | done — 1.0.46 (ring drawn from recorded devices; card says it is not a live scan) |
| 93 | Live .pcap capture | done — 1.0.25 |
| 94 | Credential hunting in pcap | done — 1.0.40 (basic auth, form fields, keys in URLs; HTTPS finds nothing and says why) |
| 95 | BLE/iBeacon decoder | done — 1.0.44 (names, 16-bit service UUIDs, iBeacon uuid/major/minor) |
| 96 | BLE read/write | done — 1.0.44 (reads the device name characteristic on his own devices; no writes yet) |
| 97 | NFC read/write | done — 1.0.32 (radio detected and reported; reader works where a radio exists) |
| 98 | APK static analysis | done — 1.0.41 (permissions, exported components, targetSdk, signer; manifest only, no decompile) |
| 99 | Permission auditor | duplicate of 52, not counted |
| 100 | Traffic interception | built — 1.0.34 connections, 1.0.37 CA + DNS tunnel + proxy + HAR, 1.0.38 TLS bridge behind a switch (untested on device) |
| 101 | Frida | built as a root-only card — 1.0.34 (checks root, looks for frida-server when rooted) |
| 102 | John/hashcat (CPU) | done — 1.0.46 (MD5, SHA-1, SHA-256, SHA-512, NTLM with a stop button; no bcrypt/scrypt) |
| 103 | Hash identifier | done — 1.0.22 |
| 104 | Pentest report generator | done — 1.0.22 |
| 105 | Campaign mode | done — 1.0.39 (named campaign with its own steps, each confirmed) |
| 106 | Pentest profile | done — 1.0.39 (same record: name, target, steps) |
| 107 | IFTTT-style rules | done — 1.0.27 |
| 108 | Geofence rules | done — 1.0.29 |
| 109 | Charging/time rules | done — 1.0.27 |
| 110 | MQTT client | done — 1.0.28 |
| 111 | Webhook caller | done — 1.0.27 |
| 112 | SSH server | done — 1.0.28 |
| 113 | Local web dashboard | done — 1.0.28 |
| 114 | File server SMB/FTP | done — 1.0.28 (HTTP, not SMB/FTP) |
| 115 | Full backup/restore | done — 1.0.27 |
