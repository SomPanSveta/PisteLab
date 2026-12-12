package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.abs

/**
 * Pure-Kotlin high-speed polyline and time-series decimation engine for 8-hour ski days
 * (`28,800+` 1 Hz points):
 *
 * 1. [simplifyPolylineEnu] — Iterative stack-based **Ramer-Douglas-Peucker (RDP)** simplification
 *    in local WGS-84 East-North-Up (ENU) meters (`epsilon = 1.5 m`), preserving start, finish, and
 *    explicit segment/peak breakpoints with zero recursion stack-overflow risk.
 * 2. [downsampleForChart] / [downsampleTrackForChart] — **Largest-Triangle-Three-Buckets (LTTB)**
 *    downsampling (`targetCount = 320`) with deterministic pinning of exact global maximum speed
 *    and highest/lowest altitude extrema for instant 60/120 FPS chart rendering and scrubbing.
 *
 * Zero `android.*` dependencies.
 */
object TrackDecimator {

    /**
     * Simplifies [points] in local WGS-84 ENU horizontal meters using an iterative stack-based
     * Ramer-Douglas-Peucker (RDP) algorithm with perpendicular tolerance [epsilonMeters].
     *
     * Always preserves index `0`, `points.lastIndex`, and any valid index in [preserveIndices].
     */
    fun simplifyPolylineEnu(
        points: List<TrackPoint>,
        epsilonMeters: Double = 1.5,
        preserveIndices: Set<Int> = emptySet()
    ): List<TrackPoint> {
        val n = points.size
        if (n <= 2 || epsilonMeters <= 0.0) return points

        val east = DoubleArray(n)
        val north = DoubleArray(n)
        val first = points[0]
        val hasPrecomputedEnu = first.smoothedEastMeters != null && first.smoothedNorthMeters != null &&
            points[n - 1].smoothedEastMeters != null && points[n - 1].smoothedNorthMeters != null

        if (hasPrecomputedEnu) {
            var originFallback: GeoMath.EnuOrigin? = null
            for (i in 0 until n) {
                val p = points[i]
                val se = p.smoothedEastMeters
                val sn = p.smoothedNorthMeters
                if (se != null && sn != null) {
                    east[i] = se
                    north[i] = sn
                } else {
                    val orig = originFallback ?: GeoMath.EnuOrigin(
                        first.latitude,
                        first.longitude,
                        first.fusedAltitudeMeters
                    ).also { originFallback = it }
                    val proj = orig.project(p.latitude, p.longitude)
                    east[i] = proj.eastMeters
                    north[i] = proj.northMeters
                }
            }
        } else {
            val origin = GeoMath.EnuOrigin(
                lat0Deg = first.latitude,
                lon0Deg = first.longitude,
                alt0Meters = first.fusedAltitudeMeters
            )
            for (i in 0 until n) {
                val p = points[i]
                val proj = origin.project(p.latitude, p.longitude)
                east[i] = proj.eastMeters
                north[i] = proj.northMeters
            }
        }

        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true

        // Build ordered mandatory anchor indices (0, any preserved breakpoints, n - 1)
        val anchors = if (preserveIndices.isEmpty()) {
            intArrayOf(0, n - 1)
        } else {
            val anchorSet = ArrayList<Int>(preserveIndices.size + 2)
            anchorSet.add(0)
            for (idx in preserveIndices) {
                if (idx in 1 until (n - 1)) {
                    keep[idx] = true
                    anchorSet.add(idx)
                }
            }
            anchorSet.add(n - 1)
            anchorSet.sort()
            val dedup = IntArray(anchorSet.size)
            var count = 0
            var prev = -1
            for (v in anchorSet) {
                if (v != prev) {
                    dedup[count++] = v
                    prev = v
                }
            }
            if (count == dedup.size) dedup else dedup.copyOf(count)
        }

        val epsSq = epsilonMeters * epsilonMeters
        // Explicit primitive stack storing (lo, hi) index pairs: capacity grows dynamically if needed
        var stack = IntArray(128)
        var sp = 0

        for (a in 0 until (anchors.size - 1)) {
            val segStart = anchors[a]
            val segEnd = anchors[a + 1]
            if (segEnd - segStart <= 1) continue

            if (sp + 2 > stack.size) stack = stack.copyOf(stack.size * 2)
            stack[sp++] = segStart
            stack[sp++] = segEnd

            while (sp >= 2) {
                val hi = stack[--sp]
                val lo = stack[--sp]
                if (hi - lo <= 1) continue

                val x1 = east[lo]
                val y1 = north[lo]
                val dx = east[hi] - x1
                val dy = north[hi] - y1
                val lenSq = dx * dx + dy * dy

                var maxDistSq = -1.0
                var maxIdx = -1

                if (lenSq <= 1e-9) {
                    for (k in (lo + 1) until hi) {
                        val px = east[k] - x1
                        val py = north[k] - y1
                        val dSq = px * px + py * py
                        if (dSq > maxDistSq) {
                            maxDistSq = dSq
                            maxIdx = k
                        }
                    }
                } else {
                    val invLenSq = 1.0 / lenSq
                    for (k in (lo + 1) until hi) {
                        val px = east[k] - x1
                        val py = north[k] - y1
                        // Projection onto segment [lo..hi] clamped to [0, 1] so folded turnbacks aren't missed
                        val t = ((px * dx + py * dy) * invLenSq).coerceIn(0.0, 1.0)
                        val projX = px - t * dx
                        val projY = py - t * dy
                        val dSq = projX * projX + projY * projY
                        if (dSq > maxDistSq) {
                            maxDistSq = dSq
                            maxIdx = k
                        }
                    }
                }

                if (maxIdx != -1 && maxDistSq > epsSq) {
                    keep[maxIdx] = true
                    if (sp + 4 > stack.size) stack = stack.copyOf(stack.size * 2)
                    if (maxIdx - lo > 1) {
                        stack[sp++] = lo
                        stack[sp++] = maxIdx
                    }
                    if (hi - maxIdx > 1) {
                        stack[sp++] = maxIdx
                        stack[sp++] = hi
                    }
                }
            }
        }

        var keptCount = 0
        for (flag in keep) {
            if (flag) keptCount++
        }
        val simplified = ArrayList<TrackPoint>(keptCount)
        for (i in 0 until n) {
            if (keep[i]) {
                simplified.add(points[i])
            }
        }
        return simplified
    }

