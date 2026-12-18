package com.example.ui.forge

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.PersonaAiEngine
import com.example.data.model.CharacterDraft
import com.example.data.repository.PersonaRepository
import com.example.data.storage.CustomAvatarStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class ForgeUiState(
    val draft: CharacterDraft = CharacterDraft(),
    val sparkIdea: String = "",
    val customTraitInput: String = "",
    val isLoadingExisting: Boolean = false,
    val isImportingImage: Boolean = false,
    val isSparking: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null
)

class CharacterForgeViewModel(
    private val repository: PersonaRepository,
    private val aiEngine: PersonaAiEngine,
    private val currentUserId: String,
    private val editingCharacterId: String?
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ForgeUiState(isLoadingExisting = editingCharacterId != null)
    )
    val uiState: StateFlow<ForgeUiState> = _uiState.asStateFlow()

    init {
        if (editingCharacterId != null) {
            loadExistingCharacter(editingCharacterId)
        }
    }

    private fun loadExistingCharacter(characterId: String) {
        viewModelScope.launch {
            try {
                val existing = repository.observeCharacter(currentUserId, characterId).first()
                if (existing != null) {
                    _uiState.value = _uiState.value.copy(
                        isLoadingExisting = false,
                        draft = CharacterDraft(
                            id = existing.id,
                            name = existing.name,
                            tagline = existing.tagline,
                            avatarKey = existing.avatarKey,
                            accentKey = existing.accentKey,
                            traits = existing.traits,
                            backstory = existing.backstory,
                            speakingStyle = existing.speakingStyle,
                            greeting = existing.greeting
                        )
                    )
                } else {
                    _uiState.value = _uiState.value.copy(
                        isLoadingExisting = false,
                        errorMessage = "Character not found."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load character for editing", e)
                _uiState.value = _uiState.value.copy(
                    isLoadingExisting = false,
                    errorMessage = e.localizedMessage ?: "Failed to load character."
                )
            }
        }
    }

    fun updateSparkIdea(value: String) {
        _uiState.value = _uiState.value.copy(sparkIdea = value.take(240))
    }

    fun updateName(value: String) {
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(name = value.take(60))
        )
    }

    fun updateTagline(value: String) {
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(tagline = value.take(100))
        )
    }

    fun updateAvatarKey(key: String) {
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(avatarKey = key)
        )
    }

    fun updateAccentKey(key: String) {
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(accentKey = key)
        )
    }

    fun updateBackstory(value: String) {
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(backstory = value.take(2500))
        )
    }

    fun updateSpeakingStyle(value: String) {
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(speakingStyle = value.take(600))
        )
    }

    fun updateGreeting(value: String) {
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(greeting = value.take(500))
        )
    }

    fun updateCustomTraitInput(value: String) {
        _uiState.value = _uiState.value.copy(customTraitInput = value.take(32))
    }

    fun toggleTrait(trait: String) {
        val current = _uiState.value.draft.traits
        val existingIdx = current.indexOfFirst { it.equals(trait, ignoreCase = true) }
        val updated = if (existingIdx >= 0) {
            current.toMutableList().apply { removeAt(existingIdx) }
        } else if (current.size < 8) {
            current + trait.trim().take(32)
        } else {
            current
        }
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(traits = updated)
        )
    }

    fun importCustomImage(context: Context, uri: Uri) {
        if (_uiState.value.isImportingImage) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isImportingImage = true, errorMessage = null)
            CustomAvatarStore.importFromUri(context.applicationContext, uri)
                .onSuccess { key ->
                    _uiState.value = _uiState.value.copy(
                        isImportingImage = false,
                        draft = _uiState.value.draft.copy(avatarKey = key)
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isImportingImage = false,
                        errorMessage = err.localizedMessage ?: "Failed to import selected image."
                    )
                }
        }
    }

    fun selectGender(genderTag: String) {
        val genderTags = setOf("Male Character", "Female Character", "Non-Binary")
        val current = _uiState.value.draft.traits
        val alreadySelected = current.any { it.equals(genderTag, ignoreCase = true) }
        val withoutGender = current.filterNot { existing ->
            genderTags.any { g -> g.equals(existing, ignoreCase = true) }
        }
        val updated = if (alreadySelected) {
            withoutGender
        } else {
            val trimmed = if (withoutGender.size >= 8) withoutGender.take(7) else withoutGender
            listOf(genderTag) + trimmed
        }
        _uiState.value = _uiState.value.copy(
            draft = _uiState.value.draft.copy(traits = updated)
        )
    }

    fun addCustomTrait() {
        val clean = _uiState.value.customTraitInput.trim().take(32)
        if (clean.isEmpty()) return
        val current = _uiState.value.draft.traits
        if (current.size >= 8) {
            _uiState.value = _uiState.value.copy(errorMessage = "Maximum of 8 tags reached.")
            return
        }
        if (current.none { it.equals(clean, ignoreCase = true) }) {
            _uiState.value = _uiState.value.copy(
                draft = _uiState.value.draft.copy(traits = current + clean),
                customTraitInput = ""
            )
        } else {
            _uiState.value = _uiState.value.copy(customTraitInput = "")
        }
    }

    fun dismissError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun sparkWithAi() {
        val concept = _uiState.value.sparkIdea.trim()
            .ifEmpty { _uiState.value.draft.name.trim() }
        if (concept.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Enter a short character concept or name first."
            )
            return
        }
        if (_uiState.value.isSparking) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSparking = true, errorMessage = null)
            try {
                val sparked = aiEngine.sparkCharacterConcept(
                    conceptPrompt = concept,
                    existingAvatarKey = _uiState.value.draft.avatarKey
                )
                _uiState.value = _uiState.value.copy(
                    isSparking = false,
                    draft = _uiState.value.draft.copy(
                        name = sparked.name.ifBlank { _uiState.value.draft.name },
                        tagline = sparked.tagline,
                        accentKey = sparked.accentKey,
                        traits = sparked.traits.ifEmpty { _uiState.value.draft.traits },
                        backstory = sparked.backstory,
                        speakingStyle = sparked.speakingStyle,
                        greeting = sparked.greeting
                    )
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI character spark timed out", e)
                _uiState.value = _uiState.value.copy(
                    isSparking = false,
                    errorMessage = "AI concept spark timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI character spark failed", e)
                _uiState.value = _uiState.value.copy(
                    isSparking = false,
                    errorMessage = e.localizedMessage ?: "Failed to generate character details."
                )
            }
        }
    }

    fun saveCharacter(onSaved: (createdOrEditedId: String, isNew: Boolean) -> Unit) {
        val draft = _uiState.value.draft
        if (draft.name.trim().isEmpty()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please give your character a name.")
            return
        }
        if (draft.backstory.trim().isEmpty()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please write a brief backstory so the AI knows who they are.")
            return
        }
        if (_uiState.value.isSaving) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSaving = true, errorMessage = null)
            val editId = editingCharacterId
            if (editId == null) {
                repository.createCharacter(draft)
                    .onSuccess { newId ->
                        _uiState.value = _uiState.value.copy(isSaving = false)
                        onSaved(newId, true)
                    }
                    .onFailure { err ->
                        _uiState.value = _uiState.value.copy(
                            isSaving = false,
                            errorMessage = err.localizedMessage ?: "Could not create character."
                        )
                    }
            } else {
                repository.updateCharacter(editId, draft)
                    .onSuccess {
                        _uiState.value = _uiState.value.copy(isSaving = false)
                        onSaved(editId, false)
                    }
                    .onFailure { err ->
                        _uiState.value = _uiState.value.copy(
                            isSaving = false,
                            errorMessage = err.localizedMessage ?: "Could not save changes."
                        )
                    }
            }
        }
    }

    private companion object {
        const val TAG = "CharacterForgeVM"
    }
}
