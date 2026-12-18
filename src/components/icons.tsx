import type { SVGProps } from 'react'
import { ChevronIcon } from './brand-icons'

/**
 * 图标出口：与 Ray 品牌图标集对应的图标直接复用 brand-icons，
 * 没有对应资源的（垃圾桶、铅笔、移动、缩放、停止等）保留原有线性图标。
 */
export {
  AiChatIcon as SparklesIcon,
  AttachmentIcon as PaperclipIcon,
  BrokenLinkIcon as UnlinkIcon,
  CloseIcon,
  ExportIcon as DownloadIcon,
  FileTreeIcon as FolderTreeIcon,
  FilterIcon,
  FolderIcon,
  GraphIcon,
  HelpIcon,
  ImportIcon as UploadIcon,
  KnowledgeBaseIcon as DatabaseIcon,
  LinkIcon,
  MarkdownIcon as DocIcon,
  MindmapIcon as MindMapIcon,
  PlusIcon,
  ReadingIcon as BookOpenIcon,
  RedoIcon,
  SearchIcon,
  SendIcon,
  SettingsIcon,
  SplitIcon as ColumnsIcon,
  TagIcon,
  TimelapseIcon as ClockIcon,
  UndoIcon,
} from './brand-icons'

type IconProps = SVGProps<SVGSVGElement> & { size?: number }

function base({ size = 16, ...rest }: IconProps) {
  return {
    width: size,
    height: size,
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    // 与品牌图标保持一致：小尺寸加一点描边，避免看起来发虚
    strokeWidth: size <= 22 ? 1.7 : 1.5,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
    ...rest,
  }
}

/** 品牌 chevron 只有向右一版，按 90° / 180° 复用 */
export const ChevronDownIcon = (props: IconProps) => <ChevronIcon {...props} turn={90} />
export const ChevronRightIcon = (props: IconProps) => <ChevronIcon {...props} />
export const ChevronLeftIcon = (props: IconProps) => <ChevronIcon {...props} turn={180} />

export const TrashIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M4 7h16M9 7V5.5A1.5 1.5 0 0 1 10.5 4h3A1.5 1.5 0 0 1 15 5.5V7M6.5 7l.8 11.2A1.8 1.8 0 0 0 9.1 20h5.8a1.8 1.8 0 0 0 1.8-1.8L17.5 7M10 11v5M14 11v5" />
  </svg>
)

export const TidyIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <rect x="3" y="4" width="6" height="5" rx="1.4" />
    <rect x="15" y="3" width="6" height="5" rx="1.4" />
    <rect x="15" y="16" width="6" height="5" rx="1.4" />
    <path d="M9 6.5h6M18 8v8" />
  </svg>
)

export const FilePlusIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h5" />
    <path d="M14 3l5 5v3M14 3v5h5" />
    <path d="M17 15v6M14 18h6" />
  </svg>
)

export const MinusIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M5 12h14" />
  </svg>
)

export const FitIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M4 9V5.5A1.5 1.5 0 0 1 5.5 4H9M15 4h3.5A1.5 1.5 0 0 1 20 5.5V9M20 15v3.5a1.5 1.5 0 0 1-1.5 1.5H15M9 20H5.5A1.5 1.5 0 0 1 4 18.5V15" />
  </svg>
)

export const CheckIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="m5 12.5 4.5 4.5L19 7" />
  </svg>
)

export const ImageIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <rect x="3.5" y="4.5" width="17" height="15" rx="2.2" />
    <circle cx="9" cy="10" r="1.6" />
    <path d="m5 17 4.2-4.2a1.6 1.6 0 0 1 2.3 0L16 17M14.5 15.5l1.4-1.4a1.6 1.6 0 0 1 2.3 0L20 15.8" />
  </svg>
)

export const ImageOffIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M4 4l16 16" />
    <path d="M20.5 16.5v1a2 2 0 0 1-2 2h-12a2 2 0 0 1-2-2v-11a2 2 0 0 1 2-2h1" />
    <path d="M9.5 5.5h9a2 2 0 0 1 2 2v8.2" />
    <circle cx="9" cy="10" r="1.5" />
    <path d="m6 17 3.6-3.6a1.6 1.6 0 0 1 2.3 0L15 16.5" />
  </svg>
)

