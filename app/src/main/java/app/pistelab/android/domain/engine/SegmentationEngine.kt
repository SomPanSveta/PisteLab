package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin 4-state segmentation engine (`SKIING`, `LIFT`, `QUEUE`, `IDLE`) implementing
 * `docs/SEGMENTATION_ENGINE.md` Sections 2, 3, and 6:
 *
 * - **Real-time state machine:** 10-second sliding window (min. 5 points) with explicit hysteresis
 *   (`IDLE >= 10 s`, `LIFT >= 8 s`, `SKIING >= 5 s`).
 * - **Post-processing pipeline:**
 *   1. Forgotten car-drive detection (`hSpeed > 18 m/s`, `abs(slopeDeg) < 4°`, `> 60 s` -> `suggestedTrimEndTimeMs`).
 *   2. Stopped lift merge (`LIFT + IDLE < 120 s + LIFT`).
 *   3. Short uphill crest absorption inside a ski run (`< 15 m` vertical gain OR `< 15 s`).
 *   4. Short mid-run pause merge (`SKIING + IDLE < 45 s + SKIING`), recording `pausedDurationMs` so
 *      pause time is excluded from net ski duration and average speed.
 *   5. Valid ski run minimum threshold (`elevationLoss >= 25 m` AND `distance >= 150 m`).
 *   6. Lift queue classification (`IDLE` before `LIFT` within `<= 100 m` radius, `20 s .. 40 min`,
 *      creeping `0.05..0.8 m/s` or standing in `<= 60 m` boarding zone -> `QUEUE`).
 */
