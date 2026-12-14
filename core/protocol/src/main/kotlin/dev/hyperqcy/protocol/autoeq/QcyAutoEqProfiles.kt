package dev.hyperqcy.protocol.autoeq

/**
 * AutoEq correction profiles for QCY models, bundled verbatim.
 *
 * Source: https://github.com/jaakkopasanen/AutoEq (MIT License), `results/` parametric
 * equaliser files. Each model names the measurement collection it came from; the curves
 * are redistributed as data under that MIT license. AutoEq is not affiliated with QCY.
 */
object QcyAutoEqProfiles {
    private data class Raw(val name: String, val source: String, val text: String)

    private val raw: List<Raw> = listOf(
        Raw(
            name = "QCY Crossky C30",
            source = "Regan Cipher · earbud",
            text = """
                Preamp: -6.7 dB
                Filter 1: ON LSC Fc 105 Hz Gain 6.1 dB Q 0.70
                Filter 2: ON PK Fc 5214 Hz Gain -9.2 dB Q 0.52
                Filter 3: ON PK Fc 2782 Hz Gain 5.5 dB Q 2.32
                Filter 4: ON PK Fc 1215 Hz Gain 3.0 dB Q 0.42
                Filter 5: ON PK Fc 115 Hz Gain 3.9 dB Q 2.51
                Filter 6: ON HSC Fc 10000 Hz Gain 1.3 dB Q 0.70
                Filter 7: ON PK Fc 221 Hz Gain -2.0 dB Q 2.92
                Filter 8: ON PK Fc 9853 Hz Gain -0.9 dB Q 2.38
                Filter 9: ON PK Fc 79 Hz Gain 0.6 dB Q 2.36
                Filter 10: ON PK Fc 406 Hz Gain 1.2 dB Q 4.02
            """.trimIndent(),
        ),
        Raw(
            name = "QCY G1",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -6.6 dB
                Filter 1: ON LSC Fc 105 Hz Gain -4.1 dB Q 0.70
                Filter 2: ON PK Fc 137 Hz Gain -4.5 dB Q 0.71
                Filter 3: ON PK Fc 7261 Hz Gain 4.2 dB Q 0.18
                Filter 4: ON PK Fc 1880 Hz Gain 0.0 dB Q 2.36
                Filter 5: ON PK Fc 1207 Hz Gain -1.4 dB Q 0.77
                Filter 6: ON HSC Fc 10000 Hz Gain 3.4 dB Q 0.70
                Filter 7: ON PK Fc 6527 Hz Gain -3.6 dB Q 1.93
                Filter 8: ON PK Fc 4666 Hz Gain 2.5 dB Q 1.74
                Filter 9: ON PK Fc 2875 Hz Gain -1.1 dB Q 3.86
                Filter 10: ON PK Fc 9215 Hz Gain 1.2 dB Q 5.80
            """.trimIndent(),
        ),
        Raw(
            name = "QCY H3",
            source = "Regan Cipher · over-ear",
            text = """
                Preamp: -4.5 dB
                Filter 1: ON LSC Fc 105 Hz Gain 5.7 dB Q 0.70
                Filter 2: ON PK Fc 77 Hz Gain -11.7 dB Q 0.63
                Filter 3: ON PK Fc 1237 Hz Gain 5.3 dB Q 0.46
                Filter 4: ON PK Fc 2684 Hz Gain -10.2 dB Q 2.04
                Filter 5: ON PK Fc 3663 Hz Gain 4.8 dB Q 3.62
                Filter 6: ON HSC Fc 10000 Hz Gain 4.5 dB Q 0.70
                Filter 7: ON PK Fc 238 Hz Gain 2.2 dB Q 2.07
                Filter 8: ON PK Fc 139 Hz Gain -1.9 dB Q 2.46
                Filter 9: ON PK Fc 8036 Hz Gain -2.6 dB Q 2.64
                Filter 10: ON PK Fc 775 Hz Gain -1.9 dB Q 3.89
            """.trimIndent(),
        ),
        Raw(
            name = "QCY H3 (ANC on)",
            source = "Regan Cipher · over-ear",
            text = """
                Preamp: -6.1 dB
                Filter 1: ON LSC Fc 105 Hz Gain 10.0 dB Q 0.70
                Filter 2: ON PK Fc 57 Hz Gain -14.5 dB Q 0.57
                Filter 3: ON PK Fc 1214 Hz Gain 6.7 dB Q 1.29
                Filter 4: ON PK Fc 2682 Hz Gain -8.8 dB Q 2.41
                Filter 5: ON PK Fc 3853 Hz Gain 4.9 dB Q 2.21
                Filter 6: ON HSC Fc 10000 Hz Gain 2.1 dB Q 0.70
                Filter 7: ON PK Fc 132 Hz Gain -3.3 dB Q 1.51
                Filter 8: ON PK Fc 220 Hz Gain 4.6 dB Q 2.67
                Filter 9: ON PK Fc 7696 Hz Gain -2.3 dB Q 3.36
                Filter 10: ON PK Fc 67 Hz Gain 2.1 dB Q 3.38
            """.trimIndent(),
        ),
        Raw(
            name = "QCY H3 Pro (ANC off)",
            source = "Regan Cipher · over-ear",
            text = """
                Preamp: -4.9 dB
                Filter 1: ON LSC Fc 105 Hz Gain -0.5 dB Q 0.70
                Filter 2: ON PK Fc 48 Hz Gain -7.7 dB Q 0.68
                Filter 3: ON PK Fc 7994 Hz Gain 3.3 dB Q 1.21
                Filter 4: ON PK Fc 969 Hz Gain 5.3 dB Q 2.82
                Filter 5: ON PK Fc 1565 Hz Gain -3.9 dB Q 3.06
                Filter 6: ON HSC Fc 10000 Hz Gain -1.7 dB Q 0.70
                Filter 7: ON PK Fc 290 Hz Gain -1.8 dB Q 3.50
                Filter 8: ON PK Fc 3739 Hz Gain 2.9 dB Q 5.44
                Filter 9: ON PK Fc 2885 Hz Gain -2.0 dB Q 3.83
                Filter 10: ON PK Fc 145 Hz Gain 1.2 dB Q 2.76
            """.trimIndent(),
        ),
        Raw(
            name = "QCY H3 Pro (ANC on)",
            source = "Regan Cipher · over-ear",
            text = """
                Preamp: -3.7 dB
                Filter 1: ON LSC Fc 105 Hz Gain -2.9 dB Q 0.70
                Filter 2: ON PK Fc 8765 Hz Gain 3.7 dB Q 2.13
                Filter 3: ON PK Fc 2793 Hz Gain -4.7 dB Q 2.41
                Filter 4: ON PK Fc 551 Hz Gain 3.8 dB Q 2.57
                Filter 5: ON PK Fc 1489 Hz Gain -4.0 dB Q 4.35
                Filter 6: ON HSC Fc 10000 Hz Gain -2.8 dB Q 0.70
                Filter 7: ON PK Fc 1014 Hz Gain 1.8 dB Q 3.65
                Filter 8: ON PK Fc 4950 Hz Gain -3.9 dB Q 6.00
                Filter 9: ON PK Fc 344 Hz Gain -0.9 dB Q 2.31
                Filter 10: ON PK Fc 4017 Hz Gain 2.5 dB Q 6.00
            """.trimIndent(),
        ),
        Raw(
            name = "QCY HT05 Melobuds",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -5.3 dB
                Filter 1: ON LSC Fc 105 Hz Gain 8.0 dB Q 0.70
                Filter 2: ON PK Fc 54 Hz Gain -8.5 dB Q 0.65
                Filter 3: ON PK Fc 4911 Hz Gain 3.2 dB Q 2.38
                Filter 4: ON PK Fc 1497 Hz Gain -1.3 dB Q 2.14
                Filter 5: ON PK Fc 10000 Hz Gain 1.6 dB Q 1.37
                Filter 6: ON HSC Fc 10000 Hz Gain -0.9 dB Q 0.70
                Filter 7: ON PK Fc 200 Hz Gain 0.7 dB Q 1.83
                Filter 8: ON PK Fc 115 Hz Gain -0.6 dB Q 1.99
                Filter 9: ON PK Fc 795 Hz Gain 0.5 dB Q 2.57
                Filter 10: ON PK Fc 3088 Hz Gain -0.6 dB Q 3.79
            """.trimIndent(),
        ),
        Raw(
            name = "QCY HT05 Melobuds (ANC off)",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -3.2 dB
                Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
                Filter 2: ON PK Fc 232 Hz Gain 1.2 dB Q 0.54
                Filter 3: ON PK Fc 53 Hz Gain -5.9 dB Q 0.56
                Filter 4: ON PK Fc 2068 Hz Gain -0.9 dB Q 1.30
                Filter 5: ON PK Fc 9579 Hz Gain 1.8 dB Q 3.08
                Filter 6: ON HSC Fc 10000 Hz Gain -1.4 dB Q 0.70
                Filter 7: ON PK Fc 4281 Hz Gain 2.6 dB Q 3.80
                Filter 8: ON PK Fc 5721 Hz Gain -1.8 dB Q 4.75
                Filter 9: ON PK Fc 3074 Hz Gain -1.1 dB Q 3.76
                Filter 10: ON PK Fc 808 Hz Gain 0.3 dB Q 3.03
            """.trimIndent(),
        ),
        Raw(
            name = "QCY HT05 Melobuds (ANC on)",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -2.6 dB
                Filter 1: ON LSC Fc 105 Hz Gain 4.3 dB Q 0.70
                Filter 2: ON PK Fc 52 Hz Gain -4.9 dB Q 0.63
                Filter 3: ON PK Fc 1014 Hz Gain 1.5 dB Q 1.06
                Filter 4: ON PK Fc 9522 Hz Gain 2.4 dB Q 2.48
                Filter 5: ON PK Fc 5351 Hz Gain -3.5 dB Q 3.98
                Filter 6: ON HSC Fc 10000 Hz Gain -1.3 dB Q 0.70
                Filter 7: ON PK Fc 3244 Hz Gain -2.0 dB Q 4.08
                Filter 8: ON PK Fc 2211 Hz Gain 1.1 dB Q 2.41
                Filter 9: ON PK Fc 455 Hz Gain -1.0 dB Q 2.28
                Filter 10: ON PK Fc 694 Hz Gain 0.6 dB Q 2.43
            """.trimIndent(),
        ),
        Raw(
            name = "QCY HT07 Arcbuds",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -6.3 dB
                Filter 1: ON LSC Fc 105 Hz Gain 10.9 dB Q 0.70
                Filter 2: ON PK Fc 9299 Hz Gain 6.8 dB Q 2.73
                Filter 3: ON PK Fc 53 Hz Gain -12.7 dB Q 0.36
                Filter 4: ON PK Fc 209 Hz Gain 4.5 dB Q 1.03
                Filter 5: ON PK Fc 789 Hz Gain 1.6 dB Q 3.15
                Filter 6: ON HSC Fc 10000 Hz Gain 5.0 dB Q 0.70
                Filter 7: ON PK Fc 3097 Hz Gain -1.6 dB Q 3.74
                Filter 8: ON PK Fc 9277 Hz Gain -3.1 dB Q 5.69
                Filter 9: ON PK Fc 5241 Hz Gain -2.2 dB Q 6.00
                Filter 10: ON PK Fc 4274 Hz Gain 1.2 dB Q 4.54
            """.trimIndent(),
        ),
        Raw(
            name = "QCY HT10 AilyBuds Pro+ (ANC off)",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -6.5 dB
                Filter 1: ON LSC Fc 105 Hz Gain 6.7 dB Q 0.70
                Filter 2: ON PK Fc 828 Hz Gain -3.1 dB Q 0.24
                Filter 3: ON PK Fc 3908 Hz Gain 7.7 dB Q 1.15
                Filter 4: ON PK Fc 95 Hz Gain -4.9 dB Q 0.97
                Filter 5: ON PK Fc 224 Hz Gain 3.8 dB Q 1.72
                Filter 6: ON HSC Fc 10000 Hz Gain 5.2 dB Q 0.70
                Filter 7: ON PK Fc 8858 Hz Gain -2.3 dB Q 4.20
                Filter 8: ON PK Fc 981 Hz Gain 1.1 dB Q 3.39
                Filter 9: ON PK Fc 2035 Hz Gain -0.5 dB Q 2.65
                Filter 10: ON PK Fc 649 Hz Gain -0.7 dB Q 2.97
            """.trimIndent(),
        ),
        Raw(
            name = "QCY HT10 AilyBuds Pro+ (ANC on)",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -6.5 dB
                Filter 1: ON LSC Fc 105 Hz Gain 7.1 dB Q 0.70
                Filter 2: ON PK Fc 83 Hz Gain -7.3 dB Q 0.90
                Filter 3: ON PK Fc 4626 Hz Gain 5.4 dB Q 1.29
                Filter 4: ON PK Fc 559 Hz Gain -3.6 dB Q 1.09
                Filter 5: ON PK Fc 3296 Hz Gain 3.3 dB Q 3.20
                Filter 6: ON HSC Fc 10000 Hz Gain 5.1 dB Q 0.70
                Filter 7: ON PK Fc 1737 Hz Gain -0.8 dB Q 1.64
                Filter 8: ON PK Fc 217 Hz Gain 1.9 dB Q 2.73
                Filter 9: ON PK Fc 138 Hz Gain -1.1 dB Q 2.57
                Filter 10: ON PK Fc 356 Hz Gain -0.5 dB Q 2.36
            """.trimIndent(),
        ),
        Raw(
            name = "QCY MeloBuds Pro",
            source = "DHRME · in-ear",
            text = """
                Preamp: -6.5 dB
                Filter 1: ON LSC Fc 105 Hz Gain 15.8 dB Q 0.70
                Filter 2: ON PK Fc 45 Hz Gain -17.2 dB Q 0.31
                Filter 3: ON PK Fc 223 Hz Gain 6.7 dB Q 1.28
                Filter 4: ON PK Fc 543 Hz Gain -2.3 dB Q 1.95
                Filter 5: ON PK Fc 828 Hz Gain 2.2 dB Q 1.15
                Filter 6: ON HSC Fc 10000 Hz Gain 6.5 dB Q 0.70
                Filter 7: ON PK Fc 9004 Hz Gain 3.7 dB Q 2.34
                Filter 8: ON PK Fc 5309 Hz Gain -2.2 dB Q 5.20
                Filter 9: ON PK Fc 3051 Hz Gain -1.6 dB Q 3.29
                Filter 10: ON PK Fc 2057 Hz Gain 1.2 dB Q 2.86
            """.trimIndent(),
        ),
        Raw(
            name = "QCY Melobuds Pro (ANC off)",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -6.1 dB
                Filter 1: ON LSC Fc 105 Hz Gain 17.0 dB Q 0.70
                Filter 2: ON PK Fc 52 Hz Gain -17.9 dB Q 0.34
                Filter 3: ON PK Fc 225 Hz Gain 8.2 dB Q 1.07
                Filter 4: ON PK Fc 5053 Hz Gain -3.2 dB Q 3.94
                Filter 5: ON PK Fc 830 Hz Gain 2.1 dB Q 2.71
                Filter 6: ON HSC Fc 10000 Hz Gain 6.1 dB Q 0.70
                Filter 7: ON PK Fc 3247 Hz Gain -1.5 dB Q 2.63
                Filter 8: ON PK Fc 20 Hz Gain -0.5 dB Q 3.34
                Filter 9: ON PK Fc 576 Hz Gain 0.3 dB Q 2.16
                Filter 10: ON PK Fc 23 Hz Gain 1.1 dB Q 5.98
            """.trimIndent(),
        ),
        Raw(
            name = "QCY Melobuds Pro (ANC on)",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -6.6 dB
                Filter 1: ON LSC Fc 105 Hz Gain 20.0 dB Q 0.70
                Filter 2: ON PK Fc 47 Hz Gain -19.7 dB Q 0.31
                Filter 3: ON PK Fc 221 Hz Gain 8.2 dB Q 1.30
                Filter 4: ON PK Fc 5316 Hz Gain 7.4 dB Q 0.18
                Filter 5: ON PK Fc 4278 Hz Gain -10.6 dB Q 0.62
                Filter 6: ON HSC Fc 10000 Hz Gain 2.9 dB Q 0.70
                Filter 7: ON PK Fc 828 Hz Gain 1.2 dB Q 3.32
                Filter 8: ON PK Fc 533 Hz Gain -0.9 dB Q 2.35
                Filter 9: ON PK Fc 9514 Hz Gain -1.3 dB Q 3.49
                Filter 10: ON PK Fc 5332 Hz Gain -1.4 dB Q 6.00
            """.trimIndent(),
        ),
        Raw(
            name = "QCY T12 ANC2",
            source = "Filk · in-ear",
            text = """
                Preamp: -5.4 dB
                Filter 1: ON LSC Fc 105 Hz Gain 11.5 dB Q 0.70
                Filter 2: ON PK Fc 64 Hz Gain -11.0 dB Q 0.31
                Filter 3: ON PK Fc 206 Hz Gain 5.0 dB Q 1.34
                Filter 4: ON PK Fc 396 Hz Gain 2.6 dB Q 0.34
                Filter 5: ON PK Fc 5295 Hz Gain -4.3 dB Q 1.72
                Filter 6: ON HSC Fc 10000 Hz Gain -2.8 dB Q 0.70
                Filter 7: ON PK Fc 8954 Hz Gain 1.3 dB Q 5.46
                Filter 8: ON PK Fc 5814 Hz Gain 1.3 dB Q 6.00
                Filter 9: ON PK Fc 5185 Hz Gain -0.9 dB Q 6.00
                Filter 10: ON PK Fc 1272 Hz Gain -0.3 dB Q 3.37
            """.trimIndent(),
        ),
        Raw(
            name = "QCY T13",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -6.7 dB
                Filter 1: ON LSC Fc 105 Hz Gain 2.8 dB Q 0.70
                Filter 2: ON PK Fc 6135 Hz Gain 7.0 dB Q 1.92
                Filter 3: ON PK Fc 8749 Hz Gain -4.7 dB Q 1.73
                Filter 4: ON PK Fc 4215 Hz Gain 5.1 dB Q 3.04
                Filter 5: ON PK Fc 54 Hz Gain -9.6 dB Q 0.40
                Filter 6: ON HSC Fc 10000 Hz Gain -0.7 dB Q 0.70
                Filter 7: ON PK Fc 685 Hz Gain 2.1 dB Q 0.93
                Filter 8: ON PK Fc 255 Hz Gain -2.1 dB Q 1.04
                Filter 9: ON PK Fc 152 Hz Gain 2.7 dB Q 3.46
                Filter 10: ON PK Fc 2679 Hz Gain -1.2 dB Q 4.57
            """.trimIndent(),
        ),
        Raw(
            name = "QCY T13 ANC2 (ANC on)",
            source = "Filk · in-ear",
            text = """
                Preamp: -5.4 dB
                Filter 1: ON LSC Fc 105 Hz Gain 11.5 dB Q 0.70
                Filter 2: ON PK Fc 64 Hz Gain -11.0 dB Q 0.31
                Filter 3: ON PK Fc 206 Hz Gain 5.0 dB Q 1.34
                Filter 4: ON PK Fc 396 Hz Gain 2.6 dB Q 0.34
                Filter 5: ON PK Fc 5295 Hz Gain -4.3 dB Q 1.72
                Filter 6: ON HSC Fc 10000 Hz Gain -2.8 dB Q 0.70
                Filter 7: ON PK Fc 8954 Hz Gain 1.3 dB Q 5.46
                Filter 8: ON PK Fc 5814 Hz Gain 1.3 dB Q 6.00
                Filter 9: ON PK Fc 5185 Hz Gain -0.9 dB Q 6.00
                Filter 10: ON PK Fc 1272 Hz Gain -0.3 dB Q 3.37
            """.trimIndent(),
        ),
        Raw(
            name = "QCY T16",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -4.9 dB
                Filter 1: ON LSC Fc 105 Hz Gain -1.5 dB Q 0.70
                Filter 2: ON PK Fc 5650 Hz Gain 3.5 dB Q 2.61
                Filter 3: ON PK Fc 89 Hz Gain -5.4 dB Q 0.37
                Filter 4: ON PK Fc 2613 Hz Gain 3.2 dB Q 0.59
                Filter 5: ON PK Fc 68 Hz Gain 1.1 dB Q 2.08
                Filter 6: ON HSC Fc 10000 Hz Gain -5.8 dB Q 0.70
                Filter 7: ON PK Fc 9640 Hz Gain 2.6 dB Q 2.28
                Filter 8: ON PK Fc 743 Hz Gain 0.5 dB Q 2.19
                Filter 9: ON PK Fc 322 Hz Gain -0.7 dB Q 2.01
                Filter 10: ON PK Fc 206 Hz Gain 1.0 dB Q 3.79
            """.trimIndent(),
        ),
        Raw(
            name = "QCY T17",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -4.5 dB
                Filter 1: ON LSC Fc 105 Hz Gain 1.1 dB Q 0.70
                Filter 2: ON PK Fc 5094 Hz Gain 4.5 dB Q 4.09
                Filter 3: ON PK Fc 56 Hz Gain -3.5 dB Q 0.88
                Filter 4: ON PK Fc 297 Hz Gain -1.6 dB Q 2.10
                Filter 5: ON PK Fc 748 Hz Gain 1.1 dB Q 0.99
                Filter 6: ON HSC Fc 10000 Hz Gain -4.2 dB Q 0.70
                Filter 7: ON PK Fc 8231 Hz Gain -2.7 dB Q 1.88
                Filter 8: ON PK Fc 6031 Hz Gain 3.1 dB Q 5.30
                Filter 9: ON PK Fc 2120 Hz Gain 1.5 dB Q 2.51
                Filter 10: ON PK Fc 2987 Hz Gain -1.9 dB Q 4.25
            """.trimIndent(),
        ),
        Raw(
            name = "QCY T18",
            source = "Harpo · in-ear",
            text = """
                Preamp: -5.3 dB
                Filter 1: ON LSC Fc 105 Hz Gain 0.9 dB Q 0.70
                Filter 2: ON PK Fc 5274 Hz Gain 3.2 dB Q 0.18
                Filter 3: ON PK Fc 6457 Hz Gain -8.0 dB Q 2.12
                Filter 4: ON PK Fc 105 Hz Gain -2.8 dB Q 1.62
                Filter 5: ON PK Fc 3324 Hz Gain -3.3 dB Q 2.71
                Filter 6: ON HSC Fc 10000 Hz Gain 3.8 dB Q 0.70
                Filter 7: ON PK Fc 211 Hz Gain 1.3 dB Q 3.91
                Filter 8: ON PK Fc 8471 Hz Gain -1.5 dB Q 3.12
                Filter 9: ON PK Fc 60 Hz Gain -0.3 dB Q 1.76
                Filter 10: ON PK Fc 1295 Hz Gain -0.4 dB Q 2.98
            """.trimIndent(),
        ),
        Raw(
            name = "QCY T18 (Regan Cipher)",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -3.4 dB
                Filter 1: ON LSC Fc 105 Hz Gain 4.4 dB Q 0.70
                Filter 2: ON PK Fc 1405 Hz Gain 1.9 dB Q 0.18
                Filter 3: ON PK Fc 75 Hz Gain -5.0 dB Q 0.60
                Filter 4: ON PK Fc 6414 Hz Gain -4.6 dB Q 2.83
                Filter 5: ON PK Fc 3317 Hz Gain -2.9 dB Q 2.89
                Filter 6: ON HSC Fc 10000 Hz Gain 2.6 dB Q 0.70
                Filter 7: ON PK Fc 204 Hz Gain 2.3 dB Q 3.42
                Filter 8: ON PK Fc 135 Hz Gain -1.2 dB Q 2.40
                Filter 9: ON PK Fc 483 Hz Gain -0.8 dB Q 1.60
                Filter 10: ON PK Fc 2018 Hz Gain 0.7 dB Q 3.13
            """.trimIndent(),
        ),
        Raw(
            name = "QCY T20",
            source = "Regan Cipher · in-ear",
            text = """
                Preamp: -6.2 dB
                Filter 1: ON LSC Fc 105 Hz Gain 5.8 dB Q 0.70
                Filter 2: ON PK Fc 8549 Hz Gain -14.9 dB Q 0.92
                Filter 3: ON PK Fc 299 Hz Gain 5.6 dB Q 0.57
                Filter 4: ON PK Fc 2835 Hz Gain -9.3 dB Q 1.73
                Filter 5: ON PK Fc 141 Hz Gain 1.9 dB Q 1.30
                Filter 6: ON HSC Fc 10000 Hz Gain -6.4 dB Q 0.70
                Filter 7: ON PK Fc 1282 Hz Gain 2.6 dB Q 2.50
                Filter 8: ON PK Fc 717 Hz Gain -1.0 dB Q 1.81
                Filter 9: ON PK Fc 8811 Hz Gain 3.1 dB Q 3.60
                Filter 10: ON PK Fc 2025 Hz Gain -1.2 dB Q 3.26
            """.trimIndent(),
        ),
    )

    /** Parsed once; a profile that fails to parse is simply absent. */
    val profiles: List<AutoEqProfile> by lazy {
        raw.mapNotNull { AutoEq.parse(it.name, it.source, it.text) }
    }
}
