import { useEffect, useRef, useState } from 'react'
import { KB_COVER_PRESETS, KbCover } from './KbCover'
import { CheckIcon, CloseIcon, DatabaseIcon, UploadIcon } from './icons'

interface CreateKbModalProps {
  onClose: () => void
  onCreate: (name: string, cover?: string) => void
}

const MAX_UPLOAD_BYTES = 8 * 1024 * 1024

/** 把上传图片居中裁切并压缩成 256px 封面，控制 localStorage 体积 */
async function coverFromFile(file: File): Promise<string> {
  const url = URL.createObjectURL(file)
  try {
    const image = await new Promise<HTMLImageElement>((resolve, reject) => {
      const el = new Image()
      el.onload = () => resolve(el)
      el.onerror = () => reject(new Error('无法读取这张图片'))
      el.src = url
    })
    const size = 256
    const canvas = document.createElement('canvas')
    canvas.width = size
    canvas.height = size
    const ctx = canvas.getContext('2d')
    if (!ctx) throw new Error('当前浏览器不支持图片处理')
    ctx.fillStyle = '#ffffff'
    ctx.fillRect(0, 0, size, size)
    const scale = Math.max(size / image.width, size / image.height)
    const width = image.width * scale
    const height = image.height * scale
    ctx.drawImage(image, (size - width) / 2, (size - height) / 2, width, height)
    return canvas.toDataURL('image/jpeg', 0.82)
  } finally {
    URL.revokeObjectURL(url)
  }
}

/** 新建知识库：名称 + 封面选择（预设封面或上传图片） */
export function CreateKbModal({ onClose, onCreate }: CreateKbModalProps) {
  const [name, setName] = useState('')
  const [cover, setCover] = useState<string | undefined>(undefined)
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const nameRef = useRef<HTMLInputElement>(null)
  const fileRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    nameRef.current?.focus()
  }, [])

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || event.isComposing) return
      event.preventDefault()
      event.stopImmediatePropagation()
      onClose()
    }
    window.addEventListener('keydown', onKeyDown, true)
    return () => window.removeEventListener('keydown', onKeyDown, true)
  }, [onClose])

  const canSubmit = Boolean(name.trim()) && !uploading

  const submit = () => {
    if (!canSubmit) return
    onCreate(name.trim(), cover)
  }

  const pickFile = async (file: File | undefined) => {
    if (!file) return
    if (!file.type.startsWith('image/')) {
      setError('请选择图片文件')
      return
    }
    if (file.size > MAX_UPLOAD_BYTES) {
      setError('图片不能超过 8MB')
      return
    }
    setError(null)
    setUploading(true)
    try {
      setCover(await coverFromFile(file))
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : '封面上传失败')
    } finally {
      setUploading(false)
    }
  }

  const uploaded = cover?.startsWith('data:') ? cover : undefined

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal kb-create-modal"
        role="dialog"
        aria-label="创建个人知识库"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head kb-create-head">
          <div className="kb-create-title">
            <DatabaseIcon size={18} />
            <h2>创建个人知识库</h2>
          </div>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={16} />
          </button>
        </div>

        <div className="kb-create-body">
          <div className="kb-create-row">
            <label className="kb-create-label" htmlFor="kb-create-name">
              名称 <em>*</em>
            </label>
            <input
              id="kb-create-name"
              ref={nameRef}
              className="kb-create-input"
              value={name}
              placeholder="请输入知识库名称"
              spellCheck={false}
              onChange={(event) => setName(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  event.preventDefault()
                  submit()
                }
              }}
            />
          </div>

          <div className="kb-create-row">
            <span className="kb-create-label">封面</span>
            <div className="kb-cover-grid">
              <button
                type="button"
                className="kb-cover-cell is-upload"
                title="上传本地图片作为封面"
                onClick={() => fileRef.current?.click()}
              >
                <UploadIcon size={22} />
                <span>{uploading ? '处理中…' : '上传'}</span>
              </button>
              {KB_COVER_PRESETS.map((preset) => (
                <button
                  key={preset.id}
                  type="button"
                  className={`kb-cover-cell${cover === preset.id ? ' is-active' : ''}`}
                  title={preset.label}
                  onClick={() => setCover(cover === preset.id ? undefined : preset.id)}
                >
                  <KbCover cover={preset.id} />
                  {cover === preset.id ? (
                    <span className="kb-cover-check">
                      <CheckIcon size={12} />
                    </span>
                  ) : null}
                </button>
              ))}
              {uploaded ? (
                <button
                  type="button"
                  className="kb-cover-cell is-active"
                  title="已上传的封面，点击取消"
                  onClick={() => setCover(undefined)}
                >
                  <KbCover cover={uploaded} />
                  <span className="kb-cover-check">
                    <CheckIcon size={12} />
                  </span>
                </button>
              ) : null}
            </div>
          </div>

          {error ? <p className="kb-create-error">{error}</p> : null}
          <input
            ref={fileRef}
            type="file"
            accept="image/*"
            hidden
            onChange={(event) => {
              void pickFile(event.target.files?.[0])
              event.target.value = ''
            }}
          />
        </div>

        <div className="modal-foot kb-create-foot">
          <button type="button" className="ghost-btn" onClick={onClose}>
            取消
          </button>
          <button type="button" className="primary-btn" disabled={!canSubmit} onClick={submit}>
            确认
          </button>
        </div>
      </div>
    </div>
  )
}
