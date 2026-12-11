package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.StudioBackground
import com.example.ui.components.StudioGlassCard
import com.example.ui.components.StudioPrimaryButton
import com.example.ui.components.StudioSecondaryButton
import com.example.ui.components.ToonAiLogo
import com.example.ui.theme.StudioCyanBright
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioNavyCard
import com.example.ui.theme.StudioPurpleBright
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTextSecondary
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    isSignedIn: Boolean,
    onNavigateNext: (authenticated: Boolean) -> Unit,
) {
    val scale = remember { Animatable(0.84f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        scale.animateTo(1f, animationSpec = tween(550, easing = FastOutSlowInEasing))
        alpha.animateTo(1f, animationSpec = tween(450))
        delay(950)
        onNavigateNext(isSignedIn)
    }

    StudioBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .scale(scale.value)
                    .alpha(alpha.value),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ToonAiLogo()
                Text(
                    text = "Next-Gen AI Video, Storyboard & Multilingual Voice Studio",
                    style = MaterialTheme.typography.bodyLarge,
                    color = StudioTextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 340.dp),
                )
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = StudioCyanBright.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, StudioCyanBright.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = "100% Free Creative Platform • Offline Ready",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioCyanBright,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun LoginScreen(
    authError: String?,
    authMessage: String?,
    onLogin: (email: String, password: String) -> Unit,
    onDemoMode: (asAdmin: Boolean) -> Unit,
    onResetPassword: (email: String, newPassword: String) -> Unit,
    onGoToSignup: () -> Unit,
    onClearFeedback: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }

    StudioBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                ToonAiLogo()

                StudioGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(20.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = "Sign In to Studio",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(
                            text = "Local device account storage (Firebase Auth is disabled). Your projects & drafts stay saved offline on this device.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioTextSecondary,
                        )

                        if (!authError.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = StudioError.copy(alpha = 0.15f),
                                border = BorderStroke(1.dp, StudioError.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = authError,
                                    color = StudioError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        if (!authMessage.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = StudioSuccess.copy(alpha = 0.15f),
                                border = BorderStroke(1.dp, StudioSuccess.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = authMessage,
                                    color = StudioSuccess,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it; onClearFeedback() },
                            label = { Text("Email Address") },
                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_email_input"),
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; onClearFeedback() },
                            label = { Text("Password") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "Toggle password visibility",
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_password_input"),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(
                                onClick = { showResetDialog = true },
                                modifier = Modifier.testTag("forgot_password_button"),
                            ) {
                                Text("Reset Password", color = StudioCyanBright)
                            }
                        }

                        StudioPrimaryButton(
                            text = "Sign In",
                            onClick = { onLogin(email, password) },
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Filled.PlayArrow,
                            testTag = "login_submit_button",
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "New to the studio?",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                            TextButton(
                                onClick = {
                                    onClearFeedback()
                                    onGoToSignup()
                                },
                                modifier = Modifier.testTag("go_to_signup_button"),
                            ) {
                                Text("Create Free Account", color = StudioPurpleBright)
                            }
                        }
                    }
                }

                StudioGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Instant Demo Mode",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Explore all studio tools, voiceover synthesis, and library workflows immediately. Demo mode runs locally and does not simulate cloud-generated videos.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioTextSecondary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StudioSecondaryButton(
                                text = "Creator Demo",
                                onClick = { onDemoMode(false) },
                                modifier = Modifier.weight(1f),
                                icon = Icons.Filled.Person,
                                testTag = "creator_demo_button",
                            )
                            StudioSecondaryButton(
                                text = "Admin Demo",
                                onClick = { onDemoMode(true) },
                                modifier = Modifier.weight(1f),
                                icon = Icons.Filled.AdminPanelSettings,
                                testTag = "admin_demo_button",
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        var resetEmail by rememberSaveable { mutableStateOf(email) }
        var newPassword by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = StudioNavyCard,
            title = { Text("Reset Local Account Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = resetEmail,
                        onValueChange = { resetEmail = it },
                        label = { Text("Account Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        label = { Text("New Password (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetPassword(resetEmail, newPassword)
                        showResetDialog = false
                    }
                ) {
                    Text("Update Password", color = StudioCyanBright)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
fun SignupScreen(
    authError: String?,
    onSignup: (displayName: String, email: String, password: String, makeAdmin: Boolean) -> Unit,
    onGoToLogin: () -> Unit,
    onClearFeedback: () -> Unit,
) {
    var displayName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var makeAdmin by rememberSaveable { mutableStateOf(false) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    StudioBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ToonAiLogo()

                StudioGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(20.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = "Create Free Studio Account",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(
                            text = "100% free forever — no subscriptions, no credit card required.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioCyanBright,
                        )

                        if (!authError.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = StudioError.copy(alpha = 0.15f),
                                border = BorderStroke(1.dp, StudioError.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = authError,
                                    color = StudioError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it; onClearFeedback() },
                            label = { Text("Creator Name") },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_name_input"),
                        )

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it; onClearFeedback() },
                            label = { Text("Email Address") },
                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_email_input"),
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; onClearFeedback() },
                            label = { Text("Password (6+ characters)") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "Toggle password visibility",
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signup_password_input"),
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Checkbox(
                                checked = makeAdmin,
                                onCheckedChange = { makeAdmin = it },
                                modifier = Modifier.testTag("signup_admin_checkbox"),
                            )
                            Text(
                                text = "Assign local Studio Admin role (for configuring provider endpoints & quotas)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                        }

                        StudioPrimaryButton(
                            text = "Create Account",
                            onClick = { onSignup(displayName, email, password, makeAdmin) },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "signup_submit_button",
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Already have an account?",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StudioTextSecondary,
                            )
                            TextButton(
                                onClick = {
                                    onClearFeedback()
                                    onGoToLogin()
                                },
                                modifier = Modifier.testTag("go_to_login_button"),
                            ) {
                                Text("Sign In", color = StudioCyanBright)
                            }
                        }
                    }
                }
            }
        }
    }
}
