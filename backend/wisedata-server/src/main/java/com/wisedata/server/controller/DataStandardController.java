package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.entity.StdCodeSet;
import com.wisedata.core.entity.StdCodeValue;
import com.wisedata.core.entity.StdField;
import com.wisedata.core.entity.StdUnit;
import com.wisedata.core.standard.DataStandardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/standards")
@RequiredArgsConstructor
public class DataStandardController {

    private final DataStandardService dataStandardService;

    @GetMapping("/units")
    public R<PageResult<StdUnit>> units(@RequestParam(defaultValue = "1") Long page,
                                        @RequestParam(defaultValue = "20") Long size,
                                        @RequestParam(required = false) String keyword) {
        return R.ok(dataStandardService.pageUnits(PageQuery.of(page, size), keyword));
    }

    @PostMapping("/units")
    public R<StdUnit> saveUnit(@RequestBody StdUnit row) {
        return R.ok(dataStandardService.saveUnit(row));
    }

    @GetMapping("/code-sets")
    public R<PageResult<StdCodeSet>> codeSets(@RequestParam(defaultValue = "1") Long page,
                                              @RequestParam(defaultValue = "20") Long size,
                                              @RequestParam(required = false) String keyword) {
        return R.ok(dataStandardService.pageCodeSets(PageQuery.of(page, size), keyword));
    }

    @PostMapping("/code-sets")
    public R<StdCodeSet> saveCodeSet(@RequestBody StdCodeSet row) {
        return R.ok(dataStandardService.saveCodeSet(row));
    }

    @GetMapping("/code-sets/{setId}/values")
    public R<PageResult<StdCodeValue>> codeValues(@PathVariable Long setId,
                                                  @RequestParam(defaultValue = "1") Long page,
                                                  @RequestParam(defaultValue = "20") Long size) {
        return R.ok(dataStandardService.pageCodeValues(setId, PageQuery.of(page, size)));
    }

    @PostMapping("/code-values")
    public R<StdCodeValue> saveCodeValue(@RequestBody StdCodeValue row) {
        return R.ok(dataStandardService.saveCodeValue(row));
    }

    @DeleteMapping("/code-values/{id}")
    public R<Void> deleteCodeValue(@PathVariable Long id) {
        dataStandardService.deleteCodeValue(id);
        return R.ok();
    }

    @GetMapping("/fields")
    public R<PageResult<StdField>> fields(@RequestParam(defaultValue = "1") Long page,
                                          @RequestParam(defaultValue = "20") Long size,
                                          @RequestParam(required = false) String keyword) {
        return R.ok(dataStandardService.pageFields(PageQuery.of(page, size), keyword));
    }

    @PostMapping("/fields")
    public R<StdField> saveField(@RequestBody StdField row) {
        return R.ok(dataStandardService.saveField(row));
    }

    @DeleteMapping("/fields/{id}")
    public R<Void> deleteField(@PathVariable Long id) {
        dataStandardService.deleteField(id);
        return R.ok();
    }
}