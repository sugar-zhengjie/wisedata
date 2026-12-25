import {
  AuditOutlined,
  BarChartOutlined,
  CloudSyncOutlined,
  DeploymentUnitOutlined,
  FileSearchOutlined,
  RobotOutlined,
} from '@ant-design/icons'
import type { ReactNode } from 'react'

export const AGENT_META: Record<string, { label: string; color: string; icon: ReactNode; desc: string }> = {
  ORCHESTRATOR: { label: '助手', color: 'purple', icon: <RobotOutlined />, desc: '闲聊与使用引导（非问数）' },
  ETL: { label: 'ETL', color: 'blue', icon: <DeploymentUnitOutlined />, desc: '流程清洗与入仓' },
  ANALYTICS: { label: '问数', color: 'cyan', icon: <BarChartOutlined />, desc: '分析查询与图表' },
  SEMANTIC: { label: '语义', color: 'gold', icon: <FileSearchOutlined />, desc: '指标与本体' },
  CATALOG: { label: '目录', color: 'green', icon: <CloudSyncOutlined />, desc: '资产与 Volume' },
  GOVERNANCE: { label: '治理', color: 'orange', icon: <AuditOutlined />, desc: '审批与口径' },
  MULTIMODAL: { label: '多模态', color: 'geekblue', icon: <CloudSyncOutlined />, desc: '文件摄取' },
}

export const SUGGESTED_PROMPTS = [
  '最近销售趋势怎么样？',
  '帮我摄取 volume 并解析目录文件',
  '有哪些 ETL 流程可以运行？',
  '查看语义指标草案与治理待办',
  '登记 Volume 后开始问数',
]

export const ROUTE_HINTS: Record<string, string> = {
  '/etl/flows': '数据清洗 ETL',
  '/catalog/volumes': 'Volume Catalog',
  '/semantic/metrics': '语义指标',
  '/governance/approvals': '治理审批',
  '/platform/jobs': '平台作业',
  '/datasets': '数据集',
  '/catalog/map': '数据地图',
  '/bi/charts': 'BI 报表',
  '/bi/dashboards': 'BI 看板',
}