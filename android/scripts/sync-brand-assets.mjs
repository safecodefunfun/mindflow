#!/usr/bin/env node
/**
 * 把 assets/ray-brand-kit 的品牌 SVG 派生为 Android vector drawable。
 *
 * 用法（在仓库根目录执行）：
 *   node android/scripts/sync-brand-assets.mjs
 *
 * 规则：
 * - public/brand 是运行期镜像，assets/ray-brand-kit 是设计交付源；两者 SVG
 *   内容一致（assets 额外含 inverse），脚本以 assets 为唯一输入，避免双源漂移；
 * - 只读取设计交付物料 assets/ray-brand-kit，不修改源文件；
 * - 线性图标统一写为墨色，运行期用 Compose tint 换成语义色；
 * - 多色资产（logo / Ray / 空状态）保留原色；
 * - 每个生成文件顶部写入来源路径，禁止手改，否则下次同步会被覆盖。
 *
 * 限制：VectorDrawable 不支持 stroke-dasharray，ray-empty 的虚线连接线
 * 会退化为实线（在 README 的「已知差异」中记录）。
 */

import { promises as fs } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url))
const ANDROID_ROOT = path.resolve(SCRIPT_DIR, '..')
const REPO_ROOT = path.resolve(ANDROID_ROOT, '..')
const BRAND_ROOT = path.join(REPO_ROOT, 'assets', 'ray-brand-kit')
const DS_RES = path.join(ANDROID_ROOT, 'core', 'designsystem', 'src', 'main', 'res')
const APP_RES = path.join(ANDROID_ROOT, 'app', 'src', 'main', 'res')
const DRAWABLE_DIR = path.join(DS_RES, 'drawable')
const APP_DRAWABLE_DIR = path.join(APP_RES, 'drawable')

const ICON_NAMES = [
  'ai-chat', 'attachment', 'broken-link', 'chevron', 'close', 'export', 'file-tree',
  'filter', 'folder', 'graph', 'help', 'import', 'knowledge-base', 'link', 'markdown',
  'mindmap', 'more', 'note', 'plus', 'reading', 'redo', 'search', 'send', 'settings',
  'split', 'tag', 'timelapse', 'undo',
]

/** 空状态插画用主题色引用，浅色 / 深色各一套。 */
const ILLUSTRATION_COLOR_MAP = {
  '#FFFFFF': '@color/brand_illu_card',
  '#D9DED8': '@color/brand_illu_stroke',
  '#DDE1DA': '@color/brand_illu_line',
  '#C8D0C6': '@color/brand_illu_connector',
  '#1A1D1B': '@color/brand_illu_ink',
  '#F4F6F2': '@color/brand_illu_face',
  '#1E7A46': '@color/brand_illu_hat_brim',
  '#2E9E60': '@color/brand_illu_hat',
}

const written = []

function parseAttrs(raw) {
  const attrs = {}
  const re = /([a-zA-Z_:][\w:.-]*)="([^"]*)"/g
  let match
  while ((match = re.exec(raw))) attrs[match[1]] = match[2]
  return attrs
}

function num(value, fallback = 0) {
  const parsed = Number.parseFloat(value)
  return Number.isFinite(parsed) ? parsed : fallback
}

function round(value) {
  return Math.round(value * 1000) / 1000
}

function rectPath(attrs) {
  const x = num(attrs.x)
  const y = num(attrs.y)
  const w = num(attrs.width)
  const h = num(attrs.height)
  const rx = Math.min(num(attrs.rx, num(attrs.ry, 0)), w / 2)
  const ry = Math.min(num(attrs.ry, num(attrs.rx, 0)), h / 2)
  if (rx <= 0 || ry <= 0) {
    return `M${round(x)},${round(y)}H${round(x + w)}V${round(y + h)}H${round(x)}Z`
  }
  return [
    `M${round(x + rx)},${round(y)}`,
    `H${round(x + w - rx)}`,
    `A${round(rx)},${round(ry)} 0 0 1 ${round(x + w)},${round(y + ry)}`,
    `V${round(y + h - ry)}`,
    `A${round(rx)},${round(ry)} 0 0 1 ${round(x + w - rx)},${round(y + h)}`,
    `H${round(x + rx)}`,
    `A${round(rx)},${round(ry)} 0 0 1 ${round(x)},${round(y + h - ry)}`,
    `V${round(y + ry)}`,
    `A${round(rx)},${round(ry)} 0 0 1 ${round(x + rx)},${round(y)}`,
    'Z',
  ].join('')
}

