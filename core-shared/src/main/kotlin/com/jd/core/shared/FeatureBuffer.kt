package com.jd.core.shared

import java.io.File
import java.util.Locale
import kotlin.math.acos
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The fixed labels for annotated demonstrations (ISSUE-DEC1.6-O188); the car adds its own later.
 * `OBJECT_ON` and `OBJECT_OFF`: a bag or the like put on or taken off the seat, which may look like a sit or a stand-up.
 * `SEATED_MOVE`: the chair swivelled or rolled with its sitter (the seat stays occupied); `CHAIR_MOVED`: the empty chair
 * moved (it stays empty). Two labels, not one, so a stand-up is weighed only against seated moves (O188).
 */
enum class MotionLabel { SIT, STAND_UP, SHIFT, STILL_SEATED, EMPTY, KNOCK, PHONE_HANDLED, OBJECT_ON, OBJECT_OFF, SEATED_MOVE, CHAIR_MOVED }

/** A unit vector in the phone's frame (ISSUE-DEC1.6-O188). */
data class Direction(val x: Double, val y: Double, val z: Double) {
    fun angleDegrees(other: Direction): Double =
        Math.toDegrees(acos((x * other.x + y * other.y + z * other.z).coerceIn(-1.0, 1.0)))

    companion object {
        /** The mean direction of [directions], null when they cancel out. */
        fun mean(directions: List<Direction>): Direction? = of(directions.sumOf { it.x }, directions.sumOf { it.y }, directions.sumOf { it.z })

        fun of(x: Double, y: Double, z: Double): Direction? {
            val n = sqrt(x * x + y * y + z * z)
            return if (n == 0.0) null else Direction(x / n, y / n, z / n)
        }
    }
}

/** The magnetic field in the phone's frame, µT (ISSUE-DEC1.6-O188). */
data class FieldVector(val x: Double, val y: Double, val z: Double)

/**
 * One period's motion features in the gravity frame (ISSUE-DEC1.6-O188).
 * Vertical is the deviation along gravity (signed, up positive), horizontal the size across it, both m/s².
 * [down]: gravity's direction in the phone's frame, so a settled change of the seat is measured in any direction,
 * not only as the tilt from a reference; null in takes recorded before Dec8.14.
 * [vibration] (ISSUE-DEC9.7-O227): the spread of the samples around the row's own mean, m/s²: with the accelerometer at
 * about 50 Hz the band from about 5 to 25 Hz (vibration carried by the building or the ground), while the row's mean is
 * the band below (body movement); energy² = |mean|² + vibration². Null in takes recorded before Dec9.7.
 * [magnetic]: the last magnetometer reading, so a swivel shows as a turned heading, which gravity cannot see; null on a
 * phone without one and in takes recorded before Dec16.3.
 */
data class FeatureSample(
    val timeMs: Long,
    val verticalMean: Double,
    val verticalPeak: Double,
    val horizontalMean: Double,
    val horizontalPeak: Double,
    val energy: Double,
    val tiltDegrees: Double,
    val pressureHPa: Double?,
    val down: Direction? = null,
    val vibration: Double? = null,
    val magnetic: FieldVector? = null
)

/**
 * The last minute of motion features at one row per [periodMs] (ISSUE-DEC1.6-O188), the raw
 * material for recorded demonstrations and the live decoder. Sensor thread writes, any thread reads;
 * [onRow] gets each new row on the sensor thread.
 */
class FeatureBuffer(val capacity: Int = 600, val periodMs: Long = DEFAULT_PERIOD_MS, private val onRow: ((FeatureSample) -> Unit)? = null) {
    private val rows = ArrayDeque<FeatureSample>(capacity)
    private var windowStartMs = -1L
    private var count = 0
    private var sumVertical = 0.0
    private var peakVertical = 0.0
    private var sumHorizontal = 0.0
    private var peakHorizontal = 0.0
    private var sumSquares = 0.0
    private var deviationSum = DoubleArray(3)
    private var gravitySum = DoubleArray(3)
    private var referenceGravity: DoubleArray? = null
    private var pressure: Double? = null
    private var magnetic: FieldVector? = null
    private var dropped = 0

