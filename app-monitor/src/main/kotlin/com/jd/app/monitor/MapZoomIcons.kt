package com.jd.app.monitor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The map's zoom buttons as a magnifier with a plus or a minus (ISSUE-DEC22.6-O262), Material's zoom_in and
 * zoom_out shapes; drawn here, since the extended icon set is not a dependency.
 */
object MapZoomIcons {
    private const val LENS =
        "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16" +
            "c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5z" +
            "M9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z"
    private const val PLUS = "M12,10h-2v2H9v-2H7V9h2V7h1v2h2v1z"
    private const val MINUS = "M7,9h5v1H7z"

    val ZoomIn: ImageVector by lazy { icon("ZoomIn", PLUS) }
    val ZoomOut: ImageVector by lazy { icon("ZoomOut", MINUS) }

    private fun icon(name: String, mark: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(LENS), fill = SolidColor(Color.Black))
            .addPath(addPathNodes(mark), fill = SolidColor(Color.Black))
            .build()
}
