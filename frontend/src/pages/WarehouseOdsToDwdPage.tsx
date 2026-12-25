import { Alert, Button, Input, Space, Table, Typography, message } from 'antd'
import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { datasetApi, warehouseApi } from '../api'
import type { DsDataset } from '../api/types'

const DEFAULT_ETL_PROMPT =
  '将所选 ODS 表清洗入 DWD：过滤空主键与明显不合理日期，统一标志列 Y/N，保留原列语义，输出到对应 DWD 数据集。'

export default function WarehouseOdsToDwdPage() {
  const navigate = useNavigate()
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [loading, setLoading] = useState(false)
  const [selectedIds, setSelectedIds] = useState<number[]>([])
  const [aiMessage, setAiMessage] = useState(DEFAULT_ETL_PROMPT)
  const [domainCode, setDomainCode] = useState('clinical')
  const [domainName, setDomainName] = useState('临床试验')

  const odsList = useMemo(
    () => datasets.filter((d) => (d.layer ?? 'ODS').toUpperCase() === 'ODS'),
    [datasets],
  )

  const load = () => {
    setLoading(true)
    void datasetApi
      .listWarehouse()
      .then(setDatasets)
      .catch(() => message.error('加载数据集失败'))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    load()
  }, [])

  const onShellOne = async (id: number) => {
    const res = await warehouseApi.odsToDwdShell({ odsDatasetId: id })
    message.success(res.message ?? (res.created ? '已创建 DWD 壳' : '已存在'))
    load()
  }

  const onShellAll = async () => {
    const res = await warehouseApi.odsToDwdShellAll({
      ensureDomainCode: domainCode,
      ensureDomainName: domainName,
      backfillOdsDomain: true,
    })
    const n = Array.isArray(res.results) ? res.results.filter((r) => r.created).length : 0
    message.success(`完成：新建 ${n} 个 DWD 壳，数据域 ${domainCode}`)
    load()
  }

  const onEnsureDomain = async () => {
    await warehouseApi.ensureOdsDwdDomain({ ensureDomainCode: domainCode, ensureDomainName: domainName })
    message.success('数据域已就绪')
  }

  const onDraftEtl = async () => {
    if (selectedIds.length === 0) {
      message.warning('请勾选至少一个 ODS 数据集')
      return
    }
    const flow = await warehouseApi.draftCleaningFlow({
      message: aiMessage,
      name: 'ODS→DWD AI 清洗',
      inputDatasetIds: selectedIds,
    })
    message.success('已生成 ETL 草案')
    if (flow.id != null) {
      navigate(`/etl/flows/${flow.id}/graph`)
    }
  }

  return (
    <>
      <Typography.Title level={4}>AI 清洗到 DWD</Typography.Title>
      <Typography.Paragraph type="secondary">
        ODS 保留贴源；本页创建 <strong>DWD 逻辑壳</strong>（默认共用同一物理表，便于演示发布指标），并在 DWD 上触发语义发现。
        真实清洗请再使用下方 AI 生成 ETL 流程。指标发布时会自动继承源数据集的 <code>domainId</code>。
      </Typography.Paragraph>
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        message="推荐演示顺序"
        description={
          <>
            1. 一键 Ensured 数据域 + 全部 ODS→DWD 壳 → 2. 在{' '}
            <Link to="/semantic/metrics">指标维护</Link> 发布草案 → 3. 或使用 AI ETL 做真实清洗后替换 DWD 物理表。
          </>
        }
      />
      <Space wrap style={{ marginBottom: 16 }}>
        <Input addonBefore="数据域 code" value={domainCode} onChange={(e) => setDomainCode(e.target.value)} style={{ width: 200 }} />
        <Input addonBefore="名称" value={domainName} onChange={(e) => setDomainName(e.target.value)} style={{ width: 200 }} />
        <Button onClick={() => void onEnsureDomain()}>确保数据域</Button>
        <Button type="primary" onClick={() => void onShellAll()}>
          本项目全部 ODS → DWD 壳
        </Button>
      </Space>
      <Typography.Title level={5}>AI 生成清洗 ETL</Typography.Title>
      <Input.TextArea rows={3} value={aiMessage} onChange={(e) => setAiMessage(e.target.value)} style={{ marginBottom: 8 }} />
      <Button type="primary" onClick={() => void onDraftEtl()} disabled={selectedIds.length === 0}>
        为所选 ODS 生成 ETL 草案
      </Button>
      <Table
        style={{ marginTop: 24 }}
        rowKey="id"
        loading={loading}
        dataSource={odsList}
        rowSelection={{
          selectedRowKeys: selectedIds,
          onChange: (keys) => setSelectedIds(keys as number[]),
        }}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 72 },
          { title: 'Code', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '数据域', dataIndex: 'domainId', render: (v) => v ?? '—' },
          { title: '行数', dataIndex: 'rowCount' },
          {
            title: '操作',
            render: (_, row) => (
              <Button size="small" onClick={() => row.id != null && void onShellOne(row.id)}>
                建 DWD 壳
              </Button>
            ),
          },
        ]}
        pagination={{ pageSize: 15 }}
      />
    </>
  )
}