package org.openband.companion.feature.analytics

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.openband.companion.core.database.SportType
import org.openband.companion.feature.health.TimedValue
import org.openband.companion.feature.health.WorkoutRow

/** A GPS sample of a workout route. */
class RoutePoint(val timeMs: Long, val lat: Double, val lon: Double, val altitudeM: Double? = null)

/**
 * Where workout routes come from. The app has NO route source yet (the band's GPS file format is UNKNOWN, no capture),
 * so [NoRouteSource] is the default and every route UI stays hidden. A future parser plugs in here.
 */
fun interface RouteSource {
    /** Route of workout [workoutId]; an empty list means "no route recorded". */
    fun route(workoutId: Long): Flow<List<RoutePoint>>
}

object NoRouteSource : RouteSource {
    override fun route(workoutId: Long): Flow<List<RoutePoint>> = flowOf(emptyList())
}

enum class ExportFormat(val extension: String, val mime: String, val label: String, val needsRoute: Boolean) {
    CSV("csv", "text/csv", "CSV", false),
    JSON("json", "application/json", "JSON", false),
    GPX("gpx", "application/gpx+xml", "GPX", true),
    TCX("tcx", "application/vnd.garmin.tcx+xml", "TCX", true),
}

/** Everything one export contains. Generated only on explicit user action and written through the system file picker (SAF). */
class WorkoutExport(val workout: WorkoutRow, val hr: List<TimedValue>, val route: List<RoutePoint>)

/** Plain string builders for workout files; no I/O, no dependencies, unit-tested. */
object WorkoutExporter {
    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

    private fun t(ms: Long) = iso.format(Instant.ofEpochMilli(ms))

    fun fileName(e: WorkoutExport, format: ExportFormat): String {
        val d = Instant.ofEpochMilli(e.workout.startMs).atZone(ZoneOffset.UTC)
        return "openband-workout-${e.workout.type.label.lowercase(Locale.ROOT)}-${DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.ROOT).format(d)}.${format.extension}"
    }

    fun available(e: WorkoutExport): List<ExportFormat> = ExportFormat.entries.filter { !it.needsRoute || e.route.isNotEmpty() }

    fun build(e: WorkoutExport, format: ExportFormat): String? = when (format) {
        ExportFormat.CSV -> csv(e)
        ExportFormat.JSON -> json(e)
        ExportFormat.GPX -> gpx(e)
        ExportFormat.TCX -> tcx(e)
    }

