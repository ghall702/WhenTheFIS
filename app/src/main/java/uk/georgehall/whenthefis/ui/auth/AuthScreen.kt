package uk.georgehall.whenthefis.ui.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.BuildConfig
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.AuthRepository
import uk.georgehall.whenthefis.ui.components.AuroraBanner
import uk.georgehall.whenthefis.ui.components.AuroraCard
import uk.georgehall.whenthefis.ui.components.PillButton
import uk.georgehall.whenthefis.ui.components.SelectPill
import uk.georgehall.whenthefis.ui.theme.Aurora
import javax.inject.Inject

enum class AuthMode { Login, Signup, Forgot }

data class AuthUi(
    val mode: AuthMode = AuthMode.Login,
    val busy: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    val baseUrl: String = "",
)

@HiltViewModel
class AuthViewModel @Inject constructor(private val auth: AuthRepository, private val store: SessionStore) : ViewModel() {
    private val _ui = MutableStateFlow(AuthUi(baseUrl = store.baseUrl))
    val ui = _ui.asStateFlow()

    fun mode(m: AuthMode) = _ui.update { it.copy(mode = m, error = null, info = null) }

    fun setBaseUrl(url: String) {
        store.baseUrl = url
        _ui.update { it.copy(baseUrl = store.baseUrl, info = "Server set to ${store.baseUrl}", error = null) }
    }

    fun login(email: String, password: String, onDone: () -> Unit) = run {
        auth.login(email, password).onSuccess { onDone() }.onFailure { e -> _ui.update { it.copy(error = e.userMessage) } }
    }

    fun signup(email: String, password: String, name: String) = run {
        auth.signup(email, password, name).onSuccess { status ->
            _ui.update {
                it.copy(mode = AuthMode.Login, info = if (status == "confirm_email") "Check your email to confirm your address. An admin then needs to approve your account."
                else "Account created. An admin needs to approve it before you can sign in.")
            }
        }.onFailure { e -> _ui.update { it.copy(error = e.userMessage) } }
    }

    fun forgot(email: String) = run {
        auth.forgotPassword(email).onSuccess { _ui.update { it.copy(mode = AuthMode.Login, info = "If that email has an account, a reset link is on its way.") } }
            .onFailure { e -> _ui.update { it.copy(error = e.userMessage) } }
    }

    private fun run(block: suspend () -> Unit) {
        if (_ui.value.busy) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null, info = null) }
            try { block() } finally { _ui.update { it.copy(busy = false) } }
        }
    }
}

@Composable
fun AuthScreen(onSignedIn: () -> Unit, expired: Boolean, vm: AuthViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var showPw by remember { mutableStateOf(false) }
    var showServer by remember { mutableStateOf(false) }
    var server by remember(ui.baseUrl) { mutableStateOf(ui.baseUrl) }
    val focus = LocalFocusManager.current

    fun submit() {
        focus.clearFocus()
        when (ui.mode) {
            AuthMode.Login -> vm.login(email, password, onSignedIn)
            AuthMode.Signup -> vm.signup(email, password, name)
            AuthMode.Forgot -> vm.forgot(email)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().imePadding().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        AuroraBanner(Modifier.fillMaxWidth().height(180.dp)) {
            Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.Bottom) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(40.dp))
                }
                Text("When The F Is", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text("The shared household & business checklist", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .9f))
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectPill("Sign in", ui.mode == AuthMode.Login, { vm.mode(AuthMode.Login) })
            SelectPill("Create account", ui.mode == AuthMode.Signup, { vm.mode(AuthMode.Signup) })
        }
        Spacer(Modifier.height(16.dp))
        AuroraCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                AnimatedContent(ui.mode, label = "mode") { m ->
                    Text(
                        when (m) { AuthMode.Login -> "Welcome back"; AuthMode.Signup -> "Join your household"; AuthMode.Forgot -> "Reset your password" },
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                if (expired && ui.mode == AuthMode.Login) Text("Your session expired. Please sign in again.", color = Aurora.Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                if (ui.mode == AuthMode.Signup) {
                    Field(name, { name = it }, "Your name", KeyboardType.Text, ImeAction.Next)
                    Spacer(Modifier.height(10.dp))
                }
                Field(email, { email = it.trim() }, "Email", KeyboardType.Email, if (ui.mode == AuthMode.Forgot) ImeAction.Done else ImeAction.Next, onDone = ::submit)
                if (ui.mode != AuthMode.Forgot) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, label = { Text(if (ui.mode == AuthMode.Signup) "Password (8+ characters)" else "Password") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                        visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        trailingIcon = { IconButton({ showPw = !showPw }) { Icon(if (showPw) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (showPw) "Hide password" else "Show password") } },
                        colors = fieldColours(),
                    )
                }
                AnimatedVisibility(ui.error != null) {
                    Text(ui.error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                }
                AnimatedVisibility(ui.info != null) {
                    Text(ui.info.orEmpty(), color = Aurora.Violet, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                }
                Spacer(Modifier.height(16.dp))
                val valid = email.contains("@") && when (ui.mode) {
                    AuthMode.Login -> password.isNotEmpty()
                    AuthMode.Signup -> password.length >= 8 && name.isNotBlank()
                    AuthMode.Forgot -> true
                }
                PillButton(
                    when (ui.mode) { AuthMode.Login -> "Sign in"; AuthMode.Signup -> "Create account"; AuthMode.Forgot -> "Send reset link" },
                    ::submit, Modifier.fillMaxWidth(), enabled = valid, loading = ui.busy,
                )
                if (ui.mode == AuthMode.Login) TextButton({ vm.mode(AuthMode.Forgot) }, Modifier.align(Alignment.CenterHorizontally)) { Text("Forgot password?") }
                if (ui.mode == AuthMode.Forgot) TextButton({ vm.mode(AuthMode.Login) }, Modifier.align(Alignment.CenterHorizontally)) { Text("Back to sign in") }
            }
        }
        Spacer(Modifier.height(18.dp))
        TextButton({ showServer = !showServer }) {
            Icon(Icons.Rounded.Dns, null, Modifier.size(16.dp)); Spacer(Modifier.size(6.dp))
            Text("Server", style = MaterialTheme.typography.labelMedium)
        }
        AnimatedVisibility(showServer) {
            Column {
                OutlinedTextField(server, { server = it }, label = { Text("API base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = fieldColours())
                Row {
                    TextButton({ vm.setBaseUrl(server) }) { Text("Use this server") }
                    TextButton({ vm.setBaseUrl(BuildConfig.DEFAULT_BASE_URL) }) { Text("Reset") }
                }
            }
        }
        Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = Aurora.Muted, textAlign = TextAlign.Center)
    }
}

@Composable
fun fieldColours() = OutlinedTextFieldDefaults.colors(
    unfocusedBorderColor = Aurora.Border, focusedBorderColor = Aurora.Violet,
    unfocusedContainerColor = Color.White, focusedContainerColor = Color.White,
)

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType, ime: ImeAction, onDone: () -> Unit = {}) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ime), keyboardActions = KeyboardActions(onDone = { onDone() }), colors = fieldColours(),
    )
}
