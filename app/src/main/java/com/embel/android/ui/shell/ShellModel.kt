package com.embel.android.ui.shell

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.embel.android.data.AttachedPicture
import com.embel.android.data.Brand
import com.embel.android.data.BrandCursor
import com.embel.android.data.CreditSummary
import com.embel.android.data.CustomStyleSummary
import com.embel.android.data.EmbelBackend
import com.embel.android.data.Workspace
import com.embel.android.ui.Embel
import com.embel.android.ui.conversation.AiModelChoice
import com.embel.android.ui.conversation.BrandConversationModel
import com.embel.android.ui.library.LibraryModel
import com.embel.android.ui.settings.SettingsCategory
import com.embel.android.ui.styles.StyleStudioModel
import com.embel.android.ui.styles.StylesModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * What the sections and the Menu share: the workspace's brands and its credits, each read once and
 * refreshed together, the section on screen, and the brand that is open.
 */
class ShellModel(application: Application) : AndroidViewModel(application) {
    enum class Tab(val title: String) {
        Home("Home"), Projects("Projects"), Library("Library"), Styles("Styles"), Settings("Settings");

        companion object {
            /** The sections in the phone's tab bar; Settings opens from the Menu there. */
            val phoneTabs = listOf(Home, Projects, Library, Styles)
            /** The sections in the sidebar's list; Settings sits at its foot. */
            val sidebarSections = listOf(Home, Projects, Library, Styles)
        }
    }

    var tab by mutableStateOf(Tab.Home)
    /** The Menu page, on a phone. */
    var menuOpen by mutableStateOf(false)
    /** Settings is asked for: on a phone it opens as its own page, on a wider screen as the sidebar's section. */
    var settingsOpen by mutableStateOf(false)
    /** The Settings category to show: Account, Workspace or Usage. */
    var settingsCategory by mutableStateOf(SettingsCategory.Account)
    /** Plans, open over everything. */
    var plansOpen by mutableStateOf(false)

    /** The AI model that answers in the brand conversation, remembered on this device. */
    val aiModels = AiModelChoice(application.getSharedPreferences("embel-ai-model", Context.MODE_PRIVATE))

    /** The Styles page's styles, kept while the person moves between sections. */
    val styles = StylesModel()
    /** Create a custom style, open over everything, if it is. */
    var studio: StyleStudioModel? by mutableStateOf(null)
        private set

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

    /** After a workspace switch: everything shown belongs to the new workspace. */
    fun reloadWorkspace() {
        reload()
        viewModelScope.launch { library.reload(backend?.webApi) }
        viewModelScope.launch { styles.reload() }
    }

    /** Opens Settings at a category, from anywhere. */
    fun openSettings(category: SettingsCategory = SettingsCategory.Account) {
        settingsCategory = category
        settingsOpen = true
    }

    /** Opens Plans, from the credits or from Settings, as on the website. */
    fun openPlans() {
        plansOpen = true
    }

    /** Opens Create a custom style for a new style. */
    fun createStyle() {
        styles.saved = false
        studio = StyleStudioModel.creating(backend?.webApi, viewModelScope)
    }

    /** Opens a style in Create a custom style, to edit it. */
    fun openStyle(style: CustomStyleSummary) {
        styles.saved = false
        studio = StyleStudioModel.opening(style, backend?.webApi, viewModelScope)
    }

    /** Closes Create a custom style; the Styles page reads its styles again. */
    fun closeStudio(saved: Boolean) {
        studio = null
        styles.saved = saved
        viewModelScope.launch { styles.reload() }
    }

    /** Opens a brand from anywhere. */
    fun open(brand: Brand) {
        menuOpen = false
        settingsOpen = false
        tab = Tab.Projects
        if (conversation?.projectIdOrNull == brand.id) return
        conversation?.stop()
        conversation = BrandConversationModel.existing(brand.id, brand.name, backend?.webApi, aiModels, viewModelScope)
    }

    /** Saves a new brand from Home's prompt and opens its conversation, which starts competitor research. */
    fun start(prompt: String, attachments: List<AttachedPicture>) {
        conversation?.stop()
        conversation = BrandConversationModel.started(prompt, attachments, backend?.webApi, aiModels, viewModelScope)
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
        settingsOpen = false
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

    /** Shows a name saved with Rename at once, everywhere the brand is listed. */
    fun renamed(id: String, name: String, revision: Int) {
        val index = brands.indexOfFirst { it.id == id }
        if (index < 0) return
        brands[index] = brands[index].copy(name = name, revision = maxOf(brands[index].revision, revision))
    }

    /** Takes a brand that moved to Deleted projects off the list. */
    fun removed(id: String) {
        brands.removeAll { it.id == id }
    }
}
