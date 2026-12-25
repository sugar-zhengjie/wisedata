# 医药复杂 ODS 演示包（问数 / ETL 测试）

本目录包含**合成、非真实患者**的肿瘤临床试验类 ODS CSV，以及配套「复杂问数」清单，便于在 WiseData 中上传数据卷、建数据集、配置语义层后做端到端验证。

## 目录结构

| 子目录 | 说明 | 规模（约） |
|--------|------|------------|
| `oncology-trial-raw/` | 随机 II 期肿瘤试验多域原始表（人口学、访视、给药、实验室、生物标志物、肿瘤评估、AE、合并用药、生存） | ~220 受试者；`labs_raw` / `biomarker_raw` 行数多、关联复杂 |
| `imbrave150-hcc/` | IMbrave150 教学用合成受试者级宽表 + 中心元数据 | ~500 行宽表，含 OS/PFS、分层基线、疗效与 AE 标志 |

详细问法见 **[QUESTIONS.md](./QUESTIONS.md)**。

### 数据来源与许可

**oncology-trial-raw/** — 上游 [synthetic-oncology-clinical-trial-framework](https://github.com/mpetalcorin/synthetic-oncology-clinical-trial-framework)（合成 II 期试验 CSV）；许可以该仓库 **LICENSE** 为准。本包取用：`demographics_raw`、`visits_raw`、`exposure_raw`、`labs_raw`、`biomarker_raw`、`tumor_raw`、`adverse_events_raw`、`conmeds_raw`、`survival_raw`。

**imbrave150-hcc/** — 上游 [IMBrave150-mock](https://github.com/htlin222/IMBrave150-mock)（合成 IMbrave150 教学宽表 + `hospitals_meta`）；许可以该仓库 **LICENSE** 为准。

对外分发请保留上游许可并注明「合成数据」。

## 建议上传顺序（系统内）

1. **选定测试项目**（如 `test`），确认已同步业务术语并完成向量重索引（若要做自然语言问数）。
2. **数据目录 / 数据卷**：为每个 CSV 建卷或按业务域建多个卷（例如 `ods_clinical_ae`、`ods_clinical_lb`）。
3. **导入**：UTF-8 CSV，首行为列名；日期字段为 `YYYY-MM-DD` 或 ISO 日期时间（按你们导入器约定）。
4. **主键 / 关联键**（建模时参考）：
   - 肿瘤 II 期包：`patient_id` 贯穿各 `*_raw.csv`；`visit_name` + `visit_date` / `study_day` 用于访视对齐。
   - IMbrave150：`patient_id`；中心分析可用 `hospitals_meta.csv`（与多中心分包数据配合时再用）。
5. **语义层**：ODS 仅自动发现**维度**候选。**数仓开发 → AI 清洗到 DWD** 可一键 Ensured `clinical` 数据域并为全部 ODS 创建 `{code}_dwd` 逻辑壳（发布指标时自动继承 `domainId`）。再用 **指标维护** 发布业务度量，用 `QUESTIONS.md` 做问数回归。

## 复杂度说明（为何适合压测）

- **多表 join**：人口学 × 访视 × 实验室 × 肿瘤评估 × 暴露 × AE。
- **时间窗**：`visit_window_deviation_days`、AE 起止日与给药中断、`pfs_event_flag` / `os_event_flag`。
- **分层与亚组**：治疗臂、ECOG、生物标志物、`child_pugh_class`、`afp_ge_400`、`region` 等。
- **安全 + 疗效联合**：AESI、`grade34_adverse_event`、`objective_response`、最佳疗效等。

## 注意

- 数据仅用于**产品演示、算法与管道测试**，不得用于临床或监管申报结论。
- 不要将本包当作真实试验揭盲数据；对外演示请说明为合成数据。