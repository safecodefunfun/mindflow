import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'
import { AuthProvider } from './lib/auth-context'
import { applyUiSettings, loadUiSettings } from './lib/ui-settings'

// 首屏渲染前先应用字号 / 动效偏好，避免启动时闪一下默认大小
applyUiSettings(loadUiSettings())

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <AuthProvider>
      <App />
    </AuthProvider>
  </StrictMode>,
)
