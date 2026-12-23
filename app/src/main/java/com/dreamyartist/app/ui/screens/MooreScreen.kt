package com.dreamyartist.app.ui.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.dreamyartist.app.core.DreamySupabase
import com.dreamyartist.app.core.MoorePostDto
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.util.UUID

@Serializable data class Board(val id: String, val name: String)
@Serializable data class Mark(@SerialName("post_id") val postId: String)

@Serializable data class Author(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String? = null,
)

class MooreViewModel(app: Application) : AndroidViewModel(app) {
    private val db = DreamySupabase.client
    private val uid get() = db.auth.currentUserOrNull()!!.id
    var boards by mutableStateOf(emptyList<Board>())
    var board by mutableStateOf<String?>(null)
    var posts by mutableStateOf(emptyList<MoorePostDto>())
    var liked by mutableStateOf(emptySet<String>())
    var saved by mutableStateOf(emptySet<String>())
    var likes by mutableStateOf(emptyMap<String, Int>())
    var authors by mutableStateOf(emptyMap<String, String>())
    var busy by mutableStateOf(false)
    var more by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    private var job: Job? = null

    init { load(true) }

    fun load(reset: Boolean) {
        if (!reset && (busy || !more)) return
        job?.cancel()
        if (reset) { posts = emptyList(); more = true }
        busy = true
        error = null
        job = viewModelScope.launch {
            runCatching {
                if (reset) {
                    boards = db.from("moore_boards").select().decodeList()
                    liked = marks("moore_likes")
                    saved = marks("moore_saved_posts")
                }
                val from = posts.size.toLong()
                val page = db.from("moore_posts").select {
                    board?.let { b -> filter { eq("board_id", b) } }
                    order("created_at", Order.DESCENDING)
                    range(from, from + 29)
                }.decodeList<MoorePostDto>()
                if (page.isNotEmpty()) {
                    likes = likes + db.from("moore_likes")
                        .select { filter { isIn("post_id", page.map { it.id }) } }
                        .decodeList<Mark>().groupingBy { it.postId }.eachCount()
                    authors = authors + db.from("profiles")
                        .select { filter { isIn("id", page.mapNotNull { it.userId }.distinct()) } }
                        .decodeList<Author>().associate { it.id to (it.displayName ?: it.username) }
                }
                posts = (posts + page).distinctBy { it.id }
                more = page.size == 30
                busy = false
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                busy = false
                error = "No se pudo cargar Moore. Toca para reintentar."
            }
        }
    }

    private suspend fun marks(table: String) = db.from(table)
        .select { filter { eq("user_id", uid) } }
        .decodeList<Mark>().map { it.postId }.toSet()

    fun toggle(post: String, like: Boolean) = viewModelScope.launch {
        val table = if (like) "moore_likes" else "moore_saved_posts"
        val had = post in if (like) liked else saved
        runCatching {
            if (had) db.from(table).delete { filter { eq("post_id", post); eq("user_id", uid) } }
            else db.from(table).insert(buildJsonObject { put("post_id", post); put("user_id", uid) })
            if (like) likes = likes + (post to ((likes[post] ?: 0) + if (had) -1 else 1).coerceAtLeast(0))
            if (like) liked = if (had) liked - post else liked + post
            else saved = if (had) saved - post else saved + post
        }.onFailure { error = "No se pudo guardar el cambio." }
    }

    fun publish(uri: Uri, title: String, text: String, boardId: String) = viewModelScope.launch {
        busy = true
        runCatching {
            val context = getApplication<Application>()
            val request = ImageRequest.Builder(context).data(uri).size(1600).allowHardware(false).build()
            val bitmap = (context.imageLoader.execute(request).drawable as BitmapDrawable).bitmap
            val bytes = ByteArrayOutputStream().also {
                @Suppress("DEPRECATION")
                bitmap.compress(Bitmap.CompressFormat.WEBP, 88, it)
            }.toByteArray()
            val bucket = db.storage.from("moore-media")
            val path = "$uid/${UUID.randomUUID()}.webp"
            bucket.upload(path, bytes) { contentType = ContentType.parse("image/webp") }
            db.from("moore_posts").insert(buildJsonObject {
                put("board_id", boardId)
                put("user_id", uid)
                put("image_url", bucket.publicUrl(path))
                put("title", title.trim().ifEmpty { null })
                put("caption", text.trim().ifEmpty { null })
                put("description", text.trim().ifEmpty { null })
            })
        }.onSuccess { busy = false; load(true) }
            .onFailure { busy = false; error = "No se pudo publicar." }
    }
}