class SegmentationEngine(
    private val config: Config = Config(),
    private val metricsCalculator: MetricsCalculator = MetricsCalculator()
) {

    data class Config(
        // Sliding window parameters
        val slidingWindowMs: Long = 10_000L,
        val minWindowPoints: Int = 5,
        /** Minimum time span (sec) for sparse GPS cadences (e.g. 5 s LONG_IDLE or 3–5 s GPX). */
        val sparseMinWindowSpanSec: Double = 4.0,
        /** Hard kinematic dropout threshold (15 s): never compute speed/slope or bridge SKIING across > 15 s. */
        val maxKinematicStepGapMs: Long = 15_000L,
        /** Timestamp gap above which a manual pause or GPS dropout splits segments cleanly. */
        val maxRecordingGapSplitMs: Long = 30_000L,
        /** Maximum gondola / underground funicular GPS dropout bridged when climb >= 30 m (10 minutes). */
        val maxLiftDropoutBridgeMs: Long = 10L * 60_000L,
        val minLiftDropoutGainMeters: Double = 30.0,
        val minLiftDropoutAvgSpeed3dMps: Double = 0.35,
        val maxLiftDropoutAvgSpeed3dMps: Double = 15.0,

        // Real-time hysteresis durations
        val idleHysteresisMs: Long = 10_000L,
        val liftHysteresisMs: Long = 8_000L,
        val skinningHysteresisMs: Long = 10_000L,
        val skiingHysteresisMs: Long = 5_000L,

        // State thresholds (SI: m/s, meters)
        val idleMaxHorizSpeedMps: Double = 0.8,
        val idleMaxAbsVertSpeedMps: Double = 0.15,

        val liftMinVertSpeedMps: Double = 0.35,
        val liftMinHorizSpeedMps: Double = 1.2,
        val liftMaxHorizSpeedMps: Double = 13.5, // ~48.6 km/h (covers fast 3S gondolas & cable cars)
        val liftMinDeltaAltMeters: Double = 5.0,

        val skinningMinVertSpeedMps: Double = 0.07,
        val skinningMinHorizSpeedMps: Double = 0.30,
        val skinningMaxHorizSpeedMps: Double = 2.35,
        val skinningMinDeltaAltMeters: Double = 2.0,
        val maxSkinningPauseMergeMs: Long = 120_000L,

        // Continuous endurance thresholds (Cross-Country & Snowshoe)
        val crossCountryMinHorizSpeedMps: Double = 0.90,
        val snowshoeMinHorizSpeedMps: Double = 0.45,
        val enduranceClimbMinDeltaAltMeters: Double = 0.65,
        val enduranceMinValidDistanceMeters: Double = 100.0,

        val skiDescentMaxVertSpeedMps: Double = -0.40,
        val skiDescentMinHorizSpeedMps: Double = 1.8,
        val skiTraverseMinHorizSpeedMps: Double = 4.5,
        val skiTraverseMaxVertSpeedMps: Double = 0.15,

        // Post-processing rules
        val maxLiftStopMergeMs: Long = 120_000L,
        val maxSkiPauseMergeMs: Long = 45_000L,
        val maxShortUphillGainMeters: Double = 15.0,
        val maxShortUphillDurationMs: Long = 15_000L,
        val minValidRunElevationLossMeters: Double = 25.0,
        val minValidRunDistanceMeters: Double = 150.0,
        val runOutTrimMaxSpeed3dMps: Float = 1.8f,
        val runOutTrimMaxAbsSlopeDeg: Float = 2.0f,
        val runOutTrimMinDurationMs: Long = 5_000L,

        // Queue detection parameters
        val queueMaxRadiusFromLiftStartMeters: Double = 100.0,
        val queueBoardingZoneRadiusMeters: Double = 60.0,
        val queueMinDurationMs: Long = 20_000L,
        val queueMaxDurationMs: Long = 40L * 60_000L,
        val maxStaticBoardingWaitMs: Long = 15L * 60_000L,
        val queueMinCreepSpeedMps: Double = 0.05,
        val queueMaxCreepSpeedMps: Double = 0.80,

        // Forgotten car-drive auto-trim warning
        val carMinHorizSpeedMps: Double = 18.0,
        val carMaxAbsSlopeDeg: Float = 4.0f,
        val carMinDurationMs: Long = 60_000L,
        val carLaunchBacktrackMaxSpeedMps: Float = 2.2f
    )

    data class WindowMetrics(
        val startEpochMs: Long,
        val endEpochMs: Long,
        val pointCount: Int,
        val deltaAltMeters: Double,
        val verticalSpeedMps: Double,
        val horizontalSpeedMps: Double,
        val horizontalDistanceMeters: Double,
        val slopeDeg: Float
    )

    data class SegmentationAnalysis(
        val segments: List<SessionSegment>,
        val classifiedPoints: List<TrackPoint>,
        val suggestedTrimEndTimeMs: Long?
    )

    private val realtimeWindow = ArrayDeque<TrackPoint>()
    private var confirmedState: ActivityState = ActivityState.UNKNOWN
    private var candidateState: ActivityState? = null
    private var candidateSinceEpochMs: Long = 0L

    val currentState: ActivityState
        get() = confirmedState

    fun resetRealTime() {
        realtimeWindow.clear()
        confirmedState = ActivityState.UNKNOWN
        candidateState = null
        candidateSinceEpochMs = 0L
    }

    /**
     * Processes a single filtered [TrackPoint] in real time and returns the current hysteresis-stabilized
     * [ActivityState] (`SKIING`, `LIFT`, `IDLE`, or `UNKNOWN` during initial warm-up).
     */
    fun processRealTimePoint(
        point: TrackPoint,
        mode: SkiMode = SkiMode.ALPINE
    ): ActivityState {
        // Clear sliding window across manual pauses / long GPS dropouts so pre- and post-pause never mix
        val lastInWindow = realtimeWindow.lastOrNull()
        val gapFromLastMs = if (lastInWindow != null) {
            (point.deltaTimeSecondsFrom(lastInWindow) * 1_000.0).toLong()
        } else {
            0L
        }
        if (lastInWindow != null &&
            (gapFromLastMs < 0L || gapFromLastMs > config.maxRecordingGapSplitMs)
        ) {
            realtimeWindow.clear()
            candidateState = null
            candidateSinceEpochMs = 0L
        }

        realtimeWindow.addLast(point)
        while (realtimeWindow.size > 2 &&
            point.timestampEpochMs - realtimeWindow.first().timestampEpochMs > config.slidingWindowMs
        ) {
            realtimeWindow.removeFirst()
        }

        val metrics = computeWindowMetrics(realtimeWindow) ?: return confirmedState
        val rawTarget = evaluateWindowTargetState(metrics, mode)

        if (rawTarget == null || rawTarget == confirmedState) {
            candidateState = null
            candidateSinceEpochMs = 0L
            return confirmedState
        }

        // Guard direct SKIING -> LIFT transitions against short uphill crests (< 15 m and < 15 s)
        if (confirmedState == ActivityState.SKIING &&
            rawTarget == ActivityState.LIFT &&
            metrics.deltaAltMeters < config.maxShortUphillGainMeters
        ) {
            val activeDuration = if (candidateState == ActivityState.LIFT) {
                point.timestampEpochMs - candidateSinceEpochMs
            } else {
                0L
            }
            if (activeDuration < config.maxShortUphillDurationMs) {
                if (candidateState != ActivityState.LIFT) {
                    candidateState = ActivityState.LIFT
                    candidateSinceEpochMs = point.timestampEpochMs
                }
                return confirmedState
            }
        }

        if (candidateState != rawTarget) {
            candidateState = rawTarget
            candidateSinceEpochMs = if (rawTarget == ActivityState.IDLE) {
                findTrailingIdleOnsetEpochMs(realtimeWindow, point.timestampEpochMs, mode)
            } else {
                findTrailingMotionOnsetEpochMs(realtimeWindow, rawTarget, point.timestampEpochMs, mode)
            }
        }

        val requiredHysteresisMs = when (rawTarget) {
            ActivityState.IDLE -> config.idleHysteresisMs
            ActivityState.LIFT -> config.liftHysteresisMs
            ActivityState.SKINNING -> config.skinningHysteresisMs
            ActivityState.SKIING -> config.skiingHysteresisMs
            else -> 0L
        }

        if (point.timestampEpochMs - candidateSinceEpochMs >= requiredHysteresisMs) {
            confirmedState = rawTarget
            candidateState = null
            candidateSinceEpochMs = 0L
        }

        return confirmedState
    }

    /**
     * Executes full batch classification and the 7-stage post-processing pipeline on filtered
     * [TrackPoint]s for a session.
     */
    fun analyze(
        points: List<TrackPoint>,
        sessionId: String,
        mode: SkiMode = SkiMode.ALPINE
    ): SegmentationAnalysis {
        if (points.isEmpty()) {
            return SegmentationAnalysis(
                segments = emptyList(),
                classifiedPoints = emptyList(),
                suggestedTrimEndTimeMs = null
            )
        }

        val orderedPoints = if (isOrderedByTimestamp(points)) {
            points
        } else {
            points.sortedBy { it.timestampEpochMs }
        }

        // Stage 1: Detect forgotten car drive at high speed on flat terrain (> 18 m/s, |slope| < 4°, > 60 s)
        val suggestedTrimEndMs = detectCarDriveSuggestedTrimEnd(orderedPoints)

        // Initial pass: run real-time hysteresis classifier with exact onset boundary back-dating
        val pointStates = classifyPointStatesWithOnsetAlignment(orderedPoints, mode)

        // Build contiguous raw intervals (splitting SKIING at > 15 s and other states at > 30 s gaps)
        var intervals = buildInitialIntervals(pointStates, orderedPoints)

        // Stage 1b: Bridge GPS signal dropouts (15 s < dt <= 10 min) inside metallic gondolas / funicular tunnels (>= +30 m climb)
        if (!mode.isContinuousEndurance) {
            intervals = bridgeLiftSignalDropouts(intervals, orderedPoints)
        }

        // Stage 2: Merge stopped lift (LIFT + IDLE < 120 s + LIFT) & short skinning breathers
        if (!mode.isContinuousEndurance) {
            intervals = mergeStoppedLifts(intervals, orderedPoints)
        }
        intervals = mergeShortSkinningPauses(intervals, orderedPoints)

        // Stage 3: Absorb short uphill rollers inside ski runs (< 15 m OR < 15 s)
        if (!mode.isContinuousEndurance) {
            intervals = absorbShortUphillsInSkiing(intervals, orderedPoints)
        }

        // Stage 4: Merge short mid-run ski pauses (SKIING + IDLE < 45 s + SKIING), tracking pausedIntervals
        intervals = mergeShortSkiPauses(intervals, orderedPoints)

        // Stage 4b: Trim slow flat run-out / skating to lift (< 1.8 m/s & |slope| < 2° for >= 5 s) into IDLE/QUEUE
        if (!mode.isContinuousEndurance) {
            intervals = trimSlowFlatSkiRunOuts(intervals, orderedPoints)
        }

        // Stage 5: Enforce minimum valid ski run criteria (drop >= 25 m & distance >= 150 m;
        // continuous endurance disciplines require only distance >= 100 m with no drop requirement)
        intervals = filterInvalidShortSkiRuns(intervals, orderedPoints, sessionId, mode)

        // Stage 6: Detect lift queues (IDLE immediately preceding LIFT within <= 100 m radius -> QUEUE)
        if (!mode.isContinuousEndurance) {
            intervals = detectLiftQueues(intervals, orderedPoints)
        }

        // Final consolidation of any adjacent identical non-SKIING intervals without pauses or recording gaps
        intervals = coalesceAdjacentIdenticalIntervals(intervals, orderedPoints)

        // Stage 7: Assign sequential orderIndex, runNumber (1..R for SKIING), and compute final SI metrics
        val finalSegments = ArrayList<SessionSegment>(intervals.size)
        val updatedPoints = orderedPoints.toMutableList()
        var currentRunNumber = 0

        for ((orderIdx, interval) in intervals.withIndex()) {
            val segmentId = "$sessionId-seg-${orderIdx + 1}"
            val runNum = if (interval.type == SegmentType.SKIING) {
                currentRunNumber += 1
                currentRunNumber
            } else {
                null
            }

            val slice = orderedPoints.subList(interval.startIdx, interval.endIdx + 1)
            val segment = metricsCalculator.calculateSegment(
                id = segmentId,
                sessionId = sessionId,
                orderIndex = orderIdx,
                runNumber = runNum,
                type = interval.type,
                points = slice,
                pausedIntervals = interval.pausedIntervals,
                mode = mode
            )
            finalSegments.add(segment)

            val activityState = interval.type.toActivityState()
            for (ptIdx in interval.startIdx..interval.endIdx) {
                val pt = updatedPoints[ptIdx]
                val isInsideMergedPause = interval.type == SegmentType.SKIING &&
                    interval.pausedIntervals.any {
                        pt.timestampEpochMs in it.startEpochMs..it.endEpochMs
                    }
                updatedPoints[ptIdx] = pt.copy(
                    rawState = if (isInsideMergedPause) ActivityState.IDLE else activityState,
                    segmentId = segmentId
                )
            }
        }

        return SegmentationAnalysis(
            segments = finalSegments,
            classifiedPoints = updatedPoints,
            suggestedTrimEndTimeMs = suggestedTrimEndMs
        )
    }

    private data class MutableInterval(
        val type: SegmentType,
        val startIdx: Int,
        val endIdx: Int,
        val pausedIntervals: List<MetricsCalculator.PauseInterval> = emptyList()
    ) {
        fun durationMs(points: List<TrackPoint>): Long =
            (points[endIdx].timestampEpochMs - points[startIdx].timestampEpochMs).coerceAtLeast(0L)
    }

    private fun classifyPointStatesWithOnsetAlignment(
        points: List<TrackPoint>,
        mode: SkiMode
    ): Array<SegmentType> {
        val n = points.size
        val assigned = Array(n) { SegmentType.IDLE }
        if (n < 2) return assigned

        val window = ArrayDeque<TrackPoint>()
        var currentConfirmed: ActivityState = ActivityState.UNKNOWN
        var blockStartIdx = 0
        var pendingTarget: ActivityState? = null
        var pendingSinceEpochMs = 0L
        var pendingOnsetIndex = 0

        for (idx in points.indices) {
            val point = points[idx]
            val prevInWindow = window.lastOrNull()
            if (prevInWindow != null &&
                point.timestampEpochMs - prevInWindow.timestampEpochMs > config.maxRecordingGapSplitMs
            ) {
                // Manual pause / long gap: reset window & pending transition cleanly
                window.clear()
                currentConfirmed = ActivityState.UNKNOWN
                blockStartIdx = idx
                pendingTarget = null
                pendingSinceEpochMs = 0L
            }
            window.addLast(point)
            while (window.size > 2 &&
                point.timestampEpochMs - window.first().timestampEpochMs > config.slidingWindowMs
            ) {
                window.removeFirst()
            }

            if (currentConfirmed != ActivityState.UNKNOWN) {
                assigned[idx] = currentConfirmed.toSegmentType()
            }

            val metrics = computeWindowMetrics(window) ?: continue
            val rawTarget = evaluateWindowTargetState(metrics, mode)

            if (rawTarget == null || rawTarget == currentConfirmed) {
                pendingTarget = null
                pendingSinceEpochMs = 0L
                continue
            }

            // Short uphill guard while actively skiing
            if (currentConfirmed == ActivityState.SKIING &&
                rawTarget == ActivityState.LIFT &&
                metrics.deltaAltMeters < config.maxShortUphillGainMeters
            ) {
                val elapsed = if (pendingTarget == ActivityState.LIFT) {
                    point.timestampEpochMs - pendingSinceEpochMs
                } else {
                    0L
                }
                if (elapsed < config.maxShortUphillDurationMs) {
                    if (pendingTarget != ActivityState.LIFT) {
                        pendingTarget = ActivityState.LIFT
                        pendingSinceEpochMs = point.timestampEpochMs
                        pendingOnsetIndex = findOnsetIndexInPoints(points, idx, rawTarget, mode)
                    }
                    continue
                }
            }

            if (pendingTarget != rawTarget) {
                pendingTarget = rawTarget
                pendingOnsetIndex = findOnsetIndexInPoints(points, idx, rawTarget, mode)
                pendingSinceEpochMs = points[pendingOnsetIndex].timestampEpochMs
            }

            val requiredHysteresisMs = when (rawTarget) {
                ActivityState.IDLE -> config.idleHysteresisMs
                ActivityState.LIFT -> config.liftHysteresisMs
                ActivityState.SKINNING -> config.skinningHysteresisMs
                ActivityState.SKIING -> config.skiingHysteresisMs
                else -> 0L
            }

            if (point.timestampEpochMs - pendingSinceEpochMs >= requiredHysteresisMs) {
                val fillFrom = if (currentConfirmed == ActivityState.UNKNOWN) {
                    blockStartIdx
                } else {
                    pendingOnsetIndex.coerceIn(blockStartIdx, idx)
                }
                val newSegType = rawTarget.toSegmentType()
                for (fillIdx in fillFrom..idx) {
                    assigned[fillIdx] = newSegType
                }
                currentConfirmed = rawTarget
                pendingTarget = null
                pendingSinceEpochMs = 0L
            }
        }

        return assigned
    }

    private fun findOnsetIndexInPoints(
        points: List<TrackPoint>,
        currentIndex: Int,
        target: ActivityState,
        mode: SkiMode = SkiMode.ALPINE
    ): Int {
        val currentEpoch = points[currentIndex].timestampEpochMs
        val earliestLookbackTime = currentEpoch - config.slidingWindowMs
        var onsetIdx = currentIndex
        val idleSpeedCutoff = effectiveIdleMaxHorizSpeedMps(mode)
        val enduranceTravelSpeed = enduranceMinTravelSpeedMps(mode)

        for (i in currentIndex downTo 1) {
            val pt = points[i]
            if (pt.timestampEpochMs < earliestLookbackTime) break

            val matchesPointKinematics = when (target) {
                ActivityState.IDLE -> {
                    pt.speedMps < idleSpeedCutoff &&
                        abs(pt.verticalSpeedMps) < config.idleMaxAbsVertSpeedMps * 2.0
                }
                ActivityState.LIFT -> {
                    !mode.isContinuousEndurance &&
                        pt.verticalSpeedMps > 0.20f &&
                        pt.speedMps >= 0.9f &&
                        pt.speedMps <= config.liftMaxHorizSpeedMps.toFloat() + 1.0f
                }
                ActivityState.SKINNING -> {
                    if (mode.isContinuousEndurance) {
                        pt.verticalSpeedMps >= 0.04f && pt.speedMps >= 0.25f
                    } else {
                        pt.verticalSpeedMps > 0.04f &&
                            pt.speedMps >= 0.20f &&
                            pt.speedMps <= config.skinningMaxHorizSpeedMps.toFloat() + 0.5f
                    }
                }
                ActivityState.SKIING -> {
                    if (mode.isContinuousEndurance) {
                        pt.speedMps >= (enduranceTravelSpeed * 0.85).toFloat()
                    } else {
                        (pt.verticalSpeedMps < -0.25f && pt.speedMps >= 1.5f) ||
                            (pt.speedMps >= 4.0f && pt.verticalSpeedMps <= 0.25f)
                    }
                }
                else -> false
            }

            if (matchesPointKinematics) {
                onsetIdx = i
            } else {
                break
            }
        }
        // Include the boundary anchor sample immediately preceding the kinematic jump when starting motion
        if (target != ActivityState.IDLE && onsetIdx > 0) {
            val prevPt = points[onsetIdx - 1]
            if (points[onsetIdx].timestampEpochMs - prevPt.timestampEpochMs <= 2_000L &&
                prevPt.speedMps < idleSpeedCutoff
            ) {
                return onsetIdx
            }
        }
        return onsetIdx
    }

    private fun findTrailingIdleOnsetEpochMs(
        window: ArrayDeque<TrackPoint>,
        fallbackMs: Long,
        mode: SkiMode = SkiMode.ALPINE
    ): Long {
        val idleSpeedCutoff = effectiveIdleMaxHorizSpeedMps(mode)
        var onset = fallbackMs
        for (i in (window.size - 1) downTo 0) {
            val pt = window[i]
            if (pt.speedMps < idleSpeedCutoff &&
                abs(pt.verticalSpeedMps) < config.idleMaxAbsVertSpeedMps * 2.0
            ) {
                onset = pt.timestampEpochMs
            } else {
                break
            }
        }
        return onset
    }

    private fun findTrailingMotionOnsetEpochMs(
        window: ArrayDeque<TrackPoint>,
        target: ActivityState,
        fallbackMs: Long,
        mode: SkiMode = SkiMode.ALPINE
    ): Long {
        val enduranceTravelSpeed = enduranceMinTravelSpeedMps(mode)
        var onset = fallbackMs
        for (i in (window.size - 1) downTo 0) {
            val pt = window[i]
            val matches = when (target) {
                ActivityState.LIFT -> !mode.isContinuousEndurance &&
                    pt.verticalSpeedMps > 0.20f && pt.speedMps >= 0.9f
                ActivityState.SKINNING -> if (mode.isContinuousEndurance) {
                    pt.verticalSpeedMps >= 0.04f && pt.speedMps >= 0.25f
                } else {
                    pt.verticalSpeedMps > 0.04f && pt.speedMps >= 0.20f
                }
                ActivityState.SKIING -> if (mode.isContinuousEndurance) {
                    pt.speedMps >= (enduranceTravelSpeed * 0.85).toFloat()
                } else {
                    (pt.verticalSpeedMps < -0.25f && pt.speedMps >= 1.5f) ||
                        (pt.speedMps >= 4.0f && pt.verticalSpeedMps <= 0.25f)
                }
                else -> false
            }
            if (matches) {
                onset = pt.timestampEpochMs
            } else {
                break
            }
        }
        return onset
    }

    private fun enduranceMinTravelSpeedMps(mode: SkiMode): Double = when (mode) {
        SkiMode.CROSS_COUNTRY -> config.crossCountryMinHorizSpeedMps
        SkiMode.SNOWSHOE -> config.snowshoeMinHorizSpeedMps
        else -> config.skiDescentMinHorizSpeedMps
    }

    private fun effectiveIdleMaxHorizSpeedMps(mode: SkiMode): Double =
        if (mode.isContinuousEndurance) {
            enduranceMinTravelSpeedMps(mode) * 0.70
        } else {
            config.idleMaxHorizSpeedMps
        }

    private fun computeWindowMetrics(window: Collection<TrackPoint>): WindowMetrics? {
        if (window.size < 2) return null
        val first = window.first()
        val last = window.last()
        val dtSec = last.deltaTimeSecondsFrom(first)
        if (dtSec <= 0.0) return null
        // Allow sparse GPS cadences (e.g. 5 s LONG_IDLE or 3–5 s GPX) once the window spans >= 4 s
        val hasEnoughPoints = window.size >= config.minWindowPoints ||
            dtSec >= config.sparseMinWindowSpanSec
        if (!hasEnoughPoints) return null

        val deltaAlt = last.fusedAltitudeMeters - first.fusedAltitudeMeters
        val vSpeed = deltaAlt / dtSec

        var pathHorizMeters = 0.0
        var activeStepSec = 0.0
        var speedSum = 0.0
        var prev: TrackPoint? = null
        for (pt in window) {
            speedSum += pt.speedMps.toDouble()
            val p = prev
            if (p != null) {
                val stepSec = pt.deltaTimeSecondsFrom(p)
                if (stepSec > 0.0 && stepSec * 1_000.0 <= config.maxKinematicStepGapMs.toDouble()) {
                    pathHorizMeters += GeoMath.haversineDistanceMeters(
                        p.latitude,
                        p.longitude,
                        pt.latitude,
                        pt.longitude
                    )
                    activeStepSec += stepSec
                }
            }
            prev = pt
        }

        val netDisplacementMeters = GeoMath.haversineDistanceMeters(
            first.latitude,
            first.longitude,
            last.latitude,
            last.longitude
        )
        val pathSpeedMps = if (activeStepSec > 0.0) pathHorizMeters / activeStepSec else 0.0
        val netSpeedMps = netDisplacementMeters / dtSec
        val avgReportedSpeedMps = speedSum / window.size.toDouble()

        // Suppress random stationary GPS coordinate wander while preserving full carving speed
        val hSpeed = if (avgReportedSpeedMps > 0.0) {
            min(max(pathSpeedMps, avgReportedSpeedMps), max(avgReportedSpeedMps, netSpeedMps))
        } else {
            netSpeedMps
        }

        val effectiveHorizForSlope = max(netDisplacementMeters, hSpeed * dtSec)
        val slopeDeg = GeoMath.slopeDegrees(deltaAlt, effectiveHorizForSlope)

        return WindowMetrics(
            startEpochMs = first.timestampEpochMs,
            endEpochMs = last.timestampEpochMs,
            pointCount = window.size,
            deltaAltMeters = deltaAlt,
            verticalSpeedMps = vSpeed,
            horizontalSpeedMps = hSpeed,
            horizontalDistanceMeters = effectiveHorizForSlope,
            slopeDeg = slopeDeg
        )
    }

    private fun evaluateWindowTargetState(
        metrics: WindowMetrics,
        mode: SkiMode = SkiMode.ALPINE
    ): ActivityState? {
        val hSpeed = metrics.horizontalSpeedMps
        val vSpeed = metrics.verticalSpeedMps
        val deltaAlt = metrics.deltaAltMeters

        if (mode.isContinuousEndurance) {
            val minActiveSpeed = enduranceMinTravelSpeedMps(mode)
            val idleMaxSpeed = effectiveIdleMaxHorizSpeedMps(mode)
            return when {
                vSpeed >= config.skinningMinVertSpeedMps &&
                    hSpeed >= config.skinningMinHorizSpeedMps &&
                    deltaAlt >= config.enduranceClimbMinDeltaAltMeters -> ActivityState.SKINNING

                hSpeed < idleMaxSpeed &&
                    abs(vSpeed) < config.idleMaxAbsVertSpeedMps -> ActivityState.IDLE

                hSpeed >= minActiveSpeed -> ActivityState.SKIING

                else -> null
            }
        }

        if (mode == SkiMode.SKITOUR) {
            if (vSpeed >= config.skinningMinVertSpeedMps &&
                hSpeed in config.skinningMinHorizSpeedMps..config.skinningMaxHorizSpeedMps &&
                deltaAlt >= config.skinningMinDeltaAltMeters
            ) {
                return ActivityState.SKINNING
            }
            // Fast cable car / chairlift access in skitour mode (> 2.35 m/s) still classifies as LIFT
            if (vSpeed > config.liftMinVertSpeedMps &&
                hSpeed > config.skinningMaxHorizSpeedMps &&
                hSpeed <= config.liftMaxHorizSpeedMps &&
                deltaAlt > config.liftMinDeltaAltMeters
            ) {
                return ActivityState.LIFT
            }
        }

        return when {
            hSpeed < config.idleMaxHorizSpeedMps &&
                abs(vSpeed) < config.idleMaxAbsVertSpeedMps -> ActivityState.IDLE

            vSpeed > config.liftMinVertSpeedMps &&
                hSpeed >= config.liftMinHorizSpeedMps &&
                hSpeed <= config.liftMaxHorizSpeedMps &&
                deltaAlt > config.liftMinDeltaAltMeters -> ActivityState.LIFT

            (vSpeed < config.skiDescentMaxVertSpeedMps &&
                hSpeed > config.skiDescentMinHorizSpeedMps) ||
                (hSpeed > config.skiTraverseMinHorizSpeedMps &&
                    vSpeed <= config.skiTraverseMaxVertSpeedMps) -> ActivityState.SKIING

            else -> null
        }
    }

    private fun buildInitialIntervals(
        states: Array<SegmentType>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        if (states.isEmpty()) return emptyList()
        val result = ArrayList<MutableInterval>()
        var start = 0
        var currentType = states[0]

        for (i in 1 until states.size) {
            val gapMs = points[i].timestampEpochMs - points[i - 1].timestampEpochMs
            val maxAllowedGapMs = if (currentType == SegmentType.SKIING || states[i] == SegmentType.SKIING) {
                config.maxKinematicStepGapMs
            } else {
                config.maxRecordingGapSplitMs
            }
            if (states[i] != currentType || gapMs > maxAllowedGapMs) {
                result.add(MutableInterval(type = currentType, startIdx = start, endIdx = i - 1))
                start = i
                currentType = states[i]
            }
        }
        result.add(MutableInterval(type = currentType, startIdx = start, endIdx = states.lastIndex))
        return result
    }

    /**
     * Bridges GPS signal dropouts (`15 s < dt <= 10 min`) inside metallic gondola cabins or
     * underground funicular tunnels whenever the post-dropout altitude proves a real climb of
     * `>= 30 m` at plausible aerialway 3D chord speed (`0.35 .. 15.0 m/s`), preventing split or
     * discarded `LIFT` segments without fabricating instantaneous speed spikes.
     */
    private fun bridgeLiftSignalDropouts(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        if (intervals.size < 2) return intervals
        var current = intervals.toMutableList()
        var changed = true

        while (changed) {
            changed = false
            val nextList = ArrayList<MutableInterval>(current.size + 2)
            var i = 0
            while (i < current.size) {
                if (i + 1 < current.size) {
                    val left = current[i]
                    val right = current[i + 1]
                    if (isPlausibleLiftDropoutClimb(points[left.endIdx], points[right.startIdx])) {
                        when {
                            // Case 1: LIFT -> [gondola/tunnel dropout +30..+800 m] -> LIFT
                            left.type == SegmentType.LIFT && right.type == SegmentType.LIFT -> {
                                nextList.add(
                                    MutableInterval(
                                        type = SegmentType.LIFT,
                                        startIdx = left.startIdx,
                                        endIdx = right.endIdx
                                    )
                                )
                                i += 2
                                changed = true
                                continue
                            }

                            // Case 2: LIFT -> [dropout] -> brief top-station arrival IDLE/SKIING
                            left.type == SegmentType.LIFT -> {
                                nextList.add(
                                    MutableInterval(
                                        type = SegmentType.LIFT,
                                        startIdx = left.startIdx,
                                        endIdx = right.startIdx
                                    )
                                )
                                if (right.startIdx < right.endIdx) {
                                    nextList.add(right.copy(startIdx = right.startIdx + 1))
                                }
                                i += 2
                                changed = true
                                continue
                            }

                            // Case 3: Bottom station IDLE/QUEUE -> [dropout] -> LIFT
                            right.type == SegmentType.LIFT &&
                                (left.type == SegmentType.IDLE || left.type == SegmentType.QUEUE) -> {
                                if (left.startIdx < left.endIdx) {
                                    nextList.add(left.copy(endIdx = left.endIdx - 1))
                                }
                                nextList.add(
                                    MutableInterval(
                                        type = SegmentType.LIFT,
                                        startIdx = left.endIdx,
                                        endIdx = right.endIdx
                                    )
                                )
                                i += 2
                                changed = true
                                continue
                            }

                            // Case 4: Full enclosed cabin ride between bottom IDLE/QUEUE and top IDLE/SKIING
                            (left.type == SegmentType.IDLE || left.type == SegmentType.QUEUE) -> {
                                if (left.startIdx < left.endIdx) {
                                    nextList.add(left.copy(endIdx = left.endIdx - 1))
                                }
                                nextList.add(
                                    MutableInterval(
                                        type = SegmentType.LIFT,
                                        startIdx = left.endIdx,
                                        endIdx = right.startIdx
                                    )
                                )
                                if (right.startIdx < right.endIdx) {
                                    nextList.add(right.copy(startIdx = right.startIdx + 1))
                                }
                                i += 2
                                changed = true
                                continue
                            }
                        }
                    }
                }
                nextList.add(current[i])
                i += 1
            }
            current = nextList
        }
        return current
    }

    private fun isPlausibleLiftDropoutClimb(
        prevPt: TrackPoint,
        nextPt: TrackPoint
    ): Boolean {
        val gapMs = nextPt.timestampEpochMs - prevPt.timestampEpochMs
        if (gapMs <= config.maxKinematicStepGapMs || gapMs > config.maxLiftDropoutBridgeMs) {
            return false
        }
        val gainMeters = nextPt.fusedAltitudeMeters - prevPt.fusedAltitudeMeters
        if (gainMeters < config.minLiftDropoutGainMeters) {
            return false
        }
        val dtSec = gapMs / 1_000.0
        val horizMeters = GeoMath.haversineDistanceMeters(
            prevPt.latitude,
            prevPt.longitude,
            nextPt.latitude,
            nextPt.longitude
        )
        val chord3d = GeoMath.distance3dMeters(
            horizMeters,
            prevPt.fusedAltitudeMeters,
            nextPt.fusedAltitudeMeters
        )
        val avgSpeed3d = chord3d / dtSec
        val avgVertSpeed = gainMeters / dtSec
        return avgSpeed3d in config.minLiftDropoutAvgSpeed3dMps..config.maxLiftDropoutAvgSpeed3dMps &&
            avgVertSpeed in 0.12..8.5
    }

    private fun mergeStoppedLifts(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        var current = intervals.toMutableList()
        var mergedAny = true
        while (mergedAny) {
            mergedAny = false
            val next = ArrayList<MutableInterval>(current.size)
            var i = 0
            while (i < current.size) {
                if (i + 2 < current.size &&
                    current[i].type == SegmentType.LIFT &&
                    current[i + 1].type == SegmentType.IDLE &&
                    current[i + 2].type == SegmentType.LIFT
                ) {
                    val stopSpanMs = points[current[i + 2].startIdx].timestampEpochMs -
                        points[current[i].endIdx].timestampEpochMs
                    if (stopSpanMs < config.maxLiftStopMergeMs) {
                        next.add(
                            MutableInterval(
                                type = SegmentType.LIFT,
                                startIdx = current[i].startIdx,
                                endIdx = current[i + 2].endIdx
                            )
                        )
                        i += 3
                        mergedAny = true
                        continue
                    }
                }
                next.add(current[i])
                i += 1
            }
            current = next
        }
        return current
    }

    private fun mergeShortSkinningPauses(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        var current = intervals.toMutableList()
        var mergedAny = true
        while (mergedAny) {
            mergedAny = false
            val next = ArrayList<MutableInterval>(current.size)
            var i = 0
            while (i < current.size) {
                if (i + 2 < current.size &&
                    current[i].type == SegmentType.SKINNING &&
                    current[i + 1].type == SegmentType.IDLE &&
                    current[i + 2].type == SegmentType.SKINNING
                ) {
                    val idleInterval = current[i + 1]
                    val gapBeforeMs = points[idleInterval.startIdx].timestampEpochMs -
                        points[current[i].endIdx].timestampEpochMs
                    val gapAfterMs = points[current[i + 2].startIdx].timestampEpochMs -
                        points[idleInterval.endIdx].timestampEpochMs
                    val pauseStartMs = points[current[i].endIdx].timestampEpochMs
                    val pauseEndMs = points[current[i + 2].startIdx].timestampEpochMs
                    val stopSpanMs = (pauseEndMs - pauseStartMs).coerceAtLeast(0L)
                    if (gapBeforeMs <= config.maxRecordingGapSplitMs &&
                        gapAfterMs <= config.maxRecordingGapSplitMs &&
                        stopSpanMs < config.maxSkinningPauseMergeMs
                    ) {
                        val combinedPauses = current[i].pausedIntervals +
                            MetricsCalculator.PauseInterval(pauseStartMs, pauseEndMs) +
                            current[i + 2].pausedIntervals
                        next.add(
                            MutableInterval(
                                type = SegmentType.SKINNING,
                                startIdx = current[i].startIdx,
                                endIdx = current[i + 2].endIdx,
                                pausedIntervals = combinedPauses
                            )
                        )
                        i += 3
                        mergedAny = true
                        continue
                    }
                }
                next.add(current[i])
                i += 1
            }
            current = next
        }
        return current
    }

    private fun absorbShortUphillsInSkiing(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        var current = intervals.toMutableList()
        var mergedAny = true
        while (mergedAny) {
            mergedAny = false
            val next = ArrayList<MutableInterval>(current.size)
            var i = 0
            while (i < current.size) {
                if (i + 2 < current.size &&
                    current[i].type == SegmentType.SKIING &&
                    current[i + 1].type == SegmentType.LIFT &&
                    current[i + 2].type == SegmentType.SKIING
                ) {
                    val mid = current[i + 1]
                    val gapBeforeMs = points[mid.startIdx].timestampEpochMs -
                        points[current[i].endIdx].timestampEpochMs
                    val gapAfterMs = points[current[i + 2].startIdx].timestampEpochMs -
                        points[mid.endIdx].timestampEpochMs
                    val midDurationMs = points[current[i + 2].startIdx].timestampEpochMs -
                        points[current[i].endIdx].timestampEpochMs
                    val midSlice = points.subList(mid.startIdx, mid.endIdx + 1)
                    val gain = (midSlice.maxOf { it.fusedAltitudeMeters } -
                        midSlice.minOf { it.fusedAltitudeMeters }).coerceAtLeast(0.0)

                    if (gapBeforeMs <= config.maxRecordingGapSplitMs &&
                        gapAfterMs <= config.maxRecordingGapSplitMs &&
                        (gain < config.maxShortUphillGainMeters ||
                            midDurationMs < config.maxShortUphillDurationMs)
                    ) {
                        next.add(
                            MutableInterval(
                                type = SegmentType.SKIING,
                                startIdx = current[i].startIdx,
                                endIdx = current[i + 2].endIdx,
                                pausedIntervals = current[i].pausedIntervals +
                                    current[i + 2].pausedIntervals
                            )
                        )
                        i += 3
                        mergedAny = true
                        continue
                    }
                }
                next.add(current[i])
                i += 1
            }
            current = next
        }
        return current
    }

    private fun mergeShortSkiPauses(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        var current = intervals.toMutableList()
        var mergedAny = true
        while (mergedAny) {
            mergedAny = false
            val next = ArrayList<MutableInterval>(current.size)
            var i = 0
            while (i < current.size) {
                if (i + 2 < current.size &&
                    current[i].type == SegmentType.SKIING &&
                    current[i + 1].type == SegmentType.IDLE &&
                    current[i + 2].type == SegmentType.SKIING
                ) {
                    val idleInterval = current[i + 1]
                    val gapBeforeMs = points[idleInterval.startIdx].timestampEpochMs -
                        points[current[i].endIdx].timestampEpochMs
                    val gapAfterMs = points[current[i + 2].startIdx].timestampEpochMs -
                        points[idleInterval.endIdx].timestampEpochMs
                    val pauseStartMs = points[current[i].endIdx].timestampEpochMs
                    val pauseEndMs = points[current[i + 2].startIdx].timestampEpochMs
                    val pauseDurationMs = (pauseEndMs - pauseStartMs).coerceAtLeast(0L)

                    if (gapBeforeMs <= config.maxRecordingGapSplitMs &&
                        gapAfterMs <= config.maxRecordingGapSplitMs &&
                        pauseDurationMs < config.maxSkiPauseMergeMs
                    ) {
                        val combinedPauses = current[i].pausedIntervals +
                            MetricsCalculator.PauseInterval(pauseStartMs, pauseEndMs) +
                            current[i + 2].pausedIntervals
                        next.add(
                            MutableInterval(
                                type = SegmentType.SKIING,
                                startIdx = current[i].startIdx,
                                endIdx = current[i + 2].endIdx,
                                pausedIntervals = combinedPauses
                            )
                        )
                        i += 3
                        mergedAny = true
                        continue
                    }
                }
                next.add(current[i])
                i += 1
            }
            current = next
        }
        return current
    }

    private fun trimSlowFlatSkiRunOuts(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        if (intervals.isEmpty()) return intervals
        val out = ArrayList<MutableInterval>(intervals.size + 4)

        for (i in intervals.indices) {
            val current = intervals[i]
            val following = intervals.getOrNull(i + 1)
            val precedesStopOrLift = following == null ||
                following.type == SegmentType.IDLE ||
                following.type == SegmentType.QUEUE ||
                following.type == SegmentType.LIFT

            if (current.type != SegmentType.SKIING ||
                !precedesStopOrLift ||
                current.endIdx - current.startIdx < 4
            ) {
                out.add(current)
                continue
            }

            var tailStartIdx = current.endIdx + 1
            for (k in current.endIdx downTo (current.startIdx + 2)) {
                val pt = points[k]
                val prevPt = points[k - 1]
                val stepHoriz = GeoMath.haversineDistanceMeters(
                    prevPt.latitude,
                    prevPt.longitude,
                    pt.latitude,
                    pt.longitude
                )
                val stepDeltaAlt = pt.fusedAltitudeMeters - prevPt.fusedAltitudeMeters
                val localStepSlopeDeg = if (stepHoriz > 0.25) {
                    GeoMath.slopeDegrees(stepDeltaAlt, stepHoriz)
                } else {
                    val vhApprox = kotlin.math.sqrt(
                        (pt.speedMps * pt.speedMps - pt.verticalSpeedMps * pt.verticalSpeedMps)
                            .coerceAtLeast(0f)
                    ).toDouble()
                    if (vhApprox > 0.25) {
                        GeoMath.slopeDegrees(pt.verticalSpeedMps.toDouble(), vhApprox)
                    } else {
                        0f
                    }
                }
                val isSlowAndFlatSample = pt.speedMps < config.runOutTrimMaxSpeed3dMps &&
                    abs(localStepSlopeDeg) < config.runOutTrimMaxAbsSlopeDeg
                if (isSlowAndFlatSample) {
                    tailStartIdx = k
                } else {
                    break
                }
            }

            if (tailStartIdx <= current.endIdx) {
                val tailSpanMs = points[current.endIdx].timestampEpochMs -
                    points[tailStartIdx].timestampEpochMs
                if (tailSpanMs >= config.runOutTrimMinDurationMs) {
                    var tailHoriz = 0.0
                    for (m in (tailStartIdx + 1)..current.endIdx) {
                        tailHoriz += GeoMath.haversineDistanceMeters(
                            points[m - 1].latitude,
                            points[m - 1].longitude,
                            points[m].latitude,
                            points[m].longitude
                        )
                    }
                    val tailDeltaAlt = points[current.endIdx].fusedAltitudeMeters -
                        points[tailStartIdx].fusedAltitudeMeters
                    val tailSlopeDeg = GeoMath.slopeDegrees(tailDeltaAlt, tailHoriz)
                    val tailSpeed3d = GeoMath.clampedDistance3dMeters(
                        tailHoriz,
                        points[tailStartIdx].fusedAltitudeMeters,
                        points[current.endIdx].fusedAltitudeMeters
                    ) / (tailSpanMs / 1_000.0)

                    if (tailSlopeDeg < config.runOutTrimMaxAbsSlopeDeg &&
                        tailSpeed3d < config.runOutTrimMaxSpeed3dMps
                    ) {
                        val trimmedSkiEndIdx = tailStartIdx - 1
                        val trimmedSkiEndMs = points[trimmedSkiEndIdx].timestampEpochMs
                        val prunedPauses = current.pausedIntervals.mapNotNull { p ->
                            if (p.startEpochMs >= trimmedSkiEndMs) {
                                null
                            } else {
                                MetricsCalculator.PauseInterval(
                                    startEpochMs = p.startEpochMs,
                                    endEpochMs = min(p.endEpochMs, trimmedSkiEndMs)
                                )
                            }
                        }
                        out.add(
                            current.copy(
                                endIdx = trimmedSkiEndIdx,
                                pausedIntervals = prunedPauses
                            )
                        )
                        out.add(
                            MutableInterval(
                                type = SegmentType.IDLE,
                                startIdx = tailStartIdx,
                                endIdx = current.endIdx
                            )
                        )
                        continue
                    }
                }
            }

            out.add(current)
        }

        return coalesceAdjacentIdenticalIntervals(out, points)
    }

    private fun filterInvalidShortSkiRuns(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>,
        sessionId: String,
        mode: SkiMode = SkiMode.ALPINE
    ): List<MutableInterval> {
        return intervals.mapIndexed { idx, interval ->
            if (interval.type != SegmentType.SKIING) {
                interval
            } else {
                val slice = points.subList(interval.startIdx, interval.endIdx + 1)
                val probe = metricsCalculator.calculateSegment(
                    id = "$sessionId-probe-$idx",
                    sessionId = sessionId,
                    orderIndex = idx,
                    runNumber = 1,
                    type = SegmentType.SKIING,
                    points = slice,
                    pausedIntervals = interval.pausedIntervals,
                    mode = mode
                )
                val isValidRun = if (mode.isContinuousEndurance) {
                    probe.distanceMeters >= config.enduranceMinValidDistanceMeters
                } else {
                    probe.elevationLossMeters >= config.minValidRunElevationLossMeters &&
                        probe.distanceMeters >= config.minValidRunDistanceMeters
                }
                if (isValidRun) {
                    interval
                } else {
                    MutableInterval(
                        type = SegmentType.IDLE,
                        startIdx = interval.startIdx,
                        endIdx = interval.endIdx
                    )
                }
            }
        }.let { coalesceAdjacentIdenticalIntervals(it, points) }
    }

    private fun detectLiftQueues(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        val result = ArrayList<MutableInterval>(intervals.size + 2)

        for (i in intervals.indices) {
            val current = intervals[i]
            val following = intervals.getOrNull(i + 1)

            if (current.type != SegmentType.IDLE || following?.type != SegmentType.LIFT) {
                result.add(current)
                continue
            }

            val liftStartPoint = points[following.startIdx]

            // 1. Test if the entire IDLE interval qualifies as a lift queue
            if (isValidQueueSlice(
                    points = points,
                    startIdx = current.startIdx,
                    endIdx = current.endIdx,
                    liftBoardEpochMs = liftStartPoint.timestampEpochMs,
                    liftStartPoint = liftStartPoint
                )
            ) {
                result.add(current.copy(type = SegmentType.QUEUE))
                continue
            }

            // 2. Otherwise check if the user walked from a lodge (> 100 m or > 15 min static)
            //    into the lift queue zone (<= 100 m) for the trailing 20 s .. 40 min before boarding.
            val trailingQueueStartIdx = findTrailingQueueStartIndex(
                points = points,
                idleStartIdx = current.startIdx,
                idleEndIdx = current.endIdx,
                liftStartPoint = liftStartPoint
            )

            if (trailingQueueStartIdx != null && trailingQueueStartIdx > current.startIdx) {
                result.add(
                    MutableInterval(
                        type = SegmentType.IDLE,
                        startIdx = current.startIdx,
                        endIdx = trailingQueueStartIdx - 1
                    )
                )
                result.add(
                    MutableInterval(
                        type = SegmentType.QUEUE,
                        startIdx = trailingQueueStartIdx,
                        endIdx = current.endIdx
                    )
                )
            } else {
                result.add(current)
            }
        }

        return result
    }

    private fun findTrailingQueueStartIndex(
        points: List<TrackPoint>,
        idleStartIdx: Int,
        idleEndIdx: Int,
        liftStartPoint: TrackPoint
    ): Int? {
        var earliestInRadiusIdx: Int? = null
        for (idx in idleEndIdx downTo (idleStartIdx + 1)) {
            val dist = GeoMath.haversineDistanceMeters(
                points[idx].latitude,
                points[idx].longitude,
                liftStartPoint.latitude,
                liftStartPoint.longitude
            )
            val spanMs = liftStartPoint.timestampEpochMs - points[idx].timestampEpochMs
            if (dist <= config.queueMaxRadiusFromLiftStartMeters &&
                spanMs <= config.queueMaxDurationMs
            ) {
                earliestInRadiusIdx = idx
            } else {
                break
            }
        }

        val candidateStart = earliestInRadiusIdx ?: return null
        return if (isValidQueueSlice(
                points = points,
                startIdx = candidateStart,
                endIdx = idleEndIdx,
                liftBoardEpochMs = liftStartPoint.timestampEpochMs,
                liftStartPoint = liftStartPoint
            )
        ) {
            candidateStart
        } else {
            null
        }
    }

    private fun isValidQueueSlice(
        points: List<TrackPoint>,
        startIdx: Int,
        endIdx: Int,
        liftBoardEpochMs: Long,
        liftStartPoint: TrackPoint
    ): Boolean {
        if (endIdx <= startIdx) return false
        val durationMs = (liftBoardEpochMs - points[startIdx].timestampEpochMs).coerceAtLeast(0L)
        if (durationMs < config.queueMinDurationMs || durationMs > config.queueMaxDurationMs) {
            return false
        }

        var maxDistToLift = 0.0
        var pathMeters = 0.0
        for (idx in startIdx..endIdx) {
            val pt = points[idx]
            val distToLift = GeoMath.haversineDistanceMeters(
                pt.latitude,
                pt.longitude,
                liftStartPoint.latitude,
                liftStartPoint.longitude
            )
            if (distToLift > config.queueMaxRadiusFromLiftStartMeters) {
                return false
            }
            if (distToLift > maxDistToLift) {
                maxDistToLift = distToLift
            }
            if (idx > startIdx) {
                val prev = points[idx - 1]
                pathMeters += GeoMath.haversineDistanceMeters(
                    prev.latitude,
                    prev.longitude,
                    pt.latitude,
                    pt.longitude
                )
            }
        }

        val sliceSpanSec = ((points[endIdx].timestampEpochMs - points[startIdx].timestampEpochMs)
            .coerceAtLeast(1_000L)) / 1_000.0
        val avgSpeedMps = pathMeters / sliceSpanSec

        val startDistToLift = GeoMath.haversineDistanceMeters(
            points[startIdx].latitude,
            points[startIdx].longitude,
            liftStartPoint.latitude,
            liftStartPoint.longitude
        )
        val endDistToLift = GeoMath.haversineDistanceMeters(
            points[endIdx].latitude,
            points[endIdx].longitude,
            liftStartPoint.latitude,
            liftStartPoint.longitude
        )

        val isCreepingTowardLift = avgSpeedMps in config.queueMinCreepSpeedMps..config.queueMaxCreepSpeedMps &&
            endDistToLift <= startDistToLift + 10.0

        val isInBoardingZone = maxDistToLift <= config.queueBoardingZoneRadiusMeters

        // Section 6.3: Static stays > 15 min without moving forward toward the turnstile remain IDLE (lodge)
        if (durationMs > config.maxStaticBoardingWaitMs) {
            val progressedTowardTurnstile = isCreepingTowardLift &&
                (startDistToLift - endDistToLift) >= 8.0
            return progressedTowardTurnstile
        }

        return isCreepingTowardLift || isInBoardingZone
    }

    private fun coalesceAdjacentIdenticalIntervals(
        intervals: List<MutableInterval>,
        points: List<TrackPoint>
    ): List<MutableInterval> {
        if (intervals.size < 2) return intervals
        val merged = ArrayList<MutableInterval>(intervals.size)
        for (interval in intervals) {
            val last = merged.lastOrNull()
            val gapMs = if (last != null) {
                points[interval.startIdx].timestampEpochMs - points[last.endIdx].timestampEpochMs
            } else {
                Long.MAX_VALUE
            }
            val canMergeAcrossGap = gapMs <= config.maxRecordingGapSplitMs ||
                (last != null &&
                    last.type == SegmentType.LIFT &&
                    isPlausibleLiftDropoutClimb(points[last.endIdx], points[interval.startIdx]))
            if (last != null &&
                last.type == interval.type &&
                last.type != SegmentType.SKIING &&
                canMergeAcrossGap
            ) {
                merged[merged.lastIndex] = last.copy(
                    endIdx = interval.endIdx,
                    pausedIntervals = last.pausedIntervals + interval.pausedIntervals
                )
            } else {
                merged.add(interval)
            }
        }
        return merged
    }

    /**
     * Detects a forgotten recording while driving away by car (`hSpeed > 18 m/s` and
     * `abs(slopeDeg) < 4°` sustained for `> 60 s`) and backtracks to the exact pre-launch timestamp
     * so trimming completely removes the car ride including initial acceleration.
     */
    private fun detectCarDriveSuggestedTrimEnd(points: List<TrackPoint>): Long? {
        if (points.size < 2) return null

        val window = ArrayDeque<TrackPoint>()
        var carStreakStartEpochMs: Long? = null
        var carStreakWindowFirstIdx: Int = -1
        var leftIdx = 0

        for (rightIdx in points.indices) {
            val pt = points[rightIdx]
            window.addLast(pt)
            while (window.size > 2 &&
                pt.timestampEpochMs - window.first().timestampEpochMs > config.slidingWindowMs
            ) {
                window.removeFirst()
                leftIdx += 1
            }

            val metrics = computeWindowMetrics(window) ?: continue
            val isCarWindow = metrics.horizontalSpeedMps > config.carMinHorizSpeedMps &&
                abs(metrics.slopeDeg) < config.carMaxAbsSlopeDeg

            if (isCarWindow) {
                if (carStreakStartEpochMs == null) {
                    carStreakStartEpochMs = metrics.startEpochMs
                    carStreakWindowFirstIdx = leftIdx
                }
                val streakDurationMs = pt.timestampEpochMs - carStreakStartEpochMs
                if (streakDurationMs > config.carMinDurationMs) {
                    val launchPreIndex = backtrackCarLaunchPreIndex(
                        points = points,
                        carWindowStartIndex = carStreakWindowFirstIdx
                    )
                    return points[launchPreIndex].timestampEpochMs
                }
            } else {
                carStreakStartEpochMs = null
                carStreakWindowFirstIdx = -1
            }
        }

        return null
    }

    private fun backtrackCarLaunchPreIndex(
        points: List<TrackPoint>,
        carWindowStartIndex: Int
    ): Int {
        var idx = carWindowStartIndex.coerceIn(0, points.lastIndex)
        while (idx > 0) {
            val pt = points[idx]
            if (pt.speedMps <= config.carLaunchBacktrackMaxSpeedMps) {
                return idx
            }
            idx -= 1
        }
        return 0
    }

    private fun isOrderedByTimestamp(points: List<TrackPoint>): Boolean {
        for (i in 1 until points.size) {
            if (points[i].timestampEpochMs < points[i - 1].timestampEpochMs) {
                return false
            }
        }
        return true
    }

    private fun ActivityState.toSegmentType(): SegmentType = when (this) {
        ActivityState.SKIING -> SegmentType.SKIING
        ActivityState.LIFT -> SegmentType.LIFT
        ActivityState.SKINNING -> SegmentType.SKINNING
        ActivityState.QUEUE -> SegmentType.QUEUE
        ActivityState.IDLE, ActivityState.UNKNOWN -> SegmentType.IDLE
    }

    private fun SegmentType.toActivityState(): ActivityState = when (this) {
        SegmentType.SKIING -> ActivityState.SKIING
        SegmentType.LIFT -> ActivityState.LIFT
        SegmentType.SKINNING -> ActivityState.SKINNING
        SegmentType.QUEUE -> ActivityState.QUEUE
        SegmentType.IDLE -> ActivityState.IDLE
    }
}
