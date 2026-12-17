import { useEffect, useMemo, useState } from 'react'
import type { Library } from '../types'
import { libraryStats, parseLibraryFile, titleOfDoc } from '../lib/library'
import type { LibraryStats } from '../lib/library'
import { parseVaultZip } from '../lib/vault-zip'
import {
  exportMcpSnapshot,
  fetchMcpInfo,
  isMcpAutoSync,
  setMcpAutoSync,
} from '../lib/mcp-export'
import type { McpInfo } from '../lib/mcp-export'
import { CloseIcon, DocIcon, MindMapIcon } from './icons'

/** MCP 客户端配置片段：路径让用户替换成本机的项目目录 */
const MCP_CONFIG = `{
  "mcpServers": {
    "mindflow": {
      "command": "node",
      "args": ["<MindFlow 目录>/server/mcp-server.ts"]
    }
  }
}`

interface LibraryFileModalProps {
  lib: Library
  onClose: () => void
  onExport: () => void
  /** 导出 Markdown 库（每页一个 .md 的压缩包） */
  onExportVault: () => void
  onImport: (incoming: Library, mode: 'merge' | 'overwrite') => void
}

function Stats({ stats }: { stats: LibraryStats }) {
  const items = [
    ['导图页面', stats.mindmaps],
    ['文档页面', stats.markdowns],
    ['块', stats.nodes],
    ['正文', stats.notes],
    ['图片', stats.images],
    ['链接', stats.links],
  ] as const
  return (
    <dl className="lib-stats">
      {items.map(([label, value]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{value}</dd>
        </div>
      ))}
    </dl>
  )
}

