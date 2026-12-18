package com.example.ui.roster

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.CharacterPersona
import com.example.ui.components.ErrorBanner

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RosterScreen(
    viewModel: RosterViewModel,
    userDisplayName: String?,
    isDemoMode: Boolean,
    onCreateCharacter: () -> Unit,
    onEditCharacter: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    onSignInClick: () -> Unit,
    onSignOut: () -> Unit
) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val rosterState by viewModel.rosterState.collectAsStateWithLifecycle()
    val filteredCharacters by viewModel.filteredCharacters.collectAsStateWithLifecycle()
    val chatCharacters by viewModel.chatCharacters.collectAsStateWithLifecycle()
    val allSearchableTags by viewModel.allSearchableTags.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedTrait by viewModel.selectedTrait.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val isSeeding by viewModel.isSeeding.collectAsStateWithLifecycle()

    var showSignOutDialog by remember { mutableStateOf(false) }
    var characterToDelete by remember { mutableStateOf<CharacterPersona?>(null) }
    var showAllSearchTags by remember { mutableStateOf(false) }

    val allCharacters = (rosterState as? RosterUiState.Success)?.characters ?: emptyList()
    val availableTraits = remember(allCharacters) {
        allCharacters
            .flatMap { it.traits }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(16)
    }
    val totalMessagesCount = remember(allCharacters) {
        allCharacters.sumOf { it.messageCount }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.TheaterComedy,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column {
                            val titleText = when (selectedTab) {
                                RosterTab.HOME -> stringResource(R.string.roster_title)
                                RosterTab.SEARCH -> "Search Cast"
                                RosterTab.CHATS -> "Chats"
                                RosterTab.ACCOUNT -> "Account"
                            }
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.titleLarge
                            )
                            val subtitleText = when {
                                isDemoMode -> "Demo Mode • Tap Sign In to sync"
                                !userDisplayName.isNullOrBlank() -> "Welcome back, $userDisplayName"
                                else -> null
                            }
                            if (subtitleText != null) {
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (isDemoMode) {
                        FilledTonalButton(
                            onClick = onSignInClick,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("sign_in_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Login,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Sign In",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { showSignOutDialog = true },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sign out",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            PersonaBottomBar(
                selectedTab = selectedTab,
                onSelectTab = viewModel::onTabSelected,
                onCreateCharacter = onCreateCharacter
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            AnimatedVisibility(visible = actionError != null) {
                actionError?.let { msg ->
                    ErrorBanner(
                        message = msg,
                        onDismiss = viewModel::dismissActionError,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
            }

            if (selectedTab == RosterTab.ACCOUNT) {
                AccountTabContent(
                    isDemoMode = isDemoMode,
                    userDisplayName = userDisplayName,
                    characterCount = allCharacters.size,
                    totalMessagesCount = totalMessagesCount,
                    onSignInClick = onSignInClick,
                    onSignOutClick = { showSignOutDialog = true },
                    onCreateCharacter = onCreateCharacter
                )
                return@Column
            }

            when (val state = rosterState) {
                is RosterUiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }

                is RosterUiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Unable to load your characters",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                is RosterUiState.Success -> {
                    when (selectedTab) {
                        RosterTab.CHATS -> {
                            ChatsTabContent(
                                chatCharacters = chatCharacters,
                                onOpenChat = onOpenChat,
                                onExploreHome = { viewModel.onTabSelected(RosterTab.HOME) }
                            )
                        }

                        RosterTab.HOME, RosterTab.SEARCH -> {
                            if (state.characters.isEmpty()) {
                                EmptyRosterView(
                                    isSeeding = isSeeding,
                                    onSeedStarters = viewModel::seedStarterCharacters,
                                    onCreateCharacter = onCreateCharacter
                                )
                            } else {
                                if (selectedTab == RosterTab.SEARCH) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = viewModel::onSearchQueryChanged,
                                        placeholder = {
                                            Text(
                                                text = stringResource(R.string.roster_search_hint),
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.Search,
                                                contentDescription = null
                                            )
                                        },
                                        trailingIcon = {
                                            if (searchQuery.isNotEmpty()) {
                                                IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Close,
                                                        contentDescription = "Clear search"
                                                    )
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("roster_search_input")
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (selectedTrait != null) {
                                                "Tag: $selectedTrait"
                                            } else {
                                                "Browse Tags (${allSearchableTags.size})"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (selectedTrait != null) {
                                                TextButton(
                                                    onClick = { viewModel.onTraitSelected(null) }
                                                ) {
                                                    Text("Clear")
                                                }
                                            }
                                            TextButton(
                                                onClick = { showAllSearchTags = !showAllSearchTags },
                                                modifier = Modifier.testTag("toggle_all_tags_button")
                                            ) {
                                                Text(if (showAllSearchTags) "Compact" else "All Tags")
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = if (showAllSearchTags) {
                                                        Icons.Filled.ExpandLess
                                                    } else {
                                                        Icons.Filled.ExpandMore
                                                    },
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (!showAllSearchTags) {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            contentPadding = PaddingValues(vertical = 2.dp)
                                        ) {
                                            items(allSearchableTags, key = { it }) { trait ->
                                                FilterChip(
                                                    selected = selectedTrait.equals(trait, ignoreCase = true),
                                                    onClick = { viewModel.onTraitSelected(trait) },
                                                    label = {
                                                        Text(
                                                            text = trait,
                                                            style = MaterialTheme.typography.labelMedium
                                                        )
                                                    }
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                    }
                                } else if (availableTraits.isNotEmpty()) {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(vertical = 2.dp)
                                    ) {
                                        items(availableTraits, key = { it }) { trait ->
                                            FilterChip(
                                                selected = selectedTrait.equals(trait, ignoreCase = true),
                                                onClick = { viewModel.onTraitSelected(trait) },
                                                label = {
                                                    Text(
                                                        text = trait,
                                                        style = MaterialTheme.typography.labelMedium
                                                    )
                                                }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                val displayCharacters = remember(
                                    selectedTab,
                                    filteredCharacters,
                                    state.characters,
                                    selectedTrait
                                ) {
                                    if (selectedTab == RosterTab.SEARCH) {
                                        filteredCharacters
                                    } else {
                                        if (selectedTrait == null) {
                                            state.characters
                                        } else {
                                            state.characters.filter { char ->
                                                char.traits.any { it.equals(selectedTrait, ignoreCase = true) }
                                            }
                                        }
                                    }
                                }

                                val homeGridState = rememberLazyGridState()
                                val searchGridState = rememberLazyGridState()
                                val activeGridState = if (selectedTab == RosterTab.SEARCH) searchGridState else homeGridState

                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    val columns = when {
                                        maxWidth >= 840.dp -> 4
                                        maxWidth >= 560.dp -> 3
                                        else -> 2
                                    }
                                    LazyVerticalGrid(
                                        state = activeGridState,
                                        columns = GridCells.Fixed(columns),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp)
                                    ) {
                                        if (selectedTab == RosterTab.SEARCH && showAllSearchTags) {
                                            item(
                                                key = "search_all_tags_panel",
                                                span = { GridItemSpan(maxLineSpan) }
                                            ) {
                                                Surface(
                                                    shape = MaterialTheme.shapes.medium,
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    FlowRow(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(10.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        allSearchableTags.forEach { trait ->
                                                            FilterChip(
                                                                selected = selectedTrait.equals(trait, ignoreCase = true),
                                                                onClick = { viewModel.onTraitSelected(trait) },
                                                                label = {
                                                                    Text(
                                                                        text = trait,
                                                                        style = MaterialTheme.typography.labelMedium
                                                                    )
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (displayCharacters.isEmpty()) {
                                            item(
                                                key = "empty_search_results",
                                                span = { GridItemSpan(maxLineSpan) }
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 48.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            text = "No matching characters",
                                                            style = MaterialTheme.typography.titleMedium
                                                        )
                                                        TextButton(
                                                            onClick = {
                                                                viewModel.onSearchQueryChanged("")
                                                                viewModel.onTraitSelected(null)
                                                            }
                                                        ) {
                                                            Text("Reset filters")
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            items(
                                                items = displayCharacters,
                                                key = { it.id },
                                                contentType = { "character_box" }
                                            ) { character ->
                                                CharacterPortraitBox(
                                                    character = character,
                                                    onClick = { onOpenChat(character.id) },
                                                    onEdit = { onEditCharacter(character.id) },
                                                    onDelete = { characterToDelete = character }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        RosterTab.ACCOUNT -> Unit
                    }
                }
            }
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text(stringResource(R.string.sign_out_title)) },
            text = { Text(stringResource(R.string.sign_out_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    }
                ) {
                    Text("Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    characterToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { characterToDelete = null },
            title = { Text("Delete ${target.name}?") },
            text = { Text("This removes ${target.name} and their entire chat history permanently.") },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.id
                        characterToDelete = null
                        viewModel.deleteCharacter(id)
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { characterToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PersonaBottomBar(
    selectedTab: RosterTab,
    onSelectTab: (RosterTab) -> Unit,
    onCreateCharacter: () -> Unit
) {
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        windowInsets = WindowInsets.navigationBars,
        modifier = Modifier.testTag("bottom_navigation_bar")
    ) {
        NavigationBarItem(
            selected = selectedTab == RosterTab.SEARCH,
            onClick = { onSelectTab(RosterTab.SEARCH) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == RosterTab.SEARCH) Icons.Filled.Search else Icons.Outlined.Search,
                    contentDescription = "Search characters"
                )
            },
            label = {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            },
            alwaysShowLabel = true,
            colors = itemColors,
            modifier = Modifier.testTag("nav_search")
        )

        NavigationBarItem(
            selected = selectedTab == RosterTab.HOME,
            onClick = { onSelectTab(RosterTab.HOME) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == RosterTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                    contentDescription = "Home"
                )
            },
            label = {
                Text(
                    text = "Home",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            },
            alwaysShowLabel = true,
            colors = itemColors,
            modifier = Modifier.testTag("nav_home")
        )

        NavigationBarItem(
            selected = selectedTab == RosterTab.CHATS,
            onClick = { onSelectTab(RosterTab.CHATS) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == RosterTab.CHATS) Icons.Filled.Forum else Icons.Outlined.Forum,
                    contentDescription = "Chats"
                )
            },
            label = {
                Text(
                    text = "Chats",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            },
            alwaysShowLabel = true,
            colors = itemColors,
            modifier = Modifier.testTag("nav_chats")
        )

        NavigationBarItem(
            selected = false,
            onClick = onCreateCharacter,
            icon = {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "New character",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            label = {
                Text(
                    text = "New",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
            },
            alwaysShowLabel = true,
            colors = itemColors,
            modifier = Modifier.testTag("nav_new_character")
        )

        NavigationBarItem(
            selected = selectedTab == RosterTab.ACCOUNT,
            onClick = { onSelectTab(RosterTab.ACCOUNT) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == RosterTab.ACCOUNT) Icons.Filled.AccountCircle else Icons.Outlined.AccountCircle,
                    contentDescription = "Account"
                )
            },
            label = {
                Text(
                    text = "Account",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            },
            alwaysShowLabel = true,
            colors = itemColors,
            modifier = Modifier.testTag("nav_account")
        )
    }
}
