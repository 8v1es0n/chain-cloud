package com.itheima.ms.aigc.controller;

import com.itheima.chaincloud.domain.aigc.domain.OrganTypeResponse;
import com.itheima.ms.aigc.service.OrganTypeService;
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
@Api(tags = "机构类型识别接口")
@RequestMapping("/aigc/organ")
@RequiredArgsConstructor
public class OrganTypeController {

    private final OrganTypeService organTypeService;

    /**
     * AI 识别机构类型
     *
     * @param organName 机构名称
     * @return 机构类型识别结果
     */
    @PostMapping("/type")
    @ApiOperation("机构类型识别")
    public OrganTypeResponse identifyOrganType(@RequestParam("organName") String organName) {
        return this.organTypeService.identifyOrganType(organName);
    }
}
