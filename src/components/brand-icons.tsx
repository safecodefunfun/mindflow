import type { SVGProps } from 'react'

/**
 * MindFlow · Ray 品牌图标 v2（24 网格，20px 有效区，描边 1.5）
 * 几何来源：Ardot《MindFlow 图标系统升级 v2》组件库。
 * 统一规则：圆角端点 / 圆角连接；实心点统一 r=1.35 且使用 currentColor；
 * 常规墨色由 currentColor 继承，激活态在深色栏用浅色底片 + 墨色图标。
 */
type BrandIconProps = SVGProps<SVGSVGElement> & { size?: number }

function base({ size = 16, ...rest }: BrandIconProps) {
  return {
    width: size,
    height: size,
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 1.5,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
    'aria-hidden': true,
    ...rest,
  }
}

export const FileTreeIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M6.5 4.5v15" />
    <path d="M6.5 7h3.5M6.5 12h3.5M6.5 17h3.5" />
    <rect x="10" y="5" width="9.5" height="4" rx="1.8" />
    <rect x="10" y="10" width="9.5" height="4" rx="1.8" />
    <rect x="10" y="15" width="9.5" height="4" rx="1.8" />
  </svg>
)

export const FolderIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4.2 8.4c0-1.3 1-2.3 2.3-2.3h3.2l1.8 2.1h6c1.3 0 2.3 1 2.3 2.3v7.1c0 1.3-1 2.3-2.3 2.3H6.5c-1.3 0-2.3-1-2.3-2.3z" />
  </svg>
)

export const MarkdownIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <rect x="3.5" y="4.5" width="17" height="15" rx="2.5" />
    <path d="M7.2 15V9.2l3.3 4.4 3.3-4.4V15" />
    <path d="M17 8.8v6.4M15.2 13.4L17 15.2l1.8-1.8" />
  </svg>
)

export const MindmapIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <rect x="9" y="9.5" width="6" height="5" rx="1.8" />
    <path d="M9 11c-2.2 0-3.2-1.6-4.2-3.6M9 13c-2.2 0-3.2 1.6-4.2 3.6M15 12h3.6" />
    <circle cx="4.2" cy="6.2" r="1.35" fill="currentColor" stroke="none" />
    <circle cx="4.2" cy="17.8" r="1.35" fill="currentColor" stroke="none" />
    <circle cx="19.8" cy="12" r="1.35" fill="currentColor" stroke="none" />
  </svg>
)

export const KnowledgeBaseIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M12 4.2l8.1 3.7-8.1 3.7-8.1-3.7z" />
    <path d="M3.9 11.6l8.1 3.7 8.1-3.7" />
    <path d="M3.9 15.5l8.1 3.7 8.1-3.7" />
  </svg>
)

export const NoteIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M5.5 7.2c0-1.5 1.2-2.7 2.7-2.7h7.6l3.2 3.2v9.1c0 1.5-1.2 2.7-2.7 2.7H8.2c-1.5 0-2.7-1.2-2.7-2.7z" />
    <path d="M15.8 4.5v3.2h3.2" />
    <path d="M8.7 10.5h6M8.7 14h4" />
  </svg>
)

export const AiChatIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M7.6 4.8h8.8a2.8 2.8 0 0 1 2.8 2.8v5.6a2.8 2.8 0 0 1-2.8 2.8h-5.4L7.2 19v-3.1a2.8 2.8 0 0 1-2.4-2.8V7.6a2.8 2.8 0 0 1 2.8-2.8z" />
    <path d="M12 8.1c.4 1.6 1.1 2.3 2.7 2.7-1.6.4-2.3 1.1-2.7 2.7-.4-1.6-1.1-2.3-2.7-2.7 1.6-.4 2.3-1.1 2.7-2.7z" fill="currentColor" stroke="none" />
  </svg>
)

export const SearchIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="10.6" cy="10.6" r="6.1" />
    <path d="M15.2 15.2l4.4 4.4" />
  </svg>
)

export const FilterIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4.5 5.5h15l-6 7v5.5l-3 1.5v-7z" />
  </svg>
)

export const TagIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M4.5 10.8V6.4a1.9 1.9 0 0 1 1.9-1.9h4.4c.5 0 1 .2 1.35.6l7.8 7.8a1.9 1.9 0 0 1 0 2.7l-4.2 4.2a1.9 1.9 0 0 1-2.7 0l-7.8-7.8a1.9 1.9 0 0 1-.55-1.35z" />
    <circle cx="8.2" cy="8.2" r="1.35" fill="currentColor" stroke="none" />
  </svg>
)

export const LinkIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M9.5 14.5l5-5" />
    <path d="M7.2 12.8l-1.4 1.4a3.3 3.3 0 0 0 4.7 4.7l1.4-1.4" />
    <path d="M16.8 11.2l1.4-1.4a3.3 3.3 0 0 0-4.7-4.7l-1.4 1.4" />
  </svg>
)

