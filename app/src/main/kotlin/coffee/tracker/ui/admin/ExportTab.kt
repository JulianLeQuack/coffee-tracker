package coffee.tracker.ui.admin

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import coffee.tracker.kiosk.LocalKiosk
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import coffee.tracker.AppContainer
import coffee.tracker.core.export.ExportReport
import coffee.tracker.core.model.Settings
import coffee.tracker.core.restore.RestoreResult
import coffee.tracker.export.ExportFolderPermission
import java.time.format.DateTimeFormatter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ExportTab(container: AppContainer) {
    val kiosk = LocalKiosk.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var settings by remember { mutableStateOf<Settings?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var resultIsError by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    val format = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(container.zone) }

    LaunchedEffect(reload) { settings = container.repository.settings() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) scope.launch {
            try {
                ExportFolderPermission.persist(context, uri)
                val current = container.repository.settings()
                container.repository.saveSettings(current.copy(exportFolderUri = uri.toString()))
                result = "Ordner gespeichert"
                resultIsError = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                result = "Ordner konnte nicht gespeichert werden: ${e.message}"
                resultIsError = true
            }
            reload++
        }
    }

    val s = settings ?: return
    val folderUri = s.exportFolderUri
    val permissionOk = folderUri != null && runCatching { ExportFolderPermission.hasPermission(context, Uri.parse(folderUri)) }.getOrDefault(false)

    AdminPage {
        Text("Export", style = MaterialTheme.typography.headlineMedium)

        Text("USB-Ordner", style = MaterialTheme.typography.titleLarge)
        Text(
            when {
                folderUri == null -> "Nicht festgelegt"
                permissionOk -> "Festgelegt, Zugriff erlaubt"
                else -> "Festgelegt, aber Zugriff nicht mehr erlaubt. Bitte Ordner neu wählen."
            },
        )
        if (folderUri != null) Text(Uri.parse(folderUri).lastPathSegment ?: folderUri, style = MaterialTheme.typography.bodySmall)
        BigButton("USB-Ordner wählen", {
            kiosk?.suspendForSystemUi() // the system folder picker cannot open inside lock task
            picker.launch(null)
        })
        Text("Letzter Export: " + (s.lastExportAt?.let { format.format(it) } ?: "noch nie"))
        // Spec: if the stick was missing at export time, the admin mode shows a warning.
        val exportOverdue = folderUri != null && (s.lastExportAt == null ||
            java.time.Duration.between(s.lastExportAt, container.clock.instant()) > java.time.Duration.ofHours(26))
        if (exportOverdue) {
            Text(
                "Warnung: Der letzte Export ist älter als einen Tag. USB-Stick prüfen und „Jetzt exportieren“ tippen.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        HorizontalDivider()

        BigButton("Jetzt exportieren", {
            busy = true
            result = null
            scope.launch {
                try {
                    when (val r = container.exportService(folderUri!!).export()) {
                        is ExportReport.Success -> {
                            result = "Export erfolgreich (${r.writtenFiles.size} Dateien):\n" + r.writtenFiles.joinToString("\n")
                            resultIsError = false
                        }
                        is ExportReport.Failure -> {
                            result = "USB-Stick nicht gefunden? (${r.message})"
                            resultIsError = true
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    result = "USB-Stick nicht gefunden? (${e.message})"
                    resultIsError = true
                }
                busy = false
                reload++
            }
        }, enabled = folderUri != null && !busy)

        HorizontalDivider()
        Text("Wiederherstellen", style = MaterialTheme.typography.titleLarge)
        Text("Liest den neuesten Stand (nutzer-JJJJ-MM-TT.csv und einstellungen-JJJJ-MM-TT.json) vom USB-Ordner. Die Buchungshistorie wird nicht wiederhergestellt; Guthaben werden als Übertrag gebucht.")
        BigButton("Wiederherstellen", { confirmRestore = true }, enabled = folderUri != null && !busy)

        result?.let {
            Text(it, color = if (resultIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
        }
    }

    if (confirmRestore && folderUri != null) {
        AdminDialog(
            title = "Wirklich wiederherstellen?", onDismiss = { confirmRestore = false }, confirmText = "Ja, alles ersetzen",
            onConfirm = {
                confirmRestore = false
                busy = true
                result = null
                scope.launch {
                    try {
                        when (val r = container.restoreService(folderUri).restore()) {
                            is RestoreResult.Success -> {
                                result = "Wiederherstellung erfolgreich: ${r.userCount} Nutzer, ${r.productCount} Produkte, ${r.carryOverCount} Übertragsbuchungen"
                                resultIsError = false
                            }
                            is RestoreResult.Invalid -> {
                                result = "Wiederherstellung fehlgeschlagen: ${r.message}"
                                resultIsError = true
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        result = "Wiederherstellung fehlgeschlagen: ${e.message}"
                        resultIsError = true
                    }
                    busy = false
                    reload++
                }
            },
        ) {
            Text(
                "Alle Daten auf dem Tablet werden ersetzt",
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error,
            )
            Text("Nutzer, Produkte und Einstellungen werden durch den Stand auf dem USB-Stick ersetzt. Das kann nicht rückgängig gemacht werden.")
        }
    }
}
