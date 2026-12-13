# Radio drill-down

The screen has three levels: radios, the selected radio's observations, and one selected observation. Navigation and the last result live outside the screen. Back from an observation goes to its radio; back from a radio stops work started on that page and returns to the radios.

Built-in Wi-Fi, Bluetooth, cellular and each supported USB device have separate result buckets. The USB key uses the current Android device path rather than the chipset label. A missing or re-enumerated path is not replaced with a different adapter: if needed, go back and choose the card again.

Scan uses the selected radio: Android Wi-Fi scan results, BLE discovery results, Android cell info, or receive-only USB. Wi-Fi Watch refreshes that same Wi-Fi bucket, without relabelling cached observations as new. USB Watch uses one capture session until stopped and presents only that session's observations. Bluetooth and cellular have one-shot reads, not a Watch button. Android may still throttle scans or withhold data.

The observation detail and copy button use the selected row and its source. The clipboard contains plain metadata, not a command. The general terminal remains separate. The radio pages do not connect to, disconnect from, or modify selected networks.

## Verification before delivery

- Open each radio and check that empty results do not fall back to another radio.
- Run a phone Wi-Fi scan while a USB card is attached; then choose USB and check the opposite direction.
- Start Watch on each Wi-Fi radio, stop it, and verify that the last results stay on the correct screen.
- Check USB absent, no permission, and unplug/replug, including firmware re-enumeration and two identical adapters if available.
- Check Bluetooth off, location denied, and a successful BLE scan. Check SIM with location off and on.
- Open two observations with the same name and confirm the selected identifier and pasted details match the tapped row.
