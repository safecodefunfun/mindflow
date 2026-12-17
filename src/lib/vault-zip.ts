import JSZip from 'jszip'
import type { Library } from '../types'
import { parseLibrary, serializeLibrary } from './vault'

/**
 * Markdown 库压缩包：每页一个 .md，目录即文件夹。
 * mindflow.json 只记录当前页面与空文件夹，其余全部由 .md 文件推导。
 */

interface VaultMeta {
  app: 'MindFlow'
  format: 'mindflow-markdown-vault'
  version: 1
  currentPath: string
  folders: string[]
  exportedAt: string
}

export async function makeVaultZip(lib: Library): Promise<Blob> {
  const vault = serializeLibrary(lib)
  const zip = new JSZip()
  for (const [path, content] of Object.entries(vault.files)) zip.file(path, content)
  const meta: VaultMeta = {
    app: 'MindFlow',
    format: 'mindflow-markdown-vault',
    version: 1,
    currentPath: vault.currentPath,
    folders: vault.folders,
    exportedAt: new Date().toISOString(),
  }
  zip.file('mindflow.json', JSON.stringify(meta, null, 2))
  return zip.generateAsync({ type: 'blob', compression: 'DEFLATE' })
}

export async function parseVaultZip(file: Blob): Promise<Library> {
  const zip = await JSZip.loadAsync(file)
  const files: Record<string, string> = {}
  for (const name of Object.keys(zip.files)) {
    const entry = zip.files[name]
    if (entry.dir || !name.toLowerCase().endsWith('.md')) continue
    files[name.replace(/^\/+/, '')] = await entry.async('string')
  }
  if (!Object.keys(files).length) throw new Error('压缩包里没有 .md 页面')

  let meta: Partial<VaultMeta> = {}
  const metaEntry = zip.file('mindflow.json')
  if (metaEntry) {
    try {
      meta = JSON.parse(await metaEntry.async('string')) as Partial<VaultMeta>
    } catch {
      // 元信息损坏时按文件路径推导
    }
  }

  return parseLibrary({
    version: 1,
    files,
    folders: Array.isArray(meta.folders) ? meta.folders : [],
    currentPath: typeof meta.currentPath === 'string' ? meta.currentPath : '',
    updatedAt: Date.now(),
  })
}
