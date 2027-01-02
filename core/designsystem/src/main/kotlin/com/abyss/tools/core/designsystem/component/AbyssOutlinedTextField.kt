package com.abyss.tools.core.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme

/*
 * UI-FORM-001 · 描边输入框统一外形（负责人 2027-01-02：「方形输入框看着难受」）。
 *
 * M3 `OutlinedTextField` 的默认形状是写死的 token（CornerSmall，4dp），不随
 * 主题形状阶梯走——各功能页直接调用时在所有主题下都是近方框。本组件是全仓
 * 描边输入框的唯一入口：形状取主题阶梯（单行 = extraLarge 胶囊，多行 =
 * largeIncreased），HUD 态（§15 赛博直角、契约冻结）保持 M3 默认外形不变。
 * 参数面与 M3 逐项同名同默认——迁移只换函数名，不换语义。
 */

/**
 * 描边输入框（主题形状版）。参数与 M3 `OutlinedTextField` 逐项同名同默认；
 * [shape] 传 null 时按 [singleLine] / [minLines] 与主题裁决形状。
 */
@Composable
fun AbyssOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape? = null,
) {
    val hud = LocalHudTheme.current != null
    val resolved = shape ?: if (hud) OutlinedTextFieldDefaults.shape else resolveAbyssFieldShape(singleLine, minLines, MaterialTheme.shapes)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        interactionSource = interactionSource,
        shape = resolved,
    )
}

/**
 * 输入框形状裁决（纯函数，单测钉死）：
 *  - 单行（或 minLines ≤ 1）：主题 `extraLarge`（BASE = 28dp，56dp 高即胶囊）；
 *  - 多行：主题 `largeIncreased`（BASE = 20dp）。
 * HUD 态不走本函数（保持 M3 默认，见调用处）。
 */
internal fun resolveAbyssFieldShape(singleLine: Boolean, minLines: Int, shapes: Shapes): Shape =
    if (singleLine || minLines <= 1) shapes.extraLarge else shapes.largeIncreased
