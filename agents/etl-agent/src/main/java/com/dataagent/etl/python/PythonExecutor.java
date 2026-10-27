package com.dataagent.etl.python;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

public interface PythonExecutor {

    /**
     * 执行 Python 代码并返回处理后的行数据。
     *
     * @param code       Python 脚本代码
     * @param inputRows  输入行数据
     * @param columns    列名列表
     * @return 处理后的行数据
     */
    List<Map<String, Object>> execute(String code, List<Map<String, Object>> inputRows, List<String> columns);
}
