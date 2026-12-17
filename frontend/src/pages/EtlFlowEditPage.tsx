import { Button, Card, Form, Input, Select, Space, Table, message } from 'antd'
import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { datasetApi, etlApi } from '../api'
import type {
  DsDataset,
  EtlNodeTemplate,
  FlowEdgeRequest,
  FlowNodeRequest,
  FlowSaveRequest,
} from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { etlNodeMeta, etlNodeSelectOptions } from '../components/etl/etlNodeMeta'
import type { EtlNodeTypeCode } from '../components/etl/etlNodeMeta'

export default function EtlFlowEditPage() {
  const { id } = useParams()
  const isNew = id === 'new'
  const navigate = useNavigate()
  const [form] = Form.useForm<FlowSaveRequest>()
  const [nodes, setNodes] = useState<FlowNodeRequest[]>([])
  const [edges, setEdges] = useState<FlowEdgeRequest[]>([])
  const [templates, setTemplates] = useState<EtlNodeTemplate[]>([])
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [pageLoading, setPageLoading] = useState(false)
  const { withLoading, isLoading } = useAsyncAction()

  useEffect(() => {
    Promise.all([etlApi.listTemplates(), datasetApi.listWarehouse()]).then(([t, d]) => {
      setTemplates(t)
      setDatasets(d)
    })
    if (!isNew && id) {
      setPageLoading(true)
      etlApi.getFlow(Number(id)).then((flow) => {
        form.setFieldsValue({
          id: flow.id,
          name: flow.name,
          description: flow.description,
          outputDatasetId: flow.outputDatasetId,
        })
        setNodes(flow.nodes.map((n) => ({
          id: n.id,
          nodeKey: n.nodeKey,
          nodeName: n.nodeName,
          nodeType: n.nodeType,
          positionX: n.positionX,
          positionY: n.positionY,
          inputDatasetRefs: n.inputDatasetRefs,
          prompt: n.prompt,
          templateId: n.templateId,
          targetLayer: n.targetLayer,
          outputDatasetCode: n.outputDatasetCode,
        })))
        setEdges(flow.edges.map((e) => ({ fromNodeKey: e.fromNodeKey, toNodeKey: e.toNodeKey })))
      }).finally(() => setPageLoading(false))
    }
  }, [id, isNew, form])

  const addNode = () => {
    const key = `node_${nodes.length + 1}`
    setNodes([
      ...nodes,
      {
        nodeKey: key,
        nodeName: etlNodeMeta('FILTER_ROWS').defaultNodeName,
        nodeType: 'FILTER_ROWS',
        positionX: 100,
        positionY: 100 * (nodes.length + 1),
      },
    ])
  }

  const addEdge = () => {
    setEdges([...edges, { fromNodeKey: '', toNodeKey: '' }])
  }

  const onSave = () => withLoading('save', async () => {
    const base = await form.validateFields()
    const payload: FlowSaveRequest = { ...base, nodes, edges }
    const saved = await etlApi.saveFlow(payload)
    message.success('保存成功')
    navigate(`/etl/flows/${saved.id}`, { replace: true })
  })

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>{`表格编辑 · 流程 #${id}`}</h2>
        <Button type="primary" loading={isLoading('save')} disabled={pageLoading} onClick={onSave}>保存</Button>
        {!isNew && id ? (
          <Link to={`/etl/flows/${id}`}><Button type="primary">画布视图</Button></Link>
        ) : null}
        <Button onClick={() => navigate('/etl/flows')} disabled={isLoading('save')}>返回</Button>
      </Space>

      <Card title="基本信息" loading={pageLoading} style={{ marginBottom: 16 }}>
        <Form form={form} layout="vertical">
          <Form.Item name="id" hidden><Input /></Form.Item>
          <Space style={{ width: '100%' }} align="start">
            <Form.Item name="name" label="流程名称" rules={[{ required: true }]} style={{ flex: 1 }}><Input /></Form.Item>
            <Form.Item name="outputDatasetId" label="输出数据集" style={{ flex: 1 }}>
              <Select allowClear showSearch optionFilterProp="label"
                options={datasets.map((d) => ({ value: d.id, label: `${d.name} (${d.code})` }))} />
            </Form.Item>
          </Space>
          <Form.Item name="description" label="描述"><Input.TextArea rows={2} /></Form.Item>
        </Form>
      </Card>

      <Card title="节点" extra={<Button onClick={addNode} disabled={pageLoading || isLoading('save')}>添加节点</Button>} style={{ marginBottom: 16 }}>
        <Table
          size="small"
          pagination={false}
          loading={pageLoading}
          dataSource={nodes.map((n, i) => ({ ...n, _idx: i }))}
          rowKey="_idx"
          scroll={{ x: 1100 }}
          columns={[
            { title: 'Key', width: 120, render: (_, __, i) => <Input value={nodes[i].nodeKey} onChange={(e) => { const n = [...nodes]; n[i] = { ...n[i], nodeKey: e.target.value }; setNodes(n) }} /> },
            { title: '名称', width: 120, render: (_, __, i) => <Input value={nodes[i].nodeName} onChange={(e) => { const n = [...nodes]; n[i] = { ...n[i], nodeName: e.target.value }; setNodes(n) }} /> },
            { title: '节点类型', width: 140, render: (_, __, i) => (
              <Select style={{ width: '100%' }} value={nodes[i].nodeType} onChange={(v: EtlNodeTypeCode) => { const n = [...nodes]; n[i] = { ...n[i], nodeType: v }; setNodes(n) }}
                options={etlNodeSelectOptions()} />
            )},
            { title: '输出层', width: 90, render: (_, __, i) => (
              <Select allowClear style={{ width: '100%' }} value={nodes[i].targetLayer}
                onChange={(v) => { const n = [...nodes]; n[i] = { ...n[i], targetLayer: v }; setNodes(n) }}
                options={['ODS', 'DWD', 'DWS', 'DIM', 'ADS'].map((v) => ({ value: v, label: v }))} />
            )},
            { title: '输出code', width: 110, render: (_, __, i) => <Input value={nodes[i].outputDatasetCode} onChange={(e) => { const n = [...nodes]; n[i] = { ...n[i], outputDatasetCode: e.target.value }; setNodes(n) }} /> },
            { title: '输入数据集', width: 140, render: (_, __, i) => <Input placeholder="[1,2]" value={nodes[i].inputDatasetRefs} onChange={(e) => { const n = [...nodes]; n[i] = { ...n[i], inputDatasetRefs: e.target.value }; setNodes(n) }} /> },
            { title: '模板', width: 160, render: (_, __, i) => (
              <Select allowClear style={{ width: '100%' }} value={nodes[i].templateId}
                onChange={(v) => { const n = [...nodes]; n[i] = { ...n[i], templateId: v }; setNodes(n) }}
                options={templates.map((t) => ({ value: t.id, label: t.name }))} />
            )},
            { title: 'Prompt', render: (_, __, i) => <Input.TextArea rows={1} value={nodes[i].prompt} onChange={(e) => { const n = [...nodes]; n[i] = { ...n[i], prompt: e.target.value }; setNodes(n) }} /> },
            { title: '操作', width: 80, render: (_, __, i) => <Button size="small" danger onClick={() => setNodes(nodes.filter((_, j) => j !== i))}>删</Button> },
          ]}
        />
      </Card>

      <Card title="边 (上游 → 下游)" extra={<Button onClick={addEdge} disabled={pageLoading || isLoading('save')}>添加边</Button>}>
        <Table
          size="small"
          pagination={false}
          loading={pageLoading}
          dataSource={edges.map((e, i) => ({ ...e, _idx: i }))}
          rowKey="_idx"
          columns={[
            { title: 'From', render: (_, __, i) => (
              <Select style={{ width: '100%' }} value={edges[i].fromNodeKey || undefined}
                onChange={(v) => { const n = [...edges]; n[i] = { ...n[i], fromNodeKey: v }; setEdges(n) }}
                options={nodes.map((n) => ({ value: n.nodeKey, label: n.nodeKey }))} />
            )},
            { title: 'To', render: (_, __, i) => (
              <Select style={{ width: '100%' }} value={edges[i].toNodeKey || undefined}
                onChange={(v) => { const n = [...edges]; n[i] = { ...n[i], toNodeKey: v }; setEdges(n) }}
                options={nodes.map((n) => ({ value: n.nodeKey, label: n.nodeKey }))} />
            )},
            { title: '操作', width: 80, render: (_, __, i) => <Button size="small" danger onClick={() => setEdges(edges.filter((_, j) => j !== i))}>删</Button> },
          ]}
        />
      </Card>
    </div>
  )
}
