package no.mummi.samling.ui.screens

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.Role
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Check
import android.media.MediaActionSound
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import no.mummi.samling.MummiApplication
import no.mummi.samling.R
import no.mummi.samling.data.PhotoKind
import java.io.File

@Composable
fun CameraScreen(
    initialKind: PhotoKind,
    guided: Boolean,
    onCaptured: (PhotoKind, String) -> Unit,
    onFinished: (Map<PhotoKind, String>) -> Unit,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA) }

    if (granted) {
        CameraContent(initialKind, guided, onCaptured, onFinished)
    } else {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.camera_permission_text), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }, Modifier.padding(top = 16.dp)) {
                Text(stringResource(R.string.camera_permission_action))
            }
        }
    }
}

@Composable
private fun CameraContent(
    initialKind: PhotoKind,
    guided: Boolean,
    onCaptured: (PhotoKind, String) -> Unit,
    onFinished: (Map<PhotoKind, String>) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val store = (context.applicationContext as MummiApplication).photoStore

    // Saveable, so turning the phone (to shoot the bottom) does not start the run over.
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    // Guided mode: one run through Side 1 -> Side 2 -> Bottom, then on to the suggestion step.
    val taken = rememberSaveable(saver = TakenSaver) { mutableStateMapOf<PhotoKind, String>() }
    var lens by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var busy by remember { mutableStateOf(false) }
    val view = LocalView.current
    val shutter = remember { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }
    DisposableEffect(shutter) { onDispose { shutter.release() } }
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    val preview = remember { Preview.Builder().build().apply { setSurfaceProvider { surfaceRequest = it } } }
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    }

    LaunchedEffect(lens) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        val selector = CameraSelector.Builder().requireLensFacing(lens).build()
        try {
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            awaitCancellation()
        } catch (e: IllegalArgumentException) {
            // No camera with this lens (e.g. no front camera): fall back to the back camera.
            lens = CameraSelector.LENS_FACING_BACK
        } finally {
            provider.unbindAll()
        }
    }

    /** A photo is ready. In guided mode move on to the next side, or finish when all are taken. */
    fun accept(name: String) {
        if (!guided) { onCaptured(kind, name); return }
        store.delete(taken[kind]) // retaking a side replaces it
        taken[kind] = name
        val next = PhotoKind.entries.firstOrNull { it !in taken }
        if (next == null) onFinished(taken.toMap()) else { kind = next; busy = false }
    }

    /** Skip the current side; finish when nothing is left to take. */
    fun skip() {
        val next = PhotoKind.entries.firstOrNull { it !in taken && it != kind }
        if (next == null) onFinished(taken.toMap()) else kind = next
    }

    fun fail() = Toast.makeText(context, R.string.camera_error, Toast.LENGTH_SHORT).show()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching { store.import(uri) }
                .onSuccess { accept(it) }
                .onFailure { fail(); busy = false }
        }
    }

    fun capture() {
        if (busy) return
        busy = true
        // the phone's own shutter click and a short tick, so it is clear the photo was taken
        shutter.play(MediaActionSound.SHUTTER_CLICK)
        view.performHapticFeedback(
            if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP
        )
        val tmp = File.createTempFile("capture", ".jpg", context.cacheDir)
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(tmp).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    scope.launch {
                        runCatching { store.import(android.net.Uri.fromFile(tmp)) }
                            .onSuccess { accept(it) }
                            .onFailure { fail(); busy = false }
                        tmp.delete()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    tmp.delete()
                    fail()
                    busy = false
                }
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            surfaceRequest?.let { CameraXViewfinder(it, Modifier.fillMaxSize()) }
            FrameGuide(Modifier.padding(top = 24.dp, bottom = 104.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp, start = 16.dp, end = 16.dp),
            ) {
                Text(
                    (if (guided) stringResource(R.string.camera_step, kind.ordinal + 1, PhotoKind.entries.size) + " · " else "") + stringResource(
                        when (kind) {
                            PhotoKind.Motif -> R.string.camera_hint_motif
                            PhotoKind.MotifBack -> R.string.camera_hint_motif_back
                            PhotoKind.Bottom -> R.string.camera_hint_bottom
                        }
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        SingleChoiceSegmentedButtonRow(Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp)) {
            PhotoKind.entries.forEachIndexed { index, k ->
                SegmentedButton(
                    selected = kind == k,
                    onClick = { kind = k },
                    shape = SegmentedButtonDefaults.itemShape(index, PhotoKind.entries.size),
                    // The check mark means "photo taken", not "selected": the side being taken shows only by its colour.
                    icon = {
                        if (guided && k in taken) Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(SegmentedButtonDefaults.IconSize))
                    },
                ) {
                    Text(
                        stringResource(
                            when (k) {
                                PhotoKind.Motif -> R.string.kind_motif
                                PhotoKind.MotifBack -> R.string.kind_motif_back
                                PhotoKind.Bottom -> R.string.kind_bottom
                            }
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (guided) {
            Row(
                Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(onClick = { skip() }) { Text(stringResource(R.string.camera_skip)) }
                Button(onClick = { onFinished(taken.toMap()) }, enabled = taken.isNotEmpty()) {
                    Text(stringResource(R.string.camera_done))
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.size(56.dp),
            ) { Icon(Icons.Rounded.PhotoLibrary, stringResource(R.string.photo_pick)) }

            Box(
                Modifier.size(80.dp).border(4.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .padding(8.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface)
                    .clickable(enabled = !busy, role = Role.Button, onClickLabel = stringResource(R.string.action_take_photo)) { capture() },
            )

            FilledTonalIconButton(
                onClick = {
                    lens = if (lens == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT
                    else CameraSelector.LENS_FACING_BACK
                },
                modifier = Modifier.size(56.dp),
            ) { Icon(Icons.Rounded.FlipCameraAndroid, stringResource(R.string.camera_flip)) }
        }
    }
}

/** The photos taken so far in a guided run, kept across a rotation as "Kind=file" strings. */
private val TakenSaver = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateMap<PhotoKind, String>, String>(
    save = { map -> map.map { (k, v) -> "${k.name}=$v" } },
    restore = { list ->
        mutableStateMapOf<PhotoKind, String>().apply {
            list.forEach { e -> val (k, v) = e.split("=", limit = 2); PhotoKind.entries.firstOrNull { it.name == k }?.let { put(it, v) } }
        }
    },
)

/** Dashed rounded frame to aim at. */
@Composable
private fun FrameGuide(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxHeight().aspectRatio(0.8f)) {
        drawRoundRect(
            color = color,
            size = Size(size.width, size.height),
            cornerRadius = CornerRadius(32.dp.toPx()),
            style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f))),
        )
    }
}
