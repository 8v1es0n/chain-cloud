package com.itheima.ms.aigc.controller;

import com.itheima.chaincloud.domain.aigc.domain.ParcelItemCheckResponse;
import com.itheima.ms.aigc.service.ParcelItemCheckService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@Api(tags = "包裹物品检测接口")
@RequestMapping("/aigc/parcel")
@RequiredArgsConstructor
public class ParcelItemCheckController {

    private final ParcelItemCheckService parcelItemCheckService;

    /**
     * 检测包裹物品分类及是否为违禁品
     *
     * @param itemName 物品名称
     * @return 物品检测结果
     */
    @PostMapping("/check")
    @ApiOperation("包裹物品违禁检测与分类识别")
    public ParcelItemCheckResponse checkItem(@RequestParam("itemName") String itemName) {
        return this.parcelItemCheckService.checkItem(itemName);
    }
}
