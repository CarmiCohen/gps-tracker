package com.jd.core.shared

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The old code's history tags stay out of the comments, and its copy stays out of the repo (ISSUE-DEC27.16-O352 (22), (25)).
 */
class LegacyCommentTagTest {

    private val modules = listOf("app-monitor", "app-sensor", "core-network", "core-shared", "core-ui")
    private val comment = Regex("""^\s*(//|/\*|\*)""")
    private val legacyTag = Regex("""Revol\d|\bHardened\b|Ultimate Production|\bv9\.3|\(Point \d+|\bi\d+:""")

    @Test
    fun noLegacyTagInAComment() {
        val hits = modules.flatMap { module ->
            File("../$module/src").walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
                file.readLines(Charsets.UTF_8).mapIndexedNotNull { i, line ->
                    if (comment.containsMatchIn(line) && legacyTag.containsMatchIn(line)) "${file.path}:${i + 1}" else null
                }
            }.toList()
        }
        assertEquals(emptyList<String>(), hits)
    }

    @Test
    fun theOldSkeletonIsGone() {
        assertFalse(File("../DOCS/project_skeleton").exists())
    }
}
