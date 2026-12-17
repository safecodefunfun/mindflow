import { useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { DatabaseIcon, GraphIcon, HelpIcon, SettingsIcon, UnlinkIcon } from './icons'
import { CloseIcon, KnowledgeBaseIcon, NoteIcon } from './brand-icons'

export type RailSection = 'ray' | 'kb' | 'notes'

interface RibbonProps {
  section: RailSection
  sidebarCollapsed: boolean
  brokenCount: number
  /** 当前仓库名，显示在菜单里 */
  vaultName: string
  onSection: (section: RailSection) => void
  onSettings: () => void
  onLibraryFile: () => void
  onGraph: () => void
  onBroken: () => void
  onHelp: () => void
  onVaults: () => void
  onToggleSidebar: () => void
}

/** 仓库图标：一个文件夹轮廓 */
const VaultIcon = ({ size = 14 }: { size?: number }) => (
  <svg
    width={size}
    height={size}
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    strokeWidth={1.6}
    strokeLinecap="round"
    strokeLinejoin="round"
    aria-hidden="true"
  >
    <path d="M3.5 7.5A1.5 1.5 0 0 1 5 6h4l1.8 2H19a1.5 1.5 0 0 1 1.5 1.5v7A1.5 1.5 0 0 1 19 18H5a1.5 1.5 0 0 1-1.5-1.5Z" />
  </svg>
)

/** 底部菜单图标：三条横线的菜单按钮 */
const MenuIcon = ({ size = 18 }: { size?: number }) => (
  <svg
    width={size}
    height={size}
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    strokeWidth={1.6}
    strokeLinecap="round"
    aria-hidden="true"
  >
    <path d="M4.5 7h15" />
    <path d="M4.5 12h15" />
    <path d="M4.5 17h15" />
  </svg>
)

/** 最左侧浅色窄条：品牌标识、Ray / 知识库 / 笔记 三个入口、底部菜单 */
export function Ribbon({
  section,
  sidebarCollapsed,
  brokenCount,
  vaultName,
  onSection,
  onSettings,
  onLibraryFile,
  onGraph,
  onBroken,
  onHelp,
  onVaults,
  onToggleSidebar,
}: RibbonProps) {
  const [menuOpen, setMenuOpen] = useState(false)
  const menuRef = useRef<HTMLDivElement>(null)

  // 点击外部或 Esc 关闭底部菜单
  useEffect(() => {
    if (!menuOpen) return
    const onPointerDown = (event: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) setMenuOpen(false)
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMenuOpen(false)
    }
    document.addEventListener('mousedown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('mousedown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [menuOpen])

  const item = (key: RailSection, label: string, icon: ReactNode, title: string, activeIcon?: ReactNode) => (
    <button
      type="button"
      className={`rail-item${section === key ? ' is-active' : ''}`}
      title={title}
      aria-pressed={section === key}
      onClick={() => onSection(key)}
    >
      <span className="rail-icon">{section === key && activeIcon ? activeIcon : icon}</span>
      <span className="rail-label">{label}</span>
    </button>
  )

  const pick = (action: () => void) => () => {
    setMenuOpen(false)
    action()
  }

  return (
    <nav className="rail" aria-label="主导航">
      <div className="rail-brand" title="MindFlow · 页面与块知识库">
        <img className="rail-logo" src="/brand/logo/svg/mark-inverse.svg" width={24} height={24} alt="MindFlow" />
      </div>

      <div className="rail-group">
        {item(
          'ray',
          'Ray',
          <img src="/brand/ray/svg/ray-avatar-dark.svg" width={22} height={22} alt="" />,
          'Ray · 知识库检索问答',
          <img src="/brand/ray/svg/ray-avatar.svg" width={22} height={22} alt="" />,
        )}
        {item('kb', '知识库', <KnowledgeBaseIcon size={22} />, '知识库')}
        {item('notes', '笔记', <NoteIcon size={22} />, '笔记 · 导图页面与文档页面')}
      </div>

      <span className="rail-spacer" />

      <div className="rail-foot" ref={menuRef}>
        <button
          type="button"
          className={`rail-menu-btn${menuOpen ? ' is-open' : ''}`}
          title="更多"
          aria-label="更多"
          aria-expanded={menuOpen}
          onClick={() => setMenuOpen((value) => !value)}
        >
          <MenuIcon size={18} />
        </button>

        {menuOpen ? (
          <div className="rail-menu" role="menu">
            <div className="rail-menu-head">
              <span>MindFlow</span>
              <button type="button" className="rail-menu-close" aria-label="关闭菜单" onClick={() => setMenuOpen(false)}>
                <CloseIcon size={12} />
              </button>
            </div>
            <button type="button" className="rail-menu-item" role="menuitem" onClick={pick(onVaults)}>
              <VaultIcon size={14} />
              切换仓库
              <span className="rail-menu-current">{vaultName}</span>
            </button>
            <button type="button" className="rail-menu-item" role="menuitem" onClick={pick(onToggleSidebar)}>
              <NoteIcon size={14} />
              {sidebarCollapsed ? '展开列表栏' : '收起列表栏'}
            </button>
            <button type="button" className="rail-menu-item" role="menuitem" onClick={pick(onGraph)}>
              <GraphIcon size={14} />
              关系图谱
            </button>
            <button type="button" className="rail-menu-item" role="menuitem" onClick={pick(onBroken)}>
              <UnlinkIcon size={14} />
              失效引用
              <span className="rail-menu-count">{brokenCount}</span>
            </button>
            <button type="button" className="rail-menu-item" role="menuitem" onClick={pick(onLibraryFile)}>
              <DatabaseIcon size={14} />
              库文件导入 / 导出
            </button>
            <button type="button" className="rail-menu-item" role="menuitem" onClick={pick(onSettings)}>
              <SettingsIcon size={14} />
              模型设置
            </button>
            <button type="button" className="rail-menu-item" role="menuitem" onClick={pick(onHelp)}>
              <HelpIcon size={14} />
              快捷键
            </button>
          </div>
        ) : null}
      </div>
    </nav>
  )
}
