package com.wisedata.etl.planning;

/**
 * ETL 构图 LLM 必须输出的 nodeConfigJson 约定（与前端表单、{@link com.wisedata.etl.flow.EtlNodePromptComposer} 一致）。
 */
public final class EtlNodeStructuredConfigPrompt {

    private EtlNodeStructuredConfigPrompt() {
    }

    public static String block() {
        return """
                每个加工节点必须同时提供 nodeConfigJson（对象，非字符串）与 prompt：
                - 运行期仅按 nodeConfigJson 本地直算，不调用 LLM；AI 构图的职责是把规则写进表单字段。
                - 列名、筛选、去重、填充、替换、关联键、派生列表达式等必须写在 nodeConfigJson；prompt 仅做人读说明（审计/口径），不得承载唯一可执行规则。
                - nodeConfigJson 须含 executionMode: STRUCTURED（推荐，运行期忽略 prompt）或 MERGED（结构化 + 补充说明，冲突以结构化为准）。禁止 PROMPT。
                - 禁止把「仅保留列 xxx」只写在 prompt 里而不填 SELECT_COLUMNS 的 columns。
                - TRIM/大小写/空白折叠等清洗须写进 FILL_NULL / REPLACE_VALUES 规则或多节点拆分，勿指望运行期 LLM。

                nodeConfigJson 按 nodeType 示例：
                SELECT_COLUMNS: {"executionMode":"STRUCTURED","mode":"keep","columns":["col1","col2"]}
                FILTER_ROWS: {"executionMode":"STRUCTURED","match":"ALL","conditions":[{"column":"c","operator":">","value":"3"}]}
                DEDUPLICATE: {"executionMode":"STRUCTURED","columns":["id"],"keep":"FIRST"}
                GROUP_AGGREGATE: {"executionMode":"STRUCTURED","groupBy":["a","b"],"aggregates":[{"column":"*","fn":"count","alias":"cnt"}]}
                JOIN: {"executionMode":"STRUCTURED","joinType":"LEFT","leftInputKey":"...","rightInputKey":"...","leftKeyColumn":"...","rightKeyColumn":"..."}
                  - JOIN 配置里 leftKeyColumn/rightKeyColumn 写各上游表内的物理列名（右表不加 r_）。
                  - JOIN 之后所有下游节点（筛选、填充、选列、排序、聚合、表达式等）引用右表字段时必须带前缀 r_，例如右表 grade3_ae_flag → 下游写 r_grade3_ae_flag；左表列名不变。
                  - 任一加工节点的 nodeConfigJson 中出现的列名，必须与「直接上游节点产出列」名称完全一致（含 r_）；禁止下游仍用右表裸列名。
                  - SELECT_COLUMNS 的 columns 数组也只能填上游实际列名（宽表出仓时右表字段写 r_ 前缀名）。
                FILL_NULL: {"executionMode":"STRUCTURED","rules":[{"column":"c","value":"0","fillBlank":true}]}
                REPLACE_VALUES: {"executionMode":"STRUCTURED","rules":[{"column":"c","from":"x","to":"y"}]}
                ADD_COLUMN: {"executionMode":"STRUCTURED","columnName":"full_name","expression":"{first}_{last}"}
                MERGE_COLUMNS: {"executionMode":"STRUCTURED","newColumn":"label","sourceColumns":["a","b"],"separator":"-"}
                SORT_ROWS: {"executionMode":"STRUCTURED","orders":[{"column":"c","direction":"DESC"}]}
                ROW_TO_COLUMN / COLUMN_TO_ROW / MATRIX_TRANSPOSE：与前端表单字段同名（rowKeys、pivotColumn、idColumns 等）。

                运算符 filter：=, !=, >, >=, <, <=, contains, is_null, is_not_null。
                聚合 fn：sum, count, avg, min, max；计数可用 column "*"。
                """;
    }
}