/**
 * 把 electron/bridge.ts 打成 electron/bridge.cjs：
 * 桌面端复用 server/file-service.ts 与 src/lib/model-providers.ts，
 * 只保留 Node 内置模块为外部依赖，其余全部内联。
 */
import { build } from 'rolldown'

const result = await build({
  input: 'electron/bridge.ts',
  platform: 'node',
  external: [/^node:/],
  output: {
    file: 'electron/bridge.cjs',
    format: 'cjs',
    codeSplitting: false,
  },
})

for (const output of result.output) {
  if (output.type === 'chunk') {
    console.log(`已生成 ${output.fileName}（${(output.code.length / 1024).toFixed(1)} KB）`)
  }
}
