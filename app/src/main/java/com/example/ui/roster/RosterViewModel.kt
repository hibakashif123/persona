package com.example.ui.roster

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.CharacterPersona
import com.example.data.model.PersonaCatalog
import com.example.data.repository.PersonaRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class RosterTab {
    SEARCH,
    HOME,
    CHATS,
    ACCOUNT
}

sealed interface RosterUiState {
    data object Loading : RosterUiState
    data class Success(val characters: List<CharacterPersona>) : RosterUiState
    data class Error(val message: String) : RosterUiState
}

class RosterViewModel(
    private val repository: PersonaRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(RosterTab.HOME)
    val selectedTab: StateFlow<RosterTab> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedTrait = MutableStateFlow<String?>(null)
    val selectedTrait: StateFlow<String?> = _selectedTrait.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _isSeeding = MutableStateFlow(false)
    val isSeeding: StateFlow<Boolean> = _isSeeding.asStateFlow()

    val rosterState: StateFlow<RosterUiState> = repository.observeCharacters(currentUserId)
        .map<List<CharacterPersona>, RosterUiState> { RosterUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing characters", rootError)
            emit(RosterUiState.Error(rootError.localizedMessage ?: "Failed to load characters."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = RosterUiState.Loading
        )

    val allSearchableTags: StateFlow<List<String>> = rosterState
        .map { state ->
            val characters = (state as? RosterUiState.Success)?.characters ?: emptyList()
            val counts = characters
                .flatMap { it.traits }
                .groupingBy { it }
                .eachCount()
            val activeTags = counts.entries
                .sortedByDescending { it.value }
                .map { it.key }
            (activeTags + PersonaCatalog.suggestedTraits).distinctBy { it.lowercase() }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = PersonaCatalog.suggestedTraits
        )

    val filteredCharacters: StateFlow<List<CharacterPersona>> = combine(
        rosterState,
        _searchQuery,
        _selectedTrait
    ) { state, query, trait ->
        val list = (state as? RosterUiState.Success)?.characters ?: emptyList()
        val trimmed = query.trim().lowercase()
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        list.filter { character ->
            val searchableText = buildString {
                append(character.name).append(' ')
                append(character.tagline).append(' ')
                append(character.backstory).append(' ')
                append(character.speakingStyle).append(' ')
                append(character.traits.joinToString(" "))
            }.lowercase()

            val matchesQuery = tokens.isEmpty() ||
                searchableText.contains(trimmed) ||
                tokens.all { token -> searchableText.contains(token) }

            val matchesTrait = trait == null || character.traits.any {
                it.equals(trait, ignoreCase = true)
            }
            matchesQuery && matchesTrait
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val chatCharacters: StateFlow<List<CharacterPersona>> = rosterState
        .map { state ->
            val list = (state as? RosterUiState.Success)?.characters ?: emptyList()
            list.filter { it.messageCount > 0L || it.lastMessagePreview.isNotBlank() }
                .sortedByDescending { it.updatedAt?.seconds ?: 0L }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    fun onTabSelected(tab: RosterTab) {
        _selectedTab.value = tab
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onTraitSelected(trait: String?) {
        _selectedTrait.value = if (_selectedTrait.value == trait) null else trait
    }

    fun dismissActionError() {
        _actionError.value = null
    }

    fun seedStarterCharacters() {
        if (_isSeeding.value) return
        viewModelScope.launch {
            _isSeeding.value = true
            _actionError.value = null
            repository.seedStarterCharacters()
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not load starter characters."
                }
            _isSeeding.value = false
        }
    }

    fun deleteCharacter(characterId: String) {
        viewModelScope.launch {
            _actionError.value = null
            repository.deleteCharacter(characterId)
                .onFailure { err ->
                    _actionError.value = err.localizedMessage ?: "Could not delete character."
                }
        }
    }

    private companion object {
        const val TAG = "RosterVM"
    }
}
