package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.signin.ServerCheckResult
import io.github.theprismsystem.savehalla.ui.theme.Tokens

private const val QR_PX = 480

/** The approval link on screen, which the end-to-end test reads to approve the device. */
const val APPROVAL_LINK_TAG = "setup-approval-link"

/** The address, then the code to approve in RomM, or what went wrong. */
@Composable
internal fun ColumnScope.SignInStep(
    signIn: SignInUi,
    actions: SetupActions,
) {
    when (signIn) {
        is SignInUi.Address -> Address(signIn, actions)
        is SignInUi.Code -> Code(signIn)
        is SignInUi.Expired -> {
            Problem(stringResource(R.string.device_code_expired))
            PrimaryButton(stringResource(R.string.action_new_code), actions.onNewCode)
        }
        is SignInUi.Denied -> {
            Problem(stringResource(R.string.device_code_denied))
            PrimaryButton(stringResource(R.string.action_try_again), actions.onTryAgain)
        }
    }
}

@Composable
private fun Address(
    address: SignInUi.Address,
    actions: SetupActions,
) {
    // The field keeps its own text: the screen state arrives a moment later, too late for fast typing.
    var text by rememberSaveable { mutableStateOf(address.text) }
    val shown = text.trim()
    val error = addressError(address, shown)
    val ready = text.isNotBlank() && !address.checking
    val check = closingTheKeyboard(actions.onCheck)
    OutlinedTextField(
        text,
        {
            text = it
            actions.onAddress(it)
        },
        Modifier.widthIn(max = 520.dp),
        label = { Text(stringResource(R.string.field_server_label)) },
        supportingText = { Text(error ?: stringResource(R.string.field_server_help)) },
        isError = error != null,
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                autoCorrectEnabled = false,
            ),
        keyboardActions = KeyboardActions(onGo = { if (ready) check() }),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Tokens.Primary,
                unfocusedBorderColor = Tokens.Outline,
                focusedLabelColor = Tokens.LinkPressed,
                unfocusedLabelColor = Tokens.TextSecondary,
                focusedSupportingTextColor = Tokens.TextSecondary,
                unfocusedSupportingTextColor = Tokens.TextSecondary,
                errorSupportingTextColor = Tokens.Error,
                errorBorderColor = Tokens.Error,
                errorLabelColor = Tokens.Error,
                cursorColor = Tokens.Primary,
                focusedTextColor = Tokens.Text,
                unfocusedTextColor = Tokens.Text,
            ),
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PrimaryButton(stringResource(R.string.action_continue), check, enabled = ready)
        if (address.httpOffer != null && !address.checking) {
            OutlinedButton(actions.onUseHttp, border = BorderStroke(1.dp, Tokens.Primary)) {
                Text(stringResource(R.string.action_use_http), color = Tokens.LinkPressed)
            }
        }
        if (address.checking) {
            CircularProgressIndicator(
                Modifier.size(24.dp),
                color = Tokens.Primary,
                strokeWidth = 2.dp,
            )
        }
    }
}

/** [act], with the keyboard closed first, or it stays over the answer and its buttons. */
@Composable
private fun closingTheKeyboard(act: () -> Unit): () -> Unit {
    val keyboard = LocalSoftwareKeyboardController.current
    return {
        keyboard?.hide()
        act()
    }
}

/** Why the address [shown] didn't work, or the http question when https got no answer. */
@Composable
private fun addressError(
    address: SignInUi.Address,
    shown: String,
): String? =
    if (address.httpOffer != null) {
        stringResource(R.string.signin_http_question, shown)
    } else {
        when (val result = address.error) {
            ServerCheckResult.Unreachable -> stringResource(R.string.err_unreachable, shown)
            ServerCheckResult.Untrusted -> stringResource(R.string.err_untrusted, shown)
            ServerCheckResult.NotRomm -> stringResource(R.string.err_not_romm, shown)
            is ServerCheckResult.Elsewhere -> stringResource(R.string.err_elsewhere, shown, result.address)
            is ServerCheckResult.TooOld -> stringResource(R.string.err_old_romm, result.version)
            is ServerCheckResult.Refused -> stringResource(R.string.err_refused, result.reason)
            is ServerCheckResult.Lacks -> stringResource(R.string.err_lacks, result.permissions.joinToString())
            ServerCheckResult.NotKept -> stringResource(R.string.err_not_kept)
            is ServerCheckResult.Ok, null -> null
        }
    }

@Composable
private fun Code(code: SignInUi.Code) {
    Text(stringResource(R.string.device_code_title), style = MaterialTheme.typography.titleMedium, color = Tokens.Text)
    BoxWithConstraints {
        if (maxWidth < STACK_DP.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                CodeText(code)
                CodeQr(code)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
                CodeText(code, Modifier.weight(1f))
                CodeQr(code)
            }
        }
    }
}

private const val STACK_DP = 520

@Composable
private fun CodeText(
    code: SignInUi.Code,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            stringResource(R.string.device_code_body, code.link),
            style = MaterialTheme.typography.bodyMedium,
            color = Tokens.TextSecondary,
            modifier = Modifier.testTag(APPROVAL_LINK_TAG),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), color = Tokens.Primary, strokeWidth = 2.dp)
            Text(
                stringResource(R.string.device_code_waiting),
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.TextSecondary,
            )
        }
    }
}

@Composable
private fun CodeQr(code: SignInUi.Code) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val qr = remember(code.link) { Qr.bitmap(code.link, QR_PX).asImageBitmap() }
        Image(
            qr,
            stringResource(R.string.device_code_qr_label),
            Modifier.size(150.dp).background(Color.White, RoundedCornerShape(10.dp)).padding(6.dp),
        )
        Text(
            stringResource(R.string.device_code_scan),
            style = MaterialTheme.typography.bodySmall,
            color = Tokens.TextSecondary,
        )
    }
}
