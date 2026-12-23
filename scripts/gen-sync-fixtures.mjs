// 从 PC 端真实实现生成 VaultCodec golden fixture（Android 单元测试用）
//
//   node scripts/gen-sync-fixtures.mjs
//
// 生成物：android/app/src/test/resources/vault/<case>.json
//   { name, library, vault, parsed }
//   - library: PC 端 Library v4 JSON（serialize 用例的输入）
//   - vault  : 用 src/lib/vault.ts 的 serializeLibrary 真实跑出来的 VaultData
//   - parsed : 对该 vault 做 parseLibrary 后的归一化结果（不含随机 folder id），
//              用于校验 Android VaultCodec.parse 与 PC 完全一致
//
// 说明：Node 24 直接吃 .ts（type stripping）。vault.ts 里的 `from './tree'`
// 是扩展名省略写法，ESM 下无法解析，所以在临时目录里复制一份并补上 .ts 后缀，
// 逻辑一行不改。
import { mkdirSync, readFileSync, writeFileSync, rmSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { tmpdir } from 'node:os'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const tmp = join(tmpdir(), `mf-vault-fixture-${process.pid}`)
mkdirSync(tmp, { recursive: true })

const vaultSrc = readFileSync(join(root, 'src/lib/vault.ts'), 'utf8').replace(
  "from './tree'",
  "from './tree.ts'",
)
writeFileSync(join(tmp, 'vault.ts'), vaultSrc)
writeFileSync(join(tmp, 'tree.ts'), readFileSync(join(root, 'src/lib/tree.ts'), 'utf8'))

const { serializeLibrary, parseLibrary } = await import(pathToFileURL(join(tmp, 'vault.ts')).href)

const FIXED_NOW = 1766300000000
const realNow = Date.now
Date.now = () => FIXED_NOW

const block = (id, text, children = [], extra = {}) => ({ id, text, collapsed: false, children, ...extra })
const page = (id, title, view, rootBlock, extra = {}) => ({
  id,
  title,
  view,
  root: rootBlock,
  updatedAt: FIXED_NOW,
  ...extra,
})

/* ---------------------------------------------------------------- 用例 */

const cases = []

// 1. 导图页：嵌套块、折叠、块正文、根正文、中文与 <br>
cases.push({
  name: 'map-basic',
  library: {
    version: 4,
    docs: [
      page(
        'p-map',
        '产品灵感地图',
        'map',
        block('p-map', '产品灵感地图', [
          block('b1', '捕捉想法', [
            block('b1a', '双击节点即可重命名', [], { body: '块正文第一行\n块正文第二行' }),
            block('b1b', 'Tab 快速添加子节点'),
          ], { collapsed: true }),
          block('b2', '整理内容', [
            block('b2a', '空格折叠 / 展开分支'),
            block('b2b', '多行\n标题用 <br> 保存'),
          ]),
          block('b3', '页面双视图'),
        ], { body: '根节点正文\n第二行' }),
      ),
    ],
    folders: [],
    currentDocId: 'p-map',
    updatedAt: FIXED_NOW,
  },
})

// 2. 文档页：正文 + outline 注释块
cases.push({
  name: 'document-basic',
  library: {
    version: 4,
    docs: [
      page(
        'p-doc',
        '会议纪要',
        'document',
        block('p-doc', '会议纪要', [
          block('d1', '议程', [block('d1a', '上周进展')]),
          block('d2', '结论'),
        ], { body: '# 会议纪要\n\n- 第一条\n- 第二条\n\n> 引用一句\n' }),
      ),
    ],
    folders: [],
    currentDocId: 'p-doc',
    updatedAt: FIXED_NOW,
  },
})

// 3. 多级文件夹 + 空文件夹
cases.push({
  name: 'folders',
  library: {
    version: 4,
    docs: [
      page('p-a', '页面甲', 'map', block('p-a', '页面甲', [block('a1', '子节点')]), {
        folderId: 'f-1',
      }),
      page('p-b', '页面乙', 'document', block('p-b', '页面乙', [], { body: '正文' }), {
        folderId: 'f-2',
      }),
    ],
    folders: [
      { id: 'f-1', name: '产品', parentId: null, createdAt: FIXED_NOW },
      { id: 'f-2', name: '笔记', parentId: 'f-1', createdAt: FIXED_NOW },
      { id: 'f-3', name: '空文件夹', parentId: null, createdAt: FIXED_NOW },
    ],
    currentDocId: 'p-b',
    updatedAt: FIXED_NOW,
  },
})

// 4. 节点关联笔记（noteId → [标题](路径.md)）
cases.push({
  name: 'note-links',
  library: {
    version: 4,
    docs: [
      page('p-1', '总览', 'map', block('p-1', '总览', [
        block('n1', '关联到笔记一', [], { noteId: 'p-2' }),
        block('n2', '关联到笔记二', [], { noteId: 'p-3' }),
      ])),
      page('p-2', '笔记一', 'map', block('p-2', '笔记一', []), { folderId: 'f-1' }),
      page('p-3', '笔记二', 'document', block('p-3', '笔记二', [], { body: '正文' }), {
        folderId: 'f-1',
      }),
    ],
    folders: [{ id: 'f-1', name: '笔记库', parentId: null, createdAt: FIXED_NOW }],
    currentDocId: 'p-1',
    updatedAt: FIXED_NOW,
  },
})

// 5. 边界：重名标题、特殊字符、空正文、折叠无子节点、注释里的 -->
cases.push({
  name: 'edge-cases',
  library: {
    version: 4,
    docs: [
      page('p-d1', '重名页面', 'map', block('p-d1', '重名页面', [block('x1', '内容 --> 含注释结束符')])),
      page('p-d2', '重名页面', 'map', block('p-d2', '重名页面', [])),
      page('p-d3', 'a/b:c*d?e', 'map', block('p-d3', 'a/b:c*d?e', [
        block('x2', '折叠但没子节点', [], { collapsed: true }),
      ])),
      page('p-d4', '空页面', 'map', block('p-d4', '空页面', [])),
    ],
    folders: [],
    currentDocId: 'p-d4',
    updatedAt: FIXED_NOW,
  },
})

/* ---------------------------------------------------------------- 归一化 */

/** 文件夹 id 是随机生成的，比对时只保留路径 / 名称 / 层级 */
function normalize(library, vault) {
  const byPath = new Map()
  for (const [path, text] of Object.entries(vault.files)) {
    const dir = path.split('/').slice(0, -1).join('/')
    byPath.set(text, dir)
  }
  const docs = [...library.docs]
    .map((doc) => {
      const path = Object.keys(vault.files).find((key) => {
        const id = /^id:\s*(.+)$/m.exec(vault.files[key])
        return id && id[1].trim() === doc.id
      })
      const dir = path ? path.split('/').slice(0, -1).join('/') : ''
      return {
        id: doc.id,
        title: doc.title,
        view: doc.view,
        path: path ?? null,
        folderPath: dir || null,
        root: doc.root,
      }
    })
    .sort((a, b) => a.id.localeCompare(b.id))
  return {
    docs,
    folders: [...vault.folders].sort(),
    currentPath: vault.currentPath,
  }
}

/* ---------------------------------------------------------------- 输出 */

const outDir = join(root, 'android/app/src/test/resources/vault')
mkdirSync(outDir, { recursive: true })

for (const item of cases) {
  const vault = serializeLibrary(item.library)
  const reparsed = parseLibrary(vault)
  const record = {
    name: item.name,
    library: item.library,
    vault: {
      version: vault.version,
      files: vault.files,
      folders: [...vault.folders].sort(),
      currentPath: vault.currentPath,
    },
    parsed: normalize(reparsed, vault),
  }
  writeFileSync(join(outDir, `${item.name}.json`), JSON.stringify(record, null, 2) + '\n')
  console.log(`wrote ${item.name}.json  files=${Object.keys(vault.files).length}`)
}

Date.now = realNow
rmSync(tmp, { recursive: true, force: true })
console.log(`fixtures -> ${outDir}`)
