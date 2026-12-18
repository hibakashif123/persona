package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.authStateFlow
import com.example.auth.signOutUser
import com.example.data.ai.PersonaAiEngine
import com.example.data.repository.CharacterRepository
import com.example.data.repository.DemoCharacterRepository
import com.example.data.repository.PersonaRepository
import com.example.data.storage.ConversationHistoryStore
import com.example.data.storage.ConversationMemoryStore
import com.example.firebase.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ChatViewModel
import com.example.ui.components.PortraitResourceCache
import com.example.ui.forge.CharacterForgeScreen
import com.example.ui.forge.CharacterForgeViewModel
import com.example.ui.roster.RosterScreen
import com.example.ui.roster.RosterViewModel
import com.example.ui.theme.PersonaTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_ROSTER = "roster"
const val ROUTE_FORGE_CREATE = "forge_create"
const val ROUTE_FORGE_EDIT = "forge_edit/{characterId}"
const val ROUTE_CHAT = "chat/{characterId}"
const val ROUTE_AUTH = "auth"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            PersonaTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var refreshTrigger by remember { mutableStateOf(0) }

    val user = currentUser
    val isDemoMode = user == null
    val effectiveUserId = user?.uid ?: DemoCharacterRepository.DEMO_USER_ID

    key(effectiveUserId, isDemoMode, refreshTrigger) {
        PersonaNavHost(
            currentUserId = effectiveUserId,
            userDisplayName = user?.displayName,
            isDemoMode = isDemoMode,
            onAuthRefresh = { refreshTrigger++ }
        )
    }
}

@Composable
private fun PersonaNavHost(
    currentUserId: String,
    userDisplayName: String?,
    isDemoMode: Boolean,
    onAuthRefresh: () -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val aiEngine = remember { PersonaAiEngine() }
    val memoryStore = remember(context) { ConversationMemoryStore(context) }
    val historyStore = remember(context) { ConversationHistoryStore(context) }
    LaunchedEffect(context) {
        PortraitResourceCache.prewarmAll(context)
    }
    val repository: PersonaRepository = remember(isDemoMode, context) {
        if (isDemoMode) {
            DemoCharacterRepository
        } else {
            val db = FirebaseFirestore.getInstance(
                context.getString(R.string.firestore_database_id)
            )
            CharacterRepository(db)
        }
    }

    NavHost(
        navController = navController,
        startDestination = ROUTE_ROSTER
    ) {
        composable(ROUTE_ROSTER) {
            val rosterViewModel: RosterViewModel = viewModel(
                key = "roster_${isDemoMode}_$currentUserId",
                factory = viewModelFactory {
                    initializer {
                        RosterViewModel(
                            repository = repository,
                            currentUserId = currentUserId
                        )
                    }
                }
            )
            RosterScreen(
                viewModel = rosterViewModel,
                userDisplayName = userDisplayName,
                isDemoMode = isDemoMode,
                onCreateCharacter = { navController.navigate(ROUTE_FORGE_CREATE) },
                onEditCharacter = { charId -> navController.navigate("forge_edit/$charId") },
                onOpenChat = { charId -> navController.navigate("chat/$charId") },
                onSignInClick = { navController.navigate(ROUTE_AUTH) },
                onSignOut = {
                    signOutUser(credentialManager = credentialManager, scope = scope)
                }
            )
        }

        composable(ROUTE_AUTH) {
            AuthScreen(
                onAuthSuccess = {
                    onAuthRefresh()
                    navController.popBackStack(ROUTE_ROSTER, inclusive = false)
                },
                onBack = { navController.popBackStack() },
                enableAutoSignIn = false
            )
        }

        composable(ROUTE_FORGE_CREATE) {
            val forgeViewModel: CharacterForgeViewModel = viewModel(
                key = "forge_create_${isDemoMode}_$currentUserId",
                factory = viewModelFactory {
                    initializer {
                        CharacterForgeViewModel(
                            repository = repository,
                            aiEngine = aiEngine,
                            currentUserId = currentUserId,
                            editingCharacterId = null
                        )
                    }
                }
            )
            CharacterForgeScreen(
                viewModel = forgeViewModel,
                isEditing = false,
                onNavigateBack = { navController.popBackStack() },
                onSaved = { createdId, _ ->
                    navController.navigate("chat/$createdId") {
                        popUpTo(ROUTE_FORGE_CREATE) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = ROUTE_FORGE_EDIT,
            arguments = listOf(navArgument("characterId") { type = NavType.StringType })
        ) { backStackEntry ->
            val characterId = backStackEntry.arguments?.getString("characterId").orEmpty()
            val forgeViewModel: CharacterForgeViewModel = viewModel(
                key = "forge_edit_${isDemoMode}_${currentUserId}_$characterId",
                factory = viewModelFactory {
                    initializer {
                        CharacterForgeViewModel(
                            repository = repository,
                            aiEngine = aiEngine,
                            currentUserId = currentUserId,
                            editingCharacterId = characterId
                        )
                    }
                }
            )
            CharacterForgeScreen(
                viewModel = forgeViewModel,
                isEditing = true,
                onNavigateBack = { navController.popBackStack() },
                onSaved = { _, _ ->
                    navController.popBackStack()
                }
            )
        }

        composable(
            route = ROUTE_CHAT,
            arguments = listOf(navArgument("characterId") { type = NavType.StringType })
        ) { backStackEntry ->
            val characterId = backStackEntry.arguments?.getString("characterId").orEmpty()
            val chatViewModel: ChatViewModel = viewModel(
                key = "chat_${isDemoMode}_${currentUserId}_$characterId",
                factory = viewModelFactory {
                    initializer {
                        ChatViewModel(
                            repository = repository,
                            aiEngine = aiEngine,
                            memoryStore = memoryStore,
                            historyStore = historyStore,
                            currentUserId = currentUserId,
                            characterId = characterId
                        )
                    }
                }
            )
            ChatScreen(
                viewModel = chatViewModel,
                onNavigateBack = { navController.popBackStack() },
                onEditCharacter = { charId -> navController.navigate("forge_edit/$charId") }
            )
        }
    }
}
