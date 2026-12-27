package com.itheima.ms.aigc.service;

import com.itheima.chaincloud.domain.aigc.domain.ComputeCarriageResponse;

public interface CarriageService {

    /**
     * AI 智能计算运费
     *
     * @param question 用户自然语言输入（如：魔都到北京2kg）
     * @return 运费计算结果
     */
    ComputeCarriageResponse computeCarriage(String question);
}
