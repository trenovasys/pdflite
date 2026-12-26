package com.trendoc.pdflite.ui.scan

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.trendoc.pdflite.R
import com.trendoc.pdflite.ui.common.ErrorCard
import com.trendoc.pdflite.ui.common.GradientButton
import com.trendoc.pdflite.ui.common.InfoBanner
import com.trendoc.pdflite.ui.common.ResultScreen
import com.trendoc.pdflite.util.CameraCaptureUtils
import com.trendoc.pdflite.util.SafFileUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    onDone: () -> Unit,
    viewModel: ScanViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    val scanLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages?.let { pages ->
                viewModel.onScanned(pages.map { it.imageUri })
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = SafFileUtils.createDocument
    ) { destination -> viewModel.onSaveLocationChosen(destination) }

    LaunchedEffect(uiState.readyToSave) {
        if (uiState.readyToSave) {
            viewModel.onSaveDialogOpened()
            saveLauncher.launch(uiState.defaultSaveName)
        }
    }

    val savedUri = uiState.savedResultUri
    if (savedUri != null) {
        ResultScreen(
            fileName = uiState.savedFileName ?: uiState.defaultSaveName,
            resultUri = savedUri,
            onDone = onDone
        )
        return
    }

    var pendingPhoto by rememberSaveable { mutableStateOf<Uri?>(null) }
    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingPhoto
        pendingPhoto = null
        if (uri != null) {
            if (success) viewModel.onPhotoTaken(uri) else CameraCaptureUtils.deleteIfCapture(context, uri)
        }
    }

    fun openCamera() {
        val uri = CameraCaptureUtils.newCaptureUri(context)
        pendingPhoto = uri
        photoLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) openCamera() else viewModel.onCameraDenied() }

    fun takePhoto() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) openCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val cropImage = uiState.cropImage
    if (cropImage != null) {
        CropEditor(
            image = cropImage,
            isBusy = uiState.isAddingPages,
            onRotate = viewModel::onCropRotate,
            onCancel = viewModel::onCropCancelled,
            onConfirm = viewModel::onCropConfirmed
        )
        return
    }

    fun openScanner() {
        val activity = context as? Activity ?: return
        viewModel.onScannerRequested()
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
            .build()
        GmsDocumentScanning.getClient(options)
            .getStartScanIntent(activity)
            .addOnSuccessListener { sender ->
                viewModel.onScannerOpened()
                scanLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
            .addOnFailureListener { viewModel.onScannerUnavailable() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                title = { Text(stringResource(R.string.tool_scan_label)) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            InfoBanner(stringResource(R.string.scan_intro))

            uiState.errorMessage?.let { message ->
                ErrorCard(message = message, onRetry = ::openScanner)
            }

            val pageCount = uiState.scannedPageCount
            if (uiState.isPreparing || uiState.isAddingPages) {
                CircularProgressIndicator()
                Text(
                    stringResource(if (uiState.isPreparing) R.string.scan_preparing else R.string.common_processing),
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (pageCount == 0) {
                GradientButton(text = stringResource(R.string.scan_start), onClick = ::openScanner)
                OutlinedButton(onClick = ::takePhoto, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.scan_photo))
                }
            } else {
                Text(
                    pluralStringResource(R.plurals.page_count, pageCount, pageCount),
                    style = MaterialTheme.typography.titleMedium
                )
                GradientButton(text = stringResource(R.string.common_save_pdf), onClick = { viewModel.onSaveRequested() })
                OutlinedButton(onClick = ::openScanner, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.scan_add_pages))
                }
                OutlinedButton(onClick = ::takePhoto, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.scan_add_photo))
                }
                TextButton(onClick = { viewModel.onStartOver() }) {
                    Text(stringResource(R.string.scan_start_over))
                }
            }
        }
    }
}
