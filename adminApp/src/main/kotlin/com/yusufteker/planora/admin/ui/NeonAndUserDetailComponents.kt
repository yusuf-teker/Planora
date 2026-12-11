package com.yusufteker.planora.admin.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yusufteker.planora.admin.data.AdminNeonQueryResponse
import com.yusufteker.planora.admin.data.AdminUserStreakDto
import com.yusufteker.planora.shared.api.AdminUserSummaryDto

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NeonSqlAndStreaksTab(
    viewModel: AdminViewModel,
    uiState: AdminUiState
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── 1. Neon Quick Presets ──
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Neon DB Hızlı Komutlar", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        IconButton(
                            onClick = { viewModel.loadNeonPresets() },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Yenile", modifier = Modifier.size(18.dp))
                        }
                    }

                    if (uiState.neonPresets.isEmpty()) {
                        Text(
                            "Hazır komutlar yükleniyor...",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.neonPresets.forEach { preset ->
                                AssistChip(
                                    onClick = { viewModel.runNeonPreset(preset) },
                                    enabled = !uiState.isRunningNeon,
                                    label = { Text(preset.title, fontSize = 12.sp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (preset.isWrite) Icons.Default.Build else Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (preset.isWrite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // Custom SQL box
                    OutlinedTextField(
                        value = uiState.customSqlInput,
                        onValueChange = viewModel::onCustomSqlChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Özel SQL Komutu (Neon PostgreSQL)", fontSize = 12.sp) },
                        placeholder = { Text("SELECT id, username, email FROM users LIMIT 10;", fontSize = 12.sp) },
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = uiState.allowNeonWrite,
                                onCheckedChange = viewModel::onAllowNeonWriteChange
                            )
                            Text("Yazma İzni", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { viewModel.runNeonQuery() },
                            enabled = !uiState.isRunningNeon && uiState.customSqlInput.isNotBlank(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            if (uiState.isRunningNeon) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                            }
                            Text("Çalıştır", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    uiState.neonResult?.let { res ->
                        NeonResultTable(result = res)
                    }
                }
            }
        }

        // ── 2. HealthTrack Streaks Quick Manager ──
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🔥 HealthTrack Serileri (${uiState.streaksList.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                TextButton(onClick = { viewModel.loadStreaks() }) {
                    Text("Yenile", fontSize = 12.sp)
                }
            }
        }

        if (uiState.isLoadingStreaks && uiState.streaksList.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            items(uiState.streaksList.take(30), key = { it.userId }) { s ->
                val matchingUser = uiState.usersList.firstOrNull { it.id == s.userId }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val summary = matchingUser ?: AdminUserSummaryDto(
                                id = s.userId,
                                name = s.name,
                                username = s.username,
                                email = s.email,
                                role = "USER",
                                isPremium = false,
                                taskCount = 0,
                                roomCount = 0,
                                fcmDeviceCount = 0,
                                createdAt = ""
                            )
                            viewModel.openUserDetail(summary)
                        },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "#${s.userId} ${s.name}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "@${s.username} • Son: ${s.lastActiveDate ?: "-"}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "🍽 ${s.foodDaysCount} • 🏋️ ${s.workoutDaysCount} • ⚖️ ${s.weightDaysCount}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFF97316).copy(alpha = 0.18f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "🔥 ${s.currentStreakDays}g",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    color = Color(0xFFFB923C)
                                )
                                Text(
                                    text = "Max ${s.longestStreakDays}g",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun NeonResultTable(
    result: AdminNeonQueryResponse,
    modifier: Modifier = Modifier
) {
    if (!result.success || result.error != null) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        ) {
            Text(
                text = result.error ?: "Bilinmeyen SQL hatası",
                modifier = Modifier.padding(10.dp),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "✓ ${result.affectedRows} satır • ${result.durationMs} ms",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF10B981)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (result.columns.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        result.columns.forEach { col ->
                            Text(
                                text = col,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.widthIn(min = 72.dp, max = 180.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.6.dp)
                }
                result.rows.take(50).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { cell ->
                            Text(
                                text = cell,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.widthIn(min = 72.dp, max = 180.dp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UserDetailBottomSheet(
    user: AdminUserSummaryDto,
    streak: AdminUserStreakDto?,
    isAdjustingStreak: Boolean,
    sqlResult: AdminNeonQueryResponse?,
    isRunningSql: Boolean,
    onAdjustStreak: (targetDays: Int?, addDate: String?, clearAdminBackfills: Boolean) -> Unit,
    onRunUserSql: (sql: String, allowWrite: Boolean) -> Unit,
    onViewTasks: () -> Unit,
    onToggleRole: () -> Unit,
    onSetPremiumDays: (isPremium: Boolean, days: Int?) -> Unit,
    onSendPush: () -> Unit,
    onDeleteUser: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var targetStreakInput by remember(user.id, streak?.currentStreakDays) {
        mutableStateOf((streak?.currentStreakDays ?: 7).coerceAtLeast(1).toString())
    }
    var addDateInput by remember(user.id) { mutableStateOf("") }
    var userCustomSql by remember(user.id) {
        mutableStateOf("SELECT date, raw_text, total_calories FROM health_food_logs WHERE user_id = ${user.id} AND is_deleted = false ORDER BY date DESC LIMIT 15")
    }
    var allowWrite by remember(user.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = user.name.take(1).uppercase(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("#${user.id} ${user.name}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("@${user.username} • ${user.email}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (user.isPremium) Color(0xFFFFD700) else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (user.isPremium) "PRO" else user.role,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (user.isPremium) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // ── Streak Panel ──
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF97316).copy(alpha = 0.10f)),
                border = BorderStroke(1.dp, Color(0xFFF97316).copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🔥 HealthTrack Seri Yönetimi", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        if (streak != null) {
                            Text(
                                text = "Güncel: ${streak.currentStreakDays}g • Max: ${streak.longestStreakDays}g",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color(0xFFFB923C)
                            )
                        } else {
                            Text("Yükleniyor...", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    if (streak != null) {
                        Text(
                            text = "Son aktif: ${streak.lastActiveDate ?: "-"} • 🍽 ${streak.foodDaysCount}g • 🏋️ ${streak.workoutDaysCount}g • ⚖️ ${streak.weightDaysCount}g" +
                                if (streak.adminBackfillCount > 0) " (+${streak.adminBackfillCount} admin)" else "",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = targetStreakInput,
                            onValueChange = { if (it.length <= 3 && it.all(Char::isDigit)) targetStreakInput = it },
                            modifier = Modifier.width(86.dp),
                            label = { Text("Gün", fontSize = 11.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        Button(
                            onClick = {
                                val days = targetStreakInput.toIntOrNull() ?: return@Button
                                onAdjustStreak(days, null, false)
                            },
                            enabled = !isAdjustingStreak && targetStreakInput.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (isAdjustingStreak) "..." else "Seriyi Ayarla", fontSize = 12.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = addDateInput,
                            onValueChange = { addDateInput = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("Eksik Tarih (YYYY-MM-DD)", fontSize = 11.sp) },
                            placeholder = { Text("2026-12-10", fontSize = 11.sp) },
                            singleLine = true
                        )
                        OutlinedButton(
                            onClick = { onAdjustStreak(null, addDateInput.trim(), false) },
                            enabled = !isAdjustingStreak && addDateInput.trim().matches(Regex("\\d{4}-\\d{2}-\\d{2}")),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Gün Ekle", fontSize = 11.sp)
                        }
                    }

                    if ((streak?.adminBackfillCount ?: 0) > 0) {
                        TextButton(
                            onClick = { onAdjustStreak(null, null, true) },
                            enabled = !isAdjustingStreak
                        ) {
                            Text("Admin Seri Düzeltmelerini Temizle", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // ── User-Scoped One-Tap Neon Commands ──
            Text("⚡ Bu Kullanıcı İçin Hızlı Neon Komutları", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val quickQueries = listOf(
                    "🍽 Yemekler" to "SELECT date, raw_text, total_calories FROM health_food_logs WHERE user_id = ${user.id} AND is_deleted = false ORDER BY date DESC LIMIT 15",
                    "🏋️ Sporlar" to "SELECT date, raw_text, duration_minutes AS dk, calories_burned AS kcal FROM health_workouts WHERE user_id = ${user.id} AND is_deleted = false ORDER BY date DESC LIMIT 15",
                    "⚖️ Kilolar" to "SELECT date, weight_kg, body_fat_percent AS yag, muscle_percent AS kas FROM health_weights WHERE user_id = ${user.id} AND is_deleted = false ORDER BY date DESC LIMIT 15",
                    "🏆 Challenge" to "SELECT c.title, c.status, p.status AS katilim FROM health_challenge_participants p JOIN health_challenges c ON c.id = p.challenge_id WHERE p.user_id = ${user.id} LIMIT 15",
                    "📱 Cihazlar" to "SELECT platform, created_at FROM fcm_tokens WHERE user_id = ${user.id}",
                    "💳 Abonelik" to "SELECT plan_id, status, expires_at FROM subscriptions WHERE user_id = ${user.id} ORDER BY created_at DESC LIMIT 10"
                )
                quickQueries.forEach { (label, sql) ->
                    AssistChip(
                        onClick = {
                            userCustomSql = sql
                            onRunUserSql(sql, false)
                        },
                        enabled = !isRunningSql,
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }

            OutlinedTextField(
                value = userCustomSql,
                onValueChange = { userCustomSql = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Kullanıcı SQL Sorgusu", fontSize = 11.sp) },
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(10.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowWrite, onCheckedChange = { allowWrite = it })
                    Text("Yazma İzni", fontSize = 11.sp)
                }
                Button(
                    onClick = { onRunUserSql(userCustomSql, allowWrite) },
                    enabled = !isRunningSql && userCustomSql.isNotBlank(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(if (isRunningSql) "Çalışıyor..." else "SQL Çalıştır", fontSize = 12.sp)
                }
            }

            sqlResult?.let { res ->
                NeonResultTable(result = res)
            }

            HorizontalDivider()

            // ── Quick Account Actions ──
            Text("Hızlı Hesap İşlemleri", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onViewTasks) { Text("Görevler (${user.taskCount})", fontSize = 11.sp) }
                OutlinedButton(onClick = onToggleRole) { Text("Rol: ${user.role}", fontSize = 11.sp) }
                if (user.isPremium) {
                    OutlinedButton(onClick = { onSetPremiumDays(false, null) }) { Text("PRO Kaldır", fontSize = 11.sp) }
                } else {
                    OutlinedButton(onClick = { onSetPremiumDays(true, 30) }) { Text("+30g PRO", fontSize = 11.sp) }
                    OutlinedButton(onClick = { onSetPremiumDays(true, 365) }) { Text("+1 Yıl PRO", fontSize = 11.sp) }
                }
                FilledTonalButton(onClick = onSendPush) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Push", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onDeleteUser,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sil", fontSize = 11.sp)
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetricDetailBottomSheet(
    title: String,
    result: AdminNeonQueryResponse?,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (result != null) {
                NeonResultTable(result = result)
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}
