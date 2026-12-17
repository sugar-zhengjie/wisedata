import { Button, Select, Table, message } from 'antd'
import { useEffect, useState } from 'react'
import { datasetApi, semanticApi } from '../api'
import type { DsDataset, SemDiscoverRun } from '../api/types'

export default function SemanticDiscoverPage() {
  const [runs, setRuns] = useState<SemDiscoverRun[]>([])
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [datasetId, setDatasetId] = useState<number>()
  const [loading, setLoading] = useState(false)

  const refresh = () => semanticApi.listDiscoverRuns().then(setRuns)

  useEffect(() => {
    datasetApi.listWarehouse().then(setDatasets)
    refresh()
  }, [])

  const runDiscover = async () => {
    if (!datasetId) {
      message.warning('请选择数据集')
      return
    }
    setLoading(true)
    try {
      const r = await semanticApi.discoverDataset(datasetId)
      message.success(`发现完成：指标+${r.metricsCreated} 维度+${r.dimensionsCreated} 绑定+${r.bindingsCreated}`)
      refresh()
    } finally {
      setLoading(false)
    }
  }

  return (
    <div>
      <h2>语义自动发现</h2>
      <p style={{ color: '#666', maxWidth: 640 }}>
        上传/导入数据集后会自动生成 <b>草案</b>（AUTO）。请务必在指标/维度/绑定页面人工核对后再提交治理发布。
      </p>
      <div style={{ marginBottom: 24, display: 'flex', gap: 8 }}>
        <Select
          style={{ width: 320 }}
          placeholder="选择数据集"
          value={datasetId}
          onChange={setDatasetId}
          options={datasets.map((d) => ({ value: d.id!, label: `${d.code} — ${d.name}` }))}
        />
        <Button type="primary" loading={loading} onClick={runDiscover}>
          重新扫描并生成草案
        </Button>
      </div>
      <Table
        rowKey="id"
        dataSource={runs}
        columns={[
          { title: 'ID', dataIndex: 'id' },
          { title: '来源', dataIndex: 'sourceType' },
          { title: '来源ID', dataIndex: 'sourceId' },
          { title: '指标', dataIndex: 'metricsCreated' },
          { title: '维度', dataIndex: 'dimensionsCreated' },
          { title: '绑定', dataIndex: 'bindingsCreated' },
          { title: '触发', dataIndex: 'triggeredBy' },
          { title: '时间', dataIndex: 'createdAt' },
        ]}
      />
    </div>
  )
}