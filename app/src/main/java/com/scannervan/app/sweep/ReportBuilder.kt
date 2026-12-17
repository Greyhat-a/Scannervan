package com.scannervan.app.sweep

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportRecord(
    val name: String?,
    val kind: String,
    val shortAddress: String?,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val sightings: Int,
    val strongestRssi: Int?,
    val positionLabel: String?,
    val flagged: Boolean,
    val match: BaselineMatch?,
    val active: Boolean,
)

data class ReportNote(val timestampMs: Long, val text: String, val positionLabel: String?, val isPosition: Boolean)

data class ReportInput(
    val sessionName: String,
    val startedMs: Long,
    val endedMs: Long?,
    val baselineName: String?,
    val records: List<ReportRecord>,
    val notes: List<ReportNote>,
    val appVersion: String,
)

object ReportBuilder {
    private fun fmt(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    fun build(r: ReportInput): String {
        val sb = StringBuilder()
        sb.appendLine("SCANNER VAN - wireless inspection report")
        sb.appendLine("========================================")
        sb.appendLine("Session:  ${r.sessionName}")
        sb.appendLine("Started:  ${fmt(r.startedMs)}")
        sb.appendLine("Ended:    ${r.endedMs?.let { fmt(it) } ?: "still running / not stopped"}")
        sb.appendLine("Baseline: ${r.baselineName ?: "none"}")
        sb.appendLine("App:      SCANNER VAN ${r.appVersion}")
        sb.appendLine()
        sb.appendLine("IMPORTANT")
        sb.appendLine("This lists wireless signals that the tablet's Bluetooth LE and Wi-Fi radios reported.")
        sb.appendLine("It is not a full radio-frequency survey. The presence of a signal is not evidence of")
        sb.appendLine("surveillance or wrongdoing. Bluetooth addresses can rotate, so one device may appear")
        sb.appendLine("as several entries. Hardware addresses are not stored in full.")
        sb.appendLine()
        sb.appendLine("Summary")
        sb.appendLine("-------")
        sb.appendLine("Signals recorded: ${r.records.size}")
        sb.appendLine("Marked for physical inspection: ${r.records.count { it.flagged }}")
        if (r.baselineName != null) {
            sb.appendLine("New since baseline: ${r.records.count { it.match == BaselineMatch.NewSinceBaseline }}")
            sb.appendLine("In baseline but not seen: ${r.records.count { it.match == BaselineMatch.MissingFromCurrent }}")
        }
        sb.appendLine()
        sb.appendLine("Signals")
        sb.appendLine("-------")
        if (r.records.isEmpty()) sb.appendLine("No signals were recorded.")
        for (rec in r.records) {
            val tags = buildList {
                if (rec.flagged) add("MARKED FOR INSPECTION")
                rec.match?.let { if (it != BaselineMatch.NoBaseline) add(it.label) }
            }
            sb.appendLine("* ${rec.name ?: "(no name)"} [${rec.kind}] ${rec.shortAddress ?: ""}".trimEnd())
            sb.appendLine("    first ${fmt(rec.firstSeenMs)}  last ${fmt(rec.lastSeenMs)}  sightings ${rec.sightings}")
            val strongest = rec.strongestRssi?.let { "strongest $it dBm" } ?: "not seen in this session"
            sb.appendLine("    $strongest" + (rec.positionLabel?.let { "  position: $it" } ?: ""))
            if (tags.isNotEmpty()) sb.appendLine("    " + tags.joinToString(", "))
        }
        sb.appendLine()
        sb.appendLine("Positions and notes")
        sb.appendLine("-------------------")
        if (r.notes.isEmpty()) sb.appendLine("None.")
        for (n in r.notes.sortedBy { it.timestampMs }) {
            val label = if (n.isPosition) "POSITION" else "NOTE"
            sb.appendLine("${fmt(n.timestampMs)}  $label  ${n.text}" + (n.positionLabel?.let { "  (at $it)" } ?: ""))
        }
        return sb.toString()
    }
}
