package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.MyApplicationTheme
import java.text.SimpleDateFormat
import java.util.*

// Visual Color Tokens for the Space Dark theme matching PowerCodes style
val CyberBlack = Color(0xFF09090D)
val CyberDark = Color(0xFF111118)
val CyberGrey = Color(0xFF181822)
val CyberGold = Color(0xFFFFD700)
val CyberGoldDim = Color(0x1AFFD700)
val CyberTeal = Color(0xFF00D4AA)
val CyberTealDim = Color(0x1A00D4AA)
val CyberMuted = Color(0xFF9CA3AF)
val CyberRedColor = Color(0xFFF87171)
val CyberRedDim = Color(0x1AF87171)
val CyberGreenColor = Color(0xFF34D399)
val CyberGreenDim = Color(0x1A34D399)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = CyberBlack
                ) {
                    ScannerMainScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerMainScreen(model: ScannerViewModel = viewModel()) {
    val context = LocalContext.current
    
    // States
    val rawTargetsInput by model.rawTargetsInput.collectAsStateWithLifecycle()
    val tcpPort by model.tcpPort.collectAsStateWithLifecycle()
    val pingTimeoutMs by model.pingTimeoutMs.collectAsStateWithLifecycle()
    val tcpTimeoutSec by model.tcpTimeoutSec.collectAsStateWithLifecycle()
    val workers by model.workers.collectAsStateWithLifecycle()
    val isAutoSort by model.isAutoSort.collectAsStateWithLifecycle()
    val sortBy by model.sortBy.collectAsStateWithLifecycle()
    
    val results by model.results.collectAsStateWithLifecycle()
    val isScanning by model.isScanning.collectAsStateWithLifecycle()
    val scannedCount by model.scannedCount.collectAsStateWithLifecycle()
    val totalTargetsCount by model.totalTargetsCount.collectAsStateWithLifecycle()
    
    // Active UI tabs
    var activeTab by remember { mutableStateOf("manual") } // "manual", "template", "file"
    var showExportDialog by remember { mutableStateOf(false) }

    // Client-side IP/Domain expansion calculator
    val estimatedAddressCount by remember(rawTargetsInput) {
        derivedStateOf {
            var count = 0
            val lines = rawTargetsInput.lineSequence()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                if (trimmed.contains("/")) {
                    val parts = trimmed.split("/")
                    if (parts.size == 2) {
                        val prefix = parts[1].toIntOrNull()
                        if (prefix != null && prefix in 0..32) {
                            if (prefix == 32) count += 1
                            else if (prefix == 31) count += 2
                            else count += Math.min(1024, (1L shl (32 - prefix)) - 2).toInt()
                        }
                    }
                } else {
                    count += 1
                }
            }
            count
        }
    }

    // Load file launcher
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val stream = context.contentResolver.openInputStream(uri)
                val content = stream?.bufferedReader()?.use { it.readText() }
                if (content != null) {
                    model.updateRawTargetsInput(content)
                    Toast.makeText(context, "فایل با موفقیت بارگذاری شد | File loaded", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "خطا در خواندن فایل | Error reading file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    Brush.linearGradient(listOf(CyberGoldDim, CyberTealDim)),
                                    RoundedCornerShape(8.dp)
                                )
                                .border(1.dp, CyberGold, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("📡", fontSize = 18.sp)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "PowerCodes Scanner",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            )
                            Text(
                                text = "v1.1 · IP + Domain CDN",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = CyberMuted,
                                    fontSize = 9.sp,
                                    letterSpacing = 1.sp
                                )
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/powercodes"))
                        context.startActivity(intent)
                    }) {
                        Text("TG", color = CyberTeal, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    IconButton(onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/power-codes"))
                        context.startActivity(intent)
                    }) {
                        Text("GH", color = CyberGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CyberDark,
                    titleContentColor = Color.White
                )
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
        modifier = Modifier.fillMaxSize(),
        containerColor = CyberBlack
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // Live Control Panel
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                colors = CardDefaults.cardColors(containerColor = CyberDark),
                border = BorderStroke(1.dp, Color(0xFF222230))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "SCAN TARGETS / اهداف اسکن",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = CyberGold,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        ),
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    // Tab Button Selection Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CyberGrey, RoundedCornerShape(8.dp))
                            .padding(3.dp)
                    ) {
                        listOf(
                            "manual" to "دستی / Manual",
                            "template" to "نمونه / Template",
                            "file" to "فایل / File"
                        ).forEach { (tabId, label) ->
                            val isSelected = activeTab == tabId
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSelected) CyberDark else Color.Transparent)
                                    .border(
                                        if (isSelected) BorderStroke(1.dp, CyberGoldDim) else BorderStroke(0.dp, Color.Transparent),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { activeTab = tabId }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) CyberGold else CyberMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Tab Contents
                    when (activeTab) {
                        "manual" -> {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "IP / Subnet / Domain",
                                        style = MaterialTheme.typography.labelMedium.copy(color = CyberMuted)
                                    )
                                    Text(
                                        text = "حدود $estimatedAddressCount آی‌پی",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = CyberTeal,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedTextField(
                                    value = rawTargetsInput,
                                    onValueChange = { model.updateRawTargetsInput(it) },
                                    placeholder = {
                                        Text(
                                            "One per line / هرکدام در یک خط:\n1.1.1.1\n104.16.8.0/24\ngoogle.com",
                                            color = Color.Gray,
                                            fontSize = 12.sp
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(150.dp)
                                        .testTag("targets_input"),
                                    textStyle = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color.White
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = CyberBlack,
                                        unfocusedContainerColor = CyberBlack,
                                        focusedBorderColor = CyberTeal,
                                        unfocusedBorderColor = Color(0xFF2E2E3E)
                                    )
                                )
                                Text(
                                    text = "بخش سابنت‌های CIDR خودکار باز شده و موارد تکراری حذف می‌گردند.",
                                    style = MaterialTheme.typography.labelSmall.copy(color = CyberMuted),
                                    modifier = Modifier.padding(top = 4.dp),
                                    fontSize = 10.sp
                                )
                            }
                        }

                        "template" -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                model.templates.forEach { tpl ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                model.loadTemplate(tpl)
                                                activeTab = "manual"
                                                Toast.makeText(context, "${tpl.name} بارگذاری شد", Toast.LENGTH_SHORT).show()
                                            },
                                        colors = CardDefaults.cardColors(containerColor = CyberGrey),
                                        border = BorderStroke(1.dp, Color(0xFF2A2A3A))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(tpl.icon, fontSize = 24.sp, modifier = Modifier.padding(end = 12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(tpl.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                Text(tpl.desc, color = CyberMuted, fontSize = 10.sp, lineHeight = 13.sp)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .background(CyberTealDim, RoundedCornerShape(4.dp))
                                                    .border(1.dp, CyberTeal.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text("${tpl.count} target", color = CyberTeal, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        "file" -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(CyberBlack, RoundedCornerShape(8.dp))
                                    .border(
                                        BorderStroke(1.dp, Color(0xFF2E2E3E)),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { filePickerLauncher.launch("text/*") }
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("📂", fontSize = 36.sp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "برای انتخاب فایل متنی کلیک کنید",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "فقط فرمت‌های txt, csv پذیرفته می‌شوند.",
                                    color = CyberMuted,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Scan settings panel (expandable or clean in grid)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("TCP Port / پورت", color = CyberMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedTextField(
                                value = tcpPort.toString(),
                                onValueChange = { model.updateTcpPort(it.toIntOrNull() ?: 443) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("port_input"),
                                textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CyberTeal,
                                    unfocusedBorderColor = Color(0xFF2E2E3E)
                                )
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text("Threads / تردها (${workers.toInt()})", color = CyberMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Slider(
                                value = workers,
                                onValueChange = { model.updateWorkers(it) },
                                valueRange = 5f..200f,
                                steps = 39,
                                colors = SliderDefaults.colors(
                                    thumbColor = CyberTeal,
                                    activeTrackColor = CyberTeal
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Ping Limit (ms) / پینگ (${pingTimeoutMs.toInt()})", color = CyberMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Slider(
                                value = pingTimeoutMs,
                                onValueChange = { model.updatePingTimeout(it) },
                                valueRange = 500f..5000f,
                                steps = 18,
                                colors = SliderDefaults.colors(
                                    thumbColor = CyberGold,
                                    activeTrackColor = CyberGold
                                )
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text("TCP Limit (s) / تایم‌اوت tcp (${String.format("%.1f", tcpTimeoutSec)})", color = CyberMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Slider(
                                value = tcpTimeoutSec,
                                onValueChange = { model.updateTcpTimeout(it) },
                                valueRange = 0.5f..10.0f,
                                steps = 19,
                                colors = SliderDefaults.colors(
                                    thumbColor = CyberTeal,
                                    activeTrackColor = CyberTeal
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Sorting details
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto Sort / مرتب‌سازی خودکار", color = CyberMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = isAutoSort,
                            onCheckedChange = { model.updateAutoSort(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = CyberTeal,
                                checkedTrackColor = CyberTealDim
                            )
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sort By / بر اساس", color = CyberMuted, fontSize = 12.sp, modifier = Modifier.padding(end = 12.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(CyberGrey, RoundedCornerShape(6.dp))
                                .border(1.dp, Color(0xFF2E2E3E), RoundedCornerShape(6.dp))
                                .clickable { }
                        ) {
                            var dropdownExpanded by remember { mutableStateOf(false) }
                            val sortLabelMap = mapOf(
                                "status" to "وضعیت Status (both first)",
                                "ping" to "پینگ Ping (lowest first)",
                                "tcp" to "درگاه TCP (lowest first)",
                                "cdn_cf" to "Cloudflare اولویت اول",
                                "cdn_g" to "Google اولویت اول",
                                "cdn_nl" to "Netlify اولویت اول",
                                "cdn_vc" to "Vercel اولویت اول",
                                "cdn_fy" to "Fastly اولویت اول",
                                "cdn_ak" to "Akamai اولویت اول"
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { dropdownExpanded = true }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    sortLabelMap[sortBy] ?: sortBy,
                                    color = Color.White,
                                    fontSize = 12.sp
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = CyberMuted)
                            }

                            DropdownMenu(
                                expanded = dropdownExpanded,
                                onDismissRequest = { dropdownExpanded = false },
                                modifier = Modifier.background(CyberGrey)
                            ) {
                                sortLabelMap.forEach { (key, value) ->
                                    DropdownMenuItem(
                                        text = { Text(value, color = Color.White, fontSize = 12.sp) },
                                        onClick = {
                                            model.updateSortBy(key)
                                            dropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (isScanning) {
                                    model.stopScan()
                                    Toast.makeText(context, "پردازش متوقف شد", Toast.LENGTH_SHORT).show()
                                } else {
                                    if (rawTargetsInput.isBlank()) {
                                        Toast.makeText(context, "لطفا ابتدا اهداف اسکن را وارد کنید.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        model.startScan()
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("scan_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isScanning) CyberRedColor else CyberGold,
                                contentColor = CyberBlack
                            ),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            if (isScanning) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("🛑 Stop / خروج", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            } else {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Start Scan / شروع اسکن", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // Metrics Widget Grid
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Both
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(CyberTealDim, RoundedCornerShape(10.dp))
                        .border(1.dp, CyberTeal.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = results.count { it.status == "both" }.toString(),
                            color = CyberTeal,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text("Ping + TCP", color = CyberMuted, fontSize = 9.sp)
                    }
                }

                // TCP Only
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(CyberGoldDim, RoundedCornerShape(10.dp))
                        .border(1.dp, CyberGold.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = results.count { it.status == "tcp_only" }.toString(),
                            color = CyberGold,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text("TCP Only", color = CyberMuted, fontSize = 9.sp)
                    }
                }

                // Scanned
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(CyberGreenDim, RoundedCornerShape(10.dp))
                        .border(1.dp, CyberGreenColor.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$scannedCount/$totalTargetsCount",
                            color = CyberGreenColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                        Text("Scanned", color = CyberMuted, fontSize = 9.sp)
                    }
                }

                // Dead
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(CyberRedDim, RoundedCornerShape(10.dp))
                        .border(1.dp, CyberRedColor.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = results.count { it.status == "dead" }.toString(),
                            color = CyberRedColor,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text("Dead", color = CyberMuted, fontSize = 9.sp)
                    }
                }
            }

            // Linear Progress Bar
            if (isScanning || scannedCount > 0) {
                val ratio = if (totalTargetsCount > 0) scannedCount.toFloat() / totalTargetsCount else 0f
                Column(modifier = Modifier.padding(bottom = 16.dp)) {
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = CyberTeal,
                        trackColor = CyberGrey,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${(ratio * 100).toInt()}% Done",
                            color = CyberTeal,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isScanning) "اسکن ادامه دارد..." else "پایان اسکن",
                            color = CyberMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            // Results Table panel container
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 350.dp, max = 550.dp),
                colors = CardDefaults.cardColors(containerColor = CyberDark),
                border = BorderStroke(1.dp, Color(0xFF222230))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header inside section
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SCAN RESULTS / نتایج اسکن",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = CyberMuted,
                                fontWeight = FontWeight.Bold
                            )
                        )

                        Button(
                            onClick = {
                                if (results.isEmpty()) {
                                    Toast.makeText(context, "هیچ نتیجه‌ای جهت استخراج وجود ندارد.", Toast.LENGTH_SHORT).show()
                                } else {
                                    showExportDialog = true
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("export_trigger"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyberTealDim,
                                contentColor = CyberTeal
                            ),
                            border = BorderStroke(1.dp, CyberTeal.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("خروجی / Export Popup", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Divider(color = Color(0xFF222230))

                    if (results.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1.0f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("📡", fontSize = 38.sp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "اهداف را جهت شروع تست وارد کنید",
                                    color = CyberMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else {
                        // Table layout headers
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CyberGrey)
                                .padding(vertical = 8.dp, horizontal = 12.dp)
                        ) {
                            Text("#", color = CyberMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(26.dp))
                            Text("Target", color = CyberMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.3f))
                            Text("CDN", color = CyberMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("Ping", color = CyberMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.7f), textAlign = TextAlign.Center)
                            Text("TCP", color = CyberMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.7f), textAlign = TextAlign.Center)
                        }

                        Divider(color = Color(0xFF222230))

                        val displayResults = model.getFilteredAndSortedResults("all")

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            itemsIndexed(displayResults) { idx, r ->
                                val rowIndicatorBrush = when (r.status) {
                                    "both" -> CyberTeal
                                    "tcp_only" -> CyberGold
                                    "ping_only" -> Color(0xFFFF9800)
                                    else -> Color.Transparent
                                }
                                
                                val rowAlpha = if (r.status == "dead") 0.45f else 1.0f

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (idx % 2 == 0) CyberDark else CyberGrey)
                                        .border(
                                            BorderStroke(
                                                width = if (r.status != "dead") 1.dp else 0.dp,
                                                color = rowIndicatorBrush.copy(alpha = 0.05f)
                                            )
                                        )
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Status color indicator thin line on left
                                    Box(
                                        modifier = Modifier
                                            .size(width = 3.dp, height = 24.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(rowIndicatorBrush)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))

                                    Text(
                                        text = "${idx + 1}",
                                        color = CyberMuted,
                                        fontSize = 11.sp,
                                        modifier = Modifier.width(20.dp)
                                    )

                                    Column(modifier = Modifier.weight(1.3f)) {
                                        Text(
                                            text = r.target,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (r.resolvedIp.isNotEmpty() && r.resolvedIp != r.target) {
                                            Text(
                                                text = r.resolvedIp,
                                                color = CyberTeal,
                                                fontSize = 9.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }

                                    // CDN Designation Badge
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 4.dp)
                                    ) {
                                        val cdnColor = when (r.cdn) {
                                            "Cloudflare" -> Color(0xFFFB923C)
                                            "Google" -> Color(0xFF60A5FA)
                                            "Fastly" -> Color(0xFFF87171)
                                            "Akamai" -> Color(0xFF34D399)
                                            "Netlify" -> Color(0xFFA5B4FC)
                                            "Vercel" -> Color(0xFFE2E8F0)
                                            "CloudFront" -> Color(0xFFFFA500)
                                            else -> CyberMuted.copy(alpha = 0.8f)
                                        }

                                        val cdnBrush = if (r.cdn != "Unknown") {
                                            cdnColor.copy(alpha = 0.12f)
                                        } else {
                                            Color.White.copy(alpha = 0.05f)
                                        }

                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(cdnBrush)
                                                .border(1.dp, cdnColor.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = r.cdn,
                                                color = cdnColor,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    // Ping status
                                    Box(
                                        modifier = Modifier.weight(0.7f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (r.pingOk) {
                                            Text(
                                                text = "${r.pingMs?.toInt() ?: "OK"}ms",
                                                color = CyberTeal,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        } else {
                                            Text("--", color = Color.Gray, fontSize = 11.sp)
                                        }
                                    }

                                    // TCP status
                                    Box(
                                        modifier = Modifier.weight(0.7f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (r.tcpOk) {
                                            Text(
                                                text = "${r.tcpMs?.toInt() ?: "OK"}ms",
                                                color = CyberGold,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        } else {
                                            Text("--", color = Color.Gray, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // High fidelity Custom Pop-Up dialog for Export/Copy with multiple combinations as requested!
    if (showExportDialog) {
        ExportDialogPopup(
            results = results,
            onDismiss = { showExportDialog = false },
            model = model
        )
    }
}

@Composable
fun ExportDialogPopup(
    results: List<ScanResult>,
    onDismiss: () -> Unit,
    model: ScannerViewModel
) {
    val context = LocalContext.current
    
    // Dialog state
    var selectedFilter by remember { mutableStateOf("all") } // "all", "both", "tcp_only", "ping_only", "Cloudflare", "Vercel", "Netlify", "Fastly", "Google", "Akamai"
    var selectedFormat by remember { mutableStateOf("python_template") } // "python_template" (PowerCodes format), "plain_domains" (only IPs/domains), "csv" (comma separated detail)

    // Compute exported contents live based on user choices!
    val filteredAndFormattedContent by remember(results, selectedFilter, selectedFormat) {
        derivedStateOf {
            val selection = if (selectedFilter == "all") {
                results
            } else if (selectedFilter in listOf("both", "tcp_only", "ping_only", "dead")) {
                results.filter { it.status == selectedFilter }
            } else {
                results.filter { it.cdn.equals(selectedFilter, ignoreCase = true) }
            }

            when (selectedFormat) {
                "plain_domains" -> {
                    selection.joinToString("\n") { it.target }
                }
                "csv" -> {
                    val csv = StringBuilder()
                    csv.append("Target,Resolved IP,CDN,Status,Ping Latency (ms),TCP Latency (ms)\n")
                    for (r in selection) {
                        csv.append("${r.target},${r.resolvedIp},${r.cdn},${r.status},${r.pingMs ?: -1},${r.tcpMs ?: -1}\n")
                    }
                    csv.toString()
                }
                else -> {
                    // Python Exporter Template Format exactly representing Python Flask output logic!
                    val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                    val bothList = selection.filter { it.status == "both" }
                    val tcpOnlyList = selection.filter { it.status == "tcp_only" }
                    val pingOnlyList = selection.filter { it.status == "ping_only" }

                    val lines = mutableListOf(
                        "#",
                        "# Scanner IP CDN v1.0",
                        "# Scan output - $nowStr",
                        "# Export Filter: $selectedFilter",
                        "#",
                        "# Telegram : https://t.me/powercodes",
                        "# YouTube  : https://youtube.com/@powercodes",
                        "# GitHub   : https://github.com/power-codes",
                        "#",
                        "# Total: ${selection.size} | Ping+TCP: ${bothList.size} | TCP: ${tcpOnlyList.size} | Ping: ${pingOnlyList.size}",
                        "#",
                        ""
                    )

                    if (bothList.isNotEmpty()) {
                        lines.add("# -- Ping + TCP -------------------------")
                        bothList.sortedBy { it.pingMs ?: Double.MAX_VALUE }.forEach {
                            lines.add(it.target)
                        }
                        lines.add("")
                    }

                    if (tcpOnlyList.isNotEmpty()) {
                        lines.add("# -- TCP Only ---------------------------")
                        tcpOnlyList.sortedBy { it.tcpMs ?: Double.MAX_VALUE }.forEach {
                            lines.add(it.target)
                        }
                        lines.add("")
                    }

                    if (pingOnlyList.isNotEmpty()) {
                        lines.add("# -- Ping Only --------------------------")
                        pingOnlyList.sortedBy { it.pingMs ?: Double.MAX_VALUE }.forEach {
                            lines.add(it.target)
                        }
                        lines.add("")
                    }

                    lines.joinToString("\n")
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp)
                .testTag("export_dialog"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CyberGrey),
            border = BorderStroke(1.dp, CyberGold.copy(alpha = 0.3f))
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .fillMaxWidth()
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "خروجی اسکن / Export Preview",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = CyberGold,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = Color.LightGray)
                    }
                }

                Divider(color = Color(0xFF333346), modifier = Modifier.padding(vertical = 10.dp))

                // Scrollable filters and options
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    // Export target query filter (What to base output on)
                    Text(
                        text = "فیلتر خروجی (خروجی بر چه اساسی باشد):",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    // Horizontal Scrollable Flow filters row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "all" to "همه / All",
                            "both" to "Ping + TCP",
                            "tcp_only" to "TCP Only",
                            "ping_only" to "Ping Only",
                            "Cloudflare" to "Cloudflare CDN",
                            "Google" to "Google CDN",
                            "Netlify" to "Netlify CDN",
                            "Vercel" to "Vercel CDN"
                        ).forEach { (filterId, label) ->
                            val isSelected = selectedFilter == filterId
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (isSelected) CyberTeal.copy(alpha = 0.15f) else CyberDark)
                                    .border(
                                        BorderStroke(1.dp, if (isSelected) CyberTeal else Color(0xFF2E2E3E)),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable { selectedFilter = filterId }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    color = if (isSelected) CyberTeal else Color.LightGray,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Format Selection (Raw targets vs complete template with headers)
                    Text(
                        text = "قالب ساختار خروجی / Export Format:",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "python_template" to "قالب اختصاصی @powercodes (توصیه شده)",
                            "plain_domains" to "فقط آی‌پی و دامنه‌ها (یک مورد در هر خط)",
                            "csv" to "خروجی جامع برای Excel (جدول اکسل - CSV)"
                        ).forEach { (formatId, label) ->
                            val isSelected = selectedFormat == formatId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSelected) CyberGold.copy(alpha = 0.05f) else Color.Transparent)
                                    .border(1.dp, if (isSelected) CyberGold.copy(alpha = 0.3f) else Color.Transparent, RoundedCornerShape(6.dp))
                                    .clickable { selectedFormat = formatId }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { selectedFormat = formatId },
                                    colors = RadioButtonDefaults.colors(selectedColor = CyberGold, unselectedColor = CyberMuted)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(label, color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Scrollable code preview
                    Text(
                        text = "پیش‌نمایش خروجی / Output Preview:",
                        color = CyberMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .background(CyberBlack, RoundedCornerShape(8.dp))
                            .border(1.dp, Color(0xFF2E2E3E), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        val scrollStateLine = rememberScrollState()
                        Text(
                            text = if (filteredAndFormattedContent.isEmpty()) "[نتیجه‌ای یافت نشد]" else filteredAndFormattedContent,
                            color = CyberTeal,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollStateLine)
                                .horizontalScroll(rememberScrollState())
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (filteredAndFormattedContent.isBlank()) {
                                    Toast.makeText(context, "یافته‌ای وجود ندارد.", Toast.LENGTH_SHORT).show()
                                } else {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("PowerCodes Scanner Export", filteredAndFormattedContent)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "با موفقیت کپی شد! / Copied to Clipboard", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1.3f)
                                .height(46.dp)
                                .testTag("copy_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = CyberGold, contentColor = CyberBlack),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("کپی کردن در کلیپ‌بورد / Copy", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(0.7f)
                                .height(46.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.LightGray),
                            border = BorderStroke(1.dp, Color(0xFF2E2E3E))
                        ) {
                            Text("بستن / Close", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
