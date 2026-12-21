import { useState } from 'react'
import { useAuth } from '../lib/auth-context'
import { changePassword } from '../lib/auth'
import { CloseIcon } from './icons'

/**
 * 「我的」用户管理弹窗：查看用户信息、修改密码、退出登录。
 */
export function ProfileModal({
  onClose,
}: {
  onClose: () => void
}) {
  const { user, logout } = useAuth()
  const [oldPassword, setOldPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)
  const [changing, setChanging] = useState(false)

  if (!user) return null

  async function handleChangePassword(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    setSuccess(null)

    if (newPassword.length < 6) {
      setError('新密码至少 6 个字符')
      return
    }
    if (newPassword !== confirmPassword) {
      setError('两次输入的新密码不一致')
      return
    }

    setChanging(true)
    try {
      await changePassword(oldPassword, newPassword)
      setSuccess('密码修改成功，请使用新密码登录')
      setOldPassword('')
      setNewPassword('')
      setConfirmPassword('')
    } catch (err) {
      setError(err instanceof Error ? err.message : '修改密码失败')
    } finally {
      setChanging(false)
    }
  }

  async function handleLogout() {
    await logout()
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div
        className="modal profile-modal"
        role="dialog"
        aria-label="我的账户"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="modal-head">
          <h2>我的</h2>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="关闭">
            <CloseIcon size={16} />
          </button>
        </div>

        <div className="profile-body">
          {/* 用户信息 */}
          <div className="profile-section">
            <div className="profile-avatar">
              {user.username.charAt(0).toUpperCase()}
            </div>
            <div className="profile-info">
              <div className="profile-username">{user.username}</div>
              <div className="profile-userid">ID: {user.userId.slice(0, 8)}…</div>
            </div>
          </div>

          {/* 修改密码 */}
          <div className="profile-section">
            <div className="profile-section-title">修改密码</div>
            <form className="profile-form" onSubmit={handleChangePassword}>
              <input
                type="password"
                className="profile-input"
                placeholder="当前密码"
                value={oldPassword}
                onChange={(e) => setOldPassword(e.target.value)}
                autoComplete="current-password"
              />
              <input
                type="password"
                className="profile-input"
                placeholder="新密码（至少 6 个字符）"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                autoComplete="new-password"
              />
              <input
                type="password"
                className="profile-input"
                placeholder="确认新密码"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                autoComplete="new-password"
              />
              {error && <div className="profile-error">{error}</div>}
              {success && <div className="profile-success">{success}</div>}
              <button
                type="submit"
                className="primary-btn profile-submit"
                disabled={changing}
              >
                {changing ? '请稍候…' : '修改密码'}
              </button>
            </form>
          </div>

          {/* 退出登录 */}
          <div className="profile-section">
            <button type="button" className="profile-logout-btn" onClick={() => void handleLogout()}>
              退出登录
            </button>
          </div>
        </div>
      </div>
    </div>
  )
}
