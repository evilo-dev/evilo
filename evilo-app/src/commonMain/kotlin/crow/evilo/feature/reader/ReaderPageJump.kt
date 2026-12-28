package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.my_cancel
import crow.evilo.app.resources.reader_jump_page
import crow.evilo.app.resources.reader_jump_page_confirm
import crow.evilo.app.resources.reader_jump_page_current
import crow.evilo.app.resources.reader_jump_page_error_empty
import crow.evilo.app.resources.reader_jump_page_error_integer
import crow.evilo.app.resources.reader_jump_page_error_range
import crow.evilo.app.resources.reader_jump_page_input_label
import crow.evilo.ui.EviloDialog
import crow.evilo.ui.EviloDialogButton
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloSpacing
import org.jetbrains.compose.resources.stringResource

internal sealed interface ReaderPageJumpValidation {
    data object Empty : ReaderPageJumpValidation
    data object NotInteger : ReaderPageJumpValidation
    data class OutOfRange(val pageCount: Int) : ReaderPageJumpValidation
    data class Valid(val page: Int) : ReaderPageJumpValidation
}

internal fun validateReaderPageJump(input: String, pageCount: Int): ReaderPageJumpValidation {
    val value = input.trim()
    if (value.isEmpty()) return ReaderPageJumpValidation.Empty
    if (!value.all { it in '0'..'9' }) return ReaderPageJumpValidation.NotInteger
    val page = value.toIntOrNull() ?: return ReaderPageJumpValidation.OutOfRange(pageCount)
    if (pageCount <= 0 || page !in 1..pageCount) return ReaderPageJumpValidation.OutOfRange(pageCount)
    return ReaderPageJumpValidation.Valid(page)
}

private const val MAX_PAGE_INPUT_LENGTH = 12

/** Page-number entry dialog; it only reports valid in-range pages and never changes position on dismissal. */
@Composable
internal fun ReaderPageJumpDialog(
    currentPage: Int,
    pageCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeCount = pageCount.coerceAtLeast(1)
    val initialPage = currentPage.coerceIn(1, safeCount)
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    var input by remember(initialPage, pageCount) {
        val initialText = initialPage.toString()
        mutableStateOf(TextFieldValue(initialText, selection = TextRange(0, initialText.length)))
    }
    val validation = validateReaderPageJump(input.text, pageCount)
    val errorText = when (validation) {
        ReaderPageJumpValidation.Empty -> stringResource(Res.string.reader_jump_page_error_empty)
        ReaderPageJumpValidation.NotInteger -> stringResource(Res.string.reader_jump_page_error_integer)
        is ReaderPageJumpValidation.OutOfRange -> stringResource(Res.string.reader_jump_page_error_range, validation.pageCount)
        is ReaderPageJumpValidation.Valid -> null
    }
    val submit: () -> Unit = {
        (validation as? ReaderPageJumpValidation.Valid)?.let { onConfirm(it.page) }
    }
    EviloDialog(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.reader_jump_page),
        icon = EviloIcons.PageJump,
        modifier = modifier,
        actions = {
            EviloDialogButton(stringResource(Res.string.my_cancel), onClick = onDismiss, primary = false)
            EviloDialogButton(
                text = stringResource(Res.string.reader_jump_page_confirm),
                onClick = submit,
                enabled = validation is ReaderPageJumpValidation.Valid,
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                if (event.key == Key.Escape) {
                    if (event.type == KeyEventType.KeyDown) onDismiss()
                    true
                } else false
            },
            verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium),
        ) {
            Text(
                stringResource(Res.string.reader_jump_page_current, initialPage, safeCount),
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                value = input,
                onValueChange = { next ->
                    input = if (next.text.length <= MAX_PAGE_INPUT_LENGTH) next else {
                        val text = next.text.take(MAX_PAGE_INPUT_LENGTH)
                        next.copy(text = text, selection = TextRange(text.length), composition = null)
                    }
                },
                label = { Text(stringResource(Res.string.reader_jump_page_input_label)) },
                singleLine = true,
                isError = errorText != null,
                supportingText = errorText?.let { message -> { Text(message) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
        }
    }
}
