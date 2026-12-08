package de.paymypart.app.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import de.paymypart.app.logic.SavedBill
import de.paymypart.app.logic.Settlement
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ReceiptLong
import de.paymypart.app.logic.Money
import de.paymypart.app.logic.SplitCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

@Composable
fun StartScreen(state: UiState, vm: MainViewModel) {
    val context = LocalContext.current
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris -> vm.scan(uris) }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val pages = GmsDocumentScanningResult.fromActivityResultIntent(res.data)?.pages.orEmpty()
            vm.scan(pages.map { it.imageUri })
        }
    }
    fun startScanner() {
        val activity = context as? Activity ?: return
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(4)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
            .addOnSuccessListener { scanner.launch(IntentSenderRequest.Builder(it).build()) }
            // Ohne Google-Play-Dienste: Foto aus der Galerie wählen
            .addOnFailureListener { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(56.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(buildAnnotatedString {
                        append("Pay"); withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("My") }; append("Part")
                    }, style = MaterialTheme.typography.displaySmall)
                    Text("Jeder zahlt genau seinen Teil.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))

            // Hauptaktion
            Surface(
                onClick = { startScanner() }, enabled = !state.scanning, shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.DocumentScanner, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(30.dp))
                    }
                    Text("Bon scannen", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
                    Text(
                        "Kamera erkennt den Bon, schneidet ihn zu und liest alle Positionen, Service und MwSt.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionTile("Aus Galerie", "Foto oder Screenshot", Icons.Rounded.PhotoLibrary, Modifier.weight(1f), !state.scanning) {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                ActionTile("Manuell", "Ohne Foto eingeben", Icons.Rounded.Edit, Modifier.weight(1f), !state.scanning) { vm.startManual() }
            }

            if (state.scanError != null) Banner(Tone.BAD, state.scanError, Icons.Rounded.ErrorOutline)

            if (state.bills.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("Rechnungen", "${state.bills.size} gespeichert", Icons.Rounded.ReceiptLong, Modifier.weight(1f), true) { vm.go(Screen.BILLS) }
                    val open = Settlement.balances(state.bills).net.values.filter { it > 0 }.sum()
                    ActionTile("Salden", if (open > 0) "${Money.format(open, currency = "EUR")} offen" else "Alles beglichen", Icons.Rounded.AccountBalanceWallet,
                        Modifier.weight(1f), true) { vm.go(Screen.BALANCE) }
                }
                SectionLabel("Zuletzt")
                state.bills.take(3).forEach { b -> BillRow(b) { vm.openBill(b) } }
            }

            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lightbulb, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text("So klappt es am besten", style = MaterialTheme.typography.titleMedium)
                }
                Tip("Bon flach auf einen dunklen Tisch legen")
                Tip("Gutes Licht, kein Blitz auf glänzendem Papier")
                Tip("Lange Bons in mehreren Teilen fotografieren (bis zu 4 Bilder)")
                Tip("Unsichere Zeilen werden gelb markiert und lassen sich antippen und korrigieren")
            }
        }

        if (state.scanning) ScanningOverlay()
    }
}

@Composable
private fun ActionTile(title: String, text: String, icon: ImageVector, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, modifier = modifier) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun BillRow(b: SavedBill, onClick: () -> Unit) {
    val res = SplitCalculator.calculate(b.persons, b.receipt)
    val debtors = res.persons.filter { it.person.id != b.payerId && it.totalCents > 0 }
    val open = debtors.filter { it.person.id !in b.paid }
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (b.group != null) Text(b.group.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(b.receipt.merchant.ifBlank { "Rechnung" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dateFormat.format(Date(b.createdAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    AvatarStack(b.persons, 20.dp)
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Money.format(res.grandTotalCents, currency = b.currency), style = MaterialTheme.typography.titleMedium)
                if (b.currency != "EUR" && b.eurRate != null) Text("≈ " + Money.format((res.grandTotalCents * b.eurRate).toLong(), currency = "EUR"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when {
                    b.payerId == null -> Pill("Zahler fehlt", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    open.isEmpty() -> Pill("Alles bezahlt", Status.ok.container, Status.ok.content)
                    else -> Pill("${open.size} offen · ${Money.format(open.sumOf { it.totalCents }, currency = b.currency)}", Status.warn.container, Status.warn.content)
                }
            }
        }
    }
}

private val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)

@Composable
private fun Tip(text: String) {
    Row {
        Box(Modifier.padding(top = 8.dp).size(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ScanningOverlay() {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        AppCard(Modifier.padding(32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Bon wird gelesen …", style = MaterialTheme.typography.titleMedium)
                    Text("3 Durchgänge, Summe wird geprüft", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Logo Variante A: Kassenbon, auf dem genau eine Zeile markiert ist. */
@Composable
fun AppLogo(size: Dp) {
    val teal = Color(0xFF0F766E)
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 100f
        drawRoundRect(teal, cornerRadius = CornerRadius(22 * s))
        val p = Path().apply {
            moveTo(28 * s, 18 * s); lineTo(72 * s, 18 * s); lineTo(72 * s, 80 * s)
            var x = 72f; var up = true
            while (x > 28f) { x -= 5.5f; lineTo(x * s, (if (up) 85 else 80) * s); up = !up }
            close()
        }
        drawPath(p, Color.White)
        drawRoundRect(Color(0xFFCBD5E1), Offset(36 * s, 29 * s), Size(28 * s, 5 * s), CornerRadius(2.5f * s))
        drawRoundRect(Color(0xFFF97316), Offset(33 * s, 42 * s), Size(34 * s, 9 * s), CornerRadius(4.5f * s))
        drawRoundRect(Color(0xFFCBD5E1), Offset(36 * s, 59 * s), Size(20 * s, 5 * s), CornerRadius(2.5f * s))
    }
}
