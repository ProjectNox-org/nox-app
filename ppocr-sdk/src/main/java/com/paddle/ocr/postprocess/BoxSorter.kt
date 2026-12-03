// Copyright (c) 2026 PaddlePaddle Authors. All Rights Reserved.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.paddle.ocr.postprocess

import com.paddle.ocr.model.OCRBox

object BoxSorter {
    private const val ROW_THRESHOLD_Y = 10f
    private const val VERTICAL_ASPECT_RATIO = 1.45f
    private const val VERTICAL_BAND_OVERLAP_MIN = 0.35f

    private data class BoxMetrics(
        val box: OCRBox,
        val minX: Float,
        val maxX: Float,
        val minY: Float,
        val maxY: Float,
    ) {
        val width: Float get() = (maxX - minX).coerceAtLeast(1f)
        val height: Float get() = (maxY - minY).coerceAtLeast(1f)
        val isVertical: Boolean get() = height > width * VERTICAL_ASPECT_RATIO
    }

    private fun OCRBox.toMetrics(): BoxMetrics {
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (pt in points) {
            if (pt.x < minX) minX = pt.x
            if (pt.x > maxX) maxX = pt.x
            if (pt.y < minY) minY = pt.y
            if (pt.y > maxY) maxY = pt.y
        }
        return BoxMetrics(this, minX, maxX, minY, maxY)
    }

    private fun sharesVerticalBand(a: BoxMetrics, b: BoxMetrics): Boolean {
        val overlap = minOf(a.maxY, b.maxY) - maxOf(a.minY, b.minY)
        val shorter = minOf(a.height, b.height)
        return overlap > shorter * VERTICAL_BAND_OVERLAP_MIN ||
            kotlin.math.abs(a.minY - b.minY) < ROW_THRESHOLD_Y
    }

    fun sortInReadingOrder(boxes: List<OCRBox>): List<OCRBox> {
        if (boxes.size <= 1) return boxes

        val list = boxes.map { it.toMetrics() }.toMutableList()
        list.sortWith(compareBy({ it.minY }, { it.minX }))

        for (i in 0 until list.size - 1) {
            var j = i
            while (j >= 0) {
                val next = list[j + 1]
                val curr = list[j]
                val shouldSwap = if (next.isVertical && curr.isVertical) {
                    // Vertical CJK columns inside the same vertical band read right-to-left.
                    sharesVerticalBand(curr, next) && next.maxX > curr.maxX
                } else {
                    // Horizontal lines inside the same row band read left-to-right.
                    kotlin.math.abs(next.minY - curr.minY) < ROW_THRESHOLD_Y &&
                        next.minX < curr.minX
                }
                if (shouldSwap) {
                    list[j] = next
                    list[j + 1] = curr
                    j--
                } else {
                    break
                }
            }
        }
        return list.map { it.box }
    }
}
