package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.server.bi.BiChartCard;
import com.wisedata.server.bi.BiChartService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bi")
@RequiredArgsConstructor
public class BiChartController {

    private final BiChartService biChartService;

    @GetMapping("/charts")
    public R<List<BiChartCard>> charts() {
        return R.ok(biChartService.listRecent());
    }
}
