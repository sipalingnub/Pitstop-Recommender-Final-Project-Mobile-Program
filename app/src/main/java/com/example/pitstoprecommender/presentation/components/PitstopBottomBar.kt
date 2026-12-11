package com.example.pitstoprecommender.presentation.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pitstoprecommender.presentation.theme.PitstopBlue
import com.example.pitstoprecommender.presentation.theme.PitstopColor
import com.example.pitstoprecommender.presentation.theme.PitstopNavy

data class BottomBarTab(
    val label: String,
    val iconRes: Int,
    val selected: Boolean,
    val onClick: () -> Unit,
    val isCenter: Boolean = false,
)

/** Space the portrait bar takes above the navigation bar, including its margin. Screens keep content clear of it. */
val BottomBarInset = 104.dp

/** Space the landscape bar takes from the right edge. Screens keep content clear of it. */
val SideBarInset = 136.dp

/** Set by AppNavigation. Map overlays read these so they stop before the bar. */
val LocalSideBarInset = compositionLocalOf { 0.dp }
val LocalBottomBarInset = compositionLocalOf { 0.dp }

// ---- Portrait: floating glass bar along the bottom ----
private val AreaHeight = 104.dp            // bar area: glass (68dp) + room above it for the centre button + margin
private val BarHeight = 68.dp
private val BarMarginBottom = 8.dp
private val BarHorizontalMargin = 16.dp
private val BarCorner = 26.dp
private val CutoutRadius = 38.dp
private val CutoutCenterY = 4.dp          // centre of the centre button, measured from the top of the glass
private val CenterButtonSize = 64.dp
private val CenterButtonLift = 30.dp

// ---- Landscape: floating glass bar on the right edge ----
private val SideEdgeMargin = 14.dp
private val SideVerticalMargin = 16.dp
private val SideBarWidth = 116.dp
private val SideBarCorner = 32.dp
private val SideItemHeight = 64.dp
private val SideCenterSize = 56.dp
private val SideCutoutRadius = 36.dp
private val GlassWhite: Color get() = PitstopColor.Glass

/** Portrait bar: translucent glass pill with a clear notch for the centre button, which rises above it. */
@Composable
fun PitstopBottomBar(tabs: List<BottomBarTab>, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(AreaHeight)
            .navigationBarsPadding()
            .padding(start = BarHorizontalMargin, end = BarHorizontalMargin, bottom = BarMarginBottom),
    ) {
        // Glass background with the notch cut out. It is its own layer, so the Row below is not clipped.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(BarHeight)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawRoundRect(
                        color = GlassWhite,
                        cornerRadius = CornerRadius(BarCorner.toPx()),
                    )
                    drawCircle(
                        color = Color.Black,
                        radius = CutoutRadius.toPx(),
                        center = Offset(size.width / 2f, CutoutCenterY.toPx()),
                        blendMode = BlendMode.Clear,
                    )
                },
        )
        // Tabs: no layer here, so the centre button can extend above the glass.
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.Bottom,
        ) {
            tabs.forEach { tab ->
                Box(
                    Modifier.weight(1f).height(BarHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    if (tab.isCenter) CenterTab(tab) else SideTab(tab)
                }
            }
        }
    }
}

/**
 * Landscape bar on the right edge: translucent glass with a clear half-circle cut on its left edge.
 * The centre button sits exactly on that edge, centred vertically, so the cut and the button line up.
 */
@Composable
fun PitstopSideBar(tabs: List<BottomBarTab>, modifier: Modifier = Modifier) {
    val center = tabs.firstOrNull { it.isCenter }
    Box(
        modifier
            .fillMaxHeight()
            .width(SideBarInset)
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(end = SideEdgeMargin, top = SideVerticalMargin, bottom = SideVerticalMargin),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(SideBarWidth),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawRoundRect(
                            color = GlassWhite,
                            cornerRadius = CornerRadius(SideBarCorner.toPx()),
                        )
                        drawCircle(
                            color = Color.Black,
                            radius = SideCutoutRadius.toPx(),
                            center = Offset(0f, size.height / 2f),
                            blendMode = BlendMode.Clear,
                        )
                        drawContent()
                    },
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                tabs.forEach { tab ->
                    // The centre slot is left empty here; the button is drawn on the edge below.
                    if (tab.isCenter) Spacer(Modifier.height(SideItemHeight)) else SideItem(tab)
                }
            }
            center?.let { CenterSideButton(it, Modifier.align(Alignment.CenterStart).offset(x = -SideCenterSize / 2)) }
        }
    }
}

@Composable
private fun SideItem(tab: BottomBarTab) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(SideItemHeight)
            .pressable(onClick = tab.onClick)
            .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(tab.iconRes),
            contentDescription = tab.label,
            modifier = Modifier.size(26.dp).alpha(if (tab.selected) 1f else 0.7f),
        )
        Text(
            tab.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            fontWeight = FontWeight.SemiBold,
            color = if (tab.selected) PitstopBlue else PitstopNavy,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CenterSideButton(tab: BottomBarTab, modifier: Modifier = Modifier) {
    // requiredSize keeps the circle round even when the parent is narrower than the button.
    Box(
        modifier
            .requiredSize(SideCenterSize)
            .clip(CircleShape)
            .background(PitstopBlue)
            .pressable(onClick = tab.onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(tab.iconRes),
            contentDescription = tab.label,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
private fun SideTab(tab: BottomBarTab) {
    Column(
        Modifier
            .fillMaxSize()
            .pressable(onClick = tab.onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(tab.iconRes),
            contentDescription = tab.label,
            modifier = Modifier.size(26.dp).alpha(if (tab.selected) 1f else 0.6f),
        )
        Text(
            tab.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (tab.selected) PitstopBlue else PitstopNavy,
        )
    }
}

@Composable
private fun CenterTab(tab: BottomBarTab) {
    // requiredSize keeps the circle round on narrow phones, where the cell is narrower than the button.
    Box(
        Modifier
            .offset(y = -CenterButtonLift)
            .requiredSize(CenterButtonSize)
            .clip(CircleShape)
            .background(PitstopBlue)
            .pressable(onClick = tab.onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(tab.iconRes),
            contentDescription = tab.label,
            modifier = Modifier.size(30.dp),
        )
    }
}