package studio.bw.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

class MainActivity : AppCompatActivity() {
    private val model by viewModels<StudioModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color.White, onPrimary = Color.Black, background = Color.Black,
                surface = Color(0xFF181818), onSurface = Color.White, surfaceTint = Color.Transparent,
                surfaceContainerHigh = Color(0xFF242424), secondaryContainer = Color.DarkGray,
                onSurfaceVariant = Muted, surfaceVariant = Color.DarkGray
            )) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) {
                    if (model.ready) Studio(model)
                }
            }
        }
    }
}

@Composable
private fun Studio(model: StudioModel) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val session = remember { CameraSession() }
    val edit = model.editor
    val review = model.review
    val photo = model.photo
    var open by remember(edit?.source) { mutableStateOf(false) }
    var tab by remember(edit?.source) { mutableIntStateOf(0) }
    var samples by remember(photo?.source) { mutableStateOf(emptyList<Bitmap>()) }
    var discard by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var filterHint by remember { mutableStateOf<Int?>(null) }

    fun permitted() = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(permitted()) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) {
        granted = it
        denied = !it
    }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) model.importPhoto(uri)
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = permitted()
            if (event == Lifecycle.Event.ON_STOP) model.cancelTimer()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val allow = {
        if (denied) context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)))
        else request.launch(Manifest.permission.CAMERA)
    }

    val saved = model.savedCopy
    LaunchedEffect(saved) {
        if (saved != null) {
            delay(5500)
            model.savedCopy = null
        }
    }
    LaunchedEffect(model.message) {
        if (model.message != 0) {
            delay(3000)
            model.message = 0
        }
    }
    LaunchedEffect(filterHint) {
        if (filterHint != null) {
            delay(950)
            filterHint = null
        }
    }
    BackHandler(enabled = open || edit != null || review != null || model.busy) {
        when {
            review != null -> model.dismissReview()
            model.busy -> model.cancelTimer()
            open -> open = false
            else -> discard = true
        }
    }
    if (discard) Confirm(stringResource(R.string.discard), R.string.discard_action, { discard = false }) {
        discard = false
        model.closeEditor()
    }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth > maxHeight
        val compact = maxHeight < 630.dp
        val panelWidth = minOf(maxWidth * .48f, 380.dp)
        val panelLimit = if (wide) maxHeight else maxHeight * .4f
        val frameArea: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) {
                if (photo == null && (!granted || session.failed)) {
                    Access(granted, denied, allow) { retry++; session.clearFailure() }
                } else {
                    key(retry, photo?.source, model.front) {
                        Finder(model, session, wide, open && review == null, tab,
                            setOpen = { open = it },
                            hint = { filterHint = it },
                            samples = { samples = it })
                    }
                }
                val hint = filterHint
                AnimatedVisibility(hint != null && review == null, enter = fadeIn(), exit = fadeOut()) {
                    val index = hint ?: model.settings.index
                    val name = model.settings.favorites.getOrNull(index - Preset.entries.size)?.name
                        ?: stringResource(model.settings.recipe.preset.label)
                    Text(name, Modifier.background(Color.Black.copy(.68f), CircleShape)
                        .padding(horizontal = 22.dp, vertical = 10.dp), fontSize = 16.sp)
                }
                if (model.message != 0) {
                    Text(stringResource(model.message), Modifier.align(Alignment.TopCenter).padding(12.dp)
                        .background(Color.DarkGray, CircleShape).padding(horizontal = 18.dp, vertical = 10.dp))
                } else if (saved != null) {
                    SavedBar(saved, Modifier.align(Alignment.TopCenter).padding(10.dp))
                }
            }
        }
        val panel: @Composable (Modifier) -> Unit = { modifier ->
            AnimatedVisibility(open, modifier, enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 }) {
                Panel(model, session, tab, { tab = it }, samples, Modifier.fillMaxWidth().heightIn(max = panelLimit))
            }
        }
        val dock: @Composable () -> Unit = {
            if (review != null) {
                ReviewDock(review.uri, model.busy, wide, model::editShot, model::dismissReview)
            } else {
                Dock(model, session, wide, compact, open, { open = it },
                    pickPhoto = { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                    close = { discard = true })
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                frameArea(Modifier.weight(1f).fillMaxHeight())
                if (review == null) panel(Modifier.width(panelWidth))
                dock()
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                frameArea(Modifier.weight(1f).fillMaxWidth())
                if (review == null) panel(Modifier.padding(horizontal = 8.dp))
                dock()
            }
        }
        if (model.busy && review == null) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(.22f))
                .clickable(interactionSource = null, indication = null) { model.cancelTimer() },
                contentAlignment = Alignment.Center) {
                if (model.countdown > 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(model.countdown.toString(), fontSize = 80.sp)
                        Text(stringResource(R.string.cancel_timer), Modifier.background(Color.Black.copy(.6f),
                            CircleShape).padding(10.dp))
                    }
                } else {
                    val label = stringResource(R.string.working)
                    CircularProgressIndicator(Modifier.semantics { contentDescription = label })
                }
            }
        }
    }
}

