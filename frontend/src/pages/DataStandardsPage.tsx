import { Button, Form, Input, InputNumber, Table, Tabs, message } from 'antd'
import { useState } from 'react'
import { standardsApi } from '../api'
import type { StdCodeSet, StdField, StdUnit } from '../api/types'
import ListKeywordSearch from '../components/ListKeywordSearch'
import { useDebouncedValue } from '../hooks/useDebouncedValue'
import { usePagedList } from '../hooks/usePagedList'

export default function DataStandardsPage() {
  const [tab, setTab] = useState('units')
  const [keyword, setKeyword] = useState('')
  const debouncedKeyword = useDebouncedValue(keyword)

  const unitsList = usePagedList(
    (page, size) => standardsApi.pageUnits({ page, size, keyword: debouncedKeyword || undefined }),
    [debouncedKeyword],
    { enabled: tab === 'units' },
  )
  const fieldsList = usePagedList(
    (page, size) => standardsApi.pageFields({ page, size, keyword: debouncedKeyword || undefined }),
    [debouncedKeyword],
    { enabled: tab === 'fields' },
  )
  const codeSetsList = usePagedList(
    (page, size) => standardsApi.pageCodeSets({ page, size, keyword: debouncedKeyword || undefined }),
    [debouncedKeyword],
    { enabled: tab === 'codes' },
  )

  const searchBar = (
    <div style={{ marginBottom: 12 }}>
      <ListKeywordSearch value={keyword} onChange={setKeyword} placeholder="搜索 code、名称…" />
    </div>
  )

  return (
    <Tabs
      activeKey={tab}
      onChange={(key) => {
        setTab(key)
        setKeyword('')
      }}
      items={[
        {
          key: 'units',
          label: '度量单位',
          children: (
            <>
              <Form
                layout="inline"
                onFinish={(v: StdUnit) =>
                  standardsApi.saveUnit(v).then(() => {
                    message.success('已保存')
                    unitsList.reload()
                  })
                }
              >
                <Form.Item name="code" rules={[{ required: true }]}>
                  <Input placeholder="code" />
                </Form.Item>
                <Form.Item name="name" rules={[{ required: true }]}>
                  <Input placeholder="名称" />
                </Form.Item>
                <Form.Item name="symbol">
                  <Input placeholder="符号" />
                </Form.Item>
                <Form.Item name="scaleFactor" initialValue={1}>
                  <InputNumber placeholder="换算系数" />
                </Form.Item>
                <Button htmlType="submit" type="primary">
                  添加
                </Button>
              </Form>
              {searchBar}
              <Table
                rowKey="id"
                style={{ marginTop: 12 }}
                loading={unitsList.loading}
                dataSource={unitsList.records}
                pagination={unitsList.pagination}
                columns={[
                  { title: 'Code', dataIndex: 'code' },
                  { title: '名称', dataIndex: 'name' },
                  { title: '符号', dataIndex: 'symbol' },
                  { title: '系数', dataIndex: 'scaleFactor' },
                ]}
              />
            </>
          ),
        },
        {
          key: 'fields',
          label: '字段标准',
          children: (
            <>
              <Form
                layout="inline"
                onFinish={(v: StdField) =>
                  standardsApi.saveField(v).then(() => {
                    message.success('已保存')
                    fieldsList.reload()
                  })
                }
              >
                <Form.Item name="code" rules={[{ required: true }]}>
                  <Input placeholder="code" />
                </Form.Item>
                <Form.Item name="name" rules={[{ required: true }]}>
                  <Input placeholder="名称" />
                </Form.Item>
                <Form.Item name="dataType">
                  <Input placeholder="类型" />
                </Form.Item>
                <Form.Item name="piiLevel">
                  <Input placeholder="PII" />
                </Form.Item>
                <Button htmlType="submit" type="primary">
                  添加
                </Button>
              </Form>
              {searchBar}
              <Table
                rowKey="id"
                style={{ marginTop: 12 }}
                loading={fieldsList.loading}
                dataSource={fieldsList.records}
                pagination={fieldsList.pagination}
                columns={[
                  { title: 'Code', dataIndex: 'code' },
                  { title: '名称', dataIndex: 'name' },
                  { title: '类型', dataIndex: 'dataType' },
                  { title: 'PII', dataIndex: 'piiLevel' },
                ]}
              />
            </>
          ),
        },
        {
          key: 'codes',
          label: '标准代码集',
          children: (
            <>
              <Form
                layout="inline"
                onFinish={(v: StdCodeSet) =>
                  standardsApi.saveCodeSet(v).then(() => {
                    message.success('已保存')
                    codeSetsList.reload()
                  })
                }
              >
                <Form.Item name="code" rules={[{ required: true }]}>
                  <Input placeholder="code" />
                </Form.Item>
                <Form.Item name="name" rules={[{ required: true }]}>
                  <Input placeholder="名称" />
                </Form.Item>
                <Button htmlType="submit" type="primary">
                  添加
                </Button>
              </Form>
              {searchBar}
              <Table
                rowKey="id"
                style={{ marginTop: 12 }}
                loading={codeSetsList.loading}
                dataSource={codeSetsList.records}
                pagination={codeSetsList.pagination}
                columns={[
                  { title: 'Code', dataIndex: 'code' },
                  { title: '名称', dataIndex: 'name' },
                ]}
              />
            </>
          ),
        },
      ]}
    />
  )
}