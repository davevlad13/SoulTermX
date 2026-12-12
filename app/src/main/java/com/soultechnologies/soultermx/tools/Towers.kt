package com.soultechnologies.soultermx.tools

/**
 * Items 65 and 68: the offline data, kept small on purpose.
 *
 * What is bundled: the Egyptian mobile network codes, the LTE and 5G band plan for those networks,
 * and twenty-five reference points with their coordinates so a sighting can be named by the nearest
 * city. What is not bundled: any per-tower database and any street map. The cards say both, because
 * a tower map that quietly means "nearest city" would be a lie about accuracy.
 */
object Towers {

    data class Operator(val mcc: Int, val mnc: Int, val name: String)

    val egypt = listOf(
        Operator(602, 1, "Vodafone مصر"),
        Operator(602, 2, "Orange مصر"),
        Operator(602, 3, "Etisalat مصر"),
        Operator(602, 4, "WE"),
    )

    /** LTE band from an EARFCN, using the standard band edges. */
    fun lteBand(earfcn: Int): Int? = when (earfcn) {
        in 0..599 -> 1
        in 600..1199 -> 2
        in 1200..1949 -> 3
        in 1950..2399 -> 4
        in 2400..2649 -> 5
        in 2750..3449 -> 7
        in 3450..3799 -> 8
        in 5010..5179 -> 12
        in 5180..5279 -> 13
        in 5280..5379 -> 14
        in 5730..5849 -> 17
        in 5850..5999 -> 18
        in 6000..6149 -> 19
        in 6150..6449 -> 20
        in 6450..6599 -> 21
        in 8040..8689 -> 25
        in 8690..9039 -> 26
        in 9210..9659 -> 28
        in 9770..9869 -> 30
        in 36200..36349 -> 34
        in 36350..36949 -> 35
        in 36950..37549 -> 36
        in 37550..37749 -> 37
        in 37750..38249 -> 38
        in 38250..38649 -> 39
        in 38650..39649 -> 40
        in 39650..41589 -> 41
        else -> null
    }

    fun operator(mcc: Int, mnc: Int): String =
        egypt.firstOrNull { it.mcc == mcc && it.mnc == mnc }?.name ?: "شبكة مش في الجدول ($mcc-$mnc)"

    data class City(val name: String, val lat: Double, val lon: Double)

    /** Twenty-five reference points, enough to name a sighting, not enough to draw a country. */
    val cities = listOf(
        City("القاهرة", 30.0444, 31.2357), City("الجيزة", 30.0131, 31.2089),
        City("الإسكندرية", 31.2001, 29.9187), City("بورسعيد", 31.2653, 32.3019),
        City("السويس", 29.9668, 32.5498), City("الإسماعيلية", 30.5965, 32.2715),
        City("دمياط", 31.4165, 31.8133), City("المنصورة", 31.0409, 31.3785),
        City("طنطا", 30.7865, 31.0004), City("الزقازيق", 30.5877, 31.5020),
        City("بنها", 30.4660, 31.1848), City("كفر الشيخ", 31.1107, 30.9388),
        City("دمنهور", 31.0341, 30.4682), City("شبين الكوم", 30.5503, 31.0090),
        City("الفيوم", 29.3084, 30.8428), City("بني سويف", 29.0661, 31.0994),
        City("المنيا", 28.1099, 30.7503), City("أسيوط", 27.1809, 31.1837),
        City("سوهاج", 26.5591, 31.6957), City("قنا", 26.1551, 32.7160),
        City("الأقصر", 25.6872, 32.6396), City("أسوان", 24.0889, 32.8998),
        City("الغردقة", 27.2579, 33.8116), City("شرم الشيخ", 27.9158, 34.3300),
        City("مرسى مطروح", 31.3543, 27.2373),
    )

    /** The nearest reference point, and how far away it is. */
    fun nearest(lat: Double, lon: Double): Pair<City, Double>? =
        cities.minByOrNull { Places.distanceM(it.lat, it.lon, lat, lon) }
            ?.let { it to Places.distanceM(it.lat, it.lon, lat, lon) }

    /** What the card says about coverage, in one sentence each. */
    fun coverageCell(): String =
        "المبني: أكواد شبكات مصر (602) وجدول نطاقات LTE، و٢٥ نقطة مرجعية للمدن. مش مبني: قاعدة بيانات أبراج فعلية، فالمكان اللي بيظهر هو أقرب مدينة مرجعية مش موقع البرج."

    fun coverageMap(): String =
        "المبني: نقاط المدن المرجعية ونقاط اللي شفتها انت. مش مبني: خرائط شوارع ولا صور أقمار — عشان الحجم. الرسم بياخد مكانه على القرص: صفر، لأنه محسوب من بيانات محفوظة عندك."
}