    /** One accelerometer sample with the current gravity estimate; ignored before gravity is known. */
    @Synchronized
    fun onAccelerometer(x: Double, y: Double, z: Double, gravity: DoubleArray?, nowMs: Long) {
        if (gravity == null) return
        if (windowStartMs >= 0 && nowMs - windowStartMs >= periodMs) closeWindow()
        if (windowStartMs < 0) windowStartMs = nowMs
        val g = norm(gravity[0], gravity[1], gravity[2]).coerceAtLeast(1.0)
        val dx = x - gravity[0]; val dy = y - gravity[1]; val dz = z - gravity[2]
        val vertical = (dx * gravity[0] + dy * gravity[1] + dz * gravity[2]) / g
        val total2 = dx * dx + dy * dy + dz * dz
        val horizontal = sqrt((total2 - vertical * vertical).coerceAtLeast(0.0))
        count++
        sumVertical += vertical
        if (abs(vertical) > abs(peakVertical)) peakVertical = vertical
        sumHorizontal += horizontal
        if (horizontal > peakHorizontal) peakHorizontal = horizontal
        sumSquares += total2
        deviationSum[0] += dx; deviationSum[1] += dy; deviationSum[2] += dz
        for (i in 0..2) gravitySum[i] += gravity[i]
    }

    @Synchronized
    fun onPressure(hPa: Double) { pressure = hPa }

    @Synchronized
    fun onMagnetic(x: Double, y: Double, z: Double) { magnetic = FieldVector(x, y, z) }

    /** Empties the buffer; the next row sets the tilt reference. */
    @Synchronized
    fun clear() {
        rows.clear()
        resetWindow()
        windowStartMs = -1L
        referenceGravity = null
        dropped = 0
    }

    /** The gravity direction the tilt is measured from, null before the first row. */
    @Synchronized
    fun reference(): DoubleArray? = referenceGravity?.copyOf()

    /** Measures the tilt from [gravity] (a seat's recorded position, [SeatPosition]) instead of the first row; [clear] drops it. */
    @Synchronized
    fun setReference(gravity: DoubleArray) {
        require(gravity.size == 3) { "gravity needs 3 values" }
        referenceGravity = gravity.copyOf()
    }

    @Synchronized
    fun snapshot(): List<FeatureSample> = rows.toList()

    /** Rows pushed out since [clear] because the buffer was full: the start of a longer take is lost. */
    @Synchronized
    fun droppedRows(): Int = dropped

    private fun closeWindow() {
        if (count > 0) {
            val mean = DoubleArray(3) { gravitySum[it] / count }
            val reference = referenceGravity ?: mean.copyOf().also { referenceGravity = it }
            if (rows.size == capacity) { rows.removeFirst(); dropped++ }
            val row = FeatureSample(
                timeMs = windowStartMs,
                verticalMean = sumVertical / count,
                verticalPeak = peakVertical,
                horizontalMean = sumHorizontal / count,
                horizontalPeak = peakHorizontal,
                energy = sqrt(sumSquares / count),
                tiltDegrees = angleDegrees(reference, mean),
                pressureHPa = pressure,
                down = Direction.of(mean[0], mean[1], mean[2]),
                vibration = vibration(),
                magnetic = magnetic
            )
            rows.addLast(row)
            onRow?.invoke(row)
        }
        resetWindow()
        windowStartMs = -1L
    }

    /** The samples' spread around their own mean: the mean square minus the mean's square. */
    private fun vibration(): Double {
        val mx = deviationSum[0] / count; val my = deviationSum[1] / count; val mz = deviationSum[2] / count
        return sqrt((sumSquares / count - (mx * mx + my * my + mz * mz)).coerceAtLeast(0.0))
    }

    private fun resetWindow() {
        count = 0
        sumVertical = 0.0; peakVertical = 0.0
        sumHorizontal = 0.0; peakHorizontal = 0.0
        sumSquares = 0.0
        deviationSum = DoubleArray(3)
        gravitySum = DoubleArray(3)
    }

