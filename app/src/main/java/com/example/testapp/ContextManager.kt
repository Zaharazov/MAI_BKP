package ru.mai.zahar.ble

import kotlin.math.*

class ContextManager {
    val threshold = 0.34f
    val mWindow = ArrayDeque<Float>()
    val aWindow = ArrayDeque<Float>()
    val mValues = 15
    val aValues = 10

    var insideTransport = false
    var transportStartThreshold = 0
    var transportEndThreshold = 0

    fun processMetrics(mSum: Float, mCount: Int, aSum: Float, aCount: Int, BLEMode: String): ProcessResult {
        val mRMS = if (mCount > 0) sqrt(mSum / mCount) else 0f
        val aRMS = if (aCount > 0) sqrt(aSum / aCount) else 0f

        mWindow.add(mRMS); if (mWindow.size > mValues) mWindow.removeFirst()
        aWindow.add(aRMS); if (aWindow.size > aValues) aWindow.removeFirst()

        val mAvg5s = if (mWindow.isNotEmpty()) mWindow.takeLast(5).average().toFloat() else 0f
        val aAvg5s = if (aWindow.isNotEmpty()) aWindow.takeLast(5).average().toFloat() else 0f

        if (mRMS > 0.72f) {
            transportStartThreshold = (transportStartThreshold + 1).coerceAtMost(6)
            if (transportStartThreshold >= 6) insideTransport = true
        } else {
            transportStartThreshold = 0
        }

        if (insideTransport) {
            if (aRMS > 1.9f && mRMS < 0.62f) {
                transportEndThreshold++
                if (transportEndThreshold >= 25) {
                    insideTransport = false; transportEndThreshold = 0
                }
            } else {
                transportEndThreshold = 0
            }
        }

        val resultBLEMode = if (insideTransport) {
            if (mAvg5s < threshold) "FAST_MESH"
            else "ENERGY_SAVE"
        } else {
            if (aAvg5s > 2.1f) "BALANCED" else "ENERGY_SAVE"
        }

        return ProcessResult(
            mRMS = mRMS,
            aRMS = aRMS,
            mAvg5s = mAvg5s,
            aAvg5s = aAvg5s,
            resultBLEMode = resultBLEMode,
            insideTransport = insideTransport
        )
    }
}

data class ProcessResult(
    val mRMS: Float,
    val aRMS: Float,
    val mAvg5s: Float,
    val aAvg5s: Float,
    val resultBLEMode: String,
    val insideTransport: Boolean
)