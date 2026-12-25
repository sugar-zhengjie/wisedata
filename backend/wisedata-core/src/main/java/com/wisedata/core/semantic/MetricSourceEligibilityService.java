package com.wisedata.core.semantic;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MetricSourceEligibilityService {

    private static final Set<String> DEFAULT_LAYERS = Set.of("DWD", "DWS", "ADS", "DIM");

    private final DatasetService datasetService;

    public void assertEligible(Long datasetId) {
        assertEligible(datasetId, false);
    }

    /**
     * @param allowOds 为 true 时允许 ODS（仅用于问数 {@code ASK_AUTO} 草稿绑定；正式发布仍须 DWD+）
     */
    public void assertEligible(Long datasetId, boolean allowOds) {
        if (datasetId == null) {
            throw new BizException("指标须绑定数仓数据集");
        }
        DsDataset ds = datasetService.getById(datasetId);
        if (ds == null) {
            throw new BizException("数据集不存在");
        }
        if (ds.getDomainId() == null) {
            throw new BizException("数据集未挂载数据域，无法作为指标源表。请在「数据集」编辑页选择数据域。");
        }
        String layer = ds.getLayer() == null ? "" : ds.getLayer().toUpperCase(Locale.ROOT);
        if (DEFAULT_LAYERS.contains(layer)) {
            return;
        }
        if (allowOds && "ODS".equals(layer)) {
            return;
        }
        throw new BizException("指标源表须为 DWD/DWS/ADS/DIM 层（当前为 " + layer + "）");
    }
}