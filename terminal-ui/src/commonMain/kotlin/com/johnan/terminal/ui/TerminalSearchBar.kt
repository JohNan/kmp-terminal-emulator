package com.johnan.terminal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.johnan.terminal.core.SearchOptions
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.core.TerminalMatch
import com.johnan.terminal.core.validateSearchRegex

/**
 * Steps the active search match index forward or backward with wrap-around, returning `-1` when [matchCount] <= 0.
 */
fun stepSearchMatchIndex(
    currentIndex: Int,
    matchCount: Int,
    forward: Boolean,
): Int {
    if (matchCount <= 0) return -1
    return if (forward) {
        if (currentIndex < 0 || currentIndex >= matchCount) 0 else (currentIndex + 1) % matchCount
    } else {
        if (currentIndex < 0 || currentIndex >= matchCount) {
            matchCount - 1
        } else {
            (currentIndex - 1 + matchCount) % matchCount
        }
    }
}

/**
 * Executes a terminal search query with regex validation and updates [SearchState] consistently.
 */
fun executeSearchState(
    current: SearchState,
    query: String,
    options: SearchOptions,
    search: (String, SearchOptions) -> List<TerminalMatch>,
): SearchState {
    if (query.isEmpty()) {
        return current.copy(
            query = query,
            options = options,
            matches = emptyList(),
            currentMatchIndex = -1,
            regexError = null,
        )
    }
    if (options.useRegex) {
        val err = validateSearchRegex(query)
        if (err != null) {
            return current.copy(
                query = query,
                options = options,
                matches = emptyList(),
                currentMatchIndex = -1,
                regexError = err,
            )
        }
    }
    val matches = search(query, options)
    return current.copy(
        query = query,
        options = options,
        matches = matches,
        currentMatchIndex = if (matches.isEmpty()) -1 else 0,
        regexError = null,
    )
}

/**
 * Floating find-in-terminal search bar supporting case-sensitive, regex, and whole-word toggles.
 */
@Composable
fun TerminalSearchBar(
    searchState: SearchState,
    onQueryChange: (String) -> Unit,
    onOptionsChange: (SearchOptions) -> Unit,
    onNextMatch: () -> Unit,
    onPreviousMatch: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    colorScheme: TerminalColorScheme = LocalTerminalUiConfig.current.colorScheme,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val isDarkScheme = colorScheme.background.luminance() < 0.5f
    val containerColor = if (isDarkScheme) Color(0xFF1F242B) else Color(0xFFF6F8FA)
    val contentColor = if (isDarkScheme) Color(0xFFE6EDF3) else Color(0xFF1F2328)
    val mutedColor = contentColor.copy(alpha = 0.6f)
    val inputBackground = if (isDarkScheme) Color(0xFF12151A) else Color.White
    val errorColor = Color(0xFFEF5350)
    val normalBorderColor = if (isDarkScheme) Color(0xFF3A414D) else Color(0xFFD0D7DE)
    val outerBorderColor = if (searchState.regexError != null) errorColor else normalBorderColor
    val inputBorderColor = if (searchState.regexError != null) errorColor else normalBorderColor
    val accentColor = if (isDarkScheme) Color(0xFF58A6FF) else Color(0xFF0969DA)

    val inputTextStyle = TextStyle(
        color = contentColor,
        fontSize = 13.sp,
    )

    val matchCountText =
        if (searchState.matches.isEmpty() || searchState.currentMatchIndex < 0) {
            "0/0"
        } else {
            "${searchState.currentMatchIndex + 1}/${searchState.matches.size}"
        }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, outerBorderColor),
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .widthIn(min = 110.dp, max = 180.dp)
                            .background(inputBackground, RoundedCornerShape(4.dp))
                            .border(1.dp, inputBorderColor, RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = searchState.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Search,
                            ),
                        keyboardActions =
                            KeyboardActions(
                                onSearch = { onNextMatch() },
                            ),
                        textStyle = inputTextStyle,
                        cursorBrush = SolidColor(accentColor),
                        modifier =
                            Modifier
                                .focusRequester(focusRequester)
                                .semantics { contentDescription = "Find in terminal" }
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type == KeyEventType.KeyDown) {
                                        when (keyEvent.key) {
                                            Key.Enter, Key.NumPadEnter -> {
                                                if (keyEvent.isShiftPressed) {
                                                    onPreviousMatch()
                                                } else {
                                                    onNextMatch()
                                                }
                                                true
                                            }
                                            Key.Escape -> {
                                                onClose()
                                                true
                                            }
                                            else -> false
                                        }
                                    } else {
                                        false
                                    }
                                },
                        decorationBox = { innerTextField ->
                            if (searchState.query.isEmpty()) {
                                Text(
                                    text = "Find...",
                                    color = mutedColor,
                                    style = inputTextStyle,
                                    maxLines = 1,
                                )
                            }
                            innerTextField()
                        },
                    )
                }

                SearchOptionChip(
                    label = "Aa",
                    selected = !searchState.options.ignoreCase,
                    description = "Case sensitive",
                    accentColor = accentColor,
                    contentColor = contentColor,
                    borderColor = normalBorderColor,
                    onClick = {
                        onOptionsChange(searchState.options.copy(ignoreCase = !searchState.options.ignoreCase))
                    },
                )
                SearchOptionChip(
                    label = ".*",
                    selected = searchState.options.useRegex,
                    description = "Regular expression",
                    accentColor = accentColor,
                    contentColor = contentColor,
                    borderColor = normalBorderColor,
                    onClick = {
                        onOptionsChange(searchState.options.copy(useRegex = !searchState.options.useRegex))
                    },
                )
                SearchOptionChip(
                    label = "W",
                    selected = searchState.options.wholeWord,
                    description = "Whole word",
                    accentColor = accentColor,
                    contentColor = contentColor,
                    borderColor = normalBorderColor,
                    onClick = {
                        onOptionsChange(searchState.options.copy(wholeWord = !searchState.options.wholeWord))
                    },
                )

                Text(
                    text = matchCountText,
                    color = mutedColor,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                IconButton(
                    onClick = onPreviousMatch,
                    enabled = searchState.matches.isNotEmpty(),
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "Previous match",
                        tint = if (searchState.matches.isNotEmpty()) contentColor else mutedColor,
                        modifier = Modifier.size(18.dp),
                    )
                }

                IconButton(
                    onClick = onNextMatch,
                    enabled = searchState.matches.isNotEmpty(),
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Next match",
                        tint = if (searchState.matches.isNotEmpty()) contentColor else mutedColor,
                        modifier = Modifier.size(18.dp),
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close search",
                        tint = contentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (searchState.regexError != null) {
                Text(
                    text = "Invalid regex",
                    color = errorColor,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 2.dp, top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SearchOptionChip(
    label: String,
    selected: Boolean,
    description: String,
    accentColor: Color,
    contentColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(4.dp)
    val bgColor = if (selected) accentColor.copy(alpha = 0.2f) else Color.Transparent
    val chipBorder = if (selected) accentColor else borderColor
    val textColor = if (selected) accentColor else contentColor.copy(alpha = 0.75f)

    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(bgColor, shape)
                .border(1.dp, chipBorder, shape)
                .clickable(onClick = onClick)
                .semantics { contentDescription = description }
                .padding(horizontal = 6.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