export function LibraryFileModal({
  lib,
  onClose,
  onExport,
  onExportVault,
  onImport,
}: LibraryFileModalProps) {
  const currentStats = useMemo(() => libraryStats(lib), [lib])
  const [error, setError] = useState<string | null>(null)
  const [incoming, setIncoming] = useState<{
    library: Library
    fileName: string
    stats: LibraryStats
  } | null>(null)
  const [mode, setMode] = useState<'merge' | 'overwrite'>('merge')
  const [mcpBusy, setMcpBusy] = useState(false)
  const [mcpState, setMcpState] = useState<{ ok: boolean; text: string } | null>(null)
  const [mcpInfo, setMcpInfo] = useState<McpInfo | null>(null)
  const [autoSync, setAutoSync] = useState(() => isMcpAutoSync())
  const [copied, setCopied] = useState(false)

  const configText = useMemo(
    () => (mcpInfo ? JSON.stringify(mcpInfo.config, null, 2) : MCP_CONFIG),
    [mcpInfo],
  )

  // 向本地服务端要一份带绝对路径的配置，用户就不用自己填 node / 项目路径
  useEffect(() => {
    let alive = true
    void fetchMcpInfo().then((info) => {
      if (alive && info) setMcpInfo(info)
    })
    return () => {
      alive = false
    }
  }, [])

  const exportMcp = async () => {
    setMcpBusy(true)
    setMcpState(null)
    const result = await exportMcpSnapshot()
    setMcpBusy(false)
    if (!result.ok) {
      setMcpState({ ok: false, text: result.error ?? '导出失败' })
      return
    }
    // 导出成功后默认打开自动同步，之后编辑内容无需再手动导出
    setMcpAutoSync(true)
    setAutoSync(true)
    const stats = result.stats
    setMcpState({
      ok: true,
      text: [
        `已导出 ${new Date(result.exportedAt ?? Date.now()).toLocaleTimeString('zh-CN')}`,
        stats ? `${stats.pageCount} 页 · ${stats.sourceCount} 条资料 · ${stats.chunkCount} 个片段` : '',
        result.path ? `文件：${result.path}` : '',
      ]
        .filter(Boolean)
        .join(' · '),
    })
  }

  const toggleAutoSync = (on: boolean) => {
    setAutoSync(on)
    setMcpAutoSync(on)
  }

  const copyConfig = async () => {
    try {
      await navigator.clipboard.writeText(configText)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1600)
    } catch {
      setMcpState({ ok: false, text: '复制失败，请手动选择下面的配置' })
    }
  }

  const downloadConfig = () => {
    const blob = new Blob([configText], { type: 'application/json' })
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = 'mindflow-mcp.json'
    anchor.click()
    URL.revokeObjectURL(url)
  }

  const pickFile = async (file: File | undefined) => {
    setError(null)
    setIncoming(null)
    if (!file) return
    try {
      // .zip 是 Markdown 库（页面即 .md 文件），其余按单文件 JSON 库读取
      const isZip = /\.zip$/i.test(file.name) || file.type === 'application/zip'
      if (isZip) {
        const library = await parseVaultZip(file)
        setIncoming({ library, fileName: file.name, stats: libraryStats(library) })
        return
      }
      const text = await file.text()
      const result = parseLibraryFile(text)
      if ('error' in result) {
        setError(result.error)
        return
      }
      setIncoming({
        library: result.library,
        fileName: file.name,
        stats: libraryStats(result.library),
      })
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : '读取文件失败，请重试')
    }
  }

  const titles = incoming
    ? incoming.library.docs.slice(0, 4).map((doc) => titleOfDoc(doc))
    : []

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal library-modal"
        role="dialog"
        aria-label="库文件导入导出"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>库文件</h2>
            <p className="modal-sub">
              单个文件包含全部页面（导图 / 文档视图）、块、正文、图片和链接关系
            </p>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={16} />
          </button>
        </div>

        <section className="lib-section">
          <div className="lib-section-head">
            <h3>Markdown 库</h3>
            <span className="lib-chip">文件夹</span>
          </div>
          <p className="lib-md-hint">
            每页一个 .md 文件，目录即文件夹，引用是 <code>[[页面]]</code>，图片存为链接；导出后可直接用
            Obsidian、Typora 等工具打开。
          </p>
          <div className="lib-section-actions">
            <span className="muted">导出的 .zip 解压即得到完整目录结构</span>
            <button type="button" className="ghost-btn" onClick={onExportVault}>
              导出 Markdown 库
            </button>
          </div>
        </section>

        <section className="lib-section">
          <div className="lib-section-head">
            <h3>导出当前库</h3>
            <span className="lib-chip">v4</span>
          </div>
          <Stats stats={currentStats} />
          <div className="lib-section-actions">
            <span className="muted">文件名带版本号与时间，扩展名 .mindflow.json</span>
            <button type="button" className="primary-btn" onClick={onExport}>
              导出库文件
            </button>
          </div>
        </section>

        <section className="lib-section">
          <div className="lib-section-head">
            <h3>导入库文件</h3>
            <span className="lib-chip muted">覆盖 / 合并</span>
          </div>
          <label className="lib-file-pick">
            <input
              type="file"
              accept=".json,.mindflow,application/json,.zip,application/zip"
              onChange={(event) => {
                void pickFile(event.target.files?.[0])
                event.target.value = ''
              }}
            />
            <DocIcon size={16} />
            <span>{incoming ? incoming.fileName : '选择 .mindflow.json 或 .zip 库文件'}</span>
          </label>

          {error ? <p className="lib-error">{error}</p> : null}

          {incoming ? (
            <div className="lib-preview">
              <div className="lib-file-list">
                {titles.map((title, index) => (
                  <span key={`${title}-${index}`} className="lib-file-title">
                    {incoming.library.docs[index]?.view === 'map' ? (
                      <MindMapIcon size={12} />
                    ) : (
                      <DocIcon size={12} />
                    )}
                    {title}
                  </span>
                ))}
                {incoming.library.docs.length > titles.length ? (
                  <span className="muted">等 {incoming.library.docs.length} 个页面</span>
                ) : null}
              </div>
              <Stats stats={incoming.stats} />
              <div className="lib-modes" role="radiogroup" aria-label="导入方式">
                <label className={`lib-mode${mode === 'merge' ? ' is-active' : ''}`}>
                  <input
                    type="radio"
                    name="lib-import-mode"
                    checked={mode === 'merge'}
                    onChange={() => setMode('merge')}
                  />
                  <span>
                    <strong>合并到当前库</strong>
                    <small>保留现有内容，导入内容会重新分配 id 后追加</small>
                  </span>
                </label>
                <label className={`lib-mode${mode === 'overwrite' ? ' is-active' : ''}`}>
                  <input
                    type="radio"
                    name="lib-import-mode"
                    checked={mode === 'overwrite'}
                    onChange={() => setMode('overwrite')}
                  />
                  <span>
                    <strong>覆盖当前库</strong>
                    <small>替换全部内容，重名标题会自动加序号</small>
                  </span>
                </label>
              </div>
              <p className="lib-warning">
                导入前会写入本地备份，并保留一次撤销记录（⌘/Ctrl + Z 可回退）。
                所有内容只保存在当前浏览器。
              </p>
              <div className="lib-section-actions">
                <span className="muted">同名页面会自动加序号区分</span>
                <button
                  type="button"
                  className="primary-btn"
                  onClick={() => onImport(incoming.library, mode)}
                >
                  导入并应用
                </button>
              </div>
            </div>
          ) : null}
        </section>

        <section className="lib-section">
          <div className="lib-section-head">
            <h3>MCP 服务</h3>
            <span className="lib-chip">只读</span>
          </div>
          <p className="lib-md-hint">
            让 Claude Desktop、Cursor、Trae 等客户端检索本库的页面、资料与关系。下面三步：导出一次快照 →
            把配置粘到客户端 → 之后编辑内容会自动同步，不用再手动导出。
          </p>
          <div className="lib-section-actions">
            <span className="muted">
              {mcpState ? (
                <span className={mcpState.ok ? 'lib-mcp-ok' : 'lib-error'}>{mcpState.text}</span>
              ) : (
                '快照写入 storage/mcp/snapshot.json'
              )}
            </span>
            <button type="button" className="ghost-btn" disabled={mcpBusy} onClick={() => void exportMcp()}>
              {mcpBusy ? '导出中…' : '1. 导出 MCP 快照'}
            </button>
          </div>
          <div className="lib-config">
            <div className="lib-config-head">
              <span>
                {mcpInfo
                  ? '2. 客户端配置（已填入本机绝对路径，直接粘）'
                  : '2. 客户端配置（把路径换成本机实际目录）'}
              </span>
              <div className="lib-config-tools">
                <button type="button" className="lib-config-copy" onClick={() => void copyConfig()}>
                  {copied ? '已复制' : '复制'}
                </button>
                <button type="button" className="lib-config-copy" onClick={downloadConfig}>
                  下载 .json
                </button>
              </div>
            </div>
            <pre>{configText}</pre>
            <label className="lib-autosync">
              <input
                type="checkbox"
                checked={autoSync}
                onChange={(event) => toggleAutoSync(event.target.checked)}
              />
              编辑后自动同步快照（停止输入约 4 秒后写入）
            </label>
            <p className="lib-config-hint">
              粘贴位置：Claude Desktop 在「设置 → Developer → Edit Config」；Cursor 放到项目的{' '}
              <code>.cursor/mcp.json</code>；Trae 在 MCP 设置里添加。重启客户端后即可调用
              mindflow_status、list_pages、read_page、search、list_sources、read_source、page_links。
            </p>
          </div>
        </section>

        <div className="modal-foot">
          <span className="muted">每次保存会保留最近一次库快照作为自动备份</span>
          <button type="button" className="ghost-btn" onClick={onClose}>
            关闭
          </button>
        </div>
      </div>
    </div>
  )
}
