package com.mindflow.designsystem.brand

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.mindflow.designsystem.theme.MindFlowTheme

/**
 * 单色品牌图标。源 SVG 的描边为 currentColor，派生时统一写成墨色，
 * 显示时通过 tint 换成 railInk / ink2 / ink 等语义色。
 */
@Composable
fun BrandIcon(
    @DrawableRes resId: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MindFlowTheme.colors.ink2,
    size: Dp = MindFlowTheme.sizes.iconMd,
) {
    Icon(
        painter = painterResource(resId),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}

/** 多色品牌资产：保持原色，不做 tint。[size] 为 null 时由 [modifier] 控制尺寸。 */
@Composable
fun BrandImage(
    @DrawableRes resId: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp? = MindFlowTheme.sizes.iconLg,
) {
    Image(
        painter = painterResource(resId),
        contentDescription = contentDescription,
        modifier = if (size != null) modifier.size(size) else modifier,
    )
}
