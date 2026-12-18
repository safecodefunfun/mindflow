package com.mindflow.designsystem.brand

import androidx.annotation.DrawableRes
import com.mindflow.designsystem.R

/**
 * 品牌图标清单。
 *
 * 全部由 `android/scripts/sync-brand-assets.mjs` 从
 * `assets/ray-brand-kit/icons/svg/line/` 下的 SVG 派生，命名规则：
 * 源文件 `mindmap.svg` -> `brand_ic_mindmap.xml`。
 *
 * 只导入 `line/` 状态：
 * - PC 端 `active/` 是「绿色底片 + 深绿描边」的双色位图，
 *   Android 用 Compose 的 tint + 选中底片实现同一效果，不重复导入；
 * - `inverse/` 用 railInk 颜色 tint 即可，不需要单独资源。
 *
 * 更新资源请运行 `node android/scripts/sync-brand-assets.mjs`，
 * 不要手工改 drawable，否则下次同步会被覆盖。
 */
object BrandIcons {
    @DrawableRes val AiChat = R.drawable.brand_ic_ai_chat
    @DrawableRes val Attachment = R.drawable.brand_ic_attachment
    @DrawableRes val BrokenLink = R.drawable.brand_ic_broken_link
    @DrawableRes val Chevron = R.drawable.brand_ic_chevron
    @DrawableRes val Close = R.drawable.brand_ic_close
    @DrawableRes val Export = R.drawable.brand_ic_export
    @DrawableRes val FileTree = R.drawable.brand_ic_file_tree
    @DrawableRes val Filter = R.drawable.brand_ic_filter
    @DrawableRes val Folder = R.drawable.brand_ic_folder
    @DrawableRes val Graph = R.drawable.brand_ic_graph
    @DrawableRes val Help = R.drawable.brand_ic_help
    @DrawableRes val Import = R.drawable.brand_ic_import
    @DrawableRes val KnowledgeBase = R.drawable.brand_ic_knowledge_base
    @DrawableRes val Link = R.drawable.brand_ic_link
    @DrawableRes val Markdown = R.drawable.brand_ic_markdown
    @DrawableRes val Mindmap = R.drawable.brand_ic_mindmap
    @DrawableRes val More = R.drawable.brand_ic_more
    @DrawableRes val Note = R.drawable.brand_ic_note
    @DrawableRes val Plus = R.drawable.brand_ic_plus
    @DrawableRes val Reading = R.drawable.brand_ic_reading
    @DrawableRes val Redo = R.drawable.brand_ic_redo
    @DrawableRes val Search = R.drawable.brand_ic_search
    @DrawableRes val Send = R.drawable.brand_ic_send
    @DrawableRes val Settings = R.drawable.brand_ic_settings
    @DrawableRes val Split = R.drawable.brand_ic_split
    @DrawableRes val Tag = R.drawable.brand_ic_tag
    @DrawableRes val Timelapse = R.drawable.brand_ic_timelapse
    @DrawableRes val Undo = R.drawable.brand_ic_undo
}

/**
 * 多色品牌资产（不可 tint，否则会破坏「墨 + 绿」的两色结构）。
 *
 * logo 来自 `assets/ray-brand-kit/logo/svg/`；
 * Ray 与空状态插画来自 `assets/ray-brand-kit/ray/svg/`。
 */
object BrandAssets {
    @DrawableRes val Mark = R.drawable.brand_logo_mark
    @DrawableRes val MarkInverse = R.drawable.brand_logo_mark_inverse
    @DrawableRes val MarkGlyph = R.drawable.brand_logo_mark_glyph
    @DrawableRes val MarkGlyphWhite = R.drawable.brand_logo_mark_glyph_white

    @DrawableRes val RayAvatar = R.drawable.brand_ray_avatar
    @DrawableRes val RayAvatarDark = R.drawable.brand_ray_avatar_dark
    @DrawableRes val RayAvatar24 = R.drawable.brand_ray_avatar_24
    @DrawableRes val RayEmpty = R.drawable.brand_ray_empty
}
