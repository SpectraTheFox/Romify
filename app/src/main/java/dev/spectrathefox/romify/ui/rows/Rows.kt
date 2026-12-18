package dev.spectrathefox.romify.ui.rows

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.spectrathefox.romify.input.GamepadAction
import dev.spectrathefox.romify.ui.components.ArmedTextField
import dev.spectrathefox.romify.ui.components.SectionTitle
import dev.spectrathefox.romify.ui.components.tap
import dev.spectrathefox.romify.ui.glass.glass
import dev.spectrathefox.romify.ui.state.AppController
import dev.spectrathefox.romify.ui.state.PageTarget
import dev.spectrathefox.romify.ui.theme.Romify
import kotlin.math.roundToInt

/** One line of a settings-style page. Every page in the app is a list of these, so the d-pad works the same everywhere. */
sealed interface UiRow {
    val key: String
    val focusable: Boolean get() = true
}

data class HeaderRow(val title: String, override val key: String = "h:$title") : UiRow {
    override val focusable get() = false
}

data class InfoRow(
    val title: String,
    val subtitle: String? = null,
    val icon: ImageVector? = null,
    val tint: Color? = null,
    override val key: String = "i:$title",
) : UiRow {
    override val focusable get() = false
}

data class NavRow(
    val title: String,
    val subtitle: String? = null,
    val icon: ImageVector? = null,
    val trailing: String? = null,
    val checked: Boolean = false,
    override val key: String = "n:$title",
    val onClick: () -> Unit,
) : UiRow

data class ActionRow(
    val title: String,
    val icon: ImageVector? = null,
    val style: Style = Style.Normal,
    val enabled: Boolean = true,
    val subtitle: String? = null,
    override val key: String = "a:$title",
    val onClick: () -> Unit,
) : UiRow {
    enum class Style { Normal, Primary, Destructive }
}

data class ToggleRow(
    val title: String,
    val checked: Boolean,
    val subtitle: String? = null,
    override val key: String = "t:$title",
    val onChange: (Boolean) -> Unit,
) : UiRow

data class SliderRow(
    val title: String,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    /** Step for d-pad adjustment; also snaps touch input when [snap] is set. */
    val step: Float,
    val snap: Boolean = false,
    val format: (Float) -> String = { "%.2f".format(it) },
    override val key: String = "s:$title",
    val onChange: (Float) -> Unit,
) : UiRow

data class ChoiceRow(
    val title: String,
    val options: List<String>,
    val selected: Int,
    override val key: String = "c:$title",
    val onSelect: (Int) -> Unit,
) : UiRow

data class TextRow(
    val label: String,
    val value: String,
    val placeholder: String = "",
    val password: Boolean = false,
    val keyboard: KeyboardType = KeyboardType.Text,
    override val key: String = "x:$label",
    val onChange: (String) -> Unit,
) : UiRow

data class SwatchRow(
    val colors: List<Color>,
    val selected: Int,
    /** Index == colors.size means "custom". */
    val showCustom: Boolean = true,
    val customColor: Color? = null,
    override val key: String = "sw",
    val onSelect: (Int) -> Unit,
) : UiRow

data class CustomRow(
    override val key: String,
    override val focusable: Boolean = false,
    val onConfirm: (() -> Unit)? = null,
    val onLeft: (() -> Unit)? = null,
    val onRight: (() -> Unit)? = null,
    val content: @Composable (focused: Boolean) -> Unit,
) : UiRow

/**
 * Renders [rows] with a title bar. Gamepad actions for [target] move a focus highlight through the
 * focusable rows; touch works as normal.
 */
