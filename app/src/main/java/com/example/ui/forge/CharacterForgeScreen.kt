package com.example.ui.forge

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.PersonaCatalog
import com.example.data.storage.CustomAvatarStore
import com.example.ui.components.ErrorBanner
import com.example.ui.components.PersonaAvatar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CharacterForgeScreen(
    viewModel: CharacterForgeViewModel,
    isEditing: Boolean,
    onNavigateBack: () -> Unit,
    onSaved: (characterId: String, isNew: Boolean) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val draft = state.draft
    val selectedAccent = PersonaCatalog.resolveAccent(draft.accentKey)
    val context = LocalContext.current

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomImage(context, uri)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("forge_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = if (isEditing) {
                            stringResource(R.string.forge_title_edit)
                        } else {
                            stringResource(R.string.forge_title_create)
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
        }
    ) { innerPadding ->
        if (state.isLoadingExisting) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .testTag("forge_scroll_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "forge_error_banner") {
                AnimatedVisibility(
                    visible = state.errorMessage != null,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                ) {
                    state.errorMessage?.let { msg ->
                        ErrorBanner(
                            message = msg,
                            onDismiss = viewModel::dismissError
                        )
                    }
                }
            }

            item(key = "forge_ai_spark") {
                // AI Spark Generator Card
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "AI Persona Spark",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Describe any trope or character idea and let AI draft the name, background, voice, and welcome message.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = state.sparkIdea,
                            onValueChange = viewModel::updateSparkIdea,
                            placeholder = {
                                Text("e.g. Dominant vampire lord bound to a mortal in an arranged marriage")
                            },
                            singleLine = false,
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("spark_idea_input")
                        )
                        FilledTonalButton(
                            onClick = viewModel::sparkWithAi,
                            enabled = !state.isSparking && !state.isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("spark_ai_button")
                        ) {
                            if (state.isSparking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Crafting Persona…")
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.forge_spark_ai))
                            }
                        }
                    }
                }
            }

            item(key = "forge_image_picker") {
                // Add Image & Portrait Picker
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            PersonaAvatar(
                                avatarKey = draft.avatarKey,
                                accentKey = draft.accentKey,
                                name = draft.name.ifBlank { "Persona" },
                                size = 72.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Character Image & Aura",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (CustomAvatarStore.isCustomKey(draft.avatarKey)) {
                                        "Custom photo selected"
                                    } else {
                                        "Add your own photo or choose a portrait"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !state.isImportingImage,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("forge_pick_image_button")
                        ) {
                            if (state.isImportingImage) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Importing Image…")
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.AddPhotoAlternate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Add Image from Gallery")
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            items(
                                items = PersonaCatalog.avatarOptions,
                                key = { it.key }
                            ) { option ->
                                val isSelected = option.key == draft.avatarKey
                                Surface(
                                    onClick = { viewModel.updateAvatarKey(option.key) },
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (isSelected) {
                                        selectedAccent.primary.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.5.dp, selectedAccent.primary)
                                    } else {
                                        null
                                    }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        PersonaAvatar(
                                            avatarKey = option.key,
                                            accentKey = draft.accentKey,
                                            name = option.label,
                                            size = 44.dp
                                        )
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PersonaCatalog.accentPalettes.forEach { palette ->
                                val selected = palette.key == draft.accentKey
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(palette.primary)
                                        .border(
                                            width = if (selected) 3.dp else 0.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onBackground else palette.primary,
                                            shape = CircleShape
                                        )
                                        .clickable { viewModel.updateAccentKey(palette.key) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "${palette.label} selected",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "forge_name") {
                // Character Name Box
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = viewModel::updateName,
                    label = { Text("Character Name *") },
                    placeholder = { Text("e.g. Lorenzo Moretti or Elena Vance") },
                    singleLine = true,
                    supportingText = { Text("${draft.name.length}/60") },
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .testTag("forge_name_input")
                )
            }

            item(key = "forge_gender") {
                // Character Gender Selection (Male Character / Female Character / Non-Binary)
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                ) {
                    Text(
                        text = "Character Gender",
                        style = MaterialTheme.typography.titleSmall
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val genderOptions = listOf(
                            "Male Character" to "gender_male_chip",
                            "Female Character" to "gender_female_chip",
                            "Non-Binary" to "gender_nonbinary_chip"
                        )
                        genderOptions.forEach { (genderTag, tag) ->
                            val selected = draft.traits.any { it.equals(genderTag, ignoreCase = true) }
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.selectGender(genderTag) },
                                label = { Text(genderTag) },
                                modifier = Modifier.testTag(tag)
                            )
                        }
                    }
                }
            }

            item(key = "forge_tagline") {
                // Background Description (short role / tagline)
                OutlinedTextField(
                    value = draft.tagline,
                    onValueChange = viewModel::updateTagline,
                    label = { Text("Background Description") },
                    placeholder = { Text("e.g. Ruthless Mafia Husband • Forced Marriage") },
                    singleLine = true,
                    supportingText = { Text("${draft.tagline.length}/100") },
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .testTag("forge_tagline_input")
                )
            }

            item(key = "forge_backstory") {
                // Background Story
                OutlinedTextField(
                    value = draft.backstory,
                    onValueChange = viewModel::updateBackstory,
                    label = { Text("Background Story *") },
                    placeholder = {
                        Text("Write their history, secrets, relationship dynamic, and desires...")
                    },
                    minLines = 4,
                    maxLines = 8,
                    supportingText = { Text("${draft.backstory.length}/2500") },
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .testTag("forge_backstory_input")
                )
            }

            item(key = "forge_greeting") {
                // Welcome Message
                OutlinedTextField(
                    value = draft.greeting,
                    onValueChange = viewModel::updateGreeting,
                    label = { Text("Welcome Message") },
                    placeholder = {
                        Text("Opening scene and first words spoken when chat begins")
                    },
                    minLines = 3,
                    maxLines = 6,
                    supportingText = { Text("${draft.greeting.length}/500") },
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .testTag("forge_greeting_input")
                )
            }

            item(key = "forge_style") {
                // Speaking style
                OutlinedTextField(
                    value = draft.speakingStyle,
                    onValueChange = viewModel::updateSpeakingStyle,
                    label = { Text("Speaking Style & Voice") },
                    placeholder = {
                        Text("e.g. Low possessive rasp, sharp banter, teasing, unfiltered")
                    },
                    minLines = 2,
                    maxLines = 4,
                    supportingText = { Text("${draft.speakingStyle.length}/600") },
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .testTag("forge_style_input")
                )
            }

            item(key = "forge_tags_header") {
                // Selected tags + custom tag input
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Tags & Tropes (${draft.traits.size}/8)",
                            style = MaterialTheme.typography.titleMedium
                        )

                        if (draft.traits.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                draft.traits.forEach { trait ->
                                    InputChip(
                                        selected = true,
                                        onClick = { viewModel.toggleTrait(trait) },
                                        label = { Text(trait) },
                                        trailingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Remove $trait",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = state.customTraitInput,
                                onValueChange = viewModel::updateCustomTraitInput,
                                placeholder = { Text("Add custom tag…") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("custom_trait_input")
                            )
                            FilledTonalButton(
                                onClick = viewModel::addCustomTrait,
                                enabled = state.customTraitInput.isNotBlank() && draft.traits.size < 8,
                                modifier = Modifier.height(52.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add tag")
                            }
                        }
                    }
                }
            }

            items(
                items = PersonaCatalog.tagGroups,
                key = { "tag_group_${it.title}" }
            ) { group ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = group.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            group.tags.forEach { suggestion ->
                                val selected = draft.traits.any { it.equals(suggestion, ignoreCase = true) }
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.toggleTrait(suggestion) },
                                    label = { Text(suggestion, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "forge_save_button") {
                Button(
                    onClick = { viewModel.saveCharacter(onSaved) },
                    enabled = !state.isSaving && !state.isSparking && !state.isImportingImage,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_character_button"),
                    shape = MaterialTheme.shapes.medium
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Saving Persona…")
                    } else {
                        Text(
                            text = if (isEditing) "Save Persona Changes" else "Bring Character to Life",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            item(key = "forge_bottom_spacer") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
