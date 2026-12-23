package com.arflix.tv.ui.screens.search

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType

/**
 * The "Search with AI" row of the Search results: one action card, like the YouTube row. Pressing
 * it asks the user's AI model about the query (see [AiTitleSearch]); being an ordinary row keeps
 * the screen's D-pad handling unchanged on TV.
 */
internal const val AI_SEARCH_ROW_ID = "s_ai"

/** Next to the YouTube action's id; native addon cards are never this low. */
private const val AI_SEARCH_ACTION_ID = Int.MIN_VALUE + 1

internal fun MediaItem.isAiSearchAction(): Boolean = id == AI_SEARCH_ACTION_ID

/**
 * The row for [state], or null when there is none: no AI key, no query, an AI search already
 * shown, and while the regular search is still on its first load.
 */
@Composable
internal fun aiSearchCategory(
    state: SearchUiState,
    available: Boolean,
    hasSearchResults: Boolean
): Category? {
    val query = state.query.trim()
    if (!available || query.isEmpty() || state.isAiSearch) return null
    if (state.isLoading && !hasSearchResults) return null
    val action = MediaItem(
        id = AI_SEARCH_ACTION_ID,
        title = stringResource(R.string.search_ai_button),
        subtitle = stringResource(R.string.search_ai_for, query),
        mediaType = MediaType.MOVIE
    )
    return Category(AI_SEARCH_ROW_ID, stringResource(R.string.search_ai_row_title), listOf(action))
}

/** The artwork of the AI action card; other cards keep their own images. */
@Composable
internal fun aiSearchCardPainter(item: MediaItem): Painter? =
    if (item.isAiSearchAction()) painterResource(R.drawable.ai_search_card) else null
