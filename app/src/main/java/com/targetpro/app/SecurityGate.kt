package com.targetpro.app

import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@Composable
fun SecurityGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val securityPrefs = remember {
        context.getSharedPreferences("target_pro_security", 0)
    }
    var enabled by remember {
        mutableStateOf(securityPrefs.getBoolean("lock_enabled", false))
    }
    DisposableEffect(securityPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "lock_enabled") {
                enabled = prefs?.getBoolean("lock_enabled", false) ?: false
            }
        }
        securityPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { securityPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var unlocked by remember { mutableStateOf(!enabled) }
    var retry by remember { mutableIntStateOf(0) }
    var isForeground by remember {
        mutableStateOf(activity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true)
    }
    var hasEverStarted by remember { mutableStateOf(isForeground) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(enabled) {
        if (!enabled) {
            unlocked = true
            error = ""
        }
    }

    // Re-lock whenever the app leaves the foreground. A fresh authentication
    // attempt is requested when the activity returns to the foreground.
    DisposableEffect(activity, enabled) {
        val lifecycle = activity?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    isForeground = false
                    if (enabled) {
                        unlocked = false
                        error = ""
                    }
                }
                Lifecycle.Event.ON_START -> {
                    isForeground = true
                    if (enabled && hasEverStarted) retry++
                    hasEverStarted = true
                }
                else -> Unit
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(enabled, retry, isForeground) {
        if (enabled && isForeground && !unlocked && activity != null) {
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(context),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        unlocked = true
                        error = ""
                    }

                    override fun onAuthenticationError(code: Int, message: CharSequence) {
                        error = message.toString()
                    }

                    override fun onAuthenticationFailed() {
                        error = "لم يتم التعرف على البصمة أو الوجه. حاول مرة أخرى."
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("قفل Target Pro")
                .setSubtitle("استخدم البصمة أو الوجه أو رمز قفل الهاتف")
                .setAllowedAuthenticators(authenticators)
                .build()
            prompt.authenticate(info)
        }
    }

    if (!enabled || unlocked) {
        content()
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("التطبيق محمي", style = MaterialTheme.typography.headlineSmall)
            Text(
                "افتح القفل ببصمة الإصبع أو التعرّف على الوجه (إذا كان مدعومًا على جهازك) أو رمز قفل الهاتف.",
                modifier = Modifier.padding(top = 8.dp)
            )
            if (error.isNotBlank()) {
                Text(
                    error,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Button(
                onClick = { error = ""; retry++ },
                modifier = Modifier.padding(top = 16.dp)
            ) {
                Text("إعادة المحاولة")
            }
        }
    }
}
