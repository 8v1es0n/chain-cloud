package com.itheima.ms.aigc.service;

import com.itheima.chaincloud.domain.aigc.domain.OrganTypeResponse;

public interface OrganTypeService {

    /**
     * AI 识别机构类型
     *
     * @param organName 机构名称
     * @return 机构类型识别结果
     */
    OrganTypeResponse identifyOrganType(String organName);
}
