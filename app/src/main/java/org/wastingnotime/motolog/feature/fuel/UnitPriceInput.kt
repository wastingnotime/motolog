package org.wastingnotime.motolog.feature.fuel

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.*
import java.math.BigDecimal

/** Decimal scale is explicit; neither formatting nor editing uses floating point. */
internal fun unitPriceFromDigits(digits: String): String {
    if (digits.isEmpty()) return ""
    require(digits.length <= 15 && digits.all { it in '0'..'9' })
    val padded = digits.padStart(4, '0')
    return padded.dropLast(3) + "." + padded.takeLast(3)
}

private object UnitPriceMask : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val formatted = unitPriceFromDigits(text.text)
        val padding = (4 - text.length).coerceAtLeast(0)
        val decimal = formatted.indexOf('.')
        return TransformedText(AnnotatedString(formatted), object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val padded = offset + padding
                return padded + if (padded >= decimal) 1 else 0
            }
            override fun transformedToOriginal(offset: Int): Int =
                (offset - (if (offset > decimal) 1 else 0) - padding).coerceIn(0, text.length)
        })
    }
}

@Composable
internal fun UnitPriceField(value: String, busy: Boolean, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    var digits by rememberSaveable { mutableStateOf(if (value.isEmpty()) "" else
        BigDecimal(value).movePointRight(3).toBigIntegerExact().toString()) }
    OutlinedTextField(value = digits, onValueChange = { entered ->
        if (entered.length <= 15 && entered.all { it in '0'..'9' }) {
            digits = entered
            change(unitPriceFromDigits(entered))
        }
    }, enabled = !busy, singleLine = true,
        label = { Text("Price per liter BRL/L") }, prefix = { Text("R$") },
        supportingText = { Text("3 decimals · type 6893 for R$6.893") },
        visualTransformation = UnitPriceMask,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }),
        textStyle = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
}
