package com.trendoc.pdflite.nav

import com.trendoc.pdflite.R
import androidx.compose.ui.res.stringResource
import com.trendoc.pdflite.di.appContainer
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.trendoc.pdflite.billing.EntitlementRepository
import com.trendoc.pdflite.onboarding.OnboardingRepository
import com.trendoc.pdflite.onboarding.OnboardingScreen
import com.trendoc.pdflite.ui.billing.BillingScreen
import com.trendoc.pdflite.ui.capture.CaptureScreen
import com.trendoc.pdflite.ui.common.AdBanner
import com.trendoc.pdflite.ui.compress.CompressScreen
import com.trendoc.pdflite.ui.fillforms.FillFormsScreen
import com.trendoc.pdflite.ui.files.FilesScreen
import com.trendoc.pdflite.ui.home.HomeScreen
import com.trendoc.pdflite.ui.imagetopdf.ImageToPdfScreen
import com.trendoc.pdflite.ui.merge.MergeScreen
import com.trendoc.pdflite.ui.pdftoimage.PdfToImageScreen
import com.trendoc.pdflite.ui.picker.PdfPickerScreen
import com.trendoc.pdflite.ui.recents.RecentsScreen
import com.trendoc.pdflite.ui.scan.ScanScreen
import com.trendoc.pdflite.ui.settings.AppearanceScreen
import com.trendoc.pdflite.ui.split.SplitScreen
import com.trendoc.pdflite.ui.stamp.StampTextScreen
import com.trendoc.pdflite.ui.view.ViewPdfScreen

object Routes {
    const val HOME = "home"
    const val PICKER_DEMO = "picker"
    const val MERGE = "merge"
    const val SPLIT = "split"
    const val COMPRESS = "compress"
    const val IMAGE_TO_PDF = "image_to_pdf"
    const val PDF_TO_IMAGE = "pdf_to_image"
    const val VIEW_PDF = "view_pdf"
    const val FILL_FORMS = "fill_forms"
    const val ADD_TEXT = "add_text"
    const val SCAN = "scan"
    const val CAPTURE = "capture"
    const val APPEARANCE = "appearance"
    const val BILLING = "billing"
    const val FILES = "files"
    const val RECENTS = "recents"
    const val ONBOARDING = "onboarding"
}

