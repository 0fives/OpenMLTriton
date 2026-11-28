package au.openmltriton.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Colours modelled on Apple's system palette. */
data class Palette(
    val dark: Boolean, val bg: Color, val card: Color, val fill: Color, val text: Color, val secondary: Color,
    val line: Color, val blue: Color, val green: Color, val orange: Color, val red: Color, val sidebar: Color,
)

val Light = Palette(false, Color(0xFFF2F2F7), Color.White, Color(0xFFE9E9EF), Color(0xFF0B0B0C), Color(0xFF6C6C72),
    Color(0xFFE0E0E5), Color(0xFF007AFF), Color(0xFF248A3D), Color(0xFFC9610A), Color(0xFFD70015), Color(0xFFFBFBFD))
val Dark = Palette(true, Color(0xFF000000), Color(0xFF1C1C1E), Color(0xFF2C2C2E), Color(0xFFFFFFFF), Color(0xFF98989F),
    Color(0xFF38383A), Color(0xFF0A84FF), Color(0xFF30D158), Color(0xFFFF9F0A), Color(0xFFFF453A), Color(0xFF111113))

val LocalPalette = staticCompositionLocalOf { Light }
val colors: Palette @Composable get() = LocalPalette.current

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val scheme = if (dark) darkColorScheme(primary = p.blue, surface = p.card, background = p.bg, onSurface = p.text)
    else lightColorScheme(primary = p.blue, surface = p.card, background = p.bg, onSurface = p.text)
    MaterialTheme(colorScheme = scheme) { CompositionLocalProvider(LocalPalette provides p, content = content) }
}

@Composable
fun Label(text: String, size: Int = 16, color: Color = colors.text, weight: FontWeight = FontWeight.Normal,
          modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color = color, fontSize = size.sp, fontWeight = weight, lineHeight = (size * 1.3).sp,
        maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
fun Secondary(text: String, size: Int = 14, modifier: Modifier = Modifier) = Label(text, size, colors.secondary, modifier = modifier)

/** A page with an iOS-style large title. */
@Composable
fun Page(title: String, subtitle: String = "", scroll: Boolean = true, actions: @Composable RowScope.() -> Unit = {},
         content: @Composable ColumnScope.() -> Unit) {
    val base = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
    Column(Modifier.fillMaxWidth()) {
        Row(base.padding(top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Label(title, 30, weight = FontWeight.Bold, lines = 1)
                if (subtitle.isNotEmpty()) Secondary(subtitle)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
        Column(if (scroll) base.verticalScroll(rememberScrollState()).padding(bottom = 24.dp) else base.padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    var m = modifier.shadow(if (colors.dark) 0.dp else 1.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(colors.card)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(16.dp), content = content)
}

enum class Kind { FILLED, TINTED, DANGER }

@Composable
fun Button(text: String, modifier: Modifier = Modifier, kind: Kind = Kind.TINTED, enabled: Boolean = true, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val accent = if (kind == Kind.DANGER) colors.red else colors.blue
    val back = if (kind == Kind.FILLED) accent else accent.copy(alpha = 0.14f)
    Box(modifier.alpha(if (!enabled) 0.4f else if (pressed) 0.65f else 1f).clip(RoundedCornerShape(12.dp)).background(back)
        .clickable(press, null, enabled, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center) {
        Label(text, 16, if (kind == Kind.FILLED) Color.White else accent, FontWeight.SemiBold, lines = 1)
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(11.dp)).background(colors.fill).padding(3.dp)) {
        options.forEachIndexed { i, text ->
            val on = i == selected
            Box(Modifier.weight(1f, fill = false).widthIn(min = 84.dp).shadow(if (on) 1.dp else 0.dp, RoundedCornerShape(9.dp))
                .clip(RoundedCornerShape(9.dp)).background(if (on) (if (colors.dark) Color(0xFF636366) else Color.White) else Color.Transparent)
                .clickable { onSelect(i) }.heightIn(min = 40.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Label(text, 15, weight = if (on) FontWeight.SemiBold else FontWeight.Normal, lines = 1)
            }
        }
    }
}

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val track by animateColorAsState(if (on) colors.green else colors.fill, label = "track")
    val x by animateDpAsState(if (on) 22.dp else 0.dp, label = "knob")
    Box(Modifier.size(54.dp, 32.dp).clip(CircleShape).background(track).clickable { onChange(!on) }.padding(2.dp)) {
        Box(Modifier.offset(x = x).size(28.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}

/** A settings-style row: text on the left, a control or value on the right. */
@Composable
fun ListRow(title: String, detail: String = "", onClick: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    var m: Modifier = Modifier.fillMaxWidth()
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.heightIn(min = 52.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Label(title, 17)
            if (detail.isNotEmpty()) Secondary(detail)
        }
        trailing()
    }
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))

@Composable
fun Stat(label: String, value: String, unit: String = "", modifier: Modifier = Modifier, size: Int = 30, tint: Color = colors.text) {
    Card(modifier) {
        Secondary(label, 13)
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Label(value, size, tint, FontWeight.SemiBold, lines = 1)
            if (unit.isNotEmpty()) { Spacer(Modifier.width(4.dp)); Label(unit, 13, colors.secondary, modifier = Modifier.padding(bottom = 3.dp), lines = 1) }
        }
    }
}

/** Equal-width cards laid out in rows of [columns]. */
@Composable
fun <T> Grid(items: List<T>, columns: Int, cell: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { cell(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun Field(label: String, value: String, modifier: Modifier = Modifier, number: Boolean = false, lines: Int = 1, onChange: (String) -> Unit) {
    Column(modifier) {
        Secondary(label, 13)
        Spacer(Modifier.height(4.dp))
        BasicTextField(value, onChange, singleLine = lines == 1, minLines = lines,
            textStyle = TextStyle(color = colors.text, fontSize = 17.sp), cursorBrush = SolidColor(colors.blue),
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.fill).padding(horizontal = 12.dp, vertical = 12.dp))
    }
}

@Composable
fun Sheet(title: String, onDismiss: () -> Unit, confirm: String? = "Save", danger: Boolean = false, enabled: Boolean = true,
          onConfirm: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(20.dp).widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.card).padding(20.dp)) {
            Label(title, 21, weight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                Button(if (confirm == null) "Close" else "Cancel", onClick = onDismiss)
                if (confirm != null) Button(confirm, kind = if (danger) Kind.DANGER else Kind.FILLED, enabled = enabled, onClick = onConfirm)
            }
        }
    }
}