/** 跳转图标 */
export const ArrowJumpIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M14 5h5v5" />
    <path d="m19 5-7.5 7.5" />
    <path d="M18.5 14.5v3.7a2 2 0 0 1-2 2H5.8a2 2 0 0 1-2-2V7.5a2 2 0 0 1 2-2h3.7" />
  </svg>
)

/** 铅笔（重命名） */
export const EditIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M4 20h4l10.5-10.5a2.1 2.1 0 0 0-3-3L5 17v3z" />
    <path d="m14.5 6.5 3 3" />
  </svg>
)

/** 入口文档（指向 Markdown 的节点） */
export const EntryIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M13 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h6" />
    <path d="M13 3l4 4v4M13 3v4h4" />
    <path d="M15 16h6M18.5 12.5 22 16l-3.5 3.5" />
  </svg>
)

/** 新建文件夹 */
export const FolderPlusIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M3.5 7.5A2 2 0 0 1 5.5 5.5h4l2 2.2h7a2 2 0 0 1 2 2v8.3a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z" />
    <path d="M12 11.5v5M9.5 14h5" />
  </svg>
)

/** 移动到文件夹 */
export const MoveIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M3.5 7.5A2 2 0 0 1 5.5 5.5h4l2 2.2h7a2 2 0 0 1 2 2v8.3a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z" />
    <path d="M10 13.5h5M12.8 11l2.7 2.5-2.7 2.5" />
  </svg>
)

/** 图谱设置（滑杆） */
export const SlidersIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M5 7h14M5 12h14M5 17h14" />
    <circle cx="9" cy="7" r="2" fill="currentColor" stroke="none" />
    <circle cx="15" cy="12" r="2" fill="currentColor" stroke="none" />
    <circle cx="10" cy="17" r="2" fill="currentColor" stroke="none" />
  </svg>
)

/** 后退 / 前进 */
export const ArrowLeftIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M19 12H5M10 7l-5 5 5 5" />
  </svg>
)

export const ArrowRightIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M5 12h14M14 7l5 5-5 5" />
  </svg>
)

/** 网页 */
export const GlobeIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <circle cx="12" cy="12" r="8.5" />
    <path d="M3.5 12h17M12 3.5c2.2 2.4 3.3 5.3 3.3 8.5S14.2 18.1 12 20.5C9.8 18.1 8.7 15.2 8.7 12S9.8 5.9 12 3.5Z" />
  </svg>
)

/** 刷新 / 重试 */
export const RefreshIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M20 11a8 8 0 1 0-1.9 6.1" />
    <path d="M20 4.5V11h-6.4" />
  </svg>
)

/** 列表视图 */
export const ListIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M8.5 6.5h11M8.5 12h11M8.5 17.5h11" />
    <circle cx="4.6" cy="6.5" r="1.1" fill="currentColor" stroke="none" />
    <circle cx="4.6" cy="12" r="1.1" fill="currentColor" stroke="none" />
    <circle cx="4.6" cy="17.5" r="1.1" fill="currentColor" stroke="none" />
  </svg>
)

/** 卡片视图 */
export const GridIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <rect x="4" y="4" width="6.5" height="6.5" rx="1.3" />
    <rect x="13.5" y="4" width="6.5" height="6.5" rx="1.3" />
    <rect x="4" y="13.5" width="6.5" height="6.5" rx="1.3" />
    <rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.3" />
  </svg>
)

/** 停止生成 */
export const StopIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <rect x="6.5" y="6.5" width="11" height="11" rx="2" fill="currentColor" stroke="none" />
  </svg>
)

/** 文件（PDF / Word 等） */
export const FileTypeIcon = (props: IconProps) => (
  <svg {...base(props)}>
    <path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z" />
    <path d="M14 3v5h5M8.5 13h7M8.5 16.5h4.5" />
  </svg>
)
