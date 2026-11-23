# 问数驱动建仓

1. Buddy/ `POST /api/warehouse/ask` → `WarehouseReuseService.plan`
2. `REUSE` 直接预览；`FULL/PARTIAL` 生成 ETL 草案 → 审改 → `submit` 审批 → `FULL` 运行
3. Harness `WarehouseAskBridge` 在对话管道中优先处理分析类问句