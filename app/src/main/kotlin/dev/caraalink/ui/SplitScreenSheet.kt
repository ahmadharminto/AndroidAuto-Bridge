package dev.caraalink.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.caraalink.R
import dev.caraalink.aa.AaReconnectBus
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.theme.Dash
import dev.caraalink.web.PanelBackground
import kotlin.concurrent.thread

/** Home screen row for split screen: shows On/Off and opens [SplitScreenSheet]. */
@Composable
fun SplitScreenRow(enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Dash.Tile).border(1.dp, Dash.TileBorder, shape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_devices), contentDescription = null, tint = Dash.Teal)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.split_screen), color = Dash.Text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(
            stringResource(if (enabled) R.string.split_on else R.string.split_off),
            color = Dash.Muted,
            fontSize = 13.sp,
        )
        Spacer(Modifier.width(8.dp))
        Text("→", color = Dash.Teal)
    }
}

/** Split screen on/off and the way to the shortcut manager. Changing it while connected reconnects Android Auto once. */
@Composable
fun SplitScreenSheet(onDismiss: () -> Unit, onOpenShortcuts: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AppSettings.splitEnabled(context)) }
    var refit by remember { mutableStateOf(AppSettings.splitRefit(context)) }
    val set = { on: Boolean ->
        if (on != enabled) {
            enabled = on
            AppSettings.setSplitEnabled(context, on)
            AaReconnectBus.onVideoSettingsChanged?.invoke()
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.clip(shape).background(Dash.Tile).border(1.dp, Dash.TileBorder, shape).padding(20.dp)) {
            Text(stringResource(R.string.split_screen), color = Dash.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.split_body), color = Dash.Muted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Segment(stringResource(R.string.split_off), !enabled, Modifier.weight(1f)) { set(false) }
                Segment(stringResource(R.string.split_on), enabled, Modifier.weight(1f)) { set(true) }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().toggleable(refit, role = Role.Switch) {
                    refit = it
                    AppSettings.setSplitRefit(context, it)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.split_refit), color = Dash.Text)
                    Text(stringResource(R.string.split_refit_body), color = Dash.Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = refit,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(checkedTrackColor = Dash.Teal, uncheckedTrackColor = Dash.Background),
                )
            }
            Spacer(Modifier.height(12.dp))
            var hasBackground by remember { mutableStateOf(PanelBackground.exists(context)) }
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) thread(name = "panel-background") {
                    val ok = PanelBackground.setFrom(context, uri)
                    Handler(Looper.getMainLooper()).post { hasBackground = ok || hasBackground }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.split_background), color = Dash.Text, modifier = Modifier.weight(1f))
                TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Text(stringResource(R.string.split_background_choose), color = Dash.Teal, fontWeight = FontWeight.Bold)
                }
                if (hasBackground) TextButton(onClick = { PanelBackground.clear(context); hasBackground = false }) {
                    Text(stringResource(R.string.split_background_remove), color = Dash.Muted)
                }
            }
            Spacer(Modifier.height(4.dp))
            val rowShape = RoundedCornerShape(14.dp)
            Row(
                Modifier.fillMaxWidth().clip(rowShape).background(Dash.Background).border(1.dp, Dash.TileBorder, rowShape)
                    .clickable { onDismiss(); onOpenShortcuts() }.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_tune), contentDescription = null, tint = Dash.Teal)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.split_shortcuts), color = Dash.Text, modifier = Modifier.weight(1f))
                Text("→", color = Dash.Teal)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.split_done), color = Dash.Teal, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.height(44.dp).clip(shape)
            .background(if (selected) Dash.Text else Dash.Background)
            .border(1.dp, Dash.TileBorder, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Color(0xFF0A0E12) else Dash.Muted, fontWeight = FontWeight.Bold)
    }
}
