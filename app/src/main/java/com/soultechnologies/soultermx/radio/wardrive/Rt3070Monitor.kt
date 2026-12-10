package com.soultechnologies.soultermx.radio.wardrive

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import java.nio.ByteBuffer
import java.util.concurrent.TimeoutException

object Rt3070Monitor {
    @Volatile var running = false; private set
    @Volatile private var stop = false
    @Volatile var captureClients = true

    private class Sighting(val mac: String, var isAp: Boolean) {
        var ssid: String? = null; var bssid: String? = null
        var rssi = -128; var channel = 0
        var good = false; var hits = 0; var lastSeen = 0L
        var flock = false
        fun trusted() = good || hits >= 2 || flock
    }
    private val sightings = LinkedHashMap<String, Sighting>()

    private val FRESH_MS get() = (UsbBeast.effectiveSweepMs(HOP, DWELL_MS) * 9 / 5).coerceAtLeast(3000L)
    private const val PRUNE_MS = 60_000L
    private const val REPORT_MS = 10_000L

    private const val OUT_VENDOR = 0x40; private const val IN_VENDOR = 0xC0
    private const val MULTI_WRITE = 0x06; private const val MULTI_READ = 0x07
    private const val EEPROM_READ = 0x09; private const val DEVICE_MODE = 0x01
    private const val USB_MODE_RESET = 1; private const val USB_MODE_AUTORUN = 17

    private const val WPDMA_GLO_CFG = 0x0208; private const val USB_DMA_CFG = 0x02a0
    private const val PBF_SYS_CTRL = 0x0400; private const val PBF_CFG = 0x0408; private const val PBF_MAX_PCNT = 0x040c
    private const val RF_CSR_CFG = 0x0500; private const val LDO_CFG0 = 0x05d4; private const val EFUSE_CTRL = 0x0580
    private const val MAC_CSR0 = 0x1000; private const val MAC_SYS_CTRL = 0x1004
    private const val MAC_ADDR_DW0 = 0x1008; private const val MAC_ADDR_DW1 = 0x100c
    private const val MAC_BSSID_DW0 = 0x1010; private const val MAC_BSSID_DW1 = 0x1014
    private const val MAX_LEN_CFG = 0x1018
    private const val BBP_CSR_CFG = 0x101c; private const val LED_CFG = 0x102c
    private const val XIFS_TIME_CFG = 0x1100; private const val BKOFF_SLOT_CFG = 0x1104; private const val CH_TIME_CFG = 0x110c
    private const val BCN_TIME_CFG = 0x1114; private const val MAC_STATUS_CFG = 0x1200; private const val PWR_PIN_CFG = 0x1204
    private const val AUTOWAKEUP_CFG = 0x1208; private const val TX_PIN_CFG = 0x1328; private const val TX_BAND_CFG = 0x132c
    private const val TX_SW_CFG0 = 0x1330; private const val TX_SW_CFG1 = 0x1334; private const val TX_SW_CFG2 = 0x1338
    private const val TXOP_CTRL_CFG = 0x1340; private const val TX_RTS_CFG = 0x1344; private const val TX_TIMEOUT_CFG = 0x1348
    private const val TX_RTY_CFG = 0x134c; private const val TX_LINK_CFG = 0x1350
    private const val HT_FBK_CFG0 = 0x1354; private const val HT_FBK_CFG1 = 0x1358; private const val LG_FBK_CFG0 = 0x135c
    private const val LG_FBK_CFG1 = 0x1360; private const val CCK_PROT_CFG = 0x1364; private const val OFDM_PROT_CFG = 0x1368
    private const val MM20_PROT_CFG = 0x136c; private const val MM40_PROT_CFG = 0x1370; private const val GF20_PROT_CFG = 0x1374
    private const val GF40_PROT_CFG = 0x1378; private const val EXP_ACK_TIME = 0x1380
    private const val RX_FILTR_CFG = 0x1400; private const val AUTO_RSP_CFG = 0x1404
    private const val LEGACY_BASIC_RATE = 0x1408; private const val HT_BASIC_RATE = 0x140c; private const val TXOP_HLDR_ET = 0x1608
    private const val TX_PWR_CFG_0 = 0x1314; private const val TX_STA_FIFO = 0x1718
    private const val US_CYC_CNT = 0x02a4
    private const val H2M_MAILBOX_CSR = 0x7010; private const val H2M_MAILBOX_STATUS = 0x701c
    private const val H2M_INT_SRC = 0x7024
    private const val H2M_BBP_AGENT = 0x7028; private const val HOST_CMD_CSR = 0x0404
    private const val MCU_BOOT_SIGNAL = 0x72; private const val MCU_CURRENT = 0x36
    private const val MCU_WAKEUP = 0x31
    private const val MCU_FREQ_OFFSET = 0x74
    private const val MCU_LED_AG_CONF = 0x52; private const val MCU_LED_ACT_CONF = 0x53; private const val MCU_LED_LED_POLARITY = 0x54
    private const val GPIO_CTRL = 0x0228
    private const val CH_IDLE_STA = 0x1130; private const val CH_BUSY_STA = 0x1134; private const val CH_BUSY_STA_SEC = 0x1138
    // Cleared on read: each read is the count since the previous read, so no delta arithmetic.
    private const val RX_STA_CNT0 = 0x1700; private const val RX_STA_CNT1 = 0x1704; private const val RX_STA_CNT2 = 0x1708
    private const val TX_STA_CNT0 = 0x170c

    private const val REV_RT3070F = 0x0201

    private val RF_N = intArrayOf(241, 241, 242, 242, 243, 243, 244, 244, 245, 245, 246, 246, 247)
    private val RF_K = intArrayOf(2, 7, 2, 7, 2, 7, 2, 7, 2, 7, 2, 7, 2)
    // rt2800_config_channel_rf53xx, rev >= REV_RT5390F, non-BT arrays (channels 1..14).
    private val R55_5390F = intArrayOf(0x23, 0x23, 0x23, 0x23, 0x13, 0x13, 0x03, 0x03, 0x03, 0x03, 0x03, 0x03, 0x03, 0x03)
    private val R59_5390F = intArrayOf(0x07, 0x07, 0x07, 0x07, 0x07, 0x07, 0x07, 0x07, 0x07, 0x07, 0x06, 0x05, 0x04, 0x04)
    // Same function, rev >= REV_RT5390F, Bluetooth-coexistence arrays (r55_bt_rev / r59_bt_rev).
    private val R55_5390F_BT = intArrayOf(0x83, 0x83, 0x83, 0x73, 0x73, 0x63, 0x53, 0x53, 0x53, 0x43, 0x43, 0x43, 0x43, 0x43)
    private val R59_5390F_BT = intArrayOf(0x0e, 0x0e, 0x0e, 0x0e, 0x0e, 0x0b, 0x0a, 0x09, 0x07, 0x07, 0x07, 0x07, 0x07, 0x07)

