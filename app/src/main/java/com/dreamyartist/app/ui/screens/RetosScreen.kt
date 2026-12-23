package com.dreamyartist.app.ui.screens

import android.app.Application
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.dreamyartist.app.core.DreamySupabase
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Serializable data class Repo(val id: String, val label: String)

@Serializable data class Reto(
    val id: String,
    val title: String,
    val description: String? = null,
    val reward: Int = 0,
    val deadline: String? = null,
    @SerialName("image_url") val image: String? = null,
    @SerialName("external_url") val link: String? = null,
    val repositories: List<Repo>? = null,
) {
    val end get() = deadline?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }
    val expired get() = end?.isBefore(OffsetDateTime.now()) == true
    val endText get() = end?.atZoneSameInstant(ZoneId.systemDefault())
        ?.format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")) ?: "Sin límite"
}

@Serializable data class Part(
    val id: String,
    @SerialName("activity_id") val activityId: String,
    @SerialName("user_id") val userId: String,
    val status: String,
    @SerialName("submission_url") val url: String? = null,
    @SerialName("repository_submissions") val repos: Map<String, String>? = null,
)

private val statusNames = mapOf("confirmed" to "Confirmado", "submitted" to "Entregado", "completed" to "Completado")

class RetosViewModel(app: Application) : AndroidViewModel(app) {
    private val db = DreamySupabase.client
    private val uid get() = db.auth.currentUserOrNull()!!.id
    var retos by mutableStateOf(emptyList<Reto>())
    var parts by mutableStateOf(emptyList<Part>())
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    init { run(null) {} }

    fun mine(reto: String) = parts.find { it.activityId == reto && it.userId == uid }

    private fun run(done: String?, action: suspend () -> Unit) = viewModelScope.launch {
        busy = true
        message = null
        runCatching {
            action()
            retos = db.from("activities").select().decodeList<Reto>().sortedBy { it.expired }
            parts = db.from("participations").select().decodeList()
        }.onSuccess { message = done }
            .onFailure { message = "No se pudo completar. Revisa tu conexión e intenta de nuevo." }
        busy = false
    }

    fun confirm(reto: Reto) = run("Participación confirmada") {
        db.from("participations").insert(buildJsonObject {
            put("activity_id", reto.id); put("user_id", uid); put("status", "confirmed")
        })
    }

    fun cancel(part: Part) = run("Participación cancelada") {
        db.from("participations").delete { filter { eq("id", part.id) } }
    }

    // Se sube el archivo original, sin recomprimir
    fun submit(reto: Reto, repo: Repo?, uri: Uri) = run("¡Dibujo entregado!") {
        val resolver = getApplication<Application>().contentResolver
        val mime = resolver.getType(uri) ?: "image/png"
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "png"
        val bytes = resolver.openInputStream(uri)!!.use { it.readBytes() }
        val folder = repo?.let { "${it.id}/" }.orEmpty()
        val path = "$uid/${reto.id}/$folder${System.currentTimeMillis()}.$ext"
        val bucket = db.storage.from("submissions")
        bucket.upload(path, bytes) { contentType = ContentType.parse(mime) }
        // Se consulta de nuevo para no pisar entregas hechas desde la web
        val old = db.from("participations").select {
            filter { eq("activity_id", reto.id); eq("user_id", uid) }
        }.decodeList<Part>().firstOrNull()
        val url = bucket.publicUrl(path)
        val data = buildJsonObject {
            put("status", if (old?.status == "completed") "completed" else "submitted")
            put("submission_url", url)
            if (repo != null) {
                put("repository_id", repo.id)
                put("repository_submissions", buildJsonObject {
                    old?.repos?.forEach { (k, v) -> put(k, v) }
                    put(repo.id, url)
                })
            }
            if (old == null) { put("activity_id", reto.id); put("user_id", uid) }
        }
        if (old == null) db.from("participations").insert(data)
        else db.from("participations").update(data) { filter { eq("id", old.id) } }
    }
}

@Composable
fun RetosScreen(userId: String, vm: RetosViewModel = viewModel(key = "retos-$userId")) {
    var openId by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf<String?>(null) }

    AnimatedContent(openId, label = "reto", transitionSpec = {
        (slideInVertically { it / 6 } + fadeIn()) togetherWith fadeOut()
    }) { id ->
        val open = vm.retos.find { it.id == id }
        if (open != null) {
            BackHandler { openId = null }
            Detail(open, vm) { openId = null }
        } else Column(Modifier.fillMaxSize()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("") + statusNames.keys) { key ->
                    FilterChip(filter.orEmpty() == key, { filter = key.ifEmpty { null } }, { Text(statusNames[key] ?: "Todos") })
                }
            }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            vm.message?.let { Text(it, Modifier.padding(16.dp)) }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(vm.retos.filter { filter == null || vm.mine(it.id)?.status == filter }, key = { it.id }) { reto ->
                    Card(Modifier.fillMaxWidth().clickable { vm.message = null; openId = reto.id }, shape = RoundedCornerShape(28.dp)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("🐼 ${reto.reward}" + if (reto.expired) "  ·  Finalizado" else "")
                            Text(reto.title, style = MaterialTheme.typography.titleLarge)
                            Text(reto.description.orEmpty(), maxLines = 3)
                            Text("Límite: ${reto.endText} · ${vm.parts.count { it.activityId == reto.id }} participantes")
                            vm.mine(reto.id)?.let { Text("✓ ${statusNames[it.status] ?: it.status}", color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(reto: Reto, vm: RetosViewModel, close: () -> Unit) {
    val part = vm.mine(reto.id)
    val links = LocalUriHandler.current
    var repo by remember { mutableStateOf<Repo?>(null) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) vm.submit(reto, repo, uri)
    }
    fun pick(target: Repo?) {
        repo = target
        picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }
    val canSend = !vm.busy && !reto.expired

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            IconButton(onClick = close) { Icon(Icons.Default.Close, "Cerrar") }
            reto.image?.let { AsyncImage(it, null, Modifier.fillMaxWidth()) }
            Text(reto.title, style = MaterialTheme.typography.headlineSmall)
            Text("🐼 ${reto.reward} · Límite: ${reto.endText}")
            Text(reto.description.orEmpty())
            reto.link?.takeIf { it.startsWith("http") }?.let {
                TextButton(onClick = { runCatching { links.openUri(it) } }) { Text("Abrir enlace") }
            }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            vm.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            if (part == null) Button(onClick = { vm.confirm(reto) }, enabled = canSend) { Text("Confirmar participación") }
            else Text("Estado: ${statusNames[part.status] ?: part.status}")
            if (part?.status == "confirmed") TextButton(onClick = { vm.cancel(part) }, enabled = !vm.busy) { Text("Cancelar participación") }
        }
        if (reto.repositories.isNullOrEmpty()) item {
            part?.url?.let { AsyncImage(it, "Tu entrega", Modifier.fillMaxWidth().height(240.dp)) }
            Button(onClick = { pick(null) }, enabled = canSend) { Text(if (part?.url == null) "Entregar dibujo" else "Cambiar dibujo") }
        } else items(reto.repositories.orEmpty()) { r ->
            val sent = part?.repos?.get(r.id)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(r.label, style = MaterialTheme.typography.titleMedium)
                    sent?.let { AsyncImage(it, r.label, Modifier.fillMaxWidth().height(180.dp)) }
                    OutlinedButton(onClick = { pick(r) }, enabled = canSend) { Text(if (sent == null) "Entregar" else "Cambiar") }
                }
            }
        }
    }
}
