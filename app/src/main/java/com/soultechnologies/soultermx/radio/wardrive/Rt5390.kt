/*
 * SoulTerm / GunzWave - RT5390 and RT5370 RF and BBP tables.
 * Ported from the Linux kernel rt2800lib.c (rt2800_init_rfcsr_5390,
 * rt2800_init_bbp_53xx, rt2800_normal_mode_setup_5xxx,
 * rt2800_led_open_drain_enable), GPL-2.0. Reference copy of the RF routine:
 * docs/rt5390-rf-init-reference.c. See THIRD-PARTY-NOTICES.md.
 */
package com.soultechnologies.soultermx.radio.wardrive

/** Register tables for the RT5390 family (RT5370 sticks report chip id 0x5390). */
internal object Rt5390 {

    /** Revision at which the "F" register variants apply. */
    const val REV_F = 0x0502

    /** Register/value pairs for rt2800_init_rfcsr_5390, revision and bus dependent. */
    fun rfTable(revGteF: Boolean, usb: Boolean): IntArray {
        val t = ArrayList<Int>(140)
        fun w(reg: Int, v: Int) { t.add(reg); t.add(v) }
        w(1, 0x0f); w(2, 0x80); w(3, 0x88); w(5, 0x10)
        w(6, if (revGteF) 0xe0 else 0xa0)
        w(7, 0x00); w(10, 0x53); w(11, 0x4a); w(12, 0x46); w(13, 0x9f)
        w(14, 0x00); w(15, 0x00); w(16, 0x00); w(18, 0x03); w(19, 0x00)
        w(20, 0x00); w(21, 0x00); w(22, 0x20); w(23, 0x00); w(24, 0x00)
        w(25, if (usb && revGteF) 0x80 else 0xc0)
        w(26, 0x00); w(27, 0x09); w(28, 0x00); w(29, 0x10)
        w(30, 0x10); w(31, 0x80); w(32, 0x80); w(33, 0x00); w(34, 0x07)
        w(35, 0x12); w(36, 0x00); w(37, 0x08); w(38, 0x85); w(39, 0x1b)
        w(40, 0x0b); w(41, 0xbb); w(42, 0xd2); w(43, 0x9a); w(44, 0x0e)
        w(45, 0xa2); w(46, if (revGteF) 0x73 else 0x7b); w(47, 0x00)
        w(48, 0x10); w(49, 0x94)
        w(52, 0x38); w(53, if (revGteF) 0x00 else 0x84); w(54, 0x78)
        w(55, 0x44); w(56, if (revGteF) 0x42 else 0x22); w(57, 0x80)
        w(58, 0x7f); w(59, 0x8f)
        w(60, 0x45)
        w(61, if (usb) (if (revGteF) 0xd1 else 0xdd) else (if (revGteF) 0xd5 else 0xb5))
        w(62, 0x00); w(63, 0x00)
        return t.toIntArray()
    }

    /** Register/value pairs for rt2800_init_bbp_53xx. */
    fun bbpTable(is5392: Boolean): IntArray {
        val t = ArrayList<Int>(80)
        fun w(reg: Int, v: Int) { t.add(reg); t.add(v) }
        w(31, 0x08)
        w(65, 0x2c); w(66, 0x38); w(68, 0x0b); w(69, 0x12); w(73, 0x13)
        w(75, 0x46); w(76, 0x28); w(77, 0x59); w(70, 0x0a)
        w(79, 0x13); w(80, 0x05); w(81, 0x33); w(82, 0x62); w(83, 0x7a)
        w(84, 0x9a); w(86, 0x38)
        if (is5392) w(88, 0x90)
        w(91, 0x04); w(92, 0x02)
        if (is5392) { w(95, 0x9a); w(98, 0x12) }
        w(103, 0xc0); w(104, 0x92); w(105, 0x3c)
        w(106, if (is5392) 0x12 else 0x03)
        w(128, 0x12)
        if (is5392) { w(134, 0xd0); w(135, 0xf6) }
        return t.toIntArray()
    }

    // Field masks, straight from rt2800.h.
    const val BBP138_RX_ADC1 = 0x02
    const val BBP138_TX_DAC1 = 0x20
    const val BBP4_MAC_IF_CTRL = 0x40
    const val RFCSR38_RX_LO1_EN = 0x20
    const val RFCSR39_RX_LO2_EN = 0x80
    const val RFCSR30_RX_VCM = 0x18
    const val OPT_14_CSR = 0x0114
    const val EEPROM_NIC_CONF0_RXPATH = 0x000f
    const val EEPROM_NIC_CONF0_TXPATH = 0x00f0
}
