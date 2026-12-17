import { Card, Col, Row, Typography } from 'antd'
import { Link } from 'react-router-dom'
import {
  AuditOutlined,
  BarChartOutlined,
  DatabaseOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons'
import { BRAND } from '../brand'

const pillars = [
  {
    title: 'Unity Semantics',
    desc: '本体建模消除口径歧义，NL2SQL 在完整语义层下目标准确率 90%+',
    icon: <BarChartOutlined style={{ fontSize: 32, color: '#1677ff' }} />,
    to: '/unity/semantics',
  },
  {
    title: 'Data Quality',
    desc: 'YAML 规则引擎、ETL 门禁、剖析漂移（KS/PSI）、异常自学习',
    icon: <DatabaseOutlined style={{ fontSize: 32, color: '#52c41a' }} />,
    to: '/quality/rules',
  },
  {
    title: 'TC Catalog',
    desc: '表/Volume/模型/外部镜像统一目录 + 血缘图/列表双视图',
    icon: <AuditOutlined style={{ fontSize: 32, color: '#faad14' }} />,
    to: '/catalog/tccatalog',
  },
  {
    title: 'Agent 安全防护',
    desc: '双向 Guardrails、OBO、三要素人工确认、OWASP LLM Top10',
    icon: <SafetyCertificateOutlined style={{ fontSize: 32, color: '#eb2f96' }} />,
    to: '/security/guardrails',
  },
]

export default function PlatformCapabilitiesPage() {
  return (
    <div>
      <Typography.Title level={2}>从人工治理到 AI 智能守护</Typography.Title>
      <Typography.Paragraph type="secondary" style={{ maxWidth: 720 }}>
        {BRAND.nameCn} {BRAND.nameEn} 四大核心能力：统一语义、数据质量、多模态目录与 Agent 安全，贯穿对话编排与数据治理全流程。
      </Typography.Paragraph>
      <Row gutter={[16, 16]}>
        {pillars.map((p) => (
          <Col xs={24} md={12} key={p.title}>
            <Link to={p.to} style={{ color: 'inherit' }}>
              <Card hoverable>
                {p.icon}
                <Typography.Title level={4} style={{ marginTop: 12 }}>
                  {p.title}
                </Typography.Title>
                <Typography.Paragraph>{p.desc}</Typography.Paragraph>
              </Card>
            </Link>
          </Col>
        ))}
      </Row>
    </div>
  )
}