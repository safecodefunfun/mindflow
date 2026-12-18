import type { SVGProps } from 'react'

/**
 * MindFlow 品牌图标（24 网格，描边 1.5）
 * 几何来源：MindFlow 图标系统 v2 · M 形流动连线 + 两端实心节点。
 * 统一规则：圆角端点 / 圆角连接；实心节点使用 currentColor；
 * 常规墨色由 currentColor 继承，激活态底片由现有样式控制。
 */
type BrandIconProps = SVGProps<SVGSVGElement> & { size?: number }

function base({ size = 16, ...rest }: BrandIconProps) {
  return {
    width: size,
    height: size,
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    // 小尺寸显示时 1.5 会被缩到 1px 以下，做一点光学补偿；24 以上仍保持品牌 1.5
    strokeWidth: size <= 22 ? 1.7 : 1.5,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
    'aria-hidden': true,
    ...rest,
  }
}

export const FileTreeIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M5.5 4.5v10.5M5.5 8h6M5.5 15h6" />
    <circle cx="14" cy="8" r="1.5" fill="currentColor" stroke="none" />
    <circle cx="14" cy="15" r="1.5" fill="currentColor" stroke="none" />
  </svg>
)

export const FolderIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M3.5 8.2a2 2 0 0 1 2-2h3.6l1.6 1.8h7.8a2 2 0 0 1 2 2v7.6a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2Z" />
    <circle cx="7.4" cy="10.6" r="1.4" fill="currentColor" stroke="none" />
  </svg>
)

export const MarkdownIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <rect x="3.5" y="5" width="17" height="14" rx="2" />
    <path d="M6.5 15v-6l2.5 3 2.5-3v6" />
    <path d="M16.5 9v4M14.8 11.3l1.7 1.7 1.7-1.7" />
  </svg>
)

export const MindmapIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M6.9 12c3.4 0 3.6-5.2 9.8-5.2M6.9 12c3.4 0 3.6 5.2 9.8 5.2" />
    <circle cx="5" cy="12" r="1.9" fill="currentColor" stroke="none" />
    <circle cx="18.6" cy="6.8" r="1.9" fill="currentColor" stroke="none" />
    <circle cx="18.6" cy="17.2" r="1.9" fill="currentColor" stroke="none" />
  </svg>
)

export const KnowledgeBaseIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <rect x="4" y="4.5" width="11.5" height="10.5" rx="2" />
    <path d="M18 6.5h.5a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2h-7" />
    <path d="M20.5 9.5a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2h-4.5" />
    <circle cx="7.6" cy="8.1" r="1.4" fill="currentColor" stroke="none" />
  </svg>
)

export const NoteIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M6 3.5h7.6l4.4 4.4v10.6a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-13a2 2 0 0 1 2-2Z" />
    <path d="M13.6 3.5v4.4h4.4" />
    <path d="M8 12h6M8 15.4h4" />
    <circle cx="16.2" cy="16.6" r="1.4" fill="currentColor" stroke="none" />
  </svg>
)

export const AiChatIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4 6.6a2.6 2.6 0 0 1 2.6-2.6h10.8a2.6 2.6 0 0 1 2.6 2.6v6.8a2.6 2.6 0 0 1-2.6 2.6h-6.4l-3.6 3.4v-3.4h-.8a2.6 2.6 0 0 1-2.6-2.6Z" />
    <path d="M12 6.6l1.15 2.25 2.25 1.15-2.25 1.15L12 13.4l-1.15-2.25-2.25-1.15 2.25-1.15Z" fill="currentColor" stroke="none" />
  </svg>
)

export const SearchIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="10.6" cy="10.6" r="5.6" />
    <path d="M14.7 14.7 19.6 19.6" />
  </svg>
)

export const FilterIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4.5 5.5h15l-5.6 6.6v5.3l-3.8 1.9v-7.2Z" />
  </svg>
)

export const TagIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4 5.6A1.6 1.6 0 0 1 5.6 4h6.1l8.2 8.2a1.8 1.8 0 0 1 0 2.6l-5.1 5.1a1.8 1.8 0 0 1-2.6 0L4 11.7Z" />
    <circle cx="8.1" cy="8.1" r="1.4" fill="currentColor" stroke="none" />
  </svg>
)

export const LinkIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M10.2 13.8a4.6 4.6 0 0 0 6.5 0l2.6-2.6a4.6 4.6 0 0 0-6.5-6.5l-1.5 1.5" />
    <path d="M13.8 10.2a4.6 4.6 0 0 0-6.5 0l-2.6 2.6a4.6 4.6 0 0 0 6.5 6.5l1.5-1.5" />
  </svg>
)

