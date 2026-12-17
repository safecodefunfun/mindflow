import http from 'node:http';
import { FILE_API_PREFIX, fileServiceHandler } from './file-service.js';
/**
 * 独立文件服务（部署到云服务器时使用）：
 *   npm run storage
 * 默认 http://localhost:8790，可用 FILE_SERVICE_PORT / FILE_STORAGE_DIR 覆盖。
 * 线上用反向代理把 /file-api 指到本服务即可。
 */
const port = Number(process.env.FILE_SERVICE_PORT ?? 8790);
const server = http.createServer((req, res) => {
    void fileServiceHandler(req, res, () => {
        res.statusCode = 404;
        res.setHeader('Content-Type', 'application/json; charset=utf-8');
        res.end(JSON.stringify({ error: 'Not Found' }));
    });
});
server.listen(port, () => {
    console.log(`文件服务已启动：http://localhost:${port}${FILE_API_PREFIX}`);
});