    companion object {
        /** One row per 100 ms; the magnetometer is sampled at this period (ISSUE-DEC25.8-O321). */
        const val DEFAULT_PERIOD_MS = 100L

        /** Takes recorded before Dec8.14: no gravity direction per row. */
        const val CSV_COLUMNS_NO_DOWN = "time_ms,vertical_mean,vertical_peak,horizontal_mean,horizontal_peak,energy,tilt_deg,pressure_hpa"
        /** Takes recorded before Dec9.7: no vibration per row. */
        const val CSV_COLUMNS_NO_VIBRATION = "$CSV_COLUMNS_NO_DOWN,down_x,down_y,down_z"
        /** Takes recorded before Dec16.3: no magnetic field per row. */
        const val CSV_COLUMNS_NO_MAGNETIC = "$CSV_COLUMNS_NO_VIBRATION,vibration"
        const val CSV_COLUMNS = "$CSV_COLUMNS_NO_MAGNETIC,mag_x,mag_y,mag_z"

        /** `#`-prefixed header lines (key=value), then the column line, then one row per sample. */
        fun toCsv(samples: List<FeatureSample>, header: Map<String, String>): String = buildString {
            header.forEach { (k, v) -> append("# ").append(k).append('=').append(v).append('\n') }
            append(CSV_COLUMNS).append('\n')
            samples.forEach { s ->
                append(s.timeMs)
                listOf(s.verticalMean, s.verticalPeak, s.horizontalMean, s.horizontalPeak, s.energy, s.tiltDegrees)
                    .forEach { append(',').append(String.format(Locale.US, "%.4f", it)) }
                append(',').append(s.pressureHPa?.let { String.format(Locale.US, "%.3f", it) } ?: "")
                // 6 decimals: a settled change of a few hundredths of a degree is still seen.
                val d = s.down
                listOf(d?.x, d?.y, d?.z).forEach { v -> append(',').append(v?.let { String.format(Locale.US, "%.6f", it) } ?: "") }
                append(',').append(s.vibration?.let { String.format(Locale.US, "%.4f", it) } ?: "")
                val m = s.magnetic
                listOf(m?.x, m?.y, m?.z).forEach { v -> append(',').append(v?.let { String.format(Locale.US, "%.3f", it) } ?: "") }
                append('\n')
            }
        }

        private fun norm(x: Double, y: Double, z: Double) = sqrt(x * x + y * y + z * z)

        private fun angleDegrees(a: DoubleArray, b: DoubleArray): Double {
            val na = norm(a[0], a[1], a[2]); val nb = norm(b[0], b[1], b[2])
            if (na == 0.0 || nb == 0.0) return 0.0
            val cos = ((a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (na * nb)).coerceIn(-1.0, 1.0)
            return Math.toDegrees(acos(cos))
        }
    }
}

/**
 * Demonstration recording driven from the PC (ISSUE-DEC1.6-O188): [start] empties the buffer,
 * [save] writes it as CSV into [directory]. Names are restricted so a command cannot escape the folder.
 */
class DemoRecorder(private val buffer: FeatureBuffer, private val directory: File, private val headerBase: Map<String, String> = emptyMap()) {
    @Volatile var startedWallMs: Long? = null
        private set

    fun start(wallMs: Long) {
        buffer.clear()
        startedWallMs = wallMs
    }

    /** Returns the written file, or null for an invalid name or nothing recorded. */
    fun save(name: String, wallMs: Long): File? {
        if (!NAME.matches(name)) return null
        val samples = buffer.snapshot()
        if (samples.isEmpty()) return null
        val header = headerBase + mapOf(
            "name" to name,
            "started_wall_ms" to (startedWallMs?.toString() ?: ""),
            "saved_wall_ms" to wallMs.toString(),
            "period_ms" to buffer.periodMs.toString(),
            "rows" to samples.size.toString(),
            DROPPED_ROWS to buffer.droppedRows().toString(),
            SeatPosition.HEADER to (buffer.reference()?.let { SeatPosition.formatGravity(it) } ?: ""),
            "labels" to MotionLabel.entries.joinToString("|")
        )
        directory.mkdirs()
        val file = File(directory, "$name.csv")
        file.writeText(FeatureBuffer.toCsv(samples, header))
        return file
    }

    companion object {
        val NAME = Regex("[A-Za-z0-9_-]{1,64}")
        /** Header key read by record_demo.ps1 to warn that a take lost its start. */
        const val DROPPED_ROWS = "dropped_rows"
    }
}