@Composable
fun RowsPage(
    controller: AppController,
    target: PageTarget,
    pageKey: String,
    title: String?,
    rows: List<UiRow>,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    /** What B does; defaults to [onBack]. Lets a page handle back without showing a back button. */
    backHandler: (() -> Unit)? = onBack,
) {
    val currentRows by rememberUpdatedState(rows)
    val currentBack by rememberUpdatedState(backHandler)
    // Focus is tracked by row key so it stays put when rows appear or disappear (e.g. an error line).
    // Remembered per page in the controller, so coming back to a page restores the row you left.
    var focusedKey by remember(pageKey) {
        mutableStateOf(controller.rowFocusMemory[pageKey] ?: rows.firstOrNull { it.focusable }?.key)
    }
    val focused = rows.indexOfFirst { it.key == focusedKey && it.focusable }
        .takeIf { it >= 0 } ?: rows.indexOfFirst { it.focusable }.coerceAtLeast(0)
    val currentFocused by rememberUpdatedState(focused)
    SideEffect { rows.getOrNull(focused)?.let { controller.rowFocusMemory[pageKey] = it.key } }
    val headerOffset = if (header != null) 1 else 0
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (focused + headerOffset - 2).coerceAtLeast(0))
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var armedKey by remember(pageKey) { mutableStateOf<String?>(null) }
    var editingText by remember(pageKey) { mutableStateOf(false) }
    LaunchedEffect(focused) {
        val visible = listState.layoutInfo.visibleItemsInfo
        val item = focused + headerOffset
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (item <= first || item >= last) listState.animateScrollToItem((item - 2).coerceAtLeast(0))
    }

    fun move(delta: Int) {
        val list = currentRows
        val start = currentFocused
        var i = start
        repeat(kotlin.math.abs(delta)) {
            var j = i + if (delta > 0) 1 else -1
            while (j in list.indices && !list[j].focusable) j += if (delta > 0) 1 else -1
            if (j in list.indices) i = j
        }
        if (i != start) {
            focusManager.clearFocus()
            focusedKey = list[i].key
        }
    }

    LaunchedEffect(pageKey, target) {
        controller.pageInput(target).collect { action ->
            val row = currentRows.getOrNull(currentFocused)
            when (action) {
                GamepadAction.UP -> move(-1)
                GamepadAction.DOWN -> move(1)
                GamepadAction.PAGE_UP -> move(-5)
                GamepadAction.PAGE_DOWN -> move(5)
                GamepadAction.LEFT, GamepadAction.RIGHT -> {
                    val dir = if (action == GamepadAction.RIGHT) 1 else -1
                    when (row) {
                        is SliderRow -> row.onChange((row.value + dir * row.step).coerceIn(row.range.start, row.range.endInclusive))
                        is ChoiceRow -> row.onSelect((row.selected + dir).mod(row.options.size))
                        is ToggleRow -> row.onChange(dir > 0)
                        is SwatchRow -> {
                            val n = row.colors.size + if (row.showCustom) 1 else 0
                            row.onSelect((row.selected.coerceAtLeast(0) + dir).mod(n))
                        }
                        is CustomRow -> (if (dir > 0) row.onRight else row.onLeft)?.invoke()
                        else -> Unit
                    }
                }
                GamepadAction.CONFIRM -> when (row) {
                    is NavRow -> row.onClick()
                    is ActionRow -> if (row.enabled) row.onClick()
                    is ToggleRow -> row.onChange(!row.checked)
                    is ChoiceRow -> row.onSelect((row.selected + 1) % row.options.size)
                    is TextRow -> armedKey = row.key
                    is CustomRow -> row.onConfirm?.invoke()
                    else -> Unit
                }
                GamepadAction.BACK -> if (editingText) {
                    // First B just closes the keyboard.
                    focusManager.clearFocus()
                    keyboard?.hide()
                } else currentBack?.invoke()
                else -> Unit
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        if (title != null || onBack != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 18.dp, top = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    Box(
                        Modifier.size(40.dp).glass(cornerRadius = 20.dp).clip(CircleShape).tap { onBack() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Romify.colors.text, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(12.dp))
                }
                if (title != null) Text(title, style = MaterialTheme.typography.headlineSmall, color = Romify.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (header != null) item(key = "__header") { header() }
            itemsIndexed(rows, key = { _, r -> r.key }) { index, row ->
                val isFocused = index == focused && row.focusable
                val select = { if (row.focusable) { focusedKey = row.key } }
                RowView(
                    row, isFocused, select, controller,
                    armed = armedKey == row.key,
                    onArm = { armedKey = row.key },
                    onDisarm = { if (armedKey == row.key) armedKey = null },
                    onEditing = { editingText = it },
                )
            }
        }
    }
}

@Composable
private fun RowView(
    row: UiRow,
    focused: Boolean,
    select: () -> Unit,
    controller: AppController,
    armed: Boolean,
    onArm: () -> Unit,
    onDisarm: () -> Unit,
    onEditing: (Boolean) -> Unit,
) {
    val colors = Romify.colors
    when (row) {
        is HeaderRow -> SectionTitle(row.title, Modifier.padding(start = 6.dp, top = 12.dp, bottom = 2.dp))
        is InfoRow -> Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            row.icon?.let {
                Icon(it, null, tint = row.tint ?: colors.textSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            Column {
                Text(row.title, color = row.tint ?: colors.text, style = MaterialTheme.typography.bodyLarge)
                row.subtitle?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall) }
            }
        }
        is NavRow -> RowShell(focused, onClick = { select(); row.onClick() }) {
            row.icon?.let { LeadingIcon(it) }
            Column(Modifier.weight(1f)) {
                Text(row.title, color = colors.text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                row.subtitle?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            if (row.checked) Icon(Icons.Rounded.Check, null, tint = colors.accent, modifier = Modifier.size(22.dp))
            row.trailing?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.textTertiary)
        }
        is ActionRow -> {
            val fg = when (row.style) {
                ActionRow.Style.Primary -> colors.onAccent
                ActionRow.Style.Destructive -> colors.danger
                ActionRow.Style.Normal -> colors.accent
            }.let { if (row.enabled) it else it.copy(alpha = 0.4f) }
            RowShell(
                focused,
                onClick = { select(); if (row.enabled) row.onClick() },
                fill = if (row.style == ActionRow.Style.Primary) colors.accent.copy(alpha = if (row.enabled) 0.9f else 0.35f) else null,
                centered = row.style == ActionRow.Style.Primary,
            ) {
                row.icon?.let { Icon(it, null, tint = fg, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(10.dp)) }
                Column(if (row.style == ActionRow.Style.Primary) Modifier else Modifier.weight(1f)) {
                    Text(row.title, color = fg, style = MaterialTheme.typography.titleMedium)
                    row.subtitle?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        is ToggleRow -> RowShell(focused, onClick = { select(); row.onChange(!row.checked) }) {
            Column(Modifier.weight(1f)) {
                Text(row.title, color = colors.text, style = MaterialTheme.typography.bodyLarge)
                row.subtitle?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall) }
            }
            Switch(
                checked = row.checked,
                onCheckedChange = { select(); row.onChange(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = colors.accent, checkedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.15f), uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Color.White.copy(alpha = 0.8f)),
            )
        }
        is SliderRow -> RowShell(focused, onClick = select, vertical = true) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(row.title, color = colors.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(row.format(row.value), color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
                }
                val stepsCount = if (row.snap) (((row.range.endInclusive - row.range.start) / row.step).roundToInt() - 1).coerceAtLeast(0) else 0
                Slider(
                    value = row.value.coerceIn(row.range.start, row.range.endInclusive),
                    onValueChange = { select(); row.onChange(it) },
                    valueRange = row.range,
                    steps = stepsCount,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = colors.accent, inactiveTrackColor = Color.White.copy(alpha = 0.18f), activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
                    modifier = Modifier.height(32.dp),
                )
            }
        }
        is ChoiceRow -> RowShell(focused, onClick = { select(); row.onSelect((row.selected + 1) % row.options.size) }) {
            Text(row.title, color = colors.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronLeft, "Previous", tint = colors.textTertiary, modifier = Modifier.size(22.dp).tap { select(); row.onSelect((row.selected - 1).mod(row.options.size)) })
            Text(
                row.options.getOrElse(row.selected) { "" },
                color = colors.accent,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Icon(Icons.Rounded.ChevronRight, "Next", tint = colors.textTertiary, modifier = Modifier.size(22.dp).tap { select(); row.onSelect((row.selected + 1) % row.options.size) })
        }
        is TextRow -> RowShell(focused, onClick = { select(); onArm() }, vertical = true) {
            Column(Modifier.fillMaxWidth()) {
                Text(row.label, color = colors.textSecondary, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Box {
                    if (row.value.isEmpty()) Text(row.placeholder, color = colors.textTertiary, style = MaterialTheme.typography.bodyLarge)
                    ArmedTextField(
                        value = row.value,
                        onValueChange = row.onChange,
                        armed = armed,
                        onArm = { select(); onArm() },
                        onDisarm = onDisarm,
                        textStyle = TextStyle(color = colors.text, fontSize = 16.sp),
                        cursorBrush = SolidColor(colors.accent),
                        visualTransformation = if (row.password) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (row.password) KeyboardType.Password else row.keyboard,
                            imeAction = ImeAction.Done,
                            autoCorrectEnabled = false,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        onFocus = {
                            if (it) select()
                            controller.setTextInputActive(it)
                            onEditing(it)
                        },
                    )
                }
            }
        }
        is SwatchRow -> RowShell(focused, onClick = select, vertical = true) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                itemsIndexed(row.colors) { i, c ->
                    Swatch(c, selected = i == row.selected) { select(); row.onSelect(i) }
                }
                if (row.showCustom) item {
                    val i = row.colors.size
                    Swatch(row.customColor ?: Color.White, selected = i == row.selected, custom = true) { select(); row.onSelect(i) }
                }
            }
        }
        is CustomRow -> if (row.focusable) {
            RowShell(focused, onClick = { select(); row.onConfirm?.invoke() }, vertical = true) { row.content(focused) }
        } else row.content(false)
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, custom: Boolean = false, onClick: () -> Unit) {
    val ring by animateColorAsState(if (selected) Color.White else Color.Transparent, label = "ring")
    Box(
        Modifier
            .size(40.dp)
            .border(2.5.dp, ring, CircleShape)
            .padding(4.dp)
            .clip(CircleShape)
            .background(
                if (custom) androidx.compose.ui.graphics.Brush.sweepGradient(
                    listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                ) else androidx.compose.ui.graphics.SolidColor(color)
            )
            .tap(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (custom) Box(Modifier.size(18.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun LeadingIcon(icon: ImageVector) {
    Box(
        Modifier.size(32.dp).background(Romify.colors.accent.copy(alpha = 0.22f), RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Romify.colors.accent, modifier = Modifier.size(20.dp)) }
    Spacer(Modifier.width(12.dp))
}

@Composable
private fun RowShell(
    focused: Boolean,
    onClick: () -> Unit,
    fill: Color? = null,
    vertical: Boolean = false,
    centered: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .glass(cornerRadius = 16.dp, emphasis = if (focused) 1f else 0f, accentRim = focused)
            .then(if (fill != null) Modifier.background(fill, RoundedCornerShape(16.dp)) else Modifier)
            .clip(RoundedCornerShape(16.dp))
            .tap(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (vertical) 10.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.spacedBy(10.dp),
        content = content,
    )
}
