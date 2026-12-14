package com.shriverde.amateurradioexamcoach.data

internal data class BandPrivilege(
    val band: String,
    val frequencies: String,
    val modes: String,
    val power: String = "1,500 W PEP",
    val details: String? = null,
)

// FCC 47 CFR §§ 97.301, 97.303, 97.305, 97.307 and 97.313.
// U.S. ITU Region 2 allocations, including the January 2026 amendment to the 60 m rules.
internal fun usAmateurBandPlan(element: LicenseElement): List<BandPrivilege> {
    val cw = "CW"
    val data = "CW, RTTY, data"
    val phone = "CW, phone, image"
    val mixed = "CW, phone, image, RTTY, data"
    val upper = "$mixed, MCW, spread spectrum, test"
    val pulse = "$upper, pulse"
    val technician = element == LicenseElement.TECHNICIAN
    val extra = element == LicenseElement.EXTRA
    val hf = if (technician) {
        listOf(
            BandPrivilege("80 m", "3.525–3.600 MHz", cw, "200 W PEP"),
            BandPrivilege("40 m", "7.025–7.125 MHz", cw, "200 W PEP"),
            BandPrivilege("15 m", "21.025–21.200 MHz", cw, "200 W PEP"),
            BandPrivilege("10 m", "28.000–28.300 MHz", data, "200 W PEP"),
            BandPrivilege("10 m", "28.300–28.500 MHz", "CW, SSB phone (J3E or R3E)", "200 W PEP"),
        )
    } else {
        listOf(
            BandPrivilege("2200 m", "135.7–137.8 kHz", mixed, "1,500 W PEP, 1 W EIRP", "See § 97.303(g) for coordination requirements."),
            BandPrivilege(
                "630 m", "472–479 kHz", mixed, "500 W PEP, 5 W EIRP",
                "1 W EIRP within 800 km of Russia in Alaska. See § 97.303(g) for coordination requirements.",
            ),
            BandPrivilege("160 m", "1.800–2.000 MHz", mixed),
            BandPrivilege("80 m", if (extra) "3.500–3.600 MHz" else "3.525–3.600 MHz", data),
            BandPrivilege("75 m", if (extra) "3.600–4.000 MHz" else "3.800–4.000 MHz", phone),
            BandPrivilege(
                "60 m", "5.3515–5.3665 MHz", "CW, phone, RTTY, data", "9.15 W ERP",
                "2.8 kHz maximum bandwidth. Convert transmitter PEP using antenna gain relative to a dipole.",
            ),
            BandPrivilege(
                "60 m", "5.332, 5.348, 5.373, 5.405 MHz (channel centers)",
                "CW, phone, RTTY, data", "100 W ERP",
                "2.8 kHz maximum bandwidth. CW uses the center frequency. For phone, data, and RTTY, the listed carriers in § 97.303(h) are 1.5 kHz lower.",
            ),
            BandPrivilege(
                "40 m", if (extra) "7.000–7.125 MHz" else "7.025–7.125 MHz", data,
                details = "Phone and image also permitted on 7.075–7.100 MHz west of 130° W or south of 20° N.",
            ),
            BandPrivilege("40 m", if (extra) "7.125–7.300 MHz" else "7.175–7.300 MHz", phone),
            BandPrivilege("30 m", "10.100–10.150 MHz", data, "200 W PEP"),
            BandPrivilege("20 m", if (extra) "14.000–14.150 MHz" else "14.025–14.150 MHz", data),
            BandPrivilege("20 m", if (extra) "14.150–14.350 MHz" else "14.225–14.350 MHz", phone),
            BandPrivilege("17 m", "18.068–18.110 MHz", data),
            BandPrivilege("17 m", "18.110–18.168 MHz", phone),
            BandPrivilege("15 m", if (extra) "21.000–21.200 MHz" else "21.025–21.200 MHz", data),
            BandPrivilege("15 m", if (extra) "21.200–21.450 MHz" else "21.275–21.450 MHz", phone),
            BandPrivilege("12 m", "24.890–24.930 MHz", data),
            BandPrivilege("12 m", "24.930–24.990 MHz", phone),
            BandPrivilege("10 m", "28.000–28.300 MHz", data),
            BandPrivilege("10 m", "28.300–29.700 MHz", phone),
        )
    }
    return hf + listOf(
        BandPrivilege("6 m", "50.000–50.100 MHz", cw),
        BandPrivilege("6 m", "50.100–51.000 MHz", "$mixed, MCW"),
        BandPrivilege("6 m", "51.000–54.000 MHz", "$mixed, MCW, test"),
        BandPrivilege("2 m", "144.000–144.100 MHz", cw),
        BandPrivilege("2 m", "144.100–148.000 MHz", "$mixed, MCW, test"),
        BandPrivilege(
            "1.25 m", "219–220 MHz", "Data", "50 W PEP",
            "Fixed point-to-point digital message forwarding only. See § 97.303(l).",
        ),
        BandPrivilege("1.25 m", "222–225 MHz", upper),
        BandPrivilege(
            "70 cm", "420–450 MHz", upper,
            details = "50 W PEP in certain military areas. 420–430 MHz is unavailable north of Line A.",
        ),
        BandPrivilege(
            "33 cm", "902–928 MHz", pulse,
            details = "50 W PEP within 241 km of White Sands Missile Range.",
        ),
        BandPrivilege("23 cm", "1240–1300 MHz", upper),
        BandPrivilege("13 cm", "2300–2310 and 2390–2450 MHz", pulse),
        BandPrivilege("5 cm", "5.650–5.925 GHz", pulse),
        BandPrivilege("3 cm", "10.0–10.5 GHz", pulse),
        BandPrivilege("1.2 cm", "24.00–24.25 GHz", pulse),
        BandPrivilege("6 mm", "47.0–47.2 GHz", pulse),
        BandPrivilege("4 mm", "76–81 GHz", pulse, "1,500 W PEP, 316 W peak EIRP"),
        BandPrivilege("2.5 mm", "122.25–123.00 GHz", pulse),
        BandPrivilege("2 mm", "134–141 GHz", pulse),
        BandPrivilege("1 mm", "241–250 GHz and above 275 GHz", pulse),
    )
}
