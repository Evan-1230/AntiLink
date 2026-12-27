package com.antigravity.remote.shell.ui

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.qr.QrCodeDecoder
import com.antigravity.remote.shell.qr.QrScanTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val QR_DIALOG_TAG = "QrScannerDialog"

@Composable
fun QrScannerDialog(
  target: QrScanTarget,
  onDismiss: () -> Unit,
  onQrDecoded: (String) -> Unit,
) {
  val context = LocalContext.current
  val res = LocalAppResources.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()

  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
    )
  }
  var requestedOnce by remember { mutableStateOf(false) }
  var torchEnabled by remember { mutableStateOf(false) }
  var hasFlashUnit by remember { mutableStateOf(false) }
  var boundCamera by remember { mutableStateOf<Camera?>(null) }
  var cameraError by remember { mutableStateOf<String?>(null) }
  var isDecodingGallery by remember { mutableStateOf(false) }
  var galleryError by remember { mutableStateOf<String?>(null) }

  val deliveredFlag = remember(target) { AtomicBoolean(false) }
  val latestOnQrDecoded by rememberUpdatedState(onQrDecoded)
  val deliverOnce: (String) -> Unit = { raw ->
    if (deliveredFlag.compareAndSet(false, true)) {
      latestOnQrDecoded(raw)
    }
  }

  val cameraPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasCameraPermission = granted
  }

  val galleryPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      galleryError = null
      isDecodingGallery = true
      scope.launch {
        val decoded = withContext(Dispatchers.IO) {
          try {
            QrCodeDecoder.decodeFromUri(context, uri)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Log.w(QR_DIALOG_TAG, "QR gallery decode failed: ${e.javaClass.simpleName}")
            null
          }
        }
        isDecodingGallery = false
        if (!decoded.isNullOrBlank()) {
          deliverOnce(decoded)
        } else {
          galleryError = res.getString(R.string.qr_gallery_not_found)
        }
      }
    }
  }

  LaunchedEffect(Unit) {
    if (!hasCameraPermission && !requestedOnce) {
      requestedOnce = true
      cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  LaunchedEffect(torchEnabled, boundCamera) {
    val cam = boundCamera ?: return@LaunchedEffect
    if (cam.cameraInfo.hasFlashUnit()) {
      try {
        val future = cam.cameraControl.enableTorch(torchEnabled)
        future.addListener(
          {
            try {
              future.get()
            } catch (e: ExecutionException) {
              Log.w(QR_DIALOG_TAG, "Torch toggle failed: ${e.cause?.javaClass?.simpleName ?: e.javaClass.simpleName}")
            } catch (_: InterruptedException) {
              Thread.currentThread().interrupt()
            } catch (_: java.util.concurrent.CancellationException) {
              // Ignored when superseded by another toggle or camera unbind.
            }
          },
          ContextCompat.getMainExecutor(context),
        )
      } catch (e: Exception) {
        Log.w(QR_DIALOG_TAG, "Torch toggle request failed: ${e.javaClass.simpleName}")
      }
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      decorFitsSystemWindows = false,
    ),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color(0xFF070A10)),
    ) {
      // Camera Preview Layer
      if (hasCameraPermission && cameraError == null) {
        val previewView = remember {
          PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
          }
        }

        DisposableEffect(lifecycleOwner, previewView, target) {
          val analysisExecutor = Executors.newSingleThreadExecutor()
          val providerFuture = ProcessCameraProvider.getInstance(context)
          val mainExec = ContextCompat.getMainExecutor(context)
          val disposed = AtomicBoolean(false)
          var localProvider: ProcessCameraProvider? = null
          var localPreview: Preview? = null
          var localAnalysis: ImageAnalysis? = null

          providerFuture.addListener(
            {
              if (disposed.get() || analysisExecutor.isShutdown) return@addListener
              try {
                val provider = providerFuture.get()
                if (disposed.get() || analysisExecutor.isShutdown) return@addListener
                localProvider = provider

                val preview = Preview.Builder().build().apply {
                  surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                  .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                  .build()
                  .apply {
                    setAnalyzer(analysisExecutor) { imageProxy ->
                      try {
                        if (!disposed.get() && !deliveredFlag.get()) {
                          val luminance = QrCodeDecoder.extractTightLuminance(imageProxy)
                          val decoded = QrCodeDecoder.decodeLuminance(
                            luminance = luminance,
                            width = imageProxy.width,
                            height = imageProxy.height,
                          )
                          if (!decoded.isNullOrBlank()) {
                            mainExec.execute {
                              if (!disposed.get()) deliverOnce(decoded)
                            }
                          }
                        }
                      } catch (e: Exception) {
                        Log.w(QR_DIALOG_TAG, "QR frame decode failed: ${e.javaClass.simpleName}")
                      } finally {
                        imageProxy.close()
                      }
                    }
                  }

                localPreview = preview
                localAnalysis = analysis
                val camera = provider.bindToLifecycle(
                  lifecycleOwner,
                  CameraSelector.DEFAULT_BACK_CAMERA,
                  preview,
                  analysis,
                )
                boundCamera = camera
                hasFlashUnit = camera.cameraInfo.hasFlashUnit()
              } catch (e: Exception) {
                if (e is InterruptedException) {
                  Thread.currentThread().interrupt()
                }
                Log.w(QR_DIALOG_TAG, "Camera initialization failed: ${e.javaClass.simpleName}")
                val provider = localProvider
                val p = localPreview
                val a = localAnalysis
                a?.clearAnalyzer()
                if (provider != null && (p != null || a != null)) {
                  val useCases = listOfNotNull(p, a).toTypedArray()
                  try {
                    provider.unbind(*useCases)
                  } catch (unbindErr: Exception) {
                    Log.w(QR_DIALOG_TAG, "Camera unbind after error failed: ${unbindErr.javaClass.simpleName}")
                  }
                }
                localPreview = null
                localAnalysis = null
                boundCamera = null
                hasFlashUnit = false
                torchEnabled = false
                cameraError = res.getString(R.string.qr_cam_preview_err)
              }
            },
            mainExec,
          )

          onDispose {
            disposed.set(true)
            val provider = localProvider
            val p = localPreview
            val a = localAnalysis
            a?.clearAnalyzer()
            if (provider != null && (p != null || a != null)) {
              val useCases = listOfNotNull(p, a).toTypedArray()
              try {
                provider.unbind(*useCases)
              } catch (e: Exception) {
                Log.w(QR_DIALOG_TAG, "Camera unbind failed: ${e.javaClass.simpleName}")
              }
            }
            localPreview = null
            localAnalysis = null
            localProvider = null
            boundCamera = null
            hasFlashUnit = false
            analysisExecutor.shutdownNow()
          }
        }

        AndroidView(
          factory = { previewView },
          modifier = Modifier.fillMaxSize(),
        )

        ScannerViewfinderOverlay(modifier = Modifier.fillMaxSize())
      } else {
        // Fallback when camera permission denied or camera unavailable
        Column(
          modifier = Modifier
            .align(Alignment.Center)
            .padding(horizontal = 28.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF141B29),
            border = BorderStroke(1.dp, Color(0xFF2B364D)),
          ) {
            Column(
              modifier = Modifier.padding(22.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                tint = Color(0xFF87A9FF),
                modifier = Modifier.size(44.dp),
              )
              Spacer(Modifier.height(12.dp))
              Text(
                text = if (cameraError != null) appString(R.string.qr_cam_err_title) else appString(R.string.qr_cam_perm_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                textAlign = TextAlign.Center,
              )
              Spacer(Modifier.height(6.dp))
              Text(
                text = cameraError ?: appString(R.string.qr_cam_perm_desc),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFA7B4CA),
                textAlign = TextAlign.Center,
              )
              if (!hasCameraPermission) {
                Spacer(Modifier.height(14.dp))
                Button(onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }) {
                  Text(appString(R.string.qr_cam_grant_btn))
                }
              }
            }
          }
        }
      }

      // Top Toolbar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 12.dp, vertical = 10.dp)
          .align(Alignment.TopCenter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.52f),
        ) {
          IconButton(onClick = onDismiss) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = appString(R.string.action_close),
              tint = Color.White,
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(999.dp),
          color = Color.Black.copy(alpha = 0.52f),
        ) {
          Text(
            text = when (target) {
              QrScanTarget.REMOTE_URL -> appString(R.string.qr_title_remote_url)
              QrScanTarget.BRIDGE_PAIRING -> appString(R.string.qr_title_bridge_pair)
            },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
          )
        }

        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.52f),
        ) {
          IconButton(
            enabled = hasFlashUnit,
            onClick = { torchEnabled = !torchEnabled },
          ) {
            Icon(
              imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
              contentDescription = if (torchEnabled) "Flashlight on" else "Flashlight off",
              tint = if (!hasFlashUnit) Color.White.copy(alpha = 0.35f)
              else if (torchEnabled) Color(0xFFFACC15)
              else Color.White,
            )
          }
        }
      }

      // Bottom Gallery Action Dock + Error Banner
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 52.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        AnimatedVisibility(visible = !galleryError.isNullOrBlank()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF7F1D1D).copy(alpha = 0.92f),
            border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.6f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 12.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = Color(0xFFFECACA),
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = galleryError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
              )
            }
          }
        }

        if (hasCameraPermission && cameraError == null) {
          Text(
            text = appString(R.string.qr_scan_hint),
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 14.dp),
          )
        }

        Surface(
          onClick = {
            if (!isDecodingGallery) {
              galleryPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
              )
            }
          },
          shape = RoundedCornerShape(999.dp),
          color = Color(0xFF1D293F),
          border = BorderStroke(1.2.dp, Color(0xFF87A9FF).copy(alpha = 0.7f)),
          shadowElevation = 6.dp,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (isDecodingGallery) {
              CircularProgressIndicator(
                color = Color(0xFF87A9FF),
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text = appString(R.string.qr_gallery_decoding),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                tint = Color(0xFF87A9FF),
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = appString(R.string.qr_gallery_btn),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ScannerViewfinderOverlay(modifier: Modifier = Modifier) {
  val transition = rememberInfiniteTransition(label = "qr_scan_line")
  val lineProgress by transition.animateFloat(
    initialValue = 0.08f,
    targetValue = 0.92f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 2000, easing = LinearEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "scan_line_y",
  )

  Canvas(modifier = modifier) {
    val boxSize = minOf(size.width, size.height) * 0.66f
    val left = (size.width - boxSize) / 2f
    val top = (size.height - boxSize) * 0.44f
    val right = left + boxSize
    val bottom = top + boxSize
    val scrim = Color.Black.copy(alpha = 0.56f)

    // Outer 4 scrim bands leaving center transparent
    drawRect(color = scrim, topLeft = Offset.Zero, size = Size(size.width, top))
    drawRect(color = scrim, topLeft = Offset(0f, bottom), size = Size(size.width, size.height - bottom))
    drawRect(color = scrim, topLeft = Offset(0f, top), size = Size(left, boxSize))
    drawRect(color = scrim, topLeft = Offset(right, top), size = Size(size.width - right, boxSize))

    // Subtle border
    drawRect(
      color = Color.White.copy(alpha = 0.25f),
      topLeft = Offset(left, top),
      size = Size(boxSize, boxSize),
      style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()),
    )

    // Corner brackets
    val cornerLen = 28.dp.toPx()
    val strokeW = 3.5.dp.toPx()
    val accent = Color(0xFF87A9FF)

    // Top-left
    drawLine(accent, Offset(left, top), Offset(left + cornerLen, top), strokeW, cap = StrokeCap.Round)
    drawLine(accent, Offset(left, top), Offset(left, top + cornerLen), strokeW, cap = StrokeCap.Round)
    // Top-right
    drawLine(accent, Offset(right - cornerLen, top), Offset(right, top), strokeW, cap = StrokeCap.Round)
    drawLine(accent, Offset(right, top), Offset(right, top + cornerLen), strokeW, cap = StrokeCap.Round)
    // Bottom-left
    drawLine(accent, Offset(left, bottom - cornerLen), Offset(left, bottom), strokeW, cap = StrokeCap.Round)
    drawLine(accent, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeW, cap = StrokeCap.Round)
    // Bottom-right
    drawLine(accent, Offset(right - cornerLen, bottom), Offset(right, bottom), strokeW, cap = StrokeCap.Round)
    drawLine(accent, Offset(right, bottom - cornerLen), Offset(right, bottom), strokeW, cap = StrokeCap.Round)

    // Animated scan line
    val scanY = top + boxSize * lineProgress
    drawLine(
      color = Color(0xFF3DDB85).copy(alpha = 0.85f),
      start = Offset(left + 12.dp.toPx(), scanY),
      end = Offset(right - 12.dp.toPx(), scanY),
      strokeWidth = 2.dp.toPx(),
      cap = StrokeCap.Round,
    )
  }
}
