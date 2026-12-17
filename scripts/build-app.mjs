/**
 * 桌面版前端构建：
 * 与 `npm run build` 使用同一份 Vite 配置，但默认把上传前缀改成同源 /file-api，
 * 这样打包后的应用自带文件服务，资料不会上传到外部服务器。
 * 需要指向远端文件服务时，构建前设置 VITE_FILE_API_BASE 即可覆盖。
 */
import { build } from 'vite'

if (!process.env.VITE_FILE_API_BASE) process.env.VITE_FILE_API_BASE = ''

await build()
