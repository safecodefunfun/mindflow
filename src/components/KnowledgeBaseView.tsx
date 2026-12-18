import type { KbMeta } from '../lib/kb-types'
import { KbSourcesPanel } from './KbSourcesPanel'

interface KnowledgeBaseViewProps {
  kb: KbMeta
  onToast: (message: string) => void
}

/** 知识库详情页：资料库 */
export function KnowledgeBaseView({ kb, onToast }: KnowledgeBaseViewProps) {
  return (
    <div className="kb-view">
      <div className="kb-body">
        <KbSourcesPanel kb={kb} onToast={onToast} />
      </div>
    </div>
  )
}
