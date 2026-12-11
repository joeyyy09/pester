package com.harshith.nag.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harshith.nag.R
import com.harshith.nag.engine.Rules
import com.harshith.nag.ui.theme.C
import com.harshith.nag.ui.theme.Grotesk
import com.harshith.nag.ui.theme.T

@Composable
fun Flame(size: Dp = 18.dp, tint: Color = C.Ember) {
    Icon(painterResource(R.drawable.ic_flame), contentDescription = null, tint = tint, modifier = Modifier.size(size))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Card(
    modifier: Modifier = Modifier,
    color: Color = C.S1,
    radius: Dp = 20.dp,
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val click = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = onClick ?: {})
    } else Modifier
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radius))
            .background(color)
            .then(click)
            .padding(padding),
        content = content,
    )
}

@Composable
fun Pill(text: String, bg: Color = C.S2, fg: Color = C.Text, modifier: Modifier = Modifier, icon: (@Composable () -> Unit)? = null) {
    Row(
        modifier.clip(CircleShape).background(bg).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon?.invoke()
        Text(text, style = T.small.copy(color = fg, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
    }
}

@Composable
fun ChoiceChip(text: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(if (selected) C.Ember else Color.Transparent)
            .border(1.5.dp, if (selected) C.Ember else C.Line2, CircleShape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = T.button.copy(fontSize = 14.sp, color = if (selected) C.Bg else if (enabled) C.Text else C.Muted),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, bg: Color = C.Ember, fg: Color = C.Bg, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) bg else C.S3)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = T.button.copy(color = if (enabled) fg else C.Muted, fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, border: Color = C.Line2, fg: Color = C.Text, bg: Color = Color.Transparent, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(BorderStroke(1.5.dp, border), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.button.copy(color = if (enabled) fg else C.Muted), textAlign = TextAlign.Center) }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = T.small.copy(letterSpacing = 0.3.sp), modifier = modifier.padding(top = 8.dp, bottom = 4.dp).semantics { heading() })
}

@Composable
fun TopBar(title: String? = null, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.clip(CircleShape).background(C.S2).size(44.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = C.Text)
        }
        if (title != null) {
            Spacer(Modifier.width(12.dp))
            Text(title, style = T.h3, modifier = Modifier.weight(1f).semantics { heading() })
        } else Spacer(Modifier.weight(1f))
        actions()
    }
}

/** TalkBack summary of a row of day dots, e.g. "Last 7 days: 4 done, 1 missed". Late counts as done. */
fun dayDotsDescription(cells: List<Rules.Cell>): String {
    val done = cells.count { it == Rules.Cell.DONE || it == Rules.Cell.LATE }
    val missed = cells.count { it == Rules.Cell.MISSED }
    val skipped = cells.count { it == Rules.Cell.SKIPPED }
    val parts = listOfNotNull(
        if (done > 0) "$done done" else null,
        if (missed > 0) "$missed missed" else null,
        if (skipped > 0) "$skipped skipped" else null,
    )
    val span = "Last ${cells.size} days"
    return if (parts.isEmpty()) "$span: nothing recorded" else "$span: ${parts.joinToString(", ")}"
}

/** A row of 7 small day dots (oldest → today). Read out as one summary by TalkBack. */
@Composable
fun DayDots(cells: List<Rules.Cell>, size: Dp = 10.dp) {
    val description = dayDotsDescription(cells)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        cells.forEach { CellBox(it, size, 3.dp) }
    }
}

@Composable
fun CellBox(cell: Rules.Cell, size: Dp, radius: Dp) {
    val shape = RoundedCornerShape(radius)
    when (cell) {
        Rules.Cell.DONE -> Box(Modifier.size(size).clip(shape).background(C.Ember))
        Rules.Cell.LATE -> Box(Modifier.size(size).clip(shape).background(C.EmberDeep))
        Rules.Cell.SKIPPED -> Box(Modifier.size(size).clip(shape).background(C.Line2))
        Rules.Cell.MISSED -> Box(Modifier.size(size).border(2.dp, C.Missed, shape))
        Rules.Cell.PENDING -> Box(Modifier.size(size).border(2.dp, C.Ember, shape))
        Rules.Cell.NONE -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Box(Modifier.size(3.dp).clip(CircleShape).background(C.Line2))
        }
    }
}

@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(C.S1).padding(12.dp)) {
        Text(value, style = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = C.Text))
        Text(label, style = T.small.copy(fontSize = 12.sp))
    }
}

@Composable
fun Bar(fraction: Float, color: Color = C.Ember, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(C.Line)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp).clip(CircleShape).background(color))
    }
}
