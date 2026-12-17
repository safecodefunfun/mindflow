import { useEffect, useRef } from 'react'
import type { SlashItem } from '../lib/note-blocks'
import { SLASH_GROUPS } from '../lib/note-blocks'
import { NoteTypeIcon } from './note-icons'

const MENU_WIDTH = 250
const PREVIEW_WIDTH = 268
const GAP = 10

interface NoteInsertMenuProps {
  items: SlashItem[]
  activeIndex: number
  left: number
  top: number
  maxHeight: number
  editorWidth: number
  onHover: (index: number) => void
  onPick: (item: SlashItem) => void
}

/** 每项悬停预览：上方为样式样例，下方为一句说明 */
function PreviewSample({ item }: { item: SlashItem }) {
  switch (item.id) {
    case 'text':
      return (
        <div className="pv-paragraph">
          <p>把想法写成清晰的段落，随时回来补充细节。</p>
          <p>支持 <strong>加粗</strong>、<em>斜体</em> 与行内代码。</p>
        </div>
      )
    case 'h1':
      return (
        <div className="pv-paragraph">
          <div className="pv-h1">标题 1</div>
          <p>用于页面中最主要的大标题。</p>
        </div>
      )
    case 'h2':
      return (
        <div className="pv-paragraph">
          <div className="pv-h2">标题 2</div>
          <p>划分章节，让结构更清楚。</p>
        </div>
      )
    case 'h3':
      return (
        <div className="pv-paragraph">
          <div className="pv-h3">标题 3</div>
          <p>组织小节内的具体内容。</p>
        </div>
      )
    case 'h4':
      return (
        <div className="pv-paragraph">
          <div className="pv-h4">标题 4</div>
          <p>在更细的层级补充说明。</p>
        </div>
      )
    case 'ul':
      return (
        <div className="pv-paragraph">
          <div className="pv-bullet"><span>•</span>第一条要点</div>
          <div className="pv-bullet"><span>•</span>第二条要点</div>
          <div className="pv-bullet"><span>•</span>第三条要点</div>
        </div>
      )
    case 'ol':
      return (
        <div className="pv-paragraph">
          <div className="pv-bullet"><span>1.</span>先梳理目标</div>
          <div className="pv-bullet"><span>2.</span>再拆解步骤</div>
          <div className="pv-bullet"><span>3.</span>最后排优先级</div>
        </div>
      )
    case 'todo':
      return (
        <div className="pv-paragraph">
          <div className="pv-todo is-done"><span className="pv-box">✓</span>已完成的事项</div>
          <div className="pv-todo"><span className="pv-box" />待处理的事项</div>
        </div>
      )
    case 'toggle':
      return (
        <div className="pv-paragraph">
          <div className="pv-toggle">▸ 折叠列表</div>
          <div className="pv-toggle-child">折叠后隐藏的细节内容</div>
        </div>
      )
    case 'page':
      return (
        <div className="pv-paragraph">
          <div className="pv-card">
            <span className="pv-card-icon">▤</span>
            <span>
              <strong>产品需求文档</strong>
              <small>页面</small>
            </span>
          </div>
        </div>
      )
    case 'callout':
      return (
        <div className="pv-paragraph">
          <div className="pv-callout">
            <span className="pv-callout-icon">▣</span>
            <span>重要提示：本周五前完成评审。</span>
          </div>
          <p>用浅色底突出关键信息。</p>
        </div>
      )
    case 'quote':
      return (
        <div className="pv-paragraph">
          <div className="pv-quote">“好的设计是尽可能少的设计。”</div>
          <p>引用他人的话或来源。</p>
        </div>
      )
    case 'table':
      return (
        <div className="pv-paragraph">
          <table className="pv-table">
            <thead>
              <tr>
                <th>名称</th>
                <th>状态</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td>登录页</td>
                <td>进行中</td>
              </tr>
              <tr>
                <td>设置页</td>
                <td>已完成</td>
              </tr>
            </tbody>
          </table>
        </div>
      )
    case 'divider':
      return (
        <div className="pv-paragraph">
          <p>上一段内容</p>
          <div className="pv-hr" />
          <p>下一段内容</p>
        </div>
      )
    case 'link-page':
      return (
        <div className="pv-paragraph">
          <div className="pv-card">
            <span className="pv-card-icon">↳</span>
            <span>
              <strong>链接到页面</strong>
              <small>跳转到其他页面</small>
            </span>
          </div>
        </div>
      )
    case 'image':
      return (
        <div className="pv-media">
          <div className="pv-image">
            <span className="pv-image-sun" />
            <span className="pv-image-hill" />
          </div>
        </div>
      )
    case 'video':
      return (
        <div className="pv-media">
          <div className="pv-video">
            <span className="pv-play" />
          </div>
        </div>
      )
    case 'audio':
      return (
        <div className="pv-media">
          <div className="pv-audio">
            <span className="pv-play small" />
            <span className="pv-wave">
              {[8, 16, 22, 12, 26, 18, 10, 20, 14, 6].map((height, index) => (
                <i key={index} style={{ height }} />
              ))}
            </span>
            <small>0:00</small>
          </div>
        </div>
      )
    case 'code':
      return (
        <div className="pv-media">
          <pre className="pv-code">{'const idea = {\n  clarity: true,\n  done: false\n}'}</pre>
        </div>
      )
    case 'file':
      return (
        <div className="pv-paragraph">
          <div className="pv-card">
            <span className="pv-card-icon">⌘</span>
            <span>
              <strong>项目简报.pdf</strong>
              <small>2.4 MB · 可下载</small>
            </span>
          </div>
        </div>
      )
    case 'bookmark':
      return (
        <div className="pv-paragraph">
          <div className="pv-card">
            <span className="pv-bookmark-badge">W</span>
            <span>
              <strong>whimsical.com</strong>
              <small>团队协作白板</small>
            </span>
          </div>
        </div>
      )
    default:
      return <div className="pv-paragraph">预览</div>
  }
}

