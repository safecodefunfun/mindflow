/**
 * Electron 主进程与前端代码之间的桥：
 * 只导出纯 Node 侧可用的实现，由 scripts/build-electron.mjs 用 rolldown 打成 CJS，
 * 避免在桌面端复制一份服务商白名单或文件服务实现。
 */
export { fileServiceHandler, FILE_API_PREFIX } from '../server/file-service.ts'
export { authServiceHandler, AUTH_API_PREFIX } from '../server/auth-service.ts'
export { PROVIDER_PRESETS } from '../src/lib/model-providers.ts'
export { proxyFailureBody, upstreamAgentFor } from '../server/upstream-proxy.ts'
