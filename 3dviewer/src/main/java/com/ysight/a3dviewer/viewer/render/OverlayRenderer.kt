package com.ysight.a3dviewer.viewer.render

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * オーバーレイ描画を共通化するヘルパー。
 */
object OverlayRenderer {

    fun draw(
        vertices: FloatArray,
        vertexCount: Int,
        mode: Int,
        overlayVboId: Int,
        programId: Int,
        mvpLocation: Int,
        mvpMatrix: FloatArray,
        strideBytes: Int,
        blend: Boolean = false,
        lineWidth: Float? = null,
    ) {
        if (vertexCount <= 0) return

        val buffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buffer.put(vertices)
        buffer.position(0)

        if (blend) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)
        bindAttributes(strideBytes)

        GLES30.glUseProgram(programId)
        GLES30.glUniformMatrix4fv(mvpLocation, 1, false, mvpMatrix, 0)
        lineWidth?.let { GLES30.glLineWidth(it) }
        GLES30.glDrawArrays(mode, 0, vertexCount)

        if (blend) {
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    private fun bindAttributes(strideBytes: Int) {
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, strideBytes, 0)

        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, strideBytes, 3 * 4)

        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, strideBytes, 4 * 4)
    }
}
