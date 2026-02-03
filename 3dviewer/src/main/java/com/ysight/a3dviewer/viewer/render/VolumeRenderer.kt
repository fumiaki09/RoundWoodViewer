package com.ysight.a3dviewer.viewer.render

import android.opengl.GLES30
import com.ysight.a3dviewer.api.ColorMode

object VolumeRenderer {

    fun drawVolumeSurface(
        vertices: FloatArray,
        vertexCount: Int,
        overlayVboId: Int,
        programId: Int,
        mvpLocation: Int,
        mvpMatrix: FloatArray,
        strideBytes: Int,
    ) {
        OverlayRenderer.draw(
            vertices = vertices,
            vertexCount = vertexCount,
            mode = GLES30.GL_TRIANGLES,
            overlayVboId = overlayVboId,
            programId = programId,
            mvpLocation = mvpLocation,
            mvpMatrix = mvpMatrix,
            strideBytes = strideBytes,
            blend = true,
        )
    }

    fun drawGroundPlane(
        vertices: FloatArray,
        vertexCount: Int,
        overlayVboId: Int,
        programId: Int,
        mvpLocation: Int,
        mvpMatrix: FloatArray,
        strideBytes: Int,
    ) {
        OverlayRenderer.draw(
            vertices = vertices,
            vertexCount = vertexCount,
            mode = GLES30.GL_TRIANGLES,
            overlayVboId = overlayVboId,
            programId = programId,
            mvpLocation = mvpLocation,
            mvpMatrix = mvpMatrix,
            strideBytes = strideBytes,
            blend = true,
        )
    }

    fun drawGroundOutline(
        vertices: FloatArray,
        vertexCount: Int,
        overlayVboId: Int,
        programId: Int,
        mvpLocation: Int,
        mvpMatrix: FloatArray,
        strideBytes: Int,
    ) {
        OverlayRenderer.draw(
            vertices = vertices,
            vertexCount = vertexCount,
            mode = GLES30.GL_LINE_LOOP,
            overlayVboId = overlayVboId,
            programId = programId,
            mvpLocation = mvpLocation,
            mvpMatrix = mvpMatrix,
            strideBytes = strideBytes,
            blend = false,
            lineWidth = 3f,
        )
    }

    fun drawExtractedRegion(
        vertices: FloatArray,
        vertexCount: Int,
        overlayVboId: Int,
        programId: Int,
        mvpLocation: Int,
        pointSizeLocation: Int,
        colorModeLocation: Int,
        intensityRangeLocation: Int,
        heightRangeLocation: Int,
        mvpMatrix: FloatArray,
        colorMode: ColorMode,
        intensityMin: Float,
        intensityMax: Float,
        heightMin: Float,
        heightMax: Float,
        strideBytes: Int,
    ) {
        if (vertexCount <= 0) return
        val buffer = java.nio.ByteBuffer.allocateDirect(vertices.size * 4)
            .order(java.nio.ByteOrder.nativeOrder())
            .asFloatBuffer()
        buffer.put(vertices)
        buffer.position(0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)
        bindOverlayAttributes(strideBytes)

        GLES30.glUseProgram(programId)
        GLES30.glUniformMatrix4fv(mvpLocation, 1, false, mvpMatrix, 0)
        GLES30.glUniform1i(colorModeLocation, colorMode.ordinal)
        GLES30.glUniform2f(intensityRangeLocation, intensityMin, intensityMax)
        GLES30.glUniform2f(heightRangeLocation, heightMin, heightMax)
        GLES30.glUniform1f(pointSizeLocation, 6f)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, vertexCount)

        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun bindOverlayAttributes(strideBytes: Int) {
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, strideBytes, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, strideBytes, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, strideBytes, 4 * 4)
    }
}
