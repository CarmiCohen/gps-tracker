package com.jd.core.shared

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * The Sensor's seat (ISSUE-DEC1.6-O188): the live decoder of a model pushed from the PC, teach mode, retraining, the
 * Monitors' verdicts, the moved-phone watch, the seated tilt and the decoder-driven sit alarm, wired together outside
 * the service so the wiring is tested (ISSUE-DEC9.6-O225). Its files live in [modelsDir] (read lazily: the first call
 * runs off the main thread). Sensor times are on [elapsedMs] (elapsed realtime), events are dated on [wallMs].
 * [sendSitAlert] queues a sit alert's text as the fixed rules' alerts go out.
 */
class SensorSeat(
    modelsDir: () -> File,
    private val events: EventRecorder,
    private val motion: MotionSentinel,
    private val seatedRows: SeatedRows,
    private val scope: CoroutineScope,
    private val sendSitAlert: (UserText) -> Unit,
    private val elapsedMs: () -> Long,
    private val wallMs: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val stepMs: Long = STEP_MS
) {
    private val dir by lazy(modelsDir)

    // The live decoder: runs while a model is loaded. Its own feature rows, so a demonstration's start (which empties
    // the recording buffer) does not disturb it.
    @Volatile private var decoder: LiveSeatDecoder? = null
    private var decoderJob: Job? = null // Under lock.
    private val lock = Any()
    private val features = FeatureBuffer(capacity = 1) { row -> onRow(row) }

    // The seat's calm per minute, with or without a model (ISSUE-DEC9.7-O227): evidence for a calm reference by hour.
    private val backgroundCollector = BackgroundCollector()
    private val backgroundLog by lazy { BackgroundLog(File(dir, BackgroundLog.FILE_NAME)) }

    // Teach mode: the Monitor's taps snapped to these rows, with or without a model; movements judged against the
    // decoder's tracked calm when a model runs (ISSUE-DEC9.7-O227).
    private val teacher = SeatTeacher(calm = { decoder?.calm?.reference() })
    private val teachStore by lazy { SeatTeachStore(File(dir, SeatTeachStore.FILE_NAME)) }

    // The loaded model's recorded position, for the seated tilt (ISSUE-DEC10.2-O228).
    @Volatile private var position: SeatPosition? = null
    private val restLock = Any()
    // Whether the phone still lies where the seat's examples were recorded; the live rows' tilt is measured from there.
    @Volatile private var positionWatch: PositionWatch? = null

    private val modelFile by lazy { File(dir, MODEL_FILE) }
    // Retraining: the takes pushed from the PC check a model trained with the taught examples.
    private val history by lazy { SeatModelHistory(modelFile, File(dir, SeatRetraining.PREVIOUS_MODEL_FILE)) }
    private val takesDir by lazy { File(dir, SeatRetraining.TAKES_DIR) }
    private val commands by lazy {
        SeatModelCommands(
            history, lock,
            load = { loadModel(decoder?.occupied).takeUnless { it.startsWith(LOADED) } },
            answer = { text ->
                SystemLogger.i("SeatRetrain", text.english().orEmpty())
                events.record(EventLevel.INFO, text, SeatRetraining.KIND)
            }
        )
    }
    // The reported spans' rows, under their events' ids, for a correction from the Monitor; next to the model, so adb pulls it.
    private val spans by lazy { SeatSpanStore(File(dir, SeatSpanStore.FILE_NAME)) }
    // A Monitor's verdict on a span event becomes an example; a removal deletes a taught or judged one.
    private val verdicts by lazy {
        SeatVerdictHandler(spans, teachStore, record = { text, kind -> events.record(EventLevel.INFO, text, kind) })
    }

    // The sit alarm: the seat decoder's while it knows the seat, the fixed rules' otherwise.
    private val alarm = SeatAlarmJudge()
    // The seat decoder's strip in the Graphs' Sitting panel.
    private val graph = SeatGraphTracker()

    /** The seat decoder knows the seat's state, so it decides the sit. */
    val isDecoderInCharge: Boolean get() = decoder?.let { !it.paused && it.occupied != null } == true

    /** A model left on the phone runs again after a restart, the seat's state unknown until a label tells it. */
    fun start() {
        scope.launch(io) { if (modelFile.isFile) loadModel(null) else refreshSeatedRest() }
    }

    /** Motion sensor thread. */
    fun onAccelerometer(x: Double, y: Double, z: Double, gravity: DoubleArray?, eventMs: Long) =
        features.onAccelerometer(x, y, z, gravity, eventMs)

    fun onPressure(hPa: Double) = features.onPressure(hPa)

    fun onMagnetic(x: Double, y: Double, z: Double) = features.onMagnetic(x, y, z)

    /** Each live row (motion sensor thread); the tests feed recorded rows here. */
    internal fun onRow(row: FeatureSample) {
        positionWatch?.let { watch -> watch.onRow(row)?.let { onPositionChange(it, watch.limitDegrees) } }
        decoder?.onRow(row)
        teacher.onRow(row).forEach(::onTaught)
        backgroundCollector.onRow(row, wallMs(), backgroundState())?.let { minute ->
            scope.launch(io) { backgroundLog.add(minute) }
        }
    }

    private fun backgroundState(): String =
        decoder?.let { if (it.paused) "moved" else LiveSpan.seatText(it.occupied) } ?: "none"

    /** An open teach page holds the sit and vibration alerts: the demonstrations are made on purpose. */
    fun isHoldingAlerts(): Boolean = teacher.isHoldingAlerts(elapsedMs())

    /** A sit the fixed rules found while the decoder is in charge: the decoder decides it. */
    fun onFixedSit(startMs: Long, endMs: Long, detail: UserTextArg) = applyAlarm(alarm.onFixedSit(startMs, endMs, detail))

    /** The quiet end guards against a stand-up the decoder missed: its state is unknown until a label tells it. */
    fun onQuietEnd() {
        decoder?.let { if (!it.paused && it.occupied == true) it.setOccupied(null) }
    }

    /** The decoder's strip for the Graphs minute sampled at [sampleMs]. */
    fun graphMinute(sampleMs: Long): SeatMinute? = graph.take(sampleMs)

    /**
     * A command from the PC over adb: model (load the pushed model; [seat]), seat (set the seat's state; without
     * [seat]: read it), unload, retrain, undo, clear. Returns the answer; null for a command that is not the seat's.
     */
    fun command(name: String?, seat: String?): String? = when (name) {
        "model" -> parseSeat(seat)?.let { loadModel(it.state) } ?: SEAT_WORD_ERROR
        "seat" -> setSeat(seat)
        "unload" -> unload()
        SeatRetraining.RETRAIN -> { retrain(); "retraining; the answer comes as a Retrain event (logcat -s REV_SeatRetrain)" }
        SeatRetraining.UNDO -> commands.undo().english()
        SeatRetraining.CLEAR -> clearExamples().english()
        else -> null
    }

    /** Each word of a Monitor's teach page: a tap waits in the teacher for the rows after it; open or closed holds the alerts. */
    fun onTeachRequest(request: SeatTeachRequest) {
        val nowMs = elapsedMs()
        val label = teacher.onRequest(request, nowMs)
        if (teacher.takeHoldCapped(nowMs)) events.record(EventLevel.WARNING, SeatTeach.HOLD_CAPPED_EVENT)
        when (request.command) {
            SeatRetraining.RETRAIN -> retrain()
            SeatRetraining.UNDO -> scope.launch(io) { commands.undo() }
            SeatRetraining.CLEAR -> scope.launch(io) { clearExamples() }
        }
        SystemLogger.i("SeatTeach", when {
            request.command != null -> "command ${request.command}, placement ${request.placementId}"
            label != null -> "tap ${label.name} ${request.sentMs - request.tapMs} ms before sending, placement ${request.placementId}"
            request.label != null -> "tap of an unknown label ${request.label} skipped"
            else -> if (request.teaching) "teach page open" else "teach page closed"
        })
    }

    /** Each verdict or removal from a Monitor's Events list or teach page, answered as an event. */
    fun onVerdictRequest(request: SeatVerdictRequest) {
        scope.launch(io) {
            try {
                SystemLogger.i("SeatVerdict", verdicts.handle(request, decoder).english().orEmpty())
                refreshSeatedRest()
            } catch (e: Exception) {
                SystemLogger.e("SeatVerdict", "verdict on ${request.eventId} failed: ${e.message}")
            }
        }
    }

    private class SeatArgument(val state: Boolean?)

    /** null for a wrong word; an absent extra is an unknown state. */
    private fun parseSeat(text: String?): SeatArgument? = when (text?.lowercase()) {
        null, "", "unknown" -> SeatArgument(null)
        "empty" -> SeatArgument(false)
        "occupied" -> SeatArgument(true)
        else -> null
    }

    private fun loadModel(state: Boolean?): String = synchronized(lock) {
        val file = modelFile
        val model: SeatModel
        val position: SeatPosition?
        try {
            if (!file.isFile) return "error: no model at ${file.absolutePath}"
            val text = file.readText(Charsets.UTF_8)
            model = SeatModelFile.decode(text)
            position = SeatModelFile.decodePosition(text)
        } catch (e: Exception) {
            return "error: ${e.message}"
        }
        val decoder = LiveSeatDecoder(model, state)
        decoderJob?.cancel()
        // Without a recorded position the tilt is measured from the next row: a move from where the phone lies now.
        features.clear()
        position?.let { features.setReference(it.gravity) }
        val watch = PositionWatch.forModel(position, this.position, positionWatch)
        // A phone already moved stays paused under the new model, without a second report (ISSUE-DEC9.6-O223).
        if (watch.moved) decoder.pause()
        positionWatch = watch
        this.decoder = decoder
        this.position = position
        scope.launch(io) { refreshSeatedRest() }
        decoderJob = scope.launch(io) {
            while (isActive) {
                delay(stepMs)
                graph.observe(SeatGraphState.of(decoder.paused, decoder.occupied), wallMs() - decoder.lagMs)
                try {
                    val settled = decoder.step()
                    settled.forEach { span ->
                        SystemLogger.i("SeatLive", span.describe(decoder.newestRowMs ?: span.endMs))
                        reportSpan(span)
                    }
                    val nowMs = decoder.newestRowMs ?: elapsedMs()
                    val inCharge = !decoder.paused && decoder.occupied != null
                    applyAlarm(alarm.onStep(settled, decoder.provisional, nowMs, inCharge, motion.isSeated))
                } catch (e: Exception) {
                    SystemLogger.e("SeatLive", "decoding failed: ${e.message}")
                }
            }
        }
        val where = position?.let { String.format(Locale.US, "position recorded, limit %.1f deg", it.limitDegrees) }
            ?: "no recorded position, moves from here watched"
        "$LOADED: ${model.labels.keys.joinToString(",")}; seat ${LiveSpan.seatText(state)}; $where".also { SystemLogger.i("SeatLive", it) }
    }

    /**
     * A labelled span becomes a Sensor event the Monitors receive, dated when it started, and its rows are kept under
     * the event's id; an unknown span is only logged.
     */
    private fun reportSpan(span: LiveSpan) {
        val label = span.label ?: return
        val wallStartMs = span.startMs + wallMs() - elapsedMs()
        val id = events.record(SeatSpanEvent.level(label), SeatSpanEvent.text(span), seatSpanKind(label), atMs = wallStartMs)
        spans.add(StoredSeatSpan(id, wallStartMs, label, span.startMs, span.endMs, span.meanLogRatio, span.occupiedAfter, span.rows, span.decoderRun))
        teacher.onSpan(label, span.startMs, span.endMs)
        graph.onSpan(label, wallStartMs)
    }

    /**
     * A settled tap (sensor thread): the decoder takes the state it implies, the answer goes to the Monitors as an
     * event dated at the tap, and the example is kept under the event's id.
     */
    private fun onTaught(example: TaughtExample) {
        scope.launch(io) {
            val seatSet = decoder?.teach(example.label, example.endMs)
            val tapWallMs = example.tapMs + wallMs() - elapsedMs()
            val text = SeatTeachEvent.text(example, seatSet)
            SystemLogger.i("SeatTeach", text.english().orEmpty())
            val id = events.record(EventLevel.INFO, text, SeatTeach.kind(example.label), atMs = tapWallMs)
            SeatVerdict.reportPruned(teachStore.add(id, tapWallMs, example), { text, kind -> events.record(EventLevel.INFO, text, kind) })
            refreshSeatedRest()
        }
    }

    /**
     * The seat's examples fit only the position they were recorded in: a phone moved away pauses the decoder (its
     * state unknown) and tells the Monitors through the event log; back in place, it decodes again.
     */
    private fun onPositionChange(change: PositionWatch.Change, limitDegrees: Double) {
        SystemLogger.w("SeatLive", change.describe(limitDegrees))
        if (decoder?.follow(change) != true) return
        if (change.moved) events.record(EventLevel.WARNING, PHONE_MOVED_EVENT)
        else events.record(EventLevel.INFO, PHONE_BACK_EVENT)
    }

    private fun setSeat(text: String?): String {
        val decoder = decoder ?: return "error: no model loaded"
        if (text == null) return "seat ${LiveSpan.seatText(decoder.occupied)}${if (decoder.paused) "; phone moved, decoding paused: put it back or re-record the seat" else ""}"
        val seat = parseSeat(text) ?: return SEAT_WORD_ERROR
        decoder.setOccupied(seat.state)
        return "seat ${LiveSpan.seatText(seat.state)}".also { SystemLogger.i("SeatLive", "set by the PC: $it") }
    }

    /**
     * Trains on the pushed takes plus the taught examples in the background; the new model replaces the one in use
     * (kept for undo) only if it finds the takes' seat changes at least as well. The answer is an event to the Monitors.
     */
    private fun retrain() {
        scope.launch(compute) {
            commands.retrain {
                val examples = teachStore.all().map { (id, _, example) -> id to example }
                SeatRetraining.retrain(SeatRetraining.loadTakes(takesDir), examples, history.currentText())
            }
        }
    }

    /** Stops the decoder and deletes the model and the one before it, so neither a restart nor an undo brings one back. */
    private fun unload(): String = synchronized(lock) {
        decoderJob?.cancel()
        decoderJob = null
        decoder = null
        applyAlarm(alarm.release())
        positionWatch = null
        position = null
        history.deleteAll()
        scope.launch(io) { refreshSeatedRest() }
        "model unloaded".also { SystemLogger.i("SeatLive", it) }
    }

    /**
     * Deletes every taught and judged example (ISSUE-DEC9.6-O221), answered as an event the Monitors read as the end of
     * each earlier example. Reads and writes files: not on the main thread.
     */
    private fun clearExamples(): UserText {
        val message = SeatVerdict.clearedMessage(teachStore.clear())
        events.record(EventLevel.INFO, message, SeatVerdict.CLEARED_KIND)
        SystemLogger.i("SeatTeach", message.english().orEmpty())
        refreshSeatedRest()
        return message
    }

    /**
     * The seated tilt judged by the seat (ISSUE-DEC10.2-O228): its model's position and its taught or judged examples.
     * Reads the examples' file: not on the main thread. Each change of either calls it again.
     */
    private fun refreshSeatedRest() = synchronized(restLock) {
        val examples = try {
            teachStore.all().map { it.third }
        } catch (e: Exception) {
            SystemLogger.e("SeatTeach", "seated tilt: examples not read: ${e.message}")
            emptyList()
        }
        val rest = SeatedRest.of(position, examples)
        motion.seatedRest = rest
        SystemLogger.i("SeatTeach", "seated tilt: ${rest.describe()}")
    }

    /**
     * What [alarm] decided: a sit alert goes out as the fixed rules' does (held by an open teach page, its period then
     * off the rows), its period opened at the sit; a stand-up ends the period. Any thread.
     */
    private fun applyAlarm(actions: List<SeatAlarmJudge.Action>) {
        for (action in actions) when (action) {
            is SeatAlarmJudge.Action.Alarm -> {
                val isHeld = isHoldingAlerts()
                seatedRows.onSitAlert(isHeld)
                motion.openSitPeriod(action.atMs)
                SystemLogger.i("SeatAlarm", "sit alert${if (isHeld) " held (teaching)" else ""}: ${action.detail.english()}")
                if (isHeld) events.record(EventLevel.DETAIL, userText(UserTextKey.TEACH_ALERT_NOT_SENT, UserTextKey.EVIDENCE_SIT, action.detail))
                else sendSitAlert(userText(UserTextKey.SIT_ALERT_CHECKING, action.detail))
            }
            is SeatAlarmJudge.Action.EndPeriod -> {
                SystemLogger.i("SeatAlarm", "stand-up: the sitting period ends")
                motion.endSitPeriod(action.standUpMs)
            }
            is SeatAlarmJudge.Action.Note -> {
                SystemLogger.i("SeatAlarm", action.text.message())
                if (action.isEvent) events.record(EventLevel.DETAIL, action.text)
            }
        }
    }

    companion object {
        /** Pushed by TESTS/push_seat_model.ps1 into the app's external files, `models/`. */
        const val MODEL_FILE = "seat_model.json"
        const val STEP_MS = 1_000L
        const val LOADED = "model loaded"
        const val SEAT_WORD_ERROR = "error: seat must be empty, occupied or unknown"
        /** Events on the Monitors' list when the phone leaves, or returns to, the position the seat was recorded in. */
        val PHONE_MOVED_EVENT: UserText = userText(UserTextKey.SEAT_PHONE_MOVED)
        val PHONE_BACK_EVENT: UserText = userText(UserTextKey.SEAT_PHONE_BACK)
    }
}
