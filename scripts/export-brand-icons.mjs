import { promises as fs } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { Resvg } from '@resvg/resvg-js'

/**
 * 从品牌 SVG 重新导出 PNG：
 *   node scripts/export-brand-icons.mjs
 *
 * 线性图标在 SVG 里使用 currentColor，栅格化前替换为品牌墨色；
 * 激活态 / 反白与 logo 的颜色已写死在 SVG 内，直接渲染。
 */

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const ICON_STATES = ['line', 'active', 'inverse']
const ICON_SIZES = [24, 32, 48]
const INK = '#1A1D1B'

function render(svg, size) {
  return new Resvg(svg, {
    fitTo: { mode: 'width', value: size },
    background: 'rgba(0,0,0,0)',
  })
    .render()
    .asPng()
}

async function writePng(dir, name, png) {
  await fs.mkdir(dir, { recursive: true })
  await fs.writeFile(path.join(dir, name), png)
}

async function exportIcons() {
  const outputs = [
    path.join(ROOT, 'public', 'brand', 'icons', 'png'),
    path.join(ROOT, 'assets', 'ray-brand-kit', 'icons', 'png'),
  ]
  let written = 0

  for (const state of ICON_STATES) {
    const sourceDir = path.join(ROOT, 'assets', 'ray-brand-kit', 'icons', 'svg', state)
    const names = (await fs.readdir(sourceDir)).filter((name) => name.endsWith('.svg')).sort()
    if (names.length !== 28) {
      throw new Error(`${state} 图标应为 28 个，实际 ${names.length} 个`)
    }
    for (const name of names) {
      let svg = await fs.readFile(path.join(sourceDir, name), 'utf8')
      if (svg.includes('currentColor')) svg = svg.replaceAll('currentColor', INK)
      const pngName = name.replace(/\.svg$/i, '.png')
      for (const size of ICON_SIZES) {
        const png = render(svg, size)
        for (const output of outputs) {
          await writePng(path.join(output, String(size), state), pngName, png)
          written += 1
        }
      }
    }
  }

  return written
}

async function exportLogo() {
  const svgDir = path.join(ROOT, 'assets', 'ray-brand-kit', 'logo', 'svg')
  const outputs = [
    path.join(ROOT, 'public', 'brand', 'logo', 'png'),
    path.join(ROOT, 'assets', 'ray-brand-kit', 'logo', 'png'),
  ]
  const jobs = [
    {
      svg: 'mark.svg',
      targets: [
        [24, 'mark-24.png'],
        [32, 'mark-32.png'],
        [48, 'mark-48.png'],
        [128, 'mark-128.png'],
        [256, 'mark-256.png'],
      ],
    },
    { svg: 'mark-inverse.svg', targets: [[128, 'mark-inverse-128.png']] },
    { svg: 'mark-mono.svg', targets: [[128, 'mark-mono-128.png']] },
    {
      svg: 'app-icon.svg',
      targets: [16, 24, 32, 48, 64, 128, 256, 512, 1024].map((size) => [
        size,
        `app-icon-${size}.png`,
      ]),
    },
  ]

  let written = 0
  for (const job of jobs) {
    const svg = await fs.readFile(path.join(svgDir, job.svg), 'utf8')
    for (const [size, name] of job.targets) {
      const png = render(svg, size)
      for (const output of outputs) {
        await writePng(output, name, png)
        written += 1
      }
    }
  }

  const appIcon = render(await fs.readFile(path.join(svgDir, 'app-icon.svg'), 'utf8'), 1024)
  await writePng(path.join(ROOT, 'build'), 'icon.png', appIcon)
  await writePng(path.join(ROOT, 'electron'), 'icon.png', appIcon)
  written += 2

  return written
}

const iconCount = await exportIcons()
const logoCount = await exportLogo()
console.log(`icon png: ${iconCount}`)
console.log(`logo png: ${logoCount}`)
