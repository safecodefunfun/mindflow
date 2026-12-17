import { useEffect, useState } from 'react'
import type { VaultRegistry } from '../lib/library'
import { CheckIcon, CloseIcon, EditIcon, FolderIcon, RefreshIcon, TrashIcon } from './icons'
import { confirmAction } from '../lib/confirm'

interface VaultModalProps {
  registry: VaultRegistry
  /** 浏览器是否支持直接打开本地文件夹 */
  localSupported: boolean
  onClose: () => void
  onSwitch: (id: string) => void
  onCreate: (name: string) => void
  onRename: (id: string, name: string) => void
  onDelete: (id: string) => void
  onOpenDirectory: () => void
  onReload: (id: string) => void
}

function dayOf(timestamp: number): string {
  try {
    return new Date(timestamp).toLocaleDateString('zh-CN')
  } catch {
    return ''
  }
}

/** 仓库切换器：新建 / 切换 / 重命名 / 删除，风格对齐 Obsidian 的 vault 列表 */
export function VaultModal({
  registry,
  localSupported,
  onClose,
  onSwitch,
  onCreate,
  onRename,
  onDelete,
  onOpenDirectory,
  onReload,
}: VaultModalProps) {
  const [draft, setDraft] = useState('')
  const [renamingId, setRenamingId] = useState<string | null>(null)
  const [renameDraft, setRenameDraft] = useState('')

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        if (renamingId) {
          setRenamingId(null)
          return
        }
        onClose()
      }
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [onClose, renamingId])

  const create = () => {
    const value = draft.trim()
    if (!value) return
    onCreate(value)
    setDraft('')
  }

  const commitRename = (id: string) => {
    const value = renameDraft.trim()
    if (value) onRename(id, value)
    setRenamingId(null)
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal kb-dialog vault-modal"
        role="dialog"
        aria-label="仓库"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>仓库</h2>
            <p className="modal-sub">
              每个仓库是一套独立的页面与文件夹；知识库与 Ray 是全局的，不随仓库切换。
            </p>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={16} />
          </button>
        </div>

        <div className="vault-list">
          {registry.vaults.map((vault) => {
            const current = vault.id === registry.currentId
            return (
              <div key={vault.id} className={`vault-row${current ? ' is-current' : ''}`}>
                {renamingId === vault.id ? (
                  <input
                    className="vault-rename"
                    autoFocus
                    value={renameDraft}
                    spellCheck={false}
                    onChange={(event) => setRenameDraft(event.target.value)}
                    onBlur={() => commitRename(vault.id)}
                    onKeyDown={(event) => {
                      if (event.key === 'Enter') {
                        event.preventDefault()
                        commitRename(vault.id)
                      }
                      if (event.key === 'Escape') {
                        event.preventDefault()
                        setRenamingId(null)
                      }
                    }}
                  />
                ) : (
                  <button
                    type="button"
                    className="vault-main"
                    onClick={() => onSwitch(vault.id)}
                    title={current ? '当前仓库' : `切换到「${vault.name}」`}
                  >
                    <span className="vault-name">{vault.name}</span>
                    <span className="vault-meta">
                      {vault.storage === 'dir'
                        ? `本地文件夹 · ${vault.dirName ?? vault.name}`
                        : `建于 ${dayOf(vault.createdAt)}`}
                    </span>
                  </button>
                )}

                {current ? (
                  <span className="vault-badge">
                    <CheckIcon size={11} />
                    当前
                  </span>
                ) : null}

                <div className="vault-actions">
                  {vault.storage === 'dir' ? (
                    <button
                      type="button"
                      title="从磁盘重新加载（外部改过文件时用）"
                      onClick={() => onReload(vault.id)}
                    >
                      <RefreshIcon size={13} />
                    </button>
                  ) : null}
                  <button
                    type="button"
                    title="重命名"
                    onClick={() => {
                      setRenamingId(vault.id)
                      setRenameDraft(vault.name)
                    }}
                  >
                    <EditIcon size={13} />
                  </button>
                  <button
                    type="button"
                    title={registry.vaults.length <= 1 ? '至少要保留一个仓库' : '删除仓库'}
                    disabled={registry.vaults.length <= 1}
                    onClick={async () => {
                      const ok = await confirmAction({
                        title: `删除仓库「${vault.name}」？`,
                        description: '其中的页面会一并删除，且无法撤销。',
                        confirmLabel: '删除',
                      })
                      if (ok) onDelete(vault.id)
                    }}
                  >
                    <TrashIcon size={13} />
                  </button>
                </div>
              </div>
            )
          })}
        </div>

        <div className="vault-dir-row">
          <button
            type="button"
            className="ghost-btn"
            onClick={onOpenDirectory}
            disabled={!localSupported}
            title={
              localSupported
                ? '选一个本地文件夹作为仓库，页面会写成 .md'
                : '当前浏览器不支持，请使用 Chrome 或 Edge'
            }
          >
            <FolderIcon size={14} />
            打开本地文件夹
          </button>
          <span className="vault-dir-hint">
            {localSupported
              ? '目录里的 .md 会成为页面，目录结构就是侧栏文件夹'
              : '当前浏览器不支持本地文件夹仓库'}
          </span>
        </div>

        <div className="vault-create">
          <input
            value={draft}
            placeholder="新仓库名称"
            spellCheck={false}
            onChange={(event) => setDraft(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                event.preventDefault()
                create()
              }
            }}
          />
          <button type="button" className="primary-btn" disabled={!draft.trim()} onClick={create}>
            新建仓库
          </button>
        </div>

        <div className="modal-foot">
          <span className="muted">仓库数据保存在当前浏览器，与其他仓库互不影响</span>
          <button type="button" className="ghost-btn" onClick={onClose}>
            关闭
          </button>
        </div>
      </div>
    </div>
  )
}