    /**
     * Convenience wrapper applying LTTB ([downsampleForChart]) directly to [TrackPoint] telemetry,
     * preserving exact maximum `speedMps` and maximum/minimum `fusedAltitudeMeters`.
     */
    fun downsampleTrackForChart(
        points: List<TrackPoint>,
        targetCount: Int = 320
    ): List<TrackPoint> = downsampleForChart(
        items = points,
        targetCount = targetCount,
        xSelector = { it.timestampEpochMs.toDouble() },
        yPrimarySelector = { it.speedMps.toDouble() },
        ySecondarySelector = { it.fusedAltitudeMeters }
    )

    /**
     * Downsamples [items] to at most [targetCount] points using **Largest-Triangle-Three-Buckets
     * (LTTB)** while deterministically pinning global extrema of [yPrimarySelector] (e.g. exact
     * max speed) and optional [ySecondarySelector] (e.g. highest peak & lowest valley altitude).
     */
    fun <T> downsampleForChart(
        items: List<T>,
        targetCount: Int = 320,
        xSelector: (T) -> Double,
        yPrimarySelector: (T) -> Double,
        ySecondarySelector: ((T) -> Double)? = null
    ): List<T> {
        val n = items.size
        val safeTarget = targetCount.coerceAtLeast(3)
        if (n <= safeTarget) return items

        val xs = DoubleArray(n)
        val ys = DoubleArray(n)
        var maxPrimaryVal = Double.NEGATIVE_INFINITY
        var maxPrimaryIdx = 0
        var minPrimaryVal = Double.POSITIVE_INFINITY
        var minPrimaryIdx = 0

        var maxSecondaryVal = Double.NEGATIVE_INFINITY
        var maxSecondaryIdx = -1
        var minSecondaryVal = Double.POSITIVE_INFINITY
        var minSecondaryIdx = -1

        for (i in 0 until n) {
            val item = items[i]
            val x = xSelector(item)
            val y = yPrimarySelector(item)
            xs[i] = x
            ys[i] = y
            if (y > maxPrimaryVal) {
                maxPrimaryVal = y
                maxPrimaryIdx = i
            }
            if (y < minPrimaryVal) {
                minPrimaryVal = y
                minPrimaryIdx = i
            }
            if (ySecondarySelector != null) {
                val y2 = ySecondarySelector(item)
                if (y2 > maxSecondaryVal) {
                    maxSecondaryVal = y2
                    maxSecondaryIdx = i
                }
                if (y2 < minSecondaryVal) {
                    minSecondaryVal = y2
                    minSecondaryIdx = i
                }
            }
        }

        // Standard LTTB bucket partitioning across interior indices [1 .. n - 2]
        val bucketCount = safeTarget - 2
        val every = (n - 2).toDouble() / bucketCount.toDouble()
        val chosenIndices = IntArray(safeTarget)
        chosenIndices[0] = 0
        chosenIndices[safeTarget - 1] = n - 1

        var prevSelectedIdx = 0
        for (b in 0 until bucketCount) {
            val rangeStart = (kotlin.math.floor(b * every).toInt() + 1).coerceIn(1, n - 2)
            val rangeEndExclusive = (kotlin.math.floor((b + 1) * every).toInt() + 1)
                .coerceIn(rangeStart + 1, n - 1)

            // Look-ahead centroid of next bucket
            val nextStart = (kotlin.math.floor((b + 1) * every).toInt() + 1).coerceIn(1, n - 1)
            val nextEndExclusive = if (b + 1 < bucketCount) {
                (kotlin.math.floor((b + 2) * every).toInt() + 1).coerceIn(nextStart + 1, n)
            } else {
                n
            }
            var avgNextX = 0.0
            var avgNextY = 0.0
            val nextLen = (nextEndExclusive - nextStart).coerceAtLeast(1)
            for (k in nextStart until nextEndExclusive) {
                avgNextX += xs[k]
                avgNextY += ys[k]
            }
            avgNextX /= nextLen.toDouble()
            avgNextY /= nextLen.toDouble()

            val pointAX = xs[prevSelectedIdx]
            val pointAY = ys[prevSelectedIdx]
            val dxANext = pointAX - avgNextX
            val dyNextA = avgNextY - pointAY

            var bestArea2 = -1.0
            var bestIdx = rangeStart
            for (k in rangeStart until rangeEndExclusive) {
                val area2 = abs(dxANext * (ys[k] - pointAY) - (pointAX - xs[k]) * dyNextA)
                if (area2 > bestArea2) {
                    bestArea2 = area2
                    bestIdx = k
                }
            }
            chosenIndices[b + 1] = bestIdx
            prevSelectedIdx = bestIdx
        }

        // Pin exact global primary/secondary extrema into their respective interior buckets
        val mustPin = intArrayOf(maxPrimaryIdx, maxSecondaryIdx, minSecondaryIdx, minPrimaryIdx)
        val pinnedBuckets = BooleanArray(safeTarget)
        pinnedBuckets[0] = true
        pinnedBuckets[safeTarget - 1] = true

        for (extIdx in mustPin) {
            if (extIdx <= 0 || extIdx >= n - 1) continue
            if (containsIndex(chosenIndices, extIdx)) continue
            val naturalSlot = (((extIdx - 1).toDouble() / every).toInt() + 1)
                .coerceIn(1, safeTarget - 2)
            val targetSlot = findNearestUnpinnedSlot(pinnedBuckets, naturalSlot)
            if (targetSlot in 1..(safeTarget - 2)) {
                chosenIndices[targetSlot] = extIdx
                pinnedBuckets[targetSlot] = true
            }
        }

        chosenIndices.sort()
        val out = ArrayList<T>(safeTarget)
        var lastAdded = -1
        for (idx in chosenIndices) {
            if (idx != lastAdded) {
                out.add(items[idx])
                lastAdded = idx
            }
        }
        return out
    }

    private fun containsIndex(arr: IntArray, target: Int): Boolean {
        for (v in arr) {
            if (v == target) return true
        }
        return false
    }

    private fun findNearestUnpinnedSlot(pinned: BooleanArray, preferred: Int): Int {
        if (!pinned[preferred]) return preferred
        val maxOffset = pinned.size
        for (offset in 1..maxOffset) {
            val left = preferred - offset
            if (left >= 1 && !pinned[left]) return left
            val right = preferred + offset
            if (right <= pinned.size - 2 && !pinned[right]) return right
        }
        return -1
    }
}
