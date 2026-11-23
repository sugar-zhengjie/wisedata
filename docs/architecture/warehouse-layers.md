# 数仓分层与物理命名

- 逻辑编码：`ds_dataset.code`（项目内唯一）
- 物理表：`{projectCode}_{layer}_{code}`，如 `default_ods_order`
- 层：`ODS` / `DWD` / `DWS` / `DIM` / `ADS`
- ETL 节点配置 `targetLayer` + `outputDatasetCode` 后，运行成功自动登记数据集与血缘