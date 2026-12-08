package com.embel.android.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.embel.android.data.AttachedPicture
import com.embel.android.data.Brand
import com.embel.android.data.BrandCursor
import com.embel.android.data.CreditSummary
import com.embel.android.data.EmbelBackend
import com.embel.android.data.Workspace
import com.embel.android.ui.Embel
import com.embel.android.ui.conversation.BrandConversationModel
import com.embel.android.ui.library.LibraryModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * What the sections and the Menu share: the workspace's brands and its credits, each read once and
 * refreshed together, the section on screen, and the brand that is open.
 */
class ShellModel : ViewModel() {
    enum class Tab(val title: String) { Home("Home"), Projects("Projects"), Library("Library") }

    var tab by mutableStateOf(Tab.Home)
    /** The Menu page, on a phone. */
    var menuOpen by mutableStateOf(false)

    /** The brand open on screen, if any: started from Home or opened from a list. */
    var conversation: BrandConversationModel? by mutableStateOf(null)
        private set

    /** Counts New brand requests, so Home can put its prompt in focus again. */
    var newBrandRequests by mutableIntStateOf(0)
        private set

    val brands = BrandsModel()
    /** The Library section's files, kept while the person moves between sections. */
    val library = LibraryModel()
    var credits: CreditSummary? by mutableStateOf(null)
        private set

    private val backend: EmbelBackend? get() = Embel.backend

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            brands.reload(backend)
            val workspace = brands.workspace ?: return@launch
            credits = backend?.creditSummary(workspace)
        }
    }

    /** Opens a brand from anywhere. */
    fun open(brand: Brand) {
        menuOpen = false
        tab = Tab.Projects
        if (conversation?.projectIdOrNull == brand.id) return
        conversation?.stop()
        conversation = BrandConversationModel.existing(brand.id, brand.name, backend?.webApi, viewModelScope)
    }

    /** Saves a new brand from Home's prompt and opens its conversation, which starts competitor research. */
    fun start(prompt: String, attachments: List<AttachedPicture>) {
        conversation?.stop()
        conversation = BrandConversationModel.started(prompt, attachments, backend?.webApi, viewModelScope)
    }

    /** Leaves the open brand; the lists are read again, so they know about a brand started here. */
    fun closeBrand() {
        conversation?.stop()
        conversation = null
        reload()
    }

    /** Goes to Home, where a brand starts. */
    fun newBrand() {
        menuOpen = false
        if (conversation != null) closeBrand()
        tab = Tab.Home
        newBrandRequests += 1
    }

    fun loadMore() {
        viewModelScope.launch { brands.loadMore(backend) }
    }

    override fun onCleared() {
        conversation?.stop()
    }
}

/** The signed-in person's brands in their current workspace. */
class BrandsModel {
    enum class Status { Loading, Loaded, Failed }

    var status by mutableStateOf(Status.Loading)
        private set
    var workspace: Workspace? by mutableStateOf(null)
        private set
    val brands = mutableStateListOf<Brand>()
    var loadingMore by mutableStateOf(false)
        private set
    var loadMoreFailed by mutableStateOf(false)
        private set
    private var next: BrandCursor? by mutableStateOf(null)
    private var generation = 0

    val hasMore: Boolean get() = next != null

    /** Reads the first page again. The list on screen is kept until the new one arrives. */
    suspend fun reload(backend: EmbelBackend?) {
        backend ?: return
        generation += 1
        val mine = generation
        if (brands.isEmpty()) status = Status.Loading
        try {
            val workspace = backend.currentWorkspace()
            val page = backend.brands(workspace, after = null)
            if (mine != generation) return
            this.workspace = workspace
            brands.clear()
            brands.addAll(page.brands)
            next = page.next
            loadMoreFailed = false
            status = Status.Loaded
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (mine == generation && brands.isEmpty()) status = Status.Failed
        }
    }

    suspend fun loadMore(backend: EmbelBackend?) {
        val workspace = workspace ?: return
        val cursor = next ?: return
        if (backend == null || loadingMore) return
        val mine = generation
        loadingMore = true
        loadMoreFailed = false
        try {
            val page = backend.brands(workspace, after = cursor)
            if (mine != generation) return
            val known = brands.map { it.id }.toSet()
            brands.addAll(page.brands.filter { it.id !in known })
            next = page.next
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (mine == generation) loadMoreFailed = true
        } finally {
            loadingMore = false
        }
    }
}
