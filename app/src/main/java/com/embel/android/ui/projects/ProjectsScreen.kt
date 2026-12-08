package com.embel.android.ui.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.embel.android.data.Brand
import com.embel.android.ui.components.ButtonVariant
import com.embel.android.ui.components.EmbelButton
import com.embel.android.ui.components.EmbelEmptyState
import com.embel.android.ui.components.PageLoading
import com.embel.android.ui.components.PageTitle
import com.embel.android.ui.components.SearchField
import com.embel.android.ui.components.card
import com.embel.android.ui.shell.BrandsModel
import com.embel.android.ui.shell.ShellModel
import com.embel.android.ui.theme.Palette
import com.embel.android.ui.theme.Space
import com.embel.android.ui.theme.Type
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Projects: the brands of the person's current workspace, newest first, with one wide New brand
 * button at the bottom. One column on a phone, as many as fit on a wider screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(shell: ShellModel, menuButton: @Composable () -> Unit, showsNewBrand: Boolean) {
    val model = shell.brands
    var search by remember { mutableStateOf("") }
    val query = search.trim()
    // Search looks through the names already on screen.
    val shown = if (query.isEmpty()) model.brands.toList() else model.brands.filter {
        it.name.contains(query, ignoreCase = true) || it.idea?.contains(query, ignoreCase = true) == true
    }

    Column(Modifier.fillMaxSize().background(Palette.bgCanvas)) {
        Box(Modifier.padding(horizontal = Space.s1)) { menuButton() }
        PageTitle("Projects", Modifier.padding(horizontal = Space.s4))
        when {
            model.status == BrandsModel.Status.Loading -> PageLoading("Loading your projects")
            model.status == BrandsModel.Status.Failed -> EmbelEmptyState(
                Icons.Outlined.ReportProblem,
                "Your projects didn’t load",
                "Check your connection and try again.",
            ) { EmbelButton("Try again", onClick = shell::reload, variant = ButtonVariant.Secondary, fill = false) }
            model.brands.isEmpty() -> EmbelEmptyState(
                Icons.Outlined.AutoAwesome,
                "No projects yet",
                "Each brand you start is saved here. Describe your idea on Home to begin.",
            ) { EmbelButton("New brand", onClick = shell::newBrand, fill = false) }
            else -> {
                SearchField(search, { search = it }, "Search projects", Modifier.padding(horizontal = Space.s4, vertical = Space.s2))
                var refreshing by remember { mutableStateOf(false) }
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = { shell.reload() },
                    modifier = Modifier.weight(1f),
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(300.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = Space.s4, end = Space.s4, top = Space.s2, bottom = Space.s4),
                        horizontalArrangement = Arrangement.spacedBy(Space.s4),
                        verticalArrangement = Arrangement.spacedBy(Space.s2),
                    ) {
                        items(shown, key = { it.id }) { brand -> BrandCard(brand) { shell.open(brand) } }
                        if (shown.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text("No projects match “$search”.", style = Type.small, color = Palette.textMuted, modifier = Modifier.padding(top = Space.s6))
                            }
                        }
                        if (model.hasMore && query.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                EmbelButton(
                                    if (model.loadMoreFailed) "Couldn’t load more. Try again" else "Show more projects",
                                    onClick = shell::loadMore,
                                    variant = ButtonVariant.Secondary,
                                    busy = model.loadingMore,
                                )
                            }
                        }
                    }
                }
                if (showsNewBrand) {
                    EmbelButton(
                        "New brand",
                        onClick = shell::newBrand,
                        icon = Icons.Outlined.Add,
                        modifier = Modifier.padding(horizontal = Space.s4, vertical = Space.s3),
                    )
                }
            }
        }
    }
}

@Composable
private fun BrandCard(brand: Brand, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .card()
            .clickable(onClick = onClick)
            .padding(Space.s4)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
            Text(brand.name, style = Type.titleSmall, color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            brand.idea?.let { Text(it, style = Type.small, color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            brand.createdAt?.let { created ->
                val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(created.atZone(ZoneId.systemDefault()))
                Text("Created $date", style = Type.small, color = Palette.textMuted)
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Palette.textMuted, modifier = Modifier.size(20.dp))
    }
}
