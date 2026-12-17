import { createReadStream, createWriteStream, promises as fs } from 'node:fs';
import { randomBytes } from 'node:crypto';
import path from 'node:path';
/**
 * 极简文件服务：上传 / 读取 / 删除
 *
 * 前端所有上传文件（PDF、图片、Word…）都先存到这里，再按 URL 展示。
 * - 开发环境：由 Vite 中间件直接挂载（见 vite.config.ts），无需额外进程
 * - 线上环境：npm run storage 单独启动，再用反向代理把 /file-api 指过来
 *
 * 文件落在 FILE_STORAGE_DIR（默认 ./storage/files）：
 *   <id>       原始字节
 *   <id>.json  元信息（原名、类型、大小、上传时间）
 */
export const FILE_API_PREFIX = '/file-api/files';
const STORAGE_ROOT = path.resolve(process.env.FILE_STORAGE_DIR ?? 'storage/files');
const MAX_UPLOAD_BYTES = 200 * 1024 * 1024;
const KEY_PATTERN = /^[a-z0-9]{8,40}$/;
function sendJson(res, status, body) {
    res.statusCode = status;
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.end(JSON.stringify(body));
}
async function readMeta(key) {
    try {
        const raw = await fs.readFile(path.join(STORAGE_ROOT, `${key}.json`), 'utf8');
        return JSON.parse(raw);
    }
    catch {
        return null;
    }
}
function headerText(value) {
    if (Array.isArray(value))
        return value[0] ?? '';
    return value ?? '';
}
async function handleUpload(req, res) {
    const rawName = headerText(req.headers['x-file-name']);
    let name = '未命名文件';
    if (rawName) {
        try {
            name = decodeURIComponent(rawName);
        }
        catch {
            name = rawName;
        }
    }
    const type = headerText(req.headers['content-type']) || 'application/octet-stream';
    const key = `${Date.now().toString(36)}${randomBytes(8).toString('hex')}`;
    await fs.mkdir(STORAGE_ROOT, { recursive: true });
    const target = path.join(STORAGE_ROOT, key);
    const temp = `${target}.part`;
    const stream = createWriteStream(temp);
    let size = 0;
    let overflow = false;
    try {
        await new Promise((resolve, reject) => {
            req.on('data', (chunk) => {
                size += chunk.length;
                if (size > MAX_UPLOAD_BYTES) {
                    overflow = true;
                    req.destroy();
                    reject(new Error('文件超过 200MB 上限'));
                    return;
                }
                if (!stream.write(chunk)) {
                    req.pause();
                    stream.once('drain', () => req.resume());
                }
            });
            req.on('end', () => {
                stream.end(() => resolve());
            });
            req.on('error', reject);
            stream.on('error', reject);
        });
        await fs.rename(temp, target);
        const meta = { key, name, type, size, createdAt: Date.now() };
        await fs.writeFile(`${target}.json`, JSON.stringify(meta));
        sendJson(res, 200, { ...meta, url: `${FILE_API_PREFIX}/${key}` });
    }
    catch (error) {
        stream.destroy();
        await fs.rm(temp, { force: true });
        sendJson(res, overflow ? 413 : 500, {
            error: error instanceof Error ? error.message : '上传失败',
        });
    }
}
async function handleDownload(req, res, key) {
    const filePath = path.join(STORAGE_ROOT, key);
    let size;
    try {
        size = (await fs.stat(filePath)).size;
    }
    catch {
        sendJson(res, 404, { error: '文件不存在' });
        return;
    }
    const meta = await readMeta(key);
    res.setHeader('Content-Type', meta?.type || 'application/octet-stream');
    res.setHeader('Accept-Ranges', 'bytes');
    res.setHeader('Cache-Control', 'private, max-age=86400');
    res.setHeader('Content-Disposition', `inline; filename*=UTF-8''${encodeURIComponent(meta?.name ?? key)}`);
    const range = headerText(req.headers.range).trim();
    const match = range ? /^bytes=(\d*)-(\d*)$/.exec(range) : null;
    if (match) {
        let start = match[1] ? Number(match[1]) : Number.NaN;
        let end = match[2] ? Number(match[2]) : Number.NaN;
        if (!Number.isNaN(start) || !Number.isNaN(end)) {
            if (Number.isNaN(start)) {
                start = Math.max(size - end, 0);
                end = size - 1;
            }
            else if (Number.isNaN(end) || end >= size) {
                end = size - 1;
            }
            if (start > end || start >= size) {
                res.statusCode = 416;
                res.setHeader('Content-Range', `bytes */${size}`);
                res.end();
                return;
            }
            res.statusCode = 206;
            res.setHeader('Content-Range', `bytes ${start}-${end}/${size}`);
            res.setHeader('Content-Length', String(end - start + 1));
            if (req.method === 'HEAD') {
                res.end();
                return;
            }
            createReadStream(filePath, { start, end }).pipe(res);
            return;
        }
    }
    res.statusCode = 200;
    res.setHeader('Content-Length', String(size));
    if (req.method === 'HEAD') {
        res.end();
        return;
    }
    createReadStream(filePath).pipe(res);
}
async function handleDelete(res, key) {
    await fs.rm(path.join(STORAGE_ROOT, key), { force: true });
    await fs.rm(path.join(STORAGE_ROOT, `${key}.json`), { force: true });
    res.statusCode = 204;
    res.end();
}
/** 同时兼容 Vite 中间件与独立 http 服务 */
export async function fileServiceHandler(req, res, next) {
    const url = new URL(req.url ?? '/', 'http://localhost');
    if (!url.pathname.startsWith(FILE_API_PREFIX)) {
        next();
        return;
    }
    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('Access-Control-Allow-Methods', 'GET, HEAD, POST, DELETE, OPTIONS');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type, X-File-Name, Range');
    res.setHeader('Access-Control-Expose-Headers', 'Content-Range, Accept-Ranges, Content-Length');
    if (req.method === 'OPTIONS') {
        res.statusCode = 204;
        res.end();
        return;
    }
    const rest = url.pathname.slice(FILE_API_PREFIX.length).replace(/^\//, '');
    try {
        if (req.method === 'POST' && !rest) {
            await handleUpload(req, res);
            return;
        }
        if ((req.method === 'GET' || req.method === 'HEAD') && KEY_PATTERN.test(rest)) {
            await handleDownload(req, res, rest);
            return;
        }
        if (req.method === 'DELETE' && KEY_PATTERN.test(rest)) {
            await handleDelete(res, rest);
            return;
        }
        sendJson(res, 404, { error: '接口不存在' });
    }
    catch (error) {
        console.error('文件服务异常', error);
        sendJson(res, 500, { error: '文件服务内部错误' });
    }
}
