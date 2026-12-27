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
 * The AI row of the Search results: one action card, like the YouTube row. Pressing it opens the
 * assistant with the query, or without an assistant asks the user's own AI model for titles (see
 * [AiTitleSearch]). Being an ordinary row keeps the screen's D-pad handling unchanged on TV.
 */
internal const val AI_SEARCH_ROW_ID = "s_ai"

/** Next to the YouTube action's id; native addon cards are never this low. */
private const val AI_SEARCH_ACTION_ID = Int.MIN_VALUE + 1
private const val AI_TONIGHT_ACTION_ID = Int.MIN_VALUE + 2
private const val AI_OPEN_ACTION_ID = Int.MIN_VALUE + 3

internal fun MediaItem.isAiSearchAction(): Boolean = id in AI_SEARCH_ACTION_ID..AI_OPEN_ACTION_ID

/** What this card asks the assistant; null opens it without a question. */
internal fun MediaItem.assistantQuestion(query: String): String? = when (id) {
    AI_SEARCH_ACTION_ID -> query.trim()
    AI_TONIGHT_ACTION_ID -> title
    else -> null
}

/**
 * The row for [state], or null when there is none: no AI to ask, no query, an AI search already
 * shown, and while the regular search is still on its first load. [assistant] says that the
 * assistant answers instead of the user's own key.
 */
@Composable
internal fun aiSearchCategory(
    state: SearchUiState,
    available: Boolean,
    assistant: Boolean,
    hasSearchResults: Boolean
): Category? {
    val query = state.query.trim()
    if (!(available || assistant) || query.isEmpty() || state.isAiSearch) return null
    if (state.isLoading && !hasSearchResults) return null
    val action = MediaItem(
        id = AI_SEARCH_ACTION_ID,
        title = stringResource(if (assistant) R.string.search_ai_assistant else R.string.search_ai_button),
        subtitle = stringResource(R.string.search_ai_for, query),
        mediaType = MediaType.MOVIE
    )
    return Category(AI_SEARCH_ROW_ID, stringResource(R.string.search_ai_row_title), listOf(action))
}

/** Ways into the assistant while nothing is typed yet, second among the browse rows. */
@Composable
internal fun withAssistantRow(browse: List<Category>, assistant: Boolean): List<Category> {
    if (!assistant || browse.isEmpty()) return browse
    val row = Category(
        AI_SEARCH_ROW_ID,
        stringResource(R.string.assistant_title),
        listOf(
            MediaItem(
                id = AI_TONIGHT_ACTION_ID,
                title = stringResource(R.string.assistant_example_1),
                subtitle = stringResource(R.string.search_ai_tonight_desc),
                mediaType = MediaType.MOVIE
            ),
            MediaItem(
                id = AI_OPEN_ACTION_ID,
                title = stringResource(R.string.search_ai_assistant),
                subtitle = stringResource(R.string.search_ai_assistant_desc),
                mediaType = MediaType.MOVIE
            ),
        )
    )
    return browse.take(1) + row + browse.drop(1)
}

/** The artwork of the AI action card; other cards keep their own images. */
@Composable
internal fun aiSearchCardPainter(item: MediaItem): Painter? =
    if (item.isAiSearchAction()) painterResource(R.drawable.ai_search_card) else null
