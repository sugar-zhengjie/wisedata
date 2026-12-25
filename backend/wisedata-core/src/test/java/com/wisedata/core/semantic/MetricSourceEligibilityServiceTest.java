package com.wisedata.core.semantic;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MetricSourceEligibilityServiceTest {

    @Mock
    private DatasetService datasetService;

    @InjectMocks
    private MetricSourceEligibilityService service;

    @Test
    void rejectsMissingDomain() {
        DsDataset ds = new DsDataset();
        ds.setId(1L);
        ds.setLayer("DWD");
        when(datasetService.getById(1L)).thenReturn(ds);
        assertThatThrownBy(() -> service.assertEligible(1L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("数据域");
    }

    @Test
    void acceptsDwdWithDomain() {
        DsDataset ds = new DsDataset();
        ds.setId(1L);
        ds.setLayer("DWD");
        ds.setDomainId(9L);
        when(datasetService.getById(1L)).thenReturn(ds);
        service.assertEligible(1L);
    }

    @Test
    void rejectsOdsWithoutAllowFlag() {
        DsDataset ds = new DsDataset();
        ds.setId(1L);
        ds.setLayer("ODS");
        ds.setDomainId(9L);
        when(datasetService.getById(1L)).thenReturn(ds);
        assertThatThrownBy(() -> service.assertEligible(1L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("ODS");
    }

    @Test
    void acceptsOdsWhenAllowFlag() {
        DsDataset ds = new DsDataset();
        ds.setId(1L);
        ds.setLayer("ODS");
        ds.setDomainId(9L);
        when(datasetService.getById(1L)).thenReturn(ds);
        service.assertEligible(1L, true);
    }
}