# 复杂医药问数清单（建议测试顺序）

下列问题面向**自然语言问数 / 分析 Agent**，难度由多表关联、时间逻辑、分层统计与安全疗效交叉递增。括号内为建议依赖的主要表/字段（需在语义层或业务术语中可解析）。

---

## A. 肿瘤 II 期多域 ODS（`oncology-trial-raw/`）

1. 按**治疗臂**和**国家**，统计随机入组受试者人数、平均年龄与平均 BMI；仅包含已随机（`rand_date` 非空）的受试者。
2. 在**治疗组**中，生物标志物基线**阳性**（`demographics.biomarker_status = Positive`）受试者占比，并按 **ECOG 0–1 vs ≥2** 分层展示。
3. 全试验中**严重不良事件**（`adverse_events_raw.serious_flag = Y`）的受试者发生率，按治疗臂比较；分母为各自臂随机人数。
4. 发生**≥3 级** AE 的受试者中，有多少人在 AE 期间发生过**剂量中断**（`exposure_raw.dose_interruption_flag = Y`，且给药日期落在 AE 起止日之间）？
5. 按 **MedDRA SOC**（`ae_soc`）汇总 AE 报告条数 Top 10，并分别给出治疗组与对照组计数。
6. 标记为 **AESI**（`aesI_flag = Y`）的事件中，治疗相关（`related_flag = Y`）比例是多少？按治疗臂分列。
7. 在**筛选访视**（`labs_raw.visit_name = Screening`）时，**ALT** 结果高于正常上限（`lab_value > lab_high`）的受试者比例，按治疗臂与性别交叉。
8. 每位受试者在**基线后**（`study_day > 0`）各访视的 **ctDNA_fraction**（`biomarker_raw`）相对筛选访视的变化百分比；问：**治疗组**中降幅 ≥30% 的受试者比例（需访视对齐）。
9. 目标病灶直径总和（`tumor_raw.sum_target_lesions_mm`，`lesion_group = TARGET`）：从**筛选**到**最佳疗效访视**（每位受试者 `sum_target_lesions_mm` 最小且 `study_day > 0`）的百分比变化；按治疗臂比较中位变化。
10. 研究者评估为 **PR 或 CR**（`investigator_response`）的受试者人数及客观缓解率（ORR），按治疗臂；ITT 人群为已随机且未在首次肿瘤评估前退出。
11. 访视**超出方案窗口**（`visits_raw.visit_window_deviation_days` 绝对值 > 3）的访视次数，按 `visit_name` 与 `site_id` 汇总；找出偏离最多的 3 个中心。
12. 合并用药中使用**糖皮质激素**（`conmeds_raw.cm_class` 含 Corticosteroids）的受试者，其 **≥3 级 AE** 发生率是否高于未用药者？（同一受试者级别比较，可先做描述性列联。）
13. 关联 `survival_raw`：按治疗臂比较 **OS 事件率**（`os_event_flag = 1`）与从随机到死亡/末次联系的中位随访时间（需与 `demographics` 的 `death_date` / `last_contact_date` 一致化规则）。
14. **因不良事件退出**（`demographics.withdrawal_reason = Adverse Event`）的受试者，其首次 **≥3 级** AE 到退出之间的中位天数。
15. 交叉分析：基线 **LDH** 高于队列中位数（`baseline_ldh`）的受试者，治疗组 vs 对照组的 **PFS 事件**（`survival_raw.pfs_event_flag`）发生率差异。

---

## B. IMbrave150 合成宽表（`imbrave150-hcc/imbrave150_simulated.csv`）

16. **Atezo+Bev** 与 **Sorafenib** 臂的 **12 个月 OS 率**（`os_time_months`、`os_event`；需按你们语义层约定 KM 或简化「随访 ≥12 月且未事件」比例）。
17. 按 **Child-Pugh A vs B** 分层，比较两臂的 **客观缓解率**（`objective_response = 1`）。
18. **AFP ≥400 ng/mL**（`afp_ge_400 = 1`）亚组中，两臂 **中位 PFS**（`pfs_time_months`、`pfs_event`）差异（描述性即可）。
19. 发生 **3–4 级不良事件**（`grade34_adverse_event = 1`）的患者中，因 AE **停药**（`treatment_discontinuation_ae = 1`）的比例，按臂比较。
20. **高血压 ≥3 级**（`grade34_hypertension = 1`）在 **Atezo+Bev** 臂的发生率，并按 **region** 分层。
21. **macrovascular invasion** 或 **extrahepatic spread** 阳性（`mvi_or_ehs = 1`）人群中，两臂 **最佳疗效为 CR/PR**（`best_overall_response`）的患者数。
22. 基线 **ECOG PS = 1** 且 **Albi grade = 2** 的患者，两臂的 **任意 AE** 与 **3–4 级 AE** 发生率对比。
23. 先前接受过 **局部治疗**（`prior_local_therapy = Yes`）vs 无，**Atezo+Bev** 臂的中位 **OS** 是否更长？（合成数据上的探索性问法，检验语义是否正确解析协变量。）
24. 按 **etiology**（HBV / HCV / Nonviral）分组，统计各组随机化人数及 **Atezo+Bev** 臂的 **客观缓解率**。
25. **随访不满 6 个月**（`followup_months < 6`）且已有 **PFS 事件** 的患者，在全体中的占比；按臂分列（考察删失与事件标志一致性）。

---

## C. 跨场景 / 管道压测（可选）

26. 先 ETL 将 `oncology-trial-raw` 多表建成**受试者-访视长表**，再问：「每个受试者第 3 周期内 ALT 最高值相对筛选期的倍数」按治疗臂分位数。
27. 同时挂载 IMbrave150 宽表与肿瘤 AE 表，问：「3–4 级 AE 发生率最高的治疗臂名称」——考察 Agent 是否在多数据集间**正确选型**（应分别回答，勿错误 join 两试验）。

---

## 验收提示

- **多表**：问题里写出 ``表_raw.列``（如 `adverse_events_raw.serious_flag = Y`），或「按治疗臂」等维度在另一张受试者表上时，探索问数会按 `patient_id` 等键 JOIN（复杂时间窗如 AE 起止日 × 给药日见专项规则）。
- **可回答性**：未建指标/未绑定表时，应返回澄清或「缺语义」而非编造 SQL。
- **一致性**：同一问题重复问，编译结果与主键计数应稳定（尤其 ORR、SAE 分母）。
- **溯源**：回答应能指向使用的字段（provenance / 指标定义），便于与 `test` 项目业务术语对照。