export const BrokenLinkIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M9.5 13.5l1.6-1.6" />
    <path d="M7.2 12.8l-1.4 1.4a3.3 3.3 0 0 0 4.7 4.7l1.4-1.4" />
    <path d="M16.8 11.2l1.4-1.4a3.3 3.3 0 0 0-4.7-4.7l-1.4 1.4" />
    <path d="M15.2 15.2l4 4M19.2 15.2l-4 4" />
  </svg>
)

export const GraphIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="6.2" cy="7.4" r="2.2" />
    <circle cx="17.8" cy="8.6" r="2.2" />
    <circle cx="12" cy="17.6" r="2.2" />
    <path d="M8.3 8l7.5 1M7.2 9.5l3.6 6.3M16.7 10.6l-3.5 5.1" />
  </svg>
)

export const SettingsIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="12" cy="12" r="3.2" />
    <path d="M12 3.8l1.1 2.1 2.3-.4 1.2 2 1.7 1.6-.7 2.2.7 2.2-1.7 1.6-1.2 2-2.3-.4-1.1 2.1h-2.2l-1.1-2.1-2.3.4-1.2-2-1.7-1.6.7-2.2-.7-2.2 1.7-1.6 1.2-2 2.3.4 1.1-2.1z" />
  </svg>
)

export const HelpIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="12" cy="12" r="8.2" />
    <path d="M9.6 9.5a2.5 2.5 0 1 1 3.6 2.3c-.8.4-1.2 1-1.2 1.9v.4" />
    <circle cx="12" cy="17.2" r="1.35" fill="currentColor" stroke="none" />
  </svg>
)

export const PlusIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M12 5v14M5 12h14" />
  </svg>
)

export const ImportIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M12 4.5v10M8.2 10.7L12 14.5l3.8-3.8" />
    <path d="M4.8 16.5v2.2c0 .8.6 1.5 1.5 1.5h11.4c.9 0 1.5-.7 1.5-1.5v-2.2" />
  </svg>
)

export const ExportIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M12 15V5M8.2 8.8L12 5l3.8 3.8" />
    <path d="M4.8 16.5v2.2c0 .8.6 1.5 1.5 1.5h11.4c.9 0 1.5-.7 1.5-1.5v-2.2" />
  </svg>
)

export const SplitIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <rect x="3.8" y="4.8" width="16.4" height="14.4" rx="2.4" />
    <path d="M12 4.8v14.4M7 10h2M15 10h2M7 14h2M15 14h2" />
  </svg>
)

export const ReadingIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M12 6.6c-2.3-1.6-5.2-1.8-8-1v11.6c2.8-.8 5.7-.6 8 1 2.3-1.6 5.2-1.8 8-1V5.6c-2.8-.8-5.7-.6-8 1z" />
    <path d="M12 6.6v11.6" />
  </svg>
)

export const UndoIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M9 7.5L5.5 11 9 14.5" />
    <path d="M5.5 11h8.5a5 5 0 0 1 0 10h-2" />
  </svg>
)

export const RedoIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M15 7.5L18.5 11 15 14.5" />
    <path d="M18.5 11H10a5 5 0 0 0 0 10h2" />
  </svg>
)

export const SendIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M20 4.5L4.6 10.8l6.4 2.2 2.2 6.4z" />
    <path d="M11 13L20 4.5" />
  </svg>
)

export const AttachmentIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M17.6 11.2l-6.9 6.9a3.3 3.3 0 0 1-4.7-4.7l7.6-7.6a2.3 2.3 0 0 1 3.3 3.3l-7.6 7.6a1.3 1.3 0 0 1-1.8-1.8l6.9-6.9" />
  </svg>
)

export const MoreIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="6" cy="12" r="1.35" fill="currentColor" stroke="none" />
    <circle cx="12" cy="12" r="1.35" fill="currentColor" stroke="none" />
    <circle cx="18" cy="12" r="1.35" fill="currentColor" stroke="none" />
  </svg>
)

export const CloseIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <path d="M7 7l10 10M17 7L7 17" />
  </svg>
)

/** chevron 只有向右一个方向，用 turn 复用：下 90°、左 180° */
export const ChevronIcon = ({ turn = 0, ...props }: BrandIconProps & { turn?: number }) => (
  <svg {...base(props)}>
    <g transform={turn ? `rotate(${turn} 12 12)` : undefined}>
      <path d="M9 5.5l7 7-7 7" />
    </g>
  </svg>
)

/** 时光动画：v2 时钟基准 + 左右回放短线（保留语义） */
export const TimelapseIcon = (props: BrandIconProps) => (
  <svg {...base(props)}>
    <circle cx="12" cy="12" r="8.2" />
    <path d="M12 7.5V12l3.2 2" />
    <path d="M3.3 9.9h2.2M2.9 12.2h3.2M3.3 14.5h2.2" />
  </svg>
)
