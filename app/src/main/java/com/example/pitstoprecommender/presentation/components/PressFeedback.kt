package com.example.pitstoprecommender.presentation.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.PaddingValues

/** Dim overlay shown while a control is pressed. */
private val PressDimColor = Color.Black.copy(alpha = 0.14f)

@Composable
fun rememberPressSource(): MutableInteractionSource = remember { MutableInteractionSource() }

/** Darkens the content while [src] reports a press. Disabled controls never report a press. */
@Composable
fun Modifier.pressDim(src: InteractionSource): Modifier {
    val pressed = src.collectIsPressedAsState()
    return drawWithContent {
        drawContent()
        if (pressed.value) drawRect(PressDimColor)
    }
}

/** Replacement for `clickable { }` with the press dim. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = rememberPressSource()
    return pressDim(src).clickable(
        interactionSource = src,
        indication = LocalIndication.current,
        enabled = enabled,
        onClick = onClick,
    )
}

/** Replacement for `selectable(...)` with the press dim. */
@Composable
fun Modifier.pressableSelectable(selected: Boolean, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = rememberPressSource()
    return pressDim(src).selectable(
        selected = selected,
        enabled = enabled,
        interactionSource = src,
        indication = LocalIndication.current,
        onClick = onClick,
    )
}

@Composable
fun DimButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val src = rememberPressSource()
    Button(
        onClick = onClick,
        modifier = modifier.pressDim(src),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = src,
        content = content,
    )
}

@Composable
fun DimOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val src = rememberPressSource()
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.pressDim(src),
        enabled = enabled,
        shape = shape,
        colors = colors,
        border = border,
        contentPadding = contentPadding,
        interactionSource = src,
        content = content,
    )
}

@Composable
fun DimTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    content: @Composable RowScope.() -> Unit,
) {
    val src = rememberPressSource()
    TextButton(
        onClick = onClick,
        modifier = modifier.pressDim(src),
        enabled = enabled,
        colors = colors,
        interactionSource = src,
        content = content,
    )
}

@Composable
fun DimIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    content: @Composable () -> Unit,
) {
    val src = rememberPressSource()
    IconButton(
        onClick = onClick,
        modifier = modifier.pressDim(src),
        enabled = enabled,
        colors = colors,
        interactionSource = src,
        content = content,
    )
}