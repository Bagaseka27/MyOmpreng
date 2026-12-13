package com.example.myomprengmobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min

data class DetectionResult(
    val classIndex: Int,
    val label: String,
    val confidence: Float,
    val boundingBox: RectF
)

class ObjectDetector(
    context: Context,
    modelAssetName: String = "model.tflite",
    labelAssetName: String = "labels.txt",
    private val confThreshold: Float = 0.40f,
    private val iouThreshold: Float = 0.50f
) {
    private val interpreter: Interpreter
    private val labels: List<String>
    private var inputWidth = 640
    private var inputHeight = 640
    private var isNCHW = false
    private var inputDataTypeName = "FLOAT32"
    private var outputDataTypeName = "FLOAT32"

    init {
        try {
            val fd = context.assets.openFd(modelAssetName)
            val buffer = FileInputStream(fd.fileDescriptor).channel
                .map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            interpreter = Interpreter(buffer)
            Log.i("MyOmprengTFL", "Model berhasil dimuat")
        } catch (error: Exception) {
            Log.e("MyOmprengTFL", "Gagal memuat model", error)
            throw error
        }

        labels = context.assets.open(labelAssetName)
            .bufferedReader()
            .readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val inShape = interpreter.getInputTensor(0).shape()
        inputDataTypeName = interpreter.getInputTensor(0).dataType().name
        outputDataTypeName = interpreter.getOutputTensor(0).dataType().name
        if (inShape.size == 4) {
            if (inShape[1] == 3) {
                isNCHW = true
                inputHeight = inShape[2]
                inputWidth = inShape[3]
            } else {
                isNCHW = false
                inputHeight = inShape[1]
                inputWidth = inShape[2]
            }
        }
        val outShape = interpreter.getOutputTensor(0).shape()
        Log.i(
            "MyOmprengTFL",
            "Input=${inShape.toList()} InputType=$inputDataTypeName " +
                    "Output=${outShape.toList()} OutputType=$outputDataTypeName Labels=${labels.size}"
        )
    }

    fun detect(bitmap: Bitmap): List<DetectionResult> {
        val resized = Bitmap.createScaledBitmap(bitmap, inputWidth, inputHeight, true)
        val pixels = IntArray(inputWidth * inputHeight)
        resized.getPixels(pixels, 0, inputWidth, 0, 0, inputWidth, inputHeight)
        val inputBuffer = siapkanInputBuffer(pixels)

        val outShape = interpreter.getOutputTensor(0).shape()
        val dim1 = outShape[1]
        val dim2 = outShape[2]
        val floatOutput: Array<Array<FloatArray>>?
        val float16Output: ByteBuffer?

        if (outputDataTypeName == "FLOAT16") {
            floatOutput = null
            val elementCount = outShape.fold(1) { total, dim -> total * dim }
            float16Output = ByteBuffer.allocateDirect(elementCount * 2)
                .order(ByteOrder.nativeOrder())
            interpreter.run(inputBuffer, float16Output)
            float16Output.rewind()
        } else {
            float16Output = null
            floatOutput = Array(1) { Array(dim1) { FloatArray(dim2) } }
            interpreter.run(inputBuffer, floatOutput)
        }

        val candidates = mutableListOf<DetectionResult>()
        val channelsFirst = dim1 < dim2
        val numBoxes = if (channelsFirst) dim2 else dim1
        val numChannels = if (channelsFirst) dim1 else dim2
        val numClasses = min(labels.size, numChannels - 4)

        for (i in 0 until numBoxes) {
            var bestClass = -1
            var bestScore = 0f
            for (c in 0 until numClasses) {
                val score = bacaNilaiOutput(
                    floatOutput,
                    float16Output,
                    channelsFirst,
                    4 + c,
                    i
                )
                if (score > bestScore) {
                    bestScore = score
                    bestClass = c
                }
            }

            if (bestClass >= 0 && bestScore >= confThreshold) {
                var cx = bacaNilaiOutput(floatOutput, float16Output, channelsFirst, 0, i)
                var cy = bacaNilaiOutput(floatOutput, float16Output, channelsFirst, 1, i)
                var w = bacaNilaiOutput(floatOutput, float16Output, channelsFirst, 2, i)
                var h = bacaNilaiOutput(floatOutput, float16Output, channelsFirst, 3, i)

                if (cx > 1.5f || cy > 1.5f || w > 1.5f || h > 1.5f) {
                    cx /= inputWidth.toFloat()
                    cy /= inputHeight.toFloat()
                    w /= inputWidth.toFloat()
                    h /= inputHeight.toFloat()
                }

                val left = max(0f, cx - w / 2f)
                val top = max(0f, cy - h / 2f)
                val right = min(1f, cx + w / 2f)
                val bottom = min(1f, cy + h / 2f)

                if (right > left && bottom > top) {
                    candidates.add(
                        DetectionResult(
                            classIndex = bestClass,
                            label = labels[bestClass],
                            confidence = bestScore,
                            boundingBox = RectF(left, top, right, bottom)
                        )
                    )
                }
            }
        }

        return applyNMS(candidates)
    }

    private fun siapkanInputBuffer(pixels: IntArray): ByteBuffer {
        val elementCount = inputWidth * inputHeight * 3
        val bytesPerElement = if (inputDataTypeName == "FLOAT16") 2 else 4
        val inputBuffer = ByteBuffer.allocateDirect(elementCount * bytesPerElement)
            .order(ByteOrder.nativeOrder())

        if (inputDataTypeName == "FLOAT16") {
            if (isNCHW) {
                for (p in pixels) inputBuffer.putShort(floatKeFloat16(((p shr 16) and 0xFF) / 255f))
                for (p in pixels) inputBuffer.putShort(floatKeFloat16(((p shr 8) and 0xFF) / 255f))
                for (p in pixels) inputBuffer.putShort(floatKeFloat16((p and 0xFF) / 255f))
            } else {
                for (p in pixels) {
                    inputBuffer.putShort(floatKeFloat16(((p shr 16) and 0xFF) / 255f))
                    inputBuffer.putShort(floatKeFloat16(((p shr 8) and 0xFF) / 255f))
                    inputBuffer.putShort(floatKeFloat16((p and 0xFF) / 255f))
                }
            }
        } else {
            if (isNCHW) {
                for (p in pixels) inputBuffer.putFloat(((p shr 16) and 0xFF) / 255f)
                for (p in pixels) inputBuffer.putFloat(((p shr 8) and 0xFF) / 255f)
                for (p in pixels) inputBuffer.putFloat((p and 0xFF) / 255f)
            } else {
                for (p in pixels) {
                    inputBuffer.putFloat(((p shr 16) and 0xFF) / 255f)
                    inputBuffer.putFloat(((p shr 8) and 0xFF) / 255f)
                    inputBuffer.putFloat((p and 0xFF) / 255f)
                }
            }
        }
        inputBuffer.rewind()
        return inputBuffer
    }

    private fun bacaNilaiOutput(
        floatOutput: Array<Array<FloatArray>>?,
        float16Output: ByteBuffer?,
        channelsFirst: Boolean,
        channel: Int,
        index: Int
    ): Float {
        return if (float16Output != null) {
            val position = if (channelsFirst) {
                val numBoxes = interpreter.getOutputTensor(0).shape()[2]
                (channel * numBoxes + index) * 2
            } else {
                (index * interpreter.getOutputTensor(0).shape()[2] + channel) * 2
            }
            val bits = float16Output.getShort(position).toInt() and 0xFFFF
            float16KeFloat(bits)
        } else {
            if (channelsFirst) {
                floatOutput!![0][channel][index]
            } else {
                floatOutput!![0][index][channel]
            }
        }
    }

    private fun floatKeFloat16(value: Float): Short {
        val bits = java.lang.Float.floatToRawIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        var exponent = ((bits ushr 23) and 0xFF) - 127 + 15
        var mantissa = bits and 0x7FFFFF

        if (exponent >= 31) {
            return (sign or 0x7C00).toShort()
        }
        if (exponent <= 0) {
            if (exponent < -10) return sign.toShort()
            mantissa = (mantissa or 0x800000) ushr (1 - exponent)
            return (sign or ((mantissa + 0xFFF + ((mantissa ushr 13) and 1)) ushr 13)).toShort()
        }
        var half = mantissa + 0xFFF + ((mantissa ushr 13) and 1)
        if (half and 0x800000 != 0) {
            half = 0
            exponent++
        }
        if (exponent >= 31) return (sign or 0x7C00).toShort()
        return (sign or (exponent shl 10) or (half ushr 13)).toShort()
    }

    private fun float16KeFloat(bits: Int): Float {
        val sign = (bits and 0x8000) shl 16
        val exponent = (bits ushr 10) and 0x1F
        val mantissa = bits and 0x3FF
        var resultBits: Int

        if (exponent == 0) {
            if (mantissa == 0) {
                resultBits = sign
            } else {
                var m = mantissa
                var e = -14
                while ((m and 0x400) == 0) {
                    m = m shl 1
                    e--
                }
                m = m and 0x3FF
                resultBits = sign or ((e + 127) shl 23) or (m shl 13)
            }
        } else if (exponent == 31) {
            resultBits = sign or 0x7F800000 or (mantissa shl 13)
        } else {
            resultBits = sign or ((exponent - 15 + 127) shl 23) or (mantissa shl 13)
        }
        return java.lang.Float.intBitsToFloat(resultBits)
    }

    private fun applyNMS(detections: List<DetectionResult>): List<DetectionResult> {
        val sorted = detections.sortedByDescending { it.confidence }.toMutableList()
        val selected = mutableListOf<DetectionResult>()

        while (sorted.isNotEmpty()) {
            val current = sorted.removeAt(0)
            selected.add(current)
            val iterator = sorted.iterator()
            while (iterator.hasNext()) {
                val next = iterator.next()
                if (calculateIoU(current.boundingBox, next.boundingBox) > iouThreshold) {
                    iterator.remove()
                }
            }
        }
        return selected
    }

    private fun calculateIoU(a: RectF, b: RectF): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)

        val interArea = max(0f, interRight - interLeft) * max(0f, interBottom - interTop)
        val areaA = (a.right - a.left) * (a.bottom - a.top)
        val areaB = (b.right - b.left) * (b.bottom - b.top)
        val unionArea = areaA + areaB - interArea
        return if (unionArea <= 0f) 0f else interArea / unionArea
    }

    fun drawDetections(
        source: Bitmap,
        detections: List<DetectionResult>,
        calculator: NutritionCalculator
    ): Bitmap {
        val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(mutable)
        val scale = max(mutable.width, mutable.height) / 800f

        val boxPaint = Paint().apply {
            color = Color.parseColor("#16A34A")
            style = Paint.Style.STROKE
            strokeWidth = max(4f, 4.5f * scale)
            isAntiAlias = true
        }

        val bgPaint = Paint().apply {
            color = Color.parseColor("#D916A34A")
            style = Paint.Style.FILL
        }

        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = max(24f, 26f * scale)
            isFakeBoldText = true
            isAntiAlias = true
        }

        for (det in detections) {
            val rect = RectF(
                det.boundingBox.left * mutable.width,
                det.boundingBox.top * mutable.height,
                det.boundingBox.right * mutable.width,
                det.boundingBox.bottom * mutable.height
            )
            canvas.drawRect(rect, boxPaint)

            val kategori = calculator.getInfoItem(det.label)?.kategori ?: "Item"
            val confText = "${(det.confidence * 100).toInt()}%"
            val caption = "$kategori • ${det.label} ($confText)"
            val textWidth = textPaint.measureText(caption)
            val textHeight = textPaint.textSize + 14f
            val labelTop = max(0f, rect.top - textHeight)

            canvas.drawRect(
                rect.left,
                labelTop,
                min(mutable.width.toFloat(), rect.left + textWidth + 16f),
                labelTop + textHeight,
                bgPaint
            )
            canvas.drawText(caption, rect.left + 8f, labelTop + textPaint.textSize, textPaint)
        }

        return mutable
    }

    fun close() {
        interpreter.close()
    }
}