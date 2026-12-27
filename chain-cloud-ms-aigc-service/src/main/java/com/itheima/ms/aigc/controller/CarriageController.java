package com.itheima.ms.aigc.controller;

import com.itheima.chaincloud.domain.aigc.domain.ComputeCarriageResponse;
import com.itheima.ms.aigc.service.CarriageService;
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
@Api(tags = "AI 算运费接口")
@RequestMapping("/aigc/carriage")
@RequiredArgsConstructor
public class CarriageController {

    private final CarriageService carriageService;

    /**
     * AI 智能计算运费
     *
     * @param question 运输信息描述（如：魔都到北京2kg）
     * @return 运费计算结果
     */
    @PostMapping("/compute")
    @ApiOperation("AI算运费")
    public ComputeCarriageResponse computeCarriage(@RequestParam("question") String question) {
        return this.carriageService.computeCarriage(question);
    }
}
