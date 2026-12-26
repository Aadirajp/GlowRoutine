package com.glowroutine.app.ui.shelf

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowroutine.app.data.drive.DriveApiClient
import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.DriveSyncUiState
import com.glowroutine.app.ui.components.ProductThumbnail
import com.glowroutine.app.update.AppUpdateUiState
import com.glowroutine.app.update.AppUpdater
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ShelfScreen(
    driveClient: DriveApiClient,
    driveState: DriveSyncUiState,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    appUpdater: AppUpdater? = null,
    consentIntent: Intent?,
    onGoogleSignInResult: (com.google.android.gms.auth.api.signin.GoogleSignInAccount?, String?) -> Unit,
    onSyncNow: () -> Unit,
    onDisconnect: () -> Unit,
    onClearConsentIntent: () -> Unit,
    onShareBackup: () -> Intent,
    onSaveUpdateRepo: (String) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onDownloadUpdate: ((String) -> Unit) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val sha1 = remember { driveClient.getAppSigningSha1() }
    val clientId = remember { driveClient.getConfiguredAndroidClientId() }

    val signInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            onGoogleSignInResult(account, null)
        } catch (e: ApiException) {
            val hint = if (e.statusCode == 10) {
                "Sign-in config mismatch (Code 10): confirm package, SHA-1, & Drive API in Google Cloud."
            } else {
                "Google Sign-In failed (code ${e.statusCode})."
            }
            onGoogleSignInResult(null, hint)
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        onClearConsentIntent()
        onSyncNow()
    }

    LaunchedEffect(consentIntent) {
        if (consentIntent != null) {
            consentLauncher.launch(consentIntent)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF6F2F6)),
        contentPadding = PaddingValues(bottom = 104.dp),
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFC9658F), Color(0xFFA87AB8), Color(0xFF7C80B8))
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Column {
                    Text(
                        text = "My Shelf & Google Drive",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Option A Large-Pack Stack (~Rs. 995–1,200/mo)",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 12.5.sp,
                    )
                }
            }
        }

        // Google Drive Sync card
        item {
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (driveState.accountEmail != null) {
                                Icons.Rounded.CloudDone
                            } else {
                                Icons.Rounded.CloudSync
                            },
                            contentDescription = null,
                            tint = Color(0xFF0F766E),
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Google Drive Daily Sync & Photos",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            color = Color(0xFF1E293B),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = driveState.statusMessage,
                        fontSize = 12.5.sp,
                        color = Color(0xFF475569),
                    )
                    if (driveState.lastSyncEpochMs > 0L) {
                        val formatted = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
                            .format(Date(driveState.lastSyncEpochMs))
                        Text(
                            text = "Last synced: $formatted",
                            fontSize = 11.5.sp,
                            color = Color(0xFF0F766E),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    if (driveState.accountEmail == null) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { signInLauncher.launch(driveClient.getSignInClient().signInIntent) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F766E)),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Connect Google Drive", maxLines = 1, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(
                                        Intent.createChooser(onShareBackup(), "Save Daily Log to Drive")
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Backup Daily Log", maxLines = 1, fontWeight = FontWeight.Medium)
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = onSyncNow,
                                    enabled = !driveState.isSyncing,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F766E)),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    if (driveState.isSyncing) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text("Sync Now", maxLines = 1, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(
                                            Intent.createChooser(onShareBackup(), "Save Daily Log to Drive")
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Backup", maxLines = 1, fontWeight = FontWeight.Medium)
                                }
                            }
                            TextButton(
                                onClick = onDisconnect,
                                modifier = Modifier.align(Alignment.End),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "Disconnect Google Drive",
                                    fontSize = 12.5.sp,
                                    color = Color(0xFF64748B),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF8FAFC), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                    ) {
                        Column {
                            Text(
                                text = "Google Drive OAuth Configured:",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF0F766E),
                            )
                            Text(
                                text = "Client ID: ${clientId.take(20)}...${clientId.takeLast(28)}\nPackage: ${context.packageName} · SHA-1: $sha1\nDrive Folder: Gloxy/Photos & Gloxy/sync",
                                fontSize = 10.5.sp,
                                color = Color(0xFF64748B),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // In-App 1-Tap Updater card (GitHub Releases)
        item {
            AppUpdateCard(
                updateState = updateState,
                onSaveRepo = onSaveUpdateRepo,
                onCheckNow = onCheckForUpdates,
                onDownloadAndInstall = {
                    onDownloadUpdate { apkPath ->
                        val updater = appUpdater ?: return@onDownloadUpdate
                        if (!updater.canRequestPackageInstalls()) {
                            Toast.makeText(
                                context,
                                "Allow 'Install unknown apps' for Gloxy, then tap Install Update again.",
                                Toast.LENGTH_LONG,
                            ).show()
                            runCatching { context.startActivity(updater.buildInstallPermissionIntent()) }
                        } else {
                            val launched = runCatching {
                                context.startActivity(updater.buildInstallApkIntent(apkPath))
                            }.isSuccess
                            if (!launched) {
                                Toast.makeText(
                                    context,
                                    "Could not launch Android installer.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
        }

        items(RoutineCatalogue.shelfProducts) { product ->
            val openProductSearch = {
                val query = Uri.encode("${product.brand} ${product.name}")
                val searchIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=$query"),
                )
                runCatching { context.startActivity(searchIntent) }
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 5.dp)
                    .clickable { openProductSearch() },
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProductThumbnail(artType = product.artType, size = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${product.brand} · ${product.name}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color(0xFF1E293B),
                        )
                        Text(
                            text = product.role,
                            fontSize = 12.sp,
                            color = Color(0xFF64748B),
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${product.packSize} · ~${product.estimatedDays} days · ${product.monthlyCostInr}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF0F766E),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = "Search on Google",
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppUpdateCard(
    updateState: AppUpdateUiState,
    onSaveRepo: (String) -> Unit,
    onCheckNow: () -> Unit,
    onDownloadAndInstall: () -> Unit,
) {
    var repoDraft by remember(updateState.githubRepo) { mutableStateOf(updateState.githubRepo) }
    val release = updateState.availableRelease

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = Color(0xFFC9658F),
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "1-Tap App Updates",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = Color(0xFF1E293B),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFFFDF2F8),
                ) {
                    Text(
                        text = "v${updateState.currentVersionName}",
                        color = Color(0xFF9D4B74),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }

            Text(
                text = updateState.statusMessage,
                fontSize = 12.sp,
                color = if (release != null) Color(0xFF0F766E) else Color(0xFF475569),
                fontWeight = if (release != null) FontWeight.SemiBold else FontWeight.Normal,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = repoDraft,
                    onValueChange = { repoDraft = it },
                    placeholder = { Text("username/GlowRoutine", fontSize = 12.5.sp) },
                    label = { Text("GitHub Repo", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { onSaveRepo(repoDraft) },
                    enabled = repoDraft.isNotBlank() && !updateState.isChecking && !updateState.isDownloading,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5A5E9A)),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text("Save", maxLines = 1)
                }
            }

            if (updateState.isDownloading) {
                LinearProgressIndicator(
                    progress = { updateState.downloadProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = Color(0xFF0F766E),
                    trackColor = Color(0xFFE2E8F0),
                )
            }

            if (release != null && release.notes.isNotBlank()) {
                Text(
                    text = release.notes.lines().take(3).joinToString("\n"),
                    fontSize = 11.5.sp,
                    color = Color(0xFF64748B),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF8FAFC), RoundedCornerShape(10.dp))
                        .padding(8.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onCheckNow,
                    enabled = updateState.githubRepo.isNotBlank() && !updateState.isChecking && !updateState.isDownloading,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (updateState.isChecking) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Check", maxLines = 1)
                }

                if (release != null) {
                    Button(
                        onClick = onDownloadAndInstall,
                        enabled = !updateState.isDownloading,
                        modifier = Modifier
                            .weight(1.3f)
                            .height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (updateState.downloadedApkPath != null) "Install Update" else "Download & Install",
                            maxLines = 1,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
