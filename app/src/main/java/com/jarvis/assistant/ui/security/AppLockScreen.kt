package com.jarvis.assistant.ui.security

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.SecurityLockState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AppLockScreen(
    lockState: SecurityLockState,
    onVerifyPin: suspend (String) -> Boolean,
    onRequestBiometric: () -> Unit,
    onRequestDeviceCredential: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var enteredPin by remember { mutableStateOf("") }
    var remainingLockoutSeconds by remember { mutableLongStateOf(0L) }

    LaunchedEffect(lockState.lockoutUntilMillis) {
        while (true) {
            val diff = lockState.lockoutUntilMillis - System.currentTimeMillis()
            if (diff <= 0L) {
                remainingLockoutSeconds = 0L
                break
            }
            remainingLockoutSeconds = (diff / 1000L) + 1L
            delay(500L)
        }
    }

    LaunchedEffect(lockState.biometricEnabled, lockState.biometricAvailable) {
        if (lockState.biometricEnabled && lockState.biometricAvailable && remainingLockoutSeconds == 0L) {
            onRequestBiometric()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = stringResource(R.string.lock_title),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.lock_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = stringResource(R.string.lock_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                // PIN Dots Indicator
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    val dotSlots = maxOf(4, enteredPin.length.coerceAtMost(8))
                    repeat(dotSlots) { index ->
                        val filled = index < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                        )
                    }
                }

                if (remainingLockoutSeconds > 0L) {
                    Text(
                        text = "Locked out for ${remainingLockoutSeconds}s due to failed attempts.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                } else if (!lockState.lastError.isNullOrBlank()) {
                    Text(
                        text = lockState.lastError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }

                // Numeric Keypad
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { digits ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            digits.forEach { d ->
                                FilledTonalButton(
                                    onClick = {
                                        if (enteredPin.length < 12 && remainingLockoutSeconds == 0L) {
                                            enteredPin += d
                                        }
                                    },
                                    modifier = Modifier
                                        .size(width = 84.dp, height = 56.dp)
                                        .testTag("lock_digit_$d"),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Text(
                                        text = d,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                enteredPin = ""
                            },
                            modifier = Modifier
                                .size(width = 84.dp, height = 56.dp)
                                .testTag("lock_clear_pin"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("CLR", style = MaterialTheme.typography.labelLarge)
                        }
                        FilledTonalButton(
                            onClick = {
                                if (enteredPin.length < 12 && remainingLockoutSeconds == 0L) {
                                    enteredPin += "0"
                                }
                            },
                            modifier = Modifier
                                .size(width = 84.dp, height = 56.dp)
                                .testTag("lock_digit_0"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = "0",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (enteredPin.isNotEmpty()) {
                                    enteredPin = enteredPin.dropLast(1)
                                }
                            },
                            modifier = Modifier
                                .size(width = 84.dp, height = 56.dp)
                                .testTag("lock_backspace"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                contentDescription = "Backspace"
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        val candidate = enteredPin
                        scope.launch {
                            val ok = onVerifyPin(candidate)
                            if (!ok) {
                                enteredPin = ""
                            }
                        }
                    },
                    enabled = enteredPin.length >= 4 && remainingLockoutSeconds == 0L,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("lock_unlock_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Unlock with PIN")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (lockState.biometricAvailable && lockState.biometricEnabled) {
                        OutlinedButton(
                            onClick = onRequestBiometric,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("lock_biometric_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = stringResource(R.string.lock_biometric_cta),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(stringResource(R.string.lock_biometric_cta))
                        }
                    }
                    if (lockState.deviceCredentialFallbackEnabled) {
                        OutlinedButton(
                            onClick = onRequestDeviceCredential,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("lock_device_credential_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Password,
                                contentDescription = stringResource(R.string.lock_credential_cta),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(stringResource(R.string.lock_credential_cta))
                        }
                    }
                }
            }
        }
    }
}