function circlePath(attrs) {
  const cx = num(attrs.cx)
  const cy = num(attrs.cy)
  const r = num(attrs.r)
  return [
    `M${round(cx - r)},${round(cy)}`,
    `A${round(r)},${round(r)} 0 1 0 ${round(cx + r)},${round(cy)}`,
    `A${round(r)},${round(r)} 0 1 0 ${round(cx - r)},${round(cy)}`,
    'Z',
  ].join('')
}

function toAndroidColor(value, colorMap) {
  if (!value || value === 'none' || value === 'transparent') return null
  const key = value.trim().toUpperCase()
  if (colorMap[key]) return colorMap[key]
  if (key === 'CURRENTCOLOR') return '#FF000000'
  if (/^#[0-9A-F]{6}$/.test(key)) return `#FF${key.slice(1)}`
  if (/^#[0-9A-F]{3}$/.test(key)) {
    const [r, g, b] = key.slice(1)
    return `#FF${r}${r}${g}${g}${b}${b}`
  }
  if (/^#[0-9A-F]{8}$/.test(key)) return key
  throw new Error(`无法转换颜色：${value}`)
}

function inheritedStack(rootAttrs) {
  return [{ ...rootAttrs }]
}

function merged(stack) {
  return Object.assign({}, ...stack)
}

/**
 * 解析一个 SVG，返回 <path> 元素字符串数组（不含 vector 外壳）。
 * 支持 rect / circle / path / g，足够覆盖品牌物料；含 transform 的文件不在这里处理。
 *
 * [stripPlate] 用于 active 图标：源文件带一块 #E6F2E9 底片，
 * 按规格底片不烘焙进图标，改由 Compose 容器绘制，因此这里直接跳过。
 */
function svgToPaths(svg, colorMap = {}, warnings = [], { stripPlate = false } = {}) {
  const rootMatch = svg.match(/<svg\b([^>]*)>/)
  if (!rootMatch) throw new Error('SVG 缺少 <svg> 根节点')
  const rootAttrs = parseAttrs(rootMatch[1])
  const stack = inheritedStack(rootAttrs)
  const opacityStack = [1]
  const paths = []

  const tokenRe = /<(\/?)(rect|circle|path|g)\b([^>]*?)(\/?)>/g
  let token
  while ((token = tokenRe.exec(svg))) {
    const [, closing, tag, rawAttrs, selfClosing] = token
    if (closing) {
      if (tag === 'g') {
        stack.pop()
        opacityStack.pop()
      }
      continue
    }

    const attrs = parseAttrs(rawAttrs)
    const parentOpacity = opacityStack[opacityStack.length - 1]
    const currentOpacity = parentOpacity * num(attrs.opacity, 1)

    if (tag === 'g') {
      stack.push({ ...attrs })
      if (!selfClosing) opacityStack.push(currentOpacity)
      continue
    }

    const mergedAttrs = { ...merged(stack), ...attrs }
    if (
      stripPlate &&
      tag === 'rect' &&
      (mergedAttrs.fill ?? '').trim().toLowerCase() === '#e6f2e9'
    ) {
      continue
    }
    let pathData
    if (tag === 'rect') pathData = rectPath(mergedAttrs)
    else if (tag === 'circle') pathData = circlePath(mergedAttrs)
    else if (tag === 'path') pathData = mergedAttrs.d
    if (!pathData) continue

    if (mergedAttrs['stroke-dasharray']) {
      warnings.push(`忽略 stroke-dasharray：${mergedAttrs['stroke-dasharray']}`)
    }
    if (mergedAttrs.transform) {
      throw new Error(`暂不支持 transform，请改用无 transform 的源文件：${mergedAttrs.transform}`)
    }

    const fill = toAndroidColor(mergedAttrs.fill, colorMap)
    const stroke = toAndroidColor(mergedAttrs.stroke, colorMap)
    const strokeWidth = mergedAttrs['stroke-width']
      ? num(mergedAttrs['stroke-width'])
      : (stroke ? 1 : null)

    const parts = [`android:pathData="${pathData.replaceAll('"', '&quot;')}"`]
    parts.push(`android:fillColor="${fill ?? '#00000000'}"`)
    if (stroke && strokeWidth && strokeWidth > 0) {
      parts.push(`android:strokeColor="${stroke}"`)
      parts.push(`android:strokeWidth="${round(strokeWidth)}"`)
      if (mergedAttrs['stroke-linecap'] === 'round') parts.push('android:strokeLineCap="round"')
      if (mergedAttrs['stroke-linejoin'] === 'round') parts.push('android:strokeLineJoin="round"')
    }
    if (fill && currentOpacity < 1) parts.push(`android:fillAlpha="${round(currentOpacity)}"`)
    if (stroke && currentOpacity < 1) parts.push(`android:strokeAlpha="${round(currentOpacity)}"`)
    paths.push(`    <path\n        ${parts.join('\n        ')} />`)
  }

  return paths
}

function readViewBox(svg) {
  const rootMatch = svg.match(/<svg\b([^>]*)>/)
  const attrs = parseAttrs(rootMatch?.[1] ?? '')
  const box = (attrs.viewBox ?? '').split(/\s+/).map(Number)
  if (box.length === 4 && box.every(Number.isFinite)) {
    return { width: box[2], height: box[3] }
  }
  return { width: num(attrs.width, 24), height: num(attrs.height, 24) }
}

function vectorXml({ width, height, paths, source, comment = '' }) {
  return [
    '<?xml version="1.0" encoding="utf-8"?>',
    `<!-- 由 android/scripts/sync-brand-assets.mjs 生成，请勿手改。`,
    `     来源：${source}${comment ? ` · ${comment}` : ''} -->`,
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
    `    android:width="${width}dp"`,
    `    android:height="${height}dp"`,
    `    android:viewportWidth="${width}"`,
    `    android:viewportHeight="${height}">`,
    ...paths,
    '</vector>',
    '',
  ].join('\n')
}

async function writeResource(dir, name, content) {
  await fs.mkdir(dir, { recursive: true })
  await fs.writeFile(path.join(dir, name), content)
  written.push(path.relative(REPO_ROOT, path.join(dir, name)))
}

async function syncIcons() {
  const sourceDir = path.join(BRAND_ROOT, 'icons', 'svg', 'line')
  const names = (await fs.readdir(sourceDir)).filter((name) => name.endsWith('.svg')).sort()
  if (names.length !== ICON_NAMES.length) {
    throw new Error(`线性图标应为 ${ICON_NAMES.length} 个，实际 ${names.length} 个`)
  }
  for (const name of names) {
    const id = name.replace(/\.svg$/, '')
    if (!ICON_NAMES.includes(id)) throw new Error(`未登记的品牌图标：${id}`)
    const source = path.join('assets', 'ray-brand-kit', 'icons', 'svg', 'line', name)
    const svg = await fs.readFile(path.join(sourceDir, name), 'utf8')
    const { width, height } = readViewBox(svg)
    if (width !== 24 || height !== 24) throw new Error(`${name} 不是 24 网格`)
    const warnings = []
    const paths = svgToPaths(svg, {}, warnings)
    const resourceName = `brand_ic_${id.replaceAll('-', '_')}.xml`
    const content = vectorXml({
      width,
      height,
      paths,
      source: source.replaceAll(path.sep, '/'),
      comment: warnings.length ? warnings.join('；') : '',
    })
    await writeResource(DRAWABLE_DIR, resourceName, content)
  }
}

/**
 * 双色 active 图标：保留 #1E7A46 描边与 #2E9E60 点缀，剥离 #E6F2E9 底片。
 * 生成物不做 tint，选中态底片由 Compose 容器用 mf_accent_soft 绘制。
 */
async function syncActiveIcons() {
  const sourceDir = path.join(BRAND_ROOT, 'icons', 'svg', 'active')
  const names = (await fs.readdir(sourceDir)).filter((name) => name.endsWith('.svg')).sort()
  if (names.length !== ICON_NAMES.length) {
    throw new Error(`active 图标应为 ${ICON_NAMES.length} 个，实际 ${names.length} 个`)
  }
  for (const name of names) {
    const id = name.replace(/\.svg$/, '')
    if (!ICON_NAMES.includes(id)) throw new Error(`未登记的品牌图标：${id}`)
    const source = path.join('assets', 'ray-brand-kit', 'icons', 'svg', 'active', name)
    const svg = await fs.readFile(path.join(sourceDir, name), 'utf8')
    const { width, height } = readViewBox(svg)
    if (width !== 24 || height !== 24) throw new Error(`${name} 不是 24 网格`)
    const paths = svgToPaths(svg, {}, [], { stripPlate: true })
    const resourceName = `brand_ic_${id.replaceAll('-', '_')}_active.xml`
    await writeResource(
      DRAWABLE_DIR,
      resourceName,
      vectorXml({
        width,
        height,
        paths,
        source: source.replaceAll(path.sep, '/'),
        comment: '双色 active，底片已剥离，由容器绘制 mf_accent_soft',
      }),
    )
  }
}

const MULTICOLOR_ASSETS = [
  ['logo/svg/mark.svg', 'brand_logo_mark.xml'],
  ['logo/svg/mark-inverse.svg', 'brand_logo_mark_inverse.xml'],
  ['logo/svg/mark-glyph.svg', 'brand_logo_mark_glyph.xml'],
  ['logo/svg/mark-glyph-white.svg', 'brand_logo_mark_glyph_white.xml'],
  ['ray/svg/ray-avatar.svg', 'brand_ray_avatar.xml'],
  ['ray/svg/ray-avatar-dark.svg', 'brand_ray_avatar_dark.xml'],
  ['ray/svg/ray-avatar-24.svg', 'brand_ray_avatar_24.xml'],
]

async function syncMulticolor() {
  for (const [relative, output] of MULTICOLOR_ASSETS) {
    const source = path.join('assets', 'ray-brand-kit', relative)
    const svg = await fs.readFile(path.join(BRAND_ROOT, relative), 'utf8')
    const { width, height } = readViewBox(svg)
    const paths = svgToPaths(svg)
    await writeResource(
      DRAWABLE_DIR,
      output,
      vectorXml({ width, height, paths, source: source.replaceAll(path.sep, '/') }),
    )
  }

  // 空状态插画：颜色引用 @color，浅色 / 深色各一套。
  const emptySource = path.join('assets', 'ray-brand-kit', 'ray', 'svg', 'ray-empty.svg')
  const emptySvg = await fs.readFile(path.join(BRAND_ROOT, 'ray', 'svg', 'ray-empty.svg'), 'utf8')
  const emptyBox = readViewBox(emptySvg)
  const emptyWarnings = []
  const emptyPaths = svgToPaths(emptySvg, ILLUSTRATION_COLOR_MAP, emptyWarnings)
  await writeResource(
    DRAWABLE_DIR,
    'brand_ray_empty.xml',
    vectorXml({
      width: emptyBox.width,
      height: emptyBox.height,
      paths: emptyPaths,
      source: emptySource.replaceAll(path.sep, '/'),
      comment: emptyWarnings.length ? '虚线连接线退化为实线' : '',
    }),
  )

  const colorFiles = {
    [path.join(DS_RES, 'values', 'brand_illustration_colors.xml')]: [
      ['brand_illu_card', '#FFFFFFFF'],
      ['brand_illu_stroke', '#FFD9DED8'],
      ['brand_illu_line', '#FFDDE1DA'],
      ['brand_illu_connector', '#FFC8D0C6'],
      ['brand_illu_ink', '#FF1A1D1B'],
      ['brand_illu_face', '#FFF4F6F2'],
      ['brand_illu_hat_brim', '#FF1E7A46'],
      ['brand_illu_hat', '#FF2E9E60'],
    ],
    [path.join(DS_RES, 'values-night', 'brand_illustration_colors.xml')]: [
      ['brand_illu_card', '#FF1E211F'],
      ['brand_illu_stroke', '#FF3A403B'],
      ['brand_illu_line', '#FF2B302C'],
      ['brand_illu_connector', '#FF3A403B'],
      ['brand_illu_ink', '#FFF4F6F2'],
      ['brand_illu_face', '#FF171A18'],
      ['brand_illu_hat_brim', '#FF35A46C'],
      ['brand_illu_hat', '#FF4CBA7F'],
    ],
  }
  for (const [file, colors] of Object.entries(colorFiles)) {
    const content = [
      '<?xml version="1.0" encoding="utf-8"?>',
      '<!-- 由 android/scripts/sync-brand-assets.mjs 生成，请勿手改。 -->',
      '<resources>',
      ...colors.map(([name, value]) => `    <color name="${name}">${value}</color>`),
      '</resources>',
      '',
    ].join('\n')
    await fs.mkdir(path.dirname(file), { recursive: true })
    await fs.writeFile(file, content)
    written.push(path.relative(REPO_ROOT, file))
  }
}

async function syncLauncherIcon() {
  const source = path.join('assets', 'ray-brand-kit', 'logo', 'svg', 'mark-glyph-white.svg')
  const svg = await fs.readFile(path.join(BRAND_ROOT, 'logo', 'svg', 'mark-glyph-white.svg'), 'utf8')
  const paths = svgToPaths(svg)
  const scale = 3.2
  // mark-glyph 的有效字形范围：x 5.2–18.8，y 8.2–16.6（24 网格）。
  const glyphWidth = 13.6
  const glyphHeight = 8.4
  const translateX = round((108 - glyphWidth * scale) / 2 - 5.2 * scale)
  const translateY = round((108 - glyphHeight * scale) / 2 - 8.2 * scale)

  const launcherVector = (pathLines, comment) => [
    '<?xml version="1.0" encoding="utf-8"?>',
    `<!-- 由 android/scripts/sync-brand-assets.mjs 生成，请勿手改。${comment} -->`,
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
    '    android:width="108dp"',
    '    android:height="108dp"',
    '    android:viewportWidth="108"',
    '    android:viewportHeight="108">',
    `    <group android:scaleX="${scale}" android:scaleY="${scale}"`,
    `        android:translateX="${translateX}" android:translateY="${translateY}">`,
    ...pathLines.map((line) => `    ${line}`),
    '    </group>',
    '</vector>',
    '',
  ].join('\n')

  await writeResource(
    APP_DRAWABLE_DIR,
    'ic_launcher_foreground.xml',
    launcherVector(paths, `来源：${source.replaceAll(path.sep, '/')}`),
  )

  // Android 13 主题图标只读取 alpha 通道，单色遮罩用同一个字形。
  const monochromePaths = svgToPaths(svg, {
    '#F4F6F2': '#FF000000',
    '#4CBA7F': '#FF000000',
    '#1A1D1B': '#FF000000',
    '#2E9E60': '#FF000000',
  })
  await writeResource(
    APP_DRAWABLE_DIR,
    'ic_launcher_monochrome.xml',
    launcherVector(monochromePaths, `来源：${source.replaceAll(path.sep, '/')}（单色遮罩）`),
  )

  await writeResource(
    APP_DRAWABLE_DIR,
    'ic_launcher_background.xml',
    [
      '<?xml version="1.0" encoding="utf-8"?>',
      '<!-- 由 android/scripts/sync-brand-assets.mjs 生成，请勿手改。来源：logo/svg/app-icon.svg 的墨色底板 -->',
      '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">',
      '    <solid android:color="#FF1A1D1B" />',
      '</shape>',
      '',
    ].join('\n'),
  )

  const adaptive = (withMonochrome) => [
    '<?xml version="1.0" encoding="utf-8"?>',
    '<!-- 由 android/scripts/sync-brand-assets.mjs 生成，请勿手改。 -->',
    '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">',
    '    <background android:drawable="@drawable/ic_launcher_background" />',
    '    <foreground android:drawable="@drawable/ic_launcher_foreground" />',
    ...(withMonochrome
      ? ['    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />']
      : []),
    '</adaptive-icon>',
    '',
  ].join('\n')

  // API 26 起支持自适应图标；API 33 起系统会读取 monochrome 主题图标。
  // monochrome 标签在旧版本会被忽略，因此基础版与 v33 版都写入，避免出现
  // 「mipmap-anydpi 无法打包」的问题（AAPT2 只保留显式 v26 配置）。
  await writeResource(path.join(APP_RES, 'mipmap-anydpi-v26'), 'ic_launcher.xml', adaptive(true))
  await writeResource(path.join(APP_RES, 'mipmap-anydpi-v26'), 'ic_launcher_round.xml', adaptive(true))
  await writeResource(path.join(APP_RES, 'mipmap-anydpi-v33'), 'ic_launcher.xml', adaptive(true))
  await writeResource(path.join(APP_RES, 'mipmap-anydpi-v33'), 'ic_launcher_round.xml', adaptive(true))

  // 清理早期无版本限定的 anydpi 目录，避免重复资源。
  await fs.rm(path.join(APP_RES, 'mipmap-anydpi'), { recursive: true, force: true })
}

async function syncLockfile() {
  const lock = {
    tool: 'android/scripts/sync-brand-assets.mjs',
    brandKit: 'assets/ray-brand-kit',
    note: '生成物清单；修改品牌源后重新运行脚本，不要手改 drawable。',
    outputs: written.sort(),
  }
  const file = path.join(ANDROID_ROOT, 'brand-assets.lock.json')
  await fs.writeFile(file, `${JSON.stringify(lock, null, 2)}\n`)
}

await syncIcons()
await syncActiveIcons()
await syncMulticolor()
await syncLauncherIcon()
await syncLockfile()
console.log(`已生成 ${written.length} 个品牌资源文件。`)
