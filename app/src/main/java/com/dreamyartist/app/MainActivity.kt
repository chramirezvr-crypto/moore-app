package com.dreamyartist.app

import android.os.Bundle
<<<<<<< HEAD
import com.dreamyartist.app.ui.screens.MooreScreen
=======
>>>>>>> 823a4898ca2d2aacbe9508a2f0f4ce24b92d0704
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import com.dreamyartist.app.core.ProfileDto
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.dreamyartist.app.core.DreamySupabase
import com.dreamyartist.app.ui.screens.LoginScreen
import com.dreamyartist.app.ui.screens.ProfileScreen
import com.dreamyartist.app.ui.theme.DreamyArtistTheme
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val state by viewModel.uiState.collectAsState()
            DreamyArtistTheme(custom = state.theme) {
                val sessionStatus by DreamySupabase.client.auth.sessionStatus.collectAsState()

                val sessionUserId = when (val status = sessionStatus) {
                    is SessionStatus.Authenticated -> status.session.user?.id.orEmpty()
                    else -> DreamySupabase.client.auth.currentSessionOrNull()?.user?.id.orEmpty()
                }

                val activeUserId = sessionUserId

                LaunchedEffect(activeUserId) {
                    if (activeUserId.isNotBlank()) {
                        viewModel.loadProfile(activeUserId)
                    }
                }

                val profile = state.profile?.takeIf { it.id == activeUserId }
                Surface(Modifier.fillMaxSize()) {
                    val safe = Modifier.safeDrawingPadding()
                    when {
                        sessionStatus is SessionStatus.Initializing -> LoadingScreen(safe)
                        activeUserId.isBlank() -> LoginScreen(modifier = safe)
                        state.errorMessage != null -> Notice(state.errorMessage!!)
                        state.isLoading || profile == null -> LoadingScreen(safe)
                        profile.isBanned -> Notice("Tu cuenta está suspendida.")
                        profile.status != "approved" -> Notice("Tu cuenta aún no está aprobada.")
                        else -> Home(state, profile)
                    }
                }
            }
        }
    }
}

private val tabs = listOf(
    "Principal" to Icons.Default.Home,
    "Moore" to Icons.Default.Image,
    "Retos" to Icons.Default.Star,
    "Mensajes" to Icons.Default.Email,
    "Perfil" to Icons.Default.Person,
)

@Composable
private fun Home(state: MainUiState, profile: ProfileDto) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEachIndexed { i, (name, icon) ->
                NavigationBarItem(
                    selected = tab == i,
                    onClick = { tab = i },
                    icon = { Icon(icon, contentDescription = name) },
                    label = { Text(name, maxLines = 1) },
                )
            }
        }
    }) { padding ->
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.padding(padding).fillMaxSize(),
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { dir * it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -dir * it / 4 } + fadeOut())
            },
            label = "tabs",
        ) { current ->
            when (current) {
                0 -> Notice("Hola, ${profile.displayName ?: profile.username}. Tienes ${profile.totems} totems.")
<<<<<<< HEAD
                1 -> MooreScreen(profile.id)
=======
>>>>>>> 823a4898ca2d2aacbe9508a2f0f4ce24b92d0704
                4 -> ProfileScreen(
                    profile = profile,
                    friendsCount = state.friendsCount,
                    likesReceived = state.likesReceived,
                    posts = state.posts,
                )
                else -> Notice("${tabs[current].first}: próximamente")
            }
        }
    }
}

@Composable
private fun Notice(message: String) {
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message)
        TextButton(onClick = { scope.launch { DreamySupabase.client.auth.signOut() } }) {
            Text("Cerrar sesión")
        }
    }
}

@Composable
private fun LoadingScreen(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}
