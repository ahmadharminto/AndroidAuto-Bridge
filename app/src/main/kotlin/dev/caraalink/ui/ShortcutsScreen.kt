package dev.caraalink.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.caraalink.R
import dev.caraalink.shortcuts.Shortcut
import dev.caraalink.shortcuts.ShortcutIcons
import dev.caraalink.shortcuts.ShortcutStore
import dev.caraalink.ui.theme.Dash
import kotlin.concurrent.thread

/** Tile background colours offered in the editor. */
private val SWATCHES = listOf(
    0xFFCC0000, 0xFFE8590C, 0xFFF59F00, 0xFF2B8A3E, 0xFF1A73E8, 0xFF7048E8, 0xFFD6336C, 0xFF343A40,
).map { it.toInt() }

/** The owner's web shortcuts for the car's split-screen panel: add, edit, delete and reorder. */
@Composable
fun ShortcutsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var list by remember { mutableStateOf(ShortcutStore.load(context)) }
    var editing by remember { mutableStateOf<Shortcut?>(null) }
    var adding by remember { mutableStateOf(false) }
    val save = { updated: List<Shortcut> -> list = updated; ShortcutStore.save(context, updated) }

    SubScreen(stringResource(R.string.shortcuts_title), onBack) {
        list.forEachIndexed { i, s ->
            ShortcutRow(
                s,
                canUp = i > 0,
                canDown = i < list.lastIndex,
                onUp = { save(list.toMutableList().apply { add(i - 1, removeAt(i)) }) },
                onDown = { save(list.toMutableList().apply { add(i + 1, removeAt(i)) }) },
                onEdit = { editing = s },
                onDelete = {
                    ShortcutIcons.delete(context, s.iconFile)
                    save(list.filter { it.id != s.id })
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.padding(horizontal = 16.dp)) { GlowButton(stringResource(R.string.shortcuts_add), { adding = true }) }
        Text(
            stringResource(R.string.shortcuts_hint),
            color = Dash.Muted, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }

    val current = editing
    if (adding || current != null) {
        ShortcutEditor(
            initial = current,
            onDismiss = { adding = false; editing = null },
            onSave = { saved, fetchIcon ->
                val updated = if (current == null) list + saved else list.map { if (it.id == saved.id) saved else it }
                if (current != null && current.iconFile != saved.iconFile) ShortcutIcons.delete(context, current.iconFile)
                save(updated)
                adding = false
                editing = null
                if (fetchIcon) thread(name = "shortcut-icon") {
                    val icon = ShortcutIcons.fetch(context, saved.url) ?: return@thread
                    val latest = ShortcutStore.load(context)
                    if (latest.none { it.id == saved.id && it.iconFile == null }) { ShortcutIcons.delete(context, icon); return@thread }
                    val withIcon = latest.map { if (it.id == saved.id) it.copy(iconFile = icon) else it }
                    ShortcutStore.save(context, withIcon)
                    android.os.Handler(android.os.Looper.getMainLooper()).post { list = withIcon }
                }
            },
        )
    }
}

@Composable
private fun ShortcutRow(
    s: Shortcut,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(shape).background(Dash.Tile)
            .border(1.dp, Dash.TileBorder, shape).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShortcutIcon(s.name, s.iconFile, s.bgColor, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, color = Dash.Text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.url, color = Dash.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column {
            SmallAction("▲", enabled = canUp, label = stringResource(R.string.shortcut_move_up), onClick = onUp)
            SmallAction("▼", enabled = canDown, label = stringResource(R.string.shortcut_move_down), onClick = onDown)
        }
        TextButton(onClick = onEdit) { Text(stringResource(R.string.shortcut_edit), color = Dash.Teal) }
        TextButton(onClick = onDelete) { Text(stringResource(R.string.shortcut_delete), color = Dash.Amber) }
    }
}

@Composable
private fun SmallAction(glyph: String, enabled: Boolean, label: String, onClick: () -> Unit) {
    Text(
        glyph,
        color = if (enabled) Dash.Teal else Color(0xFF34444A),
        fontSize = 14.sp,
        modifier = Modifier.clickable(enabled = enabled, onClickLabel = label, onClick = onClick).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** The tile's icon: the saved picture on its colour, or the name's letters. */
@Composable
fun ShortcutIcon(name: String, iconFile: String?, bgColor: Int, size: Dp) {
    val context = LocalContext.current
    val bitmap = remember(iconFile) {
        iconFile?.let { BitmapFactory.decodeFile(ShortcutIcons.file(context, it).path)?.asImageBitmap() }
    }
    val shape = RoundedCornerShape(size / 4)
    Box(Modifier.size(size).clip(shape).background(Color(bgColor)), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.size(size * 0.75f))
        } else {
            Text(ShortcutStore.letterFor(name), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.36f).sp)
        }
    }
}

/**
 * Add or edit one shortcut. [onSave] gets the shortcut and whether its icon should still be
 * fetched from the site in the background (a new one whose icon wasn't chosen here).
 */
@Composable
private fun ShortcutEditor(initial: Shortcut?, onDismiss: () -> Unit, onSave: (Shortcut, Boolean) -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var iconFile by remember { mutableStateOf(initial?.iconFile) }
    var bg by remember { mutableStateOf(initial?.bgColor ?: SWATCHES[4]) }
    var iconChosen by remember { mutableStateOf(initial != null) }
    var iconTouched by remember { mutableStateOf(false) }
    var fetching by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var nameError by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf(false) }
    val fetchFailed = stringResource(R.string.shortcut_icon_failed)
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    /** Replaces the icon being edited, deleting the previous one unless it's the saved shortcut's. */
    val setIcon = { file: String? ->
        if (iconFile != null && iconFile != initial?.iconFile) ShortcutIcons.delete(context, iconFile)
        iconFile = file
        iconChosen = true
        iconTouched = true
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) thread(name = "shortcut-pick") {
            val file = ShortcutIcons.fromPicked(context, uri)
            main.post { if (file != null) setIcon(file) }
        }
    }
    val cancel = {
        if (iconFile != null && iconFile != initial?.iconFile) ShortcutIcons.delete(context, iconFile)
        onDismiss()
    }

    Dialog(onDismissRequest = cancel) {
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.clip(shape).background(Dash.Tile).border(1.dp, Dash.TileBorder, shape).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShortcutIcon(name.ifBlank { "?" }, iconFile, bg, 56.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    if (fetching) stringResource(R.string.shortcut_icon_fetching) else status ?: "",
                    color = Dash.Muted, fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            Field(name, { name = it; nameError = false }, stringResource(R.string.shortcut_name),
                if (nameError) stringResource(R.string.shortcut_name_error) else null)
            Field(url, { url = it; urlError = false }, stringResource(R.string.shortcut_url),
                if (urlError) stringResource(R.string.shortcut_url_error) else null)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    val normalized = ShortcutStore.normalizeUrl(url)
                    if (normalized == null) { urlError = true; return@TextButton }
                    fetching = true
                    status = null
                    thread(name = "shortcut-icon") {
                        val file = ShortcutIcons.fetch(context, normalized)
                        main.post {
                            fetching = false
                            if (file != null) setIcon(file) else { setIcon(null); status = fetchFailed }
                        }
                    }
                }) { Text(stringResource(R.string.shortcut_icon_site), color = Dash.Teal) }
                TextButton(onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(stringResource(R.string.shortcut_icon_picture), color = Dash.Teal) }
                TextButton(onClick = { setIcon(null); status = null }) { Text(stringResource(R.string.shortcut_icon_letter), color = Dash.Teal) }
            }
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SWATCHES.forEach { c ->
                    Box(
                        Modifier.size(26.dp).clip(CircleShape).background(Color(c))
                            .border(if (c == bg) 2.dp else 0.dp, Dash.Text, CircleShape)
                            .clickable { bg = c },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = cancel) { Text(stringResource(R.string.shortcut_cancel), color = Dash.Muted) }
                TextButton(enabled = !fetching, onClick = {
                    val normalized = ShortcutStore.normalizeUrl(url)
                    nameError = name.isBlank()
                    urlError = normalized == null
                    if (nameError || normalized == null) return@TextButton
                    val urlChanged = initial != null && initial.url != normalized
                    // A default keeps fetching its own icon until the owner picks one (or the letter) here.
                    val saved = Shortcut(initial?.id ?: ShortcutStore.newId(), name.trim(), normalized, iconFile, bg,
                        autoIcon = initial?.autoIcon == true && !iconTouched)
                    // Fetch in the background when nothing was chosen for a new shortcut, or the address changed under a site icon.
                    val fetch = iconFile == null && (!iconChosen || (urlChanged && initial?.iconFile != null))
                    onSave(saved, fetch)
                }) { Text(stringResource(R.string.shortcut_save), color = Dash.Teal, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, error: String?) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Dash.Text, unfocusedTextColor = Dash.Text,
            focusedBorderColor = Dash.Teal, unfocusedBorderColor = Dash.TileBorder,
            focusedLabelColor = Dash.Teal, unfocusedLabelColor = Dash.Muted, cursorColor = Dash.Teal,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
