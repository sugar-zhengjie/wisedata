import { Alert, Button, Form, Input, Modal, Popconfirm, Select, Space, Switch, Table, Tag, message } from 'antd'
import { useEffect, useState } from 'react'
import { modelApi } from '../api'
import { getProjectCode } from '../api/client'
import type { AiModelConfig, ModelConfigRequest } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useListBatchDelete } from '../hooks/useListBatchDelete'

export default function ModelsPage() {
  const [list, setList] = useState<AiModelConfig[]>([])
  const [loading, setLoading] = useState(false)
  const [configured, setConfigured] = useState(true)
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm<ModelConfigRequest & { extraParamsText?: string }>()
  const { withLoading, isLoading } = useAsyncAction()

  const load = async () => {
    setLoading(true)
    try {
      const [models, status] = await Promise.all([modelApi.list(), modelApi.projectStatus()])
      setList(models)
      setConfigured(status.configured)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<AiModelConfig>({
    onDeleteOne: (id) => modelApi.delete(id),
    onAfter: load,
    resetDeps: [list.length],
  })

  const openEdit = (record?: AiModelConfig) => {
    form.resetFields()
    if (record) {
      form.setFieldsValue({
        id: record.id,
        name: record.name,
        modelType: record.modelType,
        provider: record.provider,
        baseUrl: record.baseUrl,
        modelName: record.modelName,
        isDefault: record.isDefault,
        enabled: record.enabled,
        apiKey: record.apiKey || '',
        extraParamsText: record.extraParams || '',
      })
    } else {
      form.resetFields()
      form.setFieldsValue({
        modelType: 'CHAT',
        provider: 'dashscope',
        enabled: true,
        isDefault: false,
      })
    }
    setOpen(true)
  }

  const onSave = () => withLoading('modal-save', async () => {
    const values = await form.validateFields()
    const payload: ModelConfigRequest = {
      id: values.id,
      name: values.name,
      modelType: values.modelType,
      provider: values.provider,
      baseUrl: values.baseUrl,
      apiKey: values.apiKey,
      modelName: values.modelName,
      isDefault: values.isDefault,
      enabled: values.enabled,
    }
    if (values.extraParamsText) {
      try {
        payload.extraParams = JSON.parse(values.extraParamsText)
      } catch {
        message.error('extraParams 必须是合法 JSON')
        throw new Error('invalid extraParams')
      }
    }
    await modelApi.save(payload)
    setOpen(false)
    await load()
  }, { successMessage: '保存成功' })

  const onDelete = (id: number) => withLoading(`delete-${id}`, async () => {
    await modelApi.delete(id)
    await load()
  }, { successMessage: '删除成功' })

  const onTest = (id: number) => withLoading(`test-${id}`, async () => {
    const result = await modelApi.test(id)
    message.success(result.message || '调用成功')
  })

  const onBootstrap = () => withLoading('bootstrap', async () => {
    const r = await modelApi.bootstrapFromDefault()
    message.success(`已从默认项目复制 ${r.copied} 条配置`)
    await load()
  }, { successMessage: '引导完成' })

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>模型配置</h2>
        <Button type="primary" onClick={() => openEdit()}>新建</Button>
        {getProjectCode() !== 'default' && (
          <Button onClick={onBootstrap} loading={isLoading('bootstrap')} disabled={configured}>
            从默认项目复制基础配置
          </Button>
        )}
        {batchDeleteToolbar}
      </Space>
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        message={`当前项目：${getProjectCode()}（与顶栏项目一致）`}
        description="CHAT / EMBEDDING / RERANK 按项目隔离；未配置时会回退到默认项目（id=1）的可用模型。新建项目会自动复制默认项目的模型。"
      />
      {!configured && getProjectCode() !== 'default' && (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          message="当前项目尚无模型配置"
          description="可点击「从默认项目复制基础配置」，或手动新建三条默认类型模型。"
        />
      )}

      <Table
        rowKey="id"
        loading={loading}
        dataSource={list}
        scroll={{ x: 1100 }}
        rowSelection={rowSelection}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '名称', dataIndex: 'name' },
          { title: '类型', dataIndex: 'modelType', render: (v) => <Tag>{v}</Tag> },
          { title: '提供商', dataIndex: 'provider' },
          { title: '模型', dataIndex: 'modelName' },
          { title: 'Base URL', dataIndex: 'baseUrl', ellipsis: true },
          { title: '默认', dataIndex: 'isDefault', render: (v) => (v ? '是' : '否') },
          { title: '启用', dataIndex: 'enabled', render: (v) => (v ? <Tag color="green">是</Tag> : <Tag>否</Tag>) },
          {
            title: '操作',
            width: 210,
            render: (_, record) => (
              <Space>
                <Button size="small" onClick={() => openEdit(record)}>编辑</Button>
                <Button
                  size="small"
                  loading={isLoading(`test-${record.id}`)}
                  onClick={() => record.id && onTest(record.id)}
                >
                  测试
                </Button>
                <Popconfirm title="确认删除?" onConfirm={() => record.id && onDelete(record.id)}>
                  <Button size="small" danger loading={isLoading(`delete-${record.id}`)}>删除</Button>
                </Popconfirm>
              </Space>
            ),
          },
        ]}
      />

      <Modal
        title="模型配置"
        open={open}
        onOk={onSave}
        confirmLoading={isLoading('modal-save')}
        onCancel={() => !isLoading('modal-save') && setOpen(false)}
        maskClosable={!isLoading('modal-save')}
        width={640}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="id" hidden><Input /></Form.Item>
          <Form.Item name="name" label="配置名称" rules={[{ required: true }]}><Input /></Form.Item>
          <Space style={{ width: '100%' }} align="start">
            <Form.Item name="modelType" label="类型" rules={[{ required: true }]} style={{ flex: 1 }}>
              <Select options={['CHAT', 'EMBEDDING', 'RERANK'].map((v) => ({ value: v, label: v }))} />
            </Form.Item>
            <Form.Item name="provider" label="提供商" rules={[{ required: true }]} style={{ flex: 1 }}><Input /></Form.Item>
          </Space>
          <Form.Item name="modelName" label="模型名称" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="baseUrl" label="Base URL"><Input /></Form.Item>
          <Form.Item name="apiKey" label="API Key" extra="回显当前密钥，清空后保存则不修改"><Input /></Form.Item>
          <Form.Item name="extraParamsText" label="扩展参数 (JSON)"><Input.TextArea rows={3} placeholder='{"temperature":0.7}' /></Form.Item>
          <Space>
            <Form.Item name="isDefault" label="默认" valuePropName="checked"><Switch /></Form.Item>
            <Form.Item name="enabled" label="启用" valuePropName="checked"><Switch /></Form.Item>
          </Space>
        </Form>
      </Modal>
    </div>
  )
}
