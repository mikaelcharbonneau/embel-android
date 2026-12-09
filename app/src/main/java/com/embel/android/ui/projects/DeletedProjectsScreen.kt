package com.embel.android.ui.projects

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.embel.android.data.Brand
import com.embel.android.data.BrandCursor
import com.embel.android.data.DeletedProject
import com.embel.android.data.DeletionState
import com.embel.android.data.EmbelWebApi
import com.embel.android.data.Wording
import com.embel.android.ui.Embel
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelEmptyState
import com.embel.android.ui.components.IconAction
import com.embel.android.ui.components.PageLoading
import com.embel.android.ui.components.PageTitle
import com.embel.android.ui.components.SearchField
import com.embel.android.ui.components.card
import com.embel.android.ui.shell.ShellModel
import com.embel.android.ui.theme.EmbelShapes
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The brands in Deleted projects, newest first (the web app's `/brands?state=deleted`). */
class DeletedProjectsModel {
    enum class Status { Loading, Loaded, Failed }

    var status by mutableStateOf(Status.Loading)
        private set
    val projects = mutableStateListOf<DeletedProject>()
    var loadingMore by mutableStateOf(false)
        private set
    var loadMoreFailed by mutableStateOf(false)
        private set
    private var next: BrandCursor? by mutableStateOf(null)
    private var generation = 0

    val hasMore: Boolean get() = next != null

    /** Brands whose AI work is still being stopped; their status is read again until it settles. */
    val settling: List<DeletedProject>
        get() = projects.filter { it.state == DeletionState.Stopping || it.state == DeletionState.AwaitingResolution }

    suspend fun reload(api: EmbelWebApi?) {
        if (api == null) {
            status = Status.Loaded
            return
        }
        generation += 1
        val mine = generation
        if (projects.isEmpty()) status = Status.Loading
        try {
            val page = api.deletedProjects(after = null)
            if (mine != generation) return
            projects.clear()
            projects.addAll(page.projects)
            next = page.next
            loadMoreFailed = false
            status = Status.Loaded
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (mine == generation && projects.isEmpty()) status = Status.Failed
        }
    }

    suspend fun loadMore(api: EmbelWebApi?) {
        val cursor = next ?: return
        if (api == null || loadingMore) return
        val mine = generation
        loadingMore = true
        loadMoreFailed = false
        try {
            val page = api.deletedProjects(after = cursor)
            if (mine != generation) return
            val known = projects.map { it.id }.toSet()
            projects.addAll(page.projects.filter { it.id !in known })
            next = page.next
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (mine == generation) loadMoreFailed = true
        } finally {
            loadingMore = false
        }
    }

    /** Reads the status of brands whose work is still being stopped. Only observes: it never cancels, restarts or retries anything. */
    suspend fun refreshSettling(api: EmbelWebApi?) {
        api ?: return
        for (project in settling) {
            val saved = runCatching { api.projectLifecycle(project.id) }.getOrNull() ?: continue
            val index = projects.indexOfFirst { it.id == project.id }
            if (index < 0 || saved.lifecycleVersion < projects[index].lifecycleVersion) continue
            if (saved.deletionState == DeletionState.Active) {
                // Restored elsewhere meanwhile.
                projects.removeAt(index)
                continue
            }
            projects[index] = projects[index].copy(
                revision = saved.currentRevision,
                lifecycleVersion = saved.lifecycleVersion,
                state = saved.deletionState,
            )
        }
    }

    fun removed(id: String) {
        projects.removeAll { it.id == id }
    }
}

/**
 * Deleted projects: each brand with Restore. Restoring brings it back to Projects as it was; it
 * never restarts AI work that was stopped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeletedProjectsScreen(shell: ShellModel, onBack: () -> Unit) {
    val api = Embel.backend?.webApi
    val scope = rememberCoroutineScope()
    val model = remember { DeletedProjectsModel() }
    val lifecycle = remember { ProjectLifecycleModel(scope) }
    var search by remember { mutableStateOf("") }
    var refreshing by remember { mutableStateOf(false) }
    val query = search.trim()
    val shown = if (query.isEmpty()) model.projects.toList() else model.projects.filter { it.name.contains(query, ignoreCase = true) }

    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { model.reload(api) }
    val settlingIds = model.settling.map { it.id }
    LaunchedEffect(settlingIds) {
        // Every 5 seconds while work is being stopped, as the website checks.
        while (model.settling.isNotEmpty()) {
            delay(5_000)
            model.refreshSettling(api)
        }
    }

    fun restore(project: DeletedProject) {
        lifecycle.change(project.id, project.name, project.lifecycleVersion, delete = false, api = api) { saved ->
            model.removed(project.id)
            val brand = Brand(
                id = project.id,
                name = project.name,
                idea = null,
                createdAt = project.createdAt,
                cursor = project.cursor,
                revision = saved.currentRevision,
                lifecycleVersion = saved.lifecycleVersion,
            )
            lifecycle.notice = ProjectLifecycleModel.Notice(project.name, deleted = false, brand = brand)
            // Projects shows it again.
            shell.reload()
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.bgCanvas)) {
        Box(Modifier.padding(horizontal = Space.s1)) {
            IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back to Projects", onClick = onBack)
        }
        PageTitle("Deleted projects", Modifier.padding(horizontal = Space.s4))
        when {
            model.status == DeletedProjectsModel.Status.Loading -> PageLoading("Loading your deleted projects")
            model.status == DeletedProjectsModel.Status.Failed -> EmbelEmptyState(
                Icons.Outlined.ReportProblem,
                "Your deleted projects couldn’t be loaded",
                "Your work is saved. Check your connection, then try again.",
            ) {
                EmbelButton("Try again", onClick = { scope.launch { model.reload(api) } }, variant = ButtonVariant.Secondary, fill = false)
            }
            model.projects.isEmpty() && lifecycle.notice == null -> EmbelEmptyState(
                Icons.Outlined.DeleteOutline,
                "No deleted projects",
                "Projects you delete are kept here, and you can restore them.",
            )
            else -> {
                SearchField(search, { search = it }, "Search deleted projects", Modifier.padding(horizontal = Space.s4, vertical = Space.s2))
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = {
                        scope.launch {
                            refreshing = true
                            model.reload(api)
                            refreshing = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(300.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = Space.s4, end = Space.s4, top = Space.s2, bottom = Space.s4),
                        horizontalArrangement = Arrangement.spacedBy(Space.s4),
                        verticalArrangement = Arrangement.spacedBy(Space.s2),
                    ) {
                        lifecycle.notice?.let { notice ->
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                ProjectNoticeBar(
                                    "“${Wording.shortened(notice.name)}” restored.",
                                    "Open project",
                                    onAction = {
                                        lifecycle.notice = null
                                        notice.brand?.let(shell::open)
                                    },
                                    onClose = { lifecycle.notice = null },
                                )
                            }
                        }
                        items(shown, key = { it.id }) { project ->
                            DeletedProjectCard(
                                project,
                                restoring = lifecycle.workingId == project.id,
                                checking = lifecycle.checking,
                                enabled = lifecycle.workingId == null,
                            ) { restore(project) }
                        }
                        if (shown.isEmpty() && query.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text("No deleted projects match “$search”.", style = Type.small, color = Palette.textMuted, modifier = Modifier.padding(top = Space.s6))
                            }
                        }
                        if (model.hasMore) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                                    if (query.isNotEmpty()) {
                                        Text("Search covers the projects shown. Load more to include older projects.", style = Type.small, color = Palette.textMuted)
                                    }
                                    EmbelButton(
                                        if (model.loadMoreFailed) "Couldn’t load more. Try again" else "Show more projects",
                                        onClick = { scope.launch { model.loadMore(api) } },
                                        variant = ButtonVariant.Secondary,
                                        busy = model.loadingMore,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    ProjectFailureDialog(lifecycle) {
        scope.launch { model.reload(api) }
        shell.reload()
    }
}

@Composable
private fun DeletedProjectCard(
    project: DeletedProject,
    restoring: Boolean,
    checking: Boolean,
    enabled: Boolean,
    onRestore: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().card().padding(Space.s4),
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
            Text(project.name, style = Type.titleSmall, color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Deleted",
                    style = Type.caption,
                    color = Palette.textMuted,
                    modifier = Modifier.background(Palette.bgSunken, EmbelShapes.control).padding(horizontal = Space.s2, vertical = 2.dp),
                )
                if (project.state == DeletionState.Stopping) {
                    Text("Cancellation requested", style = Type.small, color = Palette.textMuted)
                }
            }
            project.createdAt?.let { created ->
                val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(created.atZone(ZoneId.systemDefault()))
                Text("Created $date", style = Type.small, color = Palette.textMuted)
            }
        }
        EmbelButton(
            when {
                restoring && checking -> "Checking status…"
                restoring -> "Restoring…"
                else -> "Restore"
            },
            onClick = onRestore,
            variant = ButtonVariant.Secondary,
            enabled = enabled || restoring,
            busy = restoring,
            icon = Icons.AutoMirrored.Outlined.Undo,
        )
    }
}
