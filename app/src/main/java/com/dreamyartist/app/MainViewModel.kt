package com.dreamyartist.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreamyartist.app.core.DreamySupabase
import com.dreamyartist.app.core.FriendshipRow
import com.dreamyartist.app.core.IdRow
import com.dreamyartist.app.core.MoorePostDto
import com.dreamyartist.app.core.ProfileDto
import com.dreamyartist.app.core.ThemeDto
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MainUiState(
    val isLoading: Boolean = true,
    val profile: ProfileDto? = null,
    val posts: List<MoorePostDto> = emptyList(),
    val friendsCount: Int = 0,
    val likesReceived: Int = 0,
    val errorMessage: String? = null,
    val theme: ThemeDto? = null,
)

class MainViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    fun loadProfile(userId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)

            runCatching {
                val db = DreamySupabase.client

                val profile = db.from("profiles")
                    .select {
                        filter { eq("id", userId) }
                    }
                    .decodeSingle<ProfileDto>()

                val posts = db.from("moore_posts")
                    .select {
                        filter { eq("user_id", userId) }
                    }
                    .decodeList<MoorePostDto>()

                val sentFriends = db.from("friendships")
                    .select(Columns.list("id", "status")) {
                        filter {
                            eq("user_id", userId)
                            eq("status", "accepted")
                        }
                    }
                    .decodeList<FriendshipRow>()

                val receivedFriends = db.from("friendships")
                    .select(Columns.list("id", "status")) {
                        filter {
                            eq("friend_id", userId)
                            eq("status", "accepted")
                        }
                    }
                    .decodeList<FriendshipRow>()

                val postIds = posts.map { it.id }
                val likesCount = if (postIds.isEmpty()) {
                    0
                } else {
                    db.from("moore_likes")
                        .select(Columns.list("id")) {
                            filter { isIn("post_id", postIds) }
                        }
                        .decodeList<IdRow>()
                        .size
                }

                // Un tema inválido o ausente no debe impedir entrar
                val theme = profile.themeId?.let { id ->
                    runCatching {
                        db.from("themes").select { filter { eq("id", id) } }
                            .decodeSingle<ThemeDto>()
                    }.getOrNull()
                }

                MainUiState(
                    theme = theme,
                    isLoading = false,
                    profile = profile,
                    posts = posts,
                    friendsCount = sentFriends.size + receivedFriends.size,
                    likesReceived = likesCount,
                )
            }.onSuccess { _uiState.value = it }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "No se pudo cargar el perfil",
                )
            }
        }
    }
}
