package com.jd.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * The pages opened over an app's main screen, the last one shown (ISSUE-DEC23.16-O271): Back closes only the top page,
 * so it returns one level up (a Setup sub-page to Setup, a page reached by a header icon to the page before) and only
 * the last one to the main screen. Opening a page already in the stack goes back to it, so the header icons never
 * build a loop.
 */
class PageStack<T : Enum<T>>(initial: List<T> = emptyList()) {
    var pages: List<T> by mutableStateOf(initial)
        private set

    /** The page shown; null: the main screen. */
    val top: T? get() = pages.lastOrNull()

    operator fun contains(page: T): Boolean = page in pages

    fun open(page: T) {
        pages = pages.opened(page)
    }

    /** Closes the top page. */
    fun back() {
        pages = pages.dropLast(1)
    }

    /** Back to the main screen. */
    fun clear() {
        pages = emptyList()
    }
}

/** [this] with [page] on top: an earlier [page] and the pages over it are closed. */
fun <T> List<T>.opened(page: T): List<T> = takeWhile { it != page } + page

/** A [PageStack] kept over a rotation and a process restart, by its pages' names. */
@Composable
inline fun <reified T : Enum<T>> rememberPageStack(): PageStack<T> = rememberSaveable(
    saver = listSaver(save = { stack -> stack.pages.map { it.name } }, restore = { names -> PageStack(names.map { enumValueOf<T>(it) }) })
) { PageStack() }