@Composable
fun TrenDocNavHost() {
    val context = LocalContext.current
    val onboardingRepository = context.appContainer.onboarding
    val hasCompletedOnboarding by onboardingRepository.hasCompletedOnboarding.collectAsState(initial = null)
    val completed = hasCompletedOnboarding ?: return

    val navController = rememberNavController()
    val pendingUri by PendingPdfIntent.uri.collectAsState()

    LaunchedEffect(pendingUri) {
        if (pendingUri != null) {
            navController.navigate(Routes.VIEW_PDF)
        }
    }

    val entitlementRepository = context.appContainer.entitlements
    val isAdFree by entitlementRepository.isAdFree.collectAsState(initial = false)

    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val showNavigation = currentRoute != Routes.ONBOARDING
    val onTabSelected: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        if (isLandscape && showNavigation) {
            SideNavRail(currentRoute = currentRoute, onTabSelected = onTabSelected)
        }
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
        NavHost(
            navController = navController,
            startDestination = if (completed) Routes.HOME else Routes.ONBOARDING,
            modifier = Modifier.weight(1f)
        ) {
            composable(Routes.ONBOARDING) {
                val scope = rememberCoroutineScope()
                OnboardingScreen(onDone = {
                    scope.launch { onboardingRepository.setCompleted() }
                    navController.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                })
            }
            composable(Routes.HOME) {
                HomeScreen(
                    onToolSelected = { route -> navController.navigate(route) },
                    onOpenBilling = { navController.navigate(Routes.BILLING) },
                    onOpenRecents = { navController.navigate(Routes.RECENTS) },
                    onOpenFile = { uri -> PendingPdfIntent.uri.value = uri }
                )
            }
            composable(Routes.BILLING) {
                BillingScreen(onDone = { navController.popBackStack() })
            }
            composable(Routes.APPEARANCE) {
                AppearanceScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.PICKER_DEMO) {
                PdfPickerScreen()
            }
            composable(Routes.MERGE) {
                MergeScreen(onDone = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                })
            }
            composable(Routes.SPLIT) {
                SplitScreen(
                    initialUri = PendingSplitUri.consume(),
                    onDone = { navController.popBackStack() }
                )
            }
            composable(Routes.COMPRESS) {
                CompressScreen(
                    initialUri = PendingCompressUri.consume(),
                    onDone = { navController.popBackStack() }
                )
            }
            composable(Routes.IMAGE_TO_PDF) {
                ImageToPdfScreen(onDone = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                })
            }
            composable(Routes.PDF_TO_IMAGE) {
                PdfToImageScreen(onDone = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                })
            }
            composable(Routes.VIEW_PDF) {
                ViewPdfScreen(
                    initialUri = PendingPdfIntent.consume(),
                    onDone = { navController.popBackStack(Routes.HOME, inclusive = false) },
                    onExtractPage = { uri ->
                        PendingSplitUri.uri.value = uri
                        navController.navigate(Routes.SPLIT)
                    },
                    onCompress = { uri ->
                        PendingCompressUri.uri.value = uri
                        navController.navigate(Routes.COMPRESS)
                    },
                    onFillForms = { uri ->
                        PendingFillFormsUri.uri.value = uri
                        navController.navigate(Routes.FILL_FORMS)
                    },
                    onAddText = { uri ->
                        PendingAddTextUri.uri.value = uri
                        navController.navigate(Routes.ADD_TEXT)
                    }
                )
            }
            composable(Routes.CAPTURE) {
                CaptureScreen(onDone = { navController.popBackStack(Routes.HOME, inclusive = false) })
            }
            composable(Routes.SCAN) {
                ScanScreen(onDone = { navController.popBackStack(Routes.HOME, inclusive = false) })
            }
            composable(Routes.ADD_TEXT) {
                StampTextScreen(
                    initialUri = PendingAddTextUri.consume(),
                    onDone = { navController.popBackStack() }
                )
            }
            composable(Routes.FILL_FORMS) {
                FillFormsScreen(
                    initialUri = PendingFillFormsUri.consume(),
                    onAddText = { uri ->
                        PendingAddTextUri.uri.value = uri
                        navController.navigate(Routes.ADD_TEXT)
                    },
                    onDone = { navController.popBackStack() }
                )
            }
            composable(Routes.FILES) {
                FilesScreen(onOpenFile = { uri -> PendingPdfIntent.uri.value = uri })
            }
            composable(Routes.RECENTS) {
                RecentsScreen(onOpenFile = { uri -> PendingPdfIntent.uri.value = uri })
            }
        }

        if (showNavigation) {
            if (!isAdFree) {
                AdBanner()
            }
            if (!isLandscape) {
                BottomNavBar(currentRoute = currentRoute, onTabSelected = onTabSelected)
            }
        }
        }
    }
}

private val toolRoutes = setOf(
    Routes.HOME, Routes.MERGE, Routes.SPLIT, Routes.COMPRESS,
    Routes.IMAGE_TO_PDF, Routes.PDF_TO_IMAGE, Routes.VIEW_PDF, Routes.FILL_FORMS,
    Routes.ADD_TEXT, Routes.SCAN, Routes.CAPTURE
)

private data class NavTab(val route: String, val icon: ImageVector, val labelRes: Int)

private val navTabs = listOf(
    NavTab(Routes.FILES, Icons.Filled.Folder, R.string.common_files),
    NavTab(Routes.HOME, Icons.Outlined.Description, R.string.tren_doc_nav_tools),
    NavTab(Routes.RECENTS, Icons.Filled.History, R.string.common_recents),
    NavTab(Routes.APPEARANCE, Icons.Filled.Settings, R.string.tren_doc_nav_settings)
)

private fun NavTab.isSelected(currentRoute: String?): Boolean =
    if (route == Routes.HOME) currentRoute in toolRoutes else currentRoute == route

@Composable
private fun SideNavRail(currentRoute: String?, onTabSelected: (String) -> Unit) {
    NavigationRail {
        navTabs.forEach { tab ->
            NavigationRailItem(
                selected = tab.isSelected(currentRoute),
                onClick = { onTabSelected(tab.route) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.labelRes)) }
            )
        }
    }
}

@Composable
private fun BottomNavBar(currentRoute: String?, onTabSelected: (String) -> Unit) {
   NavigationBar {
        navTabs.forEach { tab ->
            NavigationBarItem(
                selected = tab.isSelected(currentRoute),
                onClick = { onTabSelected(tab.route) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.labelRes)) }
            )
        }
    }
}
