package coffee.tracker.ui.admin

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import coffee.tracker.kiosk.LocalKiosk
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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
import coffee.tracker.core.restore.RestorePoint
import coffee.tracker.core.restore.RestoreResult
import coffee.tracker.export.ExportFolderPermission
import java.time.format.DateTimeFormatter
import java.util.Locale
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
    // Restore is two steps: pick a backup date, then confirm that date.
    var restorePoints by remember { mutableStateOf<List<RestorePoint>?>(null) }
    var selectedPoint by remember { mutableStateOf<RestorePoint?>(null) }
    var confirmPoint by remember { mutableStateOf<RestorePoint?>(null) }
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
                            result = "Export erfolgreich (${r.writtenFiles.size} Dateien) im Ordner ${r.folder}:\n" +
                                r.writtenFiles.joinToString("\n")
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
        Text("Wählt eine Sicherung (nutzer-JJJJ-MM-TT_HH-MM.csv und einstellungen-JJJJ-MM-TT_HH-MM.json) im USB-Ordner aus. Die Buchungshistorie wird nicht wiederhergestellt; Guthaben werden als Übertrag gebucht.")
        BigButton("Wiederherstellen", {
            busy = true
            result = null
            scope.launch {
                try {
                    val found = container.restoreService(folderUri!!).restorePoints()
                    if (found.isEmpty()) {
                        result = "Keine vollständige Sicherung im USB-Ordner gefunden."
                        resultIsError = true
                    } else {
                        selectedPoint = found.first()
                        restorePoints = found
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    result = "USB-Stick nicht gefunden? (${e.message})"
                    resultIsError = true
                }
                busy = false
            }
        }, enabled = folderUri != null && !busy)

        result?.let {
            Text(it, color = if (resultIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
        }
    }

    val points = restorePoints
    if (points != null) {
        AdminDialog(
            title = "Sicherung auswählen",
            onDismiss = { restorePoints = null },
            confirmText = "Weiter",
            confirmEnabled = selectedPoint != null,
            onConfirm = {
                confirmPoint = selectedPoint
                restorePoints = null
            },
        ) {
            Text("Welcher Stand soll wiederhergestellt werden? Der neueste ist vorausgewählt.")
            Column(Modifier.selectableGroup()) {
                points.forEach { point ->
                    Row(
                        Modifier.fillMaxWidth().height(52.dp)
                            .selectable(selected = point == selectedPoint, onClick = { selectedPoint = point }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = point == selectedPoint, onClick = null)
                        Text(restorePointLabel(point), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }

    val point = confirmPoint
    if (point != null && folderUri != null) {
        AdminDialog(
            title = "Stand vom ${restorePointLabel(point)} wiederherstellen?", onDismiss = { confirmPoint = null }, confirmText = "Ja, alles ersetzen",
            onConfirm = {
                confirmPoint = null
                busy = true
                result = null
                scope.launch {
                    try {
                        when (val r = container.restoreService(folderUri).restore(point)) {
                            is RestoreResult.Success -> {
                                result = "Wiederherstellung (Stand ${restorePointLabel(point)}) erfolgreich: ${r.userCount} Nutzer, ${r.productCount} Produkte, ${r.carryOverCount} Übertragsbuchungen"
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
            Text("Nutzer, Produkte und Einstellungen werden durch den Stand vom ${restorePointLabel(point)} ersetzt (${point.csvPath}, ${point.jsonPath}). Das kann nicht rückgängig gemacht werden.")
        }
    }
}

private val restoreDateFormat = DateTimeFormatter.ofPattern("EEEE, dd.MM.yyyy", Locale.GERMAN)

/** "Donnerstag, 10.12.2026, 23:30 Uhr" (older files without time: no time), or a hint for undated files. */
internal fun restorePointLabel(point: RestorePoint): String {
    val stamp = point.stamp ?: return "Export ohne Datum"
    val day = restoreDateFormat.format(stamp.date)
    return stamp.time?.let { "$day, %02d:%02d Uhr".format(it.hour, it.minute) } ?: day
}