    private val HOP = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13)
    private const val DWELL_MS = 350L
    private fun freqOf(ch: Int) = 2407 + ch * 5

    private var calBw20 = 0x08
    private var freqOffset = 0
    private var lnaGain = 0
    private var rssiOff0 = 0
    // The range the signal fields actually take, reset on every status line. The one field that
    // tells him near from far is the one that was lying, so what it really carries is logged.
    private var sigRawMin = 999; private var sigRawMax = -999
    private var sigDbmMin = 999; private var sigDbmMax = -999; private var sigFrames = 0
    // From the EEPROM through the kernel's rt2800_validate_eeprom defaults (see readEeprom).
    private var rxChain = 1
    private var txChain = 1
    private var nicConf1 = 0
    private var ledAg = 0; private var ledAct = 0; private var ledPol = 0
    private var freqLogged = false
    private fun btCoexist() = (nicConf1 and 0x4000) != 0
    private var revLtF = false
    private var chipId = 0
    private val eeWords = IntArray(256)
    private var efuseMac: ByteArray = ByteArray(0)

    /** The live connection and the bulk-OUT pipe, kept so the transmit test can use them. */
    @Volatile private var txConn: UsbDeviceConnection? = null
    @Volatile private var txEp: UsbEndpoint? = null

    fun abort() { stop = true }

    fun run(ctx: Context, device: UsbDevice, onStatus: (String) -> Unit,
            onFrame: (List<RawObservation>) -> Unit) {
        if (running) return
        running = true; stop = false; sightings.clear()
        wrFail = 0; rdFail = 0; failRun = 0; urbErr = 0
        val mgr = ctx.getSystemService(Context.USB_SERVICE) as UsbManager

        // No-progress watchdog: if the chip stops answering, name the register and the timeout
        // counts instead of leaving the screen on one line forever.
        Thread {
            var last = -1
            var quiet = 0
            while (running && !stop) {
                runCatching { Thread.sleep(2000) }
                val now = ops
                if (now == last) quiet += 2 else { quiet = 0; last = now }
                if (quiet >= 16) {
                    BeastDiag.log("RT3070: STALL: no register traffic for ${quiet}s, last addr 0x%04x, timeouts w=$wrFail r=$rdFail".format(lastFailAt))
                    onStatus("RT3070: مفيش رد من الكارت — وقف عند 0x%04x".format(lastFailAt))
                    quiet = 0
                }
            }
        }.also { it.start() }
        CrashGuard.checkpoint("monitor: before openDevice")
        val conn = mgr.openDevice(device) ?: run { onStatus("RT3070: مقدرتش أفتح الكارت تاني"); running = false; return }
        CrashGuard.checkpoint("monitor: device opened")
        try {
            CrashGuard.checkpoint("monitor: before claimInterface")
            val intf = device.getInterface(0)
            conn.claimInterface(intf, true)
            CrashGuard.checkpoint("monitor: interface claimed")
            // Log every endpoint once. On a part with more than one bulk-IN pipe, reading the
            // wrong one looks exactly like a dead radio: endpoint reported, zero bytes, no error.
            for (i in 0 until intf.endpointCount) {
                val e = intf.getEndpoint(i)
                val ty = when (e.type) {
                    UsbConstants.USB_ENDPOINT_XFER_BULK -> "BULK"
                    UsbConstants.USB_ENDPOINT_XFER_INT -> "INT"
                    UsbConstants.USB_ENDPOINT_XFER_ISOC -> "ISOC"
                    else -> "type" + e.type
                }
                BeastDiag.log("RT3070: EP[$i] addr=0x%02x %s %s maxPacket=%d interval=%d".format(
                    e.address, ty, if (e.direction == UsbConstants.USB_DIR_IN) "IN" else "OUT",
                    e.maxPacketSize, e.interval))
            }
            BeastDiag.log("=== RT3070 bring-up (rt2800usb) ===")

            val rev = regRd(conn, MAC_CSR0) and 0xffff
            revLtF = rev < REV_RT3070F
            chipId = (regRd(conn, MAC_CSR0) ushr 16) and 0xffff
            val is5390 = chipId == 0x5390 || chipId == 0x5392
            BeastDiag.log("RT3070: MAC_CSR0 rev=0x%04x (%s), chip id=0x%04x%s".format(rev, if (revLtF) "<F" else ">=F", chipId, if (is5390) " — RT5390 family, using rt2800_init_rfcsr_5390 + init_bbp_53xx" else ""))
            if (!is5390 && chipId != 0x3070) {
                BeastDiag.log("RT3070: NOTE: silicon is 0x%04x, not 0x3070. The RF init below is the RT3070 table; this part may need its own table.".format(chipId))
            }

            // Kismet android-pcap rule: bind endpoint index 0 and refuse the device unless it is
            // BULK+IN, instead of taking the first bulk-IN we happen to find.
            val rx: UsbEndpoint
            if (is5390) {
                val e0 = if (intf.endpointCount > 0) intf.getEndpoint(0) else null
                if (e0 == null || e0.type != UsbConstants.USB_ENDPOINT_XFER_BULK || e0.direction != UsbConstants.USB_DIR_IN) {
                    BeastDiag.log("RT3070: endpoint 0 is not BULK+IN — refusing to read from another pipe")
                    onStatus("RT3070: قناة الاستقبال مش زي المتوقع — الكارت ده مش هيتقرا منه")
                    return
                }
                rx = e0
            } else {
                var found: UsbEndpoint? = null
                for (i in 0 until intf.endpointCount) {
                    val e = intf.getEndpoint(i)
                    if (e.type == UsbConstants.USB_ENDPOINT_XFER_BULK && e.direction == UsbConstants.USB_DIR_IN) { found = e; break }
                }
                if (found == null) { BeastDiag.log("RT3070: no bulk-IN endpoint"); onStatus("RT3070: مفيش RX endpoint"); return }
                rx = found
            }
            BeastDiag.log("RT3070: RX EP=0x%02x".format(rx.address))

            // The transmit test needs a bulk-OUT pipe. This card reports six of them, one per AC
            // queue; rt2x00usb takes them in order, so the first one is what we use.
            var out: UsbEndpoint? = null
            for (i in 0 until intf.endpointCount) {
                val e = intf.getEndpoint(i)
                if (e.type == UsbConstants.USB_ENDPOINT_XFER_BULK && e.direction == UsbConstants.USB_DIR_OUT) {
                    out = e
                    break
                }
            }
            txEp = out
            txConn = conn
            BeastDiag.log("RT3070: TX EP=" + (out?.let { "0x%02x".format(it.address) } ?: "none"))

            var t0 = System.currentTimeMillis()
            onStatus("RT3070 · reading calibration…")
            CrashGuard.checkpoint("monitor: before readEeprom")
            readEeprom(conn)
            BeastDiag.log("RT3070: freq_off=$freqOffset lna_gain=$lnaGain rssi_off0=$rssiOff0 (eeprom ${System.currentTimeMillis() - t0} ms)")
            if (stop) { BeastDiag.log("RT3070: stopped after eeprom"); return }

            t0 = System.currentTimeMillis()
            onStatus("RT3070 · initializing MAC…")
            CrashGuard.checkpoint("monitor: before initRegisters")
            initRegisters(conn)
            waitBbpRfReady(conn)
            // rt2800_enable_radio: the MCU needs the boot signal before BBP/RF init, or the
            // firmware never finishes initialising and the MAC hands nothing to the USB FIFO.
            regWr(conn, H2M_BBP_AGENT, 0)
            regWr(conn, H2M_MAILBOX_CSR, 0)
            regWr(conn, H2M_INT_SRC, 0)
            mcuRequest(conn, MCU_BOOT_SIGNAL, 0, 0, 0)
            sleep(1)
            BeastDiag.log("RT3070: MCU boot signal 0x%02x sent, mailbox=0x%08x".format(MCU_BOOT_SIGNAL, regRd(conn, H2M_MAILBOX_CSR)))
            runCatching { mcuProbe(conn, "after boot signal") }.onFailure { CrashGuard.record("mcuProbe1", it) }
            if (chipId == 0x3070) { sleep(1); mcuRequest(conn, MCU_CURRENT, 0, 0, 0) }
            if (is5390) {
                // rt2800usb_set_device_state(STATE_RADIO_ON) sends MCU_WAKEUP with token 0xff,
                // arg0 0, arg1 2 and waits 1 ms before the radio is enabled. Without it the MCU
                // can stay in its power-save state with the MAC never becoming fully active.
                mcuRequest(conn, MCU_WAKEUP, 0xff, 0, 2)
                sleep(1)
                BeastDiag.log("RT3070: MCU_WAKEUP 0x%02x sent, mailbox=0x%08x".format(MCU_WAKEUP, regRd(conn, H2M_MAILBOX_CSR)))
            }
            BeastDiag.log("RT3070: MAC init done in ${System.currentTimeMillis() - t0} ms, timeouts so far w=$wrFail r=$rdFail")
            if (stop) { BeastDiag.log("RT3070: stopped after MAC init"); return }

            t0 = System.currentTimeMillis()
            onStatus("RT3070 · loading BBP/RF registers…")
            CrashGuard.checkpoint("monitor: before BBP init")
            if (is5390) initBbp5390(conn) else initBbp(conn)
            BeastDiag.log("RT3070: BBP done in ${System.currentTimeMillis() - t0} ms, timeouts w=$wrFail r=$rdFail")
            if (stop) { BeastDiag.log("RT3070: stopped after BBP"); return }
            CrashGuard.checkpoint("monitor: before RF init")
            if (is5390) initRfcsr5390(conn) else initRfcsr(conn)
            BeastDiag.log("RT3070: RF done, total timeouts w=$wrFail r=$rdFail, calibration_bw20=0x%02x".format(calBw20))
            if (stop) { BeastDiag.log("RT3070: stopped after RF"); return }

            t0 = System.currentTimeMillis()
            CrashGuard.checkpoint("monitor: before configChannel")
            configChannel(conn, HOP[0])
            onStatus("RT3070 · enabling RX…")
            CrashGuard.checkpoint("monitor: before enableRx")
            enableRx(conn)
            CrashGuard.checkpoint("monitor: RX enabled")
            BeastDiag.log("RT3070: SYS_CTRL=0x%08x WPDMA=0x%08x RXFILTR=0x%08x — monitor live ch ${HOP[0]}".format(
                regRd(conn, MAC_SYS_CTRL), regRd(conn, WPDMA_GLO_CFG), regRd(conn, RX_FILTR_CFG)))
            if (is5390) runCatching { rxDiag(conn) }.onFailure { CrashGuard.record("rxDiag", it) }
            if (is5390) runCatching { secondBootProbe(conn) }.onFailure { CrashGuard.record("secondBoot", it) }
            if (is5390) runCatching { energyProbe(conn) }.onFailure { CrashGuard.record("energyProbe", it) }
            onStatus("RT3070 · شغال · مراقبة 2.4 جيجا")

            CrashGuard.checkpoint("monitor: before rxLoop")
            if (is5390) rxLoopBlocking(conn, rx, onFrame, onStatus) else rxLoop(conn, rx, onFrame, onStatus)
        } catch (e: Throwable) {
            CrashGuard.record("monitor", e)
            BeastDiag.log("RT3070: bring-up error — ${e.message}")
            onStatus("RT3070: خطأ · ${e.message}")
        } finally {
            txConn = null
            txEp = null
            runCatching { conn.close() }
            running = false
        }
    }

    private fun usbReset(conn: UsbDeviceConnection) {
        waitCsrReady(conn)
        regClear(conn, PBF_SYS_CTRL, 0x2000)
        regWr(conn, MAC_SYS_CTRL, 0x3)
        conn.controlTransfer(OUT_VENDOR, DEVICE_MODE, USB_MODE_RESET, 0, null, 0, 1000)
        regWr(conn, MAC_SYS_CTRL, 0x0)
    }

    private fun initRegisters(conn: UsbDeviceConnection) {
        regClear(conn, WPDMA_GLO_CFG, 0x5)
        usbReset(conn)
        regWr(conn, LEGACY_BASIC_RATE, 0x0000013f); regWr(conn, HT_BASIC_RATE, 0x00008003)
        regWr(conn, MAC_SYS_CTRL, 0)
        regRmw(conn, BCN_TIME_CFG, 0x0000ffff, 1600)
        regWr(conn, RX_FILTR_CFG, 0x00017f97)
        run { var r = regRd(conn, BKOFF_SLOT_CFG); r = setf(r, 0xff, 9); r = setf(r, 0xf00, 2); regWr(conn, BKOFF_SLOT_CFG, r) }
        if (chipId == 0x5390 || chipId == 0x5392) {
            regWr(conn, TX_SW_CFG0, 0x00000404)
            regWr(conn, TX_SW_CFG1, 0x00080606)
            regWr(conn, TX_SW_CFG2, 0x00000000)
        } else {
            regWr(conn, TX_SW_CFG0, 0x00000400)
            if (revLtF) { regWr(conn, TX_SW_CFG1, 0x00000000); regWr(conn, TX_SW_CFG2, 0x0000002c) }
            else { regWr(conn, TX_SW_CFG1, 0x00080606); regWr(conn, TX_SW_CFG2, 0x00000000) }
        }
        regWr(conn, TX_LINK_CFG, 0x00001020)
        regWr(conn, TX_TIMEOUT_CFG, 0x000a2090)
        // rt2800_init_registers: MAX_MPDU = AGGREGATION_SIZE (3839), MAX_PSDU = 3 on USB,
        // MIN_PSDU = 10 and MIN_MPDU = 10. The earlier masks spanned two fields at once
        // (0xfc000 covers MIN_PSDU and MIN_MPDU) and wrote a stray value into bits 20-23.
        run {
            var r = regRd(conn, MAX_LEN_CFG)
            r = setf(r, 0x0fff, 3839); r = setf(r, 0x3000, 3)
            r = setf(r, 0xc000, 10); r = setf(r, 0xf0000, 10)
            regWr(conn, MAX_LEN_CFG, r)
        }
        regWr(conn, LED_CFG, 0x7f031e46)
        regWr(conn, PBF_MAX_PCNT, 0x1f3fbf9f)
        regWr(conn, TX_RTY_CFG, 0x47d01f0f)
        regWr(conn, AUTO_RSP_CFG, 0x00000013)
        regWr(conn, CCK_PROT_CFG, 0x05740003); regWr(conn, OFDM_PROT_CFG, 0x05740003)
        regWr(conn, MM20_PROT_CFG, 0x03f44084); regWr(conn, MM40_PROT_CFG, 0x03f54084)
        regWr(conn, GF20_PROT_CFG, 0x03f44084); regWr(conn, GF40_PROT_CFG, 0x03f54084)
        regWr(conn, PBF_CFG, 0x00f40006)
        run { var r = regRd(conn, WPDMA_GLO_CFG); r = r and 0x00ff000f.inv(); r = setf(r, 0x03000000, 3); regWr(conn, WPDMA_GLO_CFG, r) }
        regWr(conn, TXOP_CTRL_CFG, 0x0000583f)
        regWr(conn, TXOP_HLDR_ET, 0x00000002)
        regWr(conn, TX_RTS_CFG, 0x00092b20)
        regWr(conn, EXP_ACK_TIME, 0x002400ca)
        regWr(conn, XIFS_TIME_CFG, 0x33a41010)
        regWr(conn, PWR_PIN_CFG, 0x00000003)
        regRmw(conn, US_CYC_CNT, 0xff, 30)
        regWr(conn, HT_FBK_CFG0, 0x65432100); regWr(conn, HT_FBK_CFG1, 0xedcba980.toInt())
        regWr(conn, LG_FBK_CFG0, 0xedcba988.toInt()); regWr(conn, LG_FBK_CFG1, 0x00002100)
    }

    private fun initBbp(conn: UsbDeviceConnection) {
        val early = arrayOf(65 to 0x2C, 66 to 0x38, 68 to 0x0B, 69 to 0x12, 70 to 0x0a, 73 to 0x10, 81 to 0x37,
            82 to 0x62, 83 to 0x6A, 84 to 0x99, 86 to 0x00, 91 to 0x04, 92 to 0x00, 103 to 0x00, 105 to 0x05, 106 to 0x35)
        for ((r, v) in early) bbpWr(conn, r, v)
        val tab = arrayOf(65 to 0x2c, 66 to 0x38, 69 to 0x12, 73 to 0x10, 70 to 0x0a, 79 to 0x13, 80 to 0x05, 81 to 0x33,
            82 to 0x62, 83 to 0x6a, 84 to 0x99, 86 to 0x00, 91 to 0x04, 92 to 0x00,
            103 to (if (revLtF) 0x00 else 0xc0), 105 to 0x05, 106 to 0x35)
        for ((r, v) in tab) bbpWr(conn, r, v)
    }

    private fun initRfcsr(conn: UsbDeviceConnection) {
        rfInitCal(conn, 30)
        val tab = arrayOf(4 to 0x40, 5 to 0x03, 6 to 0x02, 7 to 0x60, 9 to 0x0f, 10 to 0x41, 11 to 0x21, 12 to 0x7b,
            14 to 0x90, 15 to 0x58, 16 to 0xb3, 17 to 0x92, 18 to 0x2c, 19 to 0x02, 20 to 0xba, 21 to 0xdb,
            24 to 0x16, 25 to 0x03, 29 to 0x1f)
        for ((r, v) in tab) rfWr(conn, r, v)
        if (revLtF) { var r = regRd(conn, LDO_CFG0); r = setf(r, 0x03000000, 1); r = setf(r, 0x1c000000, 3); regWr(conn, LDO_CFG0, r) }
        calBw20 = rxFilterCal(conn)
        if (revLtF) rfWr(conn, 27, 0x03)
        normalModeSetup(conn)
    }

    /**
     * rt2800_config_channel_rf53xx for a RF5390: the frequency lives in RFCSR8/9/11,
     * not in RFCSR2/3 the way the older RF3xxx parts use them. Per-channel RFCSR55/59
     * come from the kernel's rev >= REV_RT5390F non-BT arrays. On 2.4 GHz the kernel
     * also skips the BBP 82/75 writes for this chip family, so we skip them too.
     */
    private fun configChannel5390(conn: UsbDeviceConnection, ch: Int) {
        val idx = (ch - 1).coerceIn(0, 13)
        rfWr(conn, 8, RF_N[idx])
        rfWr(conn, 9, RF_K[idx])
        rfWr(conn, 11, setf(rfRd(conn, 11), 0x03, 2))

        var rf = rfRd(conn, 1)
        rf = setf(rf, 0x01, 1); rf = setf(rf, 0x02, 1)
        rf = setf(rf, 0x04, 1); rf = setf(rf, 0x08, 1)
        rfWr(conn, 1, rf)

        // rt2800_config_channel_rf53xx: rt2800_freq_cal_mode1 comes right after the RFCSR1 write.
        freqCalMode1(conn)

        // Per-channel RFCSR55/59: the Bluetooth-coexistence arrays when NIC_CONF1 says BT coexist.
        if (btCoexist()) {
            rfWr(conn, 55, R55_5390F_BT[idx]); rfWr(conn, 59, R59_5390F_BT[idx])
        } else {
            rfWr(conn, 55, R55_5390F[idx]); rfWr(conn, 59, R59_5390F[idx])
        }

        // rt2800_config_channel: BBP 62/63/64 = 0x37 - lna_gain, written as a u8.
        val lna = (0x37 - lnaGain) and 0xff
        bbpWr(conn, 62, lna); bbpWr(conn, 63, lna); bbpWr(conn, 64, lna)
        bbpWr(conn, 86, 0x00)

        var reg = regRd(conn, TX_BAND_CFG)
        reg = setf(reg, 0x01, 0); reg = setf(reg, 0x02, 0); reg = setf(reg, 0x04, 1)
        regWr(conn, TX_BAND_CFG, reg)

        // rt2800_config_channel writes TX_PIN_CFG on every tune: the PA and LNA enables for the
        // band, plus RFTR_EN and TRSW_EN. We only ever nudged the two LNA bits, so the RF
        // transceiver enable and the T/R switch enable were never set at all.
        val pinBefore = regRd(conn, TX_PIN_CFG)
        var pin = 0
        val bandA = if (ch > 14) 1 else 0; val bandG = if (ch <= 14) 1 else 0
        val tc = if (txChain in 1..3) txChain else 0
        val rc = if (rxChain in 1..3) rxChain else 0
        if (tc >= 3) { pin = setf(pin, 0x01000000, bandA); pin = setf(pin, 0x02000000, bandG) }   // PA_PE_A2/G2_EN
        if (tc >= 2) { pin = setf(pin, 0x00000004, bandA); pin = setf(pin, 0x00000008, bandG) }   // PA_PE_A1/G1_EN
        if (tc >= 1) { pin = setf(pin, 0x00000001, bandA); pin = setf(pin, 0x00000002, if (btCoexist()) 1 else bandG) } // PA_PE_A0/G0_EN
        if (rc >= 3) { pin = setf(pin, 0x10000000, 1); pin = setf(pin, 0x20000000, 1) }          // LNA_PE_A2/G2_EN
        if (rc >= 2) { pin = setf(pin, 0x00000400, 1); pin = setf(pin, 0x00000800, 1) }          // LNA_PE_A1/G1_EN
        if (rc >= 1) { pin = setf(pin, 0x00000100, 1); pin = setf(pin, 0x00000200, 1) }          // LNA_PE_A0/G0_EN
        pin = setf(pin, 0x00010000, 1)                       // RFTR_EN
        pin = setf(pin, 0x00040000, 1)                       // TRSW_EN
        regWr(conn, TX_PIN_CFG, pin)
        BeastDiag.log("RT3070: TX_PIN_CFG ch$ch was 0x%08x -> 0x%08x readback 0x%08x"
            .format(pinBefore, pin, regRd(conn, TX_PIN_CFG)))

        rf = rfRd(conn, 30); rf = setf(rf, 0x02, 0); rf = setf(rf, 0x04, 0); rfWr(conn, 30, rf)
        rf = rfRd(conn, 3); rfWr(conn, 3, rf or 0x80)

        // rt2800_config_ant: mac80211 calls it on every configuration, and for a single-chain
        // device it pins the transmit antenna in BBP 1 and the receive antenna in BBP 3 to
        // input 0. We never wrote either on this route, so the receive antenna field held
        // whatever the chip and firmware left there.
        // The antenna selection follows the chain counts the EEPROM reports, as rt2800_config_ant does.
        val bbp1Before = bbpRd(conn, 1); val bbp3Before = bbpRd(conn, 3)
        var r1 = bbp1Before; var r3 = bbp3Before
        when (txChain) { 1 -> r1 = setf(r1, 0x18, 0); 2, 3 -> r1 = setf(r1, 0x18, 2) }
        when (rxChain) { 1 -> r3 = setf(r3, 0x18, 0); 2 -> r3 = setf(r3, 0x18, 1); 3 -> r3 = setf(r3, 0x18, 2) }
        bbpWr(conn, 3, r3)
        bbpWr(conn, 1, r1)
        BeastDiag.log("RT3070: ANT ch$ch tx_chain=$txChain rx_chain=$rxChain BBP1 0x%02x->0x%02x BBP3 0x%02x->0x%02x"
            .format(bbp1Before, bbpRd(conn, 1), bbp3Before, bbpRd(conn, 3)))

        // End of rt2800_config_channel: 20 MHz bandwidth in BBP 4 and no HT40-minus in BBP 3.
        bbpWr(conn, 4, setf(bbpRd(conn, 4), 0x18, 0))
        bbpWr(conn, 3, setf(bbpRd(conn, 3), 0x20, 0))
        sleep(1)

        // rt2x00lib_config resets the link tuner after every channel change, and for an RT5390 on
        // 2.4 GHz rt2800_reset_tuner writes BBP 66 = 0x1c + 2 * lna_gain (rt2800_get_default_vgc).
        // The periodic link tuner itself does not run for a monitor-only interface, so only this
        // default is written.
        bbpWr(conn, 66, (0x1c + 2 * lnaGain) and 0xff)
        BeastDiag.log("RT3070: GAIN ch$ch lna_gain=$lnaGain BBP62/63/64 wrote 0x%02x read 0x%02x/0x%02x/0x%02x, BBP66 wrote 0x%02x read 0x%02x"
            .format(lna, bbpRd(conn, 62), bbpRd(conn, 63), bbpRd(conn, 64), (0x1c + 2 * lnaGain) and 0xff, bbpRd(conn, 66)))
    }

    /**
     * rt2800_freq_cal_mode1 on USB: RFCSR17 code = min(freq_offset, 0x5f); when it differs from the
     * current RFCSR17 the kernel does not write the register itself but sends MCU_FREQ_OFFSET with
     * token 0xff, arg0 = the new code and arg1 = the previous RFCSR17 value.
     */
    private fun freqCalMode1(conn: UsbDeviceConnection) {
        val code = minOf(freqOffset and 0x7f, 0x5f)
        val prev = rfRd(conn, 17)
        val next = setf(prev, 0x7f, code)
        if (!freqLogged) {
            freqLogged = true
            BeastDiag.log("RT3070: FREQ cal: eeprom freq_offset=0x%02x code=0x%02x RFCSR17 now 0x%02x -> %s"
                .format(freqOffset, code, prev, if (next == prev) "unchanged, no MCU request" else "MCU_FREQ_OFFSET sent"))
        }
        if (next == prev) return
        mcuRequest(conn, MCU_FREQ_OFFSET, 0xff, code, prev)
    }

    /** rt2800_init_bbp_53xx: the BBP table for RT5390/RT5392 silicon. */
    private fun initBbp5390(conn: UsbDeviceConnection) {
        bbpWr(conn, 4, bbpRd(conn, 4) or Rt5390.BBP4_MAC_IF_CTRL)
        val t = Rt5390.bbpTable(chipId == 0x5392)
        var i = 0
        while (i < t.size) { bbpWr(conn, t[i], t[i + 1]); i += 2 }
        // Tail of rt2800_init_bbp_53xx, which the port was missing: the hardware RX antenna
        // diversity registers (rev 0x0503 and up only), the default receive antenna in BBP 152,
        // and rt2800_init_freq_calibration (BBP 142/143). A receiver pointed at the antenna the
        // board does not have hears nothing while every other register reads back correctly.
        val rev = regRd(conn, MAC_CSR0) and 0xffff
        if (rev >= 0x0503) { bbpWr(conn, 150, 0); bbpWr(conn, 151, 0); bbpWr(conn, 154, 0) }
        // rt2800_disable_unused_dac_adc: TX DAC1 off marker when one TX chain, RX ADC1 off when one RX chain.
        run {
            var v138 = bbpRd(conn, 138)
            if (txChain == 1) v138 = v138 or 0x20
            if (rxChain == 1) v138 = v138 and 0x02.inv()
            bbpWr(conn, 138, v138)
        }
        val divMode = (nicConf1 ushr 11) and 0x3
        val ant = if (divMode == 3) 1 else 0
        if (btCoexist()) {
            var g = regRd(conn, GPIO_CTRL)
            g = setf(g, 0x00000800, 0); g = setf(g, 0x00004000, 0); g = setf(g, 0x00000008, 0); g = setf(g, 0x00000040, 0)
            if (ant == 0) g = setf(g, 0x00000008, 1) else g = setf(g, 0x00000040, 1)
            regWr(conn, GPIO_CTRL, g)
        }
        val v152 = bbpRd(conn, 152)
        val ant152 = if (ant == 0) (v152 or 0x80) else (v152 and 0x7f)
        bbpWr(conn, 152, ant152)
        bbpWr(conn, 142, 1)
        bbpWr(conn, 143, 57)
        BeastDiag.log("RT3070: BBP 53xx table applied (${t.size / 2} registers, chip 0x%04x), rev=0x%04x ant_div=%d ant=%d BBP152 0x%02x->0x%02x, BBP142/143 set".format(
            chipId, rev, divMode, ant, v152, ant152))
    }

    /** rt2800_init_rfcsr_5390 followed by rt2800_normal_mode_setup_5xxx and LED open drain. */
    private fun initRfcsr5390(conn: UsbDeviceConnection) {
        val revGteF = !revLtF
        rfInitCal(conn, 2)
        val t = Rt5390.rfTable(revGteF, usb = true)
        var i = 0
        while (i < t.size) { rfWr(conn, t[i], t[i + 1]); i += 2 }
        BeastDiag.log("RT3070: RF 5390 table applied (${t.size / 2} registers, rev%s)".format(if (revGteF) ">=F" else "<F"))
        // rt2800_init_rfcsr_5390 never calls rt2800_rx_filter_calibration (only the 30xx, 3290, 3352
        // and 305x inits do), so RFCSR24 stays at the table value 0x00 and BBP 25 is left alone.
        BeastDiag.log("RT3070: RX filter calibration NOT run on the 5390 route (kernel parity), rfcsr24=0x%02x".format(rfRd(conn, 24)))
        normalModeSetup5xxx(conn)
        ledOpenDrainEnable(conn)
        runCatching { mcuLedConfig(conn) }.onFailure { CrashGuard.record("mcuLedConfig", it) }
        BeastDiag.log("RT3070: normal mode 5xxx + LED open drain set")
    }

    /** rt2800_normal_mode_setup_5xxx. */
    private fun normalModeSetup5xxx(conn: UsbDeviceConnection) {
        var bbp138 = bbpRd(conn, 138)
        if (rxChain == 1) bbp138 = setf(bbp138, Rt5390.BBP138_RX_ADC1, 0)
        if (txChain == 1) bbp138 = setf(bbp138, Rt5390.BBP138_TX_DAC1, 1)
        bbpWr(conn, 138, bbp138)
        var rf = rfRd(conn, 38); rfWr(conn, 38, setf(rf, Rt5390.RFCSR38_RX_LO1_EN, 0))
        rf = rfRd(conn, 39); rfWr(conn, 39, setf(rf, Rt5390.RFCSR39_RX_LO2_EN, 0))
        bbpWr(conn, 4, bbpRd(conn, 4) or Rt5390.BBP4_MAC_IF_CTRL)
        rf = rfRd(conn, 30); rfWr(conn, 30, setf(rf, Rt5390.RFCSR30_RX_VCM, 2))
    }

    /**
     * The kernel sends the three EEPROM LED words to the MCU at the end of rt2800_enable_radio.
     * 1.6.17 skipped them as an experiment while the words were still read from the wrong
     * addresses; they are sent again now with the validated words from the real addresses.
     */
    private fun mcuLedConfig(conn: UsbDeviceConnection) {
        // rt2800_enable_radio: the three LED words go to the MCU as arg0 = low byte, arg1 = high byte, token 0xff.
        mcuRequest(conn, MCU_LED_AG_CONF, 0xff, ledAg and 0xff, (ledAg ushr 8) and 0xff)
        mcuRequest(conn, MCU_LED_ACT_CONF, 0xff, ledAct and 0xff, (ledAct ushr 8) and 0xff)
        mcuRequest(conn, MCU_LED_LED_POLARITY, 0xff, ledPol and 0xff, (ledPol ushr 8) and 0xff)
        BeastDiag.log("RT3070: MCU LED config sent (kernel parity) ag=0x%04x act=0x%04x pol=0x%04x".format(ledAg, ledAct, ledPol))
    }

    /** rt2800_led_open_drain_enable. */
    private fun ledOpenDrainEnable(conn: UsbDeviceConnection) {
        val v = regRd(conn, Rt5390.OPT_14_CSR)
        regWr(conn, Rt5390.OPT_14_CSR, v or 0x01)
    }

    private fun rxFilterCal(conn: UsbDeviceConnection): Int {
        var rf24 = 0x07
        rfWr(conn, 24, rf24)
        bbpWr(conn, 4, setf(bbpRd(conn, 4), 0x18, 0))
        rfWr(conn, 31, setf(rfRd(conn, 31), 0x20, 0))
        rfWr(conn, 22, setf(rfRd(conn, 22), 0x01, 1))
        bbpWr(conn, 24, 0)
        var passband = 0
        var pIter = 100
        for (i in 0 until 100) { bbpWr(conn, 25, 0x90); sleep(1); passband = bbpRd(conn, 55); if (passband != 0) { pIter = i; break } }
        bbpWr(conn, 24, 0x06)
        var overtuned = 0
        var sIter = 100
        var lastStop = 0
        for (i in 0 until 100) {
            bbpWr(conn, 25, 0x90); sleep(1)
            val stopband = bbpRd(conn, 55)
            lastStop = stopband
            if (passband - stopband <= 0x16) { rf24++; if (passband - stopband == 0x16) overtuned++ } else { sIter = i; break }
            rfWr(conn, 24, rf24)
        }
        BeastDiag.log("RT3070: RX filter cal: passband=$passband after ${pIter + 1} tries, stopband=$lastStop after ${sIter + 1}, target=0x16, rfcsr24=0x%02x overtuned=$overtuned".format(rf24))
        if (overtuned != 0) rf24--
        rfWr(conn, 24, rf24)

        bbpWr(conn, 24, 0)
        rfWr(conn, 22, setf(rfRd(conn, 22), 0x01, 0))
        bbpWr(conn, 4, setf(bbpRd(conn, 4), 0x18, 0))
        return rf24
    }

    private fun normalModeSetup(conn: UsbDeviceConnection) {
        var rf = rfRd(conn, 17); rf = setf(rf, 0x08, 0); rf = setf(rf, 0x20, 1); rfWr(conn, 17, rf)
        rf = rfRd(conn, 27); rf = setf(rf, 0x03, if (revLtF) 3 else 0); rf = setf(rf, 0x04, 0); rf = setf(rf, 0x30, 0); rf = setf(rf, 0x40, 0); rfWr(conn, 27, rf)
    }

    private fun rfInitCal(conn: UsbDeviceConnection, reg: Int) {
        val v = rfRd(conn, reg); rfWr(conn, reg, v or 0x80); sleep(1); rfWr(conn, reg, v and 0x80.inv())
    }

    private fun configChannel(conn: UsbDeviceConnection, ch: Int) {
        if (chipId == 0x5390 || chipId == 0x5392) { configChannel5390(conn, ch); return }
        val idx = ch - 1
        rfWr(conn, 2, RF_N[idx])
        rfWr(conn, 3, setf(rfRd(conn, 3), 0x0f, RF_K[idx]))
        rfWr(conn, 6, setf(rfRd(conn, 6), 0x03, 2))
        rfWr(conn, 12, setf(rfRd(conn, 12), 0x1f, 0))
        rfWr(conn, 13, setf(rfRd(conn, 13), 0x1f, 0))
        var rf = rfRd(conn, 1)
        rf = setf(rf, 0x04, 0); rf = setf(rf, 0x10, 1); rf = setf(rf, 0x40, 1)
        rf = setf(rf, 0x08, 0); rf = setf(rf, 0x20, 1); rf = setf(rf, 0x80, 1)
        rfWr(conn, 1, rf)
        rfWr(conn, 23, setf(rfRd(conn, 23), 0x7f, freqOffset and 0x7f))
        rfWr(conn, 24, setf(rfRd(conn, 24), 0x7f, calBw20))
        rfWr(conn, 31, setf(rfRd(conn, 31), 0x7f, calBw20))
        rfWr(conn, 7, setf(rfRd(conn, 7), 0x01, 1))
        rf = rfRd(conn, 30); rfWr(conn, 30, rf or 0x80); sleep(1); rfWr(conn, 30, rf and 0x80.inv())

        bbpWr(conn, 82, 0x84); bbpWr(conn, 75, 0x50)
        run { var r = regRd(conn, TX_BAND_CFG); r = setf(r, 0x01, 0); r = setf(r, 0x02, 0); r = setf(r, 0x04, 1); regWr(conn, TX_BAND_CFG, r) }

        regWr(conn, TX_PIN_CFG, 0x02 or 0x100 or 0x200 or 0x10000 or 0x40000)
        bbpWr(conn, 4, setf(bbpRd(conn, 4), 0x18, 0))
        bbpWr(conn, 3, setf(bbpRd(conn, 3), 0x20, 0))
        sleep(1)
        regRd(conn, CH_IDLE_STA); regRd(conn, CH_BUSY_STA); regRd(conn, CH_BUSY_STA_SEC)
    }

    /**
     * rt2800_config_intf for monitor mode: program the MAC address and BSSID from the
     * efuse MAC. The kernel does this before the filter; we never did.
     */
    private fun configIntf(conn: UsbDeviceConnection) {
        val mac = efuseMac
        if (mac.size != 6) { BeastDiag.log("RT3070: no efuse MAC for MAC_ADDR_DW0/1 — skipped"); return }
        val dw0 = (mac[0].toInt() and 0xff) or ((mac[1].toInt() and 0xff) shl 8) or
            ((mac[2].toInt() and 0xff) shl 16) or ((mac[3].toInt() and 0xff) shl 24)
        val dw1 = (mac[4].toInt() and 0xff) or ((mac[5].toInt() and 0xff) shl 8)
        regWr(conn, MAC_ADDR_DW0, dw0); regWr(conn, MAC_ADDR_DW1, dw1)
        regWr(conn, MAC_BSSID_DW0, dw0); regWr(conn, MAC_BSSID_DW1, dw1)
        BeastDiag.log("RT3070: MAC_ADDR_DW0=0x%08x DW1=0x%08x set for monitor".format(
            regRd(conn, MAC_ADDR_DW0), regRd(conn, MAC_ADDR_DW1)))
    }

    private fun enableRx(conn: UsbDeviceConnection) {
        waitWpdma(conn)
        runCatching { configIntf(conn) }.onFailure { CrashGuard.record("configIntf", it) }
        // rt2800usb_enable_radio: RX_BULK_EN + TX_BULK_EN, agg timeout 128,
        // agg limit ((128 * 1024) / 1024) - 3 = 125, aggregation itself off.
        regWr(conn, USB_DMA_CFG, 0x00800000 or 0x00400000 or (125 shl 8) or 128)
        regWr(conn, MAC_SYS_CTRL, 0x04)
        sleep(50)
        regSet(conn, WPDMA_GLO_CFG, 0x01 or 0x04 or 0x40)
        regWr(conn, MAC_SYS_CTRL, 0x04 or 0x08)
        // Monitor wants everything the radio hears. On the RT5390 route the filter is opened
        // completely, CRC and PHY errors included: if the receiver hears only noise, a filter
        // that drops bad frames makes a live radio look like a silent endpoint.
        // Reference value: drop CRC and PHY errors, keep everything else. Energy is measured by
        // RX_STA_CNT0 now, which counts bad frames whether or not the MAC keeps them.
        // Kernel monitor value: FIF_FCSFAIL and FIF_PLCPFAIL are set while monitoring, so the
        // MAC keeps CRC-failed and PHY-failed frames instead of dropping them, and drops
        // duplicates instead. 0x90 = drop version errors + drop duplicates, keep the rest.
        regWr(conn, RX_FILTR_CFG, 0x00000090)
        regWr(conn, CH_TIME_CFG, 0x0000001f)
        BeastDiag.log("RT3070: regs USB_DMA=0x%08x WPDMA=0x%08x SYS_CTRL=0x%08x RXFILTR=0x%08x MAC_STATUS=0x%08x H2M=0x%08x".format(
            regRd(conn, USB_DMA_CFG), regRd(conn, WPDMA_GLO_CFG), regRd(conn, MAC_SYS_CTRL),
            regRd(conn, RX_FILTR_CFG), regRd(conn, MAC_STATUS_CFG), regRd(conn, H2M_MAILBOX_CSR)))
    }

    /** rt2800_mcu_request over the H2M mailbox: wait for ownership, then post command and token. */
    private fun mcuRequest(conn: UsbDeviceConnection, command: Int, token: Int, arg0: Int, arg1: Int) {
        var free = false
        for (i in 0 until 100) {
            if ((regRd(conn, H2M_MAILBOX_CSR) and 0xff000000.toInt()) == 0) { free = true; break }
            sleep(1)
        }
        if (!free) { BeastDiag.log("RT3070: MCU mailbox busy, cmd 0x%02x skipped".format(command)); return }
        val mbox = 0xff000000.toInt() or ((token and 0xff) shl 16) or (arg0 and 0xff) or ((arg1 and 0xff) shl 8)
        regWr(conn, H2M_MAILBOX_CSR, mbox)
        regWr(conn, HOST_CMD_CSR, command and 0xff)
    }

    private class RxState {
        var total = 0L; var bufs = 0L; var negs = 0L; var lastLog = 0L; var hopAt = 0L; var lastEmit = 0L; var hopIdx = 0
        var lastBusy = 0; var lastIdle = 0
        fun start() { val t = System.currentTimeMillis(); lastLog = t; hopAt = t; lastEmit = t }
    }

    private fun rxTick(conn: UsbDeviceConnection, now: Long, st: RxState,
                       onFrame: (List<RawObservation>) -> Unit, onStatus: (String) -> Unit) {
        if (now - st.lastLog > 3000) {
            val shown = sightings.values.filter { it.trusted() && now - it.lastSeen < REPORT_MS }
            val aps = shown.count { it.isAp }
            // RX statistics since the previous line. These counters are cleared on read, so the
            // value is the count itself, not a difference we compute. Non-zero crc/phy means the
            // receiver is hearing energy even when nothing decodes.
            val r0 = runCatching { regRd(conn, RX_STA_CNT0) }.getOrDefault(0)
            val r1 = runCatching { regRd(conn, RX_STA_CNT1) }.getOrDefault(0)
            BeastDiag.log("RT3070: RX ${st.bufs} bufs / ${st.total} B ch ${HOP[st.hopIdx]} | ${shown.size} live ($aps AP · ${shown.size - aps} client, ${sightings.size} tracked) | empty=${st.negs} | crc=${r0 and 0xffff} phy=${(r0 ushr 16) and 0xffff} falsecca=${r1 and 0xffff} plcp=${(r1 ushr 16) and 0xffff} | sig frames=$sigFrames raw0=[$sigRawMin..$sigRawMax] dbm=[$sigDbmMin..$sigDbmMax] | ${PmkidCapture.diag()}")
            sigRawMin = 999; sigRawMax = -999; sigDbmMin = 999; sigDbmMax = -999; sigFrames = 0
            st.lastLog = now
        }
        if (now - st.lastEmit > 2000) { emitSightings(onFrame); st.lastEmit = now }
        if (now - st.hopAt > UsbBeast.dwell(DWELL_MS)) {
            val ni = UsbBeast.nextHop(st.hopIdx, HOP)
            if (ni != st.hopIdx) { st.hopIdx = ni; runCatching { configChannel(conn, HOP[st.hopIdx]) } }
            val shown = sightings.values.filter { it.trusted() && now - it.lastSeen < REPORT_MS }
            val aps = shown.count { it.isAp }
            MonitorLive.push(onStatus, "RT3070", aps, shown.size - aps, HOP[st.hopIdx])
            st.hopAt = now
        }
    }

    private fun rxLoop(conn: UsbDeviceConnection, epRx: UsbEndpoint,
                       onFrame: (List<RawObservation>) -> Unit, onStatus: (String) -> Unit) {
        val nbuf = 24; val bufSz = 4096
        // One synchronous read before anything is queued: tells us whether the endpoint
        // delivers at all, separately from the async accounting.
        val probeBuf = ByteArray(bufSz)
        val probe = runCatching { conn.bulkTransfer(epRx, probeBuf, bufSz, 1500) }.getOrDefault(-99)
        BeastDiag.log("RT3070: RX probe bulkTransfer -> $probe B")
        if (probe > 0) runCatching { parseRxFrame(probeBuf, probe, HOP[0]) }
        // UsbRequest probe: separates "completed with 0 bytes" from "never completed".
        runCatching {
            val pr = UsbRequest()
            if (pr.initialize(conn, epRx)) {
                val pb = ByteBuffer.allocateDirect(bufSz); pb.clear()
                if (pr.queue(pb)) {
                    val done = try { conn.requestWait(2000L) } catch (e: TimeoutException) { null } catch (e: Exception) { null }
                    if (done == null) {
                        BeastDiag.log("RT3070: RX probe UsbRequest -> no completion in 2000 ms (endpoint silent)")
                        runCatching { pr.cancel() }
                    } else {
                        BeastDiag.log("RT3070: RX probe UsbRequest -> completed with ${pb.position()} B")
                    }
                }
                runCatching { pr.close() }
            }
        }
        val buffers = Array(nbuf) { ByteBuffer.allocateDirect(bufSz) }
        val reqs = ArrayList<UsbRequest>(nbuf)
        var initOk = true
        for (i in 0 until nbuf) {
            val r = UsbRequest()
            if (!r.initialize(conn, epRx)) { initOk = false; break }
            r.clientData = i; buffers[i].clear()
            if (!r.queue(buffers[i])) { initOk = false; break }
            reqs.add(r)
        }
        if (!initOk) {
            BeastDiag.log("RT3070: async RX unavailable (${reqs.size}/$nbuf) — synchronous RX")
            reqs.forEach { runCatching { it.cancel() }; runCatching { it.close() } }
            rxLoopSync(conn, epRx, onFrame, onStatus); return
        }
        BeastDiag.log("RT3070: async RX live — ${reqs.size}/$nbuf buffers in flight")
        val scratch = ByteArray(bufSz)
        val st = RxState().apply { start() }
        try {
            while (!stop) {
                val req = try { conn.requestWait(100L) } catch (e: TimeoutException) { null } catch (e: Exception) {
                    urbErr++
                    if (urbErr <= 3) BeastDiag.log("RT3070: RX URB error #$urbErr: ${e.javaClass.simpleName}: ${e.message}")
                    null
                }
                val now = System.currentTimeMillis()
                if (req != null) {
                    val idx = req.clientData as? Int ?: -1
                    if (idx in 0 until nbuf) {
                        val b = buffers[idx]
                        val n = b.position()
                        val parseLen = if (n in 1..bufSz) {
                            st.total += n; st.bufs++
                            b.rewind(); b.get(scratch, 0, n); n
                        } else 0

                        b.clear()
                        if (!runCatching { req.queue(b) }.getOrDefault(false)) {
                            runCatching { req.close() }
                            val nr = UsbRequest()
                            if (runCatching { nr.initialize(conn, epRx) }.getOrDefault(false)) {
                                nr.clientData = idx; b.clear()
                                if (runCatching { nr.queue(b) }.getOrDefault(false)) reqs[idx] = nr
                            }
                        }
                        if (parseLen > 0) runCatching { parseRxFrame(scratch, parseLen, HOP[st.hopIdx]) }
                    }
                }
                rxTick(conn, now, st, onFrame, onStatus)
            }
        } finally {
            reqs.forEach { runCatching { it.cancel() }; runCatching { it.close() } }
        }
        emitSightings(onFrame)
        BeastDiag.log("RT3070: RX loop stopped (${st.total} B, ${st.bufs} bufs, URB errors $urbErr)")
    }

    /**
     * MCU liveness that does not rest on the mailbox OWNER bit: the device-mode autorun word,
     * the mailbox status register, the host-interrupt source, and the raw mailbox word.
     */
    private fun mcuProbe(conn: UsbDeviceConnection, label: String) {
        val b = ByteArray(4)
        val n = runCatching { conn.controlTransfer(IN_VENDOR, DEVICE_MODE, USB_MODE_AUTORUN, 0, b, 4, 1000) }.getOrDefault(-1)
        val w1 = le32(b, 0)
        val b2 = ByteArray(4)
        val n2 = runCatching { conn.controlTransfer(IN_VENDOR, DEVICE_MODE, USB_MODE_AUTORUN, 0, b2, 4, 1000) }.getOrDefault(-1)
        val w2 = le32(b2, 0)
        BeastDiag.log("RT3070: MCU[$label] autorun rc=$n word=0x%08x | again rc=$n2 word=0x%08x | status=0x%08x int_src=0x%08x csr=0x%08x".format(
            w1, w2, regRd(conn, H2M_MAILBOX_STATUS), regRd(conn, H2M_INT_SRC), regRd(conn, H2M_MAILBOX_CSR)))
    }

    /**
     * Two seconds on one channel with no hopping, then read the RX statistics counters. They are
     * cleared on read, so a non-zero crc/phy count means the receiver is picking up energy and
     * a zero means it hears nothing at all - the question the busy/idle counters could not answer.
     */
    private fun energyProbe(conn: UsbDeviceConnection) {
        regRd(conn, RX_STA_CNT0); regRd(conn, RX_STA_CNT1); regRd(conn, TX_STA_CNT0)
        sleep(2000)
        val r0 = regRd(conn, RX_STA_CNT0); val r1 = regRd(conn, RX_STA_CNT1); val t0 = regRd(conn, TX_STA_CNT0)
        val c2 = regRd(conn, RX_STA_CNT2)
        BeastDiag.log("RT3070: ENERGY 2s ch ${HOP[0]} — crc_err=${r0 and 0xffff} phy_err=${(r0 ushr 16) and 0xffff} false_cca=${r1 and 0xffff} plcp_err=${(r1 ushr 16) and 0xffff} tx_fail=${t0 and 0xffff} dupli=${c2 and 0xffff} fifo_ovf=${(c2 ushr 16) and 0xffff}")
    }

    /**
     * Post the boot signal a second time and watch the mailbox at two points, so consumption is
     * visible as a change over time rather than as a single owner-bit read.
     */
    private fun secondBootProbe(conn: UsbDeviceConnection) {
        val before = regRd(conn, H2M_MAILBOX_CSR)
        mcuRequest(conn, MCU_BOOT_SIGNAL, 0, 0, 0)
        val at0 = regRd(conn, H2M_MAILBOX_CSR)
        sleep(20)
        val at20 = regRd(conn, H2M_MAILBOX_CSR)
        BeastDiag.log("RT3070: MCU[2nd boot] mailbox before=0x%08x at0ms=0x%08x at20ms=0x%08x | int_src=0x%08x status=0x%08x".format(
            before, at0, at20, regRd(conn, H2M_INT_SRC), regRd(conn, H2M_MAILBOX_STATUS)))
        mcuProbe(conn, "after 2nd boot signal")
    }

    /**
     * One-shot readback after the radio is enabled: proves the tune landed, shows whether the
     * USB DMA engine thinks it is armed, and reads the registers the RX chain needs.
     */
    private fun rxDiag(conn: UsbDeviceConnection) {
        val dma = regRd(conn, USB_DMA_CFG)
        BeastDiag.log("RT3070: DIAG USB_DMA=0x%08x rx_bulk=%d tx_bulk=%d agg_en=%d rx_busy=%d tx_busy=%d".format(
            dma, (dma ushr 22) and 1, (dma ushr 23) and 1, (dma ushr 21) and 1, (dma ushr 30) and 1, (dma ushr 31) and 1))
        BeastDiag.log("RT3070: DIAG WPDMA=0x%08x RXFILTR=0x%08x SYS_CTRL=0x%08x".format(
            regRd(conn, WPDMA_GLO_CFG), regRd(conn, RX_FILTR_CFG), regRd(conn, MAC_SYS_CTRL)))
        BeastDiag.log("RT3070: DIAG MAX_LEN=0x%08x PBF_CFG=0x%08x PBF_MAX_PCNT=0x%08x CH_TIME=0x%08x".format(
            regRd(conn, MAX_LEN_CFG), regRd(conn, PBF_CFG), regRd(conn, PBF_MAX_PCNT), regRd(conn, CH_TIME_CFG)))
        BeastDiag.log("RT3070: DIAG BBP 3=0x%02x 47=0x%02x 62=0x%02x 63=0x%02x 64=0x%02x 138=0x%02x".format(
            bbpRd(conn, 3), bbpRd(conn, 47), bbpRd(conn, 62), bbpRd(conn, 63), bbpRd(conn, 64), bbpRd(conn, 138)))
        BeastDiag.log("RT3070: DIAG RFCSR 1=0x%02x 2=0x%02x 8=0x%02x 9=0x%02x 11=0x%02x 23=0x%02x 30=0x%02x 38=0x%02x 39=0x%02x".format(
            rfRd(conn, 1), rfRd(conn, 2), rfRd(conn, 8), rfRd(conn, 9), rfRd(conn, 11),
            rfRd(conn, 23), rfRd(conn, 30), rfRd(conn, 38), rfRd(conn, 39)))
        BeastDiag.log("RT3070: DIAG channel-busy counter start: busy=0x%08x idle=0x%08x".format(
            regRd(conn, CH_BUSY_STA), regRd(conn, CH_IDLE_STA)))
    }

    /**
     * RX delivery lab. The receiver hears: RX_STA_CNT0 counts CRC errors, so the MAC is getting
     * frames, and nothing ever reaches the bulk IN endpoint. Each phase arms the USB DMA RX path
     * the way one of the reference drivers does it, runs six seconds on one channel, and logs the
     * bytes that arrived. Whichever phase produces bytes is the configuration this part wants.
     */
    private fun rxDeliveryLab(conn: UsbDeviceConnection, epRx: UsbEndpoint,
                              onFrame: (List<RawObservation>) -> Unit, onStatus: (String) -> Unit) {
        val phases = listOf(
            Triple("agg-off 1000ms", 0, 1000),
            Triple("agg-on 128/125 1000ms", 1, 1000),
            Triple("agg-on 32/64 1000ms", 2, 1000),
            Triple("agg-off 20ms", 3, 20)
        )
        val buf = ByteArray(3840)
        for ((label, mode, tmo) in phases) {
            if (stop) return
            runCatching { setRxAgg(conn, mode) }.onFailure { CrashGuard.record("setRxAgg", it) }
            CrashGuard.checkpoint("lab: $label")
            var bytes = 0; var bufs = 0; var negs = 0
            val end = System.currentTimeMillis() + 6000
            while (!stop && System.currentTimeMillis() < end) {
                val n = try { conn.bulkTransfer(epRx, buf, buf.size, tmo) } catch (e: Throwable) {
                    CrashGuard.record("lab bulkTransfer", e); -99
                }
                if (n > 0) { bytes += n; bufs++; runCatching { parseRxFrame(buf, n, HOP[0]) } } else negs++
            }
            val c2 = runCatching { regRd(conn, RX_STA_CNT2) }.getOrDefault(0)
            BeastDiag.log("RT3070: LAB $label — $bufs bufs / $bytes B, empty=$negs, dupli=${c2 and 0xffff} fifo_ovf=${(c2 ushr 16) and 0xffff}")
        }
        runCatching { setRxAgg(conn, 0) }.onFailure { CrashGuard.record("setRxAgg reset", it) }
    }

    private fun setRxAgg(conn: UsbDeviceConnection, mode: Int) {
        val v = when (mode) {
            1 -> 0x00800000 or 0x00400000 or (125 shl 8) or 128 or 0x00200000
            2 -> 0x00800000 or 0x00400000 or (64 shl 8) or 32 or 0x00200000
            else -> 0x00800000 or 0x00400000 or (125 shl 8) or 128
        }
        regWr(conn, USB_DMA_CFG, v)
        BeastDiag.log("RT3070: LAB USB_DMA_CFG=0x%08x readback=0x%08x".format(v, regRd(conn, USB_DMA_CFG)))
    }

    /**
     * Kismet android-pcap shape for the RT5390 route: one blocking bulkTransfer per iteration in
     * its own thread, 2500 B buffer, 1000 ms timeout, -1 simply means "nothing this second".
     * No UsbRequest, no requestWait, no queue bookkeeping: the async queue is the part of the
     * old path that could kill the process natively and leave no Java exception behind.
     */
    private fun rxLoopBlocking(conn: UsbDeviceConnection, epRx: UsbEndpoint,
                               onFrame: (List<RawObservation>) -> Unit, onStatus: (String) -> Unit) {
        val bufSz = 2500
        val buf = ByteArray(bufSz)
        val st = RxState().apply { start() }
        var firstXfer = true
        var parsedFirst = false
        var seen = 0
        BeastDiag.log("RT3070: blocking RX live — ${bufSz} B, 1000 ms timeout, ep 0x%02x".format(epRx.address))
        try {
            while (!stop) {
                if (firstXfer) CrashGuard.checkpoint("rx: before first bulkTransfer")
                val n = try {
                    conn.bulkTransfer(epRx, buf, bufSz, 1000)
                } catch (e: Throwable) {
                    CrashGuard.record("bulkTransfer", e)
                    BeastDiag.log("RT3070: bulkTransfer threw ${e.javaClass.simpleName}: ${e.message}")
                    -99
                }
                val now = System.currentTimeMillis()
                if (firstXfer) {
                    firstXfer = false
                    CrashGuard.checkpoint("rx: first bulkTransfer returned $n")
                    BeastDiag.log("RT3070: RX first bulkTransfer -> $n B")
                }
                if (n > 0) {
                    st.total += n; st.bufs++
                    if (seen < 10) { seen++; BeastDiag.log("RT3070: RX transfer #$seen -> $n B"); runCatching { dumpRxTransfer(buf, n, seen) } }
                    val parsed = runCatching { parseRxFrame(buf, n, HOP[st.hopIdx]) }
                    parsed.onFailure { CrashGuard.record("parseRxFrame", it) }
                    if (!parsedFirst && parsed.isSuccess) {
                        parsedFirst = true
                        CrashGuard.checkpoint("rx: first parse done ($n B)")
                        BeastDiag.log("RT3070: first frame parsed from $n B")
                    }
                } else {
                    st.negs++
                    if (st.negs == 1L) BeastDiag.log("RT3070: RX first empty transfer (n=$n) — continuing")
                }
                rxTick(conn, now, st, onFrame, onStatus)
            }
        } catch (e: Throwable) {
            CrashGuard.record("rxLoop", e)
            BeastDiag.log("RT3070: RX loop error — ${e.javaClass.simpleName}: ${e.message}")
        }
        emitSightings(onFrame)
        BeastDiag.log("RT3070: RX loop stopped (${st.total} B, ${st.bufs} bufs, empty=${st.negs})")
    }

    /**
     * Log only. Kernel layout: | RXINFO 4 | RXWI 16 | header+payload | RXD 4 |, rx_pkt_len (RXINFO low 16 bits)
     * covers RXWI..payload and excludes the RXD. Frames after the first are located by that length
     * rounded to 4, which is our inference of the aggregation layout, not something proven.
     */
    private fun dumpRxTransfer(b: ByteArray, n: Int, seq: Int) {
        val head = (0 until minOf(48, n)).joinToString("") { "%02x".format(b[it].toInt() and 0xff) }
        BeastDiag.log("RT3070: RXDUMP #$seq $n B first48=$head")
        var off = 0; var k = 0; val sb = StringBuilder()
        while (off + 4 <= n && k < 12) {
            val len = le32(b, off) and 0xffff
            if (len == 0 || off + 4 + len + 4 > n) {
                sb.append(" [stop at off=$off len=$len]"); break
            }
            val mpdu = if (len >= 16) (le32(b, off + 4) ushr 16) and 0xfff else -1
            val rxd = le32(b, off + 4 + len)
            val crc = (rxd ushr 8) and 1; val cipher = (rxd ushr 9) and 3; val dec = (rxd ushr 16) and 1; val plcpRssi = (rxd ushr 17) and 1
            val fc = if (len >= 16 + 2) "%02x%02x".format(b[off + 4 + 16].toInt() and 0xff, b[off + 4 + 17].toInt() and 0xff) else "-"
            sb.append(" f$k@$off{pkt_len=$len mpdu=$mpdu rxd=0x%08x crc=$crc cipherErr=$cipher dec=$dec plcpRssi=$plcpRssi fc=$fc}".format(rxd))
            k++
            off += (4 + len + 4 + 3) and 3.inv()
        }
        BeastDiag.log("RT3070: RXDUMP #$seq frames=$k:$sb")
    }

    private fun rxLoopSync(conn: UsbDeviceConnection, epRx: UsbEndpoint,
                           onFrame: (List<RawObservation>) -> Unit, onStatus: (String) -> Unit) {
        val buf = ByteArray(4096)
        val st = RxState().apply { start() }
        while (!stop) {
            val n = conn.bulkTransfer(epRx, buf, buf.size, 500)
            val now = System.currentTimeMillis()
            if (n > 0) { st.total += n; st.bufs++; runCatching { parseRxFrame(buf, n, HOP[st.hopIdx]) } }
            rxTick(conn, now, st, onFrame, onStatus)
        }
        emitSightings(onFrame)
        BeastDiag.log("RT3070: RX loop stopped (${st.total} B)")
    }

    private fun parseRxFrame(b: ByteArray, n: Int, ch: Int) {
        fun u8(i: Int) = b[i].toInt() and 0xff
        if (n < 4 + 16 + 24) return
        val rxPktLen = le32(b, 0) and 0xffff
        val rxwi = 4
        val mpduLen = (le32(b, rxwi) ushr 16) and 0xfff
        // The RXWI carries one AGC value per receive chain in word 2 (bytes 8, 9, 10). Reading only
        // the first one, and clamping the result, is what made every row show the same -20 dBm.
        val raw0 = b[rxwi + 8].toInt()
        val raw1 = b[rxwi + 9].toInt()
        val raw2 = b[rxwi + 10].toInt()
        val d = rxwi + 16
        val end = minOf(n, d + mpduLen)
        if (mpduLen < 24 || d + 24 > end) return

        val rxd = if (4 + rxPktLen + 4 <= n) le32(b, 4 + rxPktLen) else 0
        val crc = (rxd and 0x100) != 0

        val pad = if (rxd and 0x4000 != 0) 2 else 0
        val good = !crc
        val rssi = RxSignal.best(
            RxSignal.chain(raw0, rssiOff0, lnaGain),
            RxSignal.chain(raw1, rssiOff0, lnaGain),
            RxSignal.chain(raw2, rssiOff0, lnaGain),
        )
        if (RxSignal.known(rssi)) {
            sigFrames++
            if (raw0 < sigRawMin) sigRawMin = raw0
            if (raw0 > sigRawMax) sigRawMax = raw0
            if (rssi < sigDbmMin) sigDbmMin = rssi
            if (rssi > sigDbmMax) sigDbmMax = rssi
        }

        fun mac(at: Int) = (at until at + 6).joinToString(":") { "%02x".format(u8(it)) }
        fun isReal(m: String) = m != "ff:ff:ff:ff:ff:ff" && m != "00:00:00:00:00:00" &&
            !m.startsWith("01:00:5e") && !m.startsWith("33:33") && !m.startsWith("01:80:c2")
        fun readSsid(from: Int): String? {
            var i = from
            while (i + 2 <= end) {
                val tag = u8(i); val tl = u8(i + 1)
                if (i + 2 + tl > end) break
                if (tag == 0) return String(b, i + 2, tl, Charsets.UTF_8).trim()
                i += 2 + tl
            }
            return null
        }
        // Tag 3, the DS parameter set: one byte, the channel the network is really on. The hop
        // channel is only where the card happened to be listening when the beacon arrived.
        fun readDsChannel(from: Int): Int? {
            var i = from
            while (i + 2 <= end) {
                val tag = u8(i); val tl = u8(i + 1)
                if (i + 2 + tl > end) break
                if (tag == 3 && tl >= 1) return Channels.legal(u8(i + 2))
                i += 2 + tl
            }
            return null
        }
        fun touch(m: String, ap: Boolean, goodFrame: Boolean): Sighting? {
            if (!isReal(m)) return null
            val s = sightings.getOrPut(m) { Sighting(m, ap) }
            s.hits++; if (goodFrame) s.good = true
            if (rssi > s.rssi) s.rssi = rssi
            s.channel = ch; s.lastSeen = System.currentTimeMillis()
            return s
        }

        val fc = u8(d); val ftype = (fc shr 2) and 3; val sub = (fc shr 4) and 0xF
        val fc1 = u8(d + 1); val toDs = fc1 and 0x01; val fromDs = (fc1 shr 1) and 0x01
        val a1 = d + 4; val a2 = d + 10; val a3 = d + 16
        when (ftype) {
            0 -> when (sub) {
                8, 5 -> {
                    val ssid = readSsid(d + 36)
                    val dsCh = readDsChannel(d + 36)
                    if (good || cleanSsid(ssid)) touch(mac(a3), ap = true, goodFrame = good)?.let {
                        if (ssid != null && it.ssid == null) it.ssid = ssid
                        if (dsCh != null) it.channel = dsCh
                    }
                }
                4 -> {

                    // A probe request carries the name the device is looking for. That is the only
                    // name a passive receiver ever gets for a client, so it is kept: without this
                    // every device row was a MAC and nothing else.
                    val probed = readSsid(d + 24)
                    if (good && NotableDevices.isFlockWildcardProbe(mac(a2), probed))
                        touch(mac(a2), ap = true, goodFrame = true)?.let { it.flock = true }
                    if (good && captureClients) touch(mac(a2), ap = false, goodFrame = true)?.let { s ->
                        if (s.ssid == null && cleanSsid(probed)) s.ssid = probed
                    }
                }
                0, 1, 2, 3, 10, 11, 12 -> if (good && captureClients) touch(mac(a2), ap = false, goodFrame = true)?.let { it.bssid = mac(a3) }
            }
            2 -> {
                if (good) PmkidCapture.scan(b, d, end, pad, ch, if (RxSignal.known(rssi)) rssi else -128) { m -> sightings[m]?.ssid }
                if (good && captureClients) when {
                    toDs == 1 && fromDs == 0 -> touch(mac(a2), ap = false, goodFrame = true)?.let { it.bssid = mac(a1) }
                    toDs == 0 && fromDs == 1 -> touch(mac(a1), ap = false, goodFrame = true)?.let { it.bssid = mac(a2) }
                    toDs == 0 && fromDs == 0 -> { touch(mac(a2), ap = false, goodFrame = true)?.let { it.bssid = mac(a3) }; touch(mac(a1), ap = false, goodFrame = true) }
                    else -> touch(mac(a2), ap = false, goodFrame = true)
                }
            }
            1 -> if (good && captureClients && (sub == 11 || sub == 10)) touch(mac(a2), ap = false, goodFrame = true)
        }
    }

    private fun cleanSsid(s: String?): Boolean {
        if (s.isNullOrEmpty() || s.length > 32) return false
        return s.none { it.code == 0xFFFD || it.isISOControl() }
    }

    private fun emitSightings(onFrame: (List<RawObservation>) -> Unit) {
        val now = System.currentTimeMillis()
        UsbBeast.seenWindowMs = FRESH_MS
        UsbBeast.defaultDwellMs = DWELL_MS.toInt()
        val batch = sightings.values.filter { it.trusted() && now - it.lastSeen < FRESH_MS }.map { s ->
            val ch = Channels.legal(s.channel)
            RawObservation(
                key = s.mac,
                type = SignalType.WIFI,
                name = s.ssid,
                rssi = if (s.rssi <= -128) RxSignal.UNKNOWN else s.rssi,
                channel = ch,
                frequency = ch?.let { freqOf(it) },
                viaMonitor = true,
                wifiClient = !s.isAp,
                flockProbe = s.flock,
                bssid = s.bssid
            )
        }
        sightings.entries.removeAll { now - it.value.lastSeen > PRUNE_MS }
        if (batch.isNotEmpty()) onFrame(batch)
    }

    private fun readEeprom(conn: UsbDeviceConnection) {
        val ee = ByteArray(512)
        val efuse = (regRd(conn, EFUSE_CTRL) and 0x80000000.toInt()) != 0
        if (efuse) {
            var i = 0
            while (i < 256) {
                var reg = regRd(conn, EFUSE_CTRL)
                // rt2800_efuse_read: EFUSE_CTRL_ADDRESS_IN is FIELD32(0x03fe0000), MODE FIELD32(0x000000c0)
                // set to 0, KICK FIELD32(0x40000000). The old mask 0x03ff0000 started one bit low and
                // sent half the address, so every block after the first came from the wrong place.
                reg = setf(reg, 0x03fe0000, i)
                reg = setf(reg, 0x000000c0, 0)
                reg = setf(reg, 0x40000000, 1)
                regWr(conn, EFUSE_CTRL, reg)
                val end = System.currentTimeMillis() + 50
                while ((regRd(conn, EFUSE_CTRL) and 0x40000000) != 0 && System.currentTimeMillis() < end) sleep(1)
                val data = intArrayOf(0x059c, 0x0598, 0x0594, 0x0590)
                for (k in 0 until 4) {
                    val v = regRd(conn, data[k]); val o = (i + k * 2) * 2
                    if (o + 4 <= 512) putLe32(ee, o, v)
                }
                i += 8
            }
        } else {
            val n = conn.controlTransfer(IN_VENDOR, EEPROM_READ, 0, 0, ee, ee.size, 2000)
            if (n <= 0) BeastDiag.log("RT3070: EEPROM read returned $n — using defaults")
        }
        fun ew(word: Int) = (ee[word * 2].toInt() and 0xff) or ((ee[word * 2 + 1].toInt() and 0xff) shl 8)
        for (w in 0 until 256) eeWords[w] = ew(w)
        // The kernel's real word addresses (rt2800_eeprom_map, non-extended): NIC_CONF0 0x1a,
        // NIC_CONF1 0x1b, FREQ 0x1d, LED_AG_CONF 0x1e, LED_ACT_CONF 0x1f, LED_POLARITY 0x20,
        // LNA 0x22, RSSI_BG 0x23. The old code used the enum index as the address.
        // rt2800_validate_eeprom defaults for blank (0xffff) words are applied below.
        val n0 = eeWords[0x1a]
        rxChain = if (n0 == 0xffff) 2 else n0 and 0x000f
        txChain = if (n0 == 0xffff) 1 else (n0 ushr 4) and 0x000f
        val n1 = eeWords[0x1b]
        nicConf1 = if (n1 == 0xffff) 0 else n1
        val fw = eeWords[0x1d]
        freqOffset = if ((fw and 0x00ff) == 0x00ff) 0 else fw and 0x00ff
        if ((fw and 0xff00) == 0xff00) { ledAg = 0x5555; ledAct = 0x2221; ledPol = 0xa9f8 }
        else { ledAg = eeWords[0x1e]; ledAct = eeWords[0x1f]; ledPol = eeWords[0x20] }
        // EEPROM_LNA is "never validated" in the kernel and lna_gain is the unsigned 8-bit field.
        lnaGain = eeWords[0x22] and 0xff
        val ro = eeWords[0x23] and 0xff
        rssiOff0 = if (ro > 10) 0 else ro
        val mac = (0 until 6).joinToString(":") { "%02x".format(ee[4 + it].toInt() and 0xff) }
        efuseMac = ByteArray(6) { ee[4 + it] }
        BeastDiag.log("RT3070: EEPROM(${if (efuse) "efuse" else "93c46"}) MAC $mac")
        BeastDiag.log("RT3070: EEPROM raw: 0x00(chip)=0x%04x 0x01(ver)=0x%04x 0x1a(NIC0)=0x%04x 0x1b(NIC1)=0x%04x 0x1d(FREQ)=0x%04x 0x1e/1f/20(LED)=0x%04x/0x%04x/0x%04x 0x22(LNA)=0x%04x 0x23(RSSI_BG)=0x%04x"
            .format(eeWords[0], eeWords[1], eeWords[0x1a], eeWords[0x1b], eeWords[0x1d], eeWords[0x1e], eeWords[0x1f], eeWords[0x20], eeWords[0x22], eeWords[0x23]))
        BeastDiag.log("RT3070: EEPROM derived (kernel validation applied): rx_chain=$rxChain tx_chain=$txChain nic1=0x%04x ant_div=%d bt_coexist=%b freq_offset=0x%02x lna_gain=$lnaGain rssi_off0=$rssiOff0 led=0x%04x/0x%04x/0x%04x"
            .format(nicConf1, (nicConf1 ushr 11) and 3, btCoexist(), freqOffset, ledAg, ledAct, ledPol))
        BeastDiag.log("RT3070: EEPROM efuse blocks all-0xffff after word 0x18: %s".format((0x18 until 0x30).all { eeWords[it] == 0xffff }))
    }

    private var wrFail = 0
    private var rdFail = 0
    @Volatile var lastFailAt = 0
    @Volatile private var ops = 0
    private var failRun = 0
    private var urbErr = 0

    /** Called when a transfer fails: after a short run of failures the chip is gone. */
    private fun bumpFail() {
        failRun++
        if (failRun > 20) {
            throw IllegalStateException(
                "adapter stopped answering after $failRun failed transfers (last 0x%04x)".format(lastFailAt)
            )
        }
    }

    // ---------------------------------------------------------------- transmit test

    /**
     * What one deauth frame did, with the three outcomes kept apart.
     *
     * "USB took it", "the card reported a TX status", and "that status said success" are three
     * different facts, and collapsing them is how a dead transmit path looks like a working one.
     */
    data class TxOutcome(
        val usbBytes: Int,
        val sta: Long,
        val valid: Boolean,
        val success: Boolean,
        val channel: Int,
        val frames: Int,
        val line: String,
    )

    private fun macBytes(s: String): ByteArray? {
        val parts = s.trim().split(":", "-", ".")
        if (parts.size != 6) return null
        val out = ByteArray(6)
        for (i in 0 until 6) {
            val v = parts[i].toIntOrNull(16) ?: return null
            out[i] = (v and 0xff).toByte()
        }
        return out
    }

    /**
     * Send deauth frames on the channel the card is sitting on and read the chip's own answer.
     *
     * The frame is the standard 26-byte management frame: the AP's BSSID as source and BSSID,
     * broadcast as destination, reason 7. No ACK is asked for, because no station entry is
     * programmed; the status we read is the card's word on whether the frame left the radio.
     *
     * TX power is a placeholder. The real values come from the EEPROM per rate and per channel, and
     * this card's EEPROM did not read back cleanly, so a mid-range index is written and logged as a
     * placeholder. That is the most likely explanation for "sent, nobody heard".
     */
    fun txTest(channel: Int, bssid: String, frames: Int = 4): TxOutcome {
        val conn = txConn
        val ep = txEp
        if (conn == null || ep == null) {
            return TxOutcome(-1, 0, false, false, channel, 0,
                "مفيش قناة إرسال: الكارت مش شغال في المراقبة دلوقتي.")
        }
        val ap = macBytes(bssid) ?: return TxOutcome(-1, 0, false, false, channel, 0, "عنوان الشبكة مش مقروء.")

        val frame = ByteArray(26)
        frame[0] = 0xC0.toByte(); frame[1] = 0x00
        for (i in 0 until 6) frame[4 + i] = 0xFF.toByte()   // destination: broadcast
        for (i in 0 until 6) frame[10 + i] = ap[i]          // source: the AP, spoofed
        for (i in 0 until 6) frame[16 + i] = ap[i]          // bssid
        frame[24] = 7; frame[25] = 0                        // reason 7

        val txwi = 16
        val body = 4 + txwi + frame.size
        val pktLen = (body + 3) / 4 * 4
        val buf = ByteArray(pktLen + 4)

        // TXINFO word0: length, WIV (frame is not encrypted), QSEL 2.
        putLe32(buf, 0, (pktLen - 4) or (1 shl 24) or (2 shl 25))
        // TXWI word0: legacy CCK 1 Mbps (PHYMODE 0, MCS 0), no timestamp, no fragment.
        putLe32(buf, 4, 0)
        // TXWI word1: no ACK, no hardware sequence, no crypto entry, length, queue 0, entry 1.
        putLe32(buf, 8, 0x0000ff00 or (frame.size shl 16) or (1 shl 30))
        putLe32(buf, 12, 0)
        putLe32(buf, 16, 0)
        System.arraycopy(frame, 0, buf, 20, frame.size)

        val before = regRd(conn, TX_PWR_CFG_0)
        for (r in intArrayOf(TX_PWR_CFG_0, TX_PWR_CFG_0 + 4, TX_PWR_CFG_0 + 8, TX_PWR_CFG_0 + 12, TX_PWR_CFG_0 + 16)) {
            regWr(conn, r, 0x77777777)
        }
        BeastDiag.log("RT3070: TX test ch$channel — TX_PWR_CFG_0 was 0x%08x, placeholder written, readback 0x%08x"
            .format(before, regRd(conn, TX_PWR_CFG_0)))

        var sent = 0
        var bytes = -1
        for (i in 0 until frames.coerceIn(1, 8)) {
            bytes = runCatching { conn.bulkTransfer(ep, buf, buf.size, 200) }.getOrDefault(-1)
            if (bytes > 0) sent++
            Thread.sleep(30)
        }
        Thread.sleep(20)
        val sta = regRd(conn, TX_STA_FIFO).toLong() and 0xffffffffL
        val valid = (sta and 0x1L) != 0L
        val success = (sta and 0x20L) != 0L
        BeastDiag.log("RT3070: TX test done — frames=$sent usb=$bytes TX_STA_FIFO=0x%08x valid=$valid success=$success"
            .format(sta))

        val line = when {
            sent == 0 -> "الكارت ما قبلش الإرسال على USB (rc=$bytes). المشكلة في المسار نفسه، مش في الراديو."
            !valid -> "USB قبل $sent إطار، والكارت مدّاش أي حالة إرسال. الإطار ما دخلش مسار الإرسال — قوة الإرسال أو الديسكربتور."
            !success -> "الكارت بعت وقال إنه فشل (status=0x%08x). الإطار خرج ومحدش رد.".format(sta)
            else -> "الكارت بعت ونجح (status=0x%08x). مسار الإرسال شغال.".format(sta)
        }
        return TxOutcome(bytes, sta, valid, success, channel, sent, line)
    }

    private fun regWr(conn: UsbDeviceConnection, addr: Int, v: Int) {
        val b = ByteArray(4); putLe32(b, 0, v)
        ops++
        val rc = conn.controlTransfer(OUT_VENDOR, MULTI_WRITE, 0, addr, b, 4, 1000)
        if (rc < 0) {
            bumpFail()
            wrFail++
            lastFailAt = addr
            if (wrFail == 1 || wrFail % 25 == 0) BeastDiag.log("RT3070: write timeout #$wrFail at 0x%04x (rc=$rc)".format(addr))
        } else {
            failRun = 0
        }
    }

    private fun regRd(conn: UsbDeviceConnection, addr: Int): Int {
        val b = ByteArray(4)
        ops++
        val rc = conn.controlTransfer(IN_VENDOR, MULTI_READ, 0, addr, b, 4, 1000)
        if (rc != 4) {
            bumpFail()
            rdFail++
            lastFailAt = addr
            if (rdFail == 1 || rdFail % 25 == 0) BeastDiag.log("RT3070: read timeout #$rdFail at 0x%04x (rc=$rc)".format(addr))
            return 0
        }
        failRun = 0
        return le32(b, 0)
    }

    fun failures(): Pair<Int, Int> = wrFail to rdFail
    private fun regSet(conn: UsbDeviceConnection, addr: Int, bits: Int) = regWr(conn, addr, regRd(conn, addr) or bits)
    private fun regClear(conn: UsbDeviceConnection, addr: Int, bits: Int) = regWr(conn, addr, regRd(conn, addr) and bits.inv())
    private fun regRmw(conn: UsbDeviceConnection, addr: Int, mask: Int, v: Int) = regWr(conn, addr, setf(regRd(conn, addr), mask, v))

    private fun bbpBusy(conn: UsbDeviceConnection): Boolean {
        val end = System.currentTimeMillis() + 50
        do { if (regRd(conn, BBP_CSR_CFG) and 0x20000 == 0) return true; sleep(1) } while (System.currentTimeMillis() < end)
        return false
    }
    private fun bbpWr(conn: UsbDeviceConnection, reg: Int, v: Int) {
        if (!bbpBusy(conn)) return
        regWr(conn, BBP_CSR_CFG, (v and 0xff) or ((reg and 0xff) shl 8) or 0x20000 or 0x80000)
    }
    private fun bbpRd(conn: UsbDeviceConnection, reg: Int): Int {
        if (!bbpBusy(conn)) return 0
        regWr(conn, BBP_CSR_CFG, ((reg and 0xff) shl 8) or 0x20000 or 0x10000 or 0x80000)
        bbpBusy(conn)
        return regRd(conn, BBP_CSR_CFG) and 0xff
    }

    private fun rfBusy(conn: UsbDeviceConnection): Boolean {
        val end = System.currentTimeMillis() + 50
        do { if (regRd(conn, RF_CSR_CFG) and 0x20000 == 0) return true; sleep(1) } while (System.currentTimeMillis() < end)
        return false
    }
    private fun rfWr(conn: UsbDeviceConnection, reg: Int, v: Int) {
        if (!rfBusy(conn)) return
        regWr(conn, RF_CSR_CFG, (v and 0xff) or ((reg and 0x3f) shl 8) or 0x10000 or 0x20000)
    }
    private fun rfRd(conn: UsbDeviceConnection, reg: Int): Int {
        if (!rfBusy(conn)) return 0
        regWr(conn, RF_CSR_CFG, ((reg and 0x3f) shl 8) or 0x20000)
        rfBusy(conn)
        return regRd(conn, RF_CSR_CFG) and 0xff
    }

    private fun waitCsrReady(conn: UsbDeviceConnection): Boolean {
        val end = System.currentTimeMillis() + 1000
        do { val v = regRd(conn, MAC_CSR0); if (v != 0 && v != 0xffffffff.toInt()) return true; sleep(1) } while (System.currentTimeMillis() < end)
        return false
    }
    private fun waitWpdma(conn: UsbDeviceConnection): Boolean {
        val end = System.currentTimeMillis() + 1000
        do { if (regRd(conn, WPDMA_GLO_CFG) and 0x0a == 0) return true; sleep(10) } while (System.currentTimeMillis() < end)
        return false
    }
    private fun waitBbpRfReady(conn: UsbDeviceConnection) {
        val end = System.currentTimeMillis() + 1000
        while (regRd(conn, MAC_STATUS_CFG) and 0x3 != 0 && System.currentTimeMillis() < end) sleep(10)
    }

    private fun sh(mask: Int) = Integer.numberOfTrailingZeros(mask)
    private fun setf(reg: Int, mask: Int, v: Int) = (reg and mask.inv()) or ((v shl sh(mask)) and mask)
    private fun putLe32(b: ByteArray, i: Int, v: Int) { b[i] = v.toByte(); b[i+1] = (v ushr 8).toByte(); b[i+2] = (v ushr 16).toByte(); b[i+3] = (v ushr 24).toByte() }
    private fun le32(b: ByteArray, i: Int): Int = (b[i].toInt() and 0xff) or ((b[i+1].toInt() and 0xff) shl 8) or ((b[i+2].toInt() and 0xff) shl 16) or ((b[i+3].toInt() and 0xff) shl 24)
    private fun sleep(ms: Int) = try { Thread.sleep(ms.toLong()) } catch (_: InterruptedException) {}
}
