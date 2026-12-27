package com.arflix.tv.ui.components.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arflix.tv.server.PhoneInputServer
import com.arflix.tv.ui.components.PhoneInputPanel

/**
 * The code that opens the fields of [page] on a phone. With a [messageLabel] the phone also gets a
 * field for the whole message of a provider; [onMessage] says whether it could use that.
 */
@Composable
internal fun SetupPhoneCard(page: SetupPage, messageLabel: String?, onMessage: (String) -> Boolean, modifier: Modifier) {
    val message = listOfNotNull(messageLabel?.let { PhoneInputServer.Field(it, multiline = true) })
    // Every page has its own code: the server keeps the fields it was started with.
    key(page.fields.map { it.id }) {
        PhoneInputPanel(
            title = page.title,
            fields = message + page.fields.map { PhoneInputServer.Field(it.label, it.value, it.hidden, it.multiline) },
            onValues = { values ->
                val used = message.isNotEmpty() && values.firstOrNull()?.isNotBlank() == true && onMessage(values.first())
                if (!used) page.fields.zip(values.drop(message.size)).forEach { (field, value) -> field.onChange(value) }
            },
            modifier = modifier,
            qrSize = 124.dp,
            asCard = true,
        )
    }
}