    private fun csvField(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** Summary as `#` comment lines, then one row per heart-rate sample (and route point when a route exists). */
    fun csv(e: WorkoutExport): String = buildString {
        val w = e.workout
        append("# OpenBand workout export\n")
        append("# sport,${csvField(w.type.label)}\n")
        append("# start_utc,${t(w.startMs)}\n# end_utc,${t(w.endMs)}\n# duration_s,${WorkoutMath.durationSec(w)}\n")
        append("# distance_m,${w.distanceMeters ?: ""}\n# calories_kcal,${w.kcal ?: ""}\n# avg_heart_rate_bpm,${e.hr.takeIf { it.isNotEmpty() }?.let { h -> Math.round(h.sumOf { it.value }.toDouble() / h.size) } ?: ""}\n")
        append("# demo_data,${w.demo}\n")
        append("time_utc,elapsed_s,heart_rate_bpm,latitude,longitude,altitude_m\n")
        val times = (e.hr.map { it.ms } + e.route.map { it.timeMs }).distinct().sorted()
        val hrBy = e.hr.associate { it.ms to it.value }
        val rtBy = e.route.associateBy { it.timeMs }
        times.forEach { ms ->
            val r = rtBy[ms]
            append("${t(ms)},${(ms - w.startMs) / 1000},${hrBy[ms] ?: ""},${r?.lat?.let { fmt(it) } ?: ""},${r?.lon?.let { fmt(it) } ?: ""},${r?.altitudeM?.let { "%.1f".format(Locale.ROOT, it) } ?: ""}\n")
        }
    }

    private fun fmt(d: Double) = "%.6f".format(Locale.ROOT, d)

    private fun jsonStr(s: String) = buildString {
        append('"')
        s.forEach { c -> when (c) { '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t"); else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c) } }
        append('"')
    }

    fun json(e: WorkoutExport): String = buildString {
        val w = e.workout
        append("{\n")
        append("  \"format\": \"openband-workout-1\",\n")
        append("  \"sport\": ${jsonStr(w.type.label)},\n")
        append("  \"startUtc\": \"${t(w.startMs)}\",\n  \"endUtc\": \"${t(w.endMs)}\",\n  \"durationSeconds\": ${WorkoutMath.durationSec(w)},\n")
        append("  \"distanceMeters\": ${w.distanceMeters ?: "null"},\n  \"caloriesKcal\": ${w.kcal ?: "null"},\n")
        append("  \"demoData\": ${w.demo},\n")
        append("  \"heartRate\": [")
        append(e.hr.joinToString(",") { "\n    {\"timeUtc\":\"${t(it.ms)}\",\"bpm\":${it.value}}" })
        append(if (e.hr.isEmpty()) "],\n" else "\n  ],\n")
        append("  \"route\": [")
        append(e.route.joinToString(",") { "\n    {\"timeUtc\":\"${t(it.timeMs)}\",\"lat\":${fmt(it.lat)},\"lon\":${fmt(it.lon)}${it.altitudeM?.let { a -> ",\"altitudeM\":" + "%.1f".format(Locale.ROOT, a) } ?: ""}}" })
        append(if (e.route.isEmpty()) "]\n" else "\n  ]\n")
        append("}\n")
    }

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun hrAt(e: WorkoutExport, ms: Long): Int? = e.hr.minByOrNull { kotlin.math.abs(it.ms - ms) }?.takeIf { kotlin.math.abs(it.ms - ms) <= 120_000 }?.value

    /** GPX 1.1 track; null without route points. Heart rate goes into the common TrackPointExtension v1. */
    fun gpx(e: WorkoutExport): String? {
        if (e.route.isEmpty()) return null
        val w = e.workout
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<gpx version=\"1.1\" creator=\"OpenBand\" xmlns=\"http://www.topografix.com/GPX/1/1\" xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\">\n")
            append("  <metadata><time>${t(w.startMs)}</time></metadata>\n")
            append("  <trk>\n    <name>${xml(w.type.label)}</name>\n    <type>${xml(w.type.label.lowercase(Locale.ROOT))}</type>\n    <trkseg>\n")
            e.route.forEach { p ->
                append("      <trkpt lat=\"${fmt(p.lat)}\" lon=\"${fmt(p.lon)}\">")
                p.altitudeM?.let { append("<ele>${"%.1f".format(Locale.ROOT, it)}</ele>") }
                append("<time>${t(p.timeMs)}</time>")
                hrAt(e, p.timeMs)?.let { append("<extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>$it</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>") }
                append("</trkpt>\n")
            }
            append("    </trkseg>\n  </trk>\n</gpx>\n")
        }
    }

    /** TCX 2 activity with one lap; null without route points. */
    fun tcx(e: WorkoutExport): String? {
        if (e.route.isEmpty()) return null
        val w = e.workout
        val sport = when (w.type) { SportType.RUNNING, SportType.WALKING -> "Running"; SportType.CYCLING -> "Biking"; else -> "Other" }
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<TrainingCenterDatabase xmlns=\"http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2\">\n")
            append("  <Activities>\n    <Activity Sport=\"$sport\">\n      <Id>${t(w.startMs)}</Id>\n")
            append("      <Lap StartTime=\"${t(w.startMs)}\">\n        <TotalTimeSeconds>${WorkoutMath.durationSec(w)}</TotalTimeSeconds>\n")
            append("        <DistanceMeters>${w.distanceMeters ?: 0}</DistanceMeters>\n")
            w.kcal?.let { append("        <Calories>$it</Calories>\n") }
            append("        <Intensity>Active</Intensity>\n        <TriggerMethod>Manual</TriggerMethod>\n        <Track>\n")
            e.route.forEach { p ->
                append("          <Trackpoint><Time>${t(p.timeMs)}</Time><Position><LatitudeDegrees>${fmt(p.lat)}</LatitudeDegrees><LongitudeDegrees>${fmt(p.lon)}</LongitudeDegrees></Position>")
                p.altitudeM?.let { append("<AltitudeMeters>${"%.1f".format(Locale.ROOT, it)}</AltitudeMeters>") }
                hrAt(e, p.timeMs)?.let { append("<HeartRateBpm><Value>$it</Value></HeartRateBpm>") }
                append("</Trackpoint>\n")
            }
            append("        </Track>\n      </Lap>\n    </Activity>\n  </Activities>\n</TrainingCenterDatabase>\n")
        }
    }
}
