# The 115-item menu, as sent to Ahmed on Dec 11 at 7:32pm

Kept here so every run reads the same text instead of re-deriving it.
Counting convention agreed with main: report items live out of 114, one number only.
Excluded for good: 55-60 (his category 5), 80 (deactivation), and 108/110/112/113/114 are shipped as of 1.0.28/1.0.29.

---

الليستة كاملة: ١١٥ بند في ٩ أقسام.

**ملحوظة مهمة:** رقم ٥ اللي انت استبعدته هو **قسم** «File & document AI» (البنود ٥٥-٦٠). البند الخامس في القسم الأول اسمه Model per task وسايبها. لو قصدت البند مش القسم، قولي.

## ١. الذكاء الأساسي
1. Multi-step planner
2. Self-healing retry
3. Conversation memory
4. Grammar cache
5. Model per task
6. Local RAG over logs/skills
7. Proactive morning card
8. Ask-before-act levels
9. Silent mode
10. English responses

## ٢. الأداء
11. Tool-result cache
12. Lazy model loading
13. Batch radio DB writes
14. Room migration
15. WorkManager nightly pass
16. Baseline profile
17. R8 / minification
18. Battery-aware model

## ٣. الشكل والاستخدام
19. Quick-action chips
20. Skill chips
21. Copy/share/retry على الرسائل
22. مؤشر بيفكر
23. شاشات فاضية
24. Pull-to-refresh
25. رسائل خطأ Snackbar
26. شاشة صلاحيات
27. Floating voice bubble
28. Wake word
29. Push-to-talk
30. Widget على الشاشة الرئيسية
31. Quick Settings tile
32. تخطيط تابلت
33. Dark/light theme
34. رسم بياني للإشارة

## ٤. أدوات عامة
35. ping / dns / traceroute
36. port_scan
37. speed_test
38. whois
39. battery_history
40. cpu_mem / top
41. running_apps / kill_app
42. storage_cleanup
43. clipboard
44. flashlight / SOS
45. camera + OCR
46. QR scan/generate
47. location_now
48. sensors
49. contacts_search
50. send_sms
51. hash_file / password_gen / encrypt
52. app_permissions auditor
53. converter / calculator
54. notes with AI summary

## ٥. الملفات والمستندات — **مستبعد**
55-60. (summarize_file, search_text, index_folder, read_pdf, ocr_image, compare_files)

## ٦. الراديو والوردرايفينج
61. Watchlist notifications
62. Adaptive channel dwell
63. Channel lock UI
64. BLE tracking
65. Cell tower map
66. RF spectrum graph
67. Auto-export WiGLE/JSON/Kismet
68. Offline map of sightings
69. Probe-request analysis
70. Targeted capture mode
71. RF alarm

## ٧. دبيان والشل
72. nmap_scan wrapper
73. python_run
74. apt_install
75. curl/wget
76. git_clone
77. Script aliases
78. User-defined JSON tools

## ٨. الأمن والاختبار
79. Handshake / PMKID vault
80. Deauthentication tool
81. Hidden SSID discovery
82. Rogue AP detection
83. Evil-twin detector
84. Client probe analysis
85. WPA wordlist attack على كابتشر بتاعك
86. WPS pin testing
87. Host discovery / port scan / service detection
88. ARP scan
89. SSL/TLS scan
90. DNS enumeration
91. DHCP / gateway / route
92. Network topology map
93. Live .pcap capture
94. Credential hunting في pcap بتاعك
95. BLE / iBeacon decoder
96. BLE read/write لأجهزتك
97. NFC read/write
98. APK static analysis
99. Permission auditor
100. Traffic interception لتطبيقاتك
101. Frida لتطبيقاتك
102. John / hashcat (CPU)
103. Hash identifier
104. Pentest report generator
105. Campaign mode
106. Pentest profile

## ٩. الأتمتة والتكامل
107. IFTTT-style rules
108. Geofence rules
109. Charging/time rules
110. MQTT client
111. Webhook caller
112. SSH server على الموبايل
113. Local web dashboard
114. File server SMB/FTP
115. Full backup/restore

---

## What cannot be done honestly on this handset

One line each: the reason, and what would make it possible. Nothing here is faked or skipped
silently; the rest of the list is built and shipped.

- **28 Wake word** — Android 10 stops background microphone capture and there is no on-device
  wake-word model in the APK. Possible with a bundled keyword-spotting model plus a foreground
  microphone service, at a battery cost he would feel every day.
- **41 running_apps / kill_app** — API 29 returns only this app's own processes, and killing
  another app needs root. Possible with root or a system signature.
- **45 OCR half** — the camera capture works; the OCR engine (ML Kit) arrives through Google Play
  services, which this phone does not have. Possible by bundling a recognizer (tesseract or the
  bundled ML Kit dependency), which adds roughly 15-30 MB.
- **86 WPS pin testing** — needs monitor mode and frame injection; the RT3070 path here only
  listens. Possible with a driver and adapter that allow injection, or with root.
- **97 NFC read/write** — the Redmi Note 7 has no NFC radio. Possible only on a handset with NFC.
- **100 Traffic interception of other apps** — a VpnService could do it without root, but it means
  building a capture VPN and installing a user CA on his phone. Possible if he agrees to the CA
  install; it is a project, not a screen.
- **101 Frida** — frida-server needs root. Without it, only repackaging the target APK, which
  changes the app under test. Possible with root.
- **32 Tablet layout** — possible in Compose, but there is no tablet here to see it on, so it would
  ship unseen. Possible the day he has a device to look at it on.
- **68 Offline map of sightings / 65 cell tower map** — real map tiles or a tower database mean a
  download; offline, this can only be a coordinate plot of his own sightings. Possible as a plot
  now, or as a real map with a tile pack or an OpenCellID key.

Correction to my own earlier list: **40 cpu_mem / top is viable** — /proc/meminfo and /proc/stat are
readable without root, and only per-app CPU of other apps is not. It goes in the build list, not
here.