/** 输入 / 后弹出的块插入菜单，右侧（空间不足时左侧）显示悬停预览 */
export function NoteInsertMenu({
  items,
  activeIndex,
  left,
  top,
  maxHeight,
  editorWidth,
  onHover,
  onPick,
}: NoteInsertMenuProps) {
  const listRef = useRef<HTMLDivElement>(null)
  const previewItem = items[activeIndex] ?? items[0]

  useEffect(() => {
    const list = listRef.current
    if (!list) return
    const node = list.querySelector<HTMLElement>(`[data-index="${activeIndex}"]`)
    node?.scrollIntoView({ block: 'nearest' })
  }, [activeIndex])

  const spaceRight = editorWidth - (left + MENU_WIDTH + GAP)
  const spaceLeft = left - GAP
  let side: 'right' | 'left' | null = null
  let previewWidth = PREVIEW_WIDTH
  if (spaceRight >= 200) {
    side = 'right'
    previewWidth = Math.min(PREVIEW_WIDTH, spaceRight)
  } else if (spaceLeft >= 200) {
    side = 'left'
    previewWidth = Math.min(PREVIEW_WIDTH, spaceLeft)
  }

  return (
    <div
      className="slash-popover"
      style={{ left, top }}
      onMouseDown={(event) => event.preventDefault()}
    >
      <div className="slash-menu" style={{ width: MENU_WIDTH, maxHeight }} ref={listRef} role="listbox">
        {items.length ? (
          SLASH_GROUPS.map((group) => {
            const groupItems = items.filter((item) => item.group === group.key)
            if (!groupItems.length) return null
            return (
              <div className="slash-group" key={group.key}>
                <div className="slash-group-label">{group.label}</div>
                {groupItems.map((item) => {
                  const index = items.indexOf(item)
                  return (
                    <button
                      type="button"
                      key={item.id}
                      role="option"
                      aria-selected={index === activeIndex}
                      data-index={index}
                      className={`slash-item${index === activeIndex ? ' is-active' : ''}`}
                      onMouseEnter={() => onHover(index)}
                      onClick={() => onPick(item)}
                    >
                      <span className="slash-icon">
                        <NoteTypeIcon name={item.icon} size={17} />
                      </span>
                      <span className="slash-name">{item.name}</span>
                      {item.hint ? <span className="slash-hint">{item.hint}</span> : null}
                    </button>
                  )
                })}
              </div>
            )
          })
        ) : (
          <div className="slash-empty">没有匹配的区块</div>
        )}
      </div>

      {previewItem && side ? (
        <div
          className="slash-preview"
          style={{
            width: previewWidth,
            ...(side === 'right' ? { left: MENU_WIDTH + GAP } : { right: MENU_WIDTH + GAP }),
          }}
          aria-hidden="true"
        >
          <div className="slash-preview-sample">
            <PreviewSample item={previewItem} />
          </div>
          <div className="slash-preview-caption">{previewItem.description}</div>
        </div>
      ) : null}
    </div>
  )
}
