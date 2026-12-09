package com.admin.server.platform.iam.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.iam.interfaces.vo.DictDataCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.DictDataRespVO;
import com.admin.server.platform.iam.interfaces.vo.DictDataUpdateReqVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.DictDataDO;
import com.admin.server.platform.iam.application.dict.DictDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Tag(name = "字典数据")
@Validated
@RestController
@RequestMapping("/system/dict-data")
@RequiredArgsConstructor
public class DictDataController {

    private final DictDataService dictDataService;

    @PostMapping("/refresh-cache")
    @Log(title = "字典数据", businessType = Log.BusinessType.OTHER)
    @Operation(summary = "刷新字典 Redis 全量缓存")
    @RequirePermission("system:dict:list")
    public CommonResult<Boolean> refreshCache() {
        dictDataService.refreshCache();
        return CommonResult.success(true);
    }

    @GetMapping("/page")
    @Operation(summary = "字典数据分页")
    @RequirePermission(value = "system:dict:list", type = RequirePermission.Type.READ)
    public CommonResult<PageResult<DictDataRespVO>> page(
            @RequestParam(defaultValue = "1") Integer pageNo,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) String dictType,
            @RequestParam(required = false) String dictLabel,
            @RequestParam(required = false) Integer status) {
        PageResult<DictDataDO> page = dictDataService.page(pageNo, pageSize, dictType, dictLabel, status);
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, DictDataRespVO.class));
    }

    @GetMapping("/type/{dictType}")
    @Operation(summary = "按类型查询启用字典数据")
    public CommonResult<List<DictDataRespVO>> listByType(@PathVariable String dictType) {
        List<DictDataDO> list = dictDataService.listByDictType(dictType);
        return CommonResult.success(BeanMappingUtils.copyListProperties(list, DictDataRespVO.class));
    }

    @GetMapping("/batch")
    @Operation(summary = "批量按类型查询启用字典数据")
    public CommonResult<Map<String, List<DictDataRespVO>>> batchByTypes(@RequestParam String types) {
        List<String> typeList = Arrays.stream(types.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        Map<String, List<DictDataDO>> map = dictDataService.batchByTypes(typeList);
        Map<String, List<DictDataRespVO>> resultMap = new HashMap<>();
        if (map != null) {
            for (Map.Entry<String, List<DictDataDO>> entry : map.entrySet()) {
                resultMap.put(entry.getKey(), BeanMappingUtils.copyListProperties(entry.getValue(), DictDataRespVO.class));
            }
        }
        return CommonResult.success(resultMap);
    }

    @GetMapping("/manage/{dictType}")
    @Operation(summary = "管理端按类型查询全部字典数据")
    @RequirePermission(value = "system:dict:list", type = RequirePermission.Type.READ)
    public CommonResult<List<DictDataRespVO>> listForManage(@PathVariable String dictType) {
        List<DictDataDO> list = dictDataService.listByDictTypeForManage(dictType);
        return CommonResult.success(BeanMappingUtils.copyListProperties(list, DictDataRespVO.class));
    }

    @GetMapping("/{id}")
    @Operation(summary = "字典数据详情")
    @RequirePermission(value = "system:dict:list", type = RequirePermission.Type.READ)
    public CommonResult<DictDataRespVO> detail(@PathVariable Long id) {
        DictDataDO dictData = dictDataService.getById(id);
        return CommonResult.success(BeanMappingUtils.copyProperties(dictData, DictDataRespVO.class));
    }

    @PostMapping
    @Operation(summary = "新增字典数据")
    @RequirePermission("system:dict:create")
    @Log(title = "字典数据", businessType = Log.BusinessType.INSERT)
    public CommonResult<Boolean> create(@Valid @RequestBody DictDataCreateReqVO reqVO) {
        dictDataService.create(reqVO);
        return CommonResult.success(true);
    }

    @PutMapping
    @Operation(summary = "修改字典数据")
    @RequirePermission("system:dict:update")
    @Log(title = "字典数据", businessType = Log.BusinessType.UPDATE)
    public CommonResult<Boolean> update(@Valid @RequestBody DictDataUpdateReqVO reqVO) {
        dictDataService.update(reqVO);
        return CommonResult.success(true);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除字典数据")
    @RequirePermission("system:dict:delete")
    @Log(title = "字典数据", businessType = Log.BusinessType.DELETE)
    public CommonResult<Boolean> delete(@PathVariable Long id) {
        dictDataService.delete(id);
        return CommonResult.success(true);
    }

    @GetMapping("/recycle/page")
    @Operation(summary = "字典数据回收站分页")
    @RequirePermission(type = RequirePermission.Type.RECYCLE_READ)
    public CommonResult<PageResult<DictDataRespVO>> recyclePage(PageParam pageParam,
            @RequestParam(required = false) String dictType,
            @RequestParam(required = false) String dictLabel) {
        PageResult<DictDataDO> page = dictDataService.recyclePage(pageParam, dictType, dictLabel);
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, DictDataRespVO.class));
    }

    @PutMapping("/restore")
    @Log(title = "字典数据", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "恢复字典数据")
    @RequirePermission(value = "system:dict:delete", type = RequirePermission.Type.RECYCLE_RESTORE)
    public CommonResult<Boolean> restore(@RequestParam Long id) {
        dictDataService.restore(id);
        return CommonResult.success(true);
    }

    @DeleteMapping("/delete-permanent")
    @Log(title = "字典数据", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "彻底删除字典数据")
    @RequirePermission(value = "system:dict:delete", type = RequirePermission.Type.RECYCLE_DELETE)
    public CommonResult<Boolean> deletePermanent(@RequestParam Long id) {
        dictDataService.deletePermanent(id);
        return CommonResult.success(true);
    }
}
