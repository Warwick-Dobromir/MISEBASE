package com.culinary

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.nfc.NfcAdapter
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.culinary.core.designsystem.theme.CulinaryTheme
import com.culinary.feature.inventory.InventoryNfcBridge
import dagger.hilt.android.AndroidEntryPoint

/**
 * 唯一的 Activity（单 Activity + Navigation Compose，A01）。
 *
 * 首次启动先解释日历与通知权限用途，再主动发起系统权限申请；
 * 用户拒绝后仍可继续使用，启动问候退回星期规则。
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var nfcAdapter: NfcAdapter? = null

    override fun onResume() {
        super.onResume()
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        nfcAdapter?.enableReaderMode(
            this,
            { tag -> InventoryNfcBridge.onTagDiscovered(tag) },
            NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V,
            Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250) },
        )
    }

    override fun onPause() {
        nfcAdapter?.disableReaderMode(this)
        super.onPause()
    }

    var timerNavigationRequest by mutableIntStateOf(0)
        private set

    var expiryNavigationRequest by mutableIntStateOf(0)
        private set

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(com.culinary.home.TimerOverlayService.EXTRA_OPEN_TIMER, false)) {
            timerNavigationRequest += 1
        }
        if (intent.getBooleanExtra("open_inventory_expiry_action", false)) {
            expiryNavigationRequest += 1
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CulinaryTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    InitialPermissionGate {
                        CulinaryApp()
                    }
                }
            }
        }
    }
}

@Composable
private fun InitialPermissionGate(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences =
        remember(context) {
            context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        }
    val requiredPermissions =
        remember {
            buildList {
                add(Manifest.permission.READ_CALENDAR)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    val missingPermissions =
        requiredPermissions.filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }
    var gateComplete by remember {
        mutableStateOf(
            preferences.getBoolean(KEY_PERMISSION_PROMPTED, false) || missingPermissions.isEmpty(),
        )
    }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            preferences.edit().putBoolean(KEY_PERMISSION_PROMPTED, true).apply()
            gateComplete = true
        }

    if (gateComplete) {
        content()
    } else {
        PermissionIntroduction(
            onContinue = {
                val pending =
                    requiredPermissions.filter { permission ->
                        ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
                    }
                preferences.edit().putBoolean(KEY_PERMISSION_PROMPTED, true).apply()
                if (pending.isEmpty()) {
                    gateComplete = true
                } else {
                    permissionLauncher.launch(pending.toTypedArray())
                }
            },
            onLater = {
                preferences.edit().putBoolean(KEY_PERMISSION_PROMPTED, true).apply()
                gateComplete = true
            },
        )
    }
}

@Composable
private fun PermissionIntroduction(
    onContinue: () -> Unit,
    onLater: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "AVELOR",
            color = MaterialTheme.colorScheme.secondary,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Normal,
            fontSize = 34.sp,
            letterSpacing = 4.sp,
        )
        Spacer(modifier = Modifier.height(36.dp))
        Text(
            text = stringResource(R.string.permission_intro_eyebrow),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 1.8.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.permission_intro_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.permission_intro_body),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(30.dp))
        Button(onClick = onContinue) {
            Text(text = stringResource(R.string.permission_intro_continue))
        }
        TextButton(onClick = onLater) {
            Text(text = stringResource(R.string.permission_intro_later))
        }
    }
}

private const val PREFERENCES_NAME = "first_run_permissions"
private const val KEY_PERMISSION_PROMPTED = "permission_prompted"
