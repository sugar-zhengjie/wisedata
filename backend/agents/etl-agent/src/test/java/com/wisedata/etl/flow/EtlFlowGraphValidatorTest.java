package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.core.mapper.EtlFlowEdgeMapper;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.core.mapper.EtlFlowNodeMapper;
import com.wisedata.core.config.EtlProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EtlFlowGraphValidatorTest {

    @Mock
    private EtlFlowMapper flowMapper;
    @Mock
    private EtlFlowNodeMapper nodeMapper;
    @Mock
    private EtlFlowEdgeMapper edgeMapper;
    @Mock
    private DatasetService datasetService;
    @Mock
    private EtlProperties etlProperties;
    @Mock
    private EtlFlowSchemaLineageValidator schemaLineageValidator;
    @Mock
    private EtlFlowJoinColumnRefSanitizer joinColumnRefSanitizer;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private EtlFlowGraphValidator validator;

    @BeforeEach
    void setProject() {
        validator = new EtlFlowGraphValidator(flowMapper, nodeMapper, edgeMapper, datasetService, objectMapper,
                etlProperties, schemaLineageValidator, joinColumnRefSanitizer);
        ProjectContextHolder.set(new ProjectContext(1L, "demo"));
    }

    @AfterEach
    void clearProject() {
        ProjectContextHolder.clear();
    }

    @Test
    void rejectsWhenNoOutputNode() {
        when(flowMapper.selectById(1L)).thenReturn(flow(1L));
        when(nodeMapper.selectList(any())).thenReturn(List.of(
                node("in", EtlNodeType.INPUT, "[1]", null, null),
                node("c", EtlNodeType.FILTER_ROWS, "[]", null, null)));
        when(edgeMapper.selectList(any())).thenReturn(List.of(edge("in", "c")));
        DsDataset ds = new DsDataset();
        ds.setId(1L);
        ds.setProjectId(1L);
        lenient().when(datasetService.getById(1L)).thenReturn(ds);

        assertThrows(BizException.class, () -> validator.validateForApproval(1L));
    }

    private static EtlFlow flow(Long id) {
        EtlFlow f = new EtlFlow();
        f.setId(id);
        f.setProjectId(1L);
        return f;
    }

    private EtlFlowNode node(String key, EtlNodeType type, String refs, String layer, String code) {
        EtlFlowNode n = new EtlFlowNode();
        n.setNodeKey(key);
        n.setNodeName(key);
        n.setNodeType(type.name());
        n.setInputDatasetRefs(refs);
        n.setTargetLayer(layer);
        n.setOutputDatasetCode(code);
        return n;
    }

    private static EtlFlowEdge edge(String from, String to) {
        EtlFlowEdge e = new EtlFlowEdge();
        e.setFromNodeKey(from);
        e.setToNodeKey(to);
        return e;
    }
}