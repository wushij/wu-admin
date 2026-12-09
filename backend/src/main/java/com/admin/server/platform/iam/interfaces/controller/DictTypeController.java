package com.admin.server.platform.iam.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.iam.interfaces.vo.DictTypeCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.DictTypeRespVO;
import com.admin.server.platform.iam.interfaces.vo.DictTypeUpdateReqVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.DictDataDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.DictTypeDO;
import com.admin.server.platform.iam.application.dict.DictDataService;
import com.admin.server.platform.iam.application.dict.DictTypeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Tag(name = "字典类型")
@Validated
@RestController
@RequestMapping("/system/dict-type")
@RequiredArgsConstructor
public class DictTypeController {

    private final DictTypeService dictTypeService;
    private final DictDataService dictDataService;

    @GetMapping("/page")
    @Operation(summary = "字典类型分页")
    @RequirePermission(value = "system:dict:list", type = RequirePermission.Type.READ)
    public CommonResult<PageResult<DictTypeRespVO>> page(
            @RequestParam(defaultValue = "1") Integer pageNo,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) String dictName,
            @RequestParam(required = false) String dictType,
            @RequestParam(required = false) Integer status) {
        PageResult<DictTypeDO> page = dictTypeService.page(pageNo, pageSize, dictName, dictType, status);
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, DictTypeRespVO.class));
    }

    @GetMapping("/list")
    @Operation(summary = "启用字典类型列表")
    @RequirePermission(value = "system:dict:list", type = RequirePermission.Type.READ)
    public CommonResult<List<DictTypeRespVO>> list() {
        List<DictTypeDO> list = dictTypeService.listEnabled();
        return CommonResult.success(BeanMappingUtils.copyListProperties(list, DictTypeRespVO.class));
    }

    @GetMapping("/{id}")
    @Operation(summary = "字典类型详情")
    @RequirePermission(value = "system:dict:list", type = RequirePermission.Type.READ)
    public CommonResult<DictTypeRespVO> detail(@PathVariable Long id) {
        DictTypeDO type = dictTypeService.getById(id);
        return CommonResult.success(BeanMappingUtils.copyProperties(type, DictTypeRespVO.class));
    }

    @GetMapping("/{id}/export")
    @Operation(summary = "导出字典类型及数据")
    @RequirePermission(value = "system:dict:list", type = RequirePermission.Type.READ)
    public CommonResult<Map<String, Object>> export(@PathVariable Long id) {
        DictTypeDO type = dictTypeService.getById(id);
        List<DictDataDO> data = dictDataService.listByDictTypeForManage(type.getDictType());
        Map<String, Object> body = new HashMap<>(2);
        body.put("type", type);
        body.put("data", data);
        return CommonResult.success(body);
    }

    @PostMapping
    @Operation(summary = "新增字典类型")
    @RequirePermission("system:dict:create")
    @Log(title = "字典类型", businessType = Log.BusinessType.INSERT)
    public CommonResult<Boolean> create(@Valid @RequestBody DictTypeCreateReqVO reqVO) {
        dictTypeService.create(reqVO);
        return CommonResult.success(true);
    }

    @PutMapping
    @Operation(summary = "修改字典类型")
    @RequirePermission("system:dict:update")
    @Log(title = "字典类型", businessType = Log.BusinessType.UPDATE)
    public CommonResult<Boolean> update(@Valid @RequestBody DictTypeUpdateReqVO reqVO) {
        dictTypeService.update(reqVO);
        return CommonResult.success(true);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除字典类型（级联删除数据）")
    @RequirePermission("system:dict:delete")
    @Log(title = "字典类型", businessType = Log.BusinessType.DELETE)
    public CommonResult<Boolean> delete(@PathVariable Long id) {
        dictTypeService.delete(id);
        return CommonResult.success(true);
    }

    @PostMapping("/{id}/copy")
    @Operation(summary = "复制字典类型及数据")
    @RequirePermission("system:dict:copy")
    @Log(title = "字典类型", businessType = Log.BusinessType.INSERT)
    public CommonResult<Boolean> copy(@PathVariable Long id) {
        dictTypeService.copy(id);
        return CommonResult.success(true);
    }

    @GetMapping("/recycle/page")
    @Operation(summary = "字典类型回收站分页")
    @RequirePermission(type = RequirePermission.Type.RECYCLE_READ)
    public CommonResult<PageResult<DictTypeRespVO>> recyclePage(PageParam pageParam,
                                                            @RequestParam(required = false) String dictName,
                                                            @RequestParam(required = false) String dictType) {
        PageResult<DictTypeDO> page = dictTypeService.recyclePage(pageParam, dictName, dictType);
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, DictTypeRespVO.class));
    }

    @PutMapping("/restore")
    @Log(title = "字典类型", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "恢复字典类型")
    @RequirePermission(value = "system:dict:delete", type = RequirePermission.Type.RECYCLE_RESTORE)
    public CommonResult<Boolean> restore(@RequestParam Long id) {
        dictTypeService.restore(id);
        return CommonResult.success(true);
    }

    @DeleteMapping("/delete-permanent")
    @Log(title = "字典类型", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "彻底删除字典类型")
    @RequirePermission(value = "system:dict:delete", type = RequirePermission.Type.RECYCLE_DELETE)
    public CommonResult<Boolean> deletePermanent(@RequestParam Long id) {
        dictTypeService.deletePermanent(id);
        return CommonResult.success(true);
    }
}
