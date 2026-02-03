package com.ysight.a3dviewer.loader

internal fun ByteArray.indexOfSequence(sequence: ByteArray): Int {
    if (sequence.isEmpty() || sequence.size > size) return -1
    outer@ for (i in indices) {
        if (i + sequence.size > size) break
        for (j in sequence.indices) {
            if (this[i + j] != sequence[j]) continue@outer
        }
        return i
    }
    return -1
}
