import http from 'node:http'
import { MCP_API_PREFIX, mcpSnapshotHandler } from './mcp-snapshot.ts'

/**
 * 独立 MCP 快照桥接服务：
 *   npm run mcp-bridge
 * 默认 http://localhost:8791，可用 MCP_BRIDGE_PORT 覆盖。
 * Vite 开发 / 预览环境已同源挂载同样接口，通常无需单独启动；
 * 独立进程用于「MCP 客户端与前端不在同一端口」或生产部署场景。
 */
const port = Number(process.env.MCP_BRIDGE_PORT ?? 8791)

const server = http.createServer((req, res) => {
  void mcpSnapshotHandler(req, res, () => {
    res.statusCode = 404
    res.setHeader('Content-Type', 'application/json; charset=utf-8')
    res.end(JSON.stringify({ error: 'Not Found' }))
  })
})

server.listen(port, () => {
  console.log(`MCP 快照桥接服务已启动：http://localhost:${port}${MCP_API_PREFIX}`)
})
