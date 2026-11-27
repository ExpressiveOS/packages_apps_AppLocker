@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.android.applocker

import android.app.Activity
import android.app.AxSandboxManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Process
import android.os.UserHandle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import com.android.applocker.ui.theme.AppLockerTheme
import com.android.axion.compose.expressive.ExpressiveBlurSurface
import com.android.axion.compose.expressive.ExpressiveMorphButton
import com.android.axion.compose.expressive.ExpressiveMorphContainer
import com.android.axion.compose.expressive.ExpressivePolygons
import com.android.axion.compose.expressive.ExpressiveShapePreset
import com.android.axion.compose.expressive.MorphPolygonShape
import com.android.axion.compose.expressive.isExpressiveReducedMotionEnabled
import com.android.axion.compose.expressive.rememberExpressiveBlurActive
import com.android.axion.compose.expressive.rememberExpressiveHaptics
import com.android.axion.compose.expressive.rememberExpressiveMorph
import com.android.axion.compose.expressive.rememberExpressiveReducedMotion
import com.android.axion.compose.expressive.setupExpressiveWindowBlur
import com.android.axion.compose.preferences.PreferenceTokens
import com.android.axion.compose.theme.withTabularNums
import com.android.axion.sandbox.security.SandboxSecurityManager
import com.android.axion.sandbox.security.SecurityType
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AuthenticateActivity : ComponentActivity() {

    private enum class AuthState { IDLE, PROMPT_SHOWING, EXITING, FINISHED }

    private lateinit var securityManager: SandboxSecurityManager
    private var packageName: String? = null
    private var userId: Int = 0
    private var appLabel: String = ""

    private var authState: AuthState = AuthState.IDLE
    private var biometricCancellationSignal: CancellationSignal? = null

    private val isExiting = mutableStateOf(false)
    private val hasWindowFocus = mutableStateOf(false)
    private val securitySnapshot = mutableStateOf<SecuritySnapshot?>(null)

    private data class SecuritySnapshot(
        val securityType: SecurityType,
        val biometricType: SandboxSecurityManager.BiometricType,
        val isPreferBiometric: Boolean,
        val appIcon: Drawable?,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(
            TAG,
            lifecycleTag("onCreate") + " savedState=" + (savedInstanceState != null) +
                " intentAction=" + intent?.action + " extras=" + intent?.extras?.keySet(),
        )

        setupWindowForOverlay()
        enableEdgeToEdge()

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    startExitAnimation(success = false)
                }
            },
        )

        packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME)
            ?: intent.getStringExtra(EXTRA_LOCKED_PACKAGE)

        userId = intent.getIntExtra(EXTRA_USER_ID, 0).takeIf { it != 0 }
            ?: UserHandle.getUserId(intent.getIntExtra(EXTRA_LOCKED_UID, 0))

        appLabel = intent.getStringExtra(EXTRA_APP_LABEL)
            ?: packageName?.let { pkg ->
                runCatching {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
                }.getOrDefault(pkg)
            }
            ?: getString(R.string.default_app_label)

        securityManager = SandboxSecurityManager(this)

        lifecycleScope.launch {
            val snap = withContext(Dispatchers.IO) {
                if (!securityManager.isSetup()) return@withContext null
                val bioType = if (
                    securityManager.isBiometricEnabled() &&
                    securityManager.isBiometricAvailable()
                ) {
                    securityManager.getBiometricType()
                } else {
                    SandboxSecurityManager.BiometricType.NONE
                }
                val icon = packageName?.let { pkg ->
                    runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
                }
                SecuritySnapshot(
                    securityType = securityManager.getSecurityType(),
                    biometricType = bioType,
                    isPreferBiometric = securityManager.isPreferBiometric(),
                    appIcon = icon,
                )
            }
            if (snap == null) {
                unlockAndFinish()
                return@launch
            }
            securitySnapshot.value = snap
        }

        setContent {
            AppLockerTheme {
                val snap = securitySnapshot.value
                val focused = hasWindowFocus.value
                val blurActive = rememberExpressiveBlurActive()

                LaunchedEffect(blurActive) {
                    window?.setupExpressiveWindowBlur(enabled = blurActive)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerLowest.copy(
                                alpha = if (blurActive) 0.72f else 1.0f,
                            ),
                        ),
                ) {
                    if (snap != null) {
                        AuthenticateScreen(
                            securityManager = securityManager,
                            securityType = snap.securityType,
                            appLabel = appLabel,
                            appIcon = snap.appIcon,
                            onSuccess = { startExitAnimation(success = true) },
                            onCancel = { startExitAnimation(success = false) },
                            biometricType = snap.biometricType,
                            onBiometricClick = { showBiometricPrompt() },
                            isPreferBiometric = snap.isPreferBiometric,
                            hasWindowFocus = focused,
                            isExiting = isExiting.value,
                        )
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        Log.d(TAG, lifecycleTag("onWindowFocusChanged") + " hasFocus=" + hasFocus)
        if (hasFocus && !hasWindowFocus.value) {
            hasWindowFocus.value = true
        }
    }

    override fun onStart() {
        super.onStart()
        Log.d(TAG, lifecycleTag("onStart"))
    }

    override fun onResume() {
        super.onResume()
        Log.d(TAG, lifecycleTag("onResume"))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Log.d(
            TAG,
            lifecycleTag("onNewIntent") + " action=" + intent.action +
                " extras=" + intent.extras?.keySet(),
        )
    }

    override fun onRestart() {
        super.onRestart()
        Log.d(TAG, lifecycleTag("onRestart") + " RESTART - activity instance was reused!")
    }

    override fun onStop() {
        super.onStop()
        Log.d(TAG, lifecycleTag("onStop") + " isFinishing=" + isFinishing)
    }

    private fun lifecycleTag(phase: String): String {
        val inst = Integer.toHexString(System.identityHashCode(this))
        return "$phase pid=${Process.myPid()} inst=$inst task=$taskId state=$authState finishing=$isFinishing"
    }

    private fun startExitAnimation(success: Boolean) {
        if (authState == AuthState.EXITING || authState == AuthState.FINISHED) return
        authState = AuthState.EXITING
        isExiting.value = true

        if (isExpressiveReducedMotionEnabled(this)) {
            if (success) unlockAndFinish() else cancelAndFinish()
            return
        }

        lifecycleScope.launch {
            delay(EXIT_ANIMATION_MS)
            if (success) unlockAndFinish() else cancelAndFinish()
        }
    }

    private fun showBiometricPrompt() {
        if (authState != AuthState.IDLE || isFinishing) return
        authState = AuthState.PROMPT_SHOWING

        val negativeButtonText = when (securitySnapshot.value?.securityType) {
            SecurityType.PIN -> getString(R.string.biometric_use_pin)
            SecurityType.PASSWORD -> getString(R.string.biometric_use_password)
            SecurityType.PATTERN -> getString(R.string.biometric_use_pattern)
            else -> getString(android.R.string.cancel)
        }

        val prompt = BiometricPrompt.Builder(this)
            .setTitle(getString(R.string.biometric_title_unlock, appLabel))
            .setNegativeButton(negativeButtonText, mainExecutor) { _, _ ->
                if (authState == AuthState.PROMPT_SHOWING) authState = AuthState.IDLE
            }
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK,
            )
            .build()

        biometricCancellationSignal?.cancel()
        val signal = CancellationSignal()
        biometricCancellationSignal = signal

        prompt.authenticate(
            signal,
            mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult?,
                ) {
                    super.onAuthenticationSucceeded(result)
                    biometricCancellationSignal = null
                    if (authState != AuthState.FINISHED && authState != AuthState.EXITING) {
                        authState = AuthState.IDLE
                        startExitAnimation(success = true)
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    super.onAuthenticationError(errorCode, errString)
                    biometricCancellationSignal = null
                    val wasShowing = authState == AuthState.PROMPT_SHOWING
                    if (wasShowing) authState = AuthState.IDLE
                    val stayOnCredentialScreen =
                        errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT
                    if (wasShowing && !stayOnCredentialScreen) {
                        cancelAndFinish()
                    }
                }
            },
        )
    }

    private fun setupWindowForOverlay() {
        window?.apply {
            addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            )
            attributes = attributes?.apply {
                privateFlags = privateFlags or
                    WindowManager.LayoutParams.SYSTEM_FLAG_SHOW_FOR_ALL_USERS
            }
        }
    }

    private fun buildResultData(): Intent = Intent().apply {
        putExtra(EXTRA_LOCKED_PACKAGE, packageName)
        putExtra(EXTRA_LOCKED_UID, userId)
        putExtra(EXTRA_USER_ID, userId)
    }

    private fun unlockAndFinish() {
        if (authState == AuthState.FINISHED || isFinishing) return
        authState = AuthState.FINISHED
        if (packageName != null) {
            (getSystemService(Context.AX_SANDBOX_SERVICE) as? AxSandboxManager)
                ?.unlockApp(packageName!!, userId)
        }
        setResult(Activity.RESULT_OK, buildResultData())
        finish()
    }

    private fun cancelAndFinish() {
        if (authState == AuthState.FINISHED || isFinishing) return
        authState = AuthState.FINISHED
        setResult(Activity.RESULT_CANCELED, buildResultData())
        finish()
    }

    override fun onPause() {
        super.onPause()
        Log.d(TAG, lifecycleTag("onPause"))
        if (authState == AuthState.PROMPT_SHOWING) {
            Log.d(TAG, lifecycleTag("onPause") + " skipping - bio prompt active")
            return
        }
        biometricCancellationSignal?.cancel()
        biometricCancellationSignal = null
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        Log.d(TAG, lifecycleTag("onUserLeaveHint"))
        if (authState == AuthState.IDLE) {
            cancelAndFinish()
        }
    }

    override fun onDestroy() {
        Log.d(TAG, lifecycleTag("onDestroy"))
        biometricCancellationSignal?.cancel()
        biometricCancellationSignal = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AxAppLocker.Auth"
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_APP_LABEL = "app_label"
        const val EXTRA_USER_ID = "user_id"

        const val EXTRA_LOCKED_PACKAGE = "LOCKED_PACKAGE"
        const val EXTRA_LOCKED_UID = "LOCKED_UID"

        const val ACTION_AUTHENTICATE = "com.android.applocker.action.AUTHENTICATE"
        const val ACTION_SYSTEM_UNLOCK = "com.android.applocker.action.SYSTEM_UNLOCK"

        private const val EXIT_ANIMATION_MS = 220L
    }
}

