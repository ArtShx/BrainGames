package com.example.braingames.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.braingames.core.GameType
import com.example.braingames.database.AppDatabase
import com.example.braingames.database.entity.HighScore
import com.example.braingames.utils.formatTimestamp

private val SceneTop = Color(0xFF1B2A48)
private val SceneBottom = Color(0xFF2C4067)
private val TextDim = Color(0xFFB7C7E0)
private val StarTeal = Color(0xFF7FD4C8)

private val RankGold = Color(0xFFE2B94C)
private val RankSilver = Color(0xFFB9C4D4)
private val RankBronze = Color(0xFFC98A5C)

@Composable
fun HighScoreScreen(gameType: GameType, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context) }
    var highScores by remember { mutableStateOf(listOf<HighScore>()) }

    LaunchedEffect(gameType) {
        highScores = db.highScoreDao()
            .getAllScoresByGame(gameType.name)
            .sortedWith(compareByDescending<HighScore> { it.score }.thenBy { it.timestamp })
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Leaderboard",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (highScores.isEmpty()) {
                        "No runs recorded yet"
                    } else {
                        "${highScores.size} ${if (highScores.size == 1) "run" else "runs"}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (highScores.isEmpty()) {
            item { EmptyState() }
        } else {
            item { PersonalBestCard(highScores.first()) }

            item {
                Text(
                    text = "ALL RUNS",
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
            }

            itemsIndexed(highScores, key = { _, score -> score.id }) { index, score ->
                ScoreRow(rank = index + 1, score = score)
            }
        }
    }
}

@Composable
private fun PersonalBestCard(best: HighScore) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(SceneTop, SceneBottom)))
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Sharp.Star,
                    contentDescription = null,
                    tint = StarTeal,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "PERSONAL BEST",
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 2.sp,
                    color = TextDim
                )
            }
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = "${best.score}",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "${modeLabel(best.difficulty)} · ${formatTimestamp(best.timestamp, "MMM d, yyyy · HH:mm")}",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim
            )
        }
    }
}

@Composable
private fun ScoreRow(rank: Int, score: HighScore) {
    val badgeColor = when (rank) {
        1 -> RankGold
        2 -> RankSilver
        3 -> RankBronze
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeTextColor = if (rank <= 3) {
        Color(0xFF1B2233)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = badgeTextColor
            )
        }
        Spacer(modifier = Modifier.size(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${score.score}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${modeLabel(score.difficulty)} · ${formatTimestamp(score.timestamp)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Sharp.Star,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.size(48.dp)
        )
        Text(
            text = "No scores yet",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Finish a run to set your first record.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun modeLabel(difficulty: String): String = when {
    difficulty.startsWith("fixed", ignoreCase = true) -> "Fixed"
    difficulty.startsWith("endless", ignoreCase = true) -> "Endless"
    difficulty.startsWith("infinite", ignoreCase = true) -> "Infinite"
    else -> difficulty
}
