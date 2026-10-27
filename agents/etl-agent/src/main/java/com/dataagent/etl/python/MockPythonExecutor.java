package com.dataagent.etl.python;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "data-agent.python-executor.type", havingValue = "mock", matchIfMissing = true)
public class MockPythonExecutor implements PythonExecutor {

    /**
     * 模拟执行 Python 代码，直接返回输入行（MVP 占位实现）。
     *
     * @param code       Python 脚本代码
     * @param inputRows  输入行数据
     * @param columns    列名列表
     * @return 原样返回的输入行数据
     */
    @Override
    public List<Map<String, Object>> execute(String code, List<Map<String, Object>> inputRows, List<String> columns) {
        return inputRows;
    }
}