@Composable
private fun Access(granted: Boolean, denied: Boolean, allow: () -> Unit, retry: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_bw), null, Modifier.size(88.dp))
        Text(stringResource(if (granted) R.string.unavailable else R.string.permission_info),
            Modifier.widthIn(max = 260.dp), textAlign = TextAlign.Center, color = Muted)
        Spacer(Modifier.height(20.dp))
        Button(onClick = if (granted) retry else allow) {
            Text(stringResource(when { granted -> R.string.retry; denied -> R.string.app_settings; else -> R.string.grant }))
        }
    }
}

@Composable
private fun ShareButton(uri: Uri?) {
    val context = LocalContext.current
    Glyph(Icons.Outlined.Share, R.string.share, enabled = uri != null) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }
}

@Composable
private fun SavedBar(uri: Uri, modifier: Modifier) {
    Row(modifier.background(Color.Black.copy(.84f), CircleShape).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.saved), color = Muted, fontSize = 13.sp)
        ShareButton(uri)
    }
}

@Composable
private fun ReviewDock(uri: Uri?, saving: Boolean, wide: Boolean, edit: () -> Unit, resume: () -> Unit) {
    val status = when {
        saving -> R.string.saving
        uri != null -> R.string.saved
        else -> R.string.save_error
    }
    val actions: @Composable () -> Unit = {
        Glyph(Icons.Outlined.Edit, R.string.edit, enabled = !saving, action = edit)
        FilledIconButton(onClick = resume, modifier = Modifier.size(60.dp)) {
            Icon(Icons.Outlined.PhotoCamera, stringResource(R.string.back_to_camera), Modifier.size(30.dp))
        }
        ShareButton(uri)
    }
    Column(if (wide) Modifier.fillMaxHeight().width(104.dp) else Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
        Text(stringResource(status), Modifier.padding(8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        if (wide) actions() else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

@Composable
private fun Dock(model: StudioModel, session: CameraSession, wide: Boolean, compact: Boolean,
                 open: Boolean, setOpen: (Boolean) -> Unit, pickPhoto: () -> Unit, close: () -> Unit) {
    val editing = model.editor != null
    val size = if (compact) 68.dp else 80.dp
    val left: @Composable () -> Unit = {
        if (editing) Glyph(Icons.Outlined.Close, R.string.cancel, action = close)
        else Glyph(Icons.Outlined.PhotoLibrary, R.string.pick_photo, action = pickPhoto)
    }
    val right: @Composable () -> Unit = {
        if (editing) {
            Glyph(Icons.Outlined.RotateRight, R.string.rotate) {
                model.rotate()
            }
        } else {
            Glyph(Icons.Outlined.Cameraswitch, R.string.switch_camera, session.canFlip && session.camera != null) {
                model.front = !session.front
            }
        }
    }
    val shutter: @Composable () -> Unit = {
        val enabled = editing || session.camera != null
        val label = stringResource(if (editing) R.string.save_copy else R.string.take_photo)
        val color = if (enabled) Color.White else Color.DarkGray
        Box(Modifier.size(size).clip(CircleShape).border(2.dp, color, CircleShape)
            .semantics { contentDescription = label }.clickable(enabled = enabled, role = Role.Button) {
                if (editing) model.saveEdit() else model.shoot(session::shoot)
            }.padding(6.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
            if (editing) Icon(Icons.Outlined.Check, null, Modifier.size(32.dp), tint = Color.Black)
        }
    }
    val handle: @Composable () -> Unit = {
        Box(Modifier.pointerInput(Unit) {
            var total = 0f
            detectVerticalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (kotlin.math.abs(total) > 6.dp.toPx()) setOpen(total < 0f) },
                onVerticalDrag = { _, distance -> total += distance }
            )
        }) {
            Glyph(if (open) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                if (open) R.string.close_panel else R.string.open_panel) { setOpen(!open) }
        }
    }
    if (wide) {
        Column(Modifier.fillMaxHeight().width(94.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly) { handle(); right(); shutter(); left() }
    } else {
        Column(Modifier.fillMaxWidth().padding(bottom = if (compact) 6.dp else 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            handle()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically) { left(); shutter(); right() }
        }
    }
}
