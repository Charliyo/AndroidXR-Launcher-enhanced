package com.charli.auraxrlauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charli.auraxrlauncher.data.AppStateRepository
import com.charli.auraxrlauncher.model.DockAppItem
import com.charli.auraxrlauncher.model.DockAppStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TopAppsDock(
    dockItems: List<DockAppItem>,
    hasUsageStatsPermission: Boolean,
    onOpenApp: (String) -> Unit,
    onDismissMinimised: (String) -> Unit,
    onClearMinimised: () -> Unit,
    onOpenUsageSettings: () -> Unit,
) {
    val openCount = dockItems.count { it.status == DockAppStatus.OPEN }
    val minimisedCount = dockItems.count { it.status == DockAppStatus.MINIMISED }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(LauncherTheme.DockBg)
            .border(1.dp, LauncherTheme.CardBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Open & Minimised",
                    color = LauncherTheme.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "$openCount open • $minimisedCount minimised",
                    color = LauncherTheme.TextSecondary,
                    fontSize = 11.sp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!hasUsageStatsPermission) {
                    Text(
                        text = "Grant Usage Access",
                        color = LauncherTheme.WarningAmber,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(LauncherTheme.WarningAmber.copy(alpha = 0.14f))
                            .border(1.dp, LauncherTheme.WarningAmber.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                            .clickable(onClick = onOpenUsageSettings)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (minimisedCount > 0) {
                    Text(
                        text = "Clear minimised",
                        color = LauncherTheme.TextSecondary,
                        fontSize = 10.5.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(LauncherTheme.CardBg)
                            .border(1.dp, LauncherTheme.CardBorder, RoundedCornerShape(6.dp))
                            .clickable(onClick = onClearMinimised)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        if (dockItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = "Apps you open in Home Space appear here for instant switching.",
                    color = LauncherTheme.TextSecondary,
                    fontSize = 11.5.sp,
                )
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = dockItems, key = { "${it.status.name}:${it.packageName}" }) { item ->
                    DockTile(
                        item = item,
                        onOpen = { onOpenApp(item.packageName) },
                        onDismiss = { onDismissMinimised(item.packageName) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTile(
    item: DockAppItem,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(initialValue = null, key1 = item.packageName) {
        value = withContext(Dispatchers.IO) {
            AppStateRepository.loadAppIcon(context, item.packageName)
        }
    }
    val dotColor = if (item.status == DockAppStatus.OPEN) LauncherTheme.OpenGreen else LauncherTheme.MinimisedSlate
    val borderColor = if (item.status == DockAppStatus.OPEN) {
        LauncherTheme.OpenGreen.copy(alpha = 0.48f)
    } else {
        LauncherTheme.CardBorder
    }

    Box(
        modifier = Modifier
            .width(86.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(LauncherTheme.CardBg)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        if (item.status == DockAppStatus.MINIMISED) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(LauncherTheme.DangerMuted)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "×",
                    color = LauncherTheme.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(modifier = Modifier.size(44.dp)) {
                val bmp = icon
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = item.label,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(11.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(LauncherTheme.CardHover),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = item.label.take(1).uppercase(),
                            color = LauncherTheme.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(LauncherTheme.DockBg)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }

            Text(
                text = item.label,
                color = LauncherTheme.TextPrimary,
                fontSize = 10.5.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
