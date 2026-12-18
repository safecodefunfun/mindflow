import { CheckIcon, FolderIcon } from './icons'

interface VaultSetupProps {
  /** 当前环境是否支持打开本地文件夹 */
  supported: boolean
  busy: boolean
  error: string | null
  onPick: () => void
  onSkip: () => void
}

const POINTS = [
  '笔记保存为 .md 文件，随时可以用其他编辑器打开',
  '文件夹结构就是侧栏的目录结构',
  '资料只保存在这台设备上，不上传云端',
]

/** 首次启动引导：先选择本地笔记目录（类似 Obsidian 的 vault 选择） */
export function VaultSetup({ supported, busy, error, onPick, onSkip }: VaultSetupProps) {
  return (
    <div className="vault-setup" role="dialog" aria-modal="true" aria-label="选择本地笔记文件夹">
      <header className="vault-setup-brand">
        <img src="/brand/logo/svg/mark-glyph.svg" width={22} height={22} alt="" />
        <span>MindFlow</span>
      </header>

      <div className="vault-setup-card">
        <span className="vault-setup-icon">
          <FolderIcon size={28} />
        </span>
        <h1>先为笔记选一个本地文件夹</h1>
        <p className="vault-setup-lead">
          MindFlow 把笔记以 Markdown 文件保存在你自己的文件夹里，和 Obsidian 一样。
        </p>

        <ul className="vault-setup-points">
          {POINTS.map((item) => (
            <li key={item}>
              <CheckIcon size={14} />
              <span>{item}</span>
            </li>
          ))}
        </ul>

        <button
          type="button"
          className="primary-btn vault-setup-pick"
          disabled={!supported || busy}
          onClick={onPick}
        >
          <FolderIcon size={16} />
          {busy ? '正在读取文件夹…' : '选择本地文件夹'}
        </button>
        <p className="vault-setup-hint">
          {supported
            ? '可以选择已有文件夹，也可以在弹窗里新建一个'
            : '当前环境不支持选择文件夹，可先使用浏览器存储'}
        </p>
        {error ? <p className="vault-setup-error">{error}</p> : null}

        <button type="button" className="vault-setup-skip" disabled={busy} onClick={onSkip}>
          暂时使用浏览器存储
        </button>
      </div>

      <p className="vault-setup-foot">本地优先 · 自动保存 · 不依赖云端</p>
    </div>
  )
}
