package dev.coldlecture.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import dev.coldlecture.data.DeckSource
import dev.coldlecture.data.LectureDeck
import dev.coldlecture.data.Repositories
import dev.coldlecture.data.SAMPLE_DECK_RESOURCE
import dev.coldlecture.data.SettingsRepository
import dev.coldlecture.data.nowMillis
import dev.coldlecture.platform.DeckFiles
import dev.coldlecture.platform.PdfDocumentHandle
import dev.coldlecture.resources.Res
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

/** File already stored on disk; waiting for title/course before it becomes a deck. */
data class PendingDeckImport(
    val id: String,
    val suggestedTitle: String,
    val pageCount: Int,
)

/** Active deck, current page, rendered page cache and per-page text used by local search. */
class LectureController(
    private val repos: Repositories,
    private val deckFiles: DeckFiles,
    private val focus: FocusSession,
    private val scope: CoroutineScope,
) {
    var activeDeck by mutableStateOf<LectureDeck?>(null)
        private set
    var document by mutableStateOf<PdfDocumentHandle?>(null)
        private set
    var page by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    var pendingImport by mutableStateOf<PendingDeckImport?>(null)
        private set

    val pageCount: Int get() = document?.pageCount ?: activeDeck?.pageCount ?: 0

    /** Extracted text per page of the active deck (filled in the background after opening). */
    val pageTexts = mutableStateMapOf<Int, String>()

    // Keyed by document instance too, so a render still finishing for a previous deck can never be
    // mistaken for a page of the current one.
    private data class RenderKey(val document: PdfDocumentHandle, val pageIndex: Int, val widthPx: Int)

    private val renderCache = LinkedHashMap<RenderKey, ImageBitmap>()

    /** Renders that are running or queued; a second request for the same page joins instead of re-rendering. */
    private val inFlight = HashMap<RenderKey, Deferred<ImageBitmap?>>()

    /** +1 after stepping forward, -1 after stepping back; decides which neighbour is rendered ahead first. */
    private var lastStep = 1
    private var textJob: Job? = null

    fun openDeck(deck: LectureDeck, startPage: Int? = null) {
        if (deck.id == activeDeck?.id && document != null) {
            if (startPage != null) goTo(startPage)
            return
        }
        scope.launch {
            loading = true
            error = null
            document?.close()
            document = null
            renderCache.clear()
            inFlight.clear()
            pageTexts.clear()
            textJob?.cancel()
            activeDeck = deck
            try {
                val handle = if (deck.source == DeckSource.BUNDLED) {
                    deckFiles.openBytes(Res.readBytes(SAMPLE_DECK_RESOURCE))
                } else {
                    deckFiles.openStored(deck.id)
                }
                document = handle
                page = (startPage ?: deck.lastPage).coerceIn(0, (handle.pageCount - 1).coerceAtLeast(0))
                if (startPage != null) repos.decks.setLastPage(deck.id, page)
                if (handle.pageCount != deck.pageCount) repos.decks.setPageCount(deck.id, handle.pageCount)
                repos.settings.put(SettingsRepository.ACTIVE_DECK, deck.id)
                textJob = scope.launch { extractTexts(handle) }
            } catch (t: Throwable) {
                error = "Could not open \"${deck.title}\": ${t.message ?: t::class.simpleName}"
            } finally {
                loading = false
            }
        }
    }

    fun goTo(target: Int) {
        val count = pageCount
        if (count == 0) return
        val clamped = target.coerceIn(0, count - 1)
        if (clamped == page) return
        lastStep = if (clamped > page) 1 else -1
        page = clamped
        activeDeck?.let { deck -> scope.launch { repos.decks.setLastPage(deck.id, clamped) } }
    }

    fun next() = goTo(page + 1)
    fun previous() = goTo(page - 1)

    /**
     * Rendered bitmap for [pageIndex] at [widthPx]. The render runs in the controller's scope, so if the
     * caller is cancelled (the user already stepped on) the render still finishes and lands in the cache
     * instead of being thrown away. Returns null if the render failed or the deck changed meanwhile.
     */
    suspend fun render(pageIndex: Int, widthPx: Int): ImageBitmap? {
        val doc = document ?: return null
        return renderAsync(doc, pageIndex, widthPx)?.await()
    }

    /**
     * Renders the pages either side of [pageIndex] ahead of time, the one in the current stepping
     * direction first. Fire-and-forget: not tied to the caller, so stepping on doesn't cancel it.
     */
    fun prefetchAround(pageIndex: Int, widthPx: Int) {
        val doc = document ?: return
        renderAsync(doc, pageIndex + lastStep, widthPx)
        renderAsync(doc, pageIndex - lastStep, widthPx)
    }

    private fun renderAsync(doc: PdfDocumentHandle, pageIndex: Int, widthPx: Int): Deferred<ImageBitmap?>? {
        if (pageIndex !in 0 until doc.pageCount) return null
        val key = RenderKey(doc, pageIndex, widthPx)
        renderCache[key]?.let { return CompletableDeferred(it) }
        inFlight[key]?.let { return it }
        val deferred = scope.async {
            try {
                val bitmap = doc.renderPage(pageIndex, widthPx)
                if (document === doc) {
                    renderCache[key] = bitmap
                    while (renderCache.size > RENDER_CACHE_SIZE) renderCache.remove(renderCache.keys.first())
                }
                bitmap
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                // Must not throw out of async: a failed child would cancel the whole controller scope.
                null
            } finally {
                inFlight.remove(key)
            }
        }
        // If the scope runs the body immediately and it failed before suspending, `finally` already ran;
        // don't leave a finished (null) result parked in inFlight.
        if (!deferred.isCompleted) inFlight[key] = deferred
        return deferred
    }

    fun importDeck() {
        if (importing || pendingImport != null) return
        scope.launch {
            importing = true
            error = null
            focus.suppressPresence = true
            try {
                val id = "deck-" + nowMillis().toString(36) + "-" + Random.nextInt(0, 1 shl 20).toString(36)
                val imported = deckFiles.pickAndStore(id) ?: return@launch
                pendingImport = PendingDeckImport(
                    id = id,
                    suggestedTitle = imported.fileName.removeSuffix(".pdf").removeSuffix(".PDF"),
                    pageCount = imported.pageCount,
                )
            } catch (t: Throwable) {
                error = "Import failed: ${t.message ?: t::class.simpleName}"
            } finally {
                focus.suppressPresence = false
                importing = false
            }
        }
    }

    fun confirmImport(title: String, courseCode: String, courseTitle: String) {
        val pending = pendingImport ?: return
        scope.launch {
            val deck = LectureDeck(
                id = pending.id,
                title = title.trim().ifEmpty { pending.suggestedTitle },
                courseCode = courseCode.trim().ifEmpty { "COURSE" },
                courseTitle = courseTitle.trim().ifEmpty { "Imported lecture" },
                source = DeckSource.IMPORTED,
                pageCount = pending.pageCount,
                createdAt = nowMillis(),
            )
            repos.decks.add(deck)
            pendingImport = null
            openDeck(deck)
        }
    }

    fun cancelImport() {
        val pending = pendingImport ?: return
        pendingImport = null
        scope.launch {
            runCatching { deckFiles.deleteStored(pending.id) }
        }
    }

    fun updateDeckDetails(deck: LectureDeck, title: String, courseCode: String, courseTitle: String) {
        scope.launch {
            val updated = repos.decks.updateDetails(deck, title, courseCode, courseTitle)
            if (activeDeck?.id == updated.id) activeDeck = updated
        }
    }

    fun removeDeck(deck: LectureDeck, remaining: List<LectureDeck>) {
        scope.launch {
            val wasActive = activeDeck?.id == deck.id
            if (wasActive) {
                textJob?.cancel()
                document?.close()
                document = null
                renderCache.clear()
                inFlight.clear()
                pageTexts.clear()
                activeDeck = null
                page = 0
                error = null
            }
            runCatching { deckFiles.deleteStored(deck.id) }
            repos.decks.delete(deck.id)
            if (wasActive) {
                val next = remaining.firstOrNull { it.id != deck.id }
                if (next != null) openDeck(next) else repos.settings.put(SettingsRepository.ACTIVE_DECK, "")
            }
        }
    }

    private suspend fun extractTexts(handle: PdfDocumentHandle) {
        for (i in 0 until handle.pageCount) {
            if (document !== handle) return
            pageTexts[i] = runCatching { handle.pageText(i) }.getOrDefault("")
        }
    }

    private companion object {
        const val RENDER_CACHE_SIZE = 8
    }
}
