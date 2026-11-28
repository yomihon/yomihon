package eu.kanade.tachiyomi.ui.reader.viewer

import mihon.domain.ocr.model.OcrBoundingBox
import mihon.domain.ocr.model.OcrPageResult
import okio.BufferedSource
import tachiyomi.core.common.util.system.ImageUtil

internal enum class ReaderSpread {
    Original,
    Left,
    Right,
    LeftAboveRight,
    RightAboveLeft,
    Clockwise,
    Counterclockwise,
    ;

    fun render(source: BufferedSource): BufferedSource = when (this) {
        Original -> source
        Left -> ImageUtil.splitInHalf(source, ImageUtil.Side.LEFT)
        Right -> ImageUtil.splitInHalf(source, ImageUtil.Side.RIGHT)
        LeftAboveRight -> ImageUtil.splitAndMerge(source, ImageUtil.Side.LEFT)
        RightAboveLeft -> ImageUtil.splitAndMerge(source, ImageUtil.Side.RIGHT)
        Clockwise -> ImageUtil.rotateImage(source, 90f)
        Counterclockwise -> ImageUtil.rotateImage(source, -90f)
    }

    fun mapOcr(page: OcrPageResult): OcrPageResult {
        if (this == Original) return page
        if (this == Clockwise || this == Counterclockwise) {
            return page.copy(
                imageWidth = page.imageHeight,
                imageHeight = page.imageWidth,
                regions = page.regions.map { region ->
                    val box = region.boundingBox
                    region.copy(
                        boundingBox = if (this == Clockwise) {
                            OcrBoundingBox(1 - box.bottom, box.left, 1 - box.top, box.right)
                        } else {
                            OcrBoundingBox(box.top, 1 - box.right, box.bottom, 1 - box.left)
                        },
                    )
                },
            )
        }

        // ImageUtil uses integer division and omits the middle column of odd-width spreads.
        val half = page.imageWidth / 2
        val stacked = this == LeftAboveRight || this == RightAboveLeft
        val leftFirst = this == Left || this == LeftAboveRight
        val parts = if (stacked) 2 else 1
        return page.copy(
            imageWidth = half,
            imageHeight = page.imageHeight * parts,
            regions = buildList {
                repeat(parts) { part ->
                    val left = if ((part == 0) == leftFirst) 0 else page.imageWidth - half
                    for (region in page.regions) {
                        val box = region.boundingBox
                        val x1 = (box.left * page.imageWidth - left).coerceIn(0f, half.toFloat())
                        val x2 = (box.right * page.imageWidth - left).coerceIn(0f, half.toFloat())
                        if (x2 > x1) {
                            add(
                                region.copy(
                                    boundingBox = OcrBoundingBox(
                                        x1 / half,
                                        (part + box.top) / parts,
                                        x2 / half,
                                        (part + box.bottom) / parts,
                                    ),
                                ),
                            )
                        }
                    }
                }
            },
        )
    }
}