@Composable
fun MooreScreen(userId: String, vm: MooreViewModel = viewModel(key = userId)) {
    var open by remember { mutableStateOf<MoorePostDto?>(null) }
    var picked by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { picked = it }

    AnimatedContent(open, label = "post", transitionSpec = {
        (fadeIn() + scaleIn(initialScale = .92f)) togetherWith fadeOut()
    }) { post ->
        if (post != null) {
            androidx.activity.compose.BackHandler { open = null }
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                IconButton(onClick = { open = null }) { Icon(Icons.Default.Close, "Cerrar") }
                AsyncImage(post.mediaSrc, post.title, Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Fit)
                Text(post.title.orEmpty(), style = MaterialTheme.typography.titleMedium)
                Text(post.bodyText)
                Row {
                    IconButton(onClick = { vm.toggle(post.id, true) }) {
                        Icon(if (post.id in vm.liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Me gusta")
                    }
                    IconButton(onClick = { vm.toggle(post.id, false) }) {
                        Icon(if (post.id in vm.saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, "Guardar")
                    }
                }
                vm.error?.let { Text(it) }
            }
        } else Box(Modifier.fillMaxSize()) {
            Column {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(Board("", "Todo")) + vm.boards) { b ->
                        FilterChip(
                            selected = vm.board.orEmpty() == b.id,
                            onClick = { vm.board = b.id.ifEmpty { null }; vm.load(true) },
                            label = { Text(b.name) },
                        )
                    }
                }
                if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                vm.error?.let { Text(it, Modifier.clickable { vm.load(true) }.padding(12.dp)) }
                LazyVerticalStaggeredGrid(
                    StaggeredGridCells.Fixed(2),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                ) {
                    itemsIndexed(vm.posts, key = { _, p -> p.id }) { i, p ->
                        if (i == vm.posts.lastIndex) LaunchedEffect(p.id) { vm.load(false) }
                        Box(
                            Modifier.clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { open = p },
                        ) {
                            AsyncImage(
                                p.mediaSrc, p.title,
                                Modifier.fillMaxWidth().heightIn(min = 120.dp),
                                contentScale = ContentScale.FillWidth,
                            )
                            vm.authors[p.userId]?.let { Tag(it, Modifier.align(Alignment.TopStart), Color(0x99000000)) }
                            vm.likes[p.id]?.takeIf { it > 0 }?.let {
                                Tag("♥ $it", Modifier.align(Alignment.BottomEnd), Color(0xFFFF2157))
                            }
                        }
                    }
                }
            }
            FloatingActionButton(
                onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) { Icon(Icons.Default.Add, "Publicar") }
        }
    }

    picked?.let { uri ->
        var title by remember(uri) { mutableStateOf("") }
        var text by remember(uri) { mutableStateOf("") }
        var target by remember(uri) { mutableStateOf(vm.board ?: vm.boards.firstOrNull()?.id) }
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text("Publicar dibujo") },
            text = {
                Column {
                    AsyncImage(uri, null, Modifier.height(160.dp).fillMaxWidth())
                    OutlinedTextField(title, { title = it }, label = { Text("Título") })
                    OutlinedTextField(text, { text = it }, label = { Text("Descripción") }, maxLines = 4)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(vm.boards) { b ->
                            FilterChip(target == b.id, { target = b.id }, { Text(b.name) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = target != null && !vm.busy, onClick = {
                    vm.publish(uri, title, text, target!!)
                    picked = null
                }) { Text("Publicar") }
            },
            dismissButton = { TextButton(onClick = { picked = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Tag(text: String, modifier: Modifier, color: Color) {
    Text(
        text,
        modifier.padding(10.dp).clip(RoundedCornerShape(50)).background(color)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
    )
}
