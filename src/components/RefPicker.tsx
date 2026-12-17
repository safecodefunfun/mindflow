import { useMemo, useState } from 'react'
import type { Page } from '../types'
import { flattenNodes, titleOfDoc } from '../lib/library'
import { nodePath } from '../lib/tree'
import { CloseIcon, DocIcon, LinkIcon, MindMapIcon } from './icons'

interface RefPickerProps {
  docs: Page[]
  currentDocId: string
  /** 弹层标题与副标题（重新指定目标时覆盖） */
  heading?: string
  subheading?: string
  initialTab?: 'doc' | 'node'
  allowDoc?: boolean
  allowNode?: boolean
  /** 限制可选页面（例如只允许选择某个文件夹内的页面） */
  docFilter?: (doc: Page) => boolean
  onClose: () => void
  /** 返回错误提示（null 表示成功，弹层会关闭） */
  onPickDoc: (docId: string) => string | null
  onPickNode: (docId: string, nodeId: string) => string | null
}

export function RefPicker({
  docs,
  currentDocId,
  heading,
  subheading,
  initialTab,
  allowDoc = true,
  allowNode = true,
  docFilter,
  onClose,
  onPickDoc,
  onPickNode,
}: RefPickerProps) {
  const docChoices = useMemo(
    () => docs.filter((doc) => (docFilter ? docFilter(doc) : true)),
    [docs, docFilter],
  )
  const showDoc = allowDoc && docChoices.length > 0
  const showNode = allowNode && docs.length > 0
  const currentExists = docs.some((doc) => doc.id === currentDocId)
  const [tab, setTab] = useState<'doc' | 'node'>(
    initialTab ?? (showDoc ? 'doc' : 'node'),
  )
  const [targetDocId, setTargetDocId] = useState(
    currentExists ? currentDocId : docs[0]?.id ?? '',
  )
  const [error, setError] = useState<string | null>(null)

  const targetDoc = docs.find((doc) => doc.id === targetDocId) ?? docs[0]
  const flatNodes = useMemo(() => {
    if (!targetDoc) return []
    // 引用节点不能再被引用，避免链式歧义；附带路径用于区分同名块
    return flattenNodes(targetDoc.root)
      .filter(({ node }) => !node.ref)
      .map(({ node, depth }) => ({
        node,
        depth,
        // 路径 + 稳定 id 尾号，同名同层块也能区分
        path: `${(nodePath(targetDoc.root, node.id) ?? []).join(' / ')} · #${node.id.slice(-4)}`,
      }))
  }, [targetDoc])

  const pickDoc = (docId: string) => {
    const message = onPickDoc(docId)
    if (message) setError(message)
    else onClose()
  }

  const pickNode = (docId: string, nodeId: string) => {
    const message = onPickNode(docId, nodeId)
    if (message) setError(message)
    else onClose()
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal ref-picker"
        role="dialog"
        aria-label="从已有页面或块中选择"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2>{heading ?? '从已有页面或块中选择'}</h2>
            <p className="modal-sub">
              {subheading ?? '当前块会变成引用块，内容跟随目标实时更新'}
            </p>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={16} />
          </button>
        </div>

        {showDoc && showNode ? (
          <div className="ref-tabs" role="tablist">
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'doc'}
              className={`ref-tab${tab === 'doc' ? ' is-active' : ''}`}
              onClick={() => {
                setTab('doc')
                setError(null)
              }}
            >
              <DocIcon size={14} />
              引用页面
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={tab === 'node'}
              className={`ref-tab${tab === 'node' ? ' is-active' : ''}`}
              onClick={() => {
                setTab('node')
                setTargetDocId(currentExists ? currentDocId : docs[0]?.id ?? '')
                setError(null)
              }}
            >
              <LinkIcon size={14} />
              引用块
            </button>
          </div>
        ) : null}

        {showDoc && (!showNode || tab === 'doc') ? (
          <ul className="ref-list">
            {docChoices.map((doc) => {
              const isMap = doc.view === 'map'
              return (
                <li key={doc.id}>
                  <button
                    type="button"
                    className={`ref-doc-item${doc.id === currentDocId ? ' is-current' : ''}`}
                    onClick={() => pickDoc(doc.id)}
                  >
                    <span className={`ref-doc-icon ${isMap ? 'is-map' : 'is-md'}`}>
                      {isMap ? <MindMapIcon size={15} /> : <DocIcon size={15} />}
                    </span>
                    <span className="ref-doc-name">{titleOfDoc(doc)}</span>
                    <span className={`ref-doc-kind ${isMap ? 'is-map' : 'is-md'}`}>
                      {isMap ? '导图页面' : '文档页面'}
                    </span>
                    {doc.id === currentDocId ? <span className="ref-chip">当前</span> : null}
                  </button>
                </li>
              )
            })}
          </ul>
        ) : (
          <>
            <div className="ref-doc-select">
              {docs.map((doc) => (
                <button
                  key={doc.id}
                  type="button"
                  className={`ref-doc-pill${doc.id === targetDoc?.id ? ' is-active' : ''}`}
                  onClick={() => {
                    setTargetDocId(doc.id)
                    setError(null)
                  }}
                >
                  {doc.view === 'map' ? <MindMapIcon size={12} /> : <DocIcon size={12} />}
                  {titleOfDoc(doc)}
                </button>
              ))}
            </div>
            <ul className="ref-list ref-node-list">
              {flatNodes.map(({ node, depth, path }) => (
                <li key={node.id}>
                  <button
                    type="button"
                    className="ref-node-item"
                    style={{ paddingLeft: 10 + depth * 14 }}
                    onClick={() => targetDoc && pickNode(targetDoc.id, node.id)}
                  >
                    {node.entry ? <DocIcon size={13} /> : <LinkIcon size={13} />}
                    <span className="ref-node-main">
                      <span className="ref-node-text">{node.text.trim() || '空白块'}</span>
                      <span className="ref-node-path">{path}</span>
                    </span>
                    {node.entry ? <span className="ref-node-flag">入口</span> : null}
                  </button>
                </li>
              ))}
              {!flatNodes.length ? <li className="ref-empty">这个页面还没有块</li> : null}
            </ul>
          </>
        )}

        {error ? <p className="ref-error">{error}</p> : null}
        <p className="ref-hint">
          引用块点击可跳转到目标；编辑目标内容，所有引用处同步更新。按 Esc 取消。
        </p>
      </div>
    </div>
  )
}
