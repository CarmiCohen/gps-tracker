package com.jd.app.sensor

import com.jd.core.network.SignalingClient
import com.jd.core.shared.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Takes one sample a minute for the Graphs, and answers each request of a Monitor's Graphs screen with the samples
 * newer than the newest it holds, oldest first, so a request cut short still leaves the Monitor without holes
 * (ISSUE-NOV10.8-O84 part 3). Noise and light are also sampled each second for the short periods, and sent when a
 * request asks for them (ISSUE-NOV30.1-O180). Part of [SensorService] (ISSUE-DEC27.16-O352 (19)).
 */
internal class SensorGraphFeed(
    private val signalingClient: SignalingClient,
    private val graphHistory: GraphHistory,
    private val secondHistory: SecondHistory,
    private val eventLog: EventLog,
    private val fixStore: SensorFixStore,
    private val power: PowerWatch,
    private val gnssWatch: SensorGnss,
    private val homeArea: HomeAreaWatch,
    private val motion: SensorMotion,
    private val acousticMonitor: AcousticMonitor,
    private val lightMonitor: LightMonitor,
    private val seat: () -> SensorSeat?
) {
    fun start(scope: CoroutineScope) {
        sampleSeconds(scope)
        sampleMinutes(scope)
        answerRequests(scope)
    }

    private fun sampleSeconds(scope: CoroutineScope) {
        graphSampleTimes(intervalMs = GRAPH_SECOND_INTERVAL_MS)
            .onEach { timeMs ->
                secondHistory.add(
                    sensorSecondSample(
                        timeMs = timeMs,
                        noisePeakDbfs = acousticMonitor.levelSecondPeaks.take(),
                        // The light sensor reports changes only: a steady light keeps its last reading.
                        lightPeakLux = lightMonitor.luxSecondPeaks.take() ?: lightMonitor.lux,
                        noiseLimitDbfs = acousticMonitor.limitDbfs,
                        lightLimitLux = lightMonitor.limitLux,
                        liftExtremeM = motion.liftSecondExtremes.take(),
                        liftAlerts = motion.liftAlertsInSecond.getAndSet(0)
                    )
                )
            }
            .launchIn(scope)
    }

    private fun sampleMinutes(scope: CoroutineScope) {
        var previousLink: LinkStats? = null
        var previousMs = 0L
        graphSampleTimes()
            .onEach { timeMs ->
                val link = signalingClient.linkStats.value
                val reading = power.reading
                val sentinel = motion.sentinel
                graphHistory.add(
                    sensorGraphSample(
                        timeMs = timeMs,
                        vibrationPeakMps2 = motion.vibrationPeaks.take(),
                        tiltPeakDeg = motion.tiltPeaks.take(),
                        noisePeakDbfs = acousticMonitor.levelPeaks.take(),
                        lightPeakLux = lightMonitor.luxPeaks.take(),
                        vibrationLimitMps2 = sentinel.vibrationThreshold,
                        tiltLimitDeg = sentinel.tiltThresholdDegrees,
                        noiseLimitDbfs = acousticMonitor.limitDbfs,
                        lightLimitLux = lightMonitor.limitLux,
                        fixAccuracyM = fixStore.currentLocation()?.accuracy,
                        gnss = if (gnssWatch.isStatusRegistered) gnssSummary(gnssWatch.satellites) else null,
                        linkUpPercent = linkUpPercent(previousLink, previousMs, link, timeMs),
                        latencyMs = link.latencyMs,
                        queuedRows = signalingClient.queuedRowCount(),
                        batteryPercent = reading.batteryLevel,
                        isCharging = reading.isCharging,
                        temperatureC = reading.tempCelsius,
                        sit = motion.sitGraph.take().takeIf { sentinel.isSitEnabled },
                        homeDistance = homeArea.distances.take(),
                        seat = seat()?.graphMinute(timeMs),
                        liftExtremeM = motion.liftExtremes.take(),
                        liftAlerts = motion.liftAlertsInMinute.getAndSet(0),
                        pressureHpa = sentinel.pressureHpa,
                        baroRiseExtremeM = motion.baroRiseExtremes.take()
                    )
                )
                previousLink = link
                previousMs = timeMs
            }
            .launchIn(scope)
    }

    private fun answerRequests(scope: CoroutineScope) {
        signalingClient.graphRequestFlow
            .onEach { request ->
                val newer = graphHistory.samples.value.filter { it.timeMs > request.afterMs }
                for (chunk in newer.chunked(GRAPH_SAMPLES_PER_MESSAGE)) {
                    if (!signalingClient.sendGraphSamples(chunk, request.compressed)) break
                }
                // The starts and stops among these samples, also those older than the newest events a Monitor has
                // (ISSUE-NOV15.6-O100 part 7); usually none, as the run that began before the request goes on.
                val lifecycle = eventLog.events.value.serviceLifecycleSince(request.afterMs)
                for (chunk in lifecycle.chunked(EventLog.PEER_EVENTS_SENT)) {
                    if (!signalingClient.sendSensorEvents(chunk)) break
                }
                val seconds = request.secondsAfterMs?.let { after -> secondHistory.samples.value.filter { it.timeMs > after } }.orEmpty()
                if (seconds.isNotEmpty()) signalingClient.sendGraphSamples(seconds, request.compressed, isSeconds = true)
                // A short period asks every 5 s: logged only when minute samples went too.
                if (request.secondsAfterMs == null || newer.isNotEmpty()) {
                    val form = if (request.compressed) "compressed" else "plain"
                    SystemLogger.i("SensorGraphs", "Graph request after ${request.afterMs}: ${newer.size} samples sent ($form), ${lifecycle.size} start and stop events")
                }
            }
            .launchIn(scope)
    }
}
