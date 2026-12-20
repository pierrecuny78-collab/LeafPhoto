package com.leafvibe.leafphoto

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Journal de crash lisible : un plantage laisse une trace au lieu de fermer en silence. */
object CrashGuard {
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE).format(Date())
                File(app.filesDir, "crash-journal.txt").appendText(
                    "\n--- $stamp ---\n${error.javaClass.name}: ${error.message}\n" +
                        error.stackTrace.take(12).joinToString("\n") { "  at $it" } + "\n"
                )
            } catch (_: Exception) { }
            previous?.uncaughtException(thread, error)
        }
    }
    fun read(context: Context): String = try {
        File(context.filesDir, "crash-journal.txt").takeIf { it.exists() }?.readText()?.takeLast(6000) ?: ""
    } catch (_: Exception) { "" }
    fun clear(context: Context) { try { File(context.filesDir, "crash-journal.txt").delete() } catch (_: Exception) { } }
}

fun openExternal(context: Context, url: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
} catch (_: Exception) { false }

fun shareText(context: Context, title: String, text: String) {
    try {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, title); putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) { }
}

fun normalizeText(s: String): String {
    val decomposed = java.text.Normalizer.normalize(s.lowercase(Locale.FRANCE), java.text.Normalizer.Form.NFD)
    return decomposed.replace(Regex("\\p{Mn}+"), "").trim()
}

fun matchesQuery(query: String, vararg fields: String): Boolean {
    val q = normalizeText(query); if (q.isEmpty()) return true
    val hay = normalizeText(fields.joinToString(" "))
    return q.split(Regex("\\s+")).all { it in hay }
}

@Composable
fun LeafTheme(primary: Color, dark: Boolean, content: @Composable () -> Unit) {
    val scheme = if (dark) darkColorScheme(primary = primary) else lightColorScheme(primary = primary)
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true,
        trailingIcon = { if (value.isNotEmpty()) TextButton(onClick = { onChange("") }) { Text("Effacer") } }
    )
}

@Composable
fun ChipRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { opt ->
            FilterChip(selected = opt == selected, onClick = { onSelect(opt) }, label = { Text(opt) })
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
fun ActionRow(buttons: List<Pair<String, () -> Unit>>) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        buttons.forEachIndexed { i, (label, action) ->
            if (i == 0) Button(onClick = action) { Text(label) }
            else OutlinedButton(onClick = action) { Text(label) }
        }
    }
}

@Composable
fun ConfirmDialog(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
fun CrashJournalSection(context: Context) {
    var journal by remember { mutableStateOf(CrashGuard.read(context)) }
    var shown by remember { mutableStateOf(false) }
    if (journal.isNotBlank()) {
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Journal de crash : un plantage a été enregistré.", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { shown = !shown }) { Text(if (shown) "Masquer" else "Lire le journal") }
                    TextButton(onClick = { shareText(context, "Journal de crash", journal) }) { Text("Partager") }
                    TextButton(onClick = { CrashGuard.clear(context); journal = "" }) { Text("Effacer") }
                }
                if (shown) Text(journal, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

val LeafPalette = listOf(
    "Vert feuille" to Color(0xFF28734A), "Orange TV" to Color(0xFFE76F51),
    "Violet podcast" to Color(0xFF7B4B94), "Rose photo" to Color(0xFFC2547A),
    "Bleu ciel" to Color(0xFF2E7FB8), "Brun doux" to Color(0xFF9A704B)
)

/** Pagination douce : on ne compose qu'une page à la fois, la liste reste fluide même immense. */
@Composable
fun MoreButton(shown: Int, total: Int, calm: Boolean, onMore: () -> Unit) {
    if (shown < total) {
        OutlinedButton(onClick = onMore, modifier = Modifier.fillMaxWidth()) {
            Text(if (calm) "Afficher la suite ($shown / $total) — mode calme" else "Afficher plus ($shown / $total)")
        }
    }
}

@Composable
fun CalmChip(calm: Boolean, onChange: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !calm, onClick = { onChange(false) }, label = { Text("Fluide") })
        FilterChip(selected = calm, onClick = { onChange(true) }, label = { Text("Mode calme (pages courtes)") })
    }
}