export const BrokenLinkIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M8.6 12.2l-2.4 2.4a4.4 4.4 0 0 0 6.2 6.2l2.4-2.4" />
    <path d="M15.4 11.8l2.4-2.4a4.4 4.4 0 0 0-6.2-6.2l-2.4 2.4" />
    <path d="M9.6 9.6 8.2 8.2M14.4 14.4l1.4 1.4" />
  </svg>
)

export const GraphIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M11 7.2 6.4 15.6M13 7.2l4.6 8.4M7.4 17.4h9.2" />
    <circle cx="12" cy="5.4" r="1.9" fill="currentColor" stroke="none" />
    <circle cx="5.4" cy="17.4" r="1.9" fill="currentColor" stroke="none" />
    <circle cx="18.6" cy="17.4" r="1.9" fill="currentColor" stroke="none" />
  </svg>
)

export const SettingsIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4 7h16M4 12h16M4 17h16" />
    <circle cx="15" cy="7" r="2" fill="currentColor" stroke="none" />
    <circle cx="9" cy="12" r="2" fill="currentColor" stroke="none" />
    <circle cx="13" cy="17" r="2" fill="currentColor" stroke="none" />
  </svg>
)

export const HelpIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4 6.6a2.6 2.6 0 0 1 2.6-2.6h10.8a2.6 2.6 0 0 1 2.6 2.6v6.8a2.6 2.6 0 0 1-2.6 2.6h-6.4l-3.6 3.4v-3.4h-.8a2.6 2.6 0 0 1-2.6-2.6Z" />
    <path d="M10.2 8.4a1.9 1.9 0 0 1 3.7.6c0 1.3-1.9 1.5-1.9 2.7" />
    <circle cx="12" cy="14.2" r="1.1" fill="currentColor" stroke="none" />
  </svg>
)

export const PlusIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M12 5v14M5 12h14" />
  </svg>
)

export const ImportIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4 15v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3" />
    <path d="M12 4v9M8.5 9.5 12 13l3.5-3.5" />
  </svg>
)

export const ExportIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4 15v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3" />
    <path d="M12 13V4M8.5 7.5 12 4l3.5 3.5" />
  </svg>
)

export const SplitIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <rect x="4" y="5" width="16" height="14" rx="2" />
    <path d="M12 5v14" />
  </svg>
)

export const ReadingIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M12 6.6C10.2 5.1 7.6 4.5 4.5 4.5v13c3.1 0 5.7.6 7.5 2.1 1.8-1.5 4.4-2.1 7.5-2.1v-13c-3.1 0-5.7.6-7.5 2.1Z" />
    <path d="M12 6.6v13" />
  </svg>
)

export const UndoIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M8 5 4.5 8.5 8 12" />
    <path d="M4.5 8.5H15a4.5 4.5 0 0 1 0 9h-4" />
  </svg>
)

export const RedoIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M16 5l3.5 3.5L16 12" />
    <path d="M19.5 8.5H9a4.5 4.5 0 0 0 0 9h4" />
  </svg>
)

export const SendIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M20 4 4 10.2l6.2 2.6L12.8 19Z" />
    <path d="M20 4l-9.8 8.8" />
  </svg>
)

export const AttachmentIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M19 11.5l-7.8 7.8a5 5 0 0 1-7.1-7.1l7.8-7.8a3.3 3.3 0 0 1 4.7 4.7l-7.8 7.8a1.7 1.7 0 0 1-2.4-2.4l7.1-7.1" />
  </svg>
)

export const MoreIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="5.5" cy="12" r="1.6" fill="currentColor" stroke="none" />
    <circle cx="12" cy="12" r="1.6" fill="currentColor" stroke="none" />
    <circle cx="18.5" cy="12" r="1.6" fill="currentColor" stroke="none" />
  </svg>
)

export const CloseIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M6 6l12 12M18 6 6 18" />
  </svg>
)

export const ChevronIcon = ({ turn = 0, ...props }: BrandIconProps & { turn?: number }) => (
  <svg {...base(props)}>
    <g transform={turn ? `rotate(${turn} 12 12)` : undefined}>
      <path d="M9.5 5.5 16 12l-6.5 6.5" />
    </g>
  </svg>
)

export const TimelapseIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="12" cy="12" r="8" />
    <path d="M12 7.6V12l3 2" />
  </svg>
)
