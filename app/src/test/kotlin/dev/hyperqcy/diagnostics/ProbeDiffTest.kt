package dev.hyperqcy.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeDiffTest {

    @Test
    fun `parses the report format the probe writes`() {
        val snapshot = parseProbeReport(REPORT)!!

        assertEquals("data 5A 3C 00", snapshot.entries.getValue(47).describe)
        assertEquals("ack", snapshot.entries.getValue(48).describe)
        assertEquals("none", snapshot.entries.getValue(49).describe)
        assertEquals("data 01", snapshot.adv.getValue(11).describe)
        assertEquals(setOf("FE DC BA 00 C1 00 04 00 4E 03 0B 01 00 EF"), snapshot.pushes.keys)
    }

    @Test
    fun `rejects text that is not a probe report`() {
        assertNull(parseProbeReport("hello"))
    }

    @Test
    fun `reports a changed payload as a difference`() {
        val before = parseProbeReport(REPORT)!!
        val after = parseProbeReport(REPORT.replace("5A 3C 00", "5A 3C 05"))!!

        val diff = diffProbeReports(before, after, "before.txt", "after.txt")

        assertTrue(diff.hasDifferences)
        assertEquals(
            listOf("cmd 47"),
            diff.changed.map { it.key },
        )
        assertEquals("data 5A 3C 00", diff.changed.single().before)
        assertEquals("data 5A 3C 05", diff.changed.single().after)
    }

    @Test
    fun `reports a value appearing as only in the second run`() {
        val before = parseProbeReport(REPORT)!!
        val after = parseProbeReport(
            REPORT.replace(
                "#48    ack    51     FE DC BA C0 FF 00 04 7F FE 01 30 EF  FE DC BA 00 FF 00 02 00 7F EF\n",
                "#48    data   50     FE DC BA C0 FF 00 04 7F FE 01 30 EF  FE DC BA 00 FF 00 04 00 7F 01 02 EF\n" +
                    "       data: 01 02\n",
            ),
        )!!

        val diff = diffProbeReports(before, after, "a", "b")

        assertEquals(listOf("cmd 48"), diff.changed.map { it.key })
        assertEquals("ack", diff.changed.single().before)
        assertEquals("data 01 02", diff.changed.single().after)
    }

    @Test
    fun `reports an attribute moving as a difference`() {
        val before = parseProbeReport(REPORT)!!
        val after = parseProbeReport(REPORT.replace("data: 01\n", "data: 02\n"))!!

        val diff = diffProbeReports(before, after, "a", "b")

        assertEquals(listOf("adv 11"), diff.changed.map { it.key })
    }

    @Test
    fun `identical reports have no differences`() {
        val before = parseProbeReport(REPORT)!!
        val after = parseProbeReport(REPORT)!!

        val diff = diffProbeReports(before, after, "a", "b")

        assertTrue(!diff.hasDifferences)
        assertEquals(0, diff.changed.size)
        assertTrue(diff.unchanged > 0)
    }

    @Test
    fun `text rendering names the changed rows`() {
        val before = parseProbeReport(REPORT)!!
        val after = parseProbeReport(REPORT.replace("5A 3C 00", "5A 3C 05"))!!

        val text = buildProbeDiffText(diffProbeReports(before, after, "before.txt", "after.txt"))

        assertTrue(text.contains("cmd 47"))
        assertTrue(text.contains("before: data 5A 3C 00"))
        assertTrue(text.contains("after:  data 5A 3C 05"))
    }

    private companion object {
        val REPORT = """
            HyperQCY firmware probe
            Device: QCY T13 ANC (84:AC:60:46:A0:A4)
            Firmware: not reported
            Transport: JieLi RCSP
            Mode: thorough (ids 1-127)
            Started: 2026-11-12 16:27:38
            Answered with data: 1 / 3
            Acknowledged without data: 1
            No reply: 1

            cmd    state  ms     request                            response
            #47    data   49     FE DC BA C0 FF 00 04 7E FE 01 2F EF  FE DC BA 00 FF 00 05 00 7E 2F 03 5A 3C 00 EF
                   data: 5A 3C 00
                   Battery
            #48    ack    51     FE DC BA C0 FF 00 04 7F FE 01 30 EF  FE DC BA 00 FF 00 02 00 7F EF
                   Firmware version
            #49    none   50     FE DC BA C0 FF 00 04 80 FE 01 31 EF  -
                   Command 49

            ADV attribute sweep: 1 / 2 answered
            type   state  ms     request                            response
            11     data   50     FE DC BA C0 C1 00 04 00 4E 03 0B 01 00 EF
                   data: 01
                   Noise mode
            12     none   50     FE DC BA C0 C1 00 04 00 4F 01 0C 00 EF  -
                   Attribute 12

            Device-initiated reports: 1 distinct frame(s)
            opcode 0xC1 x1   FE DC BA 00 C1 00 04 00 4E 03 0B 01 00 EF
                decodes to: noise ANC at 0%

            Every request in this report is a read: FE 01 <id> on JieLi RCSP, or the A001 read request. No headset state was modified.
        """.trimIndent()
    }
}