@Composable
fun AuthenticateScreen(
    securityManager: SandboxSecurityManager,
    securityType: SecurityType,
    appLabel: String,
    onSuccess: () -> Unit,
    onCancel: () -> Unit,
    appIcon: Drawable? = null,
    biometricType: SandboxSecurityManager.BiometricType = SandboxSecurityManager.BiometricType.NONE,
    onBiometricClick: () -> Unit = {},
    isPreferBiometric: Boolean = false,
    hasWindowFocus: Boolean = true,
    isExiting: Boolean = false,
) {
    val reducedMotion = rememberExpressiveReducedMotion()
    val haptics = rememberExpressiveHaptics()
    var didAutoTriggerBio by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(reducedMotion) }

    LaunchedEffect(Unit) {
        entered = true
    }

    LaunchedEffect(hasWindowFocus, biometricType, isPreferBiometric) {
        if (
            hasWindowFocus &&
            !didAutoTriggerBio &&
            biometricType != SandboxSecurityManager.BiometricType.NONE &&
            isPreferBiometric
        ) {
            didAutoTriggerBio = true
            onBiometricClick()
        }
    }

    if (securityType == SecurityType.NONE) {
        LaunchedEffect(Unit) {
            onSuccess()
        }
        return
    }

    val spatialSpec = if (reducedMotion) {
        snap<Float>()
    } else {
        MaterialTheme.motionScheme.defaultSpatialSpec()
    }
    val effectsSpec = if (reducedMotion) {
        snap<Float>()
    } else {
        MaterialTheme.motionScheme.defaultEffectsSpec()
    }

    val sheetScale by animateFloatAsState(
        targetValue = when {
            isExiting && !reducedMotion -> 0.94f
            !entered && !reducedMotion -> 0.96f
            else -> 1f
        },
        animationSpec = spatialSpec,
        label = "AppLockerSheetScale",
    )
    val sheetAlpha by animateFloatAsState(
        targetValue = when {
            isExiting -> 0f
            !entered && !reducedMotion -> 0f
            else -> 1f
        },
        animationSpec = effectsSpec,
        label = "AppLockerSheetAlpha",
    )

    val sheetShape = RoundedCornerShape(PreferenceTokens.CornerRadiusSheet)

    val credentialSection: @Composable () -> Unit = {
        when (securityType) {
            SecurityType.PIN -> AppLockerPinPad(
                onVerifyPin = { pin -> securityManager.verifyCredential(pin) },
                onSuccess = {
                    haptics.performConfirm()
                    onSuccess()
                },
            )

            SecurityType.PASSWORD -> AppLockerPasswordField(
                onVerifyPassword = { password -> securityManager.verifyCredential(password) },
                onSuccess = {
                    haptics.performConfirm()
                    onSuccess()
                },
                requestInitialFocus = biometricType == SandboxSecurityManager.BiometricType.NONE ||
                    !isPreferBiometric,
            )

            SecurityType.PATTERN -> AppLockerPatternPad(
                onVerifyPattern = { pattern -> securityManager.verifyPattern(pattern) },
                onSuccess = {
                    haptics.performConfirm()
                    onSuccess()
                },
            )

            SecurityType.NONE -> Unit
        }
    }

    val actionButtons: @Composable () -> Unit = {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = {
                    haptics.performStepTick()
                    onCancel()
                },
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(android.R.string.cancel),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }

            if (biometricType != SandboxSecurityManager.BiometricType.NONE) {
                val bioIcon = if (biometricType == SandboxSecurityManager.BiometricType.FACE) {
                    Icons.Rounded.Face
                } else {
                    Icons.Rounded.Fingerprint
                }
                val bioActionLabelRes = when (biometricType) {
                    SandboxSecurityManager.BiometricType.FACE -> R.string.action_use_face_unlock
                    SandboxSecurityManager.BiometricType.FINGERPRINT -> R.string.action_use_fingerprint
                    else -> R.string.action_use_biometrics
                }
                ExpressiveMorphButton(
                    onClick = onBiometricClick,
                    selected = true,
                    restingPreset = ExpressiveShapePreset.PILL,
                    pressedPreset = ExpressiveShapePreset.SQUIRCLE,
                    selectedPreset = ExpressiveShapePreset.PILL,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = bioIcon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                ) {
                    Text(
                        text = stringResource(bioActionLabelRes),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val isCompactLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

        ExpressiveBlurSurface(
            modifier = Modifier
                .widthIn(max = if (isCompactLandscape) 760.dp else 440.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = sheetScale
                    scaleY = sheetScale
                    alpha = sheetAlpha
                },
            shape = sheetShape,
            tintColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentAlignment = Alignment.Center,
        ) {
            if (isCompactLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppLockerHeroHeader(
                            appLabel = appLabel,
                            appIcon = appIcon,
                            securityType = securityType,
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        actionButtons()
                    }
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        credentialSection()
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppLockerHeroHeader(
                        appLabel = appLabel,
                        appIcon = appIcon,
                        securityType = securityType,
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    credentialSection()

                    Spacer(modifier = Modifier.height(20.dp))

                    actionButtons()
                }
            }
        }
    }
}

@Composable
private fun AppLockerHeroHeader(
    appLabel: String,
    appIcon: Drawable?,
    securityType: SecurityType,
) {
    ExpressiveMorphContainer(
        active = false,
        inactivePreset = ExpressiveShapePreset.COOKIE_7,
        activePreset = ExpressiveShapePreset.COOKIE_7,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(72.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            modifier = Modifier.size(34.dp),
        )
    }

    Spacer(modifier = Modifier.height(16.dp))

    if (appIcon != null) {
        val iconBitmap = remember(appIcon) {
            val w = appIcon.intrinsicWidth.takeIf { it > 0 } ?: 64
            val h = appIcon.intrinsicHeight.takeIf { it > 0 } ?: 64
            appIcon.toBitmap(w, h).asImageBitmap()
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                bitmap = iconBitmap,
                contentDescription = null,
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape),
            )
            Text(
                text = appLabel,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    Text(
        text = stringResource(R.string.verify_dialog_title),
        style = MaterialTheme.typography.headlineSmallEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(6.dp))

    val promptRes = when (securityType) {
        SecurityType.PIN -> R.string.nt_lockpassword_strong_auth_required_device_pin
        SecurityType.PASSWORD -> R.string.nt_lockpassword_strong_auth_required_device_password
        SecurityType.PATTERN -> R.string.nt_lockpassword_strong_auth_required_device_pattern
        SecurityType.NONE -> R.string.verify_dialog_summary
    }
    Text(
        text = if (securityType == SecurityType.NONE) {
            stringResource(R.string.verify_dialog_summary, appLabel)
        } else {
            stringResource(promptRes)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun AppLockerPinPad(
    onVerifyPin: (String) -> Boolean,
    onSuccess: () -> Unit,
) {
    val reducedMotion = rememberExpressiveReducedMotion()
    val haptics = rememberExpressiveHaptics()
    var enteredPin by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    val shakeProgress by animateFloatAsState(
        targetValue = if (isError && !reducedMotion) 1f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            MaterialTheme.motionScheme.fastSpatialSpec()
        },
        label = "AppLockerPinShake",
    )
    val shakeTranslation = if (isError && !reducedMotion) {
        sin(shakeProgress * 4f * PI.toFloat()) * 16f
    } else {
        0f
    }

    LaunchedEffect(enteredPin) {
        if (enteredPin.length == 4) {
            if (!reducedMotion) delay(90)
            if (onVerifyPin(enteredPin)) {
                onSuccess()
            } else {
                haptics.performBoundaryBump()
                isError = true
                delay(if (reducedMotion) 120L else 380L)
                isError = false
                enteredPin = ""
            }
        }
    }

    val pinDotsDesc = stringResource(R.string.pin_dots_content_description, enteredPin.length, 4)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier
                .graphicsLayer { translationX = shakeTranslation }
                .padding(vertical = 4.dp)
                .semantics { contentDescription = pinDotsDesc },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val morph = rememberExpressiveMorph(
                start = ExpressivePolygons.Squircle,
                end = ExpressivePolygons.Cookie7,
            )
            repeat(4) { index ->
                val filled = index < enteredPin.length
                val dotProgress by animateFloatAsState(
                    targetValue = if (filled) 1f else 0f,
                    animationSpec = if (reducedMotion) {
                        snap()
                    } else {
                        MaterialTheme.motionScheme.fastSpatialSpec()
                    },
                    label = "PinDotMorph_$index",
                )
                val dotColor by animateColorAsState(
                    targetValue = when {
                        isError -> MaterialTheme.colorScheme.error
                        filled -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outlineVariant
                    },
                    animationSpec = if (reducedMotion) {
                        snap()
                    } else {
                        MaterialTheme.motionScheme.fastEffectsSpec()
                    },
                    label = "PinDotColor_$index",
                )
                val dotShape = remember(morph, dotProgress) {
                    MorphPolygonShape(morph = morph, progress = dotProgress)
                }
                Box(
                    modifier = Modifier.size(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (filled) 20.dp else 14.dp)
                            .clip(dotShape)
                            .background(dotColor),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .height(24.dp)
                .padding(top = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Assertive },
            contentAlignment = Alignment.Center,
        ) {
            if (isError) {
                Text(
                    text = stringResource(com.android.axion.sandbox.shared.R.string.pin_error_incorrect),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
            ).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { digit ->
                        MorphPinKey(
                            digit = digit,
                            onClick = {
                                if (enteredPin.length < 4 && !isError) {
                                    haptics.performStepTick()
                                    enteredPin += digit
                                }
                            },
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Spacer(modifier = Modifier.size(68.dp))

                MorphPinKey(
                    digit = "0",
                    onClick = {
                        if (enteredPin.length < 4 && !isError) {
                            haptics.performStepTick()
                            enteredPin += "0"
                        }
                    },
                )

                ExpressiveMorphContainer(
                    active = false,
                    inactivePreset = ExpressiveShapePreset.SQUIRCLE,
                    activePreset = ExpressiveShapePreset.PILL,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    hapticOnClick = false,
                    onClick = {
                        if (enteredPin.isNotEmpty() && !isError) {
                            haptics.performStepTick()
                            enteredPin = enteredPin.dropLast(1)
                        }
                    },
                    modifier = Modifier.size(68.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = stringResource(com.android.axion.sandbox.shared.R.string.action_backspace),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MorphPinKey(
    digit: String,
    onClick: () -> Unit,
) {
    ExpressiveMorphContainer(
        active = false,
        inactivePreset = ExpressiveShapePreset.SQUIRCLE,
        activePreset = ExpressiveShapePreset.PILL,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        hapticOnClick = false,
        onClick = onClick,
        modifier = Modifier.size(68.dp),
    ) {
        Text(
            text = digit,
            style = MaterialTheme.typography.headlineSmallEmphasized.withTabularNums(),
        )
    }
}

@Composable
private fun AppLockerPasswordField(
    onVerifyPassword: (String) -> Boolean,
    onSuccess: () -> Unit,
    requestInitialFocus: Boolean,
) {
    val haptics = rememberExpressiveHaptics()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var isError by remember { mutableStateOf(false) }

    LaunchedEffect(requestInitialFocus) {
        if (requestInitialFocus) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val submit: () -> Unit = {
        if (password.length >= 4) {
            if (onVerifyPassword(password)) {
                onSuccess()
            } else {
                haptics.performBoundaryBump()
                isError = true
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                if (isError) isError = false
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            label = { Text(stringResource(com.android.axion.sandbox.shared.R.string.password_label)) },
            placeholder = { Text(stringResource(com.android.axion.sandbox.shared.R.string.password_placeholder)) },
            singleLine = true,
            isError = isError,
            supportingText = if (isError) {
                { Text(stringResource(com.android.axion.sandbox.shared.R.string.password_error_incorrect)) }
            } else {
                null
            },
            shape = CircleShape,
            visualTransformation = if (visible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                IconButton(
                    onClick = {
                        haptics.performStepTick()
                        visible = !visible
                    },
                ) {
                    Icon(
                        imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(
                            if (visible) R.string.action_hide_password else R.string.action_show_password,
                        ),
                    )
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        ExpressiveMorphButton(
            onClick = submit,
            enabled = password.length >= 4,
            selected = true,
            restingPreset = ExpressiveShapePreset.PILL,
            pressedPreset = ExpressiveShapePreset.SQUIRCLE,
            selectedPreset = ExpressiveShapePreset.PILL,
            hapticOnClick = false,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Text(text = stringResource(com.android.axion.sandbox.shared.R.string.action_continue))
        }
    }
}

@Composable
private fun AppLockerPatternPad(
    onVerifyPattern: (List<Int>) -> Boolean,
    onSuccess: () -> Unit,
) {
    val haptics = rememberExpressiveHaptics()
    val density = LocalDensity.current
    var selectedDots by remember { mutableStateOf<List<Int>>(emptyList()) }
    var currentTouch by remember { mutableStateOf<Offset?>(null) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var isError by remember { mutableStateOf(false) }

    val dotPositions = remember(padSize) {
        computePatternDotPositions(padSize)
    }

    LaunchedEffect(isError) {
        if (isError) {
            delay(1200L)
            isError = false
            selectedDots = emptyList()
        }
    }

    val dotRadius = with(density) { 10.dp.toPx() }
    val touchRadius = with(density) { 36.dp.toPx() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant
    val patternHint = stringResource(R.string.pattern_accessibility_hint)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .height(24.dp)
                .padding(bottom = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Assertive },
            contentAlignment = Alignment.Center,
        ) {
            if (isError) {
                Text(
                    text = stringResource(com.android.axion.sandbox.shared.R.string.pattern_error_incorrect),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = errorColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(
            modifier = Modifier
                .size(256.dp)
                .clip(RoundedCornerShape(PreferenceTokens.CornerRadiusOuter))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(PreferenceTokens.CornerRadiusOuter),
                )
                .semantics { contentDescription = patternHint }
                .onSizeChanged { padSize = it }
                .pointerInput(dotPositions) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            isError = false
                            selectedDots = emptyList()
                            currentTouch = offset
                            val hit = findNearestDot(offset, dotPositions, touchRadius)
                            if (hit != null) {
                                selectedDots = listOf(hit)
                                haptics.performStepTick()
                            }
                        },
                        onDrag = { change, _ ->
                            currentTouch = change.position
                            val hit = findNearestDot(change.position, dotPositions, touchRadius)
                            if (hit != null && !selectedDots.contains(hit)) {
                                selectedDots = selectedDots + hit
                                haptics.performStepTick()
                            }
                        },
                        onDragEnd = {
                            currentTouch = null
                            if (selectedDots.size >= 4) {
                                if (onVerifyPattern(selectedDots)) {
                                    onSuccess()
                                } else {
                                                        haptics.performBoundaryBump()
                                    isError = true
                                }
                            } else if (selectedDots.isNotEmpty()) {
                                                haptics.performBoundaryBump()
                                isError = true
                            }
                        },
                        onDragCancel = {
                            currentTouch = null
                            selectedDots = emptyList()
                        },
                    )
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val positions = if (dotPositions.isNotEmpty()) {
                    dotPositions
                } else {
                    computePatternDotPositions(IntSize(size.width.toInt(), size.height.toInt()))
                }

                val lineColor = if (isError) errorColor else primaryColor
                if (selectedDots.size > 1) {
                    for (i in 0 until selectedDots.size - 1) {
                        val from = positions[selectedDots[i]]
                        val to = positions[selectedDots[i + 1]]
                        if (from != null && to != null) {
                            drawLine(
                                color = lineColor,
                                start = from,
                                end = to,
                                strokeWidth = 7.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }

                val touch = currentTouch
                if (selectedDots.isNotEmpty() && touch != null) {
                    positions[selectedDots.last()]?.let { last ->
                        drawLine(
                            color = lineColor.copy(alpha = 0.45f),
                            start = last,
                            end = touch,
                            strokeWidth = 7.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                positions.forEach { (idx, center) ->
                    val active = selectedDots.contains(idx)
                    val color = when {
                        isError && active -> errorColor
                        active -> primaryColor
                        else -> inactiveColor
                    }
                    if (active) {
                        drawCircle(
                            color = color.copy(alpha = 0.22f),
                            radius = dotRadius * 2.3f,
                            center = center,
                        )
                    }
                    drawCircle(
                        color = color,
                        radius = if (active) dotRadius * 1.25f else dotRadius * 0.85f,
                        center = center,
                    )
                }
            }
        }
    }
}

private fun computePatternDotPositions(size: IntSize): Map<Int, Offset> {
    if (size.width <= 0 || size.height <= 0) return emptyMap()
    val cellW = size.width / 3f
    val cellH = size.height / 3f
    val positions = HashMap<Int, Offset>(9)
    for (row in 0 until 3) {
        for (col in 0 until 3) {
            positions[row * 3 + col] = Offset(
                x = col * cellW + cellW / 2f,
                y = row * cellH + cellH / 2f,
            )
        }
    }
    return positions
}

private fun findNearestDot(
    touch: Offset,
    dotPositions: Map<Int, Offset>,
    touchRadius: Float,
): Int? {
    for ((idx, pos) in dotPositions) {
        val dist = sqrt((touch.x - pos.x).pow(2) + (touch.y - pos.y).pow(2))
        if (dist <= touchRadius) return idx
    }
    return null
}
