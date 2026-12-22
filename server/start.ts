import http from 'node:http'
import { FILE_API_PREFIX, fileServiceHandler } from './file-service.ts'
import { SYNC_API_PREFIX, syncServiceHandler } from './sync-service.ts'
import { AUTH_API_PREFIX, authServiceHandler } from './auth-service.ts'

/**
 * 独立文件 + 同步 + 认证服务（部署到云服务器时使用）：
 *   npm run storage
 * 默认 http://localhost:8790，可用 FILE_SERVICE_PORT / FILE_STORAGE_DIR /
 * SYNC_DIR / SYNC_TOKEN / USERS_DIR 覆盖。
 * 线上用反向代理把 /file-api、/sync-api、/auth-api 指到本服务即可。
 */
const port = Number(process.env.FILE_SERVICE_PORT ?? 8790)

function notFound(res: http.ServerResponse) {
  res.statusCode = 404
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.end(JSON.stringify({ error: 'Not Found' }))
}

const server = http.createServer((req, res) => {
  void authServiceHandler(req, res, () => {
    void fileServiceHandler(req, res, () => {
      void syncServiceHandler(req, res, () => notFound(res))
    })
  })
})

server.listen(port, () => {
  console.log(`认证服务已启动：http://localhost:${port}${AUTH_API_PREFIX}`)
  console.log(`文件服务已启动：http://localhost:${port}${FILE_API_PREFIX}`)
  console.log(`同步服务已启动：http://localhost:${port}${SYNC_API_PREFIX}`)
  console.log(
    process.env.SYNC_TOKEN
      ? '同步服务已启用访问令牌（SYNC_TOKEN）'
      : '同步服务未设置 SYNC_TOKEN，账户令牌仍可正常鉴权',
  )
})